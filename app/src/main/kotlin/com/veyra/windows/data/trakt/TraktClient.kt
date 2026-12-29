package com.veyra.windows.data.trakt

import com.veyra.windows.data.AppInfo
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * De Trakt-API (Apple: `Shared/Trakt`, Google TV: `trakt/TraktClient`). Blokkerend: aanroepen vanaf
 * een IO-draad. Tokens bewaart de aanroeper in de kluis ([TraktStore]).
 */
class TraktClient(
    private val credentials: TraktCredentials,
    private val userAgent: String = "Veyra/${AppInfo.VERSION} (Windows)",
    private val api: String = "https://api.trakt.tv",
    private val auth: String = "https://api.trakt.tv",
    private val http: OkHttpClient = defaultHttp(),
) {
    private fun call(base: String, path: String, method: String, body: JSONObject?, access: String?): String {
        if (!credentials.configured) throw TraktFailure("Trakt is niet ingesteld: vul in Instellingen > Trakt je client-id en geheim in.")
        val url = base.toHttpUrl().newBuilder()
            .addPathSegments(path.substringBefore('?'))
            .apply {
                path.substringAfter('?', "").takeIf { it.isNotEmpty() }?.let { encodedQuery(it) }
            }
            .build()
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", credentials.clientId)
            .header("User-Agent", userAgent)
        access?.let { builder.header("Authorization", "Bearer $it") }
        val payload = body?.toString()?.toRequestBody("application/json".toMediaType())
        val request = builder.method(method, payload ?: if (method == "POST") ByteArray(0).toRequestBody() else null).build()
        val response = try {
            http.newCall(request).execute()
        } catch (_: IOException) {
            throw TraktFailure("Geen verbinding met Trakt.")
        }
        response.use {
            val text = it.body?.string().orEmpty()
            if (it.code !in 200..299) {
                val reason = runCatching { JSONObject(text).optString("error").takeIf { e -> e.isNotEmpty() } }.getOrNull()
                throw TraktFailure("Trakt gaf foutcode ${it.code}.", it.code, reason, it.header("Retry-After")?.toLongOrNull())
            }
            return text
        }
    }

    /** Het openbare deel van de API (geen account): lijsten die een titel bevatten, en wat erin staat. */
    fun publicRequest(path: String): String = call(api, path, "GET", null, null)

    /** Ruwe aanroep voor de bibliotheeklaag (token al geldig). */
    fun request(access: String, method: String, path: String, body: JSONObject? = null): String = call(api, path, method, body, access)

    fun deviceCode(): DeviceCode {
        val o = JSONObject(call(auth, "oauth/device/code", "POST", JSONObject().put("client_id", credentials.clientId), null))
        return DeviceCode(
            deviceCode = o.getString("device_code"),
            userCode = o.getString("user_code"),
            verificationUrl = o.optString("verification_url", "https://trakt.tv/activate"),
            expiresIn = o.optInt("expires_in", 600),
            interval = o.optInt("interval", 5),
        )
    }

    /** null zolang de gebruiker nog niet heb goedgekeurd; gooit bij weigering of verlopen code. */
    fun pollToken(code: DeviceCode, now: Long): TraktToken? = try {
        token(
            JSONObject(
                call(
                    auth,
                    "oauth/device/token",
                    "POST",
                    JSONObject().put("code", code.deviceCode)
                        .put("client_id", credentials.clientId)
                        .put("client_secret", credentials.clientSecret),
                    null,
                ),
            ),
            now,
        )
    } catch (e: TraktFailure) {
        when {
            e.status == 400 && (e.reason == null || e.reason == "authorization_pending" || e.reason == "slow_down") -> null
            e.status == 429 -> null
            e.status == 404 || e.status == 410 || e.status == 418 || e.status == 409 -> throw TraktFailure(
                when (e.status) {
                    418 -> "De koppeling is geweigerd."
                    410 -> "De code is verlopen. Vraag een nieuwe aan."
                    else -> "De koppeling kon niet worden afgerond."
                },
                e.status,
            )
            else -> throw e
        }
    }

    fun refresh(token: TraktToken, now: Long): TraktToken = token(
        JSONObject(
            call(
                auth,
                "oauth/token",
                "POST",
                JSONObject()
                    .put("refresh_token", token.refreshToken)
                    .put("client_id", credentials.clientId)
                    .put("client_secret", credentials.clientSecret)
                    .put("redirect_uri", "urn:ietf:wg:oauth:2.0:oob")
                    .put("grant_type", "refresh_token"),
                null,
            ),
        ),
        now,
    )

    fun revoke(token: TraktToken) {
        runCatching {
            call(
                auth,
                "oauth/revoke",
                "POST",
                JSONObject().put("token", token.accessToken)
                    .put("client_id", credentials.clientId)
                    .put("client_secret", credentials.clientSecret),
                null,
            )
        }
    }

    private fun token(o: JSONObject, now: Long) = TraktToken(
        accessToken = o.getString("access_token"),
        refreshToken = o.getString("refresh_token"),
        expiresAt = now + o.optLong("expires_in", 7_776_000L) * 1000L,
    )

    /** action: start | pause | stop; progress in procent. Een 409 betekent dat Trakt deze scrobble al heeft. */
    fun scrobble(access: String, action: String, ref: TraktRef, progress: Double) {
        require(action in listOf("start", "pause", "stop"))
        val body = ref.json().put("progress", progress.coerceIn(0.0, 100.0))
        try {
            call(api, "scrobble/$action", "POST", body, access)
        } catch (e: TraktFailure) {
            if (e.status != 409) throw e
        }
    }

    /**
     * Eén titel in (of uit) de kijkgeschiedenis van het account. Voor de wachtrij en voor handmatig
     * markeren. Bij een aflevering met [season] en [number] gaat hij als serie + seizoen + nummer
     * (hetzelfde dat Trakt bij scrobbelen aanneemt); zonder die twee als `episodes` met het TMDB-id.
     */
    fun syncHistory(
        access: String,
        isEpisode: Boolean,
        include: Boolean,
        tmdbId: Long,
        watchedAt: Long? = null,
        season: Int? = null,
        number: Int? = null,
    ) {
        val path = "sync/history" + (if (include) "" else "/remove")
        if (isEpisode && season != null && number != null) {
            val episode = JSONObject().put("number", number)
            if (include && watchedAt != null) episode.put("watched_at", isoInstant(watchedAt))
            val body = JSONObject().put(
                "shows",
                JSONArray().put(
                    JSONObject()
                        .put("ids", JSONObject().put("tmdb", tmdbId))
                        .put(
                            "seasons",
                            JSONArray().put(JSONObject().put("number", season).put("episodes", JSONArray().put(episode))),
                        ),
                ),
            )
            call(api, path, "POST", body, access)
            return
        }
        val key = if (isEpisode) "episodes" else "movies"
        val entry = JSONObject().put("ids", JSONObject().put("tmdb", tmdbId))
        if (include && watchedAt != null) entry.put("watched_at", isoInstant(watchedAt))
        call(api, path, "POST", JSONObject().put(key, JSONArray().put(entry)), access)
    }

    /**
     * Een heel seizoen in (of uit) de kijkgeschiedenis (Apple: `TraktSeasonHistory.body`). Trakt
     * verwacht het seizoen als `{"number": N}` zonder `episodes`, en vouwt dat zelf uit.
     */
    fun markSeasonWatched(access: String, tmdbId: Long, season: Int, watched: Boolean) {
        require(season > 0 && tmdbId > 0) { "Onbekend seizoen of serie." }
        val body = JSONObject().put(
            "shows",
            JSONArray().put(
                JSONObject()
                    .put("ids", JSONObject().put("tmdb", tmdbId))
                    .put("seasons", JSONArray().put(JSONObject().put("number", season))),
            ),
        )
        call(api, "sync/history" + (if (watched) "" else "/remove"), "POST", body, access)
    }

    private fun isoInstant(ms: Long): String =
        java.time.format.DateTimeFormatter.ISO_INSTANT.format(java.time.Instant.ofEpochMilli(ms))

    /** Voegt een film of serie toe aan (of haalt hem uit) je Trakt-favorieten. */
    fun setFavorite(access: String, isMovie: Boolean, tmdbId: Long, include: Boolean) {
        val key = if (isMovie) "movies" else "shows"
        val item = JSONObject().put("ids", JSONObject().put("tmdb", tmdbId))
        call(api, "sync/favorites" + (if (include) "" else "/remove"), "POST", JSONObject().put(key, JSONArray().put(item)), access)
    }

    /** Voegt een film of serie toe aan (of haalt hem uit) je Trakt-kijklijst. */
    fun setWatchlistItem(access: String, isMovie: Boolean, tmdbId: Long, include: Boolean) {
        val key = if (isMovie) "movies" else "shows"
        val item = JSONObject().put("ids", JSONObject().put("tmdb", tmdbId))
        call(api, "sync/watchlist" + (if (include) "" else "/remove"), "POST", JSONObject().put(key, JSONArray().put(item)), access)
    }

    /** Zet je cijfer (1–10) voor een film of serie op Trakt, of haalt het weg met `null`. */
    fun setRating(access: String, isMovie: Boolean, tmdbId: Long, rating: Int?) {
        val key = if (isMovie) "movies" else "shows"
        val item = JSONObject().put("ids", JSONObject().put("tmdb", tmdbId))
        if (rating == null) {
            call(api, "sync/ratings/remove", "POST", JSONObject().put(key, JSONArray().put(item)), access)
        } else {
            require(rating in 1..10)
            call(api, "sync/ratings", "POST", JSONObject().put(key, JSONArray().put(item.put("rating", rating))), access)
        }
    }
}

private fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .followRedirects(false)
    .build()

/**
 * Bibliotheekbewerkingen bovenop [TraktClient] (Google TV: `TraktLibrary`): kijklijst, verder
 * kijken, geschiedenis, beoordelingen, eigen lijsten en wat je gezien hebt. Blokkerend.
 */
class TraktLibrary(private val client: TraktClient) {
    private fun get(access: String, path: String) = client.request(access, "GET", path)

    private fun pages(access: String, path: String, max: Int = 5): List<String> {
        val out = ArrayList<String>()
        val sep = if (path.contains('?')) "&" else "?"
        for (page in 1..max) {
            val raw = get(access, "$path${sep}page=$page&limit=100")
            out += raw
            val length = runCatching { JSONArray(raw).length() }.getOrDefault(0)
            if (length < 100) break
        }
        return out
    }

    fun watchlist(access: String): List<TraktTitle> =
        TraktParse.newestFirst(listOf("movies", "shows").flatMap { k -> pages(access, "sync/watchlist/$k/added/desc").flatMap(TraktParse::watchlist) })

    /** Elk afspeelpunt, films en afleveringen. Elke pagina: Trakt geeft standaard tien rijen terug. */
    fun playback(access: String): List<TraktTitle> = TraktParse.newestFirst(
        pages(access, "sync/playback/movies").flatMap(TraktParse::playback) +
            pages(access, "sync/playback/episodes").flatMap(TraktParse::playback),
    )

    fun continueWatching(access: String): List<TraktTitle> = TraktParse.continueWatching(playback(access))

    fun upNext(access: String): List<TraktTitle> = pages(access, "sync/progress/up_next").flatMap(TraktParse::upNext)

    /**
     * De kalender van je volglijst (`calendars/my/...`; Apple: `TraktHome.upcoming`): komende
     * afleveringen en filmreleases, met de exacte uitzendtijd uit `first_aired` als Trakt die kent.
     */
    fun calendarUpcoming(access: String, days: Int = 14, start: java.time.LocalDate = java.time.LocalDate.now()): List<TraktCalendarEntry> {
        val day = start.format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE)
        val shows = TraktParse.calendarShows(get(access, "calendars/my/shows/$day/$days?extended=full"))
        val movies = TraktParse.calendarMovies(get(access, "calendars/my/movies/$day/$days"))
        return (shows + movies).sortedBy { it.airAt }
    }

    fun continueList(access: String): List<TraktTitle> {
        val upNext = runCatching { upNext(access) }.getOrDefault(emptyList())
        return TraktContinue.merge(continueWatching(access), upNext)
    }

    fun historyPage(access: String, page: Int = 1): Pair<List<TraktTitle>, Boolean> {
        val raw = TraktParse.history(get(access, "users/me/history?page=$page&limit=100&extended=full"))
        return raw to (raw.size >= 100)
    }

    fun ratings(access: String): List<TraktTitle> = TraktParse.newestFirst(
        listOf("movies", "shows", "episodes").flatMap { k -> TraktParse.ratings(get(access, "users/me/ratings/$k")) },
    )

    fun lists(access: String): List<TraktList> = TraktParse.lists(get(access, "users/me/lists"))

    fun listItems(access: String, id: String): List<TraktTitle> =
        TraktParse.newestFirst(TraktParse.listItems(get(access, "users/me/lists/$id/items/movie,show")))

    fun watchedDetails(access: String): WatchedShowDetails = WatchedDetails.parse(get(access, "sync/watched/shows"))

    fun watchedMovies(access: String): Set<Long> = TraktParse.watchedIds(get(access, "sync/watched/movies"), "movie")

    fun watchedShows(access: String): Set<Long> = TraktParse.watchedIds(get(access, "sync/watched/shows"), "show")

    fun rate(access: String, t: TraktTitle, rating: Int?) {
        if (rating == null) {
            client.request(access, "POST", "sync/ratings/remove", TraktParse.syncBody(listOf(t)))
        } else {
            require(rating in 1..10)
            client.request(
                access,
                "POST",
                "sync/ratings",
                TraktParse.syncBody(listOf(t)) { put("rating", rating) },
            )
        }
    }

    fun markWatched(access: String, t: TraktTitle, watched: Boolean) {
        client.request(access, "POST", if (watched) "sync/history" else "sync/history/remove", TraktParse.syncBody(listOf(t)))
    }

    /** Een heel seizoen als bekeken (of niet bekeken) op Trakt. */
    fun markSeasonWatched(access: String, tmdbId: Long, season: Int, watched: Boolean) {
        client.markSeasonWatched(access, tmdbId, season, watched)
    }

    fun removeWatchlist(access: String, t: TraktTitle) {
        client.request(access, "POST", "sync/watchlist/remove", TraktParse.syncBody(listOf(t)))
    }

    fun removePlayback(access: String, id: Long) {
        client.request(access, "DELETE", "sync/playback/$id")
    }

    fun createList(access: String, name: String) {
        require(name.isNotBlank() && name.length <= 100) { "Een lijstnaam is 1 tot 100 tekens." }
        client.request(access, "POST", "users/me/lists", JSONObject().put("name", name.trim()).put("privacy", "private"))
    }

    fun renameList(access: String, id: String, name: String) {
        require(name.isNotBlank() && name.length <= 100) { "Een lijstnaam is 1 tot 100 tekens." }
        client.request(access, "PUT", "users/me/lists/$id", JSONObject().put("name", name.trim()))
    }

    fun deleteList(access: String, id: String) {
        client.request(access, "DELETE", "users/me/lists/$id")
    }

    fun addToList(access: String, listId: String, t: TraktTitle, include: Boolean) {
        client.request(access, "POST", "users/me/lists/$listId/items" + (if (include) "" else "/remove"), TraktParse.syncBody(listOf(t)))
    }
}

/**
 * De openbare Trakt-lijsten van andere kijkers die een titel bevatten (Apple: `TraktListDiscovery.swift`).
 * Eén verzoek per titel per half uur; een fout wacht vijf minuten en wordt nooit als "geen lijsten" bewaard.
 */
class TraktListDiscovery(
    private val client: TraktClient,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lists = HashMap<String, List<TraktPublicList>>()
    private val loadedAt = HashMap<String, Long>()
    private val failed = HashSet<String>()

    private fun needsLoad(key: String): Boolean {
        val at = loadedAt[key] ?: return true
        return now() - at > (if (key in failed) RETRY_MS else LIFETIME_MS)
    }

    /** De lijsten voor deze titel; null als ze niet opgehaald konden worden. Blokkerend: vanaf een IO-draad. */
    @Synchronized
    fun lists(subject: TraktListSubject): List<TraktPublicList>? {
        val key = subject.key
        if (!needsLoad(key)) return if (key in failed) null else lists[key].orEmpty()
        val result = runCatching { fetch(subject) }.getOrNull()
        loadedAt[key] = now()
        if (result == null) {
            failed.add(key)
            return null
        }
        failed.remove(key)
        lists[key] = result
        return result
    }

    private fun fetch(subject: TraktListSubject): List<TraktPublicList> {
        var imdb = subject.imdb
        var trakt: Long? = null
        subject.resolutionPath?.let { path ->
            TraktPublicParse.idMatch(client.publicRequest(path)).let { (i, t) ->
                imdb = i ?: imdb
                trakt = t
            }
        }
        val path = subject.listsPath(imdb, trakt) ?: return emptyList()
        return TraktListRanking.prepare(
            TraktPublicParse.lists(client.publicRequest("$path/lists?limit=30&sort=likes&extended=full")),
            limit = TraktListRanking.MAXIMUM,
        )
    }

    /** De titels van een lijst, voor het lijstscherm. Blokkerend. */
    fun items(list: TraktPublicList): List<TraktTitle> {
        val path = list.itemsPath ?: return emptyList()
        return TraktParse.listItems(client.publicRequest("$path?limit=100&extended=full"))
    }

    companion object {
        const val LIFETIME_MS = 30 * 60_000L
        const val RETRY_MS = 5 * 60_000L
    }
}
