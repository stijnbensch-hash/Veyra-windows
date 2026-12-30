package com.veyra.windows.data.playback

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** Eén stuk tekst op het scherm, in seconden. */
data class SubtitleSpan(val start: Double, val end: Double)

/** Hoe een ondertitel op het beeld past: `beeldtijd = rate * ondertiteltijd + offset`. */
data class SubtitleSyncTiming(
    /** 1 = dezelfde snelheid; anders loopt de ondertitel langzaam weg (een andere beeldsnelheid). */
    val rate: Double = 1.0,
    /** Seconden; positief toont de ondertitel later, net als mpv's `sub-delay`. */
    val offset: Double = 0.0,
    /** 0..1: hoe zeker de uitkomst is. */
    val confidence: Double = 0.0,
) {
    val isDrifting: Boolean get() = abs(rate - 1) >= SubtitleAlign.MINIMUM_RATE_CHANGE
}

/** De beste plek met alles wat nodig is om hem te beoordelen. */
data class SubtitleAlignment(
    val offset: Double,
    val confidence: Double,
    val peak: Double,
    /** Afstand tot de beste andere plek. */
    val margin: Double,
    /** Hoeveel standaardafwijkingen de piek boven de rest uitsteekt. */
    val significance: Double,
)

/**
 * Zoekt de verschuiving waarbij een ondertitel gelijk loopt met een ander spoor (Apple: `VeyraSubtitleAlign`, Google TV:
 * `SubtitleAlign`; dezelfde grenzen). Beide worden een reeks nullen en enen per tiende seconde ("staat er tekst?"); de
 * verschuiving is de plek waar ze het best overeenkomen. Alleen een uitkomst die duidelijk beter is dan elke andere plek
 * telt: bij twijfel niets doen is beter dan gokken.
 */
object SubtitleAlign {
    const val STEP = 0.1
    const val MINIMUM_RATE_CHANGE = 0.002
    /** Zo ver wordt naar beide kanten gezocht, gelijk aan de grens van de bediening. */
    const val MAX_SHIFT = 60.0
    /** Minder vergelijkingsmateriaal dan dit (seconden) zegt te weinig. */
    const val MINIMUM_SECONDS = 60.0
    const val MINIMUM_PEAK = 0.30
    const val MINIMUM_MARGIN = 0.10
    /** Tussen twee reeksen zonder verband komt een piek van drie à vier standaardafwijkingen toevallig voor. */
    const val MINIMUM_SIGNIFICANCE = 6.0
    /** Plekken binnen zoveel seconden horen bij dezelfde piek. */
    const val PEAK_WIDTH = 1.5
    /** Een piek die zo hoog is laat geen twijfel; verder zoeken naar een andere snelheid heeft dan geen zin. */
    const val STRONG_PEAK = 0.85

    /** Snelheden die tussen echte uitgaven van dezelfde titel voorkomen, beide kanten op. */
    private val RATE_CANDIDATES = listOf(
        25.0 / 23.976, 23.976 / 25.0,
        25.0 / 24.0, 24.0 / 25.0,
        30.0 / 25.0, 25.0 / 30.0,
        29.97 / 23.976, 23.976 / 29.97,
    )

    /** De reeks (0 of 1 per [STEP]) van [spans] vanaf [from]. */
    fun presence(spans: List<SubtitleSpan>, from: Double, count: Int): FloatArray {
        val series = FloatArray(maxOf(0, count))
        for (span in spans) {
            if (span.end <= span.start) continue
            val first = maxOf(0, ((span.start - from) / STEP).toInt())
            val last = minOf(count - 1, ((span.end - from) / STEP).toInt() - 1)
            for (index in first..last) series[index] = 1f
        }
        return series
    }

    /** De best passende lijn; een vaste verschuiving wint tenzij een andere snelheid duidelijk beter past. */
    fun fit(reference: FloatArray, referenceStart: Double, spans: List<SubtitleSpan>): SubtitleSyncTiming? {
        val fixed = align(reference, referenceStart, spans)
        val constant = fixed?.let { SubtitleSyncTiming(1.0, it.offset, it.confidence) }
        if (fixed != null && fixed.peak >= STRONG_PEAK && fixed.confidence >= 0.9) return constant
        val best = RATE_CANDIDATES
            .mapNotNull { rate -> align(reference, referenceStart, spans, rate)?.let { rate to it } }
            .maxByOrNull { (_, found) -> found.peak }
            ?: return constant
        val (rate, found) = best
        if (fixed != null && found.peak < fixed.peak + MINIMUM_MARGIN) return constant
        return SubtitleSyncTiming((rate * 10_000).roundToLong() / 10_000.0, found.offset, minOf(found.confidence, 0.9))
    }

    /** De beste verschuiving bij één snelheid, of `null` als die niet duidelijk genoeg is. */
    fun align(
        reference: FloatArray,
        referenceStart: Double,
        spans: List<SubtitleSpan>,
        rate: Double = 1.0,
    ): SubtitleAlignment? = best(reference, referenceStart, spans, rate)?.takeIf {
        it.peak >= MINIMUM_PEAK && it.margin >= MINIMUM_MARGIN && it.significance >= MINIMUM_SIGNIFICANCE
    }

    private fun best(
        reference: FloatArray,
        referenceStart: Double,
        spans: List<SubtitleSpan>,
        rate: Double,
    ): SubtitleAlignment? {
        val count = reference.size
        if (count * STEP < MINIMUM_SECONDS || spans.isEmpty()) return null
        val shifts = (MAX_SHIFT / STEP).roundToInt()
        val lines = if (rate == 1.0) spans else spans.map { SubtitleSpan(it.start * rate, it.end * rate) }

        // Alles stil of alles tekst zegt niets.
        val mean = reference.sum() / count
        val variance = mean * (1 - mean)
        if (variance <= 0.01f) return null
        val centred = FloatArray(count) { reference[it] - mean }

        // De ondertitel op de tijden van de referentie, met aan beide kanten ruimte voor de verschuiving.
        val candidate = presence(lines, referenceStart - MAX_SHIFT, count + 2 * shifts)
        val prefix = FloatArray(candidate.size + 1)
        for (index in candidate.indices) prefix[index + 1] = prefix[index] + candidate[index]
        val scores = DoubleArray(2 * shifts + 1) { -1.0 }
        for (index in scores.indices) {
            val base = 2 * shifts - index
            val share = (prefix[base + count] - prefix[base]) / count
            val spread = share * (1 - share)
            if (spread <= 0.0004f) continue
            var dot = 0f
            for (i in 0 until count) dot += centred[i] * candidate[base + i]
            scores[index] = (dot / (count * sqrt(variance) * sqrt(spread))).toDouble()
        }

        val bestIndex = scores.indices.maxByOrNull { scores[it] } ?: return null
        val peak = scores[bestIndex]
        if (peak <= -1.0) return null
        val guard = (PEAK_WIDTH / STEP).roundToInt()
        val rest = scores.indices.filter { abs(it - bestIndex) > guard && scores[it] > -1.0 }.map { scores[it] }
        if (rest.isEmpty()) return null
        val restMean = rest.average()
        val deviation = sqrt(rest.sumOf { (it - restMean) * (it - restMean) } / rest.size)
        val margin = peak - rest.max()
        return SubtitleAlignment(
            offset = (bestIndex - shifts).toLong() / 10.0,
            confidence = (minOf(1.0, peak / 0.5) * minOf(1.0, margin / 0.15)).coerceAtLeast(0.0),
            peak = peak,
            margin = margin,
            significance = if (deviation > 0) (peak - restMean) / deviation else 0.0,
        )
    }
}
