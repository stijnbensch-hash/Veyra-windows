package com.veyra.windows.data.sports

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Alle teams uit de ondersteunde competities om in Instellingen een favoriet team te zoeken
 * (Apple: `SportsTeamDirectory`). Net als bij Apple wordt `/teams` één keer per ESPN-pad
 * opgehaald — ESPN's `groups`-filter doet op `/teams` niets, dus de tien
 * college-football-conferences zouden anders tien keer dezelfde 762 teams geven — en bewaart
 * de lijst in het geheugen voor de rest van de sessie.
 */
class SportsTeamDirectory(private val client: EspnSportsClient) {
    var teams: List<SportsTeam> = emptyList()
        private set

    var loaded: Boolean = false
        private set

    var loading: Boolean = false
        private set

    suspend fun load(): List<SportsTeam> {
        if (loaded) return teams
        if (loading) return teams
        loading = true
        val paths = ArrayList<String>()
        val seen = HashSet<String>()
        for (league in SportsLeague.all) {
            if (seen.add(league.path)) paths.add(league.path)
        }
        val results = coroutineScope {
            paths.map { path -> async { runCatching { client.teams(path) }.getOrDefault(emptyList()) } }.awaitAll()
        }
        val unique = LinkedHashMap<String, SportsTeam>()
        for (team in results.flatten()) {
            if (!unique.containsKey(team.id)) unique[team.id] = team
        }
        teams = unique.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        loaded = teams.isNotEmpty()
        loading = false
        return teams
    }

    fun search(query: String): List<SportsTeam> = SportsTeamSearch.filter(teams, query)
}
