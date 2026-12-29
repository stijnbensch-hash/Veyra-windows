package com.veyra.windows.data.trakt

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit

/**
 * Exacte uitzendtijden van afleveringen uit TVmaze (gratis, zonder sleutel of account).
 * Apple: `Shared/Core/Metadata/TVmazeAirTimes.swift`.
 *
 * Trakt zet bij sommige series een plaatsvervanger (middernacht UTC) in plaats van het echte uur;
 * alleen dan vraagt Veyra TVmaze om de echte tijd. Een bestaande, echte Trakt-tijd blijft altijd
 * staan. Er gaat alleen een IMDb-id en seizoen/aflevering naar de dienst.
 *
 * TVmaze vraagt bij gebruik bronvermelding en beperkt tot 20 verzoeken per 10 seconden; de
 * verzoeken lopen daarom één voor één (via [mutex]) en de uitkomst wordt een dag bewaard.
 */
class TVmazeAirTimes(
    private val baseUrl: String = "https://api.tvmaze.com",
    private val get: (HttpUrl) -> String? = ::tvmazeHttpGet,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class Cached(val date: Long?, val fetchedAt: Long)

    private val mutex = Mutex()
    private val showIds = HashMap<String, Int>()
    private val cache = HashMap<String, Cached>()

    /**
     * De echte uitzendtijd, of `null` als TVmaze die niet (precies genoeg) kent. Alleen een tijd
     * binnen een dag van de opgegeven datum ([near]) wordt geaccepteerd.
     */
    suspend fun airDate(imdbId: String?, season: Int, episode: Int, near: Long): Long? {
        if (imdbId == null || !imdbId.startsWith("tt") || season <= 0 || episode <= 0) return null
        val key = "$imdbId:$season:$episode"
        return mutex.withLock {
            val hit = cache[key]
            if (hit != null && clock() - hit.fetchedAt < CACHE_LIFE_MS) {
                validated(hit.date, near)
            } else {
                val date = fetch(imdbId, season, episode)
                cache[key] = Cached(date, clock())
                validated(date, near)
            }
        }
    }

    /**
     * Vult de kalender van Trakt aan met TVmaze: alleen afleveringen waarvan Trakt alleen de dag
     * kent (`isDateOnly`, de middernacht-UTC-plaatsvervanger) gaan langs TVmaze. Films en echte
     * tijden blijven ongemoeid.
     */
    suspend fun applyToCalendar(entries: List<TraktCalendarEntry>): List<TraktCalendarEntry> =
        entries.map { entry ->
            val imdbId = entry.imdbId
            val season = entry.season
            val number = entry.number
            if (entry.isMovie || !entry.isDateOnly || imdbId == null || season == null || number == null) {
                return@map entry
            }
            val exact = airDate(imdbId, season, number, entry.airAt)
            if (exact != null) entry.copy(airAt = exact, isDateOnly = false) else entry
        }

    private fun validated(date: Long?, near: Long): Long? {
        if (date == null) return null
        return if (kotlin.math.abs(date - near) <= MAX_OFFSET_MS) date else null
    }

    private fun fetch(imdbId: String, season: Int, episode: Int): Long? {
        val showId = showId(imdbId) ?: return null
        val url = url("shows/$showId/episodebynumber")
            .newBuilder()
            .addQueryParameter("season", season.toString())
            .addQueryParameter("number", episode.toString())
            .build()
        return TVmazeParse.episodeAirTime(get(url))
    }

    private fun showId(imdbId: String): Int? {
        showIds[imdbId]?.let { return it }
        val url = url("lookup/shows").newBuilder().addQueryParameter("imdb", imdbId).build()
        val id = TVmazeParse.showId(get(url)) ?: return null
        showIds[imdbId] = id
        return id
    }

    private fun url(path: String): HttpUrl =
        baseUrl.toHttpUrl().newBuilder().addPathSegments(path).build()

    companion object {
        /** Apple's `cacheLife`: een dag. */
        const val CACHE_LIFE_MS = 24 * 3600_000L

        /** Apple accepteert alleen een tijd binnen 36 uur van de datum die Trakt gaf. */
        const val MAX_OFFSET_MS = 36 * 3600_000L

        val shared: TVmazeAirTimes by lazy { TVmazeAirTimes() }
    }
}

/** Het netwerkverzoek voor [TVmazeAirTimes], buiten de companion zodat de volgorde vastligt. */
private val tvmazeHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()
}

private fun tvmazeHttpGet(url: HttpUrl): String? {
    val request = Request.Builder().url(url).header("Accept", "application/json").build()
    return try {
        tvmazeHttpClient.newCall(request).execute().use { response ->
            if (response.code !in 200..299) return null
            response.body?.string()
        }
    } catch (_: IOException) {
        null
    }
}

/** Het lezen van TVmaze' antwoorden (`lookup/shows` en `episodebynumber`), los van het netwerk. */
object TVmazeParse {
    fun showId(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        return runCatching { JSONObject(raw).optInt("id", 0) }.getOrNull()?.takeIf { it > 0 }
    }

    /**
     * De uitzendtijd uit `episodebynumber`. Zonder `airtime` geeft TVmaze alleen een dag; dan is er
     * niets nauwkeurigers dan de datum die Trakt al gaf.
     */
    fun episodeAirTime(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        if (o.optString("airtime").trim().isEmpty()) return null
        val stamp = o.optString("airstamp").trim()
        if (stamp.isEmpty()) return null
        return runCatching { Instant.parse(stamp).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(stamp).toInstant().toEpochMilli() }.getOrNull()
    }
}
