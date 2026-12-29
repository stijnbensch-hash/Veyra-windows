package com.veyra.windows.data.servers

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** Velden die elke bibliotheekvraag meeneemt, net als Apple's `JellyfinService` en Google TV's `JellyfinClient`. */
private const val LIBRARY_FIELDS = "Overview,ProductionYear,UserData,Genres,CommunityRating,ProviderIds"
private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
private val MEDIA_FILE_EXTENSIONS = setOf(
    "mkv", "mp4", "m4v", "avi", "mov", "ts", "m2ts", "mts", "wmv", "webm", "flv", "mpg", "mpeg",
    "iso", "strm", "ogv", "divx", "rmvb", "vob",
)

/**
 * Jellyfin-client voor Jellyfin, Emby en Trellis (port van Apple's `JellyfinService`/`JellyfinClient`
 * en Google TV's `JellyfinClient.kt`). Alleen de routes die reeks 2 nodig heeft: aanmelden, bibliotheken,
 * films/series/afleveringen, zoeken op extern id en bronnen via `PlaybackInfo`.
 */
class JellyfinClient(
    private val account: MediaServerAccount,
    private val deviceId: String = ServerIdentity.deviceId(),
    private val http: OkHttpClient = ServerHttp.client,
) {
    val base: HttpUrl = runCatching { account.apiBase.trimEnd('/').toHttpUrl() }
        .getOrElse { throw ServerFailure("Het serveradres is ongeldig.") }

    /** Wat de server over een plaatshouder zei ("nog geen bron", "bronnen komen bij het starten"). */
    val placeholderNotes = ArrayList<String>()

    /** Hoeveel bronnen zijn overgeslagen omdat de server ze zonder https aanbiedt. */
    var insecureSkipped: Int = 0
        private set

    private fun url(path: List<String>, query: Map<String, String> = emptyMap()): HttpUrl =
        base.newBuilder().apply {
            path.forEach { addPathSegment(it) }
            query.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()

    private suspend fun requestReply(
        method: String,
        path: List<String>,
        query: Map<String, String> = emptyMap(),
        body: JSONObject? = null,
    ): HttpReply {
        val payload: RequestBody? = body?.toString()?.toRequestBody(JSON_MEDIA)
            ?: if (method == "POST") ByteArray(0).toRequestBody() else null
        val request = Request.Builder()
            .url(url(path, query))
            .header("X-Emby-Token", account.secret)
            .header("X-Emby-Authorization", ServerIdentity.authorizationHeader(deviceId))
            .method(method, payload)
            .build()
        return ServerHttp.call(
            request = request,
            http = http,
            maxBytes = 4L * 1024 * 1024,
            networkMessage = "Geen verbinding met ${account.name}.",
        )
    }

    private suspend fun request(
        method: String,
        path: List<String>,
        query: Map<String, String> = emptyMap(),
        body: JSONObject? = null,
    ): String {
        val reply = requestReply(method, path, query, body)
        if (reply.code !in 200..299) throw failure(reply.code)
        return reply.body
    }

    private fun failure(code: Int): ServerFailure = when (code) {
        401, 403 -> ServerFailure("Je sessie is verlopen of je hebt geen toegang. Meld opnieuw aan.", code)
        404 -> ServerFailure("Deze titel of bron is niet meer beschikbaar.", code)
        else -> ServerFailure("De server kon dit verzoek niet verwerken ($code).", code)
    }

    private fun parseObject(raw: String): JSONObject = try {
        JSONObject(raw)
    } catch (_: Exception) {
        throw ServerFailure("Onverwacht antwoord van de server.")
    }

    suspend fun me(): LibraryItem? {
        val raw = request("GET", listOf("Users", "Me"))
        return jellyfinLibraryItem(account, parseObject(raw))
    }

    suspend fun libraries(): List<LibrarySection> {
        val perUser = try {
            request("GET", listOf("Users", account.userId, "Views"))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: ServerFailure) {
            if (error.status == 401 || error.status == 403) throw error
            ""
        }
        val sections = parseLibraries(perUser)
        if (sections.isNotEmpty()) return sections
        val fallback = request("GET", listOf("UserViews"), mapOf("userId" to account.userId))
        return parseLibraries(fallback)
    }

    private fun parseLibraries(raw: String): List<LibrarySection> {
        if (raw.isBlank()) return emptyList()
        val array = parseObject(raw).optJSONArray("Items") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val id = obj.optString("Id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            LibrarySection(
                id = id,
                name = obj.optString("Name").ifBlank { "Bibliotheek" },
                collectionType = obj.optString("CollectionType").takeIf { it.isNotBlank() },
            )
        }
    }

    suspend fun items(
        parentId: String? = null,
        includeItemTypes: String? = null,
        searchTerm: String? = null,
        startIndex: Int = 0,
        limit: Int = 100,
        recursive: Boolean = true,
        anyProviderIdEquals: String? = null,
        fields: String = LIBRARY_FIELDS,
    ): LibraryPage {
        val query = linkedMapOf(
            "Fields" to fields,
            "Limit" to limit.toString(),
            "Recursive" to recursive.toString(),
            "StartIndex" to startIndex.toString(),
            "SortBy" to "SortName",
            "SortOrder" to "Ascending",
        )
        parentId?.takeIf { it.isNotBlank() }?.let { query["ParentId"] = it }
        includeItemTypes?.takeIf { it.isNotBlank() }?.let { query["IncludeItemTypes"] = it }
        searchTerm?.trim()?.takeIf { it.isNotEmpty() }?.let { query["SearchTerm"] = it }
        anyProviderIdEquals?.takeIf { it.isNotBlank() }?.let { query["AnyProviderIdEquals"] = it }
        val raw = request("GET", listOf("Users", account.userId, "Items"), query)
        return parsePage(raw, startIndex, limit)
    }

    private fun parsePage(raw: String, startIndex: Int, limit: Int): LibraryPage {
        val json = parseObject(raw)
        val array = json.optJSONArray("Items") ?: return LibraryPage(emptyList(), null)
        val items = (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let { jellyfinLibraryItem(account, it) }
        }
        val end = startIndex + array.length()
        val total = if (json.has("TotalRecordCount")) json.optInt("TotalRecordCount", -1).takeIf { it >= 0 } else null
        val more = array.length() > 0 && (
            (total != null && end < total) || (total == null && array.length() >= limit)
            )
        return LibraryPage(items, if (more) end else null)
    }

    suspend fun item(id: String): LibraryItem {
        val raw = request(
            "GET",
            listOf("Users", account.userId, "Items", id),
            mapOf("Fields" to "Overview,ProductionYear,Genres,CommunityRating,ProviderIds"),
        )
        return jellyfinLibraryItem(account, parseObject(raw))
            ?: throw ServerFailure("Onverwacht antwoord van de server.")
    }

    suspend fun search(term: String, type: String, limit: Int = 20): List<LibraryItem> =
        items(
            includeItemTypes = type,
            searchTerm = term,
            startIndex = 0,
            limit = limit,
            recursive = true,
            fields = "ProviderIds,ProductionYear",
        ).items

    suspend fun episodes(seriesId: String): List<LibraryItem> {
        if (seriesId.isBlank()) return emptyList()
        val byShow = try {
            episodesByShow(seriesId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: ServerFailure) {
            if (error.status == 400 || error.status == 404) emptyList() else throw error
        }
        if (byShow.isNotEmpty()) return byShow
        // Een Jellyfin-compatibele server (Trellis) die de series-route niet kent: vraag de kinderen van de serie.
        return episodesByParent(seriesId)
    }

    private suspend fun episodesByShow(seriesId: String): List<LibraryItem> {
        val query = linkedMapOf(
            "UserId" to account.userId,
            "Limit" to "100",
            "EnableUserData" to "true",
            "Fields" to LIBRARY_FIELDS,
            "IsMissing" to "false",
        )
        var cursor = 0
        val collected = LinkedHashMap<String, LibraryItem>()
        repeat(100) {
            val raw = request("GET", listOf("Shows", seriesId, "Episodes"), query + ("StartIndex" to cursor.toString()))
            val page = parsePage(raw, cursor, 100)
            if (page.items.isEmpty() && parseObject(raw).optInt("TotalRecordCount", 0) > cursor) {
                throw ServerFailure("De server gaf een onvolledige afleveringenlijst terug. Probeer opnieuw.")
            }
            page.items.forEach { collected.putIfAbsent(it.id, it) }
            cursor = page.nextStart ?: return sortEpisodes(collected.values.toList())
        }
        throw ServerFailure("De afleveringenlijst is te groot om volledig op te halen.")
    }

    private suspend fun episodesByParent(seriesId: String): List<LibraryItem> {
        var cursor = 0
        val collected = LinkedHashMap<String, LibraryItem>()
        repeat(100) {
            val page = items(
                parentId = seriesId,
                includeItemTypes = "Episode",
                startIndex = cursor,
                limit = 100,
                recursive = true,
            )
            page.items.forEach { collected.putIfAbsent(it.id, it) }
            val next = page.nextStart
            if (next == null || page.items.isEmpty() || next <= cursor) return sortEpisodes(collected.values.toList())
            cursor = next
        }
        throw ServerFailure("De afleveringenlijst is te groot om volledig op te halen.")
    }

    private fun sortEpisodes(items: List<LibraryItem>): List<LibraryItem> =
        items.filter { it.isEpisode }.distinctBy { it.id }
            .sortedWith(compareBy<LibraryItem> { it.season ?: Int.MAX_VALUE }.thenBy { it.episode ?: Int.MAX_VALUE }.thenBy { it.name })

    /**
     * Bronnen van één titel via `POST Items/{id}/PlaybackInfo`, port van Apple's `JellyfinSourceProvider`
     * en Google TV's `JellyfinClient.sources`. Vraagt de server om HTTP-koppen van een bron
     * (`EnableRequiredHttpHeaders`) en geeft een progressief antwoord (`X-Veyra-Streams-Pending`) een korte
     * nieuwe ronde. Plaatshouders ("nog geen bron") worden geen bron maar een regel in [placeholderNotes].
     */
    suspend fun sources(itemId: String, titleHint: String? = null, year: Int? = null): List<PlayableSource> {
        val body = JSONObject()
            .put("UserId", account.userId)
            .put("EnableDirectPlay", true)
            .put("EnableDirectStream", false)
            .put("EnableRequiredHttpHeaders", true)
            .put("Fresh", true)
        val hint = linkedMapOf("progressive" to "true")
        titleHint?.trim()?.takeIf { it.isNotEmpty() }?.let { hint["title"] = it.take(200) }
        year?.takeIf { it in 1801..2199 }?.let { hint["year"] = it.toString() }

        val deadline = System.nanoTime() + SOURCE_BUDGET_MS * 1_000_000
        var known = emptyList<PlayableSource>()
        var polls = 0
        while (true) {
            val reply = requestReply("POST", listOf("Items", itemId, "PlaybackInfo"), hint, body)
            if (reply.code !in 200..299) throw failure(reply.code)
            known = mergeSources(known, parseSources(itemId, reply.body))
            val pending = reply.headers["X-Veyra-Streams-Pending"]
            if (!pending.equals("true", ignoreCase = true)) return known
            if (System.nanoTime() >= deadline) return known
            delay(if (polls < 8) 600L else 1_200L)
            polls++
        }
    }

    private fun mergeSources(known: List<PlayableSource>, fresh: List<PlayableSource>): List<PlayableSource> {
        if (known.isEmpty()) return fresh
        if (fresh.isEmpty()) return known
        val merged = LinkedHashMap<String, PlayableSource>(fresh.size + known.size)
        fresh.forEach { merged[it.id] = it }
        // Een bron die al getoond werd blijft zichtbaar als de nieuwste rangschikking haar laat vallen.
        known.forEach { merged.putIfAbsent(it.id, it) }
        return merged.values.toList()
    }

    private fun parseSources(itemId: String, raw: String): List<PlayableSource> {
        val json = parseObject(raw)
        val array = json.optJSONArray("MediaSources") ?: return emptyList()
        val result = ArrayList<PlayableSource>()
        for (index in 0 until array.length()) {
            val source = array.optJSONObject(index) ?: continue
            // Een regel als "nog geen bron" of "bronnen komen bij het starten" is geen stream.
            if (source.optString("Type").equals("Placeholder", ignoreCase = true)) {
                notePlaceholder(source)
                continue
            }
            if (source.has("SupportsDirectPlay") && !source.optBoolean("SupportsDirectPlay", true)) continue
            val sourceId = source.optString("Id").takeIf { it.isNotBlank() } ?: "$itemId-$index"
            val path = source.optString("Path")
            val resolved = path.toHttpUrlOrNull()
                ?: (if (source.optBoolean("IsRemote", false) && !looksLikeMediaFile(path)) resolveServerRelative(base, path) else null)
                ?: url(listOf("Videos", itemId, "stream"), mapOf("Static" to "true", "MediaSourceId" to sourceId))
            if (!isAllowedSourceUrl(resolved)) {
                insecureSkipped++
                continue
            }

            // Boven het bitrateplafond en kan de server transcoderen, dan lezen we de HLS-stroom
            // met dat plafond. Een bron buiten de server (hub of externe URL) blijft direct.
            val limit = StreamBitrateCap.limitKbps
            val bitrate = source.optLong("Bitrate", 0L)
            val pathIsRemoteUrl = path.trim().lowercase().startsWith("http")
            val canTranscode = source.optBoolean("SupportsTranscoding", true) &&
                !source.optBoolean("IsRemote", false) &&
                !pathIsRemoteUrl &&
                bitrate > 0L &&
                StreamBitrateCap.exceedsBps(bitrate, limit)
            val transcoded = if (canTranscode) {
                StreamBitrateCap.jellyfinUrl(
                    base = base,
                    token = account.secret,
                    itemId = itemId,
                    mediaSourceId = sourceId,
                    maxBitrateKbps = limit,
                    deviceId = ServerIdentity.deviceId(),
                )
            } else {
                null
            }
            val streamUrl = transcoded ?: resolved.toString()

            val headers = LinkedHashMap<String, String>()
            source.optJSONObject("RequiredHttpHeaders")?.let { required ->
                required.keys().forEach { key ->
                    val value = required.optString(key)
                    if (value.isNotEmpty()) headers[key] = value
                }
            }
            // De token gaat alleen naar de eigen server, nooit naar een externe bron-URL.
            if (account.secret.isNotBlank() && ServerAddress.sameOrigin(resolved, base)) {
                headers["X-Emby-Token"] = account.secret
            }

            val video = videoStream(source)
            val audioStreams = (0 until (source.optJSONArray("MediaStreams")?.length() ?: 0)).mapNotNull { i ->
                source.optJSONArray("MediaStreams")?.optJSONObject(i)
            }.filter { it.optString("Type") == "Audio" }
            val audioLanguages = audioStreams.mapNotNull { it.optString("Language").trim().takeIf { lang -> lang.isNotEmpty() } }
                .distinct().take(4)

            val container = source.optString("Container").takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            val sizeBytes = source.optLong("Size", 0L).takeIf { it > 0L }
            val height = video?.optInt("Height", 0)?.takeIf { it > 0 }
            val videoCodec = video?.optString("Codec")?.takeIf { it.isNotBlank() }?.uppercase()
            val range = video?.optString("VideoRangeType")?.takeIf { it.isNotBlank() && !it.equals("SDR", ignoreCase = true) }
                ?: video?.optString("VideoRange")?.takeIf { it.isNotBlank() && !it.equals("SDR", ignoreCase = true) }
            val parts = listOfNotNull(
                height?.let { "${it}p" },
                videoCodec,
                range?.uppercase(),
                container?.let { c -> c.split(',').firstOrNull()?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } },
                formatSizeBytes(sizeBytes),
                if (transcoded != null) "server-transcodering tot ${StreamBitrateCap.megabytesLabel(limit)}" else null,
            )
            val groupRaw = source.optString("SourceGroup").trim()
            val categoryRaw = source.optString("SourceCategory").trim().lowercase()
            val filterGroup = categoryRaw.takeIf { it == "usenet" || it == "debrid" }
            val group = sourceGroupLabel(groupRaw) ?: filterGroup?.let { sourceGroupLabel(it) } ?: account.name
            val releaseName = path.takeIf { it.isNotBlank() && !it.contains("://") }
                ?.replace('\\', '/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            result += PlayableSource(
                id = "jellyfin-${account.id}-$sourceId",
                serverId = account.id,
                serverName = account.name,
                name = source.optString("Name").ifBlank { "Bron" },
                description = parts.joinToString(" · "),
                url = streamUrl,
                headers = headers,
                releaseName = releaseName,
                group = group,
                filterGroup = filterGroup,
                sizeBytes = sizeBytes,
                container = container,
                audioLanguages = audioLanguages,
            )
        }
        return result.distinctBy { it.id }
    }

    private fun videoStream(source: JSONObject): JSONObject? {
        val streams = source.optJSONArray("MediaStreams") ?: return null
        for (index in 0 until streams.length()) {
            val stream = streams.optJSONObject(index) ?: continue
            if (stream.optString("Type") == "Video") return stream
        }
        return null
    }

    private fun notePlaceholder(source: JSONObject) {
        if (placeholderNotes.size >= 3) return
        val name = source.optString("Name").trim()
        placeholderNotes += if (name.isEmpty()) {
            "Het antwoord bevat alleen een plaatshouder, geen stream."
        } else {
            "Het antwoord bevat alleen een plaatshouder: $name."
        }
    }

    companion object {
        const val SOURCE_BUDGET_MS: Long = 12_000L

        /** Een pad dat eindigt op een videobestand is het bestand zelf, geen route van de server. */
        fun looksLikeMediaFile(path: String): Boolean {
            val clean = path.substringBefore('?').substringBefore('#')
            val ext = clean.substringAfterLast('/', "").substringAfterLast('.', "").lowercase()
            return ext.isNotEmpty() && ext in MEDIA_FILE_EXTENSIONS
        }

        private fun parseJson(raw: String): JSONObject = try {
            JSONObject(raw)
        } catch (_: Exception) {
            throw ServerFailure("Onverwacht antwoord van de server.")
        }

        /**
         * Wat een server over zichzelf zegt op `/System/Info/Public`: zijn naam en of hij Trellis is.
         * Trellis herkennen we aan `TrellisVersion`; `ServerName` mag de gebruiker zelf aanpassen.
         * Een mislukte vraag is geen fout: dan blijft de gekozen soort staan.
         */
        suspend fun serverInfo(apiBase: String, http: OkHttpClient = ServerHttp.client): ServerInfo? {
            val endpoint = runCatching {
                apiBase.trimEnd('/').toHttpUrl().newBuilder().addPathSegments("System/Info/Public").build()
            }.getOrNull() ?: return null
            return try {
                val reply = ServerHttp.call(
                    Request.Builder().url(endpoint).get().build(),
                    http,
                    maxBytes = 1L * 1024 * 1024,
                )
                if (reply.code != 200) return null
                val json = parseJson(reply.body)
                val name = json.optString("ServerName").trim().takeIf { it.isNotEmpty() }
                val trellis = json.opt("TrellisVersion") is String
                ServerInfo(name, if (trellis) ServerKind.Trellis else null)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }

        /** Aanmelden met gebruikersnaam en wachtwoord; geeft het token en het gebruikers-id terug. */
        suspend fun login(
            apiBase: String,
            username: String,
            password: String,
            deviceId: String = ServerIdentity.deviceId(),
            http: OkHttpClient = ServerHttp.client,
        ): ServerSession {
            val normalized = ServerAddress.normalize(apiBase)
                ?: throw ServerFailure("Vul een geldig serveradres in.")
            val endpoint = normalized.toHttpUrl().newBuilder().addPathSegments("Users/AuthenticateByName").build()
            val payload = JSONObject().put("Username", username.trim()).put("Pw", password).toString()
            val request = Request.Builder()
                .url(endpoint)
                .header("X-Emby-Authorization", ServerIdentity.authorizationHeader(deviceId))
                .post(payload.toRequestBody(JSON_MEDIA))
                .build()
            val reply = ServerHttp.call(request, http, maxBytes = 1L * 1024 * 1024)
            if (reply.code == 401 || reply.code == 403) {
                throw ServerFailure("Aanmelden mislukt. Controleer serveradres en inloggegevens.", reply.code)
            }
            if (reply.code !in 200..299) throw ServerFailure("De server gaf foutcode ${reply.code}.", reply.code)
            val result = try {
                JSONObject(reply.body)
            } catch (_: Exception) {
                throw ServerFailure("Onverwacht antwoord van de server.")
            }
            val user = result.optJSONObject("User") ?: throw ServerFailure("Onverwacht antwoord van de server.")
            val userId = user.optString("Id").takeIf { it.isNotBlank() } ?: throw ServerFailure("Onverwacht antwoord van de server.")
            val token = result.optString("AccessToken").takeIf { it.isNotBlank() } ?: throw ServerFailure("Onverwacht antwoord van de server.")
            val userName = user.optString("Name").ifBlank { username.trim() }
            return ServerSession(normalized, userId, token, userName)
        }

        /** Bereikbaar én bruikbaar: `System/Info/Public`, en met een token ook `Users/Me`. */
        suspend fun ping(account: MediaServerAccount, http: OkHttpClient = ServerHttp.client): Boolean {
            val base = runCatching { account.apiBase.trimEnd('/').toHttpUrl() }.getOrNull() ?: return false
            return try {
                val publicUrl = base.newBuilder().addPathSegments("System/Info/Public").build()
                val publicReply = ServerHttp.call(
                    Request.Builder().url(publicUrl).get().build(),
                    http,
                    maxBytes = 1L * 1024 * 1024,
                )
                if (publicReply.code != 200) return false
                if (account.secret.isBlank()) return true
                val meUrl = base.newBuilder().addPathSegments("Users/Me").build()
                val auth = ServerIdentity.authorizationHeader(ServerIdentity.deviceId())
                val request = Request.Builder()
                    .url(meUrl)
                    .get()
                    .header("X-Emby-Authorization", auth)
                    .header("Authorization", auth)
                    .header("X-Emby-Token", account.secret)
                    .header("X-MediaBrowser-Token", account.secret)
                    .build()
                val meReply = ServerHttp.call(request, http, maxBytes = 1L * 1024 * 1024)
                if (meReply.code == 401 || meReply.code == 403) return false
                meReply.code < 500
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
        }
    }
}

/** Zet een Jellyfin-item om naar het gedeelde bibliotheekmodel, met beeld-URL's en token-kop. */
fun jellyfinLibraryItem(account: MediaServerAccount, json: JSONObject): LibraryItem? {
    val id = json.optString("Id").takeIf { it.isNotBlank() } ?: return null
    val type = json.optString("Type").takeIf { it.isNotBlank() } ?: return null
    val providerIds = json.optJSONObject("ProviderIds")
    val tmdbKey = providerIds?.keys()?.asSequence()?.firstOrNull { it.equals("tmdb", true) }
    val tmdbId = tmdbKey?.let { providerIds?.optString(it)?.toLongOrNull()?.takeIf { value -> value > 0 } }
    val imdbKey = providerIds?.keys()?.asSequence()?.firstOrNull { it.equals("imdb", true) }
    val imdbId = imdbKey?.let { providerIds?.optString(it)?.trim()?.takeIf { value -> value.startsWith("tt") && value.length >= 9 } }
    val headers = if (account.secret.isNotBlank()) mapOf("X-Emby-Token" to account.secret) else emptyMap()
    val base = account.apiBase
    fun firstText(arrayName: String, singleName: String): String? {
        val array = json.optJSONArray(arrayName)
        if (array != null) {
            for (i in 0 until array.length()) {
                val value = array.optString(i).trim()
                if (value.isNotEmpty()) return value
            }
        }
        return json.optString(singleName).trim().takeIf { it.isNotEmpty() }
    }
    val artist = firstText("Artists", "AlbumArtist")
    val genre = firstText("Genres", "Genre")
    fun image(backdrop: Boolean): String? = runCatching {
        base.trimEnd('/').toHttpUrl().newBuilder()
            .addPathSegment("Items").addPathSegment(id)
            .addPathSegment("Images").addPathSegment(if (backdrop) "Backdrop" else "Primary")
            .addQueryParameter("MaxWidth", if (backdrop) "1280" else "400")
            .addQueryParameter("Quality", "85")
            .build().toString()
    }.getOrNull()
    return LibraryItem(
        id = id,
        serverId = account.id,
        type = type,
        name = json.optString("Name").ifBlank { "Onbekende titel" },
        artist = artist,
        genre = genre,
        overview = json.optString("Overview").trim(),
        year = json.optInt("ProductionYear", 0).takeIf { it > 0 },
        season = json.optInt("ParentIndexNumber", -1).takeIf { it >= 0 },
        episode = json.optInt("IndexNumber", -1).takeIf { it >= 0 },
        seriesId = json.optString("SeriesId").takeIf { it.isNotBlank() },
        seriesName = json.optString("SeriesName").takeIf { it.isNotBlank() },
        rating = json.optDouble("CommunityRating", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
        tmdbId = tmdbId,
        imdbId = imdbId,
        imageUrl = image(false),
        backdropUrl = image(true),
        imageHeaders = headers,
    )
}
