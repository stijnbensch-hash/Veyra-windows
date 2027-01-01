package com.veyra.windows.data.iptv

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/**
 * Mag een verse gids de bewaarde vervangen (Apple: `VeyraThinGuideRule`)?
 *
 * Een aanbieder stuurt soms een gids die wel klopt van vorm maar bijna leeg is, en die kwam dan over de goede heen, ook
 * op schijf. Wat telt is voor hoeveel zenders er nog iets komt: een oude gids die op is, houdt niets tegen. Komt de
 * kleine gids een tweede keer, dan geldt hij gewoon.
 */
object ThinGuideRule {
    /** Bij een handvol zenders zegt de helft niets. */
    const val SMALLEST = 20

    fun keepsSaved(fresh: Int, saved: Int, refusedBefore: Boolean): Boolean =
        !refusedBefore && saved >= SMALLEST && fresh * 2 < saved

    /** Voor hoeveel zenders er nu of later nog een uitzending in deze gids staat. */
    fun coverage(guide: Map<String, List<IptvProgramme>>, now: Long): Int =
        guide.values.count { list -> list.lastOrNull { it.end > now } != null }
}

/**
 * Hoe lang de programmagids met rust blijft voordat de app hem vanzelf opnieuw vraagt
 * (Apple's `VeyraGuideDownloadPace`, 27 december 2026, `39fb6395`, uitgebreid in `5c6129c2`):
 * een aanbieder die de gids niet levert kreeg anders bij elke ronde dezelfde vraag en dat is voor
 * zo'n server juist een reden om het adres te weren. Na elke mislukking wacht de app langer
 * (2, 10, 30, 60 en 120 minuten); een expliciete "Vernieuwen" van de kijker telt niet mee en
 * vraagt meteen opnieuw. De stand staat op schijf ([GuideDownloadPaceStore]), zodat een herstart
 * van de app de aanbieder niet meteen opnieuw belast.
 */
class GuideDownloadPace {
    enum class Outcome { Open, Loaded, Failed }

    var outcome: Outcome = Outcome.Open
        private set

    /** Hoe vaak de laatste reeks is mislukt (1 tot en met de lengte van [AFTER_FAILURE_MS]). */
    var failures: Int = 0
        private set

    private var changedAt: Long? = null
    private var before: Long? = null

    /** Mag er op [now] een download beginnen? [hasGuide] zegt of er al een gids te zien is. */
    fun mayStart(hasGuide: Boolean, now: Long): Boolean {
        val changed = changedAt ?: return true
        return now - changed >= waitMs(hasGuide)
    }

    fun waitMs(hasGuide: Boolean): Long = when (outcome) {
        Outcome.Open -> SHORTEST_MS
        Outcome.Loaded -> if (hasGuide) AFTER_LOADING_MS else SHORTEST_MS
        Outcome.Failed -> AFTER_FAILURE_MS[minOf(maxOf(failures, 1), AFTER_FAILURE_MS.size) - 1]
    }

    val hasFailed: Boolean get() = outcome == Outcome.Failed

    /** Wanneer de laatste ronde begon of eindigde (epoch-ms), of `null` als er nog niets gevraagd is. */
    val lastChangeMs: Long? get() = changedAt

    fun started(now: Long) {
        before = changedAt
        changedAt = now
    }

    /** Er speelde iets van deze aanbieder, dus er is niets gevraagd: deze ronde telt niet (Apple: `withdrawn`). */
    fun withdrawn() {
        changedAt = before
    }

    fun loaded(now: Long) {
        outcome = Outcome.Loaded
        failures = 0
        changedAt = now
    }

    fun failed(now: Long) {
        failures = if (outcome == Outcome.Failed) minOf(failures + 1, AFTER_FAILURE_MS.size) else 1
        outcome = Outcome.Failed
        changedAt = now
    }

    /** Een eerder bewaarde stand terughalen (Apple's `VeyraGuideDownloadPace(record:)`). */
    fun restore(outcome: Outcome, failures: Int, changedAtMs: Long?) {
        this.outcome = outcome
        this.failures = if (outcome == Outcome.Failed) maxOf(1, failures) else 0
        this.changedAt = changedAtMs
    }

    companion object {
        /** Ondergrens tussen twee downloads als er geen reden is om langer te wachten. */
        const val SHORTEST_MS: Long = 60_000L

        /** Een gids van een uur oud is de nieuwste: opnieuw ophalen brengt niets en belast de aanbieder. */
        const val AFTER_LOADING_MS: Long = 60 * 60_000L

        /** Wacht na een mislukking: 2, 10, 30 en 60 minuten, daarna twee uur (`5c6129c2`). */
        val AFTER_FAILURE_MS: List<Long> = listOf(
            2 * 60_000L,
            10 * 60_000L,
            30 * 60_000L,
            60 * 60_000L,
            120 * 60_000L,
        )
    }
}

/** Eén bewaarde ruststand op schijf, zoals Apple's `VeyraGuideDownloadPace.Record`. */
@Serializable
private data class GuidePaceRecord(
    val state: String = "open",
    val failures: Int = 0,
    val changedAt: Long? = null,
)

/**
 * Bewaart de downloadrust per gids (Apple: `VeyraGuideDownloadPace.stored` / `update` /
 * `forget` / `forgetAll`, `5c6129c2`). Wat ouder is dan zeven dagen zegt niets meer en wordt
 * bij het lezen en schrijven weggeknipt.
 */
class GuideDownloadPaceStore(
    private val file: Path = AppPaths.dataDir().resolve("iptv-guide-pace.json"),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun stored(identifier: String): GuideDownloadPace = synchronized(lock) {
        val record = records()[identifier] ?: return GuideDownloadPace()
        return record.toPace()
    }

    fun save(identifier: String, pace: GuideDownloadPace) {
        synchronized(lock) {
            val changedAt = pace.lastChangeMs ?: return
            val map = records().toMutableMap()
            map[identifier] = GuidePaceRecord(
                state = when (pace.outcome) {
                    GuideDownloadPace.Outcome.Open -> "open"
                    GuideDownloadPace.Outcome.Loaded -> "loaded"
                    GuideDownloadPace.Outcome.Failed -> "failed"
                },
                failures = pace.failures,
                changedAt = changedAt,
            )
            write(map)
        }
    }

    fun forget(identifier: String) {
        synchronized(lock) {
            val map = records().toMutableMap()
            if (map.remove(identifier) != null) write(map)
        }
    }

    fun forgetAll() {
        synchronized(lock) { runCatching { Files.deleteIfExists(file) } }
    }

    private fun records(): Map<String, GuidePaceRecord> = runCatching {
        if (!Files.exists(file)) {
            emptyMap()
        } else {
            val decoded = json.decodeFromString<Map<String, GuidePaceRecord>>(Files.readString(file))
            val cutoff = clock() - KEEP_MS
            decoded.filterValues { record -> (record.changedAt ?: Long.MIN_VALUE) >= cutoff }
        }
    }.getOrDefault(emptyMap())

    private fun write(map: Map<String, GuidePaceRecord>) {
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(map))
        }
    }

    private fun GuidePaceRecord.toPace(): GuideDownloadPace = GuideDownloadPace().also { pace ->
        pace.restore(
            outcome = when (state) {
                "loaded" -> GuideDownloadPace.Outcome.Loaded
                "failed" -> GuideDownloadPace.Outcome.Failed
                else -> GuideDownloadPace.Outcome.Open
            },
            failures = failures,
            changedAtMs = changedAt,
        )
    }

    companion object {
        const val KEEP_MS: Long = 7 * 86_400_000L
    }
}
