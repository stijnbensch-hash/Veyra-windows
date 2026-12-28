package com.veyra.windows.data.home

import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.data.iptv.RepeatRule
import java.util.Locale

/**
 * Eén nieuwe reeks of nieuw seizoen op een favoriete live-zender (Apple: `VeyraNewProgramme`
 * in Shared/Core/IPTV/VeyraNewOnChannels.swift).
 */
data class HomeNewProgramme(
    val channelId: String,
    val channelName: String,
    val title: String,
    /** 0 = nieuw seizoen zonder nummer, 1 = nieuwe serie, >1 = nieuw seizoen N, -1 = nieuw programma. */
    val season: Int,
    val start: Long,
    val end: Long,
    val programmeId: String = "",
    val episode: Int? = null,
) {
    /** Eén reeks en seizoen is één keer nieuw, op welke zender en hoe laat ook. */
    val id: String get() = "${title.lowercase(Locale.ROOT)}|$season"

    val seasonLabel: String
        get() = when {
            season < 0 -> "Nieuw programma"
            season == 0 -> "Nieuw seizoen"
            season == 1 -> "Nieuwe serie"
            else -> "Nieuw seizoen $season"
        }

    /** "Nieuwe serie · aflevering 2", zoals Apple's `VeyraNewProgramme.label`. */
    val label: String
        get() = if (episode != null && episode > 1) "$seasonLabel · aflevering $episode" else seasonLabel
}

/**
 * Port van Apple's `VeyraNewOnChannelsRule` (Shared/Core/IPTV/VeyraNewOnChannels.swift) en de
 * gedeelde `VeyraNoBroadcast`-toets: nieuwe series en seizoenen op je favoriete zenders, streng
 * bepaald — aflevering 1 van een genummerd seizoen (tot en met 3), geen herhaling, minstens een
 * kwartier, en een gat in de gids ("Geen uitzending") telt nooit mee. Puur rekenwerk, geen netwerk,
 * zodat de regels te toetsen zijn.
 */
object NewOnChannelsRule {
    /** Hoe ver vooruit er gekeken wordt. */
    const val HORIZON_MS = 7L * 86_400_000L
    /** Tot en met deze aflevering is een reeks nog nieuw: wie het begin miste kan nog instappen. */
    const val LAST_NEW_EPISODE = 3
    /** Hoe ver terug: wat de afgelopen twee weken nieuw was blijft staan. */
    const val LOOKBACK_MS = 14L * 86_400_000L
    /** Korte items (nieuws, reclame, trailers) zijn geen aflevering (Apple: `VeyraLiveEpisodeRule.minimumAiring`). */
    const val MINIMUM_AIRING_MS = 15L * 60_000L
    const val LIMIT = 60

    private val newSeriesPattern = Regex(
        """\b(gloed)?nieuwe?\s+(\w+[- ]?)?(serie|reeks|programma|show|quiz|realityreeks|docureeks|docuserie|realityserie|dramaserie|komedieserie|fictiereeks|fictieserie)\b|\bnew\s+series\b|\bnouvelle\s+série\b|\[nieuw]|\(nieuw\)|^nieuw\s*:""",
        RegexOption.IGNORE_CASE,
    )
    private val laterSeasonPattern = Regex(
        """\b(gloed)?nieuwe?\s+(seizoen|jaargang)\b|\bseizoenspremi[eè]re\b|\bnew\s+season\b|\bnouvelle\s+saison\b""",
        RegexOption.IGNORE_CASE,
    )
    private val firstEpisodePattern = Regex(
        """\b(aflevering|afl\.)\s*[1-3](?!\d)|\beerste\s+aflevering\b""",
        RegexOption.IGNORE_CASE,
    )
    private val newLabelPattern = Regex(
        """\s*[\[(]nieuw[\])]|^nieuw\s*:\s*""",
        RegexOption.IGNORE_CASE,
    )

    private val fillerContains = listOf(
        "geen uitzending", "geen programma", "no broadcast", "not broadcasting",
        "programma volgt", "uitzending volgt", "testbeeld",
    )
    private val fillerExact = setOf(
        "off air", "off-air", "no signal", "geen signaal", "test card", "testkaart", "no programme", "no program",
    )

    /** De eerste uitzending van elke nieuwe reeks of elk nieuw seizoen, vroegste eerst. */
    fun items(
        channels: List<Pair<IptvChannel, List<IptvProgramme>>>,
        now: Long,
        limit: Int = LIMIT,
    ): List<HomeNewProgramme> {
        val found = LinkedHashMap<String, HomeNewProgramme>()
        val until = now + HORIZON_MS
        val since = now - LOOKBACK_MS
        for ((channel, programmes) in channels) {
            for (programme in programmes) {
                if (programme.start > until || programme.end <= since) continue
                if (isFiller(programme.title)) continue
                if (programme.isRepeat) continue
                if (programme.end - programme.start < MINIMUM_AIRING_MS) continue
                val season = newSeason(programme) ?: continue
                val title = cleanedTitle(programme.title) ?: continue
                val item = HomeNewProgramme(
                    channelId = channel.id,
                    channelName = channelName(channel),
                    title = title,
                    season = season,
                    start = programme.start,
                    end = programme.end,
                    programmeId = programme.id,
                    episode = programme.episode,
                )
                val earlier = found[item.id]
                if (earlier == null || item.start < earlier.start) found[item.id] = item
            }
        }
        return found.values
            .sortedWith(compareBy<HomeNewProgramme> { it.start }.thenBy { it.title })
            .take(limit.coerceAtLeast(0))
    }

    /** Het seizoen als deze uitzending een begin is; `null` is niet nieuw (Apple: `newSeason(of:)`). */
    fun newSeason(programme: IptvProgramme): Int? {
        val episode = programme.episode
        if (episode != null && episode !in 1..LAST_NEW_EPISODE) return null
        if (episode != null && programme.season != null) {
            return programme.season.takeIf { it >= 1 }
        }
        val text = listOf(programme.title, programme.subtitle, programme.summary.take(300)).joinToString(" · ")
        val numberedSeason = programme.season?.takeIf { it >= 1 }
        if (laterSeasonPattern.containsMatchIn(text)) return numberedSeason ?: 0
        if (newSeriesPattern.containsMatchIn(text)) return numberedSeason ?: 1
        if (firstEpisodePattern.containsMatchIn(text)) return numberedSeason ?: 0
        return null
    }

    /** De titel zonder herhalings- en "nieuw"-labels (Apple: `cleanedTitle(_:)`). */
    fun cleanedTitle(raw: String): String? {
        var title = RepeatRule.cleanTitle(raw)
        title = title.replace(newLabelPattern, "")
        title = title.trim()
        return title.ifEmpty { null }
    }

    /** `true` als deze titel geen programma is maar een gat in de gids (Apple: `VeyraNoBroadcast.isFiller`). */
    fun isFiller(title: String): Boolean {
        val lower = title.trim().lowercase(Locale.ROOT)
        if (lower.isEmpty()) return false
        if (fillerContains.any { lower.contains(it) }) return true
        val bare = lower.trim { it == ' ' || it == '.' || it == ',' || it == ';' || it == ':' || it == '-' || it == '–' || it == '—' || it == '…' }
        return bare in fillerExact
    }

    private fun channelName(channel: IptvChannel): String =
        com.veyra.windows.data.iptv.ChannelMatching.displayName(
            com.veyra.windows.data.iptv.ChannelMatching.baseName(channel.name),
        )
}
