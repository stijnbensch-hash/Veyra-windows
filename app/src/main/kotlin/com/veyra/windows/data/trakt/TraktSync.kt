package com.veyra.windows.data.trakt

import com.veyra.windows.data.personal.WatchEvent
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.format.DateTimeFormatter

/**
 * Tweerichtings-synchronisatie van de kijkgeschiedenis met Trakt (Apple: `TraktSync`, Google TV:
 * `TraktSync`). Alleen plannen en lezen; de aanroeper geeft token en opslag.
 */
object TraktSync {
    const val BATCH = 100
    const val IMPORT_PAGE = 100
    const val MAX_PAGES = 10

    private val iso: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT
    private fun at(ms: Long): String = iso.format(Instant.ofEpochMilli(ms))

    /**
     * Geschiedenis-payload voor voltooide kijkbeurten; beurten zonder TMDB-identiteit (serverbestanden,
     * IPTV) kunnen niet geupload worden en vallen af. `null` als er niets te versturen is.
     */
    fun payload(events: List<WatchEvent>): JSONObject? {
        val movies = JSONArray()
        val shows = LinkedHashMap<Long, MutableMap<Int, MutableList<JSONObject>>>()
        for (e in events) {
            if (!e.completed) continue
            val parts = e.contentId.split(':')
            when {
                parts.size == 3 && parts[0] == "tmdb" && parts[1] == "movie" -> parts[2].toLongOrNull()?.let { id ->
                    movies.put(JSONObject().put("watched_at", at(e.startedAt)).put("ids", JSONObject().put("tmdb", id)))
                }
                parts.size == 5 && parts[0] == "tmdb" && parts[1] == "tv" -> {
                    val show = parts[2].toLongOrNull()
                    val season = parts[3].toIntOrNull()
                    val episode = parts[4].toIntOrNull()
                    if (show != null && season != null && episode != null) {
                        shows.getOrPut(show) { LinkedHashMap() }
                            .getOrPut(season) { ArrayList() }
                            .add(JSONObject().put("number", episode).put("watched_at", at(e.startedAt)))
                    }
                }
            }
        }
        if (movies.length() == 0 && shows.isEmpty()) return null
        val showArray = JSONArray()
        shows.forEach { (id, seasons) ->
            showArray.put(
                JSONObject()
                    .put("ids", JSONObject().put("tmdb", id))
                    .put("seasons", JSONArray(seasons.map { (number, eps) ->
                        JSONObject().put("number", number).put("episodes", JSONArray(eps))
                    })),
            )
        }
        return JSONObject().apply {
            if (movies.length() > 0) put("movies", movies)
            if (showArray.length() > 0) put("shows", showArray)
        }
    }

    /** Regels van GET sync/history; onbekende vormen vallen af. Alles telt als voltooid en al gesynchroniseerd. */
    fun parseHistory(text: String, now: Long = System.currentTimeMillis()): List<WatchEvent> {
        val array = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val watched = runCatching { Instant.parse(o.optString("watched_at")).toEpochMilli() }.getOrNull() ?: return@mapNotNull null
            when (o.optString("type")) {
                "movie" -> {
                    val movie = o.optJSONObject("movie") ?: return@mapNotNull null
                    val tmdb = movie.optJSONObject("ids")?.optLong("tmdb", 0)?.takeIf { it > 0 } ?: return@mapNotNull null
                    val content = "tmdb:movie:$tmdb"
                    WatchEvent(
                        id = "trakt:$content@$watched",
                        contentId = content,
                        title = movie.optString("title").takeIf { it.isNotBlank() } ?: "Film",
                        kind = "movie",
                        startedAt = watched,
                        completed = true,
                        source = WatchEvent.SOURCE_TRAKT,
                        syncedToTrakt = true,
                    )
                }
                "episode" -> {
                    val episode = o.optJSONObject("episode") ?: return@mapNotNull null
                    val show = o.optJSONObject("show") ?: return@mapNotNull null
                    val tmdb = show.optJSONObject("ids")?.optLong("tmdb", 0)?.takeIf { it > 0 } ?: return@mapNotNull null
                    val season = episode.optInt("season", -1).takeIf { it >= 0 } ?: return@mapNotNull null
                    val number = episode.optInt("number", -1).takeIf { it > 0 } ?: return@mapNotNull null
                    val content = "tmdb:tv:$tmdb:$season:$number"
                    WatchEvent(
                        id = "trakt:$content@$watched",
                        contentId = content,
                        title = episode.optString("title").takeIf { it.isNotBlank() } ?: show.optString("title"),
                        kind = "episode",
                        seriesTitle = show.optString("title").takeIf { it.isNotBlank() },
                        season = season,
                        episode = number,
                        startedAt = watched,
                        completed = true,
                        source = WatchEvent.SOURCE_TRAKT,
                        syncedToTrakt = true,
                    )
                }
                else -> null
            }
        }
    }

    /** Seconden wachten voor de volgende poging: Retry-After als Trakt die geeft, anders 30 s oplopend tot zes uur. */
    fun backoffSeconds(attempt: Int, retryAfter: Long?): Long {
        if (retryAfter != null && retryAfter > 0) return retryAfter.coerceAtMost(6 * 3600L)
        return (30L shl attempt.coerceIn(0, 10)).coerceAtMost(6 * 3600L)
    }

    data class Outcome(
        val uploaded: Int,
        val imported: Int,
        val importedUpTo: Long,
        val failure: TraktFailure? = null,
        /** Wat er naar Trakt geupload is (of zonder TMDB-id overgeslagen), zodat de aanroeper het kan markeren. */
        val syncedIds: Set<String> = emptySet(),
        val importedEvents: List<WatchEvent> = emptyList(),
    )

    /**
     * E�n ronde: upload nog niet gesynchroniseerde voltooide kijkbeurten (alleen als [upload] aan staat,
     * de keuze van de kijker), importeer daarna wat Trakt sinds [importedSince] weet. Een fout bewaart
     * wat daarv��r al gelukt is.
     */
    fun run(
        client: TraktClient,
        access: String,
        start: List<WatchEvent>,
        importedSince: Long,
        upload: Boolean,
        now: Long,
    ): Outcome {
        var uploaded = 0
        var imported = 0
        var upTo = importedSince
        val synced = HashSet<String>()
        val importedAll = ArrayList<WatchEvent>()
        try {
            if (upload) {
                for (batch in start.filter { it.completed && !it.syncedToTrakt }.chunked(BATCH)) {
                    val body = payload(batch)
                    if (body == null) {
                        // Geen TMDB-identiteit: niets te versturen, nooit opnieuw proberen.
                        synced += batch.map { it.id }
                        continue
                    }
                    client.request(access, "POST", "sync/history", body)
                    synced += batch.map { it.id }
                    uploaded += batch.size
                }
            }
            val since = if (importedSince > 0) "&start_at=${at(importedSince)}" else ""
            var page = 1
            while (page <= MAX_PAGES) {
                val text = client.request(access, "GET", "sync/history?limit=$IMPORT_PAGE&page=$page$since")
                val array = runCatching { JSONArray(text.ifBlank { "[]" }) }.getOrNull() ?: JSONArray()
                val events = parseHistory(text)
                if (array.length() == 0) break
                importedAll += events
                imported += events.size
                events.maxOfOrNull { it.startedAt }?.let { upTo = maxOf(upTo, it) }
                if (array.length() < IMPORT_PAGE) break
                page++
            }
        } catch (e: TraktFailure) {
            return Outcome(uploaded, imported, upTo, e, synced, importedAll)
        }
        return Outcome(uploaded, imported, maxOf(upTo, importedSince), null, synced, importedAll)
    }
}
