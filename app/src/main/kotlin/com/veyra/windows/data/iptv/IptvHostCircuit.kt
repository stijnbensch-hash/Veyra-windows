package com.veyra.windows.data.iptv

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Per-host stroomonderbreker voor IPTV-aanbieders (Apple: `IPTVHostCircuit`,
 * `IPTVChannelHealthStore.swift`, 27 december 2026). Verbreekt of laat een paneel herhaaldelijk
 * verbindingen vallen, dan kost elke volgende vraag opnieuw de volledige time-out. Na drie keer
 * achter elkaar krijgt de host rust: 90 seconden, daarna 3 minuten, daarna 10 minuten. Eén geslaagd
 * antwoord wist de teller. De rust overleeft een herstart, zodat de app niet meteen weer aanbellen
 * terwijl de aanbieder nog aan het bijkomen is.
 *
 * De gebruiker die zelf op Vernieuwen drukt, vraagt het echt opnieuw: die paden gaan langs
 * [canProbe] heen en [noteSuccess] heft de rust daarna op.
 */
class IptvHostCircuit(
    private val path: Path? = AppPaths.dataDir().resolve("iptv-host-circuit.json"),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val THRESHOLD = 3
        const val FIRST_WAIT_MS: Long = 90_000L
        const val MAX_WAIT_MS: Long = 10 * 60_000L
        const val RESTING_MESSAGE = "De aanbieder antwoordt nu niet. De bewaarde lijst blijft staan; probeer het later opnieuw."
        const val RECHECK_TIMEOUT_MS: Long = 4_000L
        private const val MAX_HOSTS = 64

        val shared: IptvHostCircuit by lazy { IptvHostCircuit() }

        /** De hostnaam in kleine letters, of `null` als het adres er geen heeft. */
        fun hostOf(url: String?): String? {
            val text = url?.trim().orEmpty()
            if (text.isEmpty()) return null
            return text.toHttpUrlOrNull()?.host?.lowercase()?.takeIf { it.isNotEmpty() }
        }
    }

    @Serializable
    private data class PersistedHost(
        val resets: Int = 0,
        val timeouts: Int = 0,
        val until: Long = 0L,
        val waitMs: Long = 0L,
    )

    @Serializable
    private data class PersistedCircuit(val hosts: Map<String, PersistedHost> = emptyMap())

    private data class HostState(
        var resets: Int = 0,
        var timeouts: Int = 0,
        var until: Long = 0L,
        var waitMs: Long = 0L,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    private val states = HashMap<String, HostState>()
    /** Hosts die sinds de start van de app antwoordden. */
    private val answered = HashSet<String>()

    init {
        runCatching {
            val file = path ?: return@runCatching
            if (!Files.exists(file)) return@runCatching
            val stored = json.decodeFromString<PersistedCircuit>(Files.readString(file))
            val now = clock()
            for ((host, saved) in stored.hosts) {
                if (saved.until > now || saved.timeouts >= THRESHOLD) {
                    states[host] = HostState(saved.resets, saved.timeouts, saved.until, saved.waitMs)
                }
            }
        }
    }

    /** Of er nu zonder wachten naar deze host gevraagd mag worden. */
    fun canProbe(url: String?, now: Long = clock()): Boolean {
        val host = hostOf(url) ?: return true
        synchronized(lock) {
            val state = states[host] ?: return true
            return now >= state.until
        }
    }

    /** Hoeveel milliseconden deze host nog met rust gelaten wordt; 0 als er weer geprobeerd mag worden. */
    fun remainingWaitMs(url: String?, now: Long = clock()): Long {
        val host = hostOf(url) ?: return 0L
        synchronized(lock) {
            val state = states[host] ?: return 0L
            return (state.until - now).coerceAtLeast(0L)
        }
    }

    /**
     * De kijker vraagt het zelf opnieuw (Vernieuwen): controleer of de host nu bereikbaar is en
     * hef de rust pas op als er echt antwoord komt (Apple: `IPTVHostCircuit.recheck`, 26 december
     * 2026). Zonder deze controle kreeg een handmatige verversing tijdens de rust meteen de melding
     * dat de aanbieder niet antwoordt, terwijl hij allang weer bereikbaar kon zijn.
     */
    suspend fun recheck(url: String?, withinMs: Long = RECHECK_TIMEOUT_MS): Boolean {
        if (canProbe(url)) return true
        if (!HostReach.answers(url, withinMs)) return false
        noteSuccess(url)
        return true
    }

    /** De aanbieder antwoordde een reeks controles niet: een host die zwijgt. */
    fun isDown(url: String?): Boolean {
        val host = hostOf(url) ?: return false
        synchronized(lock) {
            return (states[host]?.timeouts ?: 0) >= THRESHOLD
        }
    }

    /** Of deze host sinds de start van de app geantwoord heeft en nu niet stil is. */
    fun answered(url: String?): Boolean {
        val host = hostOf(url) ?: return false
        synchronized(lock) {
            return host in answered && canProbeLocked(host, clock())
        }
    }

    /**
     * Eén mislukking: verbroken verbinding, time-out of geen verbinding. Na [THRESHOLD] keer
     * achter elkaar krijgt de host rust. Wat al onderweg was toen de rust inging, verlengt die rust
     * niet (Apple, 5ee0238f): anders werd 90 seconden meteen 10 minuten.
     */
    fun noteReset(url: String?, timedOut: Boolean = false, now: Long = clock()) {
        val host = hostOf(url) ?: return
        synchronized(lock) {
            noteResetLocked(host, timedOut, now)
        }
    }

    /**
     * De aanbieder nam geen verbinding aan. Daarvoor hoeven niet eerst drie controles voorbij te
     * gaan: dit telt als bijna-drempel plus één mislukking.
     */
    fun noteAbsent(url: String?, now: Long = clock()) {
        val host = hostOf(url) ?: return
        synchronized(lock) {
            val state = states.getOrPut(host) { HostState() }
            state.resets = maxOf(state.resets, THRESHOLD - 1)
            state.timeouts = maxOf(state.timeouts, THRESHOLD - 1)
            noteResetLocked(host, timedOut = true, now = now)
        }
    }

    /** Een geslaagd antwoord wist de stand van deze host. */
    fun noteSuccess(url: String?) {
        val host = hostOf(url) ?: return
        synchronized(lock) {
            states.remove(host)
            answered.add(host)
            saveLocked(clock())
        }
    }

    private fun canProbeLocked(host: String, now: Long): Boolean =
        now >= (states[host]?.until ?: 0L)

    private fun noteResetLocked(host: String, timedOut: Boolean, now: Long) {
        val state = states.getOrPut(host) { HostState() }
        state.resets += 1
        if (timedOut) state.timeouts += 1
        if (state.resets >= THRESHOLD && now >= state.until) {
            state.waitMs = if (state.waitMs == 0L) FIRST_WAIT_MS else minOf(state.waitMs * 2, MAX_WAIT_MS)
            state.until = now + state.waitMs
        }
        saveLocked(now)
    }

    private fun saveLocked(now: Long) {
        val file = path ?: return
        runCatching {
            var map = states
                .filter { (_, state) -> state.until > now || state.timeouts >= THRESHOLD }
                .mapValues { (_, state) ->
                    PersistedHost(state.resets, state.timeouts, state.until, state.waitMs)
                }
            if (map.size > MAX_HOSTS) {
                map = map.entries.sortedByDescending { it.value.until }.take(MAX_HOSTS).associate { it.key to it.value }
            }
            if (map.isEmpty()) {
                Files.deleteIfExists(file)
                return@runCatching
            }
            val parent = file.toAbsolutePath().parent
            if (parent != null) Files.createDirectories(parent)
            val temp = file.resolveSibling(file.fileName.toString() + ".tmp")
            Files.writeString(temp, json.encodeToString(PersistedCircuit(map)))
            runCatching { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
                .getOrElse { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING) }
        }
    }
}


/** Eén korte netwerkcontrole: neemt de host binnen de tijd een verbinding aan? */
internal object HostReach {
    suspend fun answers(url: String?, withinMs: Long = IptvHostCircuit.RECHECK_TIMEOUT_MS): Boolean {
        val parsed = url?.trim()?.takeIf { it.isNotEmpty() }?.toHttpUrlOrNull() ?: return false
        if (parsed.host.isEmpty()) return false
        val timeout = withinMs.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        return withContext(Dispatchers.IO) {
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(parsed.host, parsed.port), timeout)
                }
            }.isSuccess
        }
    }
}

/** Of een mislukking een time-out of een onbereikbare host is (en dus meetelt voor de hostrust). */
internal fun iptvConnectionFailure(error: Throwable): Boolean {
    var current: Throwable? = error
    while (current != null) {
        if (current is java.net.SocketTimeoutException ||
            current is java.io.InterruptedIOException ||
            current is java.net.ConnectException ||
            current is java.net.NoRouteToHostException ||
            current is java.net.UnknownHostException
        ) return true
        current = current.cause
    }
    return false
}
