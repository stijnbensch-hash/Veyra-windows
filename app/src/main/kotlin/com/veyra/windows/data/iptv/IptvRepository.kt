package com.veyra.windows.data.iptv

import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.servers.ServerHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Het resultaat van één gidsronde: uitzendingen per zender-id en wat er misging (zonder adressen). */
data class GuideLoad(
    val programmes: Map<String, List<IptvProgramme>>,
    val messages: List<String>,
    val loadedAt: Long,
)

/** Het resultaat van één zenderlijst-ronde over alle ingeschakelde providers. */
data class ChannelsLoad(
    val channels: List<IptvChannel>,
    val messages: List<String>,
)

/**
 * Laadt de zenderlijsten en de XMLTV-gids van de providers (Apple: `IPTVService` + `VeyraEPGService`,
 * Google TV: `LiveRepository`). Lijsten en de gids blijven in het geheugen met een houdbaarheidstijd;
 * adressen en inloggegevens komen nooit in een foutzin terecht.
 */
class IptvRepository(
    private val client: OkHttpClient = companionClient(),
    private val guidePaceStore: GuideDownloadPaceStore = GuideDownloadPaceStore(),
) {
    // Apple's `VeyraEPGService` (39fb6395, 27 december 2026): een aanbieder maakt de gids pas
    // op het moment van de vraag (gemeten 45 tot 125 seconden), dus de oude grens van 90
    // seconden viel vlak voor het einde weg. Een server die geen verbinding aanneemt geeft
    // binnen een paar seconden antwoord, zodat niemand de hele wachttijd uitzit.
    private val guideClient: OkHttpClient = client.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(240, TimeUnit.SECONDS)
        .callTimeout(260, TimeUnit.SECONDS)
        .build()

    private data class CachedChannels(val at: Long, val channels: List<IptvChannel>)

    internal data class ProviderGuide(
        val byChannel: Map<String, List<IptvProgramme>>,
        val byKey: Map<String, List<IptvProgramme>>,
    )

    /**
     * Eén gids zoals hij binnenkwam. [listed]: hoeveel uitzendingen het bestand noemde, ook van zenders die wij niet hebben.
     * [isPartial]: het bestand brak onderweg af. [askedSpan]: de aanbieder kreeg alleen de nodige dagen gevraagd.
     */
    private data class GuideRead(
        val guide: ProviderGuide,
        val listed: Int,
        val isPartial: Boolean,
        val askedSpan: Boolean = false,
        val address: String = "",
    )

    private val guideSpan by lazy { GuideSpan() }
    private val channelCache = ConcurrentHashMap<String, CachedChannels>()
    private val playlistGuideUrl = ConcurrentHashMap<String, String>()
    private val guideCache = HashMap<String, Pair<Long, ProviderGuide>>()
    /** Wanneer de gids per provider vanzelf weer gevraagd mag worden (Apple's `guidePace`). */
    private val guidePace = HashMap<String, GuideDownloadPace>()
    /** De downloads die lopen, en de zenders die voorrang krijgen als een gids te groot is. */
    private val guideDownloads = HashMap<String, Deferred<ProviderGuide>>()
    private val guidePriority = HashSet<String>()
    private val guideRestored = HashSet<String>()
    /** Aanbieders waarvan de laatste verse gids bijna leeg was en daarom niet is overgenomen ([ThinGuideRule]). */
    private val refusedThinGuides = HashSet<String>()
    /** Loopt per aanbieder op zodra hij wijzigt of verdwijnt, zodat een oude download niets meer bewaart. */
    private val guideGenerations = HashMap<String, Int>()
    private val guideLock = Any()
    // Los van het scherm dat erom vroeg: weggaan breekt een gids van twee minuten niet halverwege af.
    private val guideScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _guideVersion = MutableStateFlow(0)

    /** Telt op zodra er een nieuwe gids binnen is; schermen lezen hem dan opnieuw. */
    val guideVersion: StateFlow<Int> = _guideVersion.asStateFlow()

    /**
     * De zenderlijst van één provider; [force] haalt hem opnieuw op, ook als de kop nog geldig is.
     * Zonder [force] komt een bewaarde lijst eerst van schijf (Apple: `VeyraEPGStore.restoreFromCache`),
     * zodat Home en Live tv na het starten niet op een grote lijst hoeven te wachten. Mislukt het
     * ophalen, dan blijft de vorige volledige lijst staan als die er is.
     */
    suspend fun channels(provider: IptvProvider, force: Boolean = false, now: Long = System.currentTimeMillis()): List<IptvChannel> {
        if (!force) channelCache[provider.id]?.takeIf { now - it.at < IptvPlayback.channelsTtlMs }?.let { return it.channels }
        // Handmatig vernieuwen tijdens de hostrust: kijk eerst kort of de aanbieder weer
        // verbindingen aanneemt en hef de rust dan pas op (Apple: `IPTVHostCircuit.recheck`,
        // 27 december 2026). Anders kreeg de kijker meteen "antwoordt niet" zonder vraag.
        if (force) recheckProviderHosts(provider)
        val previous = channelCache[provider.id]?.channels
        var saved: StoredLiveCatalog? = null
        if (!force && previous == null) {
            saved = withContext(Dispatchers.IO) { IptvLiveCatalogCache.read(provider) }
            if (saved != null) {
                channelCache[provider.id] = CachedChannels(saved.savedAt, saved.channels)
                if (now - saved.savedAt < IptvPlayback.channelsTtlMs) return saved.channels
            }
        }
        val loaded = try {
            withContext(Dispatchers.IO) {
                when (provider.kind) {
                    IptvSourceType.M3u -> loadM3u(provider, ignoreRest = false)
                    IptvSourceType.Xtream -> loadXtream(provider, ignoreRest = false)
                }
            }
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            val fallback = saved?.channels ?: previous
            if (fallback != null) {
                // Speelt er iets van deze aanbieder, dan is er niets gevraagd: de lijst blijft even oud en komt daarna aan de beurt.
                if (failure !is IptvLineBusy) channelCache[provider.id] = CachedChannels(now, fallback)
                return fallback
            }
            throw failure
        }
        if (loaded.channels.isEmpty()) throw IptvFailure("De provider heeft geen live zenders teruggegeven.")
        channelCache[provider.id] = CachedChannels(now, loaded.channels)
        withContext(Dispatchers.IO) { IptvLiveCatalogCache.write(provider, loaded, now) }
        return loaded.channels
    }

    /** De bewaarde zenderlijst van één provider in het geheugen, of null als die er nog niet is. */
    fun cachedChannels(providerId: String): List<IptvChannel>? = channelCache[providerId]?.channels

    /** Alle zenders van alle ingeschakelde providers; één kapotte provider houdt de rest niet tegen. */
    suspend fun allChannels(providers: List<IptvProvider>, force: Boolean = false, now: Long = System.currentTimeMillis()): ChannelsLoad {
        val enabled = providers.filter { it.enabled }
        if (enabled.isEmpty()) return ChannelsLoad(emptyList(), emptyList())
        val messages = java.util.Collections.synchronizedList(ArrayList<String>())
        val lists = coroutineScope {
            enabled.map { provider ->
                async(Dispatchers.IO) {
                    try {
                        channels(provider, force, now)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        messages += "${provider.displayName}: ${failure.message ?: "De zenderlijst kon niet worden opgehaald."}"
                        emptyList()
                    }
                }
            }.awaitAll()
        }
        return ChannelsLoad(lists.flatten(), messages.toList())
    }

    /** Alle adressen van deze aanbieder waarop de hostrust kan rusten, voor een handmatige hercontrole. */
    private fun providerHostUrls(provider: IptvProvider): List<String> = buildList {
        when (provider.kind) {
            IptvSourceType.M3u -> {
                add(provider.playlistUrl)
                provider.backupPlaylistUrl?.let { add(it) }
                playlistGuideUrl[provider.id]?.let { add(it) }
            }
            IptvSourceType.Xtream -> {
                add(provider.portalUrl)
                provider.backupServerUrl?.let { add(it) }
                XtreamApi.xmltvUrl(provider)?.let { add(it) }
                provider.backupServerUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { server ->
                    XtreamApi.xmltvUrl(
                        XtreamAddress.parse(server)?.toString() ?: server,
                        provider.username,
                        provider.password,
                    )?.let { add(it) }
                }
            }
        }
        provider.ownGuideUrl?.let { add(it) }
    }.map { it.trim() }.filter { M3uParser.isHttp(it) }.distinct()

    private suspend fun recheckProviderHosts(provider: IptvProvider) {
        for (url in providerHostUrls(provider)) IptvHostCircuit.shared.recheck(url)
    }

    private suspend fun loadM3u(provider: IptvProvider, ignoreRest: Boolean = false): LiveCatalog {
        val primary = provider.playlistUrl.trim()
        if (!M3uParser.isHttp(primary)) throw IptvFailure("Het playlist-adres is geen geldig HTTP(S)-adres.")
        suspend fun parse(url: String): LiveCatalog {
            if (!ignoreRest && !IptvHostCircuit.shared.canProbe(url)) throw IptvHostResting()
            val text = XtreamApi.fetchText(url, timeoutMs = 90_000, ignoreRest = ignoreRest)
            M3uParser.epgSource(text)?.let { guideUrl -> playlistGuideUrl[provider.id] = guideUrl }
            return LiveCatalog(M3uParser.parse(text, provider.id, provider.displayName))
        }
        return try {
            parse(primary)
        } catch (busy: IptvLineBusy) {
            throw busy
        } catch (failure: IptvFailure) {
            val backup = provider.backupPlaylistUrl
            if (backup.isNullOrBlank()) throw failure else parse(backup)
        }
    }

    private suspend fun loadXtream(provider: IptvProvider, ignoreRest: Boolean = false): LiveCatalog {
        fun attempt(server: String): LiveCatalog {
            val categories = fetchBlocking(
                XtreamApi.apiUrl(server, provider.username, provider.password, "get_live_categories"),
                ignoreRest = ignoreRest,
            )
            val parsedCategories = XtreamApi.parseCategories(categories)
            val categoryNames = parsedCategories.associate { it.id to it.name }
            val streams = fetchBlocking(
                XtreamApi.apiUrl(server, provider.username, provider.password, "get_live_streams"),
                ignoreRest = ignoreRest,
            )
            // Een volledige lijst die alleen radiostreams bevat is geen geldige stand (Apple:
            // `XtreamClient.liveStreams` + `VeyraEPGStore.liveCatalogIsPartial`). De vorige goede
            // lijst blijft dan staan en de portal wordt bij de volgende ronde opnieuw gevraagd.
            val radioGroups = IptvCatalogGuard.radioGroups(parsedCategories)
            val previousCount = channelCache[provider.id]?.channels?.size
            val adapted = if (server == provider.portalUrl) provider else provider.copy(serverUrl = server)
            if (XtreamApi.streamsAllRadio(streams)) {
                throw IptvIncompleteCatalog("De portal gaf alleen radiostreams terug; de zenderlijst is niet overgenomen.")
            }
            val channels = XtreamClient.parseLiveChannels(streams, adapted, server = server, categoryNames = categoryNames)
            if (IptvCatalogGuard.isPartial(channels, parsedCategories.size, radioGroups, previousCount)) {
                throw IptvIncompleteCatalog("De zenderlijst van de portal is afgekapt; de vorige lijst blijft staan.")
            }
            return LiveCatalog(channels, parsedCategories.size, radioGroups)
        }
        fun playlist(server: String): LiveCatalog {
            val url = XtreamApi.getPhpUrl(server, provider.username, provider.password)
                ?: throw IptvFailure("Vul een geldig portaladres in.")
            val text = fetchBlocking(url, timeoutMs = 90_000, ignoreRest = ignoreRest)
            return LiveCatalog(
                M3uParser.parse(text, provider.id, provider.displayName).map { channel ->
                    channel.copy(
                        sourceType = IptvSourceType.Xtream,
                        id = channel.id.replaceFirst("m3u-${provider.id}-", "xt-${provider.id}-"),
                    )
                },
            )
        }
        fun withFallback(load: () -> LiveCatalog, server: String): LiveCatalog = try {
            load()
        } catch (failure: IptvFailure) {
            // Alleen een weigering van de JSON-interface zelf: een netwerkfout of een fout wachtwoord wordt niet door de playlist opgelost.
            if (failure.status == null || failure.status in setOf(401, 403)) throw failure
            playlist(server)
        }
        val primary = provider.portalUrl
        return try {
            withFallback({ attempt(primary) }, primary)
        } catch (busy: IptvLineBusy) {
            throw busy
        } catch (failure: IptvFailure) {
            val backup = provider.backupServerUrl?.trim()?.takeIf { it.isNotEmpty() } ?: throw failure
            if (failure.message?.contains("weiger") == true) throw failure
            withFallback({ attempt(backup) }, backup)
        }
    }

    private fun fetchBlocking(url: String?, timeoutMs: Long = 0, ignoreRest: Boolean = false): String {
        if (url == null) throw IptvFailure("Vul een geldig portaladres in.")
        if (!ignoreRest && !IptvHostCircuit.shared.canProbe(url)) throw IptvFailure(IptvHostCircuit.RESTING_MESSAGE)
        val active = if (timeoutMs > 0) {
            client.newBuilder().readTimeout(timeoutMs, TimeUnit.MILLISECONDS).callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
        } else client
        val request = Request.Builder().url(url).header("User-Agent", XtreamApi.USER_AGENT).build()
        val text = try {
            active.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403) throw IptvFailure("De portal weigert de inloggegevens.", response.code)
                if (!response.isSuccessful) throw IptvFailure("De portal antwoordde met status ${response.code}.", response.code)
                response.body?.string() ?: throw IptvFailure("De portal gaf een leeg antwoord.")
            }
        } catch (failure: IptvFailure) {
            throw failure
        } catch (failure: Exception) {
            LineRefused.of(failure)?.let { throw IptvLineBusy(it.message ?: LineRefused.BUSY) }
            if (iptvConnectionFailure(failure)) IptvHostCircuit.shared.noteReset(url, timedOut = false)
            throw IptvFailure("De portal is niet bereikbaar. Controleer het adres en je verbinding.")
        }
        IptvHostCircuit.shared.noteSuccess(url)
        return text
    }

    suspend fun guide(
        providers: List<IptvProvider>,
        channels: List<IptvChannel>,
        force: Boolean = false,
        now: Long = System.currentTimeMillis(),
        priority: Set<String> = emptySet(),
    ): GuideLoad {
        if (channels.isEmpty()) return GuideLoad(emptyMap(), emptyList(), now)
        val byProvider = channels.groupBy { it.providerId }
        val enabled = providers.filter { it.enabled && it.id in byProvider }
        if (enabled.isEmpty()) return GuideLoad(emptyMap(), listOf("Geen ingeschakelde IPTV-provider met zenders."), now)
        val messages = java.util.Collections.synchronizedList(ArrayList<String>())
        val perProvider = coroutineScope {
            enabled.map { provider ->
                async(Dispatchers.IO) {
                    try {
                        provider to providerGuide(provider, byProvider[provider.id].orEmpty(), force, now, priority)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        messages += "${provider.displayName}: ${failure.message ?: GUIDE_UNREACHABLE}"
                        provider to null
                    }
                }
            }.awaitAll()
        }
        val rawByKey = LinkedHashMap<String, List<IptvProgramme>>()
        perProvider.forEach { (_, guide) ->
            guide?.byKey?.forEach { (key, list) -> rawByKey.putIfAbsent(key, list) }
        }
        val combined = HashMap<String, List<IptvProgramme>>()
        for (channel in channels) {
            val own = perProvider.firstOrNull { it.first.id == channel.providerId }?.second?.byChannel?.get(channel.id)
            val list = if (!own.isNullOrEmpty()) own else {
                channelGuideKeys(channel).asSequence()
                    .mapNotNull { rawByKey[it] }
                    .firstOrNull { it.isNotEmpty() }
            }
            if (!list.isNullOrEmpty()) combined[channel.id] = list
        }
        return GuideLoad(combined, messages.toList(), now)
    }

    /**
     * De gids van één aanbieder. Wat er al is, uit het geheugen of van schijf, staat er meteen; een nieuwe
     * gids komt er op de achtergrond achteraan en meldt zich via [guideVersion] ("eerst vanuit de cache,
     * daarna direct bijwerken"). Alleen zonder gids, of bij "Vernieuwen", wacht de vraag op de aanbieder.
     */
    private suspend fun providerGuide(
        provider: IptvProvider,
        channels: List<IptvChannel>,
        force: Boolean,
        now: Long,
        priority: Set<String>,
    ): ProviderGuide {
        restoreGuide(provider)
        // Altijd voor alle zenders van de aanbieder: Home vraagt er vier, en dan kende Live tv daarna uren
        // alleen de gids van die vier.
        val all = channelCache[provider.id]?.channels?.takeIf { it.isNotEmpty() } ?: channels
        val (known, download) = synchronized(guideLock) {
            guidePriority += priority
            val cached = guideCache[provider.id]
            if (!force && cached != null && now - cached.first < IptvPlayback.guideTtlMs) return cached.second
            val known = cached?.second?.takeIf { it.byChannel.isNotEmpty() }
            // Eén download per aanbieder: wie er tegelijk om vraagt wacht op dezelfde.
            guideDownloads[provider.id]?.let { return@synchronized known to it }
            val pace = guidePace.getOrPut(provider.id) { guidePaceStore.stored(provider.id) }
            // Een expliciete "Vernieuwen" slaat de wachtregel over maar begint wel een nieuwe ronde.
            if (!force && !pace.mayStart(known != null, now)) {
                // Een eerdere gids blijft bruikbaar; zonder gids meldt de aanroeper dat de gids niet
                // bereikbaar is (Apple: `guideMessage = guideUnreachableMessage`).
                if (known != null) return known
                throw IptvFailure(GUIDE_UNREACHABLE)
            }
            pace.started(now)
            guidePaceStore.save(provider.id, pace)
            val generation = guideGenerations[provider.id] ?: 0
            val wanted = guidePriority.toSet()
            val started = guideScope.async {
                try {
                    downloadProviderGuide(provider, all, force, now, wanted, generation)
                } finally {
                    synchronized(guideLock) { if (isCurrent(provider, generation)) guideDownloads.remove(provider.id) }
                }
            }
            guideDownloads[provider.id] = started
            known to started
        }
        if (known != null && !force) return known
        return download.await()
    }

    /** Onder het slot. */
    private fun isCurrent(provider: IptvProvider, generation: Int): Boolean =
        (guideGenerations[provider.id] ?: 0) == generation

    /** Onder het slot: wat er voor deze aanbieder nog loopt hoort bij de oude gegevens. */
    private fun abandonGuide(providerId: String) {
        guideGenerations[providerId] = (guideGenerations[providerId] ?: 0) + 1
        guideDownloads.remove(providerId)
        guideRestored.remove(providerId)
        guideCache.remove(providerId)
    }

    /** Eén keer per aanbieder de bewaarde gids van schijf halen. */
    private suspend fun restoreGuide(provider: IptvProvider) {
        synchronized(guideLock) {
            if (guideCache[provider.id] != null || !guideRestored.add(provider.id)) return
        }
        val stored = withContext(Dispatchers.IO) { IptvGuideCache.read(provider) } ?: return
        synchronized(guideLock) {
            if (guideCache[provider.id] == null) guideCache[provider.id] = stored.savedAt to stored.guide
        }
    }

    private suspend fun downloadProviderGuide(
        provider: IptvProvider,
        channels: List<IptvChannel>,
        force: Boolean,
        now: Long,
        priority: Set<String>,
        generation: Int,
    ): ProviderGuide {
        val read = try {
            if (force) recheckProviderHosts(provider)
            buildProviderGuide(provider, channels, now, priority, ignoreRest = false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // Rust van de host (IPTVHostCircuit) is geen mislukking van de gids: er is niets
            // gevraagd. De volgende ronde probeert het gewoon weer zonder de rust op te hogen.
            if (failure !is IptvHostResting) {
                synchronized(guideLock) {
                    guidePace[provider.id]?.let { pace ->
                        if (failure is IptvLineBusy) pace.withdrawn() else pace.failed(now)
                        guidePaceStore.save(provider.id, pace)
                    }
                }
            }
            throw failure
        }
        var result = read.guide
        synchronized(guideLock) {
            // Intussen gewijzigd of verwijderd: deze gids hoort bij de oude gegevens.
            if (!isCurrent(provider, generation)) return result
            guidePace[provider.id]?.let { pace ->
                pace.loaded(now)
                guidePaceStore.save(provider.id, pace)
            }
            val saved = guideCache[provider.id]?.second
            // Brak de download af, dan vult de bewaarde gids aan wat ontbreekt. Een volgende ronde haalt de rest.
            if (saved != null && read.isPartial) {
                val from = now - GUIDE_PAST_MS
                result = ProviderGuide(
                    byChannel = GuideSpan.joined(result.byChannel, saved.byChannel, from),
                    byKey = GuideSpan.joined(result.byKey, saved.byKey, from),
                )
            }
            if (saved != null && ThinGuideRule.keepsSaved(
                    fresh = ThinGuideRule.coverage(result.byChannel, now),
                    saved = ThinGuideRule.coverage(saved.byChannel, now),
                    refusedBefore = provider.id in refusedThinGuides,
                )
            ) {
                refusedThinGuides += provider.id
                // Misschien begrijpt deze server de dagen in het adres anders: de volgende keer het hele bestand.
                if (read.askedSpan) guideSpan.noteRefused(read.address)
                return saved
            }
            refusedThinGuides -= provider.id
            guideCache[provider.id] = now to result
        }
        IptvGuideCache.write(provider, result, now)
        _guideVersion.update { it + 1 }
        return result
    }

    private fun buildProviderGuide(
        provider: IptvProvider,
        channels: List<IptvChannel>,
        now: Long,
        priority: Set<String>,
        ignoreRest: Boolean,
    ): GuideRead {
        val own = provider.ownGuideUrl
        val providerUrl: String? = when (provider.kind) {
            IptvSourceType.Xtream -> XtreamApi.xmltvUrl(provider)
            IptvSourceType.M3u -> playlistGuideUrl[provider.id]
        }
        val backupUrl = if (provider.kind == IptvSourceType.Xtream) {
            provider.backupServerUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { server ->
                XtreamApi.xmltvUrl(XtreamAddress.parse(server)?.toString() ?: server, provider.username, provider.password)
            }
        } else null

        fun download(url: String): GuideRead = downloadGuide(channels, url, now, priority, ignoreRest)

        fun fromProvider(): GuideRead {
            val primaryUrl = providerUrl ?: throw IptvFailure("Deze playlist verwijst niet naar een programmagids.")
            if (backupUrl == null) return download(primaryUrl)
            return try {
                download(primaryUrl)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (busy: IptvLineBusy) {
                throw busy
            } catch (_: Exception) {
                download(backupUrl)
            }
        }
        if (own == null) return fromProvider()
        return try {
            download(own)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            fromProvider()
        }
    }

    /**
     * Alleen de nodige dagen; geeft de server daar geen gids op, dan één keer het hele bestand, en voortaan meteen
     * (Apple: `VeyraEPGService.load`).
     */
    private fun downloadGuide(
        channels: List<IptvChannel>,
        url: String,
        now: Long,
        priority: Set<String>,
        ignoreRest: Boolean = false,
    ): GuideRead {
        val short = guideSpan.address(url, now - GUIDE_PAST_MS, now + GUIDE_FUTURE_MS, now)
            ?: return fetchGuide(channels, url, now, priority, ignoreRest)
        try {
            val read = fetchGuide(channels, short, now, priority, ignoreRest)
            if (read.listed > 0) return read.copy(askedSpan = true, address = url)
        } catch (failure: IptvFailure) {
            if (!GuideSpan.mayBeRefusal(failure)) throw failure
        }
        return try {
            fetchGuide(channels, url, now, priority, ignoreRest).also { guideSpan.noteRefused(url) }
        } catch (failure: IptvFailure) {
            // Ook zonder dagen geen gids: dan ligt het niet aan de dagen, maar twee keer vragen heeft ook geen zin.
            if (GuideSpan.mayBeRefusal(failure)) guideSpan.noteRefused(url)
            throw failure
        }
    }

    private fun fetchGuide(
        channels: List<IptvChannel>,
        url: String,
        now: Long,
        priority: Set<String>,
        ignoreRest: Boolean,
    ): GuideRead {
        if (!M3uParser.isHttp(url)) throw IptvFailure("De EPG-bron bevat geen geldig HTTP(S)-adres.")
        if (!ignoreRest && !IptvHostCircuit.shared.canProbe(url)) throw IptvHostResting(GUIDE_UNREACHABLE)
        val temp = Files.createTempFile(AppPaths.cacheDir(), "guide", ".xml")
        var isCut = false
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", XtreamApi.USER_AGENT)
                .header("Accept", "application/xml, text/xml, */*")
                .build()
            try {
                guideClient.newCall(request).execute().use { response ->
                    if (response.code == 401 || response.code == 403) throw IptvFailure("De EPG-server weigert de inloggegevens.", response.code)
                    if (!response.isSuccessful) throw IptvFailure("De EPG-server antwoordde met status ${response.code}.", response.code)
                    val body = response.body ?: throw IptvFailure("De EPG-server gaf een leeg antwoord.")
                    var total = 0L
                    body.byteStream().use { input ->
                        Files.newOutputStream(temp).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = try {
                                    input.read(buffer)
                                } catch (failure: IOException) {
                                    // Er ging iets spelen: de hele gids komt daarna, niet dit begin ervan.
                                    if (LineRefused.of(failure) != null) throw failure
                                    // De verbinding viel weg terwijl het bestand binnenkwam: wat er is blijft, met de melding
                                    // dat het niet alles is. Een afgebroken thread is de kijker, niet de aanbieder.
                                    val stopped = failure is InterruptedIOException && failure !is SocketTimeoutException
                                    if (total < SMALLEST_CUT || stopped) throw failure
                                    isCut = true
                                    -1
                                }
                                if (read < 0) break
                                total += read
                                if (total > MAX_GUIDE_BYTES) throw IptvFailure("De programmagids overschrijdt de veiligheidslimiet. Gebruik een kleinere XMLTV-feed.")
                                output.write(buffer, 0, read)
                            }
                        }
                    }
                }
            } catch (failure: IptvFailure) {
                throw failure
            } catch (failure: Exception) {
                LineRefused.of(failure)?.let { throw IptvLineBusy(it.message ?: LineRefused.BUSY) }
                if (iptvConnectionFailure(failure)) IptvHostCircuit.shared.noteReset(url, timedOut = false)
                throw IptvFailure(GUIDE_UNREACHABLE)
            }
            IptvHostCircuit.shared.noteSuccess(url)
            val read = readGuideFile(temp, channels, now, priority)
            return if (isCut) read.copy(isPartial = true) else read
        } finally {
            runCatching { Files.deleteIfExists(temp) }
        }
    }

    internal fun parseGuideFile(path: Path, channels: List<IptvChannel>, now: Long, priority: Set<String>): ProviderGuide =
        readGuideFile(path, channels, now, priority).guide

    private fun readGuideFile(path: Path, channels: List<IptvChannel>, now: Long, priority: Set<String>): GuideRead {
        val notes = XmltvParser.Notes()
        // De zenders die de gids noemt in zijn eigen <channel>-blokken, ook als de playlist een andere schrijfwijze gebruikt.
        val nameKeysByChannel = HashMap<String, Set<String>>()
        val tvgByChannel = HashMap<String, String>()
        for (channel in channels) {
            tvgByChannel[channel.id] = channel.tvgId?.trim()?.lowercase().orEmpty()
            nameKeysByChannel[channel.id] = channelGuideKeys(channel).toSet()
        }
        val ourNameKeys = nameKeysByChannel.values.flatten().filter { it.isNotEmpty() }.toSet()
        val feedNames: Map<String, String> = try {
            Files.newInputStream(path).buffered().use { XmltvParser.channelNames(it) }
        } catch (_: Exception) {
            emptyMap()
        }
        // Gids-id's per genormaliseerde naam uit de <channel>-blokken.
        val feedIdsByKey: Map<String, List<String>> = feedNames.entries
            .mapNotNull { (epgId, display) ->
                val key = ChannelMatching.guideName(display)
                if (key.isNotEmpty() && key in ourNameKeys) key to epgId.trim().lowercase() else null
            }
            .groupBy({ it.first }, { it.second })
        val wanted = HashSet<String>()
        channels.forEach { channel ->
            tvgByChannel[channel.id]?.takeIf { it.isNotEmpty() }?.let(wanted::add)
            wanted += nameKeysByChannel[channel.id].orEmpty()
        }
        feedIdsByKey.values.forEach(wanted::addAll)
        wanted.remove("")
        val parsed: Map<String, List<IptvProgramme>> = try {
            Files.newInputStream(path).buffered().use { input ->
                // Prioriteit voor de zenders die de kijker nu ziet, zodat een grote gids binnen het budget blijft.
                XmltvParser.parse(input, wanted, now - GUIDE_PAST_MS, now + GUIDE_FUTURE_MS, priority, notes = notes)
            }
        } catch (_: Exception) {
            throw GuideUnreadable("De EPG-bron is geen bruikbaar XMLTV-bestand.")
        }
        val byKey = HashMap<String, List<IptvProgramme>>()
        parsed.forEach { (key, list) -> if (list.isNotEmpty()) byKey[key] = list }
        // Koppel de etiketten uit <channel> ook aan dezelfde sleutel als onze naam, zodat de terugval op naam werkt.
        feedNames.forEach { (epgId, display) ->
            val key = ChannelMatching.guideName(display)
            val id = epgId.trim().lowercase()
            if (key.isNotEmpty()) parsed[id]?.takeIf { it.isNotEmpty() }?.let { byKey.putIfAbsent(key, it) }
        }

        val byChannel = HashMap<String, List<IptvProgramme>>()
        for (channel in channels) {
            val candidates = ArrayList<List<IptvProgramme>>()
            val keys = nameKeysByChannel[channel.id].orEmpty()
            tvgByChannel[channel.id]?.takeIf { it.isNotEmpty() }?.let { id -> parsed[id]?.let(candidates::add) }
            for (key in keys) {
                parsed[key]?.let(candidates::add)
                feedIdsByKey[key].orEmpty().forEach { id -> parsed[id]?.let(candidates::add) }
            }
            if (candidates.isEmpty()) continue
            val merged = candidates.flatten()
                .distinctBy { it.start to it.title }
                .sortedBy { it.start }
                .let(XmltvParser::finish)
            if (merged.isNotEmpty()) byChannel[channel.id] = merged
        }
        return GuideRead(ProviderGuide(byChannel, byKey), notes.listed, notes.isPartial)
    }

    fun invalidate(providerId: String) {
        channelCache.remove(providerId)
        IptvLiveCatalogCache.delete(providerId)
        playlistGuideUrl.remove(providerId)
        IptvGuideCache.delete(providerId)
        synchronized(guideLock) {
            abandonGuide(providerId)
            guidePace.remove(providerId)
            guidePaceStore.forget(providerId)
        }
    }

    fun clear() {
        channelCache.clear()
        IptvLiveCatalogCache.clear()
        playlistGuideUrl.clear()
        IptvGuideCache.clear()
        synchronized(guideLock) {
            (guideCache.keys + guideDownloads.keys + guideRestored).toList().forEach(::abandonGuide)
            guidePace.clear()
            guidePaceStore.forgetAll()
        }
    }

    companion object {
        const val CHANNEL_TTL_MS = 30 * 60_000L
        const val GUIDE_TTL_MS = 60 * 60_000L
        const val GUIDE_PAST_MS = 3 * 3_600_000L
        const val GUIDE_FUTURE_MS = 36 * 3_600_000L

        /** Uitgepakt gemeten, gelijk aan Apple: met 96 MB viel een gids die met andere gidsen was aangevuld helemaal weg. */
        const val MAX_GUIDE_BYTES = 192L * 1024 * 1024

        /** Minder dan dit van een afgebroken gids is niet de moeite waard. */
        const val SMALLEST_CUT = 64 * 1024L
        const val GUIDE_UNREACHABLE = "De programmagids kon niet worden opgehaald. Controleer je provider en probeer Vernieuwen. Kijk live blijft beschikbaar."

        fun companionClient(): OkHttpClient = ServerHttp.client.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .callTimeout(150, TimeUnit.SECONDS)
            // Veel panelen sturen door naar een andere server of naar https; Apple volgt dat ook.
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        /** Alle sleutels waaronder een gids deze zender kan noemen: tvg-id en de genormaliseerde naam. */
        fun channelGuideKeys(channel: IptvChannel): List<String> = buildList {
            channel.tvgId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let(::add)
            val name = ChannelMatching.guideName(ChannelMatching.baseName(channel.name))
            if (name.length >= 3) add(name)
            val stripped = ChannelMatching.guideName(ChannelMatching.displayName(ChannelMatching.baseName(channel.name)))
            if (stripped.length >= 3 && stripped != name) add(stripped)
        }
    }
}
