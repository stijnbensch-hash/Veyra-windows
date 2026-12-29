package com.veyra.windows.data.sports

import java.time.ZoneId

/** Het filter boven de wedstrijdlijst op de Sport-pagina (Apple: `SportsFilterIOS`). */
enum class SportsFilter(val label: String) {
    All("Alles"),
    Live("Live"),
    Upcoming("Programma"),
    Results("Uitslagen"),
    ;

    fun accepts(match: SportsMatch): Boolean = when (this) {
        All -> true
        Live -> match.phase == SportsMatch.Phase.Live
        Upcoming -> match.phase == SportsMatch.Phase.Scheduled
        Results -> match.phase == SportsMatch.Phase.Finished
    }
}

/**
 * De rekenregels van het Sport-scherm, gescheiden van de schermcode zodat ze zonder Compose te
 * testen zijn en op één plek hetzelfde doen als Apple's `SportsStore` en `VeyraSportsHome`.
 */
object SportsLogic {
    /** Dezelfde wedstrijd kan uit een conference én uit de Top 25-competitie komen; die telt één keer. */
    private fun matchKey(match: SportsMatch): String =
        "${match.date}|${match.home.id}|${match.away.id}"

    /**
     * Eén wedstrijd is één regel, ook als de bron hem twee keer levert (Apple's
     * `VeyraSportFixtureList.split`, 27 december 2026): hetzelfde id maar één keer, en een duel
     * tussen twee conferences (of tussen een conference en de Top 25) onder één competitie. Welke
     * competitie wint hangt af van [leagueOrder], niet van welk antwoord toevallig eerst binnenkwam.
     * De pagina en de tegel van de andere competitie houden hun eigen wedstrijd via hun eigen
     * competitieverzoek; hier gaat het om wat "Vandaag", "Binnenkort" en de meldingen tonen.
     */
    fun visibleFixtures(
        matches: List<SportsMatch>,
        leagueOrder: Map<String, Int> = SportsLeague.all.mapIndexed { index, league -> league.id to index }.toMap(),
    ): List<SportsMatch> {
        val list = ArrayList<SportsMatch>(matches.size)
        val seenIds = HashSet<String>()
        for (match in matches) if (seenIds.add(match.id)) list += match
        val owner = HashMap<String, Pair<Int, Int>>()
        list.forEachIndexed { index, match ->
            if (match.league.rankedOnly) return@forEachIndexed
            val key = matchKey(match)
            val order = leagueOrder[match.league.id] ?: Int.MAX_VALUE
            val current = owner[key]
            if (current == null || order < current.second) owner[key] = index to order
        }
        return list.filterIndexed { index, match ->
            val holder = owner[matchKey(match)]
            if (match.league.rankedOnly) holder == null else holder == null || holder.first == index
        }
    }

    /**
     * De rij bovenaan ("Highlights"): live eerst, dan favorieten, dan programma, dan uitslagen;
     * dubbele wedstrijden (conference + Top 25) vallen samen en de conference-competitie wint.
     */
    fun highlights(matches: List<SportsMatch>, favorites: Set<String>, limit: Int = 12): List<SportsMatch> {
        val seen = HashSet<String>()
        val unique = matches
            .sortedBy { if (it.league.rankedOnly) 1 else 0 }
            .filter { seen.add(matchKey(it)) }
        fun rank(match: SportsMatch): Int {
            val phaseRank = when (match.phase) {
                SportsMatch.Phase.Live -> 0
                SportsMatch.Phase.Scheduled -> 2
                SportsMatch.Phase.Finished -> 4
                SportsMatch.Phase.Postponed -> 6
            }
            val favoriteRank = if (match.home.id in favorites || match.away.id in favorites) 0 else 1
            return phaseRank + favoriteRank
        }
        return unique.sortedWith(compareBy<SportsMatch> { rank(it) }.thenBy { it.date }).take(limit)
    }

    /** De wedstrijden die op de gekozen dag vallen (lokale tijdzone). */
    fun onDay(matches: List<SportsMatch>, dayMillis: Long, zone: ZoneId = ZoneId.systemDefault()): List<SportsMatch> {
        val start = SportsFormat.startOfDay(dayMillis, zone)
        val end = SportsFormat.shiftDay(dayMillis, 1, zone)
        return matches.filter { it.date >= start && it.date < end }.sortedBy { it.date }
    }

    /** Past het filter en (optioneel) het zoekveld op team- of competitienaam toe. */
    fun visible(
        matches: List<SportsMatch>,
        filter: SportsFilter,
        query: String = "",
        favorites: Set<String> = emptySet(),
        onlyFavorites: Boolean = false,
    ): List<SportsMatch> {
        val q = SportsTeamSearch.normalize(query.trim())
        return matches.filter { match ->
            if (!filter.accepts(match)) return@filter false
            if (onlyFavorites && match.home.id !in favorites && match.away.id !in favorites) return@filter false
            if (q.isEmpty()) return@filter true
            SportsTeamSearch.normalize(match.home.name).contains(q) ||
                SportsTeamSearch.normalize(match.away.name).contains(q) ||
                SportsTeamSearch.normalize(match.league.name).contains(q)
        }.sortedWith(compareBy<SportsMatch> { it.date }.thenBy { it.id })
    }

    /** Groepeert per competitie in de vaste volgorde van `SportsLeague.all`. */
    fun groupedByLeague(matches: List<SportsMatch>): List<Pair<SportsLeague, List<SportsMatch>>> {
        val byLeague = matches.groupBy { it.league.id }
        return SportsLeague.all.mapNotNull { league ->
            val list = byLeague[league.id]?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            league to list.sortedBy { it.date }
        }
    }

    /** De wedstrijden van een competitie (alleen die van dezelfde competitie-id). */
    fun leagueMatches(matches: List<SportsMatch>, league: SportsLeague): List<SportsMatch> =
        matches.filter { it.league.id == league.id }.sortedBy { it.date }

    /** De wedstrijden van een team (op team-id). */
    fun teamMatches(matches: List<SportsMatch>, teamId: String): List<SportsMatch> =
        matches.filter { it.home.id == teamId || it.away.id == teamId }.sortedBy { it.date }

    /**
     * Werkt de wedstrijden van één competitie bij na een geslaagde verversing, en laat de oude
     * wedstrijden van die competitie staan als de aanvraag mislukte (Apple: `failedLeagues`).
     * Wedstrijden van uitgeschakelde competities verdwijnen meteen.
     */
    fun mergeLeague(
        current: List<SportsMatch>,
        leagueId: String,
        fresh: List<SportsMatch>?,
        isLeagueEnabled: (String) -> Boolean,
    ): List<SportsMatch> {
        val next = ArrayList<SportsMatch>()
        for (match in current) {
            if (match.league.id == leagueId) continue
            if (!isLeagueEnabled(match.league.id)) continue
            next += match
        }
        if (fresh != null) {
            next += fresh.filter { isLeagueEnabled(it.league.id) }
        } else {
            next += current.filter { it.league.id == leagueId && isLeagueEnabled(it.league.id) }
        }
        return next.sortedWith(compareBy<SportsMatch> { it.date }.thenBy { it.id })
    }

    /** De favoriete wedstrijden uit een lijst, voor de sectie "Jouw teams" bovenaan. */
    fun favoriteMatches(matches: List<SportsMatch>, favorites: Set<String>): List<SportsMatch> =
        matches.filter { it.home.id in favorites || it.away.id in favorites }.sortedBy { it.date }

    /**
     * Vult teams zonder ESPN-logo aan met een TheSportsDB-badge (op exacte naam, hoofdletterongevoelig).
     * Teams met een eigen logo blijven ongemoeid. Gelijk aan Apple's `SportsTeamBadgeStore.enriched`.
     */
    fun withBadges(matches: List<SportsMatch>, badges: Map<String, String>): List<SportsMatch> {
        if (badges.isEmpty()) return matches
        fun enrich(team: SportsTeam): SportsTeam {
            if (!team.logoUrl.isNullOrEmpty()) return team
            val badge = badges[team.name.lowercase()] ?: return team
            return team.copy(logoUrl = badge)
        }
        return matches.map { m ->
            val home = enrich(m.home)
            val away = enrich(m.away)
            if (home == m.home && away == m.away) m else m.copy(home = home, away = away)
        }
    }

    /**
     * De wedstrijd als "teamlijst" voor een wedstrijdrij: thuis boven, uit onder, zoals Apple's
     * dubbele rij. Geeft per regel de teamnaam, het logo, de rang en de score.
     */
    data class TeamLine(val team: SportsTeam, val rank: Int?, val score: String?)

    fun lines(match: SportsMatch): List<TeamLine> = listOf(
        TeamLine(match.home, match.homeRank, match.homeScore),
        TeamLine(match.away, match.awayRank, match.awayScore),
    )

    /**
     * De score zoals die getoond mag worden: verborgen voor een afgelopen of lopende wedstrijd als
     * de kijker uitslagen heeft verborgen (spoilerbeveiliging), en nooit voor een programma.
     */
    fun visibleScores(match: SportsMatch, hideScores: Boolean): Pair<String?, String?> {
        if (!match.showsScore || hideScores) return null to null
        return match.homeScore to match.awayScore
    }

    /**
     * De standaardcompetities die op het Sport-scherm horen: alle competities die aan staan, in de
     * vaste volgorde. Met een lege lijst is er niets aan en toont het scherm de onboarding.
     */
    fun activeLeagues(enabled: Set<String>, categories: Set<SportCategory>): List<SportsLeague> =
        SportsLeague.all.filter { it.id in enabled && it.sport in categories }
}
