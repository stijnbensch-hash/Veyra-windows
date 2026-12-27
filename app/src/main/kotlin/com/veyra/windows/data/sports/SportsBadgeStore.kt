package com.veyra.windows.data.sports

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * De TheSportsDB-badges voor teams waarvan ESPN geen logo meegaf (Apple: `SportsTeamBadgeStore`).
 * De badges staan in `%APPDATA%\Veyra\sports-badges.json`, zodat een team maar één keer opgezocht
 * wordt. De sleutel is de teamnaam in kleine letters; de waarde is de badge-URL.
 */
class SportsBadgeStore(val path: Path = AppPaths.dataDir().resolve("sports-badges.json")) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    private val lock = Any()
    private var cache: Map<String, String> = load()

    private fun load(): Map<String, String> = runCatching {
        if (!Files.exists(path)) emptyMap()
        else json.decodeFromString<Map<String, String>>(Files.readString(path))
    }.getOrElse { emptyMap() }

    fun all(): Map<String, String> = synchronized(lock) { cache }

    fun get(name: String): String? = synchronized(lock) { cache[key(name)] }

    fun put(name: String, url: String) {
        synchronized(lock) {
            if (cache[key(name)] == url) return
            cache = cache + (key(name) to url)
            persist(cache)
        }
    }

    private fun persist(value: Map<String, String>) {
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

    /**
     * Zoekt de badge voor een teamnaam bij TheSportsDB en bewaart hem. Alleen een team waarvan de
     * genormaliseerde naam overeenkomt (of elkaar bevat) telt, zodat "United" niet zomaar een
     * willekeurig ander team als logo krijgt.
     */
    suspend fun lookup(teamName: String, sport: String, db: TheSportsDbClient): String? {
        get(teamName)?.let { return it }
        val candidates = db.searchTeams(teamName, sport)
        val target = SportsTeamSearch.normalize(teamName)
        if (target.isEmpty()) return null
        val match = candidates.firstOrNull { SportsTeamSearch.normalize(it.name) == target }
            ?: candidates.firstOrNull { candidate ->
                val other = SportsTeamSearch.normalize(candidate.name)
                other.isNotEmpty() && (other.contains(target) || target.contains(other))
            }
            ?: return null
        val url = match.logoUrl ?: return null
        put(teamName, url)
        return url
    }

    private fun key(name: String): String = name.trim().lowercase()
}

/** De TheSportsDB-sportnaam voor een ESPN-sportcategorie. */
fun SportCategory.theSportsDbSport(): String = when (this) {
    SportCategory.Football -> "Soccer"
    SportCategory.AmericanFootball -> "American Football"
    SportCategory.Basketball -> "Basketball"
}
