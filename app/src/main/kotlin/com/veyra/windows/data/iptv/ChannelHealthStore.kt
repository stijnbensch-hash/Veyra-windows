package com.veyra.windows.data.iptv

import com.veyra.windows.data.AppPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Wat de app van een zender weet: bereikbaar, niet bereikbaar of (nog) onbekend. */
enum class ChannelHealthStatus { Online, Offline, Unknown }

/**
 * Zuivere regels voor de zendercontrole (Apple: `IPTVChannelHealthStore`). Apart zodat ze zonder
 * netwerk te toetsen zijn: een zender die werkt blijft een half uur groen, een zender die niet
 * antwoordde mag na vijf minuten opnieuw, en een aanbieder krijgt rust zolang er gekeken wordt.
 */
object ChannelHealthPolicy {
    const val CACHE_MS = 5 * 60_000L
    const val ONLINE_CACHE_MS = 30 * 60_000L
    const val QUEUE_LIMIT = 12
    const val SPACING_MS = 1_000L
    const val QUIET_AFTER_PLAYBACK_MS = 15_000L
    const val REMEMBERED_LIMIT = 300

    fun cacheMs(status: ChannelHealthStatus?): Long =
        if (status == ChannelHealthStatus.Online) ONLINE_CACHE_MS else CACHE_MS

    /** Mag deze zender opnieuw gecontroleerd worden? Een zender zonder uitslag altijd. */
    fun mayCheck(status: ChannelHealthStatus?, lastCheckedAt: Long?, now: Long): Boolean {
        if (lastCheckedAt == null) return true
        val elapsed = now - lastCheckedAt
        return elapsed < 0 || elapsed >= cacheMs(status)
    }

    /** Of een zender nog in de wachtrij mag: tijdens afspelen of vlak daarna niet. */
    fun mayQueue(activePlayers: Int, quietUntil: Long, now: Long): Boolean =
        activePlayers <= 0 && now >= quietUntil
}

/** Opgeslagen uitslagen op schijf: alleen een hash van het adres, nooit het adres zelf. */
@Serializable
private data class PersistedChannelHealth(
    val statuses: Map<String, String> = emptyMap(),
)

/**
 * Controleert alleen zenders die op het scherm staan (de favorietenlijst van de gids en de
 * zendertegels op Home) met een HEAD- en anders een GET-verzoek, net als Apple's
 * `IPTVChannelHealthStore`. Het adres kan providergegevens
 * bevatten en wordt daarom alleen als SHA-256 bewaard. Controles lopen een voor een met een seconde
 * ertussen; tijdens afspelen staat de controle stil, want een IPTV-paneel laat maar een paar
 * verbindingen toe.
 *
 * Windows gebruikt dit voor het bolletje bij een zender in de gids en op de Home-gidstegel: groen is
 * bereikbaar, rood niet bereikbaar, grijs onbekend. Een verbroken verbinding ("Connection reset") geeft geen
 * oordeel: dat zegt iets over het aantal verbindingen van het paneel, niet over deze zender.
 */
class ChannelHealthStore(
    private val path: Path = AppPaths.dataDir().resolve("iptv-health.json"),
    private val checker: suspend (String) -> ChannelHealthStatus = ChannelHealthProbe()::check,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clock: () -> Long = System::currentTimeMillis,
    private val spacingMs: Long = ChannelHealthPolicy.SPACING_MS,
    private val quietMs: Long = ChannelHealthPolicy.QUIET_AFTER_PLAYBACK_MS,
    private val hostCircuit: IptvHostCircuit = IptvHostCircuit.shared,
) {
    companion object {
        val shared: ChannelHealthStore by lazy { ChannelHealthStore() }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    private val remembered: ConcurrentHashMap<String, ChannelHealthStatus> = ConcurrentHashMap()
    private val checkedAt: HashMap<String, Long> = HashMap()
    private val queue: ArrayDeque<String> = ArrayDeque()
    private var worker: Job? = null
    private var inFlight: String? = null
    private var generation: Int = 0
    private var activePlayers: Int = 0
    private var quietUntil: Long = 0L
    private var lastProbeAt: Long = 0L

    private val _statuses = MutableStateFlow<Map<String, ChannelHealthStatus>>(emptyMap())

    /** De laatste uitslagen op volle URL; de UI leest dit om te hertekenen. */
    val statuses: StateFlow<Map<String, ChannelHealthStatus>> = _statuses

    init {
        runCatching {
            if (Files.exists(path)) {
                val parsed = json.decodeFromString<PersistedChannelHealth>(Files.readString(path))
                parsed.statuses.forEach { (key, value) ->
                    val status = parse(value) ?: return@forEach
                    remembered[key] = status
                }
                while (remembered.size > ChannelHealthPolicy.REMEMBERED_LIMIT) {
                    remembered.keys.firstOrNull()?.let(remembered::remove)
                }
            }
        }
    }

    /** De bekende uitslag voor deze zender, of null als er nog nooit gecontroleerd is. */
    fun status(url: String): ChannelHealthStatus? =
        statuses.value[url] ?: remembered[fingerprint(url)]

    private fun parse(value: String): ChannelHealthStatus? = when (value) {
        "online" -> ChannelHealthStatus.Online
        "offline" -> ChannelHealthStatus.Offline
        else -> null
    }

    private fun fingerprint(url: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** Een speler houdt een IPTV-stream open: pauzeer de controles en breek een lopende controle af. */
    fun beginPlayback() {
        synchronized(lock) {
            activePlayers += 1
            generation += 1
            queue.clear()
            inFlight = null
            val running = worker
            worker = null
            running?.cancel()
        }
    }

    /** De laatste speler is klaar; na een korte rust mogen er weer controles lopen. */
    fun endPlayback() {
        synchronized(lock) {
            if (activePlayers > 0) activePlayers -= 1
            if (activePlayers == 0) quietUntil = clock() + quietMs
        }
    }

    /**
     * Vraagt om een controle van [channel], als die op het scherm staat. De wachtrij is klein en
     * houdt de eerst gevraagde zenders: de UI vraagt alleen de rijen die in beeld zijn, zodat er
     * niet honderden verbindingen voorbij scrollende zenders ontstaan.
     */
    fun refreshIfNeeded(channel: IptvChannel) {
        val url = channel.streamUrl
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) return
        // Een paneel dat net drie verbindingen achter elkaar verbrak of liet wachten, verbreekt de
        // vierde ook (Apple: `IPTVHostCircuit`). De host krijgt even rust; de wachtrij groeit niet.
        if (!hostCircuit.canProbe(url)) return
        synchronized(lock) {
            val now = clock()
            if (!ChannelHealthPolicy.mayQueue(activePlayers, quietUntil, now)) return
            if (url == inFlight || url in queue) return
            val key = fingerprint(url)
            if (!ChannelHealthPolicy.mayCheck(status(url), checkedAt[key], now)) return
            if (queue.size >= ChannelHealthPolicy.QUEUE_LIMIT) return
            queue.addLast(url)
            if (worker == null) {
                val gen = generation
                worker = scope.launch { runWorker(gen) }
            }
        }
    }

    private suspend fun runWorker(gen: Int) {
        try {
            while (currentCoroutineContext().isActive) {
                val url: String
                synchronized(lock) {
                    val now = clock()
                    if (gen != generation || !ChannelHealthPolicy.mayQueue(activePlayers, quietUntil, now) || queue.isEmpty()) {
                        if (gen == generation) {
                            inFlight = null
                            worker = null
                        }
                        return
                    }
                    url = queue.removeFirst()
                    inFlight = url
                }
                val wait = synchronized(lock) { (lastProbeAt + spacingMs - clock()).coerceAtLeast(0L) }
                if (wait > 0) delay(wait)
                // Niet gecontroleerd: de aanbieder kreeg rust terwijl deze zender nog in de rij stond.
                // Geen uitslag en geen controletijd vastleggen; na de rust mag hij opnieuw in de rij.
                if (!hostCircuit.canProbe(url)) {
                    synchronized(lock) { if (inFlight == url) inFlight = null }
                    continue
                }
                synchronized(lock) {
                    if (gen != generation || !ChannelHealthPolicy.mayQueue(activePlayers, quietUntil, clock())) {
                        if (gen == generation) inFlight = null
                        return
                    }
                    lastProbeAt = clock()
                }
                val result = checker(url)
                val keepGoing = synchronized(lock) {
                    if (gen != generation || activePlayers > 0) {
                        false
                    } else {
                        if (inFlight == url) inFlight = null
                        val now = clock()
                        val previous = status(url)
                        if (result != ChannelHealthStatus.Unknown || previous == null) {
                            _statuses.value = _statuses.value + (url to result)
                        }
                        if (result != ChannelHealthStatus.Unknown) remember(url, result)
                        checkedAt[fingerprint(url)] = now
                        true
                    }
                }
                if (!keepGoing) return
            }
        } finally {
            synchronized(lock) {
                if (gen == generation) {
                    worker = null
                    inFlight = null
                }
            }
        }
    }

    private fun remember(url: String, status: ChannelHealthStatus) {
        val key = fingerprint(url)
        if (remembered[key] == status) return
        if (remembered.size >= ChannelHealthPolicy.REMEMBERED_LIMIT) remembered.clear()
        remembered[key] = status
        save()
    }

    private fun save() {
        runCatching {
            val map = linkedMapOf<String, String>()
            remembered.forEach { (key, value) ->
                map[key] = if (value == ChannelHealthStatus.Online) "online" else "offline"
            }
            val parent = path.toAbsolutePath().parent
            if (parent != null) Files.createDirectories(parent)
            val temp = path.resolveSibling(path.fileName.toString() + ".tmp")
            Files.writeString(temp, json.encodeToString(PersistedChannelHealth(map)))
            runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
                .getOrElse { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }
        }
    }
}

/**
 * Eén lichte netwerkcontrole: HEAD, en als de server die weigert een GET waarbij alleen de
 * antwoordkoppen worden gelezen. Een tijdige HEAD-weigering wordt per host onthouden zodat
 * volgende zenders meteen de GET doen (Apple: `IPTVChannelHealthProbe`).
 */
class ChannelHealthProbe(
    private val client: OkHttpClient = defaultClient(),
    private val hostCircuit: IptvHostCircuit = IptvHostCircuit.shared,
) {
    private sealed interface Reply {
        data class Status(val code: Int) : Reply
        data object ConnectionLost : Reply
        data object TimedOut : Reply
        data object Failed : Reply
    }

    private val refusesHead: MutableSet<String> = ConcurrentHashMap.newKeySet()

    suspend fun check(rawUrl: String): ChannelHealthStatus {
        val url = rawUrl.toHttpUrlOrNull() ?: return ChannelHealthStatus.Unknown
        // De host rust: er is niets gevraagd en er komt geen uitslag (Apple: `IPTVChannelHealthProbe.check`).
        if (!hostCircuit.canProbe(rawUrl)) return ChannelHealthStatus.Unknown
        val host = url.host.lowercase()
        var shortQuestionFailed = false
        if (host !in refusesHead) {
            when (val answer = reply(url.toString(), "HEAD")) {
                is Reply.Status -> if (answer.code in 200..299) {
                    hostCircuit.noteSuccess(rawUrl)
                    return ChannelHealthStatus.Online
                } else shortQuestionFailed = true
                Reply.TimedOut -> shortQuestionFailed = true
                Reply.ConnectionLost, Reply.Failed -> Unit
            }
        }
        return when (val answer = reply(url.toString(), "GET")) {
            is Reply.Status -> {
                val works = answer.code in 200..299
                if (works) {
                    if (shortQuestionFailed) refusesHead.add(host)
                    hostCircuit.noteSuccess(rawUrl)
                }
                if (works) ChannelHealthStatus.Online else ChannelHealthStatus.Offline
            }
            Reply.TimedOut -> {
                hostCircuit.noteReset(rawUrl, timedOut = true)
                ChannelHealthStatus.Unknown
            }
            Reply.ConnectionLost -> {
                hostCircuit.noteReset(rawUrl, timedOut = false)
                ChannelHealthStatus.Unknown
            }
            Reply.Failed -> ChannelHealthStatus.Offline
        }
    }

    private suspend fun reply(url: String, method: String): Reply = suspendCancellableCoroutine { continuation ->
        val request = Request.Builder()
            .url(url)
            .header("Connection", "close")
            .method(method, null)
            .build()
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!continuation.isActive) return
                val answer = classify(e)
                continuation.resumeWith(Result.success(answer))
            }

            override fun onResponse(call: Call, response: Response) {
                val code = response.code
                response.close()
                if (!continuation.isActive) return
                continuation.resumeWith(Result.success(Reply.Status(code)))
            }
        })
    }

    private fun classify(error: IOException): Reply {
        if (error is SocketTimeoutException || error is InterruptedIOException) return Reply.TimedOut
        if (error is EOFException) return Reply.ConnectionLost
        val text = generateSequence<Throwable>(error) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" ")
            .lowercase()
        return when {
            "connection reset" in text ||
                "broken pipe" in text ||
                "unexpected end of stream" in text ||
                "stream was reset" in text ||
                "connection shutdown" in text -> Reply.ConnectionLost
            else -> Reply.Failed
        }
    }

    companion object {
        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .callTimeout(6, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
}
