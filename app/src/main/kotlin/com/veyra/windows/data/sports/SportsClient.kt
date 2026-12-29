package com.veyra.windows.data.sports

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * ESPN's publieke sport-endpoints, gelijk aan Apple's `ESPNScoresClient` en
 * `SportsLeagueExtrasService` (Shared/Sports). Dezelfde paden, dezelfde limieten en hetzelfde
 * Eastern-dagvenster voor scoreboards, zodat een wedstrijd op Windows bij dezelfde dag hoort als
 * op een Apple-toestel. De respons wordt met [EspnParsers] omgezet; cachen van stand, nieuws en
 * peilingen gebeurt hier met dezelfde tien minuten als Apple.
 */
class EspnSportsClient(
    private val http: OkHttpClient = sharedHttp(),
) {
    private val siteBase = "https://site.api.espn.com/apis/site/v2/sports"
    private val v2Base = "https://site.api.espn.com/apis/v2/sports"

    private val eastern: ZoneId = ZoneId.of("America/New_York")

    private class CacheEntry<T>(val at: Long, val value: T)

    private val lock = Any()
    private val standingsCache = HashMap<String, CacheEntry<List<SportsStandingGroup>>>()
    private val rankingsCache = HashMap<String, CacheEntry<List<SportsRankingList>>>()
    private val pollRanksCache = HashMap<String, CacheEntry<Map<String, Int>>>()
    private val newsCache = HashMap<String, CacheEntry<List<SportsNewsItem>>>()
    private val ttlMillis = 600_000L

    /** "Cache legen" (Apple: `AppCacheManager.clearAll` → `SportEventStore.clear`): standen, ranglijsten en nieuws weg. */
    fun clearCaches() {
        synchronized(lock) {
            standingsCache.clear()
            rankingsCache.clear()
            pollRanksCache.clear()
            newsCache.clear()
        }
    }

    /**
     * Wedstrijden van één dag. ESPN groepeert scoreboards naar Amerikaanse oostkustdagen, dus we
     * vragen de oostkustdagen op die de lokale dag overlappen en filteren daarna op de lokale dag.
     */
    suspend fun scoreboard(league: SportsLeague, dateMillis: Long, zone: ZoneId = ZoneId.systemDefault()): List<SportsMatch> {
        val start = SportsFormat.startOfDay(dateMillis, zone)
        val end = SportsFormat.shiftDay(dateMillis, 1, zone)
        val formatter = DateTimeFormatter.ofPattern("yyyyMMdd")
        val keys = sortedSetOf(
            Instant.ofEpochMilli(start).atZone(eastern).format(formatter),
            Instant.ofEpochMilli(end - 1).atZone(eastern).format(formatter),
        )
        val matches = ArrayList<SportsMatch>()
        for (key in keys) {
            matches += fetchScoreboard(league, key)
        }
        return matches
            .filter { it.date >= start && it.date < end }
            .associateBy { it.id }
            .values
            .sortedBy { it.date }
    }

    /**
     * Wedstrijden in een ruim venster (Apple: `ESPNScoresClient.matches(league:from:to:)`). ESPN
     * accepteert jaar- en maandwaarden voor `dates`, maar geen bereik met twee volledige datums;
     * daarom vragen we per maand en voegen we samen.
     */
    suspend fun scoreboardRange(league: SportsLeague, fromMillis: Long, toMillis: Long): List<SportsMatch> {
        val formatter = DateTimeFormatter.ofPattern("yyyyMM")
        var month = Instant.ofEpochMilli(fromMillis).atZone(eastern).withDayOfMonth(1).toLocalDate().atStartOfDay(eastern)
        val lastMonth = Instant.ofEpochMilli(toMillis).atZone(eastern).withDayOfMonth(1).toLocalDate().atStartOfDay(eastern)
        val matches = ArrayList<SportsMatch>()
        var succeeded = false
        while (!month.isAfter(lastMonth)) {
            runCatching { fetchScoreboard(league, month.format(formatter)) }
                .onSuccess { matches += it; succeeded = true }
            month = month.plusMonths(1)
        }
        if (!succeeded) throw java.io.IOException("ESPN-scoreboard niet bereikbaar")
        return matches
            .filter { it.date >= fromMillis && it.date < toMillis }
            .associateBy { it.id }
            .values
            .sortedBy { it.date }
    }

    private suspend fun fetchScoreboard(league: SportsLeague, dates: String): List<SportsMatch> {
        val url = buildUrl("$siteBase/${league.path}/scoreboard") { builder ->
            builder.addQueryParameter("dates", dates)
            builder.addQueryParameter("limit", EspnParsers.SCOREBOARD_LIMIT.toString())
            league.groups?.let { builder.addQueryParameter("groups", it) }
        } ?: return emptyList()
        val body = fetchText(url) ?: throw java.io.IOException("ESPN-scoreboard gaf geen antwoord")
        return EspnParsers.parseScoreboard(body, league)
    }

    /** Alle teams van een ESPN-pad (voor het zoeken naar favoriete teams). */
    suspend fun teams(leaguePath: String): List<SportsTeam> {
        val url = buildUrl("$siteBase/$leaguePath/teams") { builder ->
            builder.addQueryParameter("limit", EspnParsers.TEAMS_LIMIT.toString())
        } ?: return emptyList()
        val body = fetchText(url) ?: return emptyList()
        return runCatching { EspnParsers.parseTeams(body, leaguePath) }.getOrDefault(emptyList())
    }

    suspend fun summary(leaguePath: String, eventId: String): SportsMatchDetail? {
        val url = buildUrl("$siteBase/$leaguePath/summary") { it.addQueryParameter("event", eventId) } ?: return null
        val body = fetchText(url) ?: return null
        return runCatching { EspnParsers.parseSummary(body) }.getOrNull()
    }

    suspend fun standings(league: SportsLeague): List<SportsStandingGroup> {
        val key = league.path + "|" + (league.groups ?: "")
        synchronized(lock) { standingsCache[key]?.let { if (System.currentTimeMillis() - it.at < ttlMillis) return it.value } }
        val url = "$v2Base/${league.path}/standings"
        val body = fetchText(url)
        val groups = if (body != null) runCatching { EspnParsers.parseStandings(body, league.groups) }.getOrDefault(emptyList()) else emptyList()
        if (body != null) synchronized(lock) { standingsCache[key] = CacheEntry(System.currentTimeMillis(), groups) }
        return if (body != null) groups else synchronized(lock) { standingsCache[key]?.value ?: emptyList() }
    }

    suspend fun news(league: SportsLeague, limit: Int = 10): List<SportsNewsItem> {
        val key = league.path
        synchronized(lock) { newsCache[key]?.let { if (System.currentTimeMillis() - it.at < ttlMillis) return it.value } }
        val url = buildUrl("$siteBase/${league.path}/news") { it.addQueryParameter("limit", limit.toString()) } ?: return emptyList()
        val body = fetchText(url)
        val items = if (body != null) runCatching { EspnParsers.parseNews(body) }.getOrDefault(emptyList()) else emptyList()
        if (body != null) synchronized(lock) { newsCache[key] = CacheEntry(System.currentTimeMillis(), items) }
        return if (body != null) items else synchronized(lock) { newsCache[key]?.value ?: emptyList() }
    }

    suspend fun rankings(leaguePath: String): List<SportsRankingList> {
        synchronized(lock) { rankingsCache[leaguePath]?.let { if (System.currentTimeMillis() - it.at < ttlMillis) return it.value } }
        val url = "$siteBase/$leaguePath/rankings"
        val body = fetchText(url)
        val lists = if (body != null) runCatching { EspnParsers.parseRankings(body) }.getOrDefault(emptyList()) else emptyList()
        if (body != null) synchronized(lock) { rankingsCache[leaguePath] = CacheEntry(System.currentTimeMillis(), lists) }
        return if (body != null) lists else synchronized(lock) { rankingsCache[leaguePath]?.value ?: emptyList() }
    }

    suspend fun pollRanks(league: SportsLeague): Map<String, Int> {
        if (!EspnParsers.hasPoll(league.path)) return emptyMap()
        synchronized(lock) { pollRanksCache[league.path]?.let { if (System.currentTimeMillis() - it.at < ttlMillis) return it.value } }
        val ranks = EspnParsers.pollRanks(rankings(league.path))
        synchronized(lock) { pollRanksCache[league.path] = CacheEntry(System.currentTimeMillis(), ranks) }
        return ranks
    }

    suspend fun teamSchedule(leaguePath: String, teamId: String): List<SportsTeamGame> {
        val url = "$siteBase/$leaguePath/teams/$teamId/schedule"
        val body = fetchText(url) ?: return emptyList()
        return runCatching { EspnParsers.parseTeamSchedule(body, teamId) }.getOrDefault(emptyList())
    }

    suspend fun roster(leaguePath: String, teamId: String): List<SportsLineupGroup> {
        val url = "$siteBase/$leaguePath/teams/$teamId/roster"
        val body = fetchText(url) ?: return emptyList()
        return runCatching { EspnParsers.parseRoster(body) }.getOrDefault(emptyList())
    }

    /** Stand van een competitie, met de AP Top 25 als stand voor de virtuele "Top 25"-competitie. */
    suspend fun standingsOrPoll(league: SportsLeague): List<SportsStandingGroup> {
        val direct = standings(league)
        if (direct.isNotEmpty()) return direct
        if (EspnParsers.hasPoll(league.path)) {
            return EspnParsers.pollStandings(rankings(league.path))
        }
        return emptyList()
    }

    private fun buildUrl(base: String, add: (okhttp3.HttpUrl.Builder) -> Unit): String? {
        val builder = base.toHttpUrlOrNull()?.newBuilder() ?: return null
        add(builder)
        return builder.build().toString()
    }

    private suspend fun fetchText(url: String): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        runCatching {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else response.body?.string()
            }
        }.getOrNull()
    }

    companion object {
        const val USER_AGENT = "Veyra/Windows"

        fun sharedHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
    }
}

/**
 * TheSportsDB als tweede bron naast ESPN (Apple: `TheSportsDBKey` + `SportsTeamBadgeStore`):
 * het zoeken van teamlogo's op naam en het aanvullen van teams zonder ESPN-logo. De gratis
 * testsleutel "123" wordt net als bij Apple gebruikt als er geen eigen sleutel is ingesteld;
 * een eigen sleutel kan via de systeemeigenschap `veyra.thesportsdb.key`.
 */
class TheSportsDbClient(
    private val http: OkHttpClient = EspnSportsClient.sharedHttp(),
) {
    private val apiKey: String
        get() = System.getProperty("veyra.thesportsdb.key")
            ?.trim()
            ?.takeIf { key -> key.isNotEmpty() && key.all { it.isLetterOrDigit() } }
            ?: "123"

    /** Zoekt teams op naam; een lege [sport] betekent: maakt niet uit. */
    suspend fun searchTeams(name: String, sport: String = ""): List<SportsTeam> {
        val query = name.trim()
        if (query.isEmpty()) return emptyList()
        val url = "https://www.thesportsdb.com/api/v1/json/$apiKey/searchteams.php?t=${encode(query)}"
        val request = Request.Builder().url(url).header("User-Agent", EspnSportsClient.USER_AGENT).build()
        val body = withContext(Dispatchers.IO) {
            runCatching {
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.string()
                }
            }.getOrNull()
        } ?: return emptyList()
        return parseSearchTeams(body, sport)
    }

    companion object {
        /** De gratis testsleutel van TheSportsDB (gelijk aan Apple's terugvalwaarde). */
        const val FREE_KEY = "123"

        /**
         * Zet een `searchteams.php`-antwoord om in teams. Een team telt alleen als het een badge
         * heeft; de badge-URL krijgt `/medium` zoals bij Apple. [sport] filtert op `strSport`.
         */
        fun parseSearchTeams(json: String, sport: String = ""): List<SportsTeam> {
            val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
            val teams = root.optJSONArray("teams") ?: return emptyList()
            val out = ArrayList<SportsTeam>()
            for (i in 0 until teams.length()) {
                val team = teams.optJSONObject(i) ?: continue
                val teamSport = team.optString("strSport")
                if (sport.isNotEmpty() && !teamSport.equals(sport, ignoreCase = true)) continue
                val badge = team.optString("strBadge").trim()
                if (badge.isEmpty()) continue
                val nameValue = team.optString("strTeam").trim()
                if (nameValue.isEmpty()) continue
                val id = team.optString("idTeam").trim().ifEmpty { nameValue.lowercase() }
                val short = team.optString("strTeamShort").trim().ifEmpty { nameValue.take(3).uppercase() }
                val logo = badge.trimEnd('/') + "/medium"
                out += SportsTeam(
                    id = "tsdb:$id",
                    name = nameValue,
                    abbreviation = short,
                    logoUrl = logo,
                    accentRgb = SportsTeam.accent(
                        team.optString("strColour1").removePrefix("#"),
                        team.optString("strColour2").removePrefix("#"),
                    ),
                )
            }
            return out
        }

        private fun encode(value: String): String = java.net.URLEncoder.encode(value, Charsets.UTF_8)
    }
}

/**
 * Het zoeken in de teamlijst van ESPN (Apple: `SportsTeamDirectory.search`): naam of afkorting,
 * hoofdletter- en accentongevoelig. En dezelfde ontdubbeling als Apple: één keer per ESPN-pad.
 */
object SportsTeamSearch {
    fun matches(team: SportsTeam, query: String): Boolean {
        val q = normalize(query.trim())
        if (q.isEmpty()) return false
        return normalize(team.name).contains(q) || normalize(team.abbreviation).contains(q)
    }

    fun filter(teams: List<SportsTeam>, query: String): List<SportsTeam> =
        teams.filter { matches(it, query) }

    /** Kleine letters en zonder accenten, zodat "belgische" ook "Belgisch" vindt en "sporting" "Sporting". */
    fun normalize(value: String): String {
        val decomposed = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{M}+"), "").lowercase()
    }
}
