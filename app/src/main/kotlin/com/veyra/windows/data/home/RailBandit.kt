package com.veyra.windows.data.home

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Welke manier van zaadjes kiezen werkt bij jou? (Apple's `VeyraRailBandit` en `VeyraRailLedger`,
 * 29 december 2026.)
 *
 * De rij "Omdat je … keek" kan zijn zaadjes op drie manieren pakken:
 *  - [RailStrategy.RECENT]: wat je recent en vaak keek;
 *  - [RailStrategy.CLUSTERED]: hetzelfde, maar titels uit een terugkerend kijkpatroon wegen zwaarder;
 *  - [RailStrategy.RATED]: je eigen cijfers wegen zwaarder dan hoe vaak je iets keek.
 *
 * De keuze leert uit de enige uitkomst die telt: heb je van de titels die de rij voorstelde
 * daarna iets aangezet? Elke strategie houdt een Beta-verdeling bij van gekeken tegen niet
 * gekeken en de trekking is vastgezet op het rotatie-tijdvak, zodat dezelfde rij binnen hetzelfde
 * tijdvak altijd hetzelfde antwoord geeft en buiten de app na te rekenen is.
 */
@Serializable
enum class RailStrategy { RECENT, CLUSTERED, RATED }

@Serializable
data class RailCount(
    val shown: Int = 0,
    val watched: Int = 0,
) {
    val openRate: Double get() = if (shown > 0) min(1.0, watched.toDouble() / shown) else 0.0
}

/** Een kleine, snelle generator met vaste startwaarde (Apple's `VeyraSeededGenerator`). */
class SeededGenerator(seed: Long = DEFAULT_SEED) {
    private var state: Long = if (seed == 0L) DEFAULT_SEED else seed

    fun nextLong(): Long {
        state += -0x61c8864680b583ebL // 0x9E3779B97F4A7C15
        var z = state
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L // 0xBF58476D1CE4E5B9
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L // 0x94D049BB133111EB
        return z xor (z ushr 31)
    }

    /** Een gelijkmatig getal in [0, 1), zoals `Double.random(in: 0..<1)`. */
    fun nextDouble(): Double = (nextLong() ushr 11).toDouble() * DOUBLE_UNIT

    companion object {
        const val DEFAULT_SEED = -0x61c8864680b583ebL
        private const val DOUBLE_UNIT = 1.0 / (1L shl 53).toDouble()
    }
}

/** De Beta-trekking die de bandit gebruikt (Apple's `VeyraBeta`: Marsaglia–Tsang en Box–Muller). */
object BetaSampler {
    fun sample(alpha: Double, beta: Double, generator: SeededGenerator): Double {
        val x = gamma(alpha, generator)
        val y = gamma(beta, generator)
        val total = x + y
        return if (total > 0.0) x / total else 0.5
    }

    fun gamma(shape: Double, generator: SeededGenerator): Double {
        if (shape <= 0.0) return 0.0
        if (shape < 1.0) {
            val boost = generator.nextDouble().pow(1.0 / shape)
            return gamma(shape + 1.0, generator) * boost
        }
        val d = shape - 1.0 / 3.0
        val c = 1.0 / sqrt(9.0 * d)
        while (true) {
            val normal = standardNormal(generator)
            val v = 1.0 + c * normal
            if (v <= 0.0) continue
            val cubed = v * v * v
            val u = generator.nextDouble()
            if (u < 1.0 - 0.0331 * normal.pow(4)) return d * cubed
            if (u > 0.0 && ln(u) < 0.5 * normal * normal + d * (1.0 - cubed + ln(cubed))) return d * cubed
        }
    }

    fun standardNormal(generator: SeededGenerator): Double {
        val u1 = max(generator.nextDouble(), 1e-12)
        val u2 = generator.nextDouble()
        return sqrt(-2.0 * ln(u1)) * cos(2.0 * Math.PI * u2)
    }
}

object RailBandit {
    /** Een strategie met minder dan dit aantal voorgestelde titels is nog niet te beoordelen. */
    const val MINIMUM_SHOWN = 5
    val ORDER: List<RailStrategy> = listOf(RailStrategy.RECENT, RailStrategy.CLUSTERED, RailStrategy.RATED)

    /** Het gemiddelde van de posterior Beta(1 + gekeken, 1 + niet). */
    fun mean(count: RailCount): Double {
        val watched = min(count.shown, count.watched).toDouble() + 1.0
        val missed = max(0, count.shown - count.watched).toDouble() + 1.0
        return watched / (watched + missed)
    }

    /**
     * De strategie voor dit tijdvak, of `null` als er niets te kiezen valt. `seed` is het
     * rotatie-tijdvak; dezelfde seed geeft altijd hetzelfde antwoord.
     */
    fun choice(
        counts: Map<RailStrategy, RailCount>,
        strategies: List<RailStrategy> = ORDER,
        seed: Long = 0L,
    ): RailStrategy? {
        if (strategies.isEmpty()) return null
        var best: RailStrategy? = null
        var bestValue = -Double.POSITIVE_INFINITY
        for (strategy in strategies) {
            val count = counts[strategy] ?: RailCount()
            val generator = SeededGenerator(mixed(seed, strategy))
            val value = if (count.shown < MINIMUM_SHOWN) {
                BetaSampler.sample(1.0, 1.0, generator)
            } else {
                BetaSampler.sample(
                    min(count.shown, count.watched).toDouble() + 1.0,
                    max(0, count.shown - count.watched).toDouble() + 1.0,
                    generator,
                )
            }
            // Gelijke trekkingen: de vaste volgorde beslist, zodat de keuze herhaalbaar is.
            if (value > bestValue) {
                bestValue = value
                best = strategy
            }
        }
        return best
    }

    /** Een eigen, onafhankelijke stroom per strategie (Apple's `VeyraRailBandit.mixed`). */
    fun mixed(seed: Long, strategy: RailStrategy): Long {
        var hash = -0x340d631b7bdddcdbL // 0xcbf29ce484222325 (FNV-1a)
        for (byte in strategy.name.lowercase().toByteArray()) {
            hash = (hash xor (byte.toLong() and 0xFF)) * 0x100000001b3L
        }
        return hash xor (seed * -0x61c8864680b583ebL)
    }

    /** De verwachte openingskans (voor uitleg, zonder onzekerheid). */
    fun expectedOpenRate(counts: Map<RailStrategy, RailCount>, strategy: RailStrategy): Double =
        mean(counts[strategy] ?: RailCount())
}

/** Uitkomst van het afronden van de vorige rij (Apple: `VeyraRailLedger.settle`). */
data class RailSettleResult(val strategy: RailStrategy, val hits: Int, val shown: Int)

/**
 * Wat de rij de vorige keer voorstelde, zodat de volgende keer gemeten kan worden of je er iets
 * van bent gaan kijken. Eén openstaande meting, begrensd en met een houdbaarheidsdatum; na een
 * week zegt het antwoord niets meer en moet er eerst twaalf uur overheen gaan voordat een rij
 * afgerond mag worden. Klein bestand, atomaire schrijf, zoals de andere herinneringen.
 */
class RailLedger(
    private val path: Path,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val lock = Any()
    private var pending: Pending? = null
    private var counts: MutableMap<RailStrategy, RailCount> = HashMap()
    private var loaded = false

    @Serializable
    data class Pending(val strategy: RailStrategy, val ids: List<String>, val shownAt: Long)

    @Serializable
    private data class Stored(
        val pending: Pending? = null,
        val counts: Map<String, RailCount> = emptyMap(),
    )

    val current: Pending?
        get() = synchronized(lock) {
            loadLocked()
            pending
        }

    fun countsSnapshot(): Map<RailStrategy, RailCount> = synchronized(lock) {
        loadLocked()
        counts.toMap()
    }

    /**
     * Rondt de vorige rij af: hoeveel van die titels staan inmiddels in je kijkgeschiedenis? Een
     * rij die niemand aanzette is één mislukking, niet achttien: er wordt alleen geteld als er
     * echt iets is gekeken. Te vroeg of te oud geeft `null`; te vroeg laat de vraag openstaan.
     */
    fun settle(
        watched: Set<String>,
        now: Long = clock(),
        minimumAgeMs: Long = MINIMUM_AGE_MS,
    ): RailSettleResult? = synchronized(lock) {
        loadLocked()
        val open = pending ?: return null
        if (now - open.shownAt < minimumAgeMs) return null
        pending = null
        if (now - open.shownAt > EXPIRY_MS) {
            saveLocked()
            return null
        }
        val shown = max(1, open.ids.size)
        val hits = open.ids.count { it in watched }
        val count = counts[open.strategy] ?: RailCount()
        counts[open.strategy] = count.copy(
            shown = count.shown + shown,
            watched = count.watched + min(shown, hits),
        )
        saveLocked()
        RailSettleResult(open.strategy, hits, shown)
    }

    /**
     * Onthoudt wat deze rij voorstelde. Een bestaande, nog niet verlopen meting blijft staan: de
     * rij ververst vaker dan je iets aanzet, en de vorige vraag is nog niet beantwoord.
     */
    fun record(strategy: RailStrategy, ids: List<String>, now: Long = clock()) {
        if (ids.isEmpty()) return
        synchronized(lock) {
            loadLocked()
            val open = pending
            if (open != null && now - open.shownAt <= EXPIRY_MS) return
            pending = Pending(strategy, ids.take(MAX_PENDING), now)
            saveLocked()
        }
    }

    fun reset() {
        synchronized(lock) {
            pending = null
            counts = HashMap()
            loaded = true
            runCatching { Files.deleteIfExists(path) }
        }
    }

    private fun loadLocked() {
        if (loaded) return
        loaded = true
        val stored = runCatching {
            if (!Files.exists(path)) return@runCatching null
            json.decodeFromString<Stored>(Files.readString(path))
        }.getOrNull() ?: return
        pending = stored.pending
        counts = HashMap()
        for ((name, count) in stored.counts) {
            val strategy = runCatching { RailStrategy.valueOf(name) }.getOrNull() ?: continue
            counts[strategy] = count
        }
    }

    private fun saveLocked() {
        val stored = Stored(
            pending = pending,
            counts = counts.mapKeys { it.key.name },
        )
        runCatching {
            val parent = path.toAbsolutePath().parent ?: return@runCatching
            Files.createDirectories(parent)
            val temp = path.resolveSibling("${path.fileName}.tmp")
            Files.writeString(temp, json.encodeToString(stored))
            runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
                .getOrElse { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }
        }
    }

    companion object {
        /** Meer titels dan dit onthouden we niet: een rij is achttien titels, dit is ruim genoeg. */
        const val MAX_PENDING = 24
        /** Na een week is "heb je het aangezet" geen antwoord meer op deze rij. */
        const val EXPIRY_MS: Long = 7 * 86_400_000L
        /** Zo lang moet een rij openstaan voordat het antwoord iets zegt. */
        const val MINIMUM_AGE_MS: Long = 12 * 3_600_000L
        /** De rij (en de strategiekeuze) wisselt per vier uur (Apple's `VeyraTasteRail.rotationBucketSeconds`). */
        const val ROTATION_BUCKET_MS: Long = 4 * 3_600_000L

        fun rotationBucket(now: Long = System.currentTimeMillis()): Long = now / ROTATION_BUCKET_MS
    }
}
