package com.veyra.windows.data.iptv

import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.ServerAddress
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Port van Apple's `LiveChannelFallbackResolver`: als een live-zender niet start, zoeken we dezelfde
 * zender bij een van je andere ingestelde aanbieders (eerst het reserveadres van dezelfde aanbieder).
 * De bewaarde zenderlijsten in het geheugen gaan voor; [resolveWithMissing] haalt pas als die niets
 * opleveren de ontbrekende lijsten tegelijk op, met een korte bovengrens.
 */
object LiveChannelFallback {
    fun resolve(
        failed: PlaybackRequest,
        triedUrls: Set<String>,
        providers: List<IptvProvider>,
        cachedChannels: (String) -> List<IptvChannel>?,
        privacy: PrivacyGate? = null,
        persisted: IptvPersistedState = IptvPersistedState(),
        trail: LiveFallbackTrail = LiveFallbackTrail.shared,
        circuit: IptvHostCircuit = IptvHostCircuit.shared,
        hostGone: Boolean = false,
    ): PlaybackRequest? {
        if (!failed.isLive) return null
        val source = failed.source
        if (source.group != "IPTV" && !source.id.startsWith("live-")) return null
        // Terugkijken loopt via de archiefbron en heeft zijn eigen regels; hier alleen de live zender.
        if (source.id.startsWith("live-catchup-")) return null
        // Een zender die bij twee aanbieders stuk is mag niet heen en weer springen: alles wat de
        // laatste twee minuten faalde wordt overgeslagen (Apple: `VeyraLiveFallbackTrail`, 27 december 2026).
        val recentFailures = trail.note(source.url)
        val currentChannelId = source.id.removePrefix("live-").takeIf { source.id.startsWith("live-") }
        // Verborgen zenders en zenders uit een verborgen categorie doen niet mee, net als op Apple
        // (`IPTVProviderPreferences.isLiveChannelVisible` / `isLiveCategoryVisible`). De naam van de
        // oorspronkelijke zender blijft voor de herkenning, maar de kijker ziet zijn eigen naam en logo.
        val cached = providers.mapNotNull { provider ->
            cachedChannels(provider.id)?.let { channels ->
                provider to PrivacyFilter.visibleChannels(channels, privacy)
                    .filter { IptvChannelOverrides.isVisible(it, persisted) }
            }
        }
        val current = currentChannelId?.let { id ->
            cached.asSequence().flatMap { it.second.asSequence() }.firstOrNull { it.id == id }
        }
        val channelName = IptvPlayback.channelName(current?.name ?: source.name)
        val wanted = LiveChannelMatch.identity(ChannelMatching.baseName(current?.name ?: source.name), current?.tvgId)
        if (!wanted.isUsable) return null
        val failedIdentity = LiveSourceIdentity(
            channelKey = LiveFallbackRule.channelKey(channelName),
            host = ServerAddress.hostOf(source.url).orEmpty(),
            providerName = source.serverName,
            epgChannelId = current?.tvgId.orEmpty(),
        )
        val failedProvider = current?.let { channel -> providers.firstOrNull { it.id == channel.providerId } }
            ?: providers.firstOrNull { it.displayName == source.serverName }

        // Eerst het reserveadres van dezelfde aanbieder: dezelfde zender, alleen een andere host/poort.
        val backup = failedProvider?.backupServerUrl?.trim()?.takeIf { it.isNotEmpty() }
        val backupUrl = backup?.let { LiveChannelMatch.swappingHost(source.url, it) }
        if (backupUrl != null && backupUrl !in triedUrls && backupUrl !in recentFailures) {
            val candidate = failedIdentity.copy(host = ServerAddress.hostOf(backupUrl).orEmpty())
            // Een reserveadres is er voor als de host van de aanbieder zelf niet antwoordt; antwoordt
            // die host wel, dan is de zender stuk en helpt hetzelfde adres op een andere host meestal niet.
            val verdict = LiveFallbackRule.assess(failedIdentity, candidate, LiveFallbackKind.BackupHost, hostGone = hostGone)
            if (verdict.isRecovery) {
                return failed.copy(source = source.copy(url = backupUrl))
            }
        }

        // Daarna dezelfde zender bij een andere ingestelde aanbieder. Wie deze sessie al antwoordde gaat voor,
        // daarna wie het nog onbekend is, en wie net zweeg komt achteraan -- overslaan mag niet, want na een
        // korte storing van het eigen netwerk zweeg elke aanbieder (Apple: 3992d91a, 27 december 2026).
        val nearby = LiveChannelMatch.nearby()
        var bestScore = 0
        var bestPriority = Int.MAX_VALUE
        var best: Pair<IptvChannel, IptvProvider>? = null
        for ((provider, channels) in cached) {
            if (provider.id == failedProvider?.id) continue
            val priority = providerStanding(provider, circuit)
            for (channel in channels) {
                if (channel.streamUrl in triedUrls || channel.streamUrl in recentFailures) continue
                val matchIdentity = LiveChannelMatch.identity(ChannelMatching.baseName(channel.name), channel.tvgId)
                val score = LiveChannelMatch.score(wanted, matchIdentity, nearby) ?: continue
                val providerName = channel.providerName.ifBlank { provider.displayName }
                val candidateIdentity = LiveSourceIdentity(
                    channelKey = failedIdentity.channelKey,
                    host = ServerAddress.hostOf(channel.streamUrl).orEmpty(),
                    providerName = providerName,
                    epgChannelId = channel.tvgId.orEmpty(),
                )
                val verdict = LiveFallbackRule.assess(failedIdentity, candidateIdentity, LiveFallbackKind.OtherProvider)
                if (!verdict.isRecovery) continue
                val better = priority < bestPriority || (priority == bestPriority && score > bestScore)
                if (better) {
                    bestPriority = priority
                    bestScore = score
                    best = channel to provider
                }
            }
        }
        val (channel, provider) = best ?: return null
        val providerName = channel.providerName.ifBlank { provider.displayName }
        val displayName = IptvChannelOverrides.effectiveName(channel, persisted.channelNames)
        val candidateSource = source.copy(
            id = "live-${channel.id}",
            serverId = "iptv-${channel.providerId}",
            serverName = providerName,
            name = displayName,
            url = channel.streamUrl,
            releaseName = source.releaseName ?: displayName,
            group = "IPTV",
        )
        return failed.copy(
            source = candidateSource,
            subtitle = failed.subtitle?.let { it.replace(channelName, candidateSource.name) },
            contentId = "live:${channel.id}",
            posterUrl = failed.posterUrl
                ?: IptvChannelOverrides.effectiveLogoUrl(channel, persisted.channelLogos),
        )
    }

    /**
     * Zoekt dezelfde zender als [resolve], en haalt daarvoor eerst de zenderlijst op van aanbieders
     * waarvan deze sessie er nog geen in het geheugen heeft (Apple: 623d0ae4, 27 december 2026:
     * antwoordt een aanbieder niet, dan speelt dezelfde zender binnen een paar seconden bij een
     * andere aanbieder). De bestaande bewaarde lijsten gaan altijd voor; pas als die niets opleveren
     * worden de ontbrekende lijsten tegelijk opgehaald, hooguit [LOAD_TIMEOUT_MS].
     */
    suspend fun resolveWithMissing(
        failed: PlaybackRequest,
        triedUrls: Set<String>,
        providers: List<IptvProvider>,
        cachedChannels: (String) -> List<IptvChannel>?,
        loadChannels: suspend (IptvProvider) -> List<IptvChannel>?,
        privacy: PrivacyGate? = null,
        persisted: IptvPersistedState = IptvPersistedState(),
        trail: LiveFallbackTrail = LiveFallbackTrail.shared,
        circuit: IptvHostCircuit = IptvHostCircuit.shared,
        hostAnswers: suspend (String) -> Boolean = { HostReach.answers(it, SERVER_GONE_TIMEOUT_MS) },
    ): PlaybackRequest? {
        val hostGone = failed.isLive && !hostAnswers(failed.source.url)
        resolve(
            failed, triedUrls, providers, cachedChannels,
            privacy = privacy, persisted = persisted, trail = trail, circuit = circuit, hostGone = hostGone,
        )?.let { return it }
        if (!failed.isLive) return null
        val failedProviderId = failed.source.serverId.takeIf { it.startsWith("iptv-") }?.removePrefix("iptv-")
        val missing = providers.filter { provider ->
            provider.enabled && provider.id != failedProviderId && cachedChannels(provider.id) == null
        }
        if (missing.isEmpty()) return null
        val loaded = withTimeoutOrNull(LOAD_TIMEOUT_MS) {
            coroutineScope {
                missing.map { provider ->
                    async {
                        provider.id to runCatching { loadChannels(provider) }.getOrNull()
                    }
                }.awaitAll()
            }
        }?.mapNotNull { (id, channels) -> channels?.let { id to it } }?.toMap().orEmpty()
        if (loaded.isEmpty()) return null
        return resolve(
            failed, triedUrls, providers,
            cachedChannels = { providerId -> cachedChannels(providerId) ?: loaded[providerId] },
            privacy = privacy, persisted = persisted, trail = trail, circuit = circuit, hostGone = hostGone,
        )
    }

    /** Hoe lang het ophalen van ontbrekende zenderlijsten bij een laadfout hoogstens mag duren. */
    const val LOAD_TIMEOUT_MS: Long = 8_000L

    /** Hoe lang de korte vraag mag duren of de host van de mislukte zender nog verbinding aanneemt. */
    const val SERVER_GONE_TIMEOUT_MS: Long = 1_500L

    /** 0 = antwoordde deze sessie al, 1 = nog onbekend, 2 = zweeg onlangs (Apple: `IPTVHostCircuit.Standing`). */
    private fun providerStanding(provider: IptvProvider, circuit: IptvHostCircuit): Int {
        val portal = when (provider.kind) {
            IptvSourceType.Xtream -> provider.portalUrl
            IptvSourceType.M3u -> provider.playlistUrl.trim()
        }
        if (portal.isEmpty()) return 1
        return when {
            circuit.answered(portal) -> 0
            circuit.isDown(portal) || circuit.remainingWaitMs(portal) > 0L -> 2
            else -> 1
        }
    }
}

/**
 * Terugkijken is stukgelopen: panelen verschillen in de vorm van het archiefadres (met of zonder
 * extensie, of het oudere `streaming/timeshift.php`). Elk ander archiefpad krijgt één kans, hetzelfde
 * pad met een andere query niet (Apple: `VeyraLiveFallbackRule.assessArchive`, 27 december 2026).
 */
object LiveArchiveFallback {
    fun resolve(failed: PlaybackRequest, triedUrls: Set<String>): PlaybackRequest? {
        val source = failed.source
        if (!source.id.startsWith("live-catchup-")) return null
        val alternate = Timeshift.alternates(source.url).firstOrNull { candidate ->
            candidate != source.url &&
                candidate !in triedUrls &&
                LiveFallbackRule.assessArchive(source.url, candidate).isRecovery
        } ?: return null
        return failed.copy(source = source.copy(url = alternate))
    }
}
