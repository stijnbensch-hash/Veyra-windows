package com.veyra.windows.data.iptv

import kotlinx.serialization.Serializable

import com.veyra.windows.data.servers.ServerHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Een film uit de eigen videotheek van een Xtream-provider (Apple: `IPTVHomeFilm`). */
@Serializable
data class IptvFilm(
    val id: String,
    val providerId: String,
    val providerName: String,
    val title: String,
    val poster: String?,
    val year: Int?,
    val rating: Double?,
    val added: Long,
    val streamUrl: String,
    val tmdbId: Long? = null,
    val categoryId: String? = null,
)

/** Een serie uit de eigen seriebibliotheek van een Xtream-provider. */
@Serializable
data class IptvSeries(
    val id: String,
    val providerId: String,
    val providerName: String,
    val title: String,
    val poster: String?,
    val plot: String?,
    val year: Int?,
    val added: Long,
    val tmdbId: Long? = null,
    val rating: Double? = null,
    val categoryId: String? = null,
)

@Serializable
data class IptvEpisode(
    val id: String,
    val season: Int,
    val number: Int,
    val title: String,
    val streamUrl: String,
)

data class IptvAccountInfo(
    val status: String,
    val expiresAt: Long?,
    val maxConnections: Int?,
    val activeConnections: Int?,
    /** Tijdzone en klok van het paneel (`server_info`); nodig voor het adres van terugkijken. */
    val timeZoneId: String? = null,
    val serverTimeMs: Long? = null,
) {
    val isActive: Boolean get() = status.equals("Active", ignoreCase = true)
}

/** Het portal-adres van een Xtream-provider (Apple: `XtreamConfiguration.portalURL`). */
object XtreamAddress {
    fun parse(raw: String): HttpUrl? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val withScheme = if (text.contains("://")) text else "http://$text"
        val url = withScheme.toHttpUrlOrNull() ?: return null
        if (url.host.isBlank()) return null
        return url.newBuilder().query(null).fragment(null).build()
    }
}

object XtreamApi {
    private val timeoutClient: OkHttpClient by lazy {
        ServerHttp.client.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            // Veel panelen sturen door naar een andere server of naar https; Apple volgt dat ook.
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun apiUrl(
        portal: String,
        username: String,
        password: String,
        action: String? = null,
        params: List<Pair<String, String>> = emptyList(),
    ): String? {
        val base = XtreamAddress.parse(portal) ?: return null
        val builder = base.newBuilder()
            .addPathSegment("player_api.php")
            .addQueryParameter("username", username)
            .addQueryParameter("password", password)
        if (action != null) builder.addQueryParameter("action", action)
        params.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        return builder.build().toString()
    }

    fun apiUrl(provider: IptvProvider, action: String? = null, params: List<Pair<String, String>> = emptyList()): String? =
        apiUrl(provider.portalUrl, provider.username, provider.password, action, params)

    fun xmltvUrl(portal: String, username: String, password: String): String? {
        val base = XtreamAddress.parse(portal) ?: return null
        return base.newBuilder()
            .addPathSegment("xmltv.php")
            .addQueryParameter("username", username)
            .addQueryParameter("password", password)
            .build().toString()
    }

    fun xmltvUrl(provider: IptvProvider): String? = xmltvUrl(provider.portalUrl, provider.username, provider.password)

    fun getPhpUrl(portal: String, username: String, password: String): String? {
        val base = XtreamAddress.parse(portal) ?: return null
        return base.newBuilder()
            .addPathSegment("get.php")
            .addQueryParameter("username", username)
            .addQueryParameter("password", password)
            .addQueryParameter("type", "m3u_plus")
            .build().toString()
    }

    fun liveUrl(portal: String, username: String, password: String, streamId: String, extension: String = "ts"): String? {
        val base = XtreamAddress.parse(portal) ?: return null
        val ext = extension.trim().trimStart('.').ifEmpty { "ts" }
        return base.newBuilder()
            .addPathSegment("live")
            .addPathSegment(username)
            .addPathSegment(password)
            .addPathSegment("$streamId.$ext")
            .build().toString()
    }

    fun mediaUrl(provider: IptvProvider, kind: String, id: String, extension: String?, server: String = provider.portalUrl): String? {
        val base = XtreamAddress.parse(server) ?: return null
        val ext = extension?.trim()?.lowercase()?.takeIf { it.matches(Regex("[a-z0-9]{2,5}")) } ?: "mp4"
        return base.newBuilder()
            .addPathSegment(kind)
            .addPathSegment(provider.username)
            .addPathSegment(provider.password)
            .addPathSegment("$id.$ext")
            .build().toString()
    }

    /**
     * Eén verzoek in de achtergrond; de foutzin noemt nooit het adres of inloggegevens.
     *
     * Een lijstvraag (`action=`) wacht terwijl de host van de aanbieder rust (Apple: `XtreamClient.fetchData`,
     * `IPTVHostCircuit`). De accountvraag gaat altijd door: die is klein en merkt als eerste dat de
     * aanbieder terug is. Een geslaagd antwoord heft de rust op; een time-out of geweigerde
     * verbinding telt mee voor de volgende rust.
     */
    suspend fun fetchText(url: String, timeoutMs: Long = 0, ignoreRest: Boolean = false): String = withContext(Dispatchers.IO) {
        val isList = url.contains("action=")
        if (isList && !ignoreRest && !IptvHostCircuit.shared.canProbe(url)) {
            throw IptvFailure(IptvHostCircuit.RESTING_MESSAGE)
        }
        val client = if (timeoutMs > 0) {
            timeoutClient.newBuilder().readTimeout(timeoutMs, TimeUnit.MILLISECONDS).callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
        } else timeoutClient
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        val text = try {
            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403) throw IptvFailure("De portal weigert de inloggegevens.", response.code)
                if (!response.isSuccessful) throw IptvFailure("De portal antwoordde met status ${response.code}.", response.code)
                response.body?.string() ?: throw IptvFailure("De portal gaf een leeg antwoord.")
            }
        } catch (failure: IptvFailure) {
            throw failure
        } catch (cancelled: java.util.concurrent.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            LineRefused.of(failure)?.let { throw IptvLineBusy(it.message ?: LineRefused.BUSY) }
            if (iptvConnectionFailure(failure)) IptvHostCircuit.shared.noteReset(url, timedOut = !isList)
            throw IptvFailure("De portal is niet bereikbaar. Controleer het adres en je verbinding.")
        }
        IptvHostCircuit.shared.noteSuccess(url)
        text
    }

    /** Streamende GET voor grote lijsten, zolang de server het toestaat. */
    suspend fun streamLines(url: String, onLine: (String) -> Unit, ignoreRest: Boolean = false): Unit = withContext(Dispatchers.IO) {
        if (!ignoreRest && !IptvHostCircuit.shared.canProbe(url)) throw IptvFailure(IptvHostCircuit.RESTING_MESSAGE)
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        try {
            timeoutClient.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403) throw IptvFailure("De portal weigert de inloggegevens.", response.code)
                if (!response.isSuccessful) throw IptvFailure("De portal antwoordde met status ${response.code}.", response.code)
                val source = response.body?.charStream() ?: throw IptvFailure("De portal gaf een leeg antwoord.")
                source.buffered().useLines { lines -> lines.forEach(onLine) }
            }
        } catch (failure: IptvFailure) {
            throw failure
        } catch (cancelled: java.util.concurrent.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            LineRefused.of(failure)?.let { throw IptvLineBusy(it.message ?: LineRefused.BUSY) }
            if (iptvConnectionFailure(failure)) IptvHostCircuit.shared.noteReset(url, timedOut = false)
            throw IptvFailure("De portal is niet bereikbaar. Controleer het adres en je verbinding.")
        }
        IptvHostCircuit.shared.noteSuccess(url)
    }

    fun objects(json: String): List<JSONObject> {
        val value = runCatching {
            val text = json.trim().trimStart('\uFEFF')
            when {
                text.startsWith("[") -> JSONArray(text)
                text.startsWith("{") -> {
                    val root = JSONObject(text)
                    val arrayKey = root.keys().asSequence().firstOrNull { key -> root.optJSONArray(key) != null }
                    if (arrayKey != null) root.optJSONArray(arrayKey)!!
                    else JSONArray().also { array ->
                        root.keys().forEach { key -> root.optJSONObject(key)?.let(array::put) }
                    }
                }
                else -> null
            }
        }.getOrNull() ?: return emptyList()
        return (0 until value.length()).mapNotNull { value.optJSONObject(it) }
    }

    fun text(row: JSONObject, key: String): String? {
        if (!row.has(key) || row.isNull(key)) return null
        return row.get(key).toString().trim().ifEmpty { null }
    }

    fun parseCategories(json: String): List<IptvCategory> =
        objects(json).mapNotNull { row ->
            val id = text(row, "category_id") ?: return@mapNotNull null
            IptvCategory(id, text(row, "category_name") ?: "Categorie")
        }.distinctBy { it.id }.sortedBy { it.name.lowercase() }

    /**
     * Bestaat het antwoord op `get_live_streams` uitsluitend uit radiostreams? Panelen zetten bij
     * radiostreams `stream_type` op `radio_streams` of `radio` (Apple's `XtreamLiveStreamResponse.isRadio`).
     */
    fun streamsAllRadio(json: String): Boolean {
        val rows = objects(json)
        if (rows.isEmpty()) return false
        return rows.all { row ->
            val type = text(row, "stream_type")?.trim()?.lowercase()
            type == "radio_streams" || type == "radio"
        }
    }

    const val USER_AGENT = "Veyra/1.0 (Windows)"
}

/**
 * Leest de lijsten van een Xtream-portal (`player_api.php`) en van gewone M3U-links (Apple:
 * `XtreamClient`, Google TV: `XtreamApi` + `XtreamVod`).
 */
object XtreamClient {
    /**
     * Wat `player_api.php` zonder `action` over het account en de klok van het paneel zegt, of `null`
     * als het geen bruikbaar antwoord is of het paneel de inloggegevens weigert (`auth` 0).
     */
    fun parseAccount(json: String): IptvAccountInfo? {
        val root = runCatching { JSONObject(json.trim().trimStart('\uFEFF')) }.getOrNull() ?: return null
        val info = root.optJSONObject("user_info") ?: return null
        if (info.opt("auth")?.toString() == "0") return null
        val server = root.optJSONObject("server_info")
        return IptvAccountInfo(
            status = info.optString("status", "Unknown"),
            expiresAt = info.opt("exp_date")?.toString()?.toLongOrNull()?.takeIf { it > 0 },
            maxConnections = info.opt("max_connections")?.toString()?.toIntOrNull()?.takeIf { it > 0 },
            activeConnections = info.opt("active_cons")?.toString()?.toIntOrNull()?.takeIf { it >= 0 },
            timeZoneId = server?.optString("timezone")?.trim()?.takeIf { it.isNotEmpty() },
            serverTimeMs = server?.opt("timestamp_now")?.toString()?.toLongOrNull()?.takeIf { it > 0 }?.let { it * 1_000L },
        )
    }

    suspend fun liveCategories(provider: IptvProvider): List<IptvCategory> {
        val url = XtreamApi.apiUrl(provider, "get_live_categories") ?: throw IptvFailure("Vul een geldig portaladres in.")
        return XtreamApi.parseCategories(XtreamApi.fetchText(url))
    }

    suspend fun vodCategories(provider: IptvProvider): List<IptvCategory> {
        val url = XtreamApi.apiUrl(provider, "get_vod_categories") ?: throw IptvFailure("Vul een geldig portaladres in.")
        return XtreamApi.parseCategories(XtreamApi.fetchText(url))
    }

    suspend fun seriesCategories(provider: IptvProvider): List<IptvCategory> {
        val url = XtreamApi.apiUrl(provider, "get_series_categories") ?: throw IptvFailure("Vul een geldig portaladres in.")
        return XtreamApi.parseCategories(XtreamApi.fetchText(url))
    }

    /** Alle live zenders, of die van één categorie. */
    suspend fun liveChannels(
        provider: IptvProvider,
        categoryId: String? = null,
        categoryNames: Map<String, String> = emptyMap(),
    ): List<IptvChannel> {
        val params = if (categoryId != null) listOf("category_id" to categoryId) else emptyList()
        val url = XtreamApi.apiUrl(provider, "get_live_streams", params) ?: throw IptvFailure("Vul een geldig portaladres in.")
        val json = XtreamApi.fetchText(url)
        return parseLiveChannels(json, provider, categoryNames = categoryNames)
    }

    fun parseLiveChannels(
        json: String,
        provider: IptvProvider,
        server: String = provider.portalUrl,
        categoryNames: Map<String, String> = emptyMap(),
    ): List<IptvChannel> {
        val seen = HashSet<String>()
        return XtreamApi.objects(json).mapNotNull { row ->
            val streamId = XtreamApi.text(row, "stream_id") ?: return@mapNotNull null
            val name = XtreamApi.text(row, "name") ?: return@mapNotNull null
            if (!seen.add(streamId)) return@mapNotNull null
            val url = XtreamApi.liveUrl(server, provider.username, provider.password, streamId) ?: return@mapNotNull null
            val categoryId = XtreamApi.text(row, "category_id")
            val archiveDays = XtreamApi.text(row, "tv_archive_duration")?.toIntOrNull()
                ?.takeIf { XtreamApi.text(row, "tv_archive")?.toIntOrNull() == 1 } ?: 0
            IptvChannel(
                id = "xt-${provider.id}-$streamId",
                name = name,
                streamUrl = url,
                logoUrl = XtreamApi.text(row, "stream_icon")?.takeIf { M3uParser.isHttp(it) },
                group = categoryId?.let { categoryNames[it] ?: it },
                tvgId = XtreamApi.text(row, "epg_channel_id"),
                providerId = provider.id,
                providerName = provider.displayName,
                sourceType = IptvSourceType.Xtream,
                catchUp = null,
                archiveDays = archiveDays.coerceIn(0, 30),
                categoryId = categoryId,
            )
        }
    }

    fun parseFilms(json: String, provider: IptvProvider, server: String = provider.portalUrl): List<IptvFilm> =
        XtreamApi.objects(json).mapNotNull { row ->
            val id = XtreamApi.text(row, "stream_id") ?: return@mapNotNull null
            val name = XtreamApi.text(row, "name") ?: return@mapNotNull null
            val url = XtreamApi.mediaUrl(provider, "movie", id, XtreamApi.text(row, "container_extension"), server) ?: return@mapNotNull null
            IptvFilm(
                id = "${provider.id}:$id",
                providerId = provider.id,
                providerName = provider.displayName,
                title = cleanTitle(name),
                poster = XtreamApi.text(row, "stream_icon")?.takeIf { M3uParser.isHttp(it) },
                year = extractYear(XtreamApi.text(row, "year") ?: XtreamApi.text(row, "releaseDate") ?: name),
                rating = XtreamApi.text(row, "rating")?.toDoubleOrNull()?.takeIf { it > 0 },
                added = XtreamApi.text(row, "added")?.toLongOrNull() ?: 0L,
                streamUrl = url,
                tmdbId = tmdb(XtreamApi.text(row, "tmdb") ?: XtreamApi.text(row, "tmdb_id")),
                categoryId = XtreamApi.text(row, "category_id"),
            )
        }.sortedByDescending { it.added }

    suspend fun vodFilms(provider: IptvProvider, categoryId: String? = null): List<IptvFilm> {
        val params = if (categoryId != null) listOf("category_id" to categoryId) else emptyList()
        val url = XtreamApi.apiUrl(provider, "get_vod_streams", params) ?: throw IptvFailure("Vul een geldig portaladres in.")
        return parseFilms(XtreamApi.fetchText(url), provider)
    }

    fun parseSeries(json: String, provider: IptvProvider): List<IptvSeries> =
        XtreamApi.objects(json).mapNotNull { row ->
            val id = XtreamApi.text(row, "series_id") ?: return@mapNotNull null
            val name = XtreamApi.text(row, "name") ?: return@mapNotNull null
            IptvSeries(
                id = "${provider.id}:$id",
                providerId = provider.id,
                providerName = provider.displayName,
                title = cleanTitle(name),
                poster = XtreamApi.text(row, "cover")?.takeIf { M3uParser.isHttp(it) },
                plot = XtreamApi.text(row, "plot"),
                year = extractYear(XtreamApi.text(row, "releaseDate") ?: XtreamApi.text(row, "release_date") ?: name),
                added = XtreamApi.text(row, "last_modified")?.toLongOrNull() ?: 0L,
                tmdbId = tmdb(XtreamApi.text(row, "tmdb") ?: XtreamApi.text(row, "tmdb_id")),
                rating = XtreamApi.text(row, "rating")?.toDoubleOrNull()?.takeIf { it > 0 },
                categoryId = XtreamApi.text(row, "category_id"),
            )
        }.sortedByDescending { it.added }

    suspend fun seriesList(provider: IptvProvider, categoryId: String? = null): List<IptvSeries> {
        val params = if (categoryId != null) listOf("category_id" to categoryId) else emptyList()
        val url = XtreamApi.apiUrl(provider, "get_series", params) ?: throw IptvFailure("Vul een geldig portaladres in.")
        return parseSeries(XtreamApi.fetchText(url), provider)
    }

    suspend fun seriesEpisodes(provider: IptvProvider, seriesId: String): List<IptvEpisode> {
        val url = XtreamApi.apiUrl(provider, "get_series_info", listOf("series_id" to seriesId))
            ?: throw IptvFailure("Vul een geldig portaladres in.")
        return parseEpisodes(XtreamApi.fetchText(url), provider)
    }

    /** `{"episodes":{"1":[{"id":"..","episode_num":1,"title":"..","container_extension":"mkv"}]}}` (ook lijsten van lijsten). */
    fun parseEpisodes(json: String, provider: IptvProvider, server: String = provider.portalUrl): List<IptvEpisode> {
        val root = runCatching { JSONObject(json.trim().trimStart('\uFEFF')) }.getOrNull() ?: return emptyList()
        val episodes = root.opt("episodes")
        val out = ArrayList<IptvEpisode>()
        fun add(season: Int?, row: JSONObject) {
            val id = XtreamApi.text(row, "id") ?: return
            val number = XtreamApi.text(row, "episode_num")?.toIntOrNull() ?: return
            val seasonNumber = season ?: XtreamApi.text(row, "season")?.toIntOrNull() ?: 1
            val url = XtreamApi.mediaUrl(provider, "series", id, XtreamApi.text(row, "container_extension"), server) ?: return
            out += IptvEpisode(id, seasonNumber, number, XtreamApi.text(row, "title") ?: "Aflevering $number", url)
        }
        when (episodes) {
            is JSONObject -> episodes.keys().forEach { key ->
                val list = episodes.optJSONArray(key) ?: return@forEach
                for (i in 0 until list.length()) list.optJSONObject(i)?.let { add(key.toIntOrNull(), it) }
            }
            is JSONArray -> for (i in 0 until episodes.length()) {
                val inner = episodes.optJSONArray(i)
                if (inner != null) {
                    for (j in 0 until inner.length()) inner.optJSONObject(j)?.let { add(null, it) }
                } else episodes.optJSONObject(i)?.let { add(null, it) }
            }
        }
        return out.sortedWith(compareBy({ it.season }, { it.number }))
    }

    /**
     * "NL | Titel" en "NL: Titel" verliezen hun landvoorvoegsel; de rest van de titel blijft staan
     * (zelfde regel als Apple's `cleanLibraryTitle` en Google TV's `XtreamVod.cleanTitle`).
     */
    fun cleanTitle(raw: String): String {
        var text = raw.trim()
        repeat(2) {
            val range = Regex("^[\\s|]*(?:[A-Za-z]{2,3}\\s*\\|[\\s|]*|[A-Z]{2}\\s*:\\s*)").find(text) ?: return@repeat
            if (range.range.last + 1 >= text.length) return@repeat
            text = text.substring(range.range.last + 1)
        }
        val cleaned = text.trim(' ', '\t', '\n', '|', ':', '-')
        return cleaned.ifEmpty { raw.trim() }
    }

    private fun tmdb(text: String?): Long? = text?.toLongOrNull()?.takeIf { it > 0 }

    private fun extractYear(text: String?): Int? =
        text?.let { Regex("(19|20)\\d{2}").find(it)?.value?.toIntOrNull() }

    /** De nieuwste films van een provider, zonder verborgen categorieën. */
    suspend fun newestFilms(provider: IptvProvider, limit: Int = 20, hiddenCategories: Set<String> = emptySet()): List<IptvFilm> =
        vodFilms(provider).filter { it.categoryId !in hiddenCategories }.take(limit)
}
