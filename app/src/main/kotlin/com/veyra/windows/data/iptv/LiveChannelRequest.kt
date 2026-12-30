package com.veyra.windows.data.iptv

import com.veyra.windows.data.home.HomeGuideRow
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.settings.VeyraClock
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Een zender als speelbare bron, met de uitzending van nu als titel (Apple: `VeyraEPGStore.play`). */
fun liveChannelRequest(
    channel: IptvChannel,
    programmes: List<IptvProgramme>,
    at: Long = System.currentTimeMillis(),
): PlaybackRequest {
    val current = GuideLogic.nowNext(programmes, at).now
    val name = channel.name
    return PlaybackRequest(
        source = PlayableSource(
            id = "live-${channel.id}",
            serverId = "iptv-${channel.providerId}",
            serverName = channel.providerName,
            name = name,
            description = listOfNotNull(channel.group, "Live").joinToString(" · "),
            url = channel.streamUrl,
            releaseName = current?.title ?: name,
            group = "IPTV",
        ),
        title = current?.title ?: name,
        subtitle = listOfNotNull(
            name,
            current?.let { "${VeyraClock.formatEpoch(it.start)}–${VeyraClock.formatEpoch(it.end)}" },
        ).joinToString(" · "),
        queryTitle = name,
        posterUrl = current?.iconUrl ?: channel.logoUrl,
        contentId = "live:${channel.id}",
        isLive = true,
        epgProgrammes = programmes,
    )
}

/** De favoriete zenders met hun gids, in de volgorde van de kijker (Apple: `VeyraEPGStore.favoriteRows`). */
suspend fun favoriteGuideRows(
    store: IptvStore,
    repository: IptvRepository,
    privacy: PrivacyGate?,
    at: Long = System.currentTimeMillis(),
): List<HomeGuideRow> {
    val state = store.state
    val providers = PrivacyFilter.visibleProviders(state.providers.filter { it.enabled }, privacy)
    if (providers.isEmpty() || state.favoriteChannelIds.isEmpty()) return emptyList()
    return withContext(Dispatchers.IO) {
        val index = IptvChannelIndex(PrivacyFilter.visibleChannels(repository.allChannels(providers, now = at).channels, privacy))
        val channels = state.favoriteChannelIds.filter { it !in state.hiddenChannelIds }.mapNotNull { index.channel(it) }
        val priority = channels.flatMapTo(LinkedHashSet()) { channel ->
            buildSet {
                channel.tvgId?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }?.let { add(it) }
                addAll(IptvRepository.channelGuideKeys(channel))
            }
        }
        val guide = repository.guide(providers, channels, now = at, priority = priority).programmes
        channels.map { HomeGuideRow(IptvChannelOverrides.apply(it, state), guide[it.id].orEmpty()) }
    }
}
