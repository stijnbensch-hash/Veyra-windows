package com.veyra.windows.data.home

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.data.iptv.RepeatRule
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.IOException
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * De twee extra bronnen van "Meer uit mijn regio" naast TMDB's catalogus (Apple's
 * `VeyraRegionalSeries` + `VeyraLivePremieres`):
 *  1. TVmaze: het programmaschema van je land voor de komende vier dagen; een eerste aflevering
 *     van een scripted, documentaire-, animatie- of realityserie gaat via IMDb-id naar TMDB.
 *  2. Je eigen zendergids: een eerste aflevering van een reeks die de komende 36 uur begint,
 *     op de titel exact in TMDB opgezocht.
 *
 * Alleen titels, id's en een landcode gaan over de lijn; geen account. TVmaze staat twintig
 * verzoeken per tien seconden toe, dus de vier dagen gaan één voor één met een korte pauze.
 */
object RegionalPremieres {
    const val HORIZON_MS = 36L * 3_600_000L
    const val SCHEDULE_DAYS = 4
    const val MAXIMUM_LOOKUPS = 6
    const val GUIDE_LIMIT = 40
    const val GUIDE_MINIMUM_AIRING_MS = 15L * 60_000L
    const val PAUSE_MS = 300L
    const val REQUEST_TIMEOUT_SECONDS = 15L

    /** Soorten programma die een nieuwe serie kunnen zijn; nieuws, sport en praatprogramma's niet. */
    val SERIES_TYPES: Set<String> = setOf("Scripted", "Documentary", "Animation", "Reality")

    /**
     * De titels van eerste afleveringen in je eigen gids de komende 36 uur (Apple:
     * `VeyraLivePremieres.titles`): seizoen 1 aflevering 1, geen herhaling, minstens een
     * kwartier, geen gat in de gids, zonder herhalingslabel en zonder dubbele titel.
     */
    fun guideTitles(
        lineup: List<Pair<IptvChannel, List<IptvProgramme>>>,
        now: Long,
        limit: Int = GUIDE_LIMIT,
    ): List<String> {
        if (limit <= 0) return emptyList()
        val until = now + HORIZON_MS
        val seen = HashSet<String>()
        val titles = ArrayList<String>()
        for ((_, programmes) in lineup) {
            for (programme in programmes) {
                if (programme.start > until || programme.end <= now) continue
                if (NewOnChannelsRule.isFiller(programme.title)) continue
                if (programme.isRepeat) continue
                if (programme.season != 1 || programme.episode != 1) continue
                if (programme.end - programme.start < GUIDE_MINIMUM_AIRING_MS) continue
                val title = RepeatRule.cleanTitle(programme.title).trim()
                if (title.isEmpty()) continue
                if (!seen.add(title.lowercase(Locale.ROOT))) continue
                titles.add(title)
                if (titles.size >= limit) return titles
            }
        }
        return titles
    }

    /**
     * De IMDb-id's van seizoenpremières in TVmaze' programmaschema van één dag (Apple:
     * `VeyraRegionalSeries.scheduledPremieres`). Alleen seizoen 1 aflevering 1, een serie van een
     * passend soort en een IMDb-id; in de volgorde van TVmaze en zonder herhaling.
     */
    fun scheduleImdbIds(body: String): List<String> {
        val episodes = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        val ids = ArrayList<String>()
        val seen = HashSet<String>()
        for (index in 0 until episodes.length()) {
            val episode = episodes.optJSONObject(index) ?: continue
            if (episode.optInt("season", -1) != 1 || episode.optInt("number", -1) != 1) continue
            val show = episode.optJSONObject("show") ?: continue
            val type = show.optString("type")
            if (type !in SERIES_TYPES) continue
            val imdb = show.optJSONObject("externals")?.optString("imdb").orEmpty()
            if (!imdb.startsWith("tt")) continue
            if (seen.add(imdb)) ids.add(imdb)
        }
        return ids
    }

    /** De schema-id's van de komende vier dagen, één verzoek per dag met een korte pauze ertussen. */
    suspend fun scheduleImdbIds(
        country: String,
        today: LocalDate,
        fetch: suspend (String) -> String? = ::fetchSchedule,
        pauseMs: Long = PAUSE_MS,
    ): List<String> {
        val code = country.trim().uppercase(Locale.ROOT)
        if (code.length != 2) return emptyList()
        val found = LinkedHashSet<String>()
        for (offset in 0 until SCHEDULE_DAYS) {
            val date = today.plusDays(offset.toLong()).toString()
            val body = fetch("https://api.tvmaze.com/schedule?country=$code&date=$date")
            if (body != null) found.addAll(scheduleImdbIds(body))
            if (offset < SCHEDULE_DAYS - 1 && pauseMs > 0L) delay(pauseMs)
        }
        return found.toList()
    }

    private const val CACHE_LIFE_MS = 30L * 60_000L
    private data class ScheduleCacheEntry(val date: LocalDate, val ids: List<String>, val fetchedAt: Long)
    private val scheduleCache = HashMap<String, ScheduleCacheEntry>()

    /** Onthoudt het schema een half uur per land (Apple's `VeyraRegionalSeries.lifetime`). */
    fun clearCache() {
        synchronized(scheduleCache) { scheduleCache.clear() }
    }

    private suspend fun cachedScheduleImdbIds(
        country: String,
        today: LocalDate,
        fetch: suspend (String) -> String?,
        pauseMs: Long,
        now: Long,
    ): List<String> {
        val code = country.trim().uppercase(Locale.ROOT)
        if (code.length != 2) return emptyList()
        synchronized(scheduleCache) {
            val entry = scheduleCache[code]
            if (entry != null && entry.date == today && now - entry.fetchedAt < CACHE_LIFE_MS) return entry.ids
        }
        val ids = scheduleImdbIds(code, today, fetch, pauseMs)
        synchronized(scheduleCache) { scheduleCache[code] = ScheduleCacheEntry(today, ids, now) }
        return ids
    }

    /**
     * De premieres uit je eigen gids en van TVmaze, opgezocht in TMDB: eigen gids eerst (de
     * titel moet exact kloppen), dan het schema van de zenders (via IMDb-id). Hooguit zes
     * opzoekingen per bron, zoals Apple.
     */
    suspend fun collect(
        client: TmdbClient,
        country: String,
        guideTitles: List<String>,
        today: LocalDate = LocalDate.now(),
        fetch: suspend (String) -> String? = ::fetchSchedule,
        pauseMs: Long = PAUSE_MS,
        now: Long = System.currentTimeMillis(),
    ): List<CatalogItem> {
        val guided = guideTitles.take(MAXIMUM_LOOKUPS).mapNotNull { client.findSeriesByTitle(it) }
        val scheduled = cachedScheduleImdbIds(country, today, fetch, pauseMs, now)
            .take(MAXIMUM_LOOKUPS)
            .mapNotNull { client.findSeriesByImdb(it) }
        return (guided + scheduled).distinctBy { it.key }
    }

    /** Titels vergelijken zoals Apple's `VeyraNowBrain.normalized`: geen accenten, "(2024)" eraf, kleine letters. */
    fun normalizedTitle(title: String): String {
        var text = title.trim()
        val open = text.indexOf('(')
        if (open > 0 && text.endsWith(")")) text = text.substring(0, open)
        val folded = Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
        val allowed = folded.filter { it.isLetterOrDigit() || it == ' ' }
        return allowed.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    }
}

/** Het netwerkverzoek voor het TVmaze-schema; staat apart zodat de volgorde in tests vastligt. */
private val scheduleHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(RegionalPremieres.REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(RegionalPremieres.REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(RegionalPremieres.REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()
}

private suspend fun fetchSchedule(url: String): String? {
    val request = Request.Builder().url(url).header("Accept", "application/json").build()
    return try {
        scheduleHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string()
        }
    } catch (_: IOException) {
        null
    }
}
