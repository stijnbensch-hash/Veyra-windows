package com.veyra.windows.data.playback

import com.veyra.windows.playback.mpv.MpvTrack
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Zet een gedownloade ondertitel gelijk met de film (Apple: `VeyraSubtitleAutoSync`).
 *
 * De maat is een ondertitelspoor uit het bestand zelf, ook als dat een andere taal is: dat loopt altijd gelijk met het
 * beeld. mpv leest dat spoor onzichtbaar mee; [heard] krijgt de regels. Elke twaalf seconden wordt gekeken hoe de
 * gedownloade ondertitel daarop past. Een klein verschil wordt meteen rechtgezet, een grote sprong pas na een tweede
 * meting met nieuwe film.
 *
 * Verschuift de kijker zelf, dan is dat de nieuwe stand en telt alleen film van daarna nog als bewijs.
 */
class SubtitleAutoSync(
    private val lines: List<SubtitleSpan>,
    private val memory: SubtitleSyncStore? = null,
    private val pair: String? = null,
) {
    private data class Sample(val offset: Double, val confidence: Double, val position: Double)

    private val reference = ArrayList<SubtitleSpan>()
    private val samples = ArrayList<Sample>()
    private var pending: Sample? = null
    /** Vanaf hier is de film aaneengesloten meegelezen. */
    private var heardFrom: Double? = null
    private var lastAttempt = Double.NEGATIVE_INFINITY
    private var lastChange = Double.NEGATIVE_INFINITY
    private var hasSettled = false
    private var hasRemembered = false

    /** De stand die eerder bij deze twee releases hoorde, zodat een volgende aflevering meteen goed begint. */
    fun remembered(): Double? = pair?.let { memory?.prior(it) }?.takeIf { abs(it) >= TOLERANCE }

    /** Eén regel van het spoor uit het bestand. */
    fun heard(span: SubtitleSpan) {
        if (span.end <= span.start || span.end - span.start > 600) return
        if (reference.lastOrNull() == span) return
        reference.add(span)
        if (reference.size > MAXIMUM_LINES) reference.removeAt(0)
    }

    /** De film speelt op [position]; roept de speler een paar keer per seconde aan. */
    fun playing(position: Double) {
        if (heardFrom == null) heardFrom = position
    }

    /** Een sprong: wat ervoor gelezen is hoort bij een andere plek. */
    fun jumped() {
        reference.clear()
        heardFrom = null
        forgetMeasurements()
    }

    /** De kijker verschoof zelf; een eerder onthouden stand was dan blijkbaar niet goed genoeg. */
    fun adoptManual(position: Double, wasAutomatic: Boolean) {
        if (wasAutomatic) pair?.let { memory?.forget(it) }
        reference.removeAll { it.start < position }
        heardFrom = position
        hasSettled = true
        lastChange = Double.NEGATIVE_INFINITY
        forgetMeasurements()
    }

    private fun forgetMeasurements() {
        samples.clear()
        pending = null
        lastAttempt = Double.NEGATIVE_INFINITY
    }

    /** De nieuwe verschuiving in seconden, of `null` als er niets hoeft te veranderen. [current] is wat er nu staat. */
    fun measure(position: Double, current: Double): Double? {
        val from = heardFrom ?: return null
        if (position - lastAttempt < ATTEMPT_INTERVAL && position >= lastAttempt) return null
        val end = position - 2
        val start = maxOf(from, end - WINDOW_SECONDS)
        if (end - start < SubtitleAlign.MINIMUM_SECONDS + 1) return null
        lastAttempt = position
        val series = SubtitleAlign.presence(reference, start, ((end - start) / SubtitleAlign.STEP).toInt())
        val found = SubtitleAlign.fit(series, start, lines) ?: return null
        // Een andere beeldsnelheid is met schuiven niet te herstellen: dan blijft staan wat er staat.
        if (found.isDrifting || found.confidence < MINIMUM_CONFIDENCE) return null
        val sample = Sample(found.offset, found.confidence, position)
        samples.add(sample)
        while (samples.size > MAXIMUM_SAMPLES) samples.removeAt(0)
        return decide(sample, current)
    }

    private fun decide(sample: Sample, current: Double): Double? {
        val agreeing = samples.filter { abs(it.offset - sample.offset) <= AGREEMENT }
        val confirmed = agreeing.size >= 2 && sample.position - agreeing.first().position >= FRESH_MATERIAL
        val target = if (confirmed) median(agreeing.map { it.offset }) else sample.offset
        val difference = abs(target - current)
        if (difference < TOLERANCE) {
            pending = null
            hasSettled = true
            if (confirmed) remember(current)
            return null
        }
        // Eén meting is alleen genoeg voor de eerste, heel zekere correctie van een paar seconden.
        val direct = difference <= DIRECT_LIMIT &&
            (confirmed || (!hasSettled && sample.confidence >= FIRST_CONFIDENCE))
        if (!direct) {
            if (sample.confidence < STRONG_CONFIDENCE) return null
            val waiting = pending
            if (waiting == null || abs(waiting.offset - sample.offset) > AGREEMENT) {
                pending = sample
                return null
            }
            if (sample.position - waiting.position < FRESH_MATERIAL) return null
        }
        if (sample.position - lastChange < MINIMUM_GAP) return null
        pending = null
        hasSettled = true
        lastChange = sample.position
        val next = (target * 10).roundToLong() / 10.0
        if (confirmed) remember(next)
        return next
    }

    private fun remember(offset: Double) {
        if (hasRemembered || pair == null) return
        memory?.record(pair, offset)
        hasRemembered = true
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
    }

    companion object {
        /** Met minder regels valt er niets te vergelijken (een spoor met alleen vertaalde borden). */
        const val MINIMUM_LINES = 20
        const val ATTEMPT_INTERVAL = 12.0
        const val WINDOW_SECONDS = 180.0
        const val TOLERANCE = 0.2
        const val DIRECT_LIMIT = 3.0
        const val AGREEMENT = 0.3
        const val FRESH_MATERIAL = 30.0
        const val MINIMUM_GAP = 20.0
        private const val MINIMUM_CONFIDENCE = 0.6
        private const val STRONG_CONFIDENCE = 0.7
        private const val FIRST_CONFIDENCE = 0.9
        private const val MAXIMUM_SAMPLES = 24
        private const val MAXIMUM_LINES = 400

        private val TEXT_CODECS = setOf("subrip", "srt", "ass", "ssa", "mov_text", "webvtt", "text")

        /**
         * Het spoor uit het bestand dat als maat dient: tekst, niet alleen vertaalde borden, en het liefst in de taal die
         * gesproken wordt. `null` als het bestand er geen heeft.
         */
        fun referenceTrack(tracks: List<MpvTrack>, spokenLanguage: String?): MpvTrack? {
            val usable = tracks.filter { !it.external && !it.forced && it.codec?.lowercase() in TEXT_CODECS }
            val spoken = PlaybackLanguages.normalizedLanguage(spokenLanguage)
            return usable.firstOrNull { spoken != null && PlaybackLanguages.normalizedLanguage(it.language) == spoken }
                ?: usable.firstOrNull()
        }
    }
}

@Serializable
data class SubtitleSyncEntry(val offsets: List<Double> = emptyList(), val updatedAt: Long = 0L)

/**
 * Welke verschuiving bij een release van de bron en een release van de ondertitel hoorde (Apple: `VeyraSubtitleSyncMemory`),
 * in `subtitle-sync.json`. Alleen de namen van de releasegroepen, geen titels.
 */
class SubtitleSyncStore(private val file: Path, private val now: () -> Long = System::currentTimeMillis) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun load(): Map<String, SubtitleSyncEntry> = runCatching {
        if (Files.exists(file)) json.decodeFromString<Map<String, SubtitleSyncEntry>>(Files.readString(file)) else emptyMap()
    }.getOrDefault(emptyMap())

    private fun save(entries: Map<String, SubtitleSyncEntry>) {
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(entries))
        }
    }

    /** Het midden van de laatste uitkomsten, alleen als die dicht bij elkaar liggen. */
    @Synchronized
    fun prior(pair: String): Double? {
        val offsets = load()[pair]?.offsets?.sorted()?.takeIf { it.isNotEmpty() } ?: return null
        if (offsets.last() - offsets.first() > MAXIMUM_SPREAD) return null
        return offsets[offsets.size / 2]
    }

    @Synchronized
    fun record(pair: String, offset: Double) {
        if (!offset.isFinite() || abs(offset) > SubtitleAlign.MAX_SHIFT) return
        val entries = load()
        val kept = (entries[pair]?.offsets.orEmpty() + offset).takeLast(MAXIMUM_OFFSETS)
        val next = entries + (pair to SubtitleSyncEntry(kept, now()))
        save(next.entries.sortedByDescending { it.value.updatedAt }.take(MAXIMUM_PAIRS).associate { it.key to it.value })
    }

    @Synchronized
    fun forget(pair: String) {
        val entries = load()
        if (pair in entries) save(entries - pair)
    }

    companion object {
        private const val MAXIMUM_PAIRS = 200
        private const val MAXIMUM_OFFSETS = 5
        private const val MAXIMUM_SPREAD = 1.0

        /** De sleutel, of `null` als een van beide groepen onbekend is: dan is er geen reden dat ze gelijk zouden lopen. */
        fun pair(sourceRelease: String?, subtitleRelease: String?): String? {
            val source = NextEpisode.releaseGroup(sourceRelease) ?: return null
            val subtitle = NextEpisode.releaseGroup(subtitleRelease) ?: return null
            return "$source|$subtitle"
        }
    }
}
