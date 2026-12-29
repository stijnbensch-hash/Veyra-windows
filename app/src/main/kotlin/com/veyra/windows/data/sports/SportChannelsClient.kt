package com.veyra.windows.data.sports

import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.data.iptv.IptvProvider
import com.veyra.windows.data.iptv.IptvSourceType
import com.veyra.windows.data.iptv.M3uParser
import com.veyra.windows.data.iptv.XtreamAddress
import com.veyra.windows.data.iptv.XtreamApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Antwoord van de zenderserver (`GET {portal}/sports/channels`) — port van Apple's
 * `SportChannelsClient` (`Shared/Core/IPTV/SportChannelsClient.swift`). De zenderserver van de
 * aanbieder kent de volledige, aangevulde gids, meet hoe snel elke stream start en rangschikt de
 * kandidaten op zekerheid, beeldkwaliteit, gemeten starttijd en terugkijk-ondersteuning. Kent een
 * portaal de route niet (404/405/501 of geen JSON), dan valt de app terug op
 * [SportChannelMatcher] op de bewaarde gids.
 */

/** De zenders die de zenderserver afwees en waarom (alleen aantallen, geen kanaal-id's). */
data class SportChannelsRemoteExcluded(
    val timeshift: Int = 0,
    val archived: Int = 0,
    val wrongDate: Int = 0,
    val anotherSport: Int = 0,
)

/** Eén zender die volgens de zenderserver deze wedstrijd uitzendt. */
data class SportChannelsRemoteMatch(
    val channelId: String,
    val streamId: String,
    val channelName: String,
    val logo: String? = null,
    val group: String? = null,
    val programmeTitle: String? = null,
    val programmeSubTitle: String? = null,
    val start: Long? = null,
    val end: Long? = null,
    val confidence: String = "competition",
    val score: Int = 0,
    val live: Boolean = false,
    val quality: Int = 0,
    val qualityLabel: String? = null,
    val latencyMs: Int? = null,
    val catchUp: Boolean = false,
)

data class SportChannelsRemoteResponse(
    val source: String? = null,
    val generatedAt: Long? = null,
    val start: Long? = null,
    val end: Long? = null,
    val matches: List<SportChannelsRemoteMatch> = emptyList(),
    val excluded: SportChannelsRemoteExcluded = SportChannelsRemoteExcluded(),
)

/**
 * De wedstrijd zoals hij naar `{portal}/sports/channels` gaat. Los van netwerk, zodat dezelfde
 * query-parameters te toetsen zijn zonder server.
 */
data class SportChannelsRequest(
    val teams: List<String>,
    val start: Long,
    val end: Long? = null,
    val title: String? = null,
    val competition: String? = null,
    val broadcast: String? = null,
    val abbreviations: List<String?> = emptyList(),
) {
    fun url(portalBase: String): String? {
        val base = portalBase.trim().toHttpUrlOrNull() ?: return null
        val builder = base.newBuilder()
            .addPathSegment("sports")
            .addPathSegment("channels")
        val names = teams.map { it.trim() }.filter { it.isNotEmpty() }
        if (names.size >= 2) {
            builder.addQueryParameter("home", names[0])
            builder.addQueryParameter("away", names[1])
        }
        // De zenderserver gebruikt `teams` als home/away ontbreken (bij een titel zonder echte
        // thuis/uit-scheiding); de losse ploegen blijven zo bruikbaar.
        if (names.isNotEmpty()) builder.addQueryParameter("teams", names.joinToString(","))
        title?.trim()?.takeIf { it.isNotEmpty() }?.let { builder.addQueryParameter("title", it) }
        builder.addQueryParameter("start", SportChannelsDates.iso(start))
        end?.takeIf { it > start }?.let { builder.addQueryParameter("end", SportChannelsDates.iso(it)) }
        competition?.trim()?.takeIf { it.isNotEmpty() }?.let { builder.addQueryParameter("competition", it) }
        broadcast?.trim()?.takeIf { it.isNotEmpty() }?.let { builder.addQueryParameter("broadcast", it) }
        val codes = abbreviations.map { it?.trim().orEmpty() }
        if (codes.any { it.isNotEmpty() }) builder.addQueryParameter("abbreviations", codes.joinToString(","))
        return builder.build().toString()
    }
}

/** Datums in het antwoord van de zenderserver: Go schrijft RFC 3339 met een willekeurig aantal fractiecijfers. */
object SportChannelsDates {
    fun parse(raw: String?): Long? {
        if (raw == null) return null
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val text = normalizeFraction(trimmed)
        return runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }
            .recoverCatching { Instant.parse(text).toEpochMilli() }
            .getOrNull()
    }

    private fun normalizeFraction(text: String): String {
        val dot = text.indexOf('.')
        if (dot < 0) return text
        var end = dot + 1
        while (end < text.length && text[end].isDigit()) end++
        val digits = text.substring(dot + 1, end)
        if (digits.isEmpty()) return text
        val millis = digits.take(3).padEnd(3, '0')
        return text.substring(0, dot) + "." + millis + text.substring(end)
    }

    /** RFC 3339 in UTC, zoals de zenderserver het leest (`time.RFC3339`). */
    fun iso(epochMs: Long): String =
        DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(epochMs).truncatedTo(ChronoUnit.SECONDS))
}

/**
 * Leest de JSON van `{portal}/sports/channels` (Apple: `SportChannelsDate.decode`). Geeft `null`
 * als het antwoord geen JSON-object is — dan is het portaal vermoedelijk geen zenderserver.
 */
fun parseSportChannelsResponse(text: String): SportChannelsRemoteResponse? {
    val root = runCatching { JSONObject(text.trim().trimStart('\uFEFF')) }.getOrNull() ?: return null
    val matches = mutableListOf<SportChannelsRemoteMatch>()
    val array = root.optJSONArray("matches")
    if (array != null) {
        for (index in 0 until array.length()) {
            val row = array.optJSONObject(index) ?: continue
            val start = parseSportDateField(row, "start")
            val end = parseSportDateField(row, "end")
            matches += SportChannelsRemoteMatch(
                channelId = row.stringOrEmpty("channelID"),
                streamId = row.stringOrEmpty("streamID"),
                channelName = row.stringOrEmpty("channelName"),
                logo = row.stringOrNull("logo"),
                group = row.stringOrNull("group"),
                programmeTitle = row.stringOrNull("programmeTitle"),
                programmeSubTitle = row.stringOrNull("programmeSubTitle"),
                start = start,
                end = end,
                confidence = row.stringOrNull("confidence") ?: "competition",
                score = row.optInt("score", 0),
                live = row.optBoolean("live", false),
                quality = row.optInt("quality", 0),
                qualityLabel = row.stringOrNull("qualityLabel"),
                latencyMs = row.optLong("latencyMs", 0L).takeIf { it in 1..Int.MAX_VALUE }?.toInt(),
                catchUp = row.optBoolean("catchUp", false),
            )
        }
    }
    val excludedObject = root.optJSONObject("excluded")
    val excluded = if (excludedObject != null) {
        SportChannelsRemoteExcluded(
            timeshift = excludedObject.optInt("timeshift", 0),
            archived = excludedObject.optInt("archive", 0),
            wrongDate = excludedObject.optInt("wrongDate", 0),
            anotherSport = excludedObject.optInt("anotherSport", 0),
        )
    } else {
        SportChannelsRemoteExcluded()
    }
    return SportChannelsRemoteResponse(
        source = root.stringOrNull("source"),
        generatedAt = parseSportDateField(root, "generatedAt"),
        start = parseSportDateField(root, "start"),
        end = parseSportDateField(root, "end"),
        matches = matches,
        excluded = excluded,
    )
}

private fun JSONObject.stringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return opt(key)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
}

private fun JSONObject.stringOrEmpty(key: String): String = stringOrNull(key).orEmpty()

private fun parseSportDateField(row: JSONObject, key: String): Long? {
    if (!row.has(key) || row.isNull(key)) return null
    return SportChannelsDates.parse(row.opt(key)?.toString())
}

/**
 * Client en cache voor `{portal}/sports/channels` (Apple: `SportChannelsClient`). Een antwoord
 * blijft één minuut bewaard voor dezelfde wedstrijd; een portaal dat de route niet kent
 * (404/405/501 of geen JSON) wordt een kwartier niet opnieuw gevraagd.
 */
object SportChannelsClient {
    const val UNSUPPORTED_LIFETIME_MS: Long = 15 * 60 * 1000L
    const val RESPONSE_LIFETIME_MS: Long = 60 * 1000L
    const val REQUEST_TIMEOUT_MS: Long = 7_000L

    private val lock = Any()
    private val unsupportedUntil = HashMap<String, Long>()
    private val responses = HashMap<String, Pair<Long, SportChannelsRemoteResponse>>()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .writeTimeout(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(REQUEST_TIMEOUT_MS * 2, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    /** Wist bewaarde antwoorden en "kent de route niet"-merken (voor tests en bij gewijzigde providers). */
    fun resetCaches() {
        synchronized(lock) {
            unsupportedUntil.clear()
            responses.clear()
        }
    }

    /**
     * Het portaal waaronder de zenderlijst, de gids én `sports/channels` staan. Bij Xtream is dat
     * het serveradres zonder `player_api.php`; bij een M3U-adres dat op `get.php` eindigt (of een
     * van de andere portalbestanden) hetzelfde pad ervoor. Een gewone M3U-lijst heeft geen portaal.
     */
    fun portalBase(provider: IptvProvider): String? = when (provider.kind) {
        IptvSourceType.Xtream -> XtreamAddress.parse(provider.serverUrl)?.toString()?.trimEnd('/')
        IptvSourceType.M3u -> {
            val url = provider.playlistUrl.trim().toHttpUrlOrNull() ?: return null
            val last = url.pathSegments.lastOrNull()?.lowercase(Locale.ROOT) ?: return null
            if (last !in PORTAL_FILES) return null
            url.removeLastSegment()?.toString()?.trimEnd('/')
        }
    }

    private fun HttpUrl.removeLastSegment(): HttpUrl? {
        if (pathSize <= 0) return null
        return newBuilder()
            .removePathSegment(pathSize - 1)
            .query(null)
            .fragment(null)
            .build()
    }

    suspend fun response(
        provider: IptvProvider,
        request: SportChannelsRequest,
        now: Long = System.currentTimeMillis(),
    ): SportChannelsRemoteResponse? {
        val baseKey = portalBase(provider) ?: return null
        val url = request.url(baseKey) ?: return null
        synchronized(lock) {
            val blocked = (unsupportedUntil[baseKey] ?: 0L) > now
            if (!blocked) {
                val hit = responses[url]
                if (hit != null && now - hit.first < RESPONSE_LIFETIME_MS) return hit.second
            }
            if (blocked) return null
        }
        val decoded = fetch(url, now) ?: return null
        if (decoded is FetchResult.Unsupported) {
            synchronized(lock) {
                unsupportedUntil[baseKey] = now + UNSUPPORTED_LIFETIME_MS
                if (unsupportedUntil.size > 64) unsupportedUntil.values.removeAll { it <= now }
            }
            return null
        }
        val answer = (decoded as FetchResult.Ok).response
        synchronized(lock) {
            responses[url] = now to answer
            if (responses.size > 120) responses.values.removeAll { now - it.first >= RESPONSE_LIFETIME_MS }
        }
        return answer
    }

    private sealed interface FetchResult {
        data class Ok(val response: SportChannelsRemoteResponse) : FetchResult
        data object Unsupported : FetchResult
    }

    private suspend fun fetch(url: String, now: Long): FetchResult? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            .header("User-Agent", XtreamApi.USER_AGENT)
            .get()
            .build()
        try {
            client.newCall(request).execute().use { answer ->
                when (answer.code) {
                    200 -> {
                        val text = answer.body?.string() ?: ""
                        val decoded = parseSportChannelsResponse(text)
                        if (decoded != null) FetchResult.Ok(decoded) else FetchResult.Unsupported
                    }
                    404, 405, 501 -> FetchResult.Unsupported
                    // 5xx of 503 "nog aan het opbouwen": tijdelijk, val terug op de bewaarde gids
                    // zonder het portaal voor langere tijd af te schrijven.
                    else -> null
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    /**
     * De zenderserver van de aanbieders. Portaal providers worden één voor één gevraagd tot een
     * server treffers geeft die aan eigen gidszenders te koppelen zijn; geeft een server eerlijk
     * nul treffers, dan onthouden we dat en blijven we bij de volgende kijken. `null` betekent dat
     * geen enkele server antwoordde (of geen antwoord bruikbaar was): dan matcht de app lokaal.
     */
    suspend fun search(
        providers: List<IptvProvider>,
        channels: List<IptvChannel>,
        request: SportChannelsRequest,
        now: Long = System.currentTimeMillis(),
    ): SportChannelSearchResult? {
        var emptyAnswer: SportChannelSearchResult? = null
        for (provider in providers) {
            if (!provider.enabled) continue
            val own = channels.filter { it.providerId == provider.id }
            if (own.isEmpty()) continue
            if (portalBase(provider) == null) continue
            val answer = response(provider, request, now) ?: continue
            val found = SportChannelsRemoteMapper.search(answer, own)
            // De server noemde wel zenders, maar geen daarvan staat zichtbaar in de app (bijvoorbeeld
            // omdat de zender-ID's van het portaal niet met de eigen gidszenders samenvallen): dan
            // liever de lokale matcher op de bewaarde gids proberen dan "geen zender" zeggen.
            if (answer.matches.isNotEmpty() && found.matches.isEmpty()) continue
            if (found.matches.isNotEmpty()) return found
            if (emptyAnswer == null) emptyAnswer = found
        }
        return emptyAnswer
    }

    private val PORTAL_FILES = setOf("get.php", "player_api.php", "xmltv.php", "portal.php")
}

/**
 * Zet het antwoord van de zenderserver om naar de modellen van de app (Apple:
 * `SportChannelsRemoteMapper`). Alleen zenders die de gebruiker zichtbaar heeft (`channels`) doen
 * mee, en de volgorde van de server (beste eerst) blijft staan.
 */
object SportChannelsRemoteMapper {
    fun search(
        response: SportChannelsRemoteResponse,
        channels: List<IptvChannel>,
    ): SportChannelSearchResult {
        val byStream = HashMap<String, IptvChannel>()
        val byTvg = HashMap<String, IptvChannel>()
        val byName = HashMap<String, IptvChannel>()
        for (channel in channels) {
            val stream = streamIdOf(channel)
            if (!stream.isNullOrEmpty()) byStream.putIfAbsent(stream, channel)
            val tvg = channel.tvgId?.trim().orEmpty()
            if (tvg.isNotEmpty()) byTvg.putIfAbsent(tvg, channel)
            val name = SportChannelMatcher.normalize(channel.name)
            if (name.isNotEmpty()) byName.putIfAbsent(name, channel)
        }
        val matches = mutableListOf<SportChannelMatch>()
        val seen = HashSet<String>()
        for (item in response.matches) {
            val stream = item.streamId.trim()
            val tvg = item.channelId.trim()
            val local = byStream[stream]
                ?: tvg.takeIf { it.isNotEmpty() }?.let { byTvg[it] }
                ?: byName[SportChannelMatcher.normalize(item.channelName)]
                ?: continue
            if (!seen.add(local.id)) continue
            val start = item.start ?: continue
            val end = item.end ?: (start + 2 * 60 * 60 * 1000L)
            val title = item.programmeTitle?.trim().orEmpty()
            val subtitle = item.programmeSubTitle?.trim().orEmpty()
            val logo = local.logoUrl ?: item.logo?.trim()?.takeIf { M3uParser.isHttp(it) }
            val channel = if (logo != null && local.logoUrl == null) local.copy(logoUrl = logo) else local
            val programme = if (title.isNotEmpty()) {
                IptvProgramme(
                    channelId = local.id,
                    title = title,
                    subtitle = subtitle,
                    start = start,
                    end = end,
                )
            } else {
                null
            }
            val quality = item.qualityLabel?.trim().orEmpty()
            matches += SportChannelMatch(
                id = "server|${local.id}|${item.streamId}|$title",
                channel = channel,
                programme = programme,
                programmeTitle = title,
                start = start,
                end = end,
                score = item.score,
                confidence = confidence(item.confidence),
                qualityLabel = quality.ifEmpty { null },
                latencyMs = item.latencyMs?.takeIf { it > 0 },
                supportsCatchUp = item.catchUp,
            )
        }
        return SportChannelSearchResult(
            matches = matches,
            excludedTimeshift = response.excluded.timeshift,
            excludedArchive = response.excluded.archived,
            excludedWrongDate = response.excluded.wrongDate,
            excludedAnotherSport = response.excluded.anotherSport,
        )
    }

    /** Dezelfde namen en zekerheid als in [SportChannelMatch] en [SportChannelMatcher]. */
    fun confidence(raw: String): SportChannelConfidence =
        when (raw.trim().lowercase(Locale.ROOT)) {
            "pinned" -> SportChannelConfidence.Pinned
            "named" -> SportChannelConfidence.Named
            "broadcaster" -> SportChannelConfidence.Broadcaster
            else -> SportChannelConfidence.Competition
        }

    /**
     * Het zendernummer zoals de provider het kent, om een antwoord van de zenderserver
     * (`/sports/channels`, dat stream-ID's gebruikt) aan de eigen gidszender te koppelen: bij
     * Xtream uit het kanaal-id (`xt-<provider>-<stream>-` en Apple's `xtream-live-`), anders het
     * laatste paddeel van het stroomadres zonder extensie (`/live/user/pass/12345.ts`).
     */
    fun streamIdOf(channel: IptvChannel): String? {
        val prefix = "xt-${channel.providerId}-"
        if (channel.sourceType == IptvSourceType.Xtream && channel.id.startsWith(prefix)) {
            val id = channel.id.removePrefix(prefix).trim()
            if (id.isNotEmpty()) return id
        }
        for (legacy in listOf("xtream-live-")) {
            if (channel.id.startsWith(legacy)) {
                val id = channel.id.removePrefix(legacy).trim()
                if (id.isNotEmpty()) return id
            }
        }
        val last = channel.streamUrl.trim().toHttpUrlOrNull()
            ?.pathSegments
            ?.lastOrNull { it.isNotBlank() }
            ?.trim()
            ?: return null
        val stem = if ('.' in last) last.substringBeforeLast('.') else last
        return stem.ifEmpty { null }
    }
}
