package com.veyra.windows.data.mdblist

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * MDBList (mdblist.com) met de eigen API-sleutel van de gebruiker: cijfers per titel en lijsten
 * als planken op Home (Apple: `MDBListClient` + `MDBListLists`, Google TV: `MdbListClient`).
 * Zonder sleutel wordt er niets gevraagd. Blokkerend: aanroepen vanaf een IO-draad.
 */
class MdbListClient(
    private val http: OkHttpClient = defaultHttp(),
    private val scoresBase: HttpUrl = "https://mdblist.com/api/".toHttpUrl(),
    private val apiBase: HttpUrl = "https://api.mdblist.com".toHttpUrl(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class Cached(val at: Long, val scores: MdbScores?)
    private val cache = ConcurrentHashMap<String, Cached>()
    @Volatile private var pausedUntil = 0L

    private fun get(url: HttpUrl): String? = try {
        http.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { response ->
            when {
                response.code in listOf(401, 402, 403, 429) -> {
                    pausedUntil = clock() + 30 * 60_000L
                    null
                }
                !response.isSuccessful -> null
                else -> response.body?.string()
            }
        }
    } catch (_: IOException) {
        null
    }

    fun scores(apiKey: String, tmdbId: Long, isMovie: Boolean): MdbScores? {
        val key = apiKey.trim().takeIf { it.isNotEmpty() } ?: return null
        if (tmdbId <= 0) return null
        val now = clock()
        if (now < pausedUntil) return null
        val cacheKey = (if (isMovie) "movie:" else "show:") + tmdbId
        cache[cacheKey]?.let { entry ->
            val ttl = if (entry.scores == null) 600_000L else 6 * 3600_000L
            if (now - entry.at < ttl) return entry.scores
        }
        val url = scoresBase.newBuilder()
            .addQueryParameter("apikey", key)
            .addQueryParameter("tm", tmdbId.toString())
            .addQueryParameter("m", if (isMovie) "movie" else "show")
            .build()
        val text = get(url)
        val parsed = text?.let { parseScores(it) }?.takeUnless { it.isEmpty }
        cache[cacheKey] = Cached(now, parsed)
        return parsed
    }

    fun myLists(apiKey: String): List<MdbShelfList> = lists(apiKey, "/lists/user")
    fun topLists(apiKey: String): List<MdbShelfList> = lists(apiKey, "/lists/top")
    fun search(apiKey: String, query: String): List<MdbShelfList> = lists(apiKey, "/lists/search", mapOf("query" to query))

    /** Een lijst op nummer of via een mdblist.com/lists/{gebruiker}/{lijst}-link. */
    fun resolve(apiKey: String, input: String): MdbShelfList? {
        val text = input.trim()
        if (text.isEmpty()) return null
        text.toIntOrNull()?.let { return lists(apiKey, "/lists/$it").firstOrNull() }
        val url = runCatching { (if (text.startsWith("http")) text else "https://$text").toHttpUrl() }.getOrNull() ?: return null
        if (!(url.host == "mdblist.com" || url.host.endsWith(".mdblist.com"))) return null
        val parts = url.pathSegments.filter { it.isNotEmpty() }
        val index = parts.indexOf("lists")
        if (index < 0 || parts.size < index + 3) return null
        return lists(apiKey, "/lists/${parts[index + 1]}/${parts[index + 2]}").firstOrNull()
    }

    private fun lists(apiKey: String, path: String, extra: Map<String, String> = emptyMap()): List<MdbShelfList> {
        val key = apiKey.trim().takeIf { it.isNotEmpty() } ?: return emptyList()
        if (clock() < pausedUntil) return emptyList()
        val builder = apiBase.newBuilder()
        path.split('/').filter { it.isNotEmpty() }.forEach { builder.addPathSegment(it) }
        builder.addQueryParameter("apikey", key)
        extra.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        return get(builder.build())?.let { parseLists(it) } ?: emptyList()
    }

    fun items(apiKey: String, listId: Int, limit: Int = 100): List<MdbListEntry> {
        val key = apiKey.trim().takeIf { it.isNotEmpty() } ?: return emptyList()
        if (clock() < pausedUntil) return emptyList()
        val url = apiBase.newBuilder()
            .addPathSegment("lists")
            .addPathSegment(listId.toString())
            .addPathSegment("items")
            .addQueryParameter("apikey", key)
            .addQueryParameter("limit", limit.coerceIn(1, 100).toString())
            .build()
        return get(url)?.let { parseItems(it) } ?: emptyList()
    }

    companion object {
        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()

        /** `{"ratings":[{"source":"imdb","value":8.1,"score":81},...]}` zoals in Apple's `MDBListClient.parse`. */
        fun parseScores(text: String): MdbScores? {
            val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
            if (json.optString("error").isNotBlank()) return null
            val ratings = json.optJSONArray("ratings") ?: return MdbScores()
            var out = MdbScores()
            for (i in 0 until ratings.length()) {
                val r = ratings.optJSONObject(i) ?: continue
                val value = r.optDouble("value", 0.0).takeIf { it.isFinite() && it > 0 }
                val score = r.optDouble("score", 0.0).takeIf { it.isFinite() && it > 0 }
                fun tenth(): Double? = score?.div(10) ?: value?.let { if (it > 10) it / 10 else it }
                out = when (r.optString("source").lowercase()) {
                    "imdb" -> out.copy(imdb = value ?: score?.div(10))
                    "tmdb" -> out.copy(tmdb = tenth())
                    "trakt" -> out.copy(trakt = tenth())
                    "tomatoes" -> out.copy(tomatometer = (value ?: score)?.roundToInt())
                    "tomatoesaudience" -> out.copy(popcornmeter = (value ?: score)?.roundToInt())
                    "metacritic" -> out.copy(metacritic = (value ?: score)?.roundToInt())
                    "letterboxd" -> out.copy(letterboxd = value ?: score?.div(20))
                    "myanimelist" -> out.copy(mal = score?.div(10) ?: value)
                    else -> out
                }
            }
            return out
        }

        fun parseLists(text: String): List<MdbShelfList> {
            fun one(o: JSONObject): MdbShelfList? {
                val id = o.optInt("id", -1).takeIf { it > 0 } ?: return null
                return MdbShelfList(
                    id = id,
                    name = o.optString("name").ifBlank { o.optString("slug").ifBlank { "MDBList $id" } },
                    user = o.optString("user_name").takeIf { it.isNotBlank() },
                    mediaType = o.optString("mediatype").takeIf { it.isNotBlank() },
                    itemCount = o.optInt("items", -1).takeIf { it >= 0 },
                )
            }
            val trimmed = text.trim()
            return runCatching {
                if (trimmed.startsWith("[")) {
                    val array = JSONArray(trimmed)
                    (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(::one) }
                } else {
                    listOfNotNull(one(JSONObject(trimmed)))
                }
            }.getOrDefault(emptyList())
        }

        fun parseItems(text: String): List<MdbListEntry> {
            val trimmed = text.trim()
            fun from(o: JSONObject, series: Boolean): MdbListEntry? {
                val tmdb = o.optLong("tmdb_id", -1).takeIf { it > 0 } ?: return null
                val title = o.optString("title").ifBlank { "Titel" }
                return MdbListEntry(
                    title = title,
                    tmdbId = tmdb,
                    imdbId = o.optString("imdb_id").takeIf { it.isNotBlank() },
                    year = o.optInt("release_year", 0).takeIf { it > 0 },
                    isSeries = series,
                )
            }
            val json = runCatching { JSONObject(trimmed) }.getOrNull()
            if (json != null) {
                fun rows(name: String, series: Boolean): List<MdbListEntry> {
                    val array = json.optJSONArray(name) ?: return emptyList()
                    return (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let { from(it, series) } }
                }
                val movies = rows("movies", false)
                val shows = rows("shows", true)
                if (movies.isNotEmpty() || shows.isNotEmpty()) return movies + shows
            }
            val array = runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val series = o.optString("mediatype") == "show"
                from(o, series)
            }
        }
    }
}
