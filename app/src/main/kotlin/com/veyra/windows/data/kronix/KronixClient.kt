package com.veyra.windows.data.kronix

import com.veyra.windows.data.AppInfo
import com.veyra.windows.data.personal.WatchEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Het ruwe antwoord op een inzending met metingen (status, lichaam en eventuele `Retry-After`). */
data class KronixHealthReply(
    val status: Int,
    val body: String = "",
    val retryAfterSeconds: Long? = null,
)

/** Waar de tokens van deze koppeling bewaard worden (Apple: `KronixKeychain`, Google TV: `KronixTokenStorage`). */
interface KronixTokenStorage {
    fun read(): KronixTokens?
    fun save(tokens: KronixTokens)
    fun clear()
}

/** Het netwerkdeel zoals de koppeling het gebruikt; in tests een eenvoudige namaak zonder netwerk. */
interface KronixApi {
    val isConfigured: Boolean
    val isAuthenticated: Boolean
    fun signOut()

    suspend fun deviceCode(): KronixDeviceCode

    /** Wacht tot de kijker de code goedkeurt; `null` zolang hij nog niet is goedgekeurd. */
    suspend fun pollDeviceToken(code: KronixDeviceCode): KronixTokens?

    /** Stuurt gebeurtenissen (hoogstens 500). Eén ongeldige regel weigert de hele reeks. */
    suspend fun pushEvents(events: List<WatchEvent>): KronixPushResult

    /** Een tussenstand ("pauze"): beweegt alleen de plek om te hervatten en voegt niets toe aan de geschiedenis. */
    suspend fun scrobblePause(contentID: String, title: String, percent: Double)

    /** Haalt een titel uit de geschiedenis ("niet gezien"); `"*"` wist de hele geschiedenis van het profiel. */
    suspend fun removeFromHistory(contentID: String, at: Long)

    /** Stuurt wijzigingen in de bibliotheek in porties van 500. */
    suspend fun pushLibrary(changes: List<KronixLibraryChange>)

    /** Alle rijen van één soort (`favorite`, `rating`, `watchlist`, `progress`...), zonder gewiste. */
    suspend fun libraryRows(kind: String): List<KronixLibraryRow>

    /**
     * Alle rijen van één soort, ook de gewiste (tombstones met `deleted=true`). Een opzegging
     * (podcastabonnement) is alleen zo te zien: de gewone lijst laat tombstones weg.
     */
    suspend fun libraryRowsIncludingDeleted(kind: String): List<KronixLibraryRow> = libraryRows(kind)

    /** De geschiedenis van Kronix, nieuwste pagina eerst; `next` is de cursor voor de volgende pagina. */
    suspend fun history(before: String? = null, limit: Int = 500): Pair<List<KronixHistoryItem>, String?>

    /**
     * Welke films en series bekeken zijn, welke series begonnen zijn en hoeveel afleveringen daarvan
     * nog open staan. Mag ontbreken op een namaak-API; de standaard is dan "niets bekend".
     */
    suspend fun watchedKeys(): KronixWatchedKeys = KronixWatchedKeys()

    /** De rails van de Kronix-startpagina (verder kijken en volgende aflevering). Mag ontbreken op een namaak-API. */
    suspend fun homeRails(): KronixHomeRails? = null

    /** De agenda van Kronix tussen twee datums ("yyyy-MM-dd"), voor "Binnenkort". Mag ontbreken op een namaak-API. */
    suspend fun calendar(from: String, to: String): List<KronixCalendarRow> = emptyList()

    /** Alle voortgangsregels (waar je gestopt bent), nieuwste eerst, hoogstens [maxRows]. */
    suspend fun progress(maxRows: Int = 200): List<KronixProgressRow>

    /** De live feed: wat er na `after` veranderde. `after == null` vraagt de huidige kop zonder wijzigingen. */
    suspend fun changes(after: Long?, limit: Int = 200, wait: Int = 0): KronixChangePage

    /**
     * Stuurt metingen (appgezondheid, live-tv, afspelen en zoeken) als ruwe JSON naar [path] onder het adres van Kronix. Geeft het
     * ruwe antwoord terug zodat de aanroeper 401/422/429 zelf kan afhandelen; `null` betekent: geen account. [method] is `DELETE`
     * bij het afmelden van dit toestel.
     */
    suspend fun pushMetrics(path: String, body: String, platform: String, method: String = "POST"): KronixHealthReply? = null

    /** De gedeelde muziekvideowachtrij van dit profiel (Apple: `KronixClient.musicVideoQueue`). */
    suspend fun musicVideoQueue(): Pair<Int, JSONObject?>? = null

    /** Schrijft de wachtrij. 409 betekent: een ander toestel was eerder en zijn stand staat in de body. */
    suspend fun saveMusicVideoQueue(body: JSONObject): Pair<Int, JSONObject?>? = null
}

/**
 * Het netwerkdeel van de Kronix-koppeling (Apple: `KronixClient`, Google TV: `KronixClient`).
 *
 * Eén client: tokens vernieuwen gebeurt nooit twee keer tegelijk (de refresh-token draait bij elk
 * gebruik, een tweede gelijktijdige vernieuwing zou de koppeling breken). Alleen de gescopeerde
 * `/v1/dev`-API en de OAuth-eindpunten; geen wachtwoord, geen adres of inloggegeven van een bron
 * gaat ooit naar Kronix.
 */
class KronixClient(
    private val storage: KronixTokenStorage,
    private val device: KronixDevice,
    private val baseURL: String = KronixConfiguration.baseURL,
    private val clientID: String = KronixConfiguration.clientID,
    private val transport: OkHttpClient = defaultHttp(),
    private val clock: () -> Long = System::currentTimeMillis,
) : KronixApi, KronixSocialApi {
    override val isConfigured: Boolean get() = clientID.isNotEmpty()
    override val isAuthenticated: Boolean get() = storage.read() != null

    private val refreshLock = Mutex()

    /** De enige beeldhost die een muziekvideoregel mag dragen (zelfde regel als de server). */
    private val CLIP_ARTWORK = Regex("^https://[a-z0-9][a-z0-9.-]*\\.(mzstatic|ytimg)\\.com/[A-Za-z0-9._/-]{1,300}$")
    private val timeoutClients = HashMap<Long, OkHttpClient>()

    private data class Reply(val status: Int, val text: String)

    private fun requireConfigured() {
        if (!isConfigured) throw KronixException("Kronix is niet ingesteld in deze bouw van Veyra.")
    }

    override fun signOut() = storage.clear()

    // MARK: - Koppelen

    override suspend fun deviceCode(): KronixDeviceCode {
        requireConfigured()
        val body = JSONObject().put("client_id", clientID).put("scope", KronixConfiguration.scopes)
        val reply = send("/v1/oauth/device/code", "POST", body, bearer = null, timeoutSeconds = 20)
        check(reply)
        val answer = JSONObject(reply.text)
        return KronixDeviceCode(
            deviceCode = answer.getString("device_code"),
            userCode = answer.getString("user_code"),
            verificationUri = answer.getString("verification_uri"),
            expiresIn = answer.optInt("expires_in", 600),
            interval = maxOf(1, answer.optInt("interval", 5)),
            verificationUriComplete = answer.optString("verification_uri_complete").takeIf { it.isNotBlank() },
        )
    }

    /**
     * Eén controle of de code al goedgekeurd is. `null` zolang Kronix nog wacht (428); een 429 betekent
     * langzamer proberen en gooit; een verlopen of geweigerde code gooit een [KronixException].
     */
    override suspend fun pollDeviceToken(code: KronixDeviceCode): KronixTokens? {
        requireConfigured()
        val body = JSONObject().put("client_id", clientID).put("device_code", code.deviceCode)
        val reply = send("/v1/oauth/device/token", "POST", body, bearer = null, timeoutSeconds = 20)
        when (reply.status) {
            200 -> Unit
            428 -> return null
            429 -> throw KronixException("Kronix vraagt om even te wachten. Probeer het zo opnieuw.", status = 429)
            410 -> throw KronixException("De koppelcode is verlopen. Vraag een nieuwe aan.", status = 410)
            401, 403 -> throw KronixException("Kronix heeft de toegang geweigerd. Koppel opnieuw.", status = reply.status, denied = true)
            else -> {
                check(reply)
                throw KronixException("Kronix gaf een onverwacht antwoord bij het koppelen.")
            }
        }
        val answer = JSONObject(reply.text)
        var tokens = KronixTokens(
            accessToken = answer.getString("access_token"),
            refreshToken = answer.getString("refresh_token"),
            expiresAt = clock() + answer.optLong("expires_in", 3600) * 1000L,
            profileID = null,
            profileName = null,
        )
        val me = send("/v1/dev/me", "GET", null, bearer = tokens.accessToken, timeoutSeconds = 20)
        check(me)
        val profiles = JSONObject(me.text).optJSONArray("profiles")
        val first = profiles?.optJSONObject(0)
            ?: throw KronixException("Kronix gaf een onverwacht antwoord.")
        tokens = tokens.copy(
            profileID = first.getString("id"),
            profileName = first.optString("name", ""),
        )
        return tokens
    }

    // MARK: - Gegevens

    override suspend fun pushEvents(events: List<WatchEvent>): KronixPushResult {
        if (events.isEmpty()) return KronixPushResult(0, 0)
        val profile = profileIDOrThrow()
        val array = org.json.JSONArray()
        for (event in events) array.put(payload(event))
        val reply = postText("/v1/dev/profiles/$profile/events", JSONObject().put("events", array))
        val answer = JSONObject(reply)
        return KronixPushResult(answer.optInt("accepted", 0), answer.optInt("duplicates", 0))
    }

    override suspend fun scrobblePause(contentID: String, title: String, percent: Double) {
        val profile = profileIDOrThrow()
        postText(
            "/v1/dev/profiles/$profile/scrobble",
            JSONObject()
                .put("action", "pause")
                .put("contentID", contentID)
                .put("title", title.take(200))
                .put("percent", percent.coerceIn(0.0, 100.0))
                .put("deviceID", device.id()),
        )
    }

    override suspend fun removeFromHistory(contentID: String, at: Long) {
        val profile = profileIDOrThrow()
        postText(
            "/v1/dev/profiles/$profile/removals",
            JSONObject().put("contentID", contentID).put("removedAt", KronixDates.format(at)),
        )
    }

    override suspend fun libraryRows(kind: String): List<KronixLibraryRow> = fetchLibraryRows(kind, includingDeleted = false)

    override suspend fun libraryRowsIncludingDeleted(kind: String): List<KronixLibraryRow> = fetchLibraryRows(kind, includingDeleted = true)

    private suspend fun fetchLibraryRows(kind: String, includingDeleted: Boolean): List<KronixLibraryRow> {
        val profile = profileIDOrThrow()
        val rows = ArrayList<KronixLibraryRow>()
        var after: String? = null
        var pages = 0
        do {
            var path = "/v1/dev/profiles/$profile/library?kind=$kind&limit=500"
            if (includingDeleted) path += "&includeDeleted=true"
            after?.let { path += "&after=${kronixQueryValue(it)}" }
            val answer = JSONObject(getText(path))
            val items = answer.optJSONArray("items") ?: org.json.JSONArray()
            // Een lege bladzijde betekent het einde; de server hoeft dan geen lege `next` meer te sturen.
            if (items.length() == 0) break
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                KronixParsers.libraryRow(kind, item, clock(), includingDeleted)?.let { rows += it }
            }
            val next = answer.optString("next", "").ifEmpty { null }
            // Dezelfde cursor nog eens terug is geen voortgang maar een lus; liever stoppen dan eeuwig vragen.
            if (next == after) break
            after = next
            if (++pages > MAX_PAGES) break
        } while (after != null && rows.size < 5_000)
        return rows
    }

    override suspend fun watchedKeys(): KronixWatchedKeys {
        val profile = profileIDOrThrow()
        val answer = JSONObject(getText("/v1/dev/profiles/$profile/watched-keys"))
        return parseKronixWatchedKeys(answer)
    }

    override suspend fun pushLibrary(changes: List<KronixLibraryChange>) {
        if (changes.isEmpty()) return
        val profile = profileIDOrThrow()
        var index = 0
        while (index < changes.size) {
            val chunk = changes.subList(index, minOf(index + 500, changes.size))
            index += chunk.size
            val items = org.json.JSONArray()
            for (change in chunk) {
                // Kronix bewaart favorieten en de kijklijst met alleen de titel; een posteradres in de
                // waarde wordt door de server geweigerd (422, "looks like an address"). De lokale wachtrij
                // mag het adres wel dragen om de kaart te tonen; op de draad gaan alleen titel en cijfer mee.
                val value = JSONObject()
                if (!change.deleted) {
                    // De waarde van de rij die Kronix het laatst gaf blijft staan (lijstnaam, volgorde,
                    // soort, lijstsleutel, positie); alleen wat dit toestel wijzigde gaat eroverheen.
                    change.valueJSON?.let { raw ->
                        runCatching { JSONObject(raw) }.getOrNull()?.let { source ->
                            val keys = source.keys()
                            while (keys.hasNext()) {
                                val key = keys.next()
                                // Een posteradres hoort niet op de draad (422 van de server).
                                if (key == "poster") continue
                                val entry = source.get(key)
                                if (entry is String && (entry.startsWith("http://") || entry.startsWith("https://"))) {
                                    // Twee adressen mogen wel, en alleen deze: het openbare feedadres van een
                                    // podcastabonnement (podcastfeed) en de hoes van een muziekvideoregel
                                    // (listEntry/collectionEntry, alleen de beeldhost van de catalogus).
                                    val allowed = (change.kind == "podcastfeed" && key == "url") ||
                                        ((change.kind == "listEntry" || change.kind == "collectionEntry") &&
                                            key == "artwork" && CLIP_ARTWORK.matches(entry))
                                    if (!allowed) continue
                                }
                                value.put(key, entry)
                            }
                        }
                    }
                    if (change.title.isNotEmpty()) value.put("title", change.title.take(200))
                    if (change.kind == "rating" && change.score != null) value.put("score", change.score)
                }
                items.put(
                    JSONObject()
                        .put("kind", change.kind)
                        .put("key", change.itemKey ?: change.contentID)
                        .put("contentID", change.contentID)
                        .put("value", value)
                        .put("updatedAt", KronixDates.format(change.updatedAt))
                        .put("deleted", change.deleted)
                        .put("deviceID", device.id()),
                )
            }
            postText("/v1/dev/profiles/$profile/library", JSONObject().put("items", items))
        }
    }

    override suspend fun history(before: String?, limit: Int): Pair<List<KronixHistoryItem>, String?> {
        val profile = profileIDOrThrow()
        var path = "/v1/dev/profiles/$profile/history?limit=$limit&art=0"
        before?.let { path += "&before=${kronixQueryValue(it)}" }
        val answer = JSONObject(getText(path))
        val items = answer.optJSONArray("items") ?: org.json.JSONArray()
        val result = ArrayList<KronixHistoryItem>(items.length())
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            KronixParsers.historyItem(item)?.let { result += it }
        }
        return result to answer.optString("next", "").ifEmpty { null }
    }

    override suspend fun homeRails(): KronixHomeRails {
        val profile = profileIDOrThrow()
        val answer = JSONObject(getText("/v1/dev/profiles/$profile/home"))
        return KronixParsers.homeRails(answer)
    }

    override suspend fun calendar(from: String, to: String): List<KronixCalendarRow> {
        val profile = profileIDOrThrow()
        val path = "/v1/dev/profiles/$profile/calendar?from=${kronixQueryValue(from)}&to=${kronixQueryValue(to)}"
        return KronixParsers.calendar(JSONObject(getText(path)))
    }

    override suspend fun musicVideoQueue(): Pair<Int, JSONObject?>? {
        val profile = profileIDOrThrow()
        val reply = authorizedQueue("/v1/dev/profiles/$profile/musicvideo-queue", "GET", null)
        return reply.status to runCatching { JSONObject(reply.text) }.getOrNull()
    }

    override suspend fun saveMusicVideoQueue(body: JSONObject): Pair<Int, JSONObject?>? {
        val profile = profileIDOrThrow()
        val reply = authorizedQueue("/v1/dev/profiles/$profile/musicvideo-queue", "PUT", body)
        return reply.status to runCatching { JSONObject(reply.text) }.getOrNull()
    }

    /** Als [authorized], maar 409 (een ander toestel schreef eerder) is een antwoord en geen fout. */
    private suspend fun authorizedQueue(path: String, method: String, body: JSONObject?): Reply {
        var current = validTokens()
        var reply = send(path, method, body, current.accessToken, 20)
        if (reply.status == 401) {
            current = refresh(force = true, staleAccess = current.accessToken)
            reply = send(path, method, body, current.accessToken, 20)
        }
        if (reply.status != 200 && reply.status != 409) check(reply)
        return reply
    }

    override suspend fun progress(maxRows: Int): List<KronixProgressRow> {
        val profile = profileIDOrThrow()
        val rows = ArrayList<KronixProgressRow>()
        var after: String? = null
        var pages = 0
        do {
            var path = "/v1/dev/profiles/$profile/library?kind=progress&limit=200"
            after?.let { path += "&after=${kronixQueryValue(it)}" }
            val answer = JSONObject(getText(path))
            val items = answer.optJSONArray("items") ?: org.json.JSONArray()
            if (items.length() == 0) break
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                KronixParsers.progressRow(item)?.let { rows += it }
            }
            val next = answer.optString("next", "").ifEmpty { null }
            if (next == after) break
            after = next
            if (++pages > MAX_PAGES) break
        } while (after != null && rows.size < maxRows)
        return rows
    }

    override suspend fun changes(after: Long?, limit: Int, wait: Int): KronixChangePage {
        val profile = profileIDOrThrow()
        val position = after?.toString() ?: "latest"
        val text = getText(
            "/v1/dev/profiles/$profile/changes?cursor=$position&limit=$limit&wait=$wait",
            timeoutSeconds = wait + 20L,
        )
        return KronixParsers.changePage(JSONObject(text), after, clock())
    }

    /** Eén kijkbeurt zoals Kronix hem kent. Alleen velden uit het contract; nooit een adres of inloggegeven. */
    internal fun payload(event: WatchEvent): JSONObject {
        val started = maxOf(0L, event.startedAt)
        val played = maxOf(
            event.positionSeconds,
            if (event.completed && event.durationSeconds > 0.0) event.durationSeconds else 0.0,
        ).coerceAtLeast(0.0)
        val ended = maxOf(started, started + (played * 1000.0).toLong())
        val body = JSONObject()
            // De server eist een UUID als kijkbeurt-id; de lokale id wordt daarom vast omgezet.
            .put("id", KronixEventRules.serverId(event.id))
            .put("contentID", event.contentId)
            .put("title", event.title.take(200))
            .put("kind", when (event.kind) {
                "episode" -> "episode"
                "video" -> "video"
                else -> "movie"
            })
            .put("startedAt", KronixDates.format(started))
            .put("endedAt", KronixDates.format(ended))
            .put("positionSeconds", maxOf(0.0, event.positionSeconds))
            .put("durationSeconds", maxOf(0.0, event.durationSeconds))
            .put("watchedSeconds", maxOf(0.0, event.positionSeconds))
            .put("completed", event.completed)
            .put("origin", if (event.source == WatchEvent.SOURCE_TRAKT) "trakt" else "local")
            .put("deviceID", device.id())
            .put("corrected", false)
            .put("weight", 1)
        if (event.durationSeconds > 0.0) {
            body.put("progressPercent", (event.positionSeconds * 100.0 / event.durationSeconds).coerceIn(0.0, 100.0))
        }
        return body
    }

    // MARK: - Sociaal delen (Apple: `KronixClient`'s `social...`, Google TV: `KronixClient`)

    override suspend fun socialHandle(): String? {
        val answer = JSONObject(getText("/v1/dev/social/me"))
        if (!answer.optBoolean("enabled", true)) return null
        return answer.optString("handle", "").takeIf { it.isNotEmpty() }
    }

    override suspend fun friends(): List<KronixPerson> =
        KronixSocialParsers.friends(JSONObject(getText("/v1/dev/social/friends")))

    override suspend fun socialActivity(): List<KronixActivity> =
        KronixSocialParsers.activities(JSONObject(getText("/v1/dev/social/activity?limit=50")))

    override suspend fun tasteConsents(): List<KronixTasteConsent> =
        KronixSocialParsers.tasteConsents(JSONObject(getText("/v1/dev/social/taste")))

    override suspend fun setTasteConsent(handle: String, on: Boolean) {
        sendSocial("/v1/dev/social/taste/${kronixQueryValue(handle)}", if (on) "PUT" else "DELETE", if (on) JSONObject() else null)
    }

    override suspend fun tasteMatch(handle: String): KronixTasteMatch =
        KronixSocialParsers.tasteMatch(JSONObject(getText("/v1/dev/social/taste/${kronixQueryValue(handle)}")))

    override suspend fun recommendations(sent: Boolean): List<KronixRecommendation> =
        KronixSocialParsers.recommendations(
            JSONObject(getText("/v1/dev/social/recommendations" + if (sent) "?box=out" else "")),
        )

    override suspend fun recommend(to: String, contentID: String, note: String) {
        val body = JSONObject().put("to", to).put("key", contentID)
        if (note.isNotEmpty()) body.put("note", note.take(280))
        postText("/v1/dev/social/recommendations", body)
    }

    override suspend fun markRecommendationRead(id: String) {
        postText("/v1/dev/social/recommendations/${kronixQueryValue(id)}/read", JSONObject())
    }

    override suspend fun deleteRecommendation(id: String) {
        sendSocial("/v1/dev/social/recommendations/${kronixQueryValue(id)}", "DELETE", null)
    }

    override suspend fun block(handle: String) {
        postText("/v1/dev/social/blocks", JSONObject().put("handle", handle))
    }

    override suspend fun report(kind: String, ref: String) {
        postText("/v1/dev/social/reports", JSONObject().put("kind", kind).put("ref", ref.take(100)))
    }

    override suspend fun shares(incoming: Boolean): List<KronixShare> =
        KronixSocialParsers.shares(
            JSONObject(getText("/v1/dev/social/shares?box=" + if (incoming) "in" else "out")),
        )

    override suspend fun share(kind: String, key: String, with: String) {
        postText("/v1/dev/social/shares", JSONObject().put("kind", kind).put("key", key).put("with", with))
    }

    override suspend fun unshare(id: String) {
        sendSocial("/v1/dev/social/shares/${kronixQueryValue(id)}", "DELETE", null)
    }

    override suspend fun sharedContent(id: String): KronixSharedContent {
        val answer = JSONObject(getText("/v1/dev/social/shares/${kronixQueryValue(id)}"))
        return KronixSocialParsers.sharedContent(answer, id)
            ?: throw KronixException("Gedeelde lijst ontbreekt.", status = 422)
    }

    override suspend fun addSharedEntry(
        id: String,
        contentID: String,
        title: String?,
        artist: String?,
        year: Int?,
        clearLogo: String?,
        artwork: String?,
        kind: String?,
    ) {
        val body = JSONObject().put("contentID", contentID)
        title?.takeIf { it.isNotBlank() }?.let { body.put("title", it) }
        artist?.takeIf { it.isNotBlank() }?.let { body.put("artist", it) }
        year?.takeIf { it > 0 }?.let { body.put("year", it) }
        clearLogo?.takeIf { it.isNotBlank() }?.let { body.put("clearLogo", it) }
        artwork?.takeIf { it.isNotBlank() }?.let { body.put("artwork", it) }
        kind?.takeIf { it.isNotBlank() }?.let { body.put("kind", it) }
        postText("/v1/dev/social/shares/${kronixQueryValue(id)}/entries", body)
    }

    override suspend fun editSharedList(id: String, patch: JSONObject) {
        sendSocial("/v1/dev/social/shares/${kronixQueryValue(id)}/list", "PATCH", patch)
    }

    override suspend fun removeSharedEntry(id: String, contentID: String) {
        sendSocial(
            "/v1/dev/social/shares/${kronixQueryValue(id)}/entries",
            "DELETE",
            JSONObject().put("contentID", contentID),
        )
    }

    /** Een sociaal verzoek met een andere methode dan GET of POST; dezelfde foutafhandeling als de rest. */
    private suspend fun sendSocial(path: String, method: String, body: JSONObject?): String =
        authorized(path, method, body, 30).text

    // MARK: - Transport

    private fun profileIDOrThrow(): String =
        storage.read()?.profileID ?: throw KronixException("Niet verbonden met Kronix.", denied = true)

    private suspend fun getText(path: String, timeoutSeconds: Long = 20): String =
        authorized(path, "GET", null, timeoutSeconds).text

    private suspend fun postText(path: String, body: JSONObject, timeoutSeconds: Long = 20): String =
        authorized(path, "POST", body, timeoutSeconds).text

    /**
     * Metingen gaan als ruwe JSON het netwerk op (geen content-id-vervanging) en heeft dezelfde
     * tokenvernieuwing als de rest: bij een 401 één keer vernieuwen en opnieuw proberen. Een netwerkfout
     * geeft status 0 terug; de wachtrij in `AppHealthWatcher` probeert het de volgende minuut opnieuw.
     */
    override suspend fun pushMetrics(path: String, body: String, platform: String, method: String): KronixHealthReply? {
        if (!isAuthenticated) return null
        var current = validTokens()
        var reply = sendMetrics(path, body, platform, method, current.accessToken)
        if (reply.status == 401) {
            current = refresh(force = true, staleAccess = current.accessToken)
            reply = sendMetrics(path, body, platform, method, current.accessToken)
        }
        return reply
    }

    private suspend fun sendMetrics(path: String, body: String, platform: String, method: String, bearer: String): KronixHealthReply =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder()
                .url("$baseURL/$path")
                .header("Accept", "application/json")
                .header("Authorization", "Bearer $bearer")
                .header("X-Veyra-Platform", platform)
                .header("X-Veyra-App", AppInfo.VERSION)
                .method(method, body.toRequestBody("application/json".toMediaType()))
            device.headers().forEach { (name, value) -> builder.header(name, value) }
            try {
                clientFor(20).newCall(builder.build()).execute().use { response ->
                    KronixHealthReply(
                        status = response.code,
                        body = response.body?.string().orEmpty(),
                        retryAfterSeconds = response.header("Retry-After")?.toLongOrNull(),
                    )
                }
            } catch (_: IOException) {
                KronixHealthReply(0, "", null)
            }
        }

    /** Een verzoek met token. Bij `401` één keer vernieuwen en opnieuw proberen. */
    private suspend fun authorized(path: String, method: String, body: JSONObject?, timeoutSeconds: Long): Reply {
        var current = validTokens()
        var reply = send(path, method, body, current.accessToken, timeoutSeconds)
        if (reply.status == 401) {
            current = refresh(force = true, staleAccess = current.accessToken)
            reply = send(path, method, body, current.accessToken, timeoutSeconds)
        }
        check(reply)
        return reply
    }

    private suspend fun validTokens(): KronixTokens {
        val current = storage.read() ?: throw KronixException("Niet verbonden met Kronix.", denied = true)
        return if (current.isFresh(clock())) current else refresh(force = false)
    }

    private suspend fun refresh(force: Boolean, staleAccess: String? = null): KronixTokens = refreshLock.withLock {
        val current = storage.read() ?: throw KronixException("Niet verbonden met Kronix.", denied = true)
        if (!force && current.isFresh(clock())) return@withLock current
        // Een andere aanroep was ons net voor: het bewaarde token is al nieuwer dan het token waarmee 401 kwam.
        if (force && staleAccess != null && current.accessToken != staleAccess && current.isFresh(clock())) {
            return@withLock current
        }
        requireConfigured()
        val reply = send(
            "/v1/oauth/token",
            "POST",
            JSONObject()
                .put("grant_type", "refresh_token")
                .put("client_id", clientID)
                .put("refresh_token", current.refreshToken),
            bearer = null,
            timeoutSeconds = 30,
        )
        if (reply.status == 400 || reply.status == 401) {
            throw KronixException("De Kronix-koppeling is verlopen. Koppel opnieuw.", status = reply.status, denied = true)
        }
        if (reply.status !in 200..299) throw KronixException("Kronix gaf een fout (${reply.status}).", status = reply.status)
        val answer = JSONObject(reply.text)
        val fresh = KronixTokens(
            accessToken = answer.getString("access_token"),
            refreshToken = answer.getString("refresh_token"),
            expiresAt = clock() + answer.optLong("expires_in", 3600) * 1000L,
            profileID = current.profileID,
            profileName = current.profileName,
        )
        storage.save(fresh)
        fresh
    }

    private fun check(reply: Reply) {
        when (reply.status) {
            in 200..299 -> return
            401 -> throw KronixException("Kronix heeft de toegang geweigerd. Koppel opnieuw.", status = 401, denied = true)
            // Een ontbrekend recht (403) is geen ingetrokken toegang: de koppeling blijft staan.
            403 -> throw KronixException(
                "Kronix geeft deze app daar geen rechten voor. Koppel opnieuw en keur alle rechten goed.",
                status = 403,
                forbidden = true,
            )
            422 -> {
                if (reply.text.contains("blocked word")) {
                    throw KronixException("Deze tekst bevat een woord dat niet is toegestaan.", status = 422)
                }
                val indexes = runCatching {
                    val invalid = JSONObject(reply.text).optJSONArray("invalid") ?: org.json.JSONArray()
                    (0 until invalid.length()).mapNotNull { invalid.optJSONObject(it)?.optInt("index") }
                }.getOrDefault(emptyList())
                throw KronixException("Kronix weigerde een deel van de gegevens.", status = 422, invalidIndexes = indexes)
            }
            else -> throw KronixException("Kronix gaf een fout (${reply.status}).", status = reply.status)
        }
    }

    private suspend fun send(
        path: String,
        method: String,
        body: JSONObject?,
        bearer: String?,
        timeoutSeconds: Long,
    ): Reply = withContext(Dispatchers.IO) {
        val payload = body?.toString()?.let { KronixContentIds.toKronix(it) }
            ?.toRequestBody("application/json".toMediaType())
        val builder = Request.Builder()
            .url(baseURL + path)
            .header("Accept", "application/json")
            .method(method, payload ?: if (method == "POST") ByteArray(0).toRequestBody() else null)
        if (bearer != null) {
            builder.header("Authorization", "Bearer $bearer")
            device.headers().forEach { (name, value) -> builder.header(name, value) }
        }
        val request = builder.build()
        try {
            clientFor(timeoutSeconds).newCall(request).execute().use { response ->
                Reply(response.code, KronixContentIds.toLocal(response.body?.string().orEmpty()))
            }
        } catch (_: IOException) {
            throw KronixException("Kronix is niet bereikbaar. Controleer je verbinding.")
        }
    }

    private fun clientFor(timeoutSeconds: Long): OkHttpClient = synchronized(timeoutClients) {
        timeoutClients.getOrPut(timeoutSeconds) {
            transport.newBuilder()
                .readTimeout(timeoutSeconds + 10, TimeUnit.SECONDS)
                .callTimeout(timeoutSeconds + 15, TimeUnit.SECONDS)
                .build()
        }
    }

    companion object {
        /** Bovengrens op bladzijden per leesactie, tegen een server die zijn cursor blijft herhalen. */
        private const val MAX_PAGES = 400

        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
