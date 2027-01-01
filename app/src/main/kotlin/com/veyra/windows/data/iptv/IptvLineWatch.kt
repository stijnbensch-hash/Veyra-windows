package com.veyra.windows.data.iptv

import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.servers.ServerHttp
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Kijkt er al een ander toestel met hetzelfde abonnement (Apple: `IPTVLineWatch`)? Binnen de app zorgt [ProviderLine] voor één
 * verbinding. Een ander toestel ziet die niet, maar de aanbieder telt het wel mee. Daarom vraagt de app het hem voordat ze begint.
 *
 * Bewaard wordt alleen wanneer deze pc zelf voor het laatst keek, onder de afdruk van [IptvAccounts].
 */
class IptvLineWatch(
    private val path: Path? = AppPaths.dataDir().resolve("iptv-line-watch.json"),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lastUse = ConcurrentHashMap<String, Long>()
    private val client: OkHttpClient by lazy {
        ServerHttp.client.newBuilder()
            .callTimeout(4, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    init {
        runCatching {
            val file = path ?: return@runCatching
            if (Files.exists(file)) lastUse.putAll(json.decodeFromString<Map<String, Long>>(Files.readString(file)))
        }
    }

    /** Er ging bij dit abonnement iets open of dicht. */
    @Synchronized
    fun note(account: String) {
        lastUse[account] = clock()
        val file = path ?: return
        runCatching { Files.writeString(file, json.encodeToString<Map<String, Long>>(HashMap(lastUse))) }
    }

    fun stillWatching(account: String) {
        if (since(account)?.let { it < HEARTBEAT_MS } != true) note(account)
    }

    internal fun isOurs(account: String): Boolean = since(account)?.let { it < OWN_TRACE_MS } == true

    private fun since(account: String): Long? = lastUse[account]?.let { abs(clock() - it) }

    /**
     * De uitleg als het abonnement al in gebruik is; `null` als er gespeeld mag worden. Zegt de aanbieder niets, of niet snel
     * genoeg, dan is dat geen bewijs en speelt het gewoon. Nooit op de hoofdthread.
     */
    fun refusal(url: String, account: String): String? {
        if (!IptvPlayback.settings.oneViewer || isOurs(account) || !IptvHostCircuit.shared.canProbe(url)) return null
        val address = accountUrl(url) ?: return null
        if (!isFullNow(address)) return null
        if (since(account)?.let { it < AFTERGLOW_MS } != true) return LineRefused.OTHER_DEVICE
        // Deze pc keek hier net nog zelf. De aanbieder kan dat even blijven tellen: nog één keer vragen.
        try {
            Thread.sleep(ASK_AGAIN_MS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            return null
        }
        return if (isFullNow(address)) LineRefused.STILL_COUNTED else null
    }

    private fun isFullNow(address: HttpUrl): Boolean {
        // Gaat voor op een gids of lijst die nog binnenkomt: die zou de aanbieder anders ook meetellen.
        val request = Request.Builder().url(address)
            .header("User-Agent", XtreamApi.USER_AGENT)
            .tag(ProviderQuestions.First::class.java, ProviderQuestions.First)
            .build()
        val answer = runCatching {
            client.newCall(request).execute().use { if (it.isSuccessful) it.body?.string() else null }
        }.getOrNull() ?: return false
        return isFull(answer)
    }

    companion object {
        /** Zo lang kan een aanbieder een stroom van deze pc zelf nog meetellen nadat hij dichtging. */
        internal const val AFTERGLOW_MS = 180_000L

        /** Zo kort na een eigen stroom staat die er vrijwel zeker nog, dus vragen heeft dan geen zin. Daarna wel weer. */
        internal const val OWN_TRACE_MS = 45_000L
        private const val HEARTBEAT_MS = 60_000L
        private const val ASK_AGAIN_MS = 3_000L
        private val KINDS = setOf("live", "movie", "series", "timeshift")

        val shared: IptvLineWatch by lazy { IptvLineWatch() }

        internal fun isFull(answer: String): Boolean {
            val user = runCatching { JSONObject(answer).optJSONObject("user_info") }.getOrNull() ?: return false
            val maximum = user.optInt("max_connections", 0)
            return maximum > 0 && user.optInt("active_cons", 0) >= maximum
        }

        /** `…/live/gebruiker/wachtwoord/1.ts` naar `…/player_api.php`, ook als de aanbieder onder een pad staat. */
        internal fun accountUrl(url: String): HttpUrl? {
            val stream = url.toHttpUrlOrNull() ?: return null
            val parts = stream.pathSegments
            val user: String
            val password: String
            val prefix: List<String>
            val marker = parts.indexOfLast { it.lowercase() in KINDS }
            if (marker >= 0 && marker + 3 < parts.size) {
                user = parts[marker + 1]
                password = parts[marker + 2]
                prefix = parts.take(marker)
            } else if (stream.queryParameter("username") != null) {
                user = stream.queryParameter("username").orEmpty()
                password = stream.queryParameter("password").orEmpty()
                prefix = parts.takeWhile { it.lowercase() != "streaming" }.filter { !it.endsWith(".php") }
            } else if (parts.size == 3 && parts.last().substringBeforeLast('.').all(Char::isDigit)) {
                user = parts[0]
                password = parts[1]
                prefix = emptyList()
            } else {
                return null
            }
            if (user.isEmpty() || password.isEmpty()) return null
            val builder = stream.newBuilder().encodedPath("/").query(null).fragment(null)
            prefix.filter { it.isNotEmpty() }.forEach { builder.addPathSegment(it) }
            return builder.addPathSegment("player_api.php")
                .addQueryParameter("username", user)
                .addQueryParameter("password", password)
                .build()
        }
    }
}
