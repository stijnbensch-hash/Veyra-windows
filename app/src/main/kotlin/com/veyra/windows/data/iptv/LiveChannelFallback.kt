package com.veyra.windows.data.iptv

import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.ServerAddress

/**
 * Port van Apple's `LiveChannelFallbackResolver`: als een live-zender niet start, zoeken we dezelfde
 * zender bij een van je andere ingestelde aanbieders (eerst het reserveadres van dezelfde aanbieder).
 * Alleen de bewaarde zenderlijsten in het geheugen worden gebruikt; er gaat geen netwerkverzoek af
 * tijdens het zoeken, zodat een trage aanbieder de speler niet laat wachten.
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
            // Windows kan niet zien of alleen de host weigerde; een reserveadres met een andere host
            // krijgt daarom bij elke laadfout één kans (Apple vraagt dat alleen na `serverGone`).
            val verdict = LiveFallbackRule.assess(failedIdentity, candidate, LiveFallbackKind.BackupHost, hostGone = true)
            if (verdict.isRecovery) {
                return failed.copy(source = source.copy(url = backupUrl))
            }
        }

        // Daarna dezelfde zender bij een andere ingestelde aanbieder; de beste treffer wint.
        val nearby = LiveChannelMatch.nearby()
        var bestScore = 0
        var best: Pair<IptvChannel, IptvProvider>? = null
        for ((provider, channels) in cached) {
            if (provider.id == failedProvider?.id) continue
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
                if (score > bestScore) {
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
}
