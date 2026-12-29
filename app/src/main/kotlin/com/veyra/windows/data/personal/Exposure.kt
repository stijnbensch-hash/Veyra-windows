package com.veyra.windows.data.personal

import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.CatalogItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Hoe vaak een titel al in een rij stond zonder dat je hem opende (Apple: `VeyraExposure`).
 * Elke keer dat een titel werd getoond en niet werd aangezet, zakt hij een stukje; open je hem
 * alsnog, dan verdwijnt de korting. De korting vervalt met de tijd (halvering in twee weken) en
 * is begrensd, zodat herhaling de smaak bijstelt en niet vervangt.
 */
@Serializable
data class ExposureEntry(
    val shown: Int = 0,
    val opened: Int = 0,
    val lastShown: Long = Long.MIN_VALUE,
)

@Serializable
data class ExposureState(
    val entries: Map<String, ExposureEntry> = emptyMap(),
) {
    /** Hoeveel deze titel zakt door herhaling (0...1,2). */
    fun penalty(id: String, now: Long = System.currentTimeMillis()): Double {
        val entry = entries[id] ?: return 0.0
        val misses = max(0, entry.shown - entry.opened)
        if (misses <= 0) return 0.0
        if (entry.lastShown == Long.MIN_VALUE) return 0.0
        val age = max(0.0, (now - entry.lastShown).coerceAtLeast(0L) / DAY_MS)
        val decay = 0.5.pow(age / HALF_LIFE_DAYS)
        return min(MAXIMUM_PENALTY, misses * PENALTY_PER_MISS * decay)
    }

    /** Titels die te vaak zijn getoond zonder opening: de kop van de rij mag hiervoor wijken. */
    fun stale(now: Long = System.currentTimeMillis()): Set<String> =
        entries.asSequence()
            .filter { (id, entry) -> entry.shown - entry.opened >= STALE_AFTER && penalty(id, now) >= MAXIMUM_PENALTY * 0.5 }
            .map { it.key }
            .toSet()

    /**
     * Deze titels stonden in een rij. Een titel binnen dezelfde drie uur telt als hetzelfde
     * kijkmoment: anders telt elke ronde van de hero en elke verversing van een rij mee en staat
     * na een avond alles op de grootste korting.
     */
    fun recording(shown: List<String>, now: Long = System.currentTimeMillis()): ExposureState {
        if (shown.isEmpty()) return this
        val result = entries.toMutableMap()
        for (id in shown) {
            val entry = result[id] ?: ExposureEntry()
            val last = entry.lastShown
            if (last != Long.MIN_VALUE && now - last < SAME_SITTING_MS) continue
            result[id] = entry.copy(shown = entry.shown + 1, lastShown = now)
        }
        return trimmed(result)
    }

    /** Deze titels ben je daarna gaan kijken: de korting verdwijnt en de titel wordt vergeten. */
    fun settling(watched: Collection<String>): ExposureState {
        if (watched.isEmpty() || entries.isEmpty()) return this
        val result = entries.toMutableMap()
        for (id in watched) result.remove(id)
        return copy(entries = result)
    }

    /** Wat je het langst niet zag valt weg: daarvan is de korting toch al bijna vervallen. */
    private fun trimmed(source: Map<String, ExposureEntry>): ExposureState {
        if (source.size <= MAX_ENTRIES) return copy(entries = source)
        val kept = source.entries
            .sortedByDescending { it.value.lastShown }
            .take(MAX_ENTRIES)
            .associate { it.key to it.value }
        return copy(entries = kept)
    }

    companion object {
        const val MAX_ENTRIES = 600
        const val SAME_SITTING_MS: Long = 3 * 3_600_000L
        const val HALF_LIFE_DAYS = 14.0
        const val PENALTY_PER_MISS = 0.18
        const val MAXIMUM_PENALTY = 1.2
        const val STALE_AFTER = 4
        private const val DAY_MS = 86_400_000.0
    }
}

/** De sleutel waaronder een titel in de blootstellingstelling staat: dezelfde als in de geschiedenis. */
object ExposureKeys {
    fun of(item: CatalogItem): String {
        val key = TitleKey.of(item)
        return TitleKey.contentId(key) ?: key
    }
}

/** Het bestand van dit apparaat (`exposure.json`), met dezelfde begrensde, atomaire opslag als de rest. */
class ExposureStore(
    private val path: Path = AppPaths.dataDir().resolve("exposure.json"),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    private var stored: ExposureState? = null

    val current: ExposureState
        get() = synchronized(lock) { loadLocked() }

    fun penalty(id: String, now: Long = clock()): Double = current.penalty(id, now)

    fun recordShown(ids: Collection<String>, now: Long = clock()) {
        if (ids.isEmpty()) return
        synchronized(lock) {
            val before = loadLocked()
            val after = before.recording(ids.distinct(), now)
            if (after != before) saveLocked(after)
        }
    }

    fun settle(ids: Collection<String>) {
        if (ids.isEmpty()) return
        synchronized(lock) {
            val before = loadLocked()
            val after = before.settling(ids)
            if (after != before) saveLocked(after)
        }
    }

    fun reset() {
        synchronized(lock) {
            stored = ExposureState()
            runCatching { Files.deleteIfExists(path) }
        }
    }

    private fun loadLocked(): ExposureState {
        stored?.let { return it }
        val loaded = runCatching {
            if (!Files.exists(path)) ExposureState()
            else json.decodeFromString<ExposureState>(Files.readString(path))
        }.getOrElse { ExposureState() }
        stored = loaded
        return loaded
    }

    private fun saveLocked(value: ExposureState) {
        stored = value
        runCatching {
            val parent = path.toAbsolutePath().parent ?: return@runCatching
            Files.createDirectories(parent)
            val temp = path.resolveSibling("${path.fileName}.tmp")
            Files.writeString(temp, json.encodeToString(value))
            runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
                .getOrElse { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }
        }
    }
}
