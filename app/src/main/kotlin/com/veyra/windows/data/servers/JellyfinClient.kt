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
    suspend fun sources(
        itemId: String,
        titleHint: String? = null,
        year: Int? = null,
        itemDisplayTitle: String? = null,
        itemOverview: String? = null,
    ): List<PlayableSource> {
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
            known = mergeSources(known, parseSources(itemId, reply.body, titleHint, itemDisplayTitle, itemOverview))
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

    private data class HubVersion(
        val name: String? = null,
        val description: String? = null,
        val filename: String? = null,
        val resolution: String? = null,
        val quality: String? = null,
        val encode: String? = null,
        val indexer: String? = null,
        val addon: String? = null,
        val service: String? = null,
        val visualTags: List<String> = emptyList(),
        val audioTags: List<String> = emptyList(),
        val audioChannels: List<String> = emptyList(),
        val languages: List<String> = emptyList(),
    )

    private data class MediaStreamInfo(
        val type: String?,
        val codec: String?,
        val profile: String?,
        val language: String?,
        val displayTitle: String?,
        val width: Int?,
        val height: Int?,
        val videoRange: String?,
        val videoRangeType: String?,
    )

    private data class StreamDetails(
        var resolution: String? = null,
        var videoCodec: String? = null,
        var quality: String? = null,
        val dynamicRange: MutableList<String> = ArrayList(),
        val audio: MutableList<String> = ArrayList(),
        var languages: List<String> = emptyList(),
        val lines: MutableList<String> = ArrayList(),
    ) {
        fun metadata(name: String, description: String): SourceMetadata {
            val parsed = ReleaseNameParser.parse(name, description)
            return SourceMetadata(
                resolution = resolution ?: parsed.resolution,
                videoCodec = videoCodec ?: parsed.videoCodec,
                dynamicRange = if (dynamicRange.isEmpty()) parsed.dynamicRange else dynamicRange.toList(),
                quality = quality ?: parsed.quality,
                size = parsed.size,
                bitrate = parsed.bitrate,
                languages = if (languages.isEmpty()) parsed.languages else languages,
                audio = if (audio.isEmpty()) parsed.audio else audio.toList(),
                releaseName = parsed.releaseName,
                providerName = parsed.providerName,
            )
        }
    }

    internal fun parseSources(
        itemId: String,
        raw: String,
        titleHint: String?,
        itemDisplayTitle: String?,
        itemOverview: String?,
    ): List<PlayableSource> {
        val json = parseObject(raw)
        val array = json.optJSONArray("MediaSources") ?: return emptyList()
        val result = ArrayList<PlayableSource>()
        for (index in 0 until array.length()) {
            val source = array.optJSONObject(index) ?: continue
            // Een regel als "nog geen bron" of "bronnen komen bij het starten" is geen stream.
            if (looseString(source, "Type").equals("Placeholder", ignoreCase = true)) {
                notePlaceholder(source)
                continue
            }
            if (source.has("SupportsDirectPlay") && !looseBool(source, "SupportsDirectPlay", true)) continue
            val sourceId = looseString(source, "Id")?.takeIf { it.isNotBlank() } ?: "$itemId-$index"
            val path = looseString(source, "Path").orEmpty()
            val isRemote = looseBool(source, "IsRemote", false)
            val resolved = path.toHttpUrlOrNull()
                ?: (if (isRemote && !looksLikeMediaFile(path)) resolveServerRelative(base, path) else null)
                ?: url(listOf("Videos", itemId, "stream"), mapOf("Static" to "true", "MediaSourceId" to sourceId))
            if (!isAllowedSourceUrl(resolved)) {
                insecureSkipped++
                continue
            }

            // Boven het bitrateplafond en kan de server transcoderen, dan lezen we de HLS-stroom
            // met dat plafond. Een bron buiten de server (hub of externe URL) blijft direct.
            val limit = StreamBitrateCap.limitKbps
            val bitrate = looseLong(source, "Bitrate") ?: 0L
            val pathIsRemoteUrl = path.trim().lowercase().startsWith("http")
            val canTranscode = looseBool(source, "SupportsTranscoding", true) &&
                !isRemote &&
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

            // Port van Apple's `JellyfinSourceProvider.resolvedSources`: naam, beschrijving,
            // metadata en klaar-status precies zoals de formatter en `ReleaseNameParser` ze lezen.
            val hub = parseHub(source)
            val hubName = hub?.name?.trim()?.takeIf { it.isNotEmpty() }
            val sourceName = hubName ?: looseString(source, "Name")?.trim()?.takeIf { it.isNotEmpty() }
            val itemTitle = itemDisplayTitle?.trim()?.takeIf { it.isNotEmpty() }
                ?: titleHint?.trim()?.takeIf { it.isNotEmpty() }
                ?: "Bron"
            val displayName = sourceName ?: "${account.name} · $itemTitle"
            val shownName = if (sourceName != null && sourceName.length <= 5) {
                "${originLabel(source, hub) ?: account.name} · $sourceName"
            } else {
                displayName
            }

            val baseDescription = sourceDescription(source, itemOverview)
            val details = streamDetails(source, hub)
            if (transcoded != null) {
                details.lines += "server-transcodering tot ${limit / 1_000} Mbps"
            }
            val serverDescription = readableDescription(hub?.description)
                ?: readableDescription(looseString(source, "SourceDescription"))
            val serverFilename = readableName(hub?.filename)
                ?: readableName(looseString(source, "SourceFilename"))
            val lines = ArrayList<String>()
            if (!serverDescription.isNullOrEmpty()) {
                lines += serverDescription
                if (!serverFilename.isNullOrEmpty() && !serverDescription.contains(serverFilename)) {
                    lines += "▸ $serverFilename"
                }
                lines += details.lines.filter { !it.startsWith("▸") }
            } else {
                baseDescription?.let { lines += it }
                lines += details.lines
            }
            val description = lines.joinToString("\n")

            val container = looseString(source, "Container")?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            val sizeBytes = looseLong(source, "Size")?.takeIf { it > 0L }
            val groupRaw = looseString(source, "SourceGroup")?.trim().orEmpty()
            val categoryRaw = looseString(source, "SourceCategory")?.trim()?.lowercase().orEmpty()
            val filterGroup = categoryRaw.takeIf { it == "usenet" || it == "debrid" }
            val group = sourceGroupLabel(groupRaw)
                ?: filterGroup?.let { sourceGroupLabel(it) }
                ?: originLabel(source, hub)
                ?: account.name
            val releaseName = path.takeIf { it.isNotBlank() && !it.contains("://") }
                ?.replace('\\', '/')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            val ready = normalizedReadyService(looseString(source, "CachedBy"))
                ?: normalizedReadyService(hub?.service)
            result += PlayableSource(
                id = "jellyfin-${account.id}-$sourceId",
                serverId = account.id,
                serverName = account.name,
                name = shownName,
                description = description,
                url = streamUrl,
                headers = headers,
                releaseName = releaseName,
                group = group,
                filterGroup = filterGroup,
                sizeBytes = sizeBytes,
                container = container,
                audioLanguages = details.languages,
                metadata = details.metadata(
                    name = com.veyra.windows.data.sources.SourceFormatterContext.withoutLibraryMark(displayName),
                    description = description,
                ),
                readyService = ready,
            )
        }
        return result.distinctBy { it.id }
    }

    /** Het `aiostreams`-object van een mediabron (port van Apple's `JellyfinAIOStreamsVersion`). */
    private fun parseHub(source: JSONObject): HubVersion? {
        val hub = source.optJSONObject("aiostreams") ?: return null
        fun text(key: String): String? = looseString(hub, key)
        fun strings(key: String): List<String> {
            val array = hub.optJSONArray(key)
            if (array != null) {
                val list = ArrayList<String>()
                for (i in 0 until array.length()) {
                    val value = array.opt(i) as? String ?: continue
                    if (value.isNotEmpty()) list += value
                }
                if (list.isNotEmpty()) return list
            }
            val one = looseString(hub, key)
            return if (!one.isNullOrEmpty()) listOf(one) else emptyList()
        }
        return HubVersion(
            name = text("name"),
            description = text("description"),
            filename = text("filename"),
            resolution = text("resolution"),
            quality = text("quality"),
            encode = text("encode"),
            indexer = text("indexer"),
            addon = text("addon"),
            service = text("service"),
            visualTags = strings("visualTags"),
            audioTags = strings("audioTags"),
            audioChannels = strings("audioChannels"),
            languages = strings("languages"),
        )
    }

    /** De regel(s) van de server zelf: container, maat, bitrate, of anders de omschrijving van het item. */
    private fun sourceDescription(source: JSONObject, itemOverview: String?): String? {
        val parts = ArrayList<String>()
        looseString(source, "Container")?.trim()?.takeIf { it.isNotEmpty() }?.let { parts += it.uppercase() }
        looseLong(source, "Size")?.takeIf { it > 0 }?.let { size ->
            formatSizeBytes(size)?.let { parts += it }
        }
        looseLong(source, "Bitrate")?.takeIf { it > 0 }?.let { bitrate ->
            parts += String.format(java.util.Locale.US, "%.1f Mbps", bitrate / 1_000_000.0)
        }
        if (parts.isNotEmpty()) return parts.joinToString(" · ")
        return itemOverview?.takeIf { it.isNotEmpty() }
    }

    private fun parseMediaStreams(source: JSONObject): List<MediaStreamInfo> {
        val array = source.optJSONArray("MediaStreams") ?: return emptyList()
        val list = ArrayList<MediaStreamInfo>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            list += MediaStreamInfo(
                type = looseString(obj, "Type"),
                codec = looseString(obj, "Codec"),
                profile = looseString(obj, "Profile"),
                language = looseString(obj, "Language"),
                displayTitle = looseString(obj, "DisplayTitle"),
                width = looseInt(obj, "Width"),
                height = looseInt(obj, "Height"),
                videoRange = looseString(obj, "VideoRange"),
                videoRangeType = looseString(obj, "VideoRangeType"),
            )
        }
        return list
    }

    private fun streamDetails(source: JSONObject, hub: HubVersion?): StreamDetails {
        val details = StreamDetails()
        val streams = parseMediaStreams(source)

        val video = streams.firstOrNull { it.type == "Video" }
        if (video != null) {
            val width = video.width ?: 0
            val height = video.height ?: 0
            details.resolution = when {
                width >= 3000 || height >= 2000 -> "4K"
                width >= 1800 || height >= 1000 -> "1080P"
                width >= 1200 || height >= 700 -> "720P"
                width > 0 || height > 0 -> "480P"
                else -> null
            }
            details.videoCodec = when (video.codec?.lowercase()) {
                "hevc", "h265" -> "HEVC"
                "h264", "avc" -> "AVC"
                "av1" -> "AV1"
                null -> null
                else -> video.codec!!.uppercase(java.util.Locale.ROOT)
            }
            val range = (video.videoRangeType ?: "").uppercase(java.util.Locale.ROOT)
            if (range.contains("DOVI")) details.dynamicRange += "DV"
            if (range.contains("HDR10PLUS")) details.dynamicRange += "HDR10+"
            else if (range.contains("HDR10")) details.dynamicRange += "HDR10"
            else if (range.contains("HLG")) details.dynamicRange += "HLG"
            else if ((video.videoRange ?: "").uppercase(java.util.Locale.ROOT) == "HDR" && details.dynamicRange.isEmpty()) {
                details.dynamicRange += "HDR"
            }
        }

        val audioTerms = ArrayList<String>()
        val audioLanguages = ArrayList<String>()
        for (audio in streams.filter { it.type == "Audio" }) {
            val label = ((audio.profile ?: "") + " " + (audio.displayTitle ?: "")).uppercase(java.util.Locale.ROOT)
            when (audio.codec?.lowercase()) {
                "truehd" -> audioTerms += "TRUEHD"
                "eac3" -> audioTerms += "EAC3"
                "ac3" -> audioTerms += "AC3"
                "aac" -> audioTerms += "AAC"
                "dts" -> audioTerms += when {
                    label.contains("DTS-HD MA") -> "DTS-HD MA"
                    label.contains("DTS-HD") -> "DTS-HD"
                    else -> "DTS"
                }
                null -> {}
                else -> audioTerms += audio.codec!!.uppercase(java.util.Locale.ROOT)
            }
            if (label.contains("ATMOS")) audioTerms += "ATMOS"
            languageName(audio.language)?.let { name -> if (name !in audioLanguages) audioLanguages += name }
        }
        details.audio += audioTerms.distinct()
        details.languages = audioLanguages.distinct()

        // De hub kent deze release uit zijn eigen parser en stuurt de kenmerken als velden mee.
        if (hub != null) applyHub(hub, details)

        val subtitleLanguages = ArrayList<String>()
        for (subtitle in streams.filter { it.type == "Subtitle" }) {
            languageName(subtitle.language)?.let { name -> if (name !in subtitleLanguages) subtitleLanguages += name }
        }
        if (details.languages.isNotEmpty()) {
            details.lines += "⚑ " + details.languages.joinToString(" · ")
        }
        if (subtitleLanguages.isNotEmpty()) {
            details.lines += "💬 " + subtitleLanguages.joinToString(", ")
        }
        val path = looseString(source, "Path")
        if (path != null) {
            val last = removingPercentEncoding(path.substringAfterLast('/'))
            val readable = readableName(last)
            if (readable != null && readable.codePointCount(0, readable.length) > 12 &&
                readable.contains(".") && readable.any { it.isLetter() }
            ) {
                details.lines += "▸ $readable"
            }
        }
        return details
    }

    private fun applyHub(hub: HubVersion, details: StreamDetails) {
        hubResolution(hub.resolution)?.let { details.resolution = it }
        hub.quality?.trim()?.takeIf { it.isNotEmpty() }?.let { details.quality = it }
        hubVideoCodec(hub.encode)?.let { details.videoCodec = it }
        for (tag in hub.visualTags) {
            val range = hubDynamicRange(tag) ?: continue
            if (range in details.dynamicRange) continue
            details.dynamicRange += range
        }
        val dvIndex = details.dynamicRange.indexOf("DV")
        if (dvIndex > 0) {
            details.dynamicRange.removeAt(dvIndex)
            details.dynamicRange.add(0, "DV")
        }
        for (tag in hub.audioTags) {
            val term = hubAudioTerm(tag) ?: continue
            if (term in details.audio) continue
            details.audio += term
        }
        for (channels in hub.audioChannels) {
            val trimmed = channels.trim().uppercase(java.util.Locale.ROOT)
            if (!isChannelLayout(trimmed) || trimmed in details.audio) continue
            details.audio += trimmed
        }
        val hubLanguages = ArrayList<String>()
        for (raw in hub.languages) {
            val name = languageName(raw) ?: continue
            if (name !in hubLanguages && hubLanguages.size < 6) hubLanguages += name
        }
        if (hubLanguages.isNotEmpty()) details.languages = hubLanguages
    }

    private fun hubResolution(raw: String?): String? {
        val value = raw?.trim()?.lowercase().orEmpty()
        if (value.isEmpty()) return null
        if (value.contains("2160") || value.contains("4k") || value.contains("uhd")) return "4K"
        if (value.contains("1080")) return "1080P"
        if (value.contains("720")) return "720P"
        if (value.contains("576") || value.contains("480") || value.contains("360")) return "480P"
        return null
    }

    private fun hubVideoCodec(raw: String?): String? {
        val value = raw?.uppercase().orEmpty()
        if (value.isEmpty()) return null
        if (value.contains("265") || value.contains("HEVC")) return "HEVC"
        if (value.contains("264") || value.contains("AVC")) return "AVC"
        if (value.contains("AV1")) return "AV1"
        if (value.contains("VP9")) return "VP9"
        return null
    }

    private fun hubDynamicRange(raw: String): String? = when (raw.trim().uppercase()) {
        "DV", "DOVI", "DOLBY VISION" -> "DV"
        "HDR10+", "HDR10PLUS" -> "HDR10+"
        "HDR10" -> "HDR10"
        "HLG" -> "HLG"
        "HDR" -> "HDR"
        else -> null
    }

    private fun hubAudioTerm(raw: String): String? = when (raw.trim().uppercase()) {
        "ATMOS" -> "ATMOS"
        "TRUEHD", "TRUE-HD" -> "TRUEHD"
        "DTS-HD MA", "DTS HD MA", "DTS-HD-MA" -> "DTS-HD MA"
        "DTS-HD", "DTS HD" -> "DTS-HD"
        "DTS" -> "DTS"
        "DD+", "DD PLUS", "EAC3", "E-AC3", "DDP" -> "EAC3"
        "AC3", "AC-3", "DD" -> "AC3"
        "AAC" -> "AAC"
        "FLAC" -> "FLAC"
        "OPUS" -> "OPUS"
        else -> null
    }

    private fun isChannelLayout(value: String): Boolean {
        val parts = value.split(".")
        if (parts.size != 2) return false
        if (parts.any { part -> part.isEmpty() || !part.all { it.isDigit() } }) return false
        return value.length <= 4
    }

    private fun languageName(code: String?): String? {
        val clean = code?.trim()?.lowercase().orEmpty()
        if (clean.isEmpty() || clean == "und") return null
        val locale = java.util.Locale.forLanguageTag(clean)
        val localized = locale.getDisplayLanguage(java.util.Locale.getDefault())
        val value = localized.takeIf { it.isNotBlank() && !it.equals(clean, ignoreCase = true) } ?: clean.uppercase()
        return value.replaceFirstChar { it.uppercase() }
    }

    private fun originLabel(source: JSONObject, hub: HubVersion?): String? {
        val label = looseString(source, "SourceGroup")?.trim()
        if (!label.isNullOrEmpty()) return label
        for (candidate in listOf(hub?.indexer, hub?.addon)) {
            val trimmed = candidate?.trim().orEmpty()
            if (trimmed.isNotEmpty() && trimmed.length <= 64) return trimmed
        }
        return null
    }

    private fun normalizedReadyService(raw: String?): String? {
        val key = raw?.trim()?.lowercase().orEmpty()
        if (key.isEmpty() || key.length > 32) return null
        return key.takeIf { value -> value.all { it.isLetterOrDigit() || it == '-' } }
    }

    private fun readableName(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val dot = text.lastIndexOf('.')
        val ext = if (dot > 0 && dot < text.length - 1) text.substring(dot + 1) else ""
        val base = if (ext.isEmpty() || ext.length > 5) text else text.substring(0, dot)
        if (!looksOpaque(base)) return text
        var padded = base.replace('-', '+').replace('_', '/')
        while (padded.length % 4 != 0) padded += "="
        val decoded = runCatching {
            java.util.Base64.getDecoder().decode(padded).toString(Charsets.UTF_8)
        }.getOrNull()
        if (decoded != null && decoded.contains("/")) {
            val queryless = decoded.substringBefore('?')
            val file = queryless.substringAfterLast('/')
            val fileBase = file.substringBeforeLast('.', file)
            if (file.length > 3 && file.any { it.isLetter() } && !looksOpaque(fileBase)) return file
        }
        return null
    }

    private fun readableDescription(raw: String?): String? {
        val description = raw ?: return null
        val lines = ArrayList<String>()
        for (line in description.lines()) {
            val trimmed = SourceProviderHint.removingPeerCounts(line.trim())
            if (trimmed.isEmpty()) continue
            val hasMarker = trimmed.startsWith("▸")
            val body = if (hasMarker) trimmed.drop(1).trim() else trimmed
            // Een boodschap van de bronleverancier is geen eigenschap van de bron.
            if (SourceProviderHint.isInstruction(body)) continue
            val readable = readableName(body) ?: continue
            val output = if (hasMarker) "▸ $readable" else readable
            if (output !in lines) lines += output
        }
        return if (lines.isEmpty()) null else lines.joinToString("\n")
    }

    /** Een lange reeks zonder spaties die alleen uit base64-tekens bestaat en cijfers én letters bevat. */
    private fun looksOpaque(value: String): Boolean {
        if (value.length < 24 || value.contains(' ')) return false
        val allowed = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/=_-"
        if (!value.all { it in allowed }) return false
        return value.any { it.isDigit() } && value.any { it.isLetter() }
    }

    private fun removingPercentEncoding(value: String): String {
        val safe = value.replace("+", "%2B")
        return runCatching { java.net.URLDecoder.decode(safe, Charsets.UTF_8) }.getOrDefault(value)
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

        /** Tekst die ook een getal mag zijn (Apple: `veyraText`). */
        internal fun looseString(obj: JSONObject, key: String): String? {
            if (!obj.has(key) || obj.isNull(key)) return null
            return when (val value = obj.opt(key)) {
                is String -> value
                is Number -> value.toString()
                else -> null
            }
        }

        /** Geheel getal dat ook als kommagetal of tekst mag komen (Apple: `veyraInt64`). */
        internal fun looseLong(obj: JSONObject, key: String): Long? {
            if (!obj.has(key) || obj.isNull(key)) return null
            return when (val value = obj.opt(key)) {
                is Int -> value.toLong()
                is Long -> value
                is Number -> value.toDouble().takeIf { it.isFinite() }?.let { kotlin.math.round(it).toLong() }
                is String -> {
                    val text = value.trim()
                    text.toLongOrNull() ?: text.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { kotlin.math.round(it).toLong() }
                }
                else -> null
            }
        }

        internal fun looseInt(obj: JSONObject, key: String): Int? =
            looseLong(obj, key)?.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())?.toInt()

        internal fun looseBool(obj: JSONObject, key: String, fallback: Boolean): Boolean {
            if (!obj.has(key) || obj.isNull(key)) return fallback
            return when (val value = obj.opt(key)) {
                is Boolean -> value
                is Number -> value.toDouble() != 0.0
                is String -> when (value.trim().lowercase()) {
                    "true", "1", "yes", "ja" -> true
                    "false", "0", "no", "nee" -> false
                    else -> fallback
                }
                else -> fallback
            }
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
