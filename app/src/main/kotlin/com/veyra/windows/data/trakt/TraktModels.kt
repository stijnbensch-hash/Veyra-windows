package com.veyra.windows.data.trakt

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Trakt is een vrijwillige koppeling (Apple: `Shared/Trakt`, Google TV: `trakt/`). De eigen
 * API-sleutel van de gebruiker (een gratis Trakt-app) staat in de kluis, niet in de bron; de
 * tokens van de koppeling gaan eveneens naar de kluis.
 */
data class TraktCredentials(val clientId: String, val clientSecret: String) {
    val configured: Boolean get() = clientId.isNotBlank() && clientSecret.isNotBlank()
}

data class TraktToken(val accessToken: String, val refreshToken: String, val expiresAt: Long) {
    fun expiresSoon(now: Long): Boolean = expiresAt - now < 24 * 3600_000L
}

data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val expiresIn: Int,
    val interval: Int,
) {
    /** Trakt's activatiepagina staat op auth.trakt.tv, niet op trakt.tv zoals de API meldt. Net als Apple. */
    val activationUrl: String get() = "https://auth.trakt.tv/activate"
}

class TraktFailure(
    message: String,
    val status: Int = 0,
    val reason: String? = null,
    val retryAfter: Long? = null,
) : Exception(message)

/**
 * Verwijzing voor scrobbelen en de kijklijst: alleen TMDB-id's, net als de Apple-app voor
 * catalogustitels. Bij een aflevering is [tmdbId] het serie-id met [season] en [number], of het
 * afleverings-id als die twee ontbreken (de vorm die Trakt voor scrobbelen toestaat).
 */
data class TraktRef(
    val isEpisode: Boolean,
    val tmdbId: Long,
    val season: Int? = null,
    val number: Int? = null,
) {
    fun json(): JSONObject = when {
        !isEpisode -> JSONObject().put("movie", JSONObject().put("ids", JSONObject().put("tmdb", tmdbId)))
        season != null && number != null -> JSONObject()
            .put("show", JSONObject().put("ids", JSONObject().put("tmdb", tmdbId)))
            .put("episode", JSONObject().put("season", season).put("number", number))
        else -> JSONObject().put("episode", JSONObject().put("ids", JSONObject().put("tmdb", tmdbId)))
    }
}

/** Eén titel of aflevering zoals Trakt hem meldt. Alleen TMDB-id's worden gebruikt om te openen en te matchen. */
data class TraktTitle(
    /** movie | show | episode */
    val kind: String,
    val title: String,
    val year: Int?,
    val tmdbId: Long?,
    val showTmdbId: Long? = null,
    val season: Int? = null,
    val number: Int? = null,
    /** watched_at, listed_at, rated_at of paused_at (ISO-8601). */
    val at: String? = null,
    val rating: Int? = null,
    /** Percentage, voor afspeelpunten. */
    val progress: Double? = null,
    val playbackId: Long? = null,
    val showTraktId: Long? = null,
    /** Voortgang "volgende aflevering": uitgezonden en gezien afleveringen van de serie, en wanneer de volgende uitkwam. */
    val aired: Int? = null,
    val completed: Int? = null,
    val firstAired: String? = null,
    val episodeTitle: String? = null,
) {
    val code: String? get() = if (season != null && number != null) "S%02dE%02d".format(season, number) else null

    /** Catalogus-id's zoals de rest van de app ze gebruikt. Een aflevering opent zijn serie. */
    val catalogContentId: String? get() = when (kind) {
        "movie" -> tmdbId?.let { "tmdb:movie:$it" }
        "show" -> tmdbId?.let { "tmdb:tv:$it" }
        "episode" -> showTmdbId?.let { "tmdb:tv:$it" }
        else -> null
    }

    val isMovie: Boolean get() = kind == "movie"
}

/**
 * Eén aankomende aflevering of film uit Trakt's kalender (`calendars/my/shows/...` en
 * `calendars/my/movies/...`; Apple: `TraktCalendarShowDTO` / `TraktCalendarMovieDTO`).
 * [airAt] is het exacte uitzendtijdstip in epoch-milliseconden; een film of een aflevering met een
 * plaatsvervangende middernacht is alleen een datum ([isDateOnly], [airAt] op lokale middernacht).
 */
data class TraktCalendarEntry(
    val isMovie: Boolean,
    val tmdbId: Long? = null,
    val traktId: Long? = null,
    val title: String,
    val season: Int? = null,
    val number: Int? = null,
    val episodeTitle: String? = null,
    val airAt: Long,
    val isDateOnly: Boolean = false,
    /** IMDb-id van de serie (Apple: `entry.show.ids.imdb`), waarmee TVmaze het echte uur opzoekt. */
    val imdbId: String? = null,
) {
    val code: String? get() = if (season != null && number != null) "S%02dE%02d".format(season, number) else null
}

data class GenreEntry(val tmdbId: Long?, val title: String, val genres: List<String>)

data class TraktList(
    val id: String,
    val name: String,
    val itemCount: Int,
    val privacy: String,
)

/** Eén aflevering die als gezien staat (Apple: `WatchedEpisode`). */
data class WatchedEpisode(val show: Long, val season: Int, val number: Int)

data class WatchedShowDetails(
    val counts: Map<Long, Int>,
    val episodes: Set<WatchedEpisode>,
    val totals: Map<Long, Int>,
)

object WatchedDetails {
    fun parse(raw: String): WatchedShowDetails {
        val episodes = HashSet<WatchedEpisode>()
        val totals = HashMap<Long, Int>()
        val rows = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val show = row.optJSONObject("show") ?: continue
            val id = show.optJSONObject("ids")?.optLong("tmdb", 0)?.takeIf { it > 0 } ?: continue
            show.optInt("aired_episodes", 0).takeIf { it > 0 }?.let { totals[id] = it }
            val seasons = row.optJSONArray("seasons") ?: continue
            for (s in 0 until seasons.length()) {
                val season = seasons.optJSONObject(s) ?: continue
                val number = season.optInt("number", -1).takeIf { it >= 0 } ?: continue
                val watched = season.optJSONArray("episodes") ?: continue
                for (e in 0 until watched.length()) {
                    val ep = watched.optJSONObject(e) ?: continue
                    val n = ep.optInt("number", -1).takeIf { it > 0 } ?: continue
                    if (ep.optInt("plays", 1) > 0) episodes += WatchedEpisode(id, number, n)
                }
            }
        }
        return WatchedShowDetails(
            counts = episodes.filter { it.season > 0 }.groupingBy { it.show }.eachCount(),
            episodes = episodes,
            totals = totals,
        )
    }
}

/** Een openbare lijst van een andere kijker (Apple: `TraktListDiscovery.swift`). Alleen de velden die Veyra toont. */
data class TraktPublicList(
    val name: String,
    val description: String?,
    val privacy: String?,
    val itemCount: Int?,
    val likes: Int?,
    val traktId: Long?,
    val slug: String?,
    val owner: String?,
) {
    val id: String get() = traktId?.let { "trakt:$it" } ?: slug?.takeIf { it.isNotEmpty() }?.let { "slug:$it" } ?: "name:$name"
    val itemsPath: String? get() = traktId?.let { "lists/$it/items" } ?: slug?.takeIf { it.isNotEmpty() }?.let { "lists/$it/items" }
    val isPublic: Boolean get() = privacy.isNullOrEmpty() || privacy.equals("public", ignoreCase = true)

    /** De omschrijving zoals de maker hem schreef, op één regel; null als er geen is. */
    val summary: String?
        get() = description?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }?.joinToString(" ")?.takeIf { it.isNotEmpty() }
}

/** Waarover Trakt-lijsten gezocht worden: een film of serie, met de id's die Trakt begrijpt. */
data class TraktListSubject(val isMovie: Boolean, val imdb: String?, val tmdb: Long?) {
    val kindPath: String get() = if (isMovie) "movies" else "shows"
    val resolutionPath: String? get() =
        if (imdb.isNullOrEmpty() && tmdb != null) "search/tmdb/$tmdb?type=${if (isMovie) "movie" else "show"}" else null
    fun listsPath(imdb: String?, trakt: Long?): String? = when {
        !imdb.isNullOrEmpty() -> "$kindPath/$imdb"
        trakt != null -> "$kindPath/$trakt"
        else -> null
    }
    val key: String get() = "${if (isMovie) "movie" else "show"}|${imdb.orEmpty()}|${tmdb ?: 0}"
}

object TraktListRanking {
    /** Een lijst van drie titels zegt niets over smaak. */
    const val MINIMUM_ITEMS = 10
    const val LIMIT = 8
    const val MAXIMUM = 30

    fun all(lists: List<TraktPublicList>, minimumItems: Int = MINIMUM_ITEMS): List<TraktPublicList> {
        val seen = HashSet<String>()
        return lists.filter { l ->
            l.isPublic && l.itemsPath != null && (l.itemCount ?: 0) >= minimumItems && l.name.isNotBlank() && seen.add(l.id)
        }.sortedWith { a, b ->
            val la = a.likes ?: 0
            val lb = b.likes ?: 0
            if (la != lb) lb.compareTo(la) else (b.itemCount ?: 0).compareTo(a.itemCount ?: 0)
        }
    }

    fun prepare(lists: List<TraktPublicList>, minimumItems: Int = MINIMUM_ITEMS, limit: Int = LIMIT) =
        all(lists, minimumItems).take(limit)
}

object TraktPublicParse {
    fun lists(raw: String): List<TraktPublicList> {
        val a = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val ids = o.optJSONObject("ids")
            TraktPublicList(
                name = o.optString("name"),
                description = o.optString("description").takeIf { it.isNotEmpty() && !o.isNull("description") },
                privacy = o.optString("privacy").takeIf { it.isNotEmpty() },
                itemCount = if (o.has("item_count")) o.optInt("item_count") else null,
                likes = if (o.has("likes")) o.optInt("likes") else null,
                traktId = ids?.takeIf { it.has("trakt") }?.optLong("trakt"),
                slug = ids?.optString("slug")?.takeIf { it.isNotEmpty() },
                owner = o.optJSONObject("user")?.optString("username")?.takeIf { it.isNotEmpty() },
            )
        }
    }

    /** Het Trakt-id en IMDb-id uit `search/tmdb/<id>`. */
    fun idMatch(raw: String): Pair<String?, Long?> {
        val a = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        val first = a.optJSONObject(0) ?: return null to null
        val ids = (first.optJSONObject("movie") ?: first.optJSONObject("show"))?.optJSONObject("ids")
        return ids?.optString("imdb")?.takeIf { it.isNotEmpty() } to (ids?.takeIf { it.has("trakt") }?.optLong("trakt"))
    }
}

/** Een openbare Trakt-lijst als eigen plank: naam en of hij echt openbaar is (Google TV: `TraktPublicShelf`). */
object TraktPublicShelf {
    data class Info(val name: String, val isPublic: Boolean)

    /** Los lijst-id of een trakt.tv-link ("…/lists/1234") naar de cijfers die Trakt begrijpt; null als er geen zijn. */
    fun listId(raw: String): String? =
        Regex("""(?:^|/)(?:lists/)?(\d{1,12})(?:[/?#]|$)""").find(raw.trim())?.groupValues?.get(1)

    fun info(raw: String): Info? = runCatching {
        val o = JSONObject(raw)
        val name = o.optString("name").trim().takeIf { it.isNotEmpty() } ?: return null
        val privacy = o.optString("privacy")
        Info(name, privacy.isEmpty() || privacy.equals("public", ignoreCase = true))
    }.getOrNull()
}

/** Leest Trakt-antwoorden: kijklijst, geschiedenis, beoordelingen, afspeelpunten en lijsten. */
object TraktParse {
    private fun ids(o: JSONObject?): Long? = o?.optJSONObject("ids")?.optLong("tmdb")?.takeIf { it > 0 }
    private fun year(o: JSONObject?): Int? = o?.optInt("year", 0)?.takeIf { it > 0 }

    private fun rows(raw: String): List<JSONObject> = runCatching {
        val a = JSONArray(raw)
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }.getOrDefault(emptyList())

    private fun title(
        row: JSONObject,
        at: String?,
        rating: Int? = null,
        progress: Double? = null,
        playbackId: Long? = null,
    ): TraktTitle? {
        val type = row.optString("type").ifEmpty {
            when {
                row.has("movie") -> "movie"
                row.has("episode") -> "episode"
                row.has("show") -> "show"
                else -> ""
            }
        }
        return when (type) {
            "movie" -> row.optJSONObject("movie")?.let { m ->
                TraktTitle("movie", m.optString("title"), year(m), ids(m), at = at, rating = rating, progress = progress, playbackId = playbackId)
            }
            "show" -> row.optJSONObject("show")?.let { m ->
                TraktTitle("show", m.optString("title"), year(m), ids(m), at = at, rating = rating)
            }
            "episode" -> row.optJSONObject("episode")?.let { e ->
                val show = row.optJSONObject("show")
                TraktTitle(
                    kind = "episode",
                    title = show?.optString("title").orEmpty().ifEmpty { e.optString("title") },
                    year = year(show),
                    tmdbId = ids(e),
                    showTmdbId = ids(show),
                    season = e.optInt("season", -1).takeIf { it >= 0 },
                    number = e.optInt("number", -1).takeIf { it >= 0 },
                    at = at,
                    rating = rating,
                    progress = progress,
                    playbackId = playbackId,
                    showTraktId = show?.optJSONObject("ids")?.optLong("trakt")?.takeIf { it > 0 },
                    episodeTitle = e.optString("title").ifEmpty { null },
                )
            }
            else -> null
        }
    }

    fun watchlist(raw: String): List<TraktTitle> = rows(raw).mapNotNull { title(it, it.optString("listed_at").ifEmpty { null }) }
    fun history(raw: String): List<TraktTitle> = rows(raw).mapNotNull { title(it, it.optString("watched_at").ifEmpty { null }) }
    fun ratings(raw: String): List<TraktTitle> =
        rows(raw).mapNotNull { title(it, it.optString("rated_at").ifEmpty { null }, it.optInt("rating", 0).takeIf { r -> r > 0 }) }
    fun playback(raw: String): List<TraktTitle> = rows(raw).mapNotNull {
        title(
            it,
            it.optString("paused_at").ifEmpty { null },
            progress = it.optDouble("progress").takeIf { p -> !p.isNaN() },
            playbackId = it.optLong("id").takeIf { i -> i > 0 },
        )
    }
    fun listItems(raw: String): List<TraktTitle> = rows(raw).mapNotNull { title(it, it.optString("listed_at").ifEmpty { null }) }.filter { it.kind != "episode" }

    /** sync/progress/up_next: per serie de volgende aflevering om te kijken. Rijen zonder volgende aflevering vallen af. */
    fun upNext(raw: String): List<TraktTitle> = rows(raw).mapNotNull { row ->
        val show = row.optJSONObject("show") ?: return@mapNotNull null
        val progress = row.optJSONObject("progress") ?: return@mapNotNull null
        val next = progress.optJSONObject("next_episode") ?: return@mapNotNull null
        TraktTitle(
            kind = "episode",
            title = show.optString("title"),
            year = year(show),
            tmdbId = ids(next),
            showTmdbId = ids(show),
            season = next.optInt("season", -1).takeIf { it >= 0 },
            number = next.optInt("number", -1).takeIf { it >= 0 },
            at = progress.optString("last_watched_at").ifEmpty { row.optString("last_watched_at") }.ifEmpty { null },
            showTraktId = show.optJSONObject("ids")?.optLong("trakt")?.takeIf { it > 0 },
            aired = progress.optInt("aired", -1).takeIf { it >= 0 },
            completed = progress.optInt("completed", -1).takeIf { it >= 0 },
            firstAired = next.optString("first_aired").ifEmpty { null },
            episodeTitle = next.optString("title").ifEmpty { null },
        )
    }

    /** watched/movies en watched/shows: alleen de id's zijn nodig om titels als gezien te kennen. */
    fun watchedIds(raw: String, key: String): Set<Long> = rows(raw).mapNotNull { ids(it.optJSONObject(key)) }.toSet()

    fun lists(raw: String): List<TraktList> = rows(raw).map { o ->
        val id = o.optJSONObject("ids")
        TraktList(
            id = id?.optString("slug").orEmpty().ifEmpty { id?.optLong("trakt").toString() },
            name = o.optString("name"),
            itemCount = o.optInt("item_count"),
            privacy = o.optString("privacy", "private"),
        )
    }

    /** Body voor sync-endpoints vanuit titels: films en series op TMDB-id, afleveringen op hun eigen id. */
    fun syncBody(titles: List<TraktTitle>, extra: JSONObject.() -> Unit = {}): JSONObject {
        val movies = JSONArray()
        val shows = JSONArray()
        val episodes = JSONArray()
        for (t in titles) {
            val id = t.tmdbId ?: continue
            val o = JSONObject().put("ids", JSONObject().put("tmdb", id))
            o.extra()
            when (t.kind) {
                "movie" -> movies.put(o)
                "show" -> shows.put(o)
                "episode" -> episodes.put(o)
            }
        }
        return JSONObject().apply {
            if (movies.length() > 0) put("movies", movies)
            if (shows.length() > 0) put("shows", shows)
            if (episodes.length() > 0) put("episodes", episodes)
        }
    }

    /**
     * De kalender van Trakt's series (`calendars/my/shows/...?extended=full`): alleen afleveringen
     * van een genummerd seizoen. `first_aired` is het exacte tijdstip; staat die op middernacht UTC
     * dan is dat een plaatsvervanger (een datum zonder uur) en telt de dag.
     */
    fun calendarShows(raw: String, zone: ZoneId = ZoneId.systemDefault()): List<TraktCalendarEntry> = rows(raw).mapNotNull { row ->
        val aired = instant(row.optString("first_aired")) ?: return@mapNotNull null
        val episode = row.optJSONObject("episode") ?: return@mapNotNull null
        val show = row.optJSONObject("show") ?: return@mapNotNull null
        val season = episode.optInt("season", -1).takeIf { it > 0 } ?: return@mapNotNull null
        val number = episode.optInt("number", -1).takeIf { it > 0 } ?: return@mapNotNull null
        val utc = aired.atZone(ZoneOffset.UTC)
        val placeholder = utc.hour == 0 && utc.minute == 0 && utc.second == 0
        val airAt = if (placeholder) {
            utc.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        } else {
            aired.toEpochMilli()
        }
        TraktCalendarEntry(
            isMovie = false,
            tmdbId = ids(show),
            traktId = show.optJSONObject("ids")?.optLong("trakt")?.takeIf { it > 0 },
            title = show.optString("title"),
            season = season,
            number = number,
            episodeTitle = episode.optString("title").ifEmpty { null },
            airAt = airAt,
            isDateOnly = placeholder,
            imdbId = show.optJSONObject("ids")?.optString("imdb")?.takeIf { it.isNotEmpty() },
        )
    }

    /**
     * De kalender van Trakt's films (`calendars/my/movies/...`): een film heeft alleen een
     * releasedatum (`released`), nooit een uur.
     */
    fun calendarMovies(raw: String, zone: ZoneId = ZoneId.systemDefault()): List<TraktCalendarEntry> = rows(raw).mapNotNull { row ->
        val movie = row.optJSONObject("movie") ?: return@mapNotNull null
        val date = runCatching { LocalDate.parse(row.optString("released").take(10)) }.getOrNull() ?: return@mapNotNull null
        TraktCalendarEntry(
            isMovie = true,
            tmdbId = ids(movie),
            traktId = movie.optJSONObject("ids")?.optLong("trakt")?.takeIf { it > 0 },
            title = movie.optString("title"),
            airAt = date.atStartOfDay(zone).toInstant().toEpochMilli(),
            isDateOnly = true,
        )
    }

    private fun instant(text: String?): Instant? {
        val value = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Instant.parse(value) }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(value).toInstant() }.getOrNull()
    }

    /** "Verder kijken"-volgorde: nieuwste moment bovenaan. */
    fun newestFirst(items: List<TraktTitle>): List<TraktTitle> = items.sortedByDescending { it.at ?: "" }

    /** De afspeelpunten die nog niet afgelopen zijn (onder 95 procent). */
    fun continueWatching(items: List<TraktTitle>): List<TraktTitle> = items.filter { (it.progress ?: 0.0) < 95 }
}

/** "Verder kijken" uit Trakt, zoals Apple's `TraktHomeAPI` + `mergedWithLocalUpNext` (Google TV: `TraktContinue`). */
object TraktContinue {
    const val LIMIT = 100

    private fun time(iso: String?): Long? = iso?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

    /**
     * Afspeelpunten (één per serie) van een serie die niet al helemaal gezien is, plus de volgende
     * uitgezonden aflevering van series zonder afspeelpunt, op één tijdlijn op laatst gezien of uitgezonden.
     */
    fun merge(
        playback: List<TraktTitle>,
        upNext: List<TraktTitle>,
        now: Long = System.currentTimeMillis(),
        limit: Int = LIMIT,
    ): List<TraktTitle> {
        val progressByShow = upNext.filter { it.showTraktId != null }.associateBy { it.showTraktId!! }
        val seenShows = HashSet<Long>()
        val seenMovies = HashSet<String>()
        val kept = ArrayList<TraktTitle>()
        for (t in playback.sortedByDescending { it.at ?: "" }) {
            if (t.catalogContentId == null) continue
            if (t.kind == "movie") {
                if (seenMovies.add("${t.tmdbId}")) kept += t
                continue
            }
            val show = t.showTraktId ?: t.showTmdbId ?: continue
            if (!seenShows.add(show)) continue
            // Een afspeelpunt van een serie die helemaal gezien is, is niet meer "bezig".
            val progress = t.showTraktId?.let { progressByShow[it] }
            if (progress?.aired != null && progress.completed != null && progress.aired - progress.completed <= 0) continue
            kept += t.copy(aired = t.aired ?: progress?.aired, completed = t.completed ?: progress?.completed)
        }
        val shows = kept.mapNotNull { it.showTraktId ?: if (it.kind == "episode") it.showTmdbId else null }.toSet()
        val additions = upNext.filter { u ->
            val show = u.showTraktId ?: return@filter false
            if (show in shows || u.catalogContentId == null) return@filter false
            if (u.aired != null && u.completed != null && u.aired - u.completed <= 0) return@filter false
            // De volgende aflevering moet al uitgezonden zijn.
            val aired = time(u.firstAired)
            aired == null || aired <= now
        }
        fun sortKey(t: TraktTitle): Long = maxOf(time(t.at) ?: 0L, time(t.firstAired)?.takeIf { it <= now } ?: 0L)
        return (kept + additions)
            .sortedWith(compareByDescending<TraktTitle> { sortKey(it) }.thenByDescending { time(it.at) ?: 0L })
            .take(limit)
    }

    /** "S02E04 · afleveringstitel", of alleen de code als de titel-generiek "Episode 4" is. */
    fun episodeLine(t: TraktTitle): String? {
        val code = t.code ?: return null
        val title = t.episodeTitle?.trim()
        val generic = title == null || Regex("^(Episode|Aflevering)\\s*0*${t.number ?: ""}$", RegexOption.IGNORE_CASE).matches(title)
        return if (generic) code else "$code · $title"
    }
}
