package com.veyra.windows.data.iptv

import com.veyra.windows.data.AppPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.math.abs

/** Wat de app van een zender weet: speelde, speelde niet, of (nog) onbekend. */
enum class ChannelHealthStatus { Online, Offline, Unknown }

/** De vaste grenzen van het zenderbolletje (Apple: `IPTVChannelHealthStore`). */
object ChannelHealthPolicy {
    /** Een mislukking zegt iets over nu en niet over morgen: daarna is het bolletje weer grijs. */
    const val FAILURE_LIFETIME_MS = 60 * 60_000L

    /** Een aanbieder die antwoordde, wordt een half uur lang niet opnieuw gevraagd. */
    const val PROVIDER_INTERVAL_MS = 30 * 60_000L
    const val BETWEEN_TRIES_MS = 5_000L
    const val ANSWER_WITHIN_MS = 4_000L
    const val REMEMBERED_LIMIT = 300

    /** [outcome] is het tijdstip van de laatste keer kijken; negatief als de zender toen niet speelde. */
    fun status(outcome: Long?, now: Long): ChannelHealthStatus = when {
        outcome == null || outcome == 0L -> ChannelHealthStatus.Unknown
        outcome > 0 -> ChannelHealthStatus.Online
        now + outcome < FAILURE_LIFETIME_MS -> ChannelHealthStatus.Offline
        else -> ChannelHealthStatus.Unknown
    }
}

/** Opgeslagen uitslagen op schijf: alleen een hash van het adres, nooit het adres zelf. */
@Serializable
private data class PersistedChannelHealth(
    val seen: Map<String, Long> = emptyMap(),
)

/**
 * De kleur van het bolletje bij een zender (Apple: `IPTVChannelHealthStore`, 30 december 2026).
 *
 * Hiervoor wordt nooit een zender geopend. Tot die dag gebeurde dat wel: elke zender die in beeld
 * kwam kreeg een HEAD- en een GET-verzoek, en voor een aanbieder is dat kijken. Een abonnement met
 * één verbinding telde zo tientallen kijkbeurten per dag die niemand deed, en de wederverkoper
 * blokkeerde het account.
 *
 * De kleur komt nu uit twee dingen die niets extra kosten: of de zender de laatste keer dat hij
 * gekozen werd echt speelde, en of de server van de aanbieder een verbinding aanneemt
 * ([HostReach], dat verder niets vraagt; hooguit eens per half uur per aanbieder).
 *
 * Het adres kan providergegevens bevatten en wordt daarom alleen als SHA-256 bewaard.
 */
class ChannelHealthStore(
    private val path: Path = AppPaths.dataDir().resolve("iptv-health.json"),
    private val reach: suspend (String) -> Boolean = { HostReach.answers(it, ChannelHealthPolicy.ANSWER_WITHIN_MS) },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clock: () -> Long = System::currentTimeMillis,
    private val betweenTriesMs: Long = ChannelHealthPolicy.BETWEEN_TRIES_MS,
    private val hostCircuit: IptvHostCircuit = IptvHostCircuit.shared,
) {
    companion object {
        val shared: ChannelHealthStore by lazy { ChannelHealthStore() }
    }

    /** De stand waaruit de schermen kleuren: uitslag per zender en de aanbieders die zwijgen. */
    data class Snapshot(
        val outcomes: Map<String, Long> = emptyMap(),
        val silentHosts: Set<String> = emptySet(),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    private val _snapshot = MutableStateFlow(Snapshot())

    /** De UI leest dit om te hertekenen; de kleur zelf komt uit [status]. */
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    /** Welke uitslagen op schijf mogen; de rest geldt alleen zolang de app open is. */
    private val kept = HashSet<String>()
    private val askedAt = HashMap<String, Long>()
    private val asking = HashSet<String>()
    private var activePlayers = 0

    init {
        runCatching {
            if (Files.exists(path)) {
                val stored = json.decodeFromString<PersistedChannelHealth>(Files.readString(path)).seen
                    .entries.sortedByDescending { abs(it.value) }
                    .take(ChannelHealthPolicy.REMEMBERED_LIMIT)
                    .associate { it.key to it.value }
                kept += stored.keys
                _snapshot.value = Snapshot(outcomes = stored)
            }
        }
    }

    /** De kleur van deze zender; een aanbieder die zwijgt maakt al zijn zenders rood. */
    fun status(url: String, now: Long = clock(), from: Snapshot = _snapshot.value): ChannelHealthStatus {
        if (url.isBlank()) return ChannelHealthStatus.Unknown
        val host = IptvHostCircuit.hostOf(url)
        if (host != null && host in from.silentHosts) return ChannelHealthStatus.Offline
        return ChannelHealthPolicy.status(from.outcomes[fingerprint(url)], now)
    }

    /** Een speler houdt een stream open: zolang wordt er aan geen enkele aanbieder iets gevraagd. */
    fun beginPlayback() {
        synchronized(lock) { activePlayers += 1 }
    }

    fun endPlayback() {
        synchronized(lock) { if (activePlayers > 0) activePlayers -= 1 }
    }

    /**
     * Een gekozen zender speelde, of speelde niet.
     *
     * [keep] is uit als er op deze pc niets onthouden mag worden of de zender privé is; de uitslag
     * verdwijnt dan met het afsluiten.
     */
    fun note(url: String, works: Boolean, keep: Boolean, now: Long = clock()) {
        if (url.isBlank()) return
        // Een aanbieder die zelf zwijgt, zegt niets over deze zender.
        if (!works && hostCircuit.isDown(url)) return
        if (works) hostCircuit.noteSuccess(url)
        synchronized(lock) {
            val key = fingerprint(url)
            val known = _snapshot.value.outcomes
            val oldest = if (key !in known && known.size >= ChannelHealthPolicy.REMEMBERED_LIMIT) {
                known.minByOrNull { abs(it.value) }?.key
            } else {
                null
            }
            if (oldest != null) kept.remove(oldest)
            if (keep) kept.add(key) else kept.remove(key)
            val outcomes = (if (oldest == null) known else known - oldest) + (key to if (works) now else -now)
            val host = IptvHostCircuit.hostOf(url)
            val silent = _snapshot.value.silentHosts.let { if (works && host != null) it - host else it }
            _snapshot.value = Snapshot(outcomes, silent)
            save()
        }
    }

    /**
     * Kijkt of de aanbieder van deze zender een verbinding aanneemt. Aan de zender zelf wordt niets
     * gevraagd, dus de aanbieder telt het niet als kijken. Eén vraag per aanbieder, hoeveel zenders
     * er ook in beeld staan.
     */
    fun checkProvider(channel: IptvChannel, now: Long = clock()) {
        val url = channel.streamUrl
        val host = IptvHostCircuit.hostOf(url) ?: return
        synchronized(lock) {
            if (!mayAsk(host, url, now)) return
            asking.add(host)
        }
        scope.launch {
            try {
                ask(host, url)
            } finally {
                synchronized(lock) { asking.remove(host) }
            }
        }
    }

    /** Onder het slot. */
    internal fun mayAsk(host: String, url: String, now: Long): Boolean {
        if (activePlayers > 0 || host in asking || !hostCircuit.canProbe(url, now)) return false
        // De zenderlijst of de gids kwam net van dezelfde server: dan is het antwoord er al.
        if (askedAt[host] == null && hostCircuit.answered(url)) {
            askedAt[host] = now
            return false
        }
        val last = askedAt[host] ?: return true
        return hostCircuit.isDown(url) || now - last >= ChannelHealthPolicy.PROVIDER_INTERVAL_MS
    }

    private suspend fun ask(host: String, url: String) {
        for (attempt in 0 until IptvHostCircuit.THRESHOLD) {
            if (attempt > 0) delay(betweenTriesMs)
            if (synchronized(lock) { activePlayers > 0 } || !hostCircuit.canProbe(url)) return
            val answers = reach(url)
            synchronized(lock) { askedAt[host] = clock() }
            if (answers) {
                hostCircuit.noteSuccess(url)
                noteHost(host, silent = false)
                return
            }
            hostCircuit.noteReset(url, timedOut = true)
        }
        // Drie keer op rij geen verbinding: dan is het de aanbieder en niet één zender.
        noteHost(host, silent = hostCircuit.isDown(url))
    }

    private fun noteHost(host: String, silent: Boolean) {
        synchronized(lock) {
            val current = _snapshot.value
            val hosts = if (silent) current.silentHosts + host else current.silentHosts - host
            if (hosts != current.silentHosts) _snapshot.value = current.copy(silentHosts = hosts)
        }
    }

    private fun fingerprint(url: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** Onder het slot. Een schijffout mag het kijken nooit tegenhouden. */
    private fun save() {
        val stored = _snapshot.value.outcomes.filterKeys { it in kept }
        runCatching {
            path.toAbsolutePath().parent?.let(Files::createDirectories)
            val temp = path.resolveSibling(path.fileName.toString() + ".tmp")
            Files.writeString(temp, json.encodeToString(PersistedChannelHealth(stored)))
            runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
                .getOrElse { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }
        }
    }
}
