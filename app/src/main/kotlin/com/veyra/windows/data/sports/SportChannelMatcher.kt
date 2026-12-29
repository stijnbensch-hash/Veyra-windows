package com.veyra.windows.data.sports

import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import java.text.Normalizer
import java.util.Locale

/** Hoe zeker de koppeling tussen een wedstrijd en een IPTV-zender is (Apple: `SportChannelConfidence`). */
enum class SportChannelConfidence(val label: String, val certain: Boolean) {
    Competition("Vermoeden", false),
    Broadcaster("Omroep", true),
    Named("Ploegnamen", true),
    /** Door de gebruiker zelf aan deze wedstrijd gehangen: wint van elke automaat (Apple: `.pinned`). */
    Pinned("Vastgezet", true),
}

/** Eén zender uit de IPTV-lijst die de wedstrijd (volgens de gids of de zendernaam) uitzendt. */
data class SportChannelMatch(
    val id: String,
    val channel: IptvChannel,
    val programme: IptvProgramme?,
    val programmeTitle: String,
    val start: Long,
    val end: Long,
    val score: Int,
    val confidence: SportChannelConfidence,
    /**
     * Beeldkwaliteit zoals de zenderserver die noemt ("4K", "FHD", "HD"). `null` bij een
     * matching op de bewaarde gids, die de streams niet meet (Apple: `qualityLabel`).
     */
    val qualityLabel: String? = null,
    /** Gemeten starttijd van de stream in ms, van de zenderserver (`/sports/channels`). */
    val latencyMs: Int? = null,
    /** Of de zenderserver terugkijken voor deze zender aanbiedt. */
    val supportsCatchUp: Boolean = false,
) {
    val isLive: Boolean get() = start <= System.currentTimeMillis() && System.currentTimeMillis() < end
}

/** Zenders die zijn afgevallen en waarom, voor een eerlijke lege toestand. */
data class SportChannelSearchResult(
    val matches: List<SportChannelMatch> = emptyList(),
    val excludedTimeshift: Int = 0,
    val excludedArchive: Int = 0,
    val excludedWrongDate: Int = 0,
    val excludedAnotherSport: Int = 0,
) {
    val isEmpty: Boolean get() = matches.isEmpty()
    val totalExcluded: Int get() = excludedTimeshift + excludedArchive + excludedWrongDate + excludedAnotherSport
}

/**
 * Koppelt een wedstrijd aan IPTV-zenders uit de eigen lijst en gids (verkorte Windows-versie van
 * Apple's `SportChannelMatcher`): ploegnamen in de gids of zendernaam zijn zeker, de competitie
 * alleen in de gids is een vermoeden. Timeshift- en archiefzenders doen nooit mee.
 */
object SportChannelMatcher {
    private val STOPWORDS = setOf(
        "fc", "cf", "sc", "ac", "afc", "as", "us", "ss", "sv", "vv", "the", "de", "la", "le", "el",
        "los", "las", "del", "van", "der", "den", "het", "en", "at", "vs", "club", "city", "united",
        "real", "sporting", "athletic", "team", "women", "men",
    )

    private val SPORT_WORDS = listOf(
        "sport", "espn", "eurosport", "dazn", "ziggo sport", "sky sports", "fox sports", "nfl", "nba",
        "mlb", "nhl", "ufc", "f1", "formule 1", "voetbal", "football", "basketbal", "basketball",
        "tennis", "golf", "cycling", "wielrennen", "hockey", "honkbal", "baseball", "ijshockey",
    )

    private val EXCLUDED_PROGRAMME_WORDS = listOf(
        "studio", "samenvatting", "highlights", "replay", "herhaling", "classic", "archief", "archive",
        "talk", "show", "magazine", "voorbeschouwing", "nabeschouwing",
    )

    private val ALIASES: Map<String, List<String>> = mapOf(
        "manchester united" to listOf("man utd", "man united", "manchester utd"),
        "manchester city" to listOf("man city"),
        "tottenham hotspur" to listOf("spurs", "tottenham"),
        "wolverhampton wanderers" to listOf("wolves", "wolverhampton"),
        "paris saint germain" to listOf("psg", "paris sg"),
        "bayern munchen" to listOf("bayern", "bayern munich"),
        "borussia dortmund" to listOf("dortmund", "bvb"),
        "internazionale" to listOf("inter", "inter milan"),
        "juventus" to listOf("juve"),
    )

    fun normalize(text: String): String {
        val folded = Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "")
            .lowercase(Locale.ROOT)
        return folded.replace(Regex("""[^a-z0-9]+"""), " ").trim()
    }

    private fun hit(team: SportsTeam, haystack: String): Int {
        val name = normalize(team.name)
        if (name.isEmpty()) return 0
        if (" $name " in haystack) return 2
        for (alias in ALIASES[name].orEmpty()) {
            if (" $alias " in haystack) return 2
        }
        val words = name.split(' ').filter { it.length >= 4 && it !in STOPWORDS }
        if (words.any { " $it " in haystack }) return 1
        return 0
    }

    private fun isTimeshift(channel: IptvChannel): Boolean {
        val name = normalize(channel.name)
        return Regex("""\+\s*\d+""").containsMatchIn(channel.name) || " timeshift" in " $name"
    }

    private fun isArchive(channel: IptvChannel): Boolean {
        val name = normalize(channel.name)
        return listOf("classic", "replay", "archief", "archive").any { " $it" in " $name" }
    }

    private fun hasSportProfile(channel: IptvChannel): Boolean {
        val text = normalize(listOfNotNull(channel.name, channel.group).joinToString(" "))
        return SPORT_WORDS.any { it in text }
    }

    private fun competitionTokens(match: SportsMatch): List<String> {
        val normalized = normalize(match.league.name)
        return normalized.split(' ').filter { it.length >= 4 && it !in STOPWORDS }
    }

    fun search(
        match: SportsMatch,
        channels: List<IptvChannel>,
        guide: Map<String, List<IptvProgramme>> = emptyMap(),
    ): SportChannelSearchResult {
        var timeshift = 0
        var archive = 0
        val matches = mutableListOf<SportChannelMatch>()
        val windowStart = match.date - 45 * 60_000L
        val windowEnd = match.date + 5 * 60 * 60_000L
        val sportProfileCache = HashMap<String, Boolean>()

        for (channel in channels) {
            if (isTimeshift(channel)) {
                timeshift += 1
                continue
            }
            if (isArchive(channel)) {
                archive += 1
                continue
            }
            val sportProfile = sportProfileCache.getOrPut(channel.id) { hasSportProfile(channel) }
            val candidates = guide[channel.id].orEmpty()
                .filter { it.end > windowStart && it.start < windowEnd }
                .sortedBy { it.start }
            var best: SportChannelMatch? = null

            fun consider(score: Int, confidence: SportChannelConfidence, programme: IptvProgramme?, title: String) {
                val start = programme?.start ?: match.date
                val end = programme?.end ?: (match.date + 2 * 60 * 60_000L)
                val candidate = SportChannelMatch(
                    id = "${channel.id}|$start",
                    channel = channel,
                    programme = programme,
                    programmeTitle = title,
                    start = start,
                    end = end,
                    score = score,
                    confidence = confidence,
                )
                val current = best
                if (current == null || score > current.score ||
                    (score == current.score && confidence.ordinal > current.confidence.ordinal)
                ) {
                    best = candidate
                }
            }

            // 1. De gids noemt beide ploegen (titel, ondertitel of beschrijving).
            for (programme in candidates) {
                val haystack = " " + normalize(listOf(programme.title, programme.subtitle, programme.summary).joinToString(" ")) + " "
                val home = hit(match.home, haystack)
                val away = hit(match.away, haystack)
                if (home > 0 && away > 0) {
                    val strong = if (home == 2 && away == 2) 2 else if (home == 2 || away == 2) 1 else 0
                    consider(100 + strong * 10, SportChannelConfidence.Named, programme, programme.title)
                    continue
                }
                // 2. Alleen de competitie in titel/ondertitel: een vermoeden, mits lang genoeg en geen studio.
                if (!sportProfile) continue
                val titleText = " " + normalize(listOf(programme.title, programme.subtitle).joinToString(" ")) + " "
                val mentionsCompetition = competitionTokens(match).any { " $it " in titleText } ||
                    " ${normalize(match.league.name)} " in titleText
                val duration = programme.end - programme.start
                val excludedWords = normalize(programme.title).split(' ')
                val notStudio = excludedWords.none { it in EXCLUDED_PROGRAMME_WORDS }
                if (mentionsCompetition && duration >= 45 * 60_000L && notStudio) {
                    consider(20, SportChannelConfidence.Competition, programme, programme.title)
                }
            }

            // 3. De zendernaam zelf noemt beide ploegen ("NFL: Broncos at Cardinals").
            val channelHaystack = " " + normalize(channel.name) + " "
            val channelHome = hit(match.home, channelHaystack)
            val channelAway = hit(match.away, channelHaystack)
            if (channelHome > 0 && channelAway > 0) {
                val currentProgramme = candidates.firstOrNull { it.start <= match.date && match.date < it.end }
                    ?: candidates.firstOrNull()
                consider(80 + channelHome + channelAway, SportChannelConfidence.Named, currentProgramme, currentProgramme?.title ?: channel.name)
            }

            // 4. De omroep van de wedstrijd heet zoals de zender, als de gids niets anders zegt.
            val broadcaster = match.tvBroadcast?.takeIf { it.isNotBlank() }
            if (broadcaster != null && sportProfile) {
                val broadcasterTokens = normalize(broadcaster).split(' ').filter { it.length >= 3 && it !in STOPWORDS }
                if (broadcasterTokens.any { " $it " in channelHaystack } && candidates.isEmpty()) {
                    consider(50, SportChannelConfidence.Broadcaster, null, channel.name)
                }
            }

            best?.let { matches += it }
        }

        val sorted = matches.sortedWith(
            compareByDescending<SportChannelMatch> { it.confidence.ordinal }
                .thenByDescending { it.score }
                .thenBy { it.start },
        )
        return SportChannelSearchResult(sorted, timeshift, archive)
    }
}
