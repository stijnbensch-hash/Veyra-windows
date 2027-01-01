package com.veyra.windows.data.kronix

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.artwork.ArtworkOverrideStore
import com.veyra.windows.data.personal.HiddenTitlesStore
import com.veyra.windows.data.personal.SavedTitle
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.TitleKey
import com.veyra.windows.data.personal.TitleRating
import com.veyra.windows.data.personal.TitleRatingsStore
import com.veyra.windows.data.personal.WatchEvent
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.playback.RemoteCompletion
import com.veyra.windows.data.playback.WatchProgressStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID

/** Een TMDB-identiteit: `tmdb:movie:N` of `tmdb:tv:N`. */
data class KronixRef(val id: Long, val isMovie: Boolean) {
    val contentId: String get() = "tmdb:${if (isMovie) "movie" else "tv"}:$id"
}

internal fun kronixParseContentId(contentID: String): KronixRef? {
    val parts = contentID.split(':')
    if (parts.size < 3 || parts[0] != "tmdb") return null
    val id = parts[2].toLongOrNull()?.takeIf { it > 0 } ?: return null
    return when (parts[1]) {
        "movie" -> KronixRef(id, true)
        "tv", "show" -> KronixRef(id, false)
        else -> null
    }
}

internal fun kronixContentIdOf(item: CatalogItem): String? {
    if (item.id <= 0) return null
    return "tmdb:${if (item.kind == MediaKind.Movie) "movie" else "tv"}:${item.id}"
}

internal fun kronixRefOfKey(key: String): KronixRef? {
    val parts = key.split('-')
    if (parts.size != 3 || parts[0] != "tmdb") return null
    val id = parts[2].toLongOrNull()?.takeIf { it > 0 } ?: return null
    return when (parts[1]) {
        "m" -> KronixRef(id, true)
        "t" -> KronixRef(id, false)
        else -> null
    }
}

internal fun kronixEventFromHistory(item: KronixHistoryItem): WatchEvent? {
    if (item.contentID.isEmpty() || item.id.isEmpty()) return null
    val seasonEpisode = KronixEventRules.seasonEpisode(item.contentID)
    val episode = item.kind == "episode" || seasonEpisode != null
    val title = item.title?.trim()?.take(300)?.ifEmpty { item.contentID } ?: item.contentID
    return WatchEvent(
        id = item.id,
        contentId = item.contentID,
        title = title,
        kind = if (episode) "episode" else "movie",
        seriesTitle = if (episode) title else null,
        season = seasonEpisode?.first,
        episode = seasonEpisode?.second,
        startedAt = item.startedAt,
        positionSeconds = 0.0,
        durationSeconds = 0.0,
        completed = item.completed ?: true,
        source = WatchEvent.SOURCE_KRONIX,
        syncedToTrakt = true,
        syncedToKronix = true,
    )
}

internal fun kronixEventFromFeed(event: KronixFeedEvent): WatchEvent? {
    if (event.id.isEmpty() || event.contentID.isEmpty()) return null
    val seasonEpisode = KronixEventRules.seasonEpisode(event.contentID)
    val episode = event.kind == "episode" || seasonEpisode != null
    val title = event.title.trim().take(300).ifEmpty { event.contentID }
    return WatchEvent(
        id = event.id,
        contentId = event.contentID,
        title = title,
        kind = if (episode) "episode" else "movie",
        seriesTitle = if (episode) title else null,
        season = seasonEpisode?.first,
        episode = seasonEpisode?.second,
        startedAt = event.startedAt,
        positionSeconds = event.positionSeconds,
        durationSeconds = event.durationSeconds,
        completed = event.completed,
        source = WatchEvent.SOURCE_KRONIX,
        syncedToTrakt = true,
        syncedToKronix = true,
    )
}

/**
 * Houdt de Kronix-koppeling bij voor de hele app (Apple: `KronixHistorySync` + `KronixLibrarySync`,
 * Google TV: `KronixViewModel` + `KronixHistorySync` + `KronixLibrarySync`):
 *
 * - **Koppelen** met de koppelcode op telefoon of computer; de tokens gaan in de kluis.
 * - **Geschiedenis** in twee richtingen: eigen kijkbeurten gaan via de wachtrij naar Kronix, wat
 *   Kronix van de website of een ander toestel weet komt hier in de geschiedenis en in "Verder kijken".
 * - **Favorieten, kijklijst en cijfers**: wat Kronix heeft komt terug; wijzigingen van dit toestel
 *   gaan als wachtrij-item naar Kronix. Alleen titels met een TMDB-id passen in Kronix.
 * - **Live**: één cursor volgt `changes`; een wijziging op een ander toestel staat er binnen
 *   seconden. "Nu synchroniseren" is ook de herstelknop: hele ronde en een nieuwe cursor.
 *
 * Op Windows is Kronix geen vervanging van de bestanden maar een synchronisatie ernaast: de
 * geschiedenis (`history.json`, `progress.json`) en de lijsten op deze pc blijven staan, zodat
 * ontkoppelen niets weggooit. Netwerkaanroepen lopen op de IO-draad.
 */
class KronixController(
    val store: KronixStore = KronixStore(),
    private val device: KronixDevice = KronixDevice(store.path.resolveSibling("kronix-device.json")),
    private val historyStore: WatchHistoryStore,
    private val progressStore: WatchProgressStore,
    private val favorites: SavedTitlesStore,
    private val watchlist: SavedTitlesStore,
    private val ratings: TitleRatingsStore,
    val outbox: KronixOutbox = KronixOutbox(store.path.resolveSibling("kronix-outbox.json")),
    private val clock: () -> Long = System::currentTimeMillis,
    private val api: KronixApi = KronixClient(store.tokenStorage, device),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    /** Eigen artwork per titel ("Ander beeld"); `null` in tests zonder artwork-store. */
    private val artwork: ArtworkOverrideStore? = null,
    /** Verborgen titels (`VeyraHiddenTitles`), in twee richtingen met Kronix' `hidden`-rijen. */
    private val hiddenTitles: HiddenTitlesStore? = null,
    /** Het kijkdagboek (`JournalStore`), in twee richtingen met Kronix' `note`-rijen. */
    private val journal: com.veyra.windows.data.personal.JournalStore? = null,
    /** De collecties (`CollectionsStore`), in twee richtingen met Kronix' `collection`/`collectionEntry`-rijen. */
    private val collections: com.veyra.windows.data.personal.CollectionsStore? = null,
    /** De podcasts (`PodcastStore`), in twee richtingen met Kronix' `podcast`- en `podcastfeed`-rijen. */
    private val podcasts: com.veyra.windows.data.podcast.PodcastStore? = null,
    /** De muziekvideolijsten (`MusicVideoStore`), in twee richtingen met Kronix' `list`/`listEntry` (clips). */
    private val musicVideos: com.veyra.windows.data.musicvideo.MusicVideoStore? = null,
) {
    val configured: Boolean get() = api.isConfigured
    var linked by mutableStateOf(store.isLinked)
        private set
    /** De korte id en naam van deze pc, zoals Kronix en de gedeelde wachtrij ze kennen. */
    val deviceID: String get() = device.id()
    val deviceName: String get() = device.name()

    /**
     * De eigen beeldkeuzes (poster, achtergrond, kaart, clearlogo) in twee richtingen met Kronix
     * (Apple: `KronixArtworkSync`). De wachtrij van [outbox] bewaart wat dit toestel koos; een ronde
     * leest de `artwork`-rijen van Kronix en stuurt wat hier nog niet bekend is.
     */
    private val artworkSync: KronixArtworkSync? = artwork?.let { overrides ->
        KronixArtworkSync(
            api = api,
            artwork = overrides,
            outbox = outbox,
            statePath = store.path.resolveSibling("kronix-artwork.json"),
            clock = clock,
            scope = scope,
            active = { linked },
            onQueued = {
                pendingOutbox = outbox.pendingCount()
                scheduleFlush(1_200L)
            },
        )
    }

    /**
     * Het kijkdagboek in twee richtingen met Kronix (Apple: `KronixJournalSync`): notities staan als
     * `note`-rijen in de bibliotheek van het standaardprofiel.
     */
    private val journalSync: KronixJournalSync? = journal?.let { store ->
        KronixJournalSync(
            api = api,
            journal = store,
            outbox = outbox,
            account = { this.store.readTokens()?.profileID },
            clock = clock,
            scope = scope,
            active = { linked },
            onQueued = {
                pendingOutbox = outbox.pendingCount()
                scheduleFlush(1_200L)
            },
        )
    }

    /**
     * De collecties in twee richtingen met Kronix (Apple: `KronixCollectionSync`). Wat Kronix heeft
     * vervangt de collecties op deze pc; een eigen wijziging gaat via de wachtrij terug.
     */
    private val collectionSync: KronixCollectionSync? = collections?.let { store ->
        KronixCollectionSync(
            api = api,
            collections = store,
            outbox = outbox,
            statePath = store.path.resolveSibling("kronix-collections.json"),
            clock = clock,
            scope = scope,
            active = { linked },
            onQueued = {
                pendingOutbox = outbox.pendingCount()
                scheduleFlush(1_200L)
            },
        )
    }

    /** Podcasts in twee richtingen met Kronix (Apple: `KronixPodcastSync`): voortgang en abonnementen. */
    private val podcastSync: KronixPodcastSync? = podcasts?.let { store ->
        KronixPodcastSync(
            api = api,
            store = store,
            outbox = outbox,
            clock = clock,
            scope = scope,
            active = { linked },
            onQueued = {
                pendingOutbox = outbox.pendingCount()
                scheduleFlush(1_200L)
            },
        )
    }

    /** Muziekvideolijsten in twee richtingen met Kronix (Apple: `KronixListSync` voor clips). */
    private val musicVideoSync: KronixMusicVideoSync? = musicVideos?.let { store ->
        KronixMusicVideoSync(
            api = api,
            store = store,
            outbox = outbox,
            statePath = store.path.resolveSibling("kronix-musicvideo-lists.json"),
            clock = clock,
            scope = scope,
            active = { linked },
            onQueued = {
                pendingOutbox = outbox.pendingCount()
                scheduleFlush(1_200L)
            },
        )
    }

    /**
     * Delen met Kronix (Apple: `KronixSocialStore`) op dezelfde client en kluis. `null` alleen in
     * tests met een namaak-API zonder sociale routes.
     */
    val social: KronixSocialController? = (api as? KronixSocialApi)?.let { socialApi ->
        KronixSocialController(
            api = socialApi,
            active = { linked },
            prefs = KronixSocialPrefs(store.path.resolveSibling("kronix-social.json")),
            now = clock,
        )
    }
    var busy by mutableStateOf(false)
        private set
    var code by mutableStateOf<KronixDeviceCode?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var syncing by mutableStateOf(false)
        private set
    var lastSync by mutableStateOf(store.lastSync().takeIf { it > 0L })
        private set
    var pendingOutbox by mutableStateOf(outbox.pendingCount())
        private set

    /**
     * Wat Kronix zegt over "bekeken": films en afgekeken series, begonnen series en hoeveel
     * afleveringen er nog open staan (Apple: `KronixWatchedMirror.keys`). Bron voor de
     * kijkstand op posters en afleveringen naast de eigen geschiedenis en Trakt.
     */
    var watchedKeys by mutableStateOf(KronixWatchedKeys())
        private set

    /**
     * De rails van Kronix' startpagina (Apple: `KronixHomeRails`): verder kijken en volgende
     * aflevering, met het seizoensmerkteken ("premiere"/"finale") per titel.
     */
    var homeRails by mutableStateOf(KronixHomeRails())
        private set

    /**
     * De eigen lijsten bij Kronix (Apple: `VeyraKronixLists`), met wat erop staat. Alleen in het geheugen:
     * `pullLibrary` vult ze uit de `list`- en `listEntry`-rijen van Kronix en wijzigingen van dit toestel
     * gaan via de wachtrij terug.
     */
    var lists by mutableStateOf<List<KronixList>>(emptyList())
        private set
    /**
     * De agenda van Kronix voor de komende veertien dagen (Apple: `KronixClient.calendar`),
     * met wat je nog niet zag. Bron voor "Binnenkort" op Home.
     */
    var calendar by mutableStateOf<List<KronixCalendarRow>>(emptyList())
        private set

    private var listsLoaded = false
    private val rawListValues = HashMap<String, JSONObject>()
    private val rawEntryValues = HashMap<String, JSONObject>()

    /** Roept de app aan als er van buitenaf iets in de geschiedenis of lijsten veranderde (voor hertekenen). */
    var onDataChanged: () -> Unit = {}

    val profileName: String? get() = store.displayName(store.readTokens()?.profileName)

    private var linkCancelled = false
    private val syncLock = Mutex()
    private var scheduledFlush: Job? = null
    private val lastPositionSent = HashMap<String, Long>()

    private fun failureText(error: Throwable): String = when (error) {
        is KronixException -> error.message ?: "Kronix gaf geen antwoord."
        is UnknownHostException, is ConnectException -> "Geen verbinding met Kronix. Controleer je netwerk en probeer het opnieuw."
        is SocketTimeoutException -> "Kronix reageert niet op tijd. Probeer het later opnieuw."
        else -> error.message?.takeIf { it.isNotBlank() } ?: "De Kronix-koppeling lukte niet."
    }

    fun changeMessage(text: String?) {
        message = text
    }

    fun cancelLink() {
        linkCancelled = true
        if (!linked) code = null
        message = null
    }

    private fun refreshLinkState() {
        linked = store.isLinked
    }

    /**
     * Start de koppelcode-flow: vraagt een code op, toont hem en wacht tot de kijker hem goedkeurt.
     * Daarna staan de tokens in de kluis en volgt meteen een volledige ronde. Suspenderend; vanaf een UI-scope.
     */
    suspend fun link() {
        if (linked || busy) return
        if (!configured) {
            message = "Kronix is niet ingesteld in deze bouw van Veyra."
            return
        }
        busy = true
        linkCancelled = false
        message = null
        code = null
        var success = false
        try {
            val requested = withContext(Dispatchers.IO) { api.deviceCode() }
            if (!linkCancelled) {
                code = requested
                var interval = requested.interval.coerceAtLeast(2)
                val deadline = clock() + requested.expiresIn.coerceAtLeast(60) * 1000L
                while (!linkCancelled && clock() < deadline) {
                    delay(interval * 1000L)
                    if (linkCancelled) break
                    val tokens = try {
                        withContext(Dispatchers.IO) { api.pollDeviceToken(requested) }
                    } catch (e: KronixException) {
                        if (e.status == 429) {
                            interval += 5
                            continue
                        }
                        throw e
                    }
                    if (tokens != null) {
                        store.saveTokens(tokens)
                        store.saveCursor(null)
                        store.saveLastSync(0L)
                        store.setLibrarySeeded(false)
                        refreshLinkState()
                        lastSync = null
                        message = "Gekoppeld met Kronix."
                        success = true
                        break
                    }
                }
                if (!success && !linkCancelled) message = "De koppelcode is verlopen. Vraag een nieuwe aan."
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            message = failureText(error)
        } finally {
            code = null
            busy = false
        }
        if (success) {
            sync(full = true, silent = true)
            social?.scheduleRefresh()
        }
    }

    /** Verbreekt de koppeling. De lokale geschiedenis en lijsten van deze pc blijven staan. */
    suspend fun disconnect() {
        cancelLink()
        withContext(Dispatchers.IO) { runCatching { api.signOut() } }
        store.clearTokens()
        store.saveCursor(null)
        store.saveLastSync(0L)
        store.setLibrarySeeded(false)
        outbox.clear()
        pendingOutbox = 0
        lastSync = null
        lastPositionSent.clear()
        watchedKeys = KronixWatchedKeys()
        homeRails = KronixHomeRails()
        calendar = emptyList()
        clearLists()
        runCatching { artworkSync?.reset() }
        runCatching { collectionSync?.reset() }
        runCatching { podcastSync?.reset() }
        runCatching { musicVideoSync?.reset() }
        refreshLinkState()
        social?.reset()
        message = "Kronix is ontkoppeld."
    }

    /** Kronix weigert het token (ingetrokken of verlopen): de koppeling is voorbij en moet opnieuw. */
    private suspend fun handleDenied() {
        runCatching { api.signOut() }
        store.clearTokens()
        store.saveCursor(null)
        store.saveLastSync(0L)
        // De wachtrij hoort bij het oude token: na een weigering is alles erin nog voor hetzelfde
        // (verlopen) profiel bedoeld. Laten staan zou na het opnieuw koppelen oude wijzigingen
        // wegsturen naar wie het account nu gebruikt.
        outbox.clear()
        pendingOutbox = 0
        lastPositionSent.clear()
        watchedKeys = KronixWatchedKeys()
        homeRails = KronixHomeRails()
        calendar = emptyList()
        clearLists()
        runCatching { artworkSync?.reset() }
        runCatching { collectionSync?.reset() }
        runCatching { podcastSync?.reset() }
        runCatching { musicVideoSync?.reset() }
        refreshLinkState()
        lastSync = null
        social?.reset()
        message = "De Kronix-koppeling is verlopen. Koppel opnieuw."
    }

    /** "Nu synchroniseren": hele ronde en een nieuwe cursor. */
    fun syncNow() {
        scope.launch { sync(full = true) }
    }

    /**
     * Eén ronde: gebeurtenissen, voortgang, favorieten, kijklijst en cijfers lezen en versturen.
     * Met [full] wordt ook de kop van de live feed opnieuw gevraagd en de hele geschiedenis gelopen.
     */
    suspend fun sync(full: Boolean = true, silent: Boolean = false) {
        // Na een verbinding die op een ander spoor de tokens bewaarde (of in een test) kan de koppelstand
        // vers zijn; de bewaarde tokens zijn dan de bron.
        refreshLinkState()
        if (!linked) return
        syncLock.withLock {
            syncing = true
            try {
                withContext(Dispatchers.IO) { runCycle(full) }
                val now = clock()
                store.saveLastSync(now)
                lastSync = now
                pendingOutbox = outbox.pendingCount()
                if (!silent) message = "Gesynchroniseerd met Kronix."
                onDataChanged()
                if (full) social?.scheduleRefresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: KronixException) {
                if (error.denied) handleDenied() else if (!silent) message = failureText(error)
                pendingOutbox = outbox.pendingCount()
            } catch (error: Exception) {
                if (!silent) message = failureText(error)
                pendingOutbox = outbox.pendingCount()
            } finally {
                syncing = false
            }
        }
    }

    private suspend fun runCycle(full: Boolean) {
        var head: Long? = null
        if (full) {
            val latest = try {
                api.changes(after = null)
            } catch (e: KronixException) {
                if (e.denied) throw e
                null
            }
            head = latest?.nextCursor
        }
        pullHistory()
        // Meteen na de geschiedenis: wat Kronix als "bekeken" rekent, met de uitgezonden
        // afleveringen erbij (Apple: `KronixHistorySync.cycle` → `client.watchedKeys()`).
        // Faalt dit, dan blijft de ronde gewoon slagen en telt wat de geschiedenis al weet.
        runCatching { pullWatchedKeys() }
        // De rails van Kronix' startpagina (seizoensmerken op de kaarten); faalt dit, dan blijft
        // de ronde gewoon slagen en blijft wat er stond staan.
        runCatching { pullHomeRails() }
        runCatching { pullCalendar() }
        pullProgress()
        pullLibrary()
        // Het kijkdagboek: lezen, samenvoegen met dit toestel en hier nieuwere notities in de wachtrij.
        runCatching { journalSync?.refresh() }
        // Eigen artwork per titel: lezen en wat alleen hier staat versturen (Apple: `KronixArtworkSync.cycle`).
        // Faalt dit (bijvoorbeeld een afgekeurde rij), dan loopt de rest van de ronde gewoon door.
        runCatching { artworkSync?.cycle() }
        // Collecties: lezen en wat alleen hier staat eenmalig aanbieden (Apple: `KronixCollectionSync.cycle`).
        runCatching { collectionSync?.cycle() }
        // Podcasts: voortgang en abonnementen lezen en wat hier nieuwer of nieuw is aanbieden.
        runCatching { podcastSync?.cycle() }
        // Muziekvideolijsten: lezen en wat hier al stond eenmalig aanbieden.
        runCatching { musicVideoSync?.cycle() }
        queueLocalHistory()
        flushEvents()
        flushRemovals()
        flushLibrary()
        if (full && head != null) store.saveCursor(head)
    }

    // MARK: - Lezen

    private suspend fun pullWatchedKeys() {
        val keys = api.watchedKeys()
        watchedKeys = keys
    }

    private suspend fun pullHomeRails() {
        val rails = api.homeRails() ?: return
        homeRails = rails
    }

    /** De agenda van Kronix voor vandaag tot veertien dagen verder (Apple: `kronixUpcoming(days: 14)`). */
    private suspend fun pullCalendar() {
        val today = java.time.LocalDate.now()
        val end = today.plusDays(14)
        calendar = api.calendar(today.toString(), end.toString())
    }

    private suspend fun pullHistory(): Int {
        var before: String? = null
        var added = 0
        val existing = historyStore.all()
        val known = existing.mapTo(HashSet()) { it.id }
        // Een eigen kijkbeurt gaat met een vaste UUID naar Kronix (`KronixEventRules.serverId`);
        // komt hij via de geschiedenis terug, dan is dat dezelfde beurt en geen tweede regel.
        val knownServerIds = existing.mapTo(HashSet()) { KronixEventRules.serverId(it.id) }
        for (page in 0 until MAX_HISTORY_PAGES) {
            val (items, next) = api.history(before, 500)
            val events = items.mapNotNull { kronixEventFromHistory(it) }
            val fresh = events.filter { it.id !in known && it.id !in knownServerIds }
            if (fresh.isNotEmpty()) {
                historyStore.merge(fresh)
                known += fresh.map { it.id }
                knownServerIds += fresh.map { KronixEventRules.serverId(it.id) }
                added += fresh.size
            }
            // Niet alleen de nieuwe regels: ook wat al in de geschiedenis stond van een andere
            // versie (vóór de voortgangsregistratie) geeft zijn afleveringen en films hun vink.
            markCompletedInProgress(events)
            before = next ?: break
            if (page > 0 && fresh.isEmpty()) break
            if (events.isEmpty()) break
        }
        return added
    }

    /** Voltooide kijkbeurten uit Kronix geven de afleveringen en films ook hun vink in de voortgang. */
    private fun markCompletedInProgress(events: List<WatchEvent>) {
        val rows = events.filter { it.completed }.mapNotNull { event ->
            event.contentId.takeIf { it.startsWith("tmdb:") }?.let { id ->
                RemoteCompletion(
                    contentId = id,
                    title = event.title,
                    updatedAt = event.startedAt,
                )
            }
        }
        progressStore.applyRemoteCompleted(rows)
    }

    private suspend fun pullProgress() {
        val rows = api.progress(200)
        for (row in rows) {
            if (row.deleted) {
                // Een gewiste voortgangsregel ("Voortgang resetten" op een ander toestel) haalt de
                // tussenstand weg die Kronix hier eerder neerzette.
                progressStore.applyRemote(
                    contentId = row.contentID,
                    title = row.title,
                    percent = null,
                    completed = false,
                    updatedAt = row.updatedAt,
                    deleted = true,
                )
                continue
            }
            progressStore.applyRemote(
                contentId = row.contentID,
                title = row.title,
                percent = row.percent,
                completed = row.completed,
                updatedAt = row.updatedAt,
                // Kronix stuurt de poster en achtergrond mee als `/art/...`: zonder deze bleef een
                // titel die je op een ander toestel bekeek in "Verder kijken" zonder beeld staan.
                posterUrl = KronixSocialRule.posterUrl(row.poster),
                backdropUrl = KronixSocialRule.posterUrl(row.backdrop),
            )
        }
    }

    /**
     * Favorieten, kijklijst en cijfers: de eerste keer na het koppelen gaat wat al op deze pc stond
     * eenmalig mee; daarna komt wat Kronix heeft terug met de nog niet bevestigde wijzigingen erbovenop.
     */
    private suspend fun pullLibrary() {
        seedLibraryOnce()
        val pending = outbox.pendingLibrary()
        applyFavorites(api.libraryRows("favorite"), pending)
        applyWatchlist(api.libraryRows("watchlist"), pending)
        applyRatings(api.libraryRows("rating"), pending)
        applyLists(api.libraryRows("list"), api.libraryRows("listEntry"), pending)
        applyHidden(api.libraryRows("hidden"), pending)
    }

    /** Alleen de lijsten opnieuw lezen (na een wijziging in de live feed), zonder de geschiedenis. */
    private suspend fun refreshLibraryOnly(kinds: Set<String>) {
        seedLibraryOnce()
        val pending = outbox.pendingLibrary()
        applyFavorites(api.libraryRows("favorite"), pending)
        applyWatchlist(api.libraryRows("watchlist"), pending)
        applyRatings(api.libraryRows("rating"), pending)
        applyLists(api.libraryRows("list"), api.libraryRows("listEntry"), pending)
        applyHidden(api.libraryRows("hidden"), pending)
        if ("note" in kinds) runCatching { journalSync?.refresh() }
        if ("artwork" in kinds) runCatching { artworkSync?.refresh() }
        if ("collection" in kinds || "collectionEntry" in kinds) runCatching { collectionSync?.refresh() }
        if ("podcast" in kinds || "podcastfeed" in kinds) runCatching { podcastSync?.refresh() }
        if ("list" in kinds || "listEntry" in kinds) runCatching { musicVideoSync?.refresh() }
        flushLibrary()
        pendingOutbox = outbox.pendingCount()
    }

    private fun seedLibraryOnce() {
        if (store.librarySeeded()) return
        val changes = ArrayList<KronixLibraryChange>()
        for (entry in favorites.all()) {
            val ref = entryRef(entry) ?: continue
            changes += favoriteChange("favorite", ref, entry.title, entry.posterUrl, entry.year, entry.addedAt, present = true)
        }
        for (entry in watchlist.all()) {
            val ref = entryRef(entry) ?: continue
            changes += favoriteChange("watchlist", ref, entry.title, entry.posterUrl, entry.year, entry.addedAt, present = true)
        }
        for ((key, rating) in ratings.all()) {
            val ref = kronixRefOfKey(key) ?: continue
            changes += KronixLibraryChange("rating", ref.contentId, "", rating.value, rating.ratedAt, deleted = false)
        }
        // Verborgen titels gaan bij de eerste ronde mee, zodat de website en de Kronix-app ze ook weglaten.
        hiddenTitles?.hiddenTitles()?.forEach { entry ->
            changes += KronixLibraryChange("hidden", entry.key, entry.title.take(200), null, clock(), deleted = false)
        }
        if (changes.isNotEmpty()) outbox.addLibrary(changes)
        store.setLibrarySeeded(true)
    }

    private fun entryRef(entry: SavedTitle): KronixRef? {
        val id = entry.tmdbId?.takeIf { it > 0 } ?: return null
        return KronixRef(id, entry.isMovie)
    }

    private fun favoriteChange(
        kind: String,
        ref: KronixRef,
        title: String,
        poster: String?,
        year: Int?,
        at: Long,
        present: Boolean,
    ): KronixLibraryChange {
        val value = JSONObject()
            .put("title", title.take(200))
            .put("type", if (ref.isMovie) "movie" else "show")
        poster?.takeIf { it.startsWith("https://") }?.let { value.put("poster", it) }
        year?.let { value.put("year", it) }
        return KronixLibraryChange(
            kind = kind,
            contentID = ref.contentId,
            title = title.take(200),
            score = null,
            updatedAt = at,
            deleted = !present,
            valueJSON = value.toString(),
        )
    }

    private fun savedFromRow(row: KronixLibraryRow, ref: KronixRef): SavedTitle? {
        val value = runCatching { JSONObject(row.valueJSON) }.getOrDefault(JSONObject())
        val title = row.title.ifEmpty { value.optString("title", "") }.trim().take(300)
        if (title.isEmpty()) return null
        // Kronix geeft posters als pad op de eigen server (`/art/w342/...`); alleen een volledig
        // https-adres kan getoond worden, dus een relatief pad wordt tegen het serveradres opgelost.
        val poster = listOfNotNull(row.poster, value.optString("poster").takeIf { it.isNotBlank() })
            .firstNotNullOfOrNull { KronixSocialRule.posterUrl(it)?.takeIf { url -> url.startsWith("https://") } }
        return SavedTitle(
            id = TitleKey.make(ref.id, ref.isMovie, title),
            title = title,
            isMovie = ref.isMovie,
            tmdbId = ref.id,
            posterUrl = poster,
            year = value.optString("year", "").take(4).toIntOrNull(),
            addedAt = row.updatedAt,
        )
    }

    /** Houdt de poster en de extra gegevens van wat al lokaal stond als Kronix die rij zonder beeld teruggeeft. */
    private fun keepLocalDetails(saved: SavedTitle, prior: SavedTitle?): SavedTitle {
        if (prior == null) return saved
        return saved.copy(
            imdbId = saved.imdbId ?: prior.imdbId,
            posterUrl = saved.posterUrl ?: prior.posterUrl,
            backdropUrl = saved.backdropUrl ?: prior.backdropUrl,
            year = saved.year ?: prior.year,
            rating = saved.rating ?: prior.rating,
            genreIds = saved.genreIds.ifEmpty { prior.genreIds },
        )
    }

    private fun applyFavorites(rows: List<KronixLibraryRow>, pending: List<KronixLibraryChange>) {
        val local = favorites.all().associateBy { it.id }
        val entries = HashMap<String, SavedTitle>()
        for (row in rows) {
            val ref = kronixParseContentId(row.contentID) ?: continue
            val saved = savedFromRow(row, ref) ?: continue
            entries[saved.id] = keepLocalDetails(saved, local[saved.id])
        }
        for (change in pending.filter { it.kind == "favorite" }) {
            val ref = kronixParseContentId(change.contentID) ?: continue
            val key = TitleKey.make(ref.id, ref.isMovie, "")
            if (change.deleted) {
                entries.remove(key)
            } else {
                val existing = entries[key] ?: local[key]
                val title = change.title.ifEmpty { existing?.title.orEmpty() }.ifEmpty { ref.id.toString() }
                val value = runCatching { JSONObject(change.valueJSON ?: "{}") }.getOrDefault(JSONObject())
                val poster = value.optString("poster", "").takeIf { it.startsWith("https://") }
                entries[key] = existing?.copy(title = title.take(300)) ?: SavedTitle(
                    id = key,
                    title = title.take(300),
                    isMovie = ref.isMovie,
                    tmdbId = ref.id,
                    posterUrl = poster,
                    year = value.optString("year", "").take(4).toIntOrNull(),
                    addedAt = change.updatedAt,
                )
            }
        }
        favorites.replaceTmdbEntries(entries.values.toList())
    }

    private fun applyWatchlist(rows: List<KronixLibraryRow>, pending: List<KronixLibraryChange>) {
        val local = watchlist.all().associateBy { it.id }
        val entries = HashMap<String, SavedTitle>()
        for (row in rows) {
            val ref = kronixParseContentId(row.contentID) ?: continue
            val saved = savedFromRow(row, ref) ?: continue
            entries[saved.id] = keepLocalDetails(saved, local[saved.id])
        }
        for (change in pending.filter { it.kind == "watchlist" }) {
            val ref = kronixParseContentId(change.contentID) ?: continue
            val key = TitleKey.make(ref.id, ref.isMovie, "")
            if (change.deleted) {
                entries.remove(key)
            } else {
                val existing = entries[key] ?: local[key]
                val title = change.title.ifEmpty { existing?.title.orEmpty() }.ifEmpty { ref.id.toString() }
                val value = runCatching { JSONObject(change.valueJSON ?: "{}") }.getOrDefault(JSONObject())
                val poster = value.optString("poster", "").takeIf { it.startsWith("https://") }
                entries[key] = existing?.copy(title = title.take(300)) ?: SavedTitle(
                    id = key,
                    title = title.take(300),
                    isMovie = ref.isMovie,
                    tmdbId = ref.id,
                    posterUrl = poster,
                    year = value.optString("year", "").take(4).toIntOrNull(),
                    addedAt = change.updatedAt,
                )
            }
        }
        watchlist.replaceTmdbEntries(entries.values.toList())
    }

    private fun applyRatings(rows: List<KronixLibraryRow>, pending: List<KronixLibraryChange>) {
        val values = HashMap<String, TitleRating>()
        for (row in rows) {
            val ref = kronixParseContentId(row.contentID) ?: continue
            val score = row.score ?: continue
            if (score !in TitleRatingsStore.RANGE) continue
            values[TitleKey.make(ref.id, ref.isMovie, "")] = TitleRating(score, row.updatedAt)
        }
        for (change in pending.filter { it.kind == "rating" }) {
            val ref = kronixParseContentId(change.contentID) ?: continue
            val key = TitleKey.make(ref.id, ref.isMovie, "")
            if (change.deleted) {
                values.remove(key)
            } else {
                change.score?.takeIf { it in TitleRatingsStore.RANGE }?.let { values[key] = TitleRating(it, change.updatedAt) }
            }
        }
        ratings.replaceTmdbRatings(values)
    }

    /** Verborgen titels: Kronix is de bron zodra die gekoppeld is; wachtende wijzigingen van dit toestel winnen. */
    private fun applyHidden(rows: List<KronixLibraryRow>, pending: List<KronixLibraryChange>) {
        val store = hiddenTitles ?: return
        val keys = HashSet<String>()
        for (row in rows) {
            if (row.contentID.isNotBlank()) keys += row.contentID
        }
        for (change in pending.filter { it.kind == "hidden" }) {
            val key = change.contentID
            if (key.isBlank()) continue
            if (change.deleted) keys.remove(key) else keys.add(key)
        }
        store.replaceFromKronix(keys)
    }

    // MARK: - Schrijven vanaf dit toestel

    /** Een lokale kijkbeurt die nog niet weg is gaat in de wachtrij; wat niet voor Kronix bestemd is telt als afgehandeld. */
    private fun queueLocalHistory() {
        val unsynced = historyStore.unsyncedForKronix()
        if (unsynced.isEmpty()) return
        val sendable = unsynced.filter { KronixEventRules.shouldSend(it) }
        val skipped = unsynced.filterNot { KronixEventRules.shouldSend(it) }.map { it.id }.toSet()
        if (skipped.isNotEmpty()) historyStore.markSyncedToKronix(skipped)
        if (sendable.isNotEmpty()) outbox.addEvents(sendable)
        pendingOutbox = outbox.pendingCount()
    }

    /**
     * Stuurt in porties van 500. Een ongeldige regel weigert de portie: die regels laten we weg
     * (ze kunnen nooit slagen) en de rest gaat alsnog. Een netwerkfout stopt de ronde; wat dan nog
     * in de wachtrij staat gaat de volgende keer opnieuw mee, en een bekende `id` telt als dubbel.
     */
    private suspend fun deliverEvents(events: List<WatchEvent>): Set<String> {
        val delivered = HashSet<String>()
        var index = 0
        while (index < events.size) {
            val chunk = events.subList(index, minOf(index + 500, events.size))
            index += chunk.size
            var batch = chunk.toList()
            repeat(3) {
                if (batch.isEmpty()) return@repeat
                try {
                    api.pushEvents(batch)
                    delivered += batch.map { it.id }
                    batch = emptyList()
                } catch (e: KronixException) {
                    if (e.invalidIndexes.isEmpty()) throw e
                    val drop = e.invalidIndexes.toSet()
                    delivered += batch.filterIndexed { i, _ -> i in drop }.map { it.id }
                    batch = batch.filterIndexed { i, _ -> i !in drop }
                    if (batch.isEmpty()) return@repeat
                }
            }
        }
        return delivered
    }

    private suspend fun flushEvents() {
        val waiting = outbox.pendingEvents().sortedBy { it.startedAt }
        if (waiting.isEmpty()) return
        val delivered = deliverEvents(waiting)
        outbox.removeEvents(delivered)
        historyStore.markSyncedToKronix(delivered)
        pendingOutbox = outbox.pendingCount()
    }

    private suspend fun flushRemovals() {
        val waiting = outbox.pendingRemovals().sortedBy { it.at }
        for (removal in waiting) {
            try {
                api.removeFromHistory(removal.contentID, removal.at)
            } catch (e: KronixException) {
                // Deze wissing neemt Kronix nooit aan; ze mag de volgende niet tegenhouden.
                if (e.status != 400) throw e
            }
            outbox.removeRemovals(listOf(removal))
        }
        pendingOutbox = outbox.pendingCount()
    }

    private suspend fun flushLibrary() {
        val waiting = outbox.pendingLibrary()
        if (waiting.isEmpty()) return
        for (chunk in waiting.chunked(500)) {
            try {
                api.pushLibrary(chunk)
                outbox.removeLibrary(chunk)
                // Een verberging die bij Kronix is aangekomen hoeft niet meer als onverzonden te
                // blijven staan (Apple: `VeyraHiddenTitles.clearUnsent`).
                chunk.filter { it.kind == "hidden" && !it.deleted }
                    .forEach { hiddenTitles?.clearUnsent(it.contentID) }
            } catch (e: KronixException) {
                if (e.invalidIndexes.isEmpty()) throw e
                // Een regel die Kronix nooit aanneemt gaat eruit, anders houdt ze de hele rij tegen.
                outbox.removeLibrary(e.invalidIndexes.mapNotNull { chunk.getOrNull(it) })
            }
        }
        pendingOutbox = outbox.pendingCount()
    }

    /** Wat er na een kijkbeurt of een wijziging in een lijst meteen weg moet, zonder de hele geschiedenis te lezen. */
    suspend fun flushPending() {
        if (!linked) return
        syncLock.withLock {
            try {
                withContext(Dispatchers.IO) {
                    queueLocalHistory()
                    flushEvents()
                    flushRemovals()
                    flushLibrary()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: KronixException) {
                if (error.denied) handleDenied()
            } catch (_: Exception) {
                // Geen verbinding: de wachtrij blijft staan voor de volgende keer.
            } finally {
                pendingOutbox = outbox.pendingCount()
            }
        }
    }

    private fun scheduleFlush(delayMs: Long = 1_500L) {
        if (!linked) return
        scheduledFlush?.cancel()
        scheduledFlush = scope.launch {
            delay(delayMs)
            runCatching { flushPending() }
        }
    }

    /** De speler stopte met afspelen of keek een titel uit: de kijkbeurt en de voortgang gaan de deur uit. */
    fun onWatchStopped() {
        scheduleFlush()
    }

    /** De gebruiker wiste de geschiedenis op deze pc: bij Kronix gaat de hele geschiedenis ook weg. */
    fun onHistoryCleared() {
        if (!linked) return
        outbox.addRemoval("*", clock())
        pendingOutbox = outbox.pendingCount()
        scheduleFlush(1_000L)
    }

    /** "Verder kijken" op een ander toestel: de plek waar je bent gestopt, als tussenstand. */
    fun publishPosition(contentId: String, title: String, percent: Double) {
        if (!linked) return
        if (!contentId.startsWith("tmdb:")) return
        if (!percent.isFinite() || percent < 3.0 || percent >= 90.0) return
        val now = clock()
        lastPositionSent[contentId]?.let { if (now - it < 30_000L) return }
        lastPositionSent[contentId] = now
        scope.launch {
            try {
                withContext(Dispatchers.IO) { api.scrobblePause(contentId, title, percent.coerceIn(0.0, 100.0)) }
            } catch (e: KronixException) {
                if (e.denied) handleDenied()
            } catch (_: Exception) {
                // Geen verbinding: de volgende ronde stuurt de voortgang opnieuw.
            }
        }
    }

    /** Een hartje dat aan of uit ging. */
    fun onFavorite(item: CatalogItem, present: Boolean) {
        val ref = kronixRefOf(item) ?: return
        val entry = SavedTitle.of(item, clock())
        queueLibrary(favoriteChange("favorite", ref, entry.title, entry.posterUrl, entry.year, clock(), present))
    }

    /** De kijklijst: toevoegen of eraf halen. */
    fun onWatchlist(item: CatalogItem, present: Boolean) {
        val ref = kronixRefOf(item) ?: return
        val entry = SavedTitle.of(item, clock())
        queueLibrary(favoriteChange("watchlist", ref, entry.title, entry.posterUrl, entry.year, clock(), present))
    }

    /**
     * De kijklijst is herordend (Apple: `VeyraTitleWatchlist.move`): de titels die verschoven zijn
     * gaan met hun nieuwe tijdstip naar Kronix, dat daar de volgorde mee bepaalt.
     */
    fun onWatchlistMoved(changed: List<SavedTitle>) {
        val changes = changed.mapNotNull { entry ->
            val ref = entryRef(entry) ?: return@mapNotNull null
            favoriteChange("watchlist", ref, entry.title, entry.posterUrl, entry.year, entry.addedAt, present = true)
        }
        if (changes.isEmpty() || !linked) return
        outbox.addLibrary(changes)
        pendingOutbox = outbox.pendingCount()
        scheduleFlush(1_200L)
    }

    /**
     * Een titel verborgen in Verder kijken/Binnenkort (Apple: `VeyraHiddenTitles.pushToKronix`).
     * Zonder koppeling blijft de keuze lokaal en wordt ze als onverzonden bewaard, zodat een
     * volgende ronde van Kronix haar niet wist.
     */
    fun onHidden(key: String, title: String?) {
        if (!linked) {
            hiddenTitles?.markUnsent(key)
            return
        }
        queueLibrary(KronixLibraryChange("hidden", key, title.orEmpty().take(200), null, clock(), deleted = false))
    }

    /** "Weer tonen": de `hidden`-rij verdwijnt ook bij Kronix (Apple: `VeyraHiddenTitles.unhideInKronix`). */
    fun onUnhidden(key: String) {
        if (!linked) return
        queueLibrary(KronixLibraryChange("hidden", key, "", null, clock(), deleted = true))
    }

    /**
     * "Markeer als niet bekeken" voor een film, een seizoen of een hele serie: elke aflevering die
     * weg is gegaan krijgt dezelfde wissing bij Kronix als Apple's `KronixHistorySync` stuurt bij een
     * teruggedraaide kijkbeurt (`removeFromHistory`). Eén wachtrij voor de hele reeks, zoals bij de
     * gemarkeerde kijkbeurten.
     */
    fun onUnwatched(contentIds: Collection<String>) {
        if (!linked) return
        val at = clock()
        var queued = false
        for (id in contentIds) {
            if (!id.startsWith("tmdb:")) continue
            outbox.addRemoval(id, at)
            queued = true
        }
        if (!queued) return
        pendingOutbox = outbox.pendingCount()
        scheduleFlush(1_000L)
    }

    /** Een cijfer dat gezet of weggehaald werd (`null`). */
    fun onRating(item: CatalogItem, value: Int?) {
        val ref = kronixRefOf(item) ?: return
        val now = clock()
        queueLibrary(KronixLibraryChange("rating", ref.contentId, item.title.take(200), value, now, deleted = value == null))
    }

    private fun kronixRefOf(item: CatalogItem): KronixRef? {
        if (item.id <= 0) return null
        return KronixRef(item.id.toLong(), item.kind == MediaKind.Movie)
    }

    /**
     * Een eigen beeldkeuze op dit toestel ("Ander beeld" of "Gebruik automatisch", Apple:
     * `.artworkOverridesChanged` → `KronixArtworkSync.localChanged`). De laatste keuze per titel
     * gaat in de wachtrij; de ronde verstuurt hem en een nieuwe keuze van Kronix wint vanzelf.
     */
    fun onArtworkChanged() {
        artworkSync?.onLocalChanged()
    }

    /**
     * Een bewaarde of gewiste notitie in het kijkdagboek (Apple: `KronixJournalSync.changed`). De
     * laatste wijziging per titel gaat in de wachtrij; alleen titels met een TMDB-nummer gaan mee.
     */
    fun onJournalChanged(key: String, title: String) {
        journalSync?.onLocalChanged(key, title)
    }

    /** Een collectie gemaakt, hernoemd, verplaatst, gevuld of gewist (Apple: `KronixCollectionSync.storeChanged`). */
    fun onCollectionsChanged() {
        collectionSync?.onLocalChanged()
    }

    /** Een podcastabonnement of afspeelstand gewijzigd (Apple: `KronixPodcastSync.changed`). */
    fun onPodcastsChanged() {
        podcastSync?.onLocalChanged()
    }

    /** Een muziekvideolijst gemaakt, hernoemd, gevuld of gewist. */
    fun onMusicVideoListsChanged() {
        musicVideoSync?.onLocalChanged()
    }

    /** Leest de gedeelde muziekvideowachtrij van dit profiel; `null` als er geen koppeling is. */
    suspend fun musicVideoQueue(): Pair<Int, JSONObject?>? {
        refreshLinkState()
        if (!linked) return null
        return runCatching { api.musicVideoQueue() }.getOrNull()
    }

    /** Schrijft de gedeelde muziekvideowachtrij; 409 betekent dat een ander toestel eerder was. */
    suspend fun saveMusicVideoQueue(body: JSONObject): Pair<Int, JSONObject?>? {
        refreshLinkState()
        if (!linked) return null
        return runCatching { api.saveMusicVideoQueue(body) }.getOrNull()
    }

    // MARK: - Eigen lijsten (Apple: `VeyraKronixLists`)

    /** De lijsten voor films en series (zonder muziekvideolijsten), in hun eigen volgorde. */
    fun titleLists(): List<KronixList> = KronixListRule.titleLists(lists)

    fun isOnAnyList(item: CatalogItem): Boolean {
        val contentId = KronixListRule.contentIdFor(item) ?: return false
        return titleLists().any { it.contains(contentId) }
    }

    /** Vult de lijsten uit Kronix; wachtende wijzigingen van dit toestel houden de stand in het geheugen. */
    private fun applyLists(
        listRows: List<KronixLibraryRow>,
        entryRows: List<KronixLibraryRow>,
        pending: List<KronixLibraryChange>,
    ) {
        val waiting = pending.any { it.kind == "list" || it.kind == "listEntry" }
        if (waiting && listsLoaded) return
        rawListValues.clear()
        rawEntryValues.clear()
        for (row in listRows) runCatching { JSONObject(row.valueJSON) }.getOrNull()?.let { rawListValues[row.key] = it }
        for (row in entryRows) runCatching { JSONObject(row.valueJSON) }.getOrNull()?.let { rawEntryValues[row.key] = it }
        lists = KronixListParsers.lists(listRows, entryRows)
        listsLoaded = true
    }

    private fun clearLists() {
        lists = emptyList()
        listsLoaded = false
        rawListValues.clear()
        rawEntryValues.clear()
    }

    /** Maakt een nieuwe film- of serielijst en zet de titel er meteen in (Apple: "Maken en toevoegen"). */
    fun createList(name: String, addItem: CatalogItem? = null): String? {
        if (!linked) return null
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return null
        val id = UUID.randomUUID().toString().lowercase()
        val list = KronixList(
            id = id,
            name = clean,
            order = (lists.maxOfOrNull { it.order } ?: -1.0) + 1.0,
            kind = KronixListRule.TITLE_KIND,
        )
        lists = (lists + list).sortedWith(compareBy<KronixList>({ it.order }, { it.name }))
        pushListRow(list)
        addItem?.let { addToList(id, it) }
        return id
    }

    fun addToList(listId: String, item: CatalogItem) {
        val contentId = KronixListRule.contentIdFor(item) ?: return
        val current = lists.firstOrNull { it.id == listId } ?: return
        if (current.contains(contentId)) return
        val position = (current.entries.maxOfOrNull { it.position } ?: 0.0) + 1.0
        val key = KronixListRule.stableKey(listId, contentId)
        val now = clock()
        val title = item.title.trim().take(200)
        val entry = KronixListEntry(
            key = key,
            contentId = contentId,
            title = title,
            position = position,
            addedAt = now / 1000,
        )
        val updated = current.copy(kind = KronixListRule.TITLE_KIND, entries = current.entries + entry)
        lists = lists.map { if (it.id == listId) updated else it }
        if (current.kind.isNullOrEmpty()) pushListRow(updated)
        val value = JSONObject()
            .put("listKey", listId)
            .put("title", title)
            .put("position", position)
            .put("clearLogo", "")
            .put("metadataEdited", false)
        queueLibrary(
            KronixLibraryChange(
                kind = "listEntry",
                contentID = contentId,
                title = title,
                score = null,
                updatedAt = now,
                deleted = false,
                itemKey = key,
                valueJSON = value.toString(),
            ),
        )
    }

    fun removeFromList(listId: String, item: CatalogItem) {
        val contentId = KronixListRule.contentIdFor(item) ?: return
        val current = lists.firstOrNull { it.id == listId } ?: return
        val removed = current.entries.filter { it.contentId == contentId }
        if (removed.isEmpty()) return
        lists = lists.map {
            if (it.id == listId) current.copy(entries = current.entries.filterNot { entry -> entry.contentId == contentId }) else it
        }
        val now = clock()
        for (entry in removed) {
            queueLibrary(
                KronixLibraryChange(
                    kind = "listEntry",
                    contentID = contentId,
                    title = "",
                    score = null,
                    updatedAt = now,
                    deleted = true,
                    itemKey = entry.key,
                ),
            )
        }
    }

    fun toggleList(listId: String, item: CatalogItem) {
        val contentId = KronixListRule.contentIdFor(item) ?: return
        val current = lists.firstOrNull { it.id == listId } ?: return
        if (current.contains(contentId)) removeFromList(listId, item) else addToList(listId, item)
    }

    fun renameList(listId: String, newName: String) {
        val clean = newName.trim().take(60)
        if (clean.isEmpty()) return
        val current = lists.firstOrNull { it.id == listId } ?: return
        if (current.name == clean) return
        val updated = current.copy(name = clean)
        lists = lists.map { if (it.id == listId) updated else it }
        pushListRow(updated)
    }

    fun deleteList(listId: String) {
        val current = lists.firstOrNull { it.id == listId } ?: return
        lists = lists.filterNot { it.id == listId }
        val now = clock()
        queueLibrary(
            KronixLibraryChange("list", "", "", null, now, deleted = true, itemKey = listId),
        )
        for (entry in current.entries) {
            queueLibrary(
                KronixLibraryChange("listEntry", entry.contentId, "", null, now, deleted = true, itemKey = entry.key),
            )
        }
        rawListValues.remove(listId)
    }

    /** De rij van één lijst naar Kronix, met de velden die dit toestel niet kent (logo, 18+-vlag) erin gelaten. */
    private fun pushListRow(list: KronixList) {
        val value = rawListValues[list.id]?.let { raw ->
            runCatching { JSONObject(raw.toString()) }.getOrNull()
        } ?: JSONObject()
        value.put("name", list.name)
        value.put("order", list.order)
        if (list.kind.isNullOrEmpty()) {
            value.remove("kind")
        } else {
            value.put("kind", list.kind)
        }
        if (!value.has("clearLogo")) value.put("clearLogo", "")
        rawListValues[list.id] = value
        queueLibrary(
            KronixLibraryChange(
                kind = "list",
                contentID = "",
                title = "",
                score = null,
                updatedAt = clock(),
                deleted = false,
                itemKey = list.id,
                valueJSON = value.toString(),
            ),
        )
    }

    private fun queueLibrary(change: KronixLibraryChange) {
        if (!linked) return
        outbox.addLibrary(listOf(change))
        pendingOutbox = outbox.pendingCount()
        scheduleFlush(1_200L)
    }

    // MARK: - Live feed

    /**
     * Volgt de wijzigingen van de website en andere toestellen. Suspenderend; de aanroeper start dit
     * vanuit een `LaunchedEffect(kronix.linked)` en stopt het door de koppeling te verbreken of de
     * compositie te verlaten. Een fout laat de cursor staan en wacht met toenemende pauze.
     */
    suspend fun runFeed() {
        if (!linked) return
        var backoff = 2_000L
        var hasMore = false
        while (linked) {
            val cursor = store.cursor()
            if (cursor == null) {
                delay(1_000L)
                continue
            }
            try {
                val page = withContext(Dispatchers.IO) {
                    api.changes(cursor, 200, if (hasMore) 0 else 25)
                }
                applyChanges(page.changes)
                store.saveCursor(page.nextCursor)
                hasMore = page.hasMore
                backoff = 2_000L
                if (page.changes.isNotEmpty()) onDataChanged()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: KronixException) {
                if (e.denied) {
                    handleDenied()
                    break
                }
                delay(backoff)
                backoff = minOf(backoff * 2, 60_000L)
            } catch (_: Exception) {
                delay(backoff)
                backoff = minOf(backoff * 2, 60_000L)
            }
        }
    }

    /** Past een reeks wijzigingen uit de live feed toe, in de volgorde van Kronix. */
    internal suspend fun applyChanges(changes: List<KronixChange>) {
        if (changes.isEmpty()) return
        val progressChanges = ArrayList<KronixLibraryChangedRow>()
        val libraryKinds = HashSet<String>()
        var watchChanged = false
        val existing = historyStore.all()
        val knownIds = existing.mapTo(HashSet()) { it.id }
        val knownServerIds = existing.mapTo(HashSet()) { KronixEventRules.serverId(it.id) }
        for (change in changes) {
            val event = change.event
            if (event != null) {
                watchChanged = true
                if (change.hidden) {
                    historyStore.remove(event.id)
                    existing.firstOrNull { KronixEventRules.serverId(it.id) == event.id }?.let {
                        historyStore.remove(it.id)
                        knownIds.remove(it.id)
                    }
                    knownIds.remove(event.id)
                } else {
                    val mapped = kronixEventFromFeed(event)
                    if (mapped != null) {
                        // Eigen kijkbeurt die via de live feed terugkomt: al in de geschiedenis
                        // onder de lokale id, niet nogmaals toevoegen.
                        if (mapped.id !in knownIds && mapped.id !in knownServerIds) {
                            historyStore.merge(listOf(mapped))
                            knownIds += mapped.id
                            knownServerIds += KronixEventRules.serverId(mapped.id)
                            markCompletedInProgress(listOf(mapped))
                        }
                    }
                }
            }
            val removal = change.removalContentID
            if (removal != null) {
                watchChanged = true
                if (removal == "*") {
                    historyStore.removeKronix()
                } else {
                    historyStore.removeContent(removal)
                    progressStore.applyRemote(removal, "", null, false, change.removalAt, deleted = true)
                }
            }
            val library = change.library
            if (library != null) {
                if (library.kind == "progress") progressChanges += library
                else if (library.kind in LIBRARY_KINDS) libraryKinds += library.kind
            }
        }
        if (watchChanged) runCatching { pullWatchedKeys() }
        for (row in progressChanges) applyProgressChange(row)
        if (libraryKinds.isNotEmpty()) {
            runCatching { withContext(Dispatchers.IO) { refreshLibraryOnly(libraryKinds) } }
        }
        // Een kijkbeurt of voortgangswijziging op een ander toestel verandert ook de rails en de
        // agenda van Home; haal ze meteen opnieuw, niet pas bij de volgende ronde van vijf minuten.
        if (watchChanged || progressChanges.isNotEmpty() || libraryKinds.isNotEmpty()) {
            runCatching { withContext(Dispatchers.IO) { pullHomeRails() } }
            runCatching { withContext(Dispatchers.IO) { pullCalendar() } }
        }
    }

    private fun applyProgressChange(row: KronixLibraryChangedRow) {
        val contentId = row.contentID.ifEmpty { row.key }
        if (contentId.isEmpty()) return
        if (row.deleted) {
            progressStore.applyRemote(contentId, row.title, null, false, row.updatedAt, deleted = true)
        } else if (row.completed) {
            // Een afgekeken rij heeft niet altijd een percentage: "gezien" wint van het percentage.
            progressStore.applyRemote(contentId, row.title, row.percent ?: 100.0, true, row.updatedAt)
        } else if (row.percent == null || row.percent <= 0.0) {
            progressStore.applyRemote(contentId, row.title, null, false, row.updatedAt, deleted = true)
        } else {
            progressStore.applyRemote(contentId, row.title, row.percent, false, row.updatedAt)
        }
    }

    /** Stuurt metingen via dezelfde Kronix-client en tokenvernieuwing als de rest. */
    suspend fun pushMetrics(path: String, body: String, platform: String, method: String = "POST"): KronixHealthReply? =
        withContext(Dispatchers.IO) { api.pushMetrics(path, body, platform, method) }

    /** Stopt de achtergrondtaken van deze controller (bij het sluiten van de app of in tests). */
    fun close() {
        scope.cancel()
    }

    companion object {
        // Apple's `KronixHistorySync.maxPages`: de hele geschiedenis ophalen, niet alleen de nieuwste 2500.
        private const val MAX_HISTORY_PAGES = 250
        private val LIBRARY_KINDS = setOf("favorite", "watchlist", "rating", "list", "listEntry", "artwork", "hidden", "note", "collection", "collectionEntry", "podcast", "podcastfeed")
    }
}
