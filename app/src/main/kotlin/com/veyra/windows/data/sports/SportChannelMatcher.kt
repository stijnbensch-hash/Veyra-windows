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

    /**
     * Vaste schrijfwijzen per ploeg (Apple: `teamAliasGroups`). Alleen echt gangbare namen: een
     * alias die ook een andere ploeg kan zijn ("Madrid", "Milaan") staat er niet in, want die zou
     * de verkeerde wedstrijd als zeker aanmerken en dat is de duurste fout van deze matcher.
     */
    private val TEAM_ALIAS_GROUPS: List<Pair<List<String>, List<String>>> = listOf(
        listOf("manchester united") to listOf("man utd", "man united", "manchester utd"),
        listOf("manchester city") to listOf("man city"),
        listOf("tottenham hotspur", "tottenham") to listOf("spurs"),
        listOf("wolverhampton wanderers", "wolverhampton") to listOf("wolves"),
        listOf("newcastle united") to listOf("newcastle"),
        listOf("brighton hove albion", "brighton") to listOf("brighton"),
        listOf("paris saint germain") to listOf("psg"),
        listOf("bayern munchen", "bayern munich") to listOf("bayern"),
        listOf("borussia dortmund") to listOf("dortmund", "bvb"),
        listOf("internazionale", "inter milan") to listOf("inter"),
        listOf("juventus") to listOf("juve"),
        listOf("ajax") to listOf("afc ajax"),
        listOf("psv") to listOf("psv eindhoven"),
        listOf("feyenoord") to listOf("feyenoord rotterdam"),
        listOf("club brugge") to listOf("brugge"),
        listOf("anderlecht") to listOf("rsc anderlecht"),
        listOf("atletico madrid") to listOf("atletico"),
        listOf("barcelona") to listOf("barca"),
        listOf("liverpool") to listOf("lfc"),
        listOf("arsenal") to listOf("gunners"),
        listOf("chelsea") to listOf("cfc"),
        listOf("los angeles lakers", "la lakers") to listOf("lakers"),
        listOf("boston celtics") to listOf("celtics"),
        listOf("new york yankees") to listOf("yankees"),
        listOf("kansas city chiefs") to listOf("chiefs", "kc chiefs"),
        listOf("san francisco 49ers") to listOf("49ers"),
    )

    private val QUALIFIER_GROUPS: Map<String, String> = mapOf(
        "women" to "women", "womens" to "women", "vrouwen" to "women", "dames" to "women",
        "ladies" to "women", "feminin" to "women", "feminine" to "women", "damen" to "women",
        "youth" to "youth", "jeugd" to "youth", "junioren" to "youth", "jong" to "youth",
        "primavera" to "youth", "beloften" to "reserve",
        "reserve" to "reserve", "reserves" to "reserve", "reserven" to "reserve",
    )

    private fun aliasesFor(team: String): List<String> {
        val name = normalize(team)
        if (name.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        for ((canonical, aliases) in TEAM_ALIAS_GROUPS) {
            if (canonical.any { name == it || name.contains(it) }) {
                for (alias in aliases) {
                    if (alias != name && alias !in out) out += alias
                }
            }
        }
        return out
    }

    /**
     * Een wedstrijd van vrouwen, jeugd of reserves is een andere wedstrijd dan die van het eerste
     * elftal, ook als de ploegnaam hetzelfde is. Een gids die de klasse weglaat mag; een gids die
     * "Ajax Vrouwen" noemt bij een wedstrijd van het eerste elftal is zeker de verkeerde uitzending.
     */
    fun qualifiers(text: String): Set<String> {
        val found = mutableSetOf<String>()
        val words = normalize(text).split(' ').filter { it.isNotEmpty() }
        for ((index, word) in words.withIndex()) {
            QUALIFIER_GROUPS[word]?.let { found += it }
            // Engelse jeugdelftallen (U21, U19, U17) en de Nederlandse korte notatie (O19, O21):
            // "Nederland O19" is het jeugdelftal, niet het eerste elftal.
            if (word.length == 3 && (word.startsWith("u") || word.startsWith("o")) &&
                word.substring(1).toIntOrNull()?.let { it <= 23 } == true
            ) {
                found += "youth"
            }
            if (word == "onder" && index + 1 < words.size && words[index + 1].toIntOrNull()?.let { it <= 23 } == true) {
                found += "youth"
            }
        }
        return found
    }

    fun qualifierConflicts(fixture: String, candidate: String): Boolean {
        val wanted = qualifiers(fixture)
        val offered = qualifiers(candidate)
        return !offered.all { it in wanted }
    }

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
        // Ook de namen waaronder een ploeg in een gids voorkomt: "Man Utd" voor Manchester United,
        // "Spurs" voor Tottenham, "PSG" voor Paris Saint-Germain. Een alias telt als volledige naam.
        for (alias in aliasesFor(team.name)) {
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
        val fixtureText = listOf(match.home.name, match.away.name, match.league.name).joinToString(" ")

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
                // Een vrouwen-, jeugd- of reserveteam in de gids past niet bij een wedstrijd van
                // het eerste elftal, ook al staat dezelfde ploegnaam erin.
                if (qualifierConflicts(fixtureText, listOf(programme.title, programme.subtitle).joinToString(" "))) {
                    continue
                }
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
            if (qualifierConflicts(fixtureText, channel.name)) continue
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
