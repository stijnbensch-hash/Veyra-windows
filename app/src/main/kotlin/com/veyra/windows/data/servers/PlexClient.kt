package com.veyra.windows.data.servers

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Plex als mediaserver, port van Apple's `PlexClient.swift` en Google TV's `PlexClient.kt`:
 * aanmelden via plex.tv (gebruikersnaam en wachtwoord), de server controleren, secties en titels lezen,
 * afleveringen ophalen, zoeken op IMDb-/TMDB-id of titel en directe bestandsbronnen maken.
 */
class PlexClient(
    private val serverUrl: String,
    private val token: String,
    private val deviceId: String = ServerIdentity.deviceId(),
    private val http: OkHttpClient = ServerHttp.client,
) {
    data class Section(val key: String, val title: String, val type: String?)

    data class Media(
        val resolution: String?,
        val videoCodec: String?,
        val container: String?,
        val partKey: String?,
        val size: Long?,
        val fileName: String? = null,
        val partId: Long? = null,
        val bitrateKbps: Long? = null,
    )

    data class Metadata(
        val ratingKey: String?,
        val type: String?,
        val title: String?,
        val summary: String?,
        val year: Int?,
        val index: Int?,
        val parentIndex: Int?,
        val parentRatingKey: String?,
        val grandparentRatingKey: String?,
        val grandparentTitle: String?,
        val rating: Double?,
        val genres: List<String>,
        val guids: List<String>,
        val media: List<Media>,
    )

    private val base: HttpUrl? = ServerAddress.normalize(serverUrl)?.toHttpUrlOrNull()

    private fun requireBase(): HttpUrl =
        base ?: throw ServerFailure("Het serveradres is ongeldig.")

    private fun buildUrl(path: String, query: Map<String, String> = emptyMap()): HttpUrl {
        val builder = requireBase().newBuilder()
        if (path.isNotBlank()) builder.addPathSegments(path.trim('/'))
        query.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        return builder.build()
    }

    private fun requestBuilder(url: HttpUrl, includeToken: Boolean = true): Request.Builder {
        val builder = Request.Builder().url(url)
        commonHeaders(deviceId).forEach { (key, value) -> builder.header(key, value) }
        if (includeToken && token.isNotBlank()) builder.header("X-Plex-Token", token)
        return builder
    }

    private suspend fun get(path: String, query: Map<String, String> = emptyMap()): String {
        val reply = ServerHttp.call(
            request = requestBuilder(buildUrl(path, query)).get().build(),
            http = http,
            maxBytes = 4L * 1024 * 1024,
            networkMessage = "Geen verbinding met Plex.",
        )
        return when (reply.code) {
            in 200..299 -> reply.body
            401, 403 -> throw ServerFailure("Dit Plex-account heeft geen toegang tot deze server.", reply.code)
            else -> throw ServerFailure("Plex gaf foutcode ${reply.code}.", reply.code)
        }
    }

    private fun parse(raw: String): JSONObject = try {
        JSONObject(raw)
    } catch (_: Exception) {
        throw ServerFailure("Onverwacht antwoord van Plex.")
    }

    /** Naam van de server; controleert tegelijk of het token toegang geeft. */
    suspend fun friendlyName(): String? {
        val json = parse(get(""))
        return json.optJSONObject("MediaContainer")?.optString("friendlyName")?.takeIf { it.isNotBlank() }
    }

    /** True wanneer dit adres als een Plex-server antwoordt (`/identity`). */
    suspend fun identity(): Boolean {
        val url = buildUrl("identity")
        val reply = ServerHttp.call(
            requestBuilder(url, includeToken = false).get().build(),
            http = http,
            maxBytes = 512L * 1024,
            networkMessage = "Geen verbinding met Plex.",
        )
        if (reply.code != 200) return false
        val machine = parse(reply.body).optJSONObject("MediaContainer")?.optString("machineIdentifier").orEmpty()
        return machine.isNotEmpty()
    }

    suspend fun sections(): List<Section> {
        val json = parse(get("library/sections"))
        val directory = json.optJSONObject("MediaContainer")?.objects("Directory") ?: emptyList()
        return directory.mapNotNull { obj ->
            val key = obj.optString("key").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Section(
                key = key,
                title = obj.optString("title").ifBlank { "Bibliotheek" },
                type = obj.optString("type").takeIf { it.isNotBlank() },
            )
        }
    }

    suspend fun libraryItems(
        sectionKey: String,
        plexType: Int,
        start: Int,
        size: Int,
        sort: String? = null,
    ): List<Metadata> {
        val query = linkedMapOf(
            "type" to plexType.toString(),
            "X-Plex-Container-Start" to start.toString(),
            "X-Plex-Container-Size" to size.toString(),
            "includeGuids" to "1",
        )
        sort?.takeIf { it.isNotBlank() }?.let { query["sort"] = it }
        val json = parse(get("library/sections/${sectionKey.trim('/')}/all", query))
        return metadataList(json.optJSONObject("MediaContainer")?.objects("Metadata") ?: JSONArray().let { emptyList() })
    }

    suspend fun metadata(ratingKey: String): Metadata? {
        val json = parse(get("library/metadata/${ratingKey.trim('/')}", mapOf("includeGuids" to "1")))
        return metadataList(json.optJSONObject("MediaContainer")?.objects("Metadata") ?: return null).firstOrNull()
    }

    suspend fun episodes(showKey: String): List<Metadata> {
        val json = parse(get("library/metadata/${showKey.trim('/')}/allLeaves"))
        return metadataList(json.optJSONObject("MediaContainer")?.objects("Metadata") ?: return emptyList())
    }

    suspend fun search(term: String, type: String): List<Metadata> {
        val json = parse(get("hubs/search", mapOf("query" to term, "limit" to "20", "includeGuids" to "1")))
        val hubs = json.optJSONObject("MediaContainer")?.objects("Hub") ?: return emptyList()
        return hubs.filter { it.optString("type") == type }
            .flatMap { metadataList(it.objects("Metadata")) }
    }

    /** Direct afspeelbaar adres van een bestandsdeel, met het token erin. Behandel als geheim. */
    fun streamUrl(partKey: String): String? {
        val root = base ?: return null
        val key = partKey.trim().takeIf { it.isNotEmpty() } ?: return null
        if (key.startsWith("http://", ignoreCase = true) || key.startsWith("https://", ignoreCase = true)) {
            return key.toHttpUrlOrNull()?.newBuilder()?.apply {
                if (token.isNotBlank()) {
                    removeAllQueryParameters("X-Plex-Token")
                    addQueryParameter("X-Plex-Token", token)
                }
                removeAllQueryParameters("download")
                addQueryParameter("download", "0")
            }?.build()?.toString()
        }
        return root.newBuilder()
            .addPathSegments(key.substringBefore('?').trimStart('/'))
            .apply {
                if (token.isNotBlank()) addQueryParameter("X-Plex-Token", token)
                addQueryParameter("download", "0")
            }
            .build().toString()
    }

    /** Beeld-URL van een Plex-item, met het token in de query zoals Apple's `PlexLibraryService`. */
    fun imageUrl(ratingKey: String, backdrop: Boolean = false): String? {
        val root = base ?: return null
        if (ratingKey.isBlank()) return null
        return root.newBuilder()
            .addPathSegments("library/metadata/${ratingKey.trim('/')}/${if (backdrop) "art" else "thumb"}")
            .apply { if (token.isNotBlank()) addQueryParameter("X-Plex-Token", token) }
            .build().toString()
    }

    /** De bronnen van één Plex-item, één per mediabestanden (Apple: `PlexSourceProvider`). */
    fun sources(meta: Metadata, account: MediaServerAccount, label: String? = null): List<PlayableSource> {
        val title = label ?: meta.title ?: account.name
        val limit = StreamBitrateCap.limitKbps
        return meta.media.mapIndexedNotNull { index, media ->
            val key = media.partKey ?: return@mapIndexedNotNull null
            val direct = streamUrl(key) ?: return@mapIndexedNotNull null
            // Boven het bitrateplafond vraagt Veyra de server om een transcodestroom; lukt dat
            // niet, dan blijft de directe bron staan (een trage start is beter dan geen beeld).
            var url = direct
            var transcoded = false
            val bitrate = media.bitrateKbps
            val ratingKey = meta.ratingKey
            if (bitrate != null && StreamBitrateCap.exceeds(bitrate, limit) && ratingKey != null) {
                StreamBitrateCap.plexUrl(
                    serverUrl = serverUrl,
                    token = token,
                    ratingKey = ratingKey,
                    mediaIndex = index,
                    maxVideoBitrateKbps = limit,
                    clientIdentifier = deviceId,
                )?.let { capped ->
                    url = capped
                    transcoded = true
                }
            }
            val parsed = url.toHttpUrlOrNull() ?: return@mapIndexedNotNull null
            if (!isAllowedSourceUrl(parsed)) return@mapIndexedNotNull null
            val resolution = media.resolution?.let { raw ->
                if (raw.toIntOrNull() != null) "${raw}p" else raw.uppercase(Locale.ROOT)
            }
            val parts = listOfNotNull(
                resolution,
                media.videoCodec?.uppercase(Locale.ROOT),
                media.container?.uppercase(Locale.ROOT),
                formatSizeBytes(media.size),
                if (transcoded) "server-transcodering tot ${StreamBitrateCap.megabytesLabel(limit)}" else null,
            )
            PlayableSource(
                id = "plex-${account.id}-${meta.ratingKey}-$index",
                serverId = account.id,
                serverName = account.name,
                name = "${account.name} · $title",
                description = parts.joinToString(" · "),
                url = url,
                releaseName = media.fileName,
                group = account.name,
                sizeBytes = media.size,
                container = media.container?.lowercase(Locale.ROOT),
            )
        }
    }

    private fun metadataList(objects: List<JSONObject>): List<Metadata> = objects.map { metadataOf(it) }

    private fun metadataOf(obj: JSONObject): Metadata {
        val guids = ArrayList<String>()
        obj.objects("Guid").forEach { guid -> guid.optString("id").takeIf { it.isNotEmpty() }?.let { guids += it } }
        obj.optString("guid").takeIf { it.isNotEmpty() }?.let { guids += it }
        val media = obj.objects("Media").map { item ->
            val part = item.objects("Part").firstOrNull()
            val fileName = part?.optString("file")?.takeIf { it.isNotBlank() && !it.contains("://") }
                ?.replace('\\', '/')?.substringAfterLast('/')
            Media(
                resolution = item.optString("videoResolution").takeIf { it.isNotEmpty() },
                videoCodec = item.optString("videoCodec").takeIf { it.isNotEmpty() },
                container = item.optString("container").takeIf { it.isNotEmpty() }
                    ?: part?.optString("container")?.takeIf { it.isNotEmpty() },
                partKey = part?.optString("key")?.takeIf { it.isNotEmpty() },
                size = part?.optLong("size", 0L)?.takeIf { it > 0L },
                fileName = fileName,
                partId = part?.optLong("id", 0L)?.takeIf { it > 0L },
                bitrateKbps = item.optLong("bitrate", 0L).takeIf { it > 0L },
            )
        }
        return Metadata(
            ratingKey = obj.optString("ratingKey").takeIf { it.isNotEmpty() },
            type = obj.optString("type").takeIf { it.isNotEmpty() },
            title = obj.optString("title").takeIf { it.isNotEmpty() },
            summary = obj.optString("summary").takeIf { it.isNotEmpty() },
            year = obj.optInt("year", -1).takeIf { it > 0 },
            index = if (obj.has("index")) obj.optInt("index") else null,
            parentIndex = if (obj.has("parentIndex")) obj.optInt("parentIndex") else null,
            parentRatingKey = obj.optString("parentRatingKey").takeIf { it.isNotEmpty() },
            grandparentRatingKey = obj.optString("grandparentRatingKey").takeIf { it.isNotEmpty() },
            grandparentTitle = obj.optString("grandparentTitle").takeIf { it.isNotEmpty() },
            rating = obj.optDouble("rating", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
            genres = obj.objects("Genre").mapNotNull { it.optString("tag").takeIf { tag -> tag.isNotBlank() } },
            guids = guids,
            media = media,
        )
    }

    /** Een server van het account, met het eerst bereikbare adres en het token waarmee Veyra erop mag. */
    data class ServerChoice(
        val id: String,
        val name: String,
        val url: String,
        val token: String,
    )

    /** Code die de gebruiker op plex.tv/link invoert (Apple: `PlexClient.PIN`). */
    data class Pin(val id: Int, val code: String)

    companion object {
        data class LoginResult(
            val userId: String,
            val username: String,
            val authToken: String,
            val serverName: String?,
        )

        fun commonHeaders(deviceId: String): Map<String, String> = mapOf(
            "Accept" to "application/json",
            "X-Plex-Client-Identifier" to deviceId,
            "X-Plex-Product" to "Veyra",
            "X-Plex-Version" to "0.2.0",
            "X-Plex-Device" to "Windows",
            "X-Plex-Device-Name" to "Veyra Windows",
            "X-Plex-Platform" to "Windows",
        )

        private fun timeoutClient(http: OkHttpClient, seconds: Long): OkHttpClient =
            http.newBuilder().callTimeout(seconds, TimeUnit.SECONDS).build()

        /**
         * Vraagt een korte code aan die de gebruiker op plex.tv/link invoert. Werkt ook met
         * tweestapsverificatie, Google- en Apple-aanmelding; Veyra ziet het wachtwoord nooit.
         * Port van Apple's `PlexClient.requestPIN`.
         */
        suspend fun requestPin(
            deviceId: String = ServerIdentity.deviceId(),
            http: OkHttpClient = ServerHttp.client,
        ): Pin {
            val endpoint = "https://plex.tv/api/v2/pins".toHttpUrlOrNull()
                ?: throw ServerFailure("Onverwacht antwoord van Plex.")
            val request = Request.Builder().url(endpoint).post(FormBody.Builder().build()).apply {
                commonHeaders(deviceId).forEach { (key, value) -> header(key, value) }
            }.build()
            val reply = ServerHttp.call(
                request,
                timeoutClient(http, 20),
                maxBytes = 1L * 1024 * 1024,
                networkMessage = "Geen verbinding met Plex.",
            )
            if (reply.code !in 200..201) throw ServerFailure("Plex gaf foutcode ${reply.code}.", reply.code)
            val payload = try {
                JSONObject(reply.body)
            } catch (_: Exception) {
                throw ServerFailure("Onverwacht antwoord van Plex.")
            }
            val id = payload.optInt("id", 0)
            val code = payload.optString("code").takeIf { it.isNotBlank() }
            if (id <= 0 || code == null) throw ServerFailure("Onverwacht antwoord van Plex.")
            return Pin(id, code)
        }

        /**
         * Geeft het token zodra de gebruiker de code op plex.tv/link goedkeurde; `null` zolang dat
         * niet is gebeurd. Een verlopen of onbekende code geeft een fout. Port van Apple's `checkPIN`.
         */
        suspend fun checkPin(
            pin: Pin,
            deviceId: String = ServerIdentity.deviceId(),
            http: OkHttpClient = ServerHttp.client,
        ): String? {
            val endpoint = "https://plex.tv/api/v2/pins/${pin.id}".toHttpUrlOrNull()
                ?: throw ServerFailure("Onverwacht antwoord van Plex.")
            val url = endpoint.newBuilder()
                .addQueryParameter("code", pin.code)
                .addQueryParameter("X-Plex-Client-Identifier", deviceId)
                .build()
            val request = Request.Builder().url(url).get().apply {
                commonHeaders(deviceId).forEach { (key, value) -> header(key, value) }
            }.build()
            val reply = ServerHttp.call(
                request,
                timeoutClient(http, 15),
                maxBytes = 1L * 1024 * 1024,
                networkMessage = "Geen verbinding met Plex.",
            )
            if (reply.code == 404) throw ServerFailure("De code is verlopen. Vraag een nieuwe aan.", 404)
            if (reply.code != 200) throw ServerFailure("Plex gaf foutcode ${reply.code}.", reply.code)
            val token = try {
                JSONObject(reply.body).optString("authToken").takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                throw ServerFailure("Onverwacht antwoord van Plex.")
            }
            return token
        }

        /** Naam en id van het account achter een token. Port van Apple's `PlexClient.account`. */
        suspend fun account(
            token: String,
            deviceId: String = ServerIdentity.deviceId(),
            http: OkHttpClient = ServerHttp.client,
        ): Pair<String, String> {
            val endpoint = "https://plex.tv/api/v2/user".toHttpUrlOrNull()
                ?: throw ServerFailure("Onverwacht antwoord van Plex.")
            val request = Request.Builder().url(endpoint).get().apply {
                commonHeaders(deviceId).forEach { (key, value) -> header(key, value) }
                header("X-Plex-Token", token)
            }.build()
            val reply = ServerHttp.call(
                request,
                timeoutClient(http, 15),
                maxBytes = 1L * 1024 * 1024,
                networkMessage = "Geen verbinding met Plex.",
            )
            if (reply.code != 200) throw ServerFailure("Plex gaf foutcode ${reply.code}.", reply.code)
            val payload = try {
                JSONObject(reply.body)
            } catch (_: Exception) {
                throw ServerFailure("Onverwacht antwoord van Plex.")
            }
            val id = if (payload.has("id") && !payload.isNull("id")) payload.optLong("id").takeIf { it > 0 }?.toString() else null
            val username = payload.optString("username").ifBlank { payload.optString("title") }.ifBlank { "Plex" }
            return (id ?: "plex") to username
        }

        /**
         * De servers die dit account mag gebruiken, elk met het eerst bereikbare adres: eerst lokaal,
         * dan extern, en pas als laatste de relay van Plex (traag en beperkt). Port van Apple's `servers`.
         */
        suspend fun servers(
            userToken: String,
            deviceId: String = ServerIdentity.deviceId(),
            http: OkHttpClient = ServerHttp.client,
        ): List<ServerChoice> {
            val endpoint = "https://clients.plex.tv/api/v2/resources?includeHttps=1&includeRelay=1&includeIPv6=0"
                .toHttpUrlOrNull() ?: throw ServerFailure("Onverwacht antwoord van Plex.")
            val request = Request.Builder().url(endpoint).get().apply {
                commonHeaders(deviceId).forEach { (key, value) -> header(key, value) }
                header("X-Plex-Token", userToken)
            }.build()
            val reply = ServerHttp.call(
                request,
                timeoutClient(http, 20),
                maxBytes = 2L * 1024 * 1024,
                networkMessage = "Geen verbinding met Plex.",
            )
            if (reply.code != 200) throw ServerFailure("Plex gaf foutcode ${reply.code}.", reply.code)
            val resources = try {
                JSONArray(reply.body)
            } catch (_: Exception) {
                throw ServerFailure("Onverwacht antwoord van Plex.")
            }
            data class Candidate(
                val id: String,
                val name: String,
                val token: String,
                val connections: List<PlexLinkRule.Connection>,
            )
            val candidates = (0 until resources.length()).mapNotNull { index ->
                val resource = resources.optJSONObject(index) ?: return@mapNotNull null
                if (!resource.optString("provides").contains("server")) return@mapNotNull null
                val id = resource.optString("clientIdentifier").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val name = resource.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val connectionsJson = resource.optJSONArray("connections") ?: return@mapNotNull null
                val connections = (0 until connectionsJson.length()).mapNotNull { connectionIndex ->
                    val connection = connectionsJson.optJSONObject(connectionIndex) ?: return@mapNotNull null
                    val uri = connection.optString("uri").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    PlexLinkRule.Connection(
                        uri = uri,
                        local = connection.optBoolean("local", false),
                        relay = connection.optBoolean("relay", false),
                    )
                }
                val token = resource.optString("accessToken").takeIf { it.isNotBlank() } ?: userToken
                Candidate(id, name, token, connections)
            }
            val pingHttp = timeoutClient(http, 4)
            return coroutineScope {
                candidates.map { candidate ->
                    async {
                        val reachable = PlexLinkRule.ordered(candidate.connections).firstOrNull { connection ->
                            try {
                                PlexClient(connection.uri, "", deviceId, pingHttp).identity()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                false
                            }
                        }
                        reachable?.let {
                            ServerChoice(candidate.id, candidate.name, it.uri, candidate.token)
                        }
                    }
                }.awaitAll().filterNotNull()
                    .sortedBy { it.name.lowercase(Locale.ROOT) }
            }
        }

        /**
         * Meldt aan bij plex.tv met gebruikersnaam en wachtwoord (Apple: `PlexClient.authenticate`) en
         * controleert daarna of het adres een Plex-server is. Tweestapsverificatie wordt niet ondersteund.
         */
        suspend fun signIn(
            serverUrl: String,
            username: String,
            password: String,
            deviceId: String = ServerIdentity.deviceId(),
            http: OkHttpClient = ServerHttp.client,
        ): LoginResult {
            val normalized = ServerAddress.normalize(serverUrl) ?: throw ServerFailure("Vul een geldig serveradres in.")
            val endpoint = "https://plex.tv/api/v2/users/signin".toHttpUrlOrNull()
                ?: throw ServerFailure("Onverwacht antwoord van Plex.")
            val form = FormBody.Builder()
                .add("login", username.trim())
                .add("password", password)
                .build()
            val request = Request.Builder().url(endpoint).post(form).apply {
                commonHeaders(deviceId).forEach { (key, value) -> header(key, value) }
            }.build()
            val reply = ServerHttp.call(request, http, maxBytes = 1L * 1024 * 1024, networkMessage = "Geen verbinding met Plex.")
            if (reply.code !in 200..201) {
                if (reply.code == 401 || reply.code == 403) {
                    val text = reply.body.lowercase(Locale.ROOT)
                    if (text.contains("verification") || text.contains("1029")) {
                        throw ServerFailure("Dit Plex-account gebruikt tweestapsverificatie. Dat wordt nog niet ondersteund; zet het tijdelijk uit om te koppelen.", reply.code)
                    }
                    throw ServerFailure("Onjuiste Plex-gebruikersnaam of wachtwoord.", reply.code)
                }
                throw ServerFailure("Plex gaf foutcode ${reply.code}.", reply.code)
            }
            val payload = try {
                JSONObject(reply.body)
            } catch (_: Exception) {
                throw ServerFailure("Onverwacht antwoord van Plex.")
            }
            val token = payload.optString("authToken").takeIf { it.isNotBlank() }
                ?: throw ServerFailure("Onverwacht antwoord van Plex.")
            val payloadName = payload.optString("username").ifBlank { username.trim() }
            val payloadId = if (payload.has("id")) payload.optLong("id").takeIf { it > 0 }?.toString() else null
            val userId = payloadId ?: payloadName
            val client = PlexClient(normalized, token, deviceId, http)
            if (!client.identity()) {
                throw ServerFailure("Dit adres lijkt geen Plex-server (verwacht bv. http://192.168.1.10:32400).")
            }
            val name = runCatching { client.friendlyName() }.getOrNull()
            return LoginResult(userId, payloadName, token, name)
        }

        /** Bereikbaar én bruikbaar: `/identity` en, met een token, de servernaam (`/`). */
        suspend fun ping(account: MediaServerAccount, http: OkHttpClient = ServerHttp.client): Boolean {
            val client = PlexClient(account.url, account.secret, ServerIdentity.deviceId(), http)
            return try {
                if (!client.identity()) return false
                if (account.secret.isBlank()) return true
                try {
                    client.friendlyName()
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: ServerFailure) {
                    // Alleen een weigering van het token betekent "niet bruikbaar"; een 404 op de root niet.
                    error.status != 401 && error.status != 403
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
        }
    }
}

/** Vergelijkt de externe id's van Plex met het IMDb- of TMDB-id dat Veyra kent (Apple: `PlexGuidMatcher`). */
object PlexGuid {
    fun matches(guid: String, imdb: String?, tmdb: Long?): Boolean {
        val value = guid.lowercase(Locale.ROOT)
        if (!imdb.isNullOrBlank() && matchesId(value, imdb.trim().lowercase(Locale.ROOT), listOf("imdb"))) return true
        if (tmdb != null && tmdb > 0 && matchesId(value, tmdb.toString(), listOf("tmdb", "themoviedb"))) return true
        return false
    }

    private fun matchesId(guid: String, id: String, schemes: List<String>): Boolean {
        for (scheme in schemes) {
            val start = guid.indexOf("$scheme://")
            if (start < 0) continue
            val rest = guid.substring(start + scheme.length + 3)
            val candidate = rest.takeWhile { it != '?' && it != '&' && it != '#' && it != '/' }
            if (candidate == id) return true
        }
        return false
    }

    fun normalized(text: String): String = text.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    fun tmdbIdFrom(guids: List<String>): Long? {
        for (guid in guids) {
            val lower = guid.lowercase(Locale.ROOT)
            if (lower.startsWith("tmdb://")) {
                lower.removePrefix("tmdb://").takeWhile { it.isDigit() }.toLongOrNull()?.takeIf { it > 0 }?.let { return it }
            }
            if (lower.startsWith("com.plexapp.agents.themoviedb://")) {
                lower.substringAfter("://").takeWhile { it.isDigit() }.toLongOrNull()?.takeIf { it > 0 }?.let { return it }
            }
        }
        return null
    }

    fun imdbIdFrom(guids: List<String>): String? {
        for (guid in guids) {
            val lower = guid.lowercase(Locale.ROOT)
            if (lower.startsWith("imdb://")) {
                val value = lower.removePrefix("imdb://").takeWhile { it != '?' && it != '&' && it != '#' && it != '/' }
                if (value.startsWith("tt") && value.length >= 9) return value
            }
            val start = lower.indexOf("agents.imdb://")
            if (start >= 0) {
                val value = lower.substring(start + "agents.imdb://".length).takeWhile { it != '?' && it != '&' && it != '#' && it != '/' }
                if (value.startsWith("tt") && value.length >= 9) return value
            }
        }
        return null
    }
}

/** Geeft een JSON-object of een JSON-array met objecten als lijst terug; Plex gebruikt soms één object. */
internal fun JSONObject.objects(key: String): List<JSONObject> {
    optJSONArray(key)?.let { array ->
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }
    optJSONObject(key)?.let { return listOf(it) }
    return emptyList()
}
