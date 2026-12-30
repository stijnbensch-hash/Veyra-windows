package com.veyra.windows.data.playback

import com.veyra.windows.data.SeriesEpisode
import com.veyra.windows.data.servers.LibraryItem
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.SourceMetadata
import com.veyra.windows.data.servers.SourceTitleMatch
import com.veyra.windows.data.servers.TitleQuery
import java.time.LocalDate

/**
 * Welke aflevering volgt, wanneer de knop verschijnt en welke bron ze krijgt (Apple: `NextEpisodeResolver`,
 * `PlayerSubtitleControls.showNextEpisodeOverlay` en `NextEpisodeSourceResolver`). Alleen rekenwerk, zodat het te toetsen is.
 */
object NextEpisode {
    /** Langer zoekt Veyra niet naar dezelfde bron; daarna komt de bronkeuze. */
    const val SEARCH_LIMIT_MS = 20_000L

    /** De laatste 5% van de aflevering (Apple: `isNearEndOfEpisode`); vlak na het laden kloppen de tijden nog niet. */
    fun nearEnd(positionSeconds: Double, durationSeconds: Double): Boolean =
        durationSeconds > 30 && positionSeconds > 10 && positionSeconds / durationSeconds >= 0.95

    /** De aflevering na [season]/[episode] in een lijst van de serie; `null` bij de laatste of een onbekende. */
    fun after(season: Int, episode: Int, episodes: List<LibraryItem>): LibraryItem? {
        val sorted = episodes
            .filter { it.season != null && it.episode != null }
            .sortedWith(compareBy({ it.season }, { it.episode }))
        val index = sorted.indexOfFirst { it.season == season && it.episode == episode }
        return if (index < 0) null else sorted.getOrNull(index + 1)
    }

    /** Een aflevering die nog moet worden uitgezonden is geen vervolg om nu naar te schakelen (Apple: `isUnreleased`). */
    fun isUnreleased(episode: SeriesEpisode, today: LocalDate = LocalDate.now()): Boolean {
        val date = episode.airDate?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
        return date.isAfter(today)
    }

    /**
     * De volgende aflevering volgens TMDB: eerst in hetzelfde seizoen, anders de eerste van het volgende seizoen.
     * [season] haalt de afleveringen van een seizoen op en geeft een lege lijst als dat seizoen niet bestaat.
     */
    suspend fun following(
        currentSeason: Int,
        currentEpisode: Int,
        today: LocalDate = LocalDate.now(),
        season: suspend (Int) -> List<SeriesEpisode>,
    ): SeriesEpisode? {
        season(currentSeason).firstOrNull { it.number == currentEpisode + 1 }?.let { next ->
            return next.takeUnless { isUnreleased(it, today) }
        }
        return season(currentSeason + 1).minByOrNull { it.number }?.takeUnless { isUnreleased(it, today) }
    }

    /**
     * Dezelfde bron als net speelde: dezelfde server en, zover bekend, dezelfde kwaliteit en taal. Zonder zo'n bron is het
     * antwoord `null` en komt de bronkeuze: liever dat dan stilletjes een andere resolutie of taal.
     */
    fun pickSource(
        current: PlayableSource,
        candidates: List<PlayableSource>,
        query: TitleQuery,
        checkTitles: Boolean = true,
    ): PlayableSource? {
        val playing = facts(current)
        return candidates
            // Het adres dat net speelde is nooit de volgende aflevering: een server geeft bij een seizoenspakket soms
            // twee keer dezelfde route, en dan begon de aflevering die je net zag opnieuw.
            .filter { it.url != current.url && it.serverId == current.serverId && it.isFromIptv == current.isFromIptv }
            .filterNot { checkTitles && SourceTitleMatch.isLikelyMismatch(it, query) }
            .map { it to facts(it) }
            .filterNot { (_, facts) -> clashes(facts, playing) }
            .maxByOrNull { (source, facts) -> score(source, facts, current, playing) }
            ?.first
    }

    private fun clashes(candidate: SourceMetadata, playing: SourceMetadata): Boolean {
        val resolution = candidate.resolution != null && playing.resolution != null && candidate.resolution != playing.resolution
        val language = candidate.languages.isNotEmpty() && playing.languages.isNotEmpty() &&
            candidate.languages.none { it in playing.languages }
        return resolution || language
    }

    /** Apple's gewichten: de releasegroep telt het zwaarst, dan resolutie en kwaliteit, dan geluid en taal. */
    private fun score(
        source: PlayableSource,
        candidate: SourceMetadata,
        current: PlayableSource,
        playing: SourceMetadata,
    ): Int {
        var score = 0
        if (source.originLabel.equals(current.originLabel, ignoreCase = true)) score += 8
        val group = releaseGroup(candidate.releaseName)
        if (group != null && group == releaseGroup(playing.releaseName)) score += 6
        if (candidate.resolution != null && candidate.resolution == playing.resolution) score += 4
        if (candidate.quality != null && candidate.quality == playing.quality) score += 3
        if (candidate.videoCodec != null && candidate.videoCodec == playing.videoCodec) score += 1
        if (candidate.audio.any { it in playing.audio }) score += 2
        if (candidate.languages.any { it in playing.languages }) score += 2
        if (candidate.dynamicRange.any { it in playing.dynamicRange }) score += 1
        return score
    }

    private fun facts(source: PlayableSource): SourceMetadata {
        val known = source.metadata ?: SourceMetadata()
        return known.copy(releaseName = source.releaseName ?: known.releaseName ?: source.name)
    }

    /** De groep achteraan een releasenaam ("…H264-NTb") of tussen haken vooraan, in kleine letters. */
    internal fun releaseGroup(name: String?): String? {
        val text = name?.trim()?.replace(EXTENSION, "")?.takeIf { it.isNotEmpty() } ?: return null
        val found = LEADING_GROUP.find(text)?.groupValues?.get(1) ?: TRAILING_GROUP.find(text)?.groupValues?.get(1)
        return found?.trim()?.lowercase()?.takeIf { group -> group.any(Char::isLetter) && group !in NOT_A_GROUP }
    }

    private val EXTENSION = Regex("""(?i)\.(mkv|mp4|avi|m4v|ts)$""")
    private val LEADING_GROUP = Regex("""^\[([^]]{1,24})]""")
    private val TRAILING_GROUP = Regex("""-([A-Za-z0-9]{2,16})(?:\[[^]]*])?\s*$""")
    private val NOT_A_GROUP = setOf(
        "dl", "rip", "web", "webrip", "remux", "bluray", "hdtv", "hd", "sd", "uhd", "hevc", "avc", "aac", "ac3", "dts",
        "atmos", "hdr", "hdr10", "dv", "x264", "x265", "h264", "h265", "1080p", "720p", "480p", "2160p", "4k", "proper", "repack",
    )
}
