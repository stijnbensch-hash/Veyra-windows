package com.veyra.windows.data.sports

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.AppPaths
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Wat Veyra over Sport bewaart (Apple: `SportsFavorites` + `SportsDisplayPreferences` in
 * `UserDefaults`): favoriete teams met naam en logo, welke sporten en competities aan staan
 * (zonder opgeslagen voorkeur: alles aan, zoals Apple), de TheSportsDB-aanvulling voor
 * ontbrekende teamlogo's en of uitslagen verborgen blijven.
 */
@Serializable
data class SportsPersistedState(
    val favoriteTeams: List<StoredFavoriteTeam> = emptyList(),
    /** null = nog nooit iets aangepast: alle sporten aan. */
    val enabledCategories: List<String>? = null,
    /** null = nog nooit iets aangepast: alle competities aan. */
    val enabledLeagueIds: List<String>? = null,
    val extraTeamBadges: Boolean = true,
    val hideScores: Boolean = false,
    /** Doelpuntmelding tijdens het kijken (Apple: `VeyraGoalAlertCenter.enabledKey`), standaard aan. */
    val goalAlerts: Boolean = true,
)

class SportsStore(val path: Path = AppPaths.dataDir().resolve("sports.json")) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val lock = Any()

    var state: SportsPersistedState by mutableStateOf(load())
        private set

    private fun load(): SportsPersistedState = runCatching {
        if (!Files.exists(path)) SportsPersistedState()
        else {
            val loaded = json.decodeFromString<SportsPersistedState>(Files.readString(path))
            loaded.copy(
                favoriteTeams = loaded.favoriteTeams.distinctBy { it.id },
                enabledCategories = loaded.enabledCategories?.distinct(),
                enabledLeagueIds = loaded.enabledLeagueIds?.distinct(),
            )
        }
    }.getOrElse { SportsPersistedState() }

    private fun update(transform: (SportsPersistedState) -> SportsPersistedState) {
        synchronized(lock) {
            val next = transform(state)
            if (next == state) return
            state = next
            persist(next)
        }
    }

    private fun persist(value: SportsPersistedState) {
        runCatching {
            Files.createDirectories(path.parent)
            val temp = path.resolveSibling("${path.fileName}.tmp")
            Files.writeString(temp, json.encodeToString(value))
            runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }
                .getOrElse {
                    Files.deleteIfExists(temp)
                    Files.writeString(path, json.encodeToString(value))
                }
        }
    }

    // MARK: - Favoriete teams

    fun favoriteTeams(): List<StoredFavoriteTeam> = state.favoriteTeams

    fun favoriteIds(): Set<String> = state.favoriteTeams.mapTo(HashSet()) { it.id }

    fun isFavoriteTeam(teamId: String): Boolean = state.favoriteTeams.any { it.id == teamId }

    fun isFavorite(match: SportsMatch): Boolean = isFavoriteTeam(match.home.id) || isFavoriteTeam(match.away.id)

    fun toggleFavorite(team: SportsTeam, league: SportsLeague? = null) {
        if (isFavoriteTeam(team.id)) removeFavorite(team.id) else addFavorite(team.toStored(league))
    }

    fun toggleFavorite(team: StoredFavoriteTeam) {
        if (isFavoriteTeam(team.id)) removeFavorite(team.id) else addFavorite(team)
    }

    fun setFavorite(team: SportsTeam, favorite: Boolean, league: SportsLeague? = null) {
        if (favorite) addFavorite(team.toStored(league)) else removeFavorite(team.id)
    }

    fun addFavorite(team: StoredFavoriteTeam) {
        val cleaned = team.copy(name = team.name.trim(), abbreviation = team.abbreviation.trim())
        if (cleaned.id.isEmpty() || cleaned.name.isEmpty()) return
        update { current ->
            val without = current.favoriteTeams.filterNot { it.id == cleaned.id }
            current.copy(favoriteTeams = without + cleaned)
        }
    }

    fun removeFavorite(teamId: String) = update { current ->
        current.copy(favoriteTeams = current.favoriteTeams.filterNot { it.id == teamId })
    }

    // MARK: - Welke sporten en competities aan staan

    fun enabledCategories(): Set<SportCategory> {
        val stored = state.enabledCategories ?: return SportCategory.entries.toSet()
        return stored.mapNotNull { raw -> SportCategory.entries.firstOrNull { it.name == raw } }.toSet()
    }

    fun enabledLeagueIds(): Set<String> {
        val stored = state.enabledLeagueIds ?: return SportsLeague.all.mapTo(HashSet()) { it.id }
        return stored.toSet()
    }

    fun isCategoryEnabled(category: SportCategory): Boolean = category in enabledCategories()

    /** Een competitie telt als zowel haar sport als de competitie zelf aan staan (gelijk aan Apple). */
    fun isLeagueEnabled(leagueId: String): Boolean {
        val league = SportsLeague.byId(leagueId) ?: return true
        return isCategoryEnabled(league.sport) && leagueId in enabledLeagueIds()
    }

    fun enabledLeagues(): List<SportsLeague> = SportsLeague.all.filter { isLeagueEnabled(it.id) }

    fun setCategory(category: SportCategory, enabled: Boolean) = update { current ->
        val categories = enabledCategories().toMutableSet()
        val leagues = enabledLeagueIds().toMutableSet()
        if (enabled) {
            categories.add(category)
            // Bij aanzetten van een sport gaan al haar competities mee aan (gelijk aan Apple).
            leagues.addAll(SportsLeague.all.filter { it.sport == category }.map { it.id })
        } else {
            categories.remove(category)
        }
        current.copy(
            enabledCategories = categories.map { it.name },
            enabledLeagueIds = leagues.toList(),
        )
    }

    fun setLeague(leagueId: String, enabled: Boolean) = update { current ->
        val league = SportsLeague.byId(leagueId)
        val categories = enabledCategories().toMutableSet()
        val leagues = enabledLeagueIds().toMutableSet()
        if (enabled) {
            leagues.add(leagueId)
            // Een competitie aanzetten in een sport die nog uit stond: dan die sport ook aan.
            league?.let { categories.add(it.sport) }
        } else {
            leagues.remove(leagueId)
        }
        current.copy(
            enabledCategories = categories.map { it.name },
            enabledLeagueIds = leagues.toList(),
        )
    }

    // MARK: - Overige weergavevoorkeuren

    fun extraTeamBadges(): Boolean = state.extraTeamBadges

    fun setExtraTeamBadges(enabled: Boolean) = update { it.copy(extraTeamBadges = enabled) }

    fun hideScores(): Boolean = state.hideScores

    fun setHideScores(enabled: Boolean) = update { it.copy(hideScores = enabled) }

    fun goalAlerts(): Boolean = state.goalAlerts

    fun setGoalAlerts(enabled: Boolean) = update { it.copy(goalAlerts = enabled) }
}

/** Het team zoals het in de favorietenlijst bewaard wordt (id + naam + afkorting + logo). */
fun SportsTeam.toStored(league: SportsLeague? = null): StoredFavoriteTeam = StoredFavoriteTeam(
    id = id,
    name = name,
    abbreviation = abbreviation,
    logoUrl = logoUrl,
    leagueId = league?.id,
)

/** Het ESPN-team-id achter het opgeslagen id: het deel na de laatste dubbele punt ("football/nfl:2555" → "2555"). */
fun StoredFavoriteTeam.espnTeamId(): String = id.substringAfterLast(':')
