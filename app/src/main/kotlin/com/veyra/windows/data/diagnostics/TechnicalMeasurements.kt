package com.veyra.windows.data.diagnostics

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/**
 * Eén technische afspeelmeting (Apple: `VeyraTechnicalEvents`, contract versie 1.2.0), ingekort tot
 * wat Windows lokaal meet en toont. Bewust alleen getallen en vaste woorden: nooit een titel,
 * bronnaam, adres of vrije tekst. De meting verlaat dit apparaat niet.
 */
@Serializable
data class PlaybackMeasurement(
    val startedAt: Long,
    /** "film", "serie" of "live". */
    val kind: String,
    /** "mpv". */
    val backend: String = "mpv",
    /** Tijd tot het eerste beeld, in milliseconden; null als het nooit zover kwam. */
    val firstFrameMs: Long? = null,
    /** Hoe lang de kijker het beeld zag, in seconden. */
    val watchedSeconds: Double = 0.0,
    /** De duur van de bron, in seconden (0 als die niet bekend was). */
    val durationSeconds: Double = 0.0,
    /** Hoe vaak de speler moest wachten op buffer. */
    val rebufferCount: Int = 0,
    /** Hoe lang er samen gebufferd werd, in milliseconden. */
    val rebufferMs: Long = 0,
    /** "eof", "stopped", "error" of "unknown". */
    val endReason: String = "unknown",
) {
    val kindLabel: String
        get() = when (kind) {
            "film" -> "Film"
            "serie" -> "Serie"
            "live" -> "Live tv"
            else -> kind
        }

    val endLabel: String
        get() = when (endReason) {
            "eof" -> "Uitgekeken"
            "stopped" -> "Gestopt"
            "error" -> "Fout"
            else -> "Onbekend"
        }
}

/**
 * Bewaart de technische afspeelmetingen van dit apparaat (Apple: `VeyraTechnicalEventBuffer`):
 * alleen de laatste [maxEntries] en hoogstens [retentionDays] dagen oud. De wachtrij staat in
 * `measurements.json`, net als de andere persoonlijke bestanden. Zonder opt-in wordt er niets
 * vastgelegd; de schakelaar staat in `AppSettings.technicalMeasurements`.
 */
class TechnicalMeasurementStore(
    val file: Path,
    private val maxEntries: Int = DEFAULT_MAX,
    private val retentionDays: Int = DEFAULT_RETENTION_DAYS,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private fun load(): MutableList<PlaybackMeasurement> = runCatching {
        if (!Files.exists(file)) return@runCatching mutableListOf()
        val text = Files.readString(file)
        runCatching { json.decodeFromString<List<PlaybackMeasurement>>(text) }
            .getOrElse {
                runCatching { Files.writeString(file.resolveSibling("${file.fileName}.unreadable"), text) }
                mutableListOf()
            }
    }.getOrDefault(mutableListOf()).toMutableList()

    /** De bewaarde metingen, oudste eerst, zonder wat ouder is dan de bewaartermijn. */
    @Synchronized
    fun all(): List<PlaybackMeasurement> {
        val cutoff = now() - retentionDays * DAY_MS
        return load().filter { it.startedAt >= cutoff }
    }

    @Synchronized
    fun count(): Int = all().size

    /** Legt één meting vast en ruimt oude metingen op. Valt stil terug als schrijven niet lukt. */
    @Synchronized
    fun record(measurement: PlaybackMeasurement) {
        val now = now()
        val cutoff = now - retentionDays * DAY_MS
        val kept = load()
            .filter { it.startedAt >= cutoff && it.startedAt != measurement.startedAt }
            .toMutableList()
        kept.add(measurement)
        val trimmed = kept.sortedBy { it.startedAt }.takeLast(maxEntries)
        runCatching {
            file.toAbsolutePath().parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(trimmed))
        }
    }

    @Synchronized
    fun clear() {
        runCatching {
            file.toAbsolutePath().parent?.let { Files.createDirectories(it) }
            Files.writeString(file, "[]")
        }
    }

    /** Eén regel samenvatting voor "Metingen bekijken": hoeveel, gemiddelde tijd tot beeld en buffering. */
    fun summary(entries: List<PlaybackMeasurement> = all()): String {
        if (entries.isEmpty()) return "Nog geen metingen."
        val withFrame = entries.mapNotNull { it.firstFrameMs }
        val averageFrame = withFrame.takeIf { it.isNotEmpty() }?.average()?.toLong()
        val rebuffers = entries.sumOf { it.rebufferCount }
        val parts = mutableListOf("${entries.size} ${if (entries.size == 1) "meting" else "metingen"}")
        if (averageFrame != null) parts += "gemiddeld ${averageFrame / 1000.0} s tot eerste beeld"
        parts += "$rebuffers ${if (rebuffers == 1) "bufferpauze" else "bufferpauzes"}"
        return parts.joinToString(" · ")
    }

    companion object {
        const val DEFAULT_MAX = 200
        const val DEFAULT_RETENTION_DAYS = 7
        private const val DAY_MS = 24L * 60 * 60 * 1000
    }
}

/**
 * Volgt één afspeelsessie zonder de speler te raken: leest alleen wat `MpvState` al zegt en maakt
 * bij het sluiten één meting. Een overgang naar bufferen telt als één bufferpauze, hoe lang die ook
 * duurt; de eerste keer `loaded` is het eerste beeld.
 */
class PlaybackMeasurementRecorder(
    private val kind: String,
    private val startedAt: Long,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var firstFrameAt: Long? = null
    private var bufferingSince: Long? = null
    private var rebufferCount: Int = 0
    private var rebufferMs: Long = 0
    private var sawLoaded = false
    private var lastPosition: Double = 0.0
    private var lastDuration: Double = 0.0
    private var lastEndReason: String = "unknown"

    /** Elke nieuwe momentopname van de speler; roepingen zonder wijziging doen niets bijzonders. */
    fun onSnapshot(loaded: Boolean, buffering: Boolean, positionSeconds: Double, durationSeconds: Double) {
        val now = clock()
        if (loaded) {
            if (!sawLoaded) {
                sawLoaded = true
                firstFrameAt = now
            }
            if (buffering && bufferingSince == null) {
                bufferingSince = now
                // De eerste laadbeurt is geen bufferpauze: die telt vanaf het eerste beeld.
                if (now > (firstFrameAt ?: now)) rebufferCount += 1
            } else if (!buffering && bufferingSince != null) {
                rebufferMs += (now - (bufferingSince ?: now)).coerceAtLeast(0)
                bufferingSince = null
            }
        }
        if (positionSeconds.isFinite() && positionSeconds >= 0.0) lastPosition = positionSeconds
        if (durationSeconds.isFinite() && durationSeconds > 0.0) lastDuration = durationSeconds
    }

    fun noteEnd(reason: String) {
        lastEndReason = reason
    }

    /** Of er al een einde (uitgekeken, fout of gestopt) is vastgelegd. */
    fun endReasonWasUnknown(): Boolean = lastEndReason == "unknown"

    /** De meting bij het sluiten van de speler. */
    fun finish(): PlaybackMeasurement {
        val now = clock()
        val first = firstFrameAt
        val firstMs = first?.let { (it - startedAt).coerceAtLeast(0) }
        val watched = if (first != null) ((now - first) / 1000.0).coerceAtLeast(0.0) else 0.0
        val openBuffer = bufferingSince?.let { (now - it).coerceAtLeast(0) }
        return PlaybackMeasurement(
            startedAt = startedAt,
            kind = kind,
            firstFrameMs = firstMs,
            watchedSeconds = watched,
            durationSeconds = lastDuration,
            rebufferCount = rebufferCount,
            rebufferMs = rebufferMs + (openBuffer ?: 0),
            endReason = lastEndReason,
        )
    }
}
