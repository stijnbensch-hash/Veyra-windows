package com.veyra.windows.data.home

import com.veyra.windows.data.personal.WatchEvent
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/**
 * Wat je op dit moment van de week kijkt, niet wat je gemiddeld kijkt (Apple's
 * `VeyraDaypartTaste` en `VeyraDaypartProfile.bucket`, 27 december 2026).
 *
 * Het smaakprofiel telt alles op: iemand die 's avonds misdaad kijkt en in het weekend komedie,
 * krijgt één gemiddelde dat geen van beide is. Deze laag leert per dagdeel (acht vakken: werkdag
 * of weekend, en nacht, ochtend, middag of avond) welke genres je daar kiest, en geeft het
 * profiel een kleine correctie van maximaal ±15% op de genres die er al gewicht hadden.
 * Zonder genoeg kijkbeurten in dit dagdeel verandert er niets.
 */
object DaypartTaste {
    /** Minder dan dit in een dagdeel is toeval, geen gewoonte. */
    const val MINIMUM_EXAMPLES = 6
    /** Per genre: minstens zoveel titels in het dagdeel voordat het genre een duwtje krijgt. */
    const val MINIMUM_GENRE_EXAMPLES = 2
    /** De grootste correctie: nooit meer dan 15% op of neer. */
    const val STRENGTH = 0.15

    /** Eén titel uit de kijkgeschiedenis met de genres die hij in het smaakprofiel draagt. */
    data class Example(val genres: List<String>, val watchedAt: Long)

    /** Het dagdeel van dit tijdstip: "weekday-evening", "weekend-morning", enzovoort. */
    fun bucket(timestamp: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val moment = Instant.ofEpochMilli(timestamp).atZone(zone)
        val part = when (moment.hour) {
            in 0..5 -> "night"
            in 6..11 -> "morning"
            in 12..17 -> "afternoon"
            else -> "evening"
        }
        val weekend = moment.dayOfWeek == DayOfWeek.SATURDAY || moment.dayOfWeek == DayOfWeek.SUNDAY
        return (if (weekend) "weekend-" else "weekday-") + part
    }

    /**
     * De correctie per genre voor dit dagdeel. `1` betekent: geen verschil met je gemiddelde.
     * De maat is de verhouding tussen hoe vaak je dit genre in dit dagdeel kiest en hoe vaak je
     * het gemiddeld kiest, begrensd op 0,5 tot 2 vóór het schalen naar ±15%.
     */
    fun multipliers(
        examples: List<Example>,
        bucket: String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Map<String, Double> {
        if (examples.count { it.genres.isNotEmpty() } < MINIMUM_EXAMPLES) return emptyMap()
        val overall = HashMap<String, Int>()
        val inBucket = HashMap<String, Int>()
        var bucketTotal = 0
        var overallTotal = 0
        for (example in examples) {
            if (example.genres.isEmpty()) continue
            overallTotal += 1
            for (genre in example.genres.toSet()) overall[genre] = (overall[genre] ?: 0) + 1
            if (bucket(example.watchedAt, zone) != bucket) continue
            bucketTotal += 1
            for (genre in example.genres.toSet()) inBucket[genre] = (inBucket[genre] ?: 0) + 1
        }
        if (bucketTotal < MINIMUM_EXAMPLES || overallTotal <= 0) return emptyMap()

        val result = HashMap<String, Double>()
        for ((genre, count) in inBucket) {
            if (count < MINIMUM_GENRE_EXAMPLES) continue
            val here = count.toDouble() / bucketTotal
            val everywhere = (overall[genre] ?: 0).toDouble() / overallTotal
            if (everywhere <= 0.0) continue
            val ratio = (here / everywhere).coerceIn(0.5, 2.0)
            result[genre] = 1.0 + STRENGTH * (ratio - 1.0)
        }
        return result
    }

    /**
     * Past de correctie toe op de genre-gewichten van het profiel. Alleen genres die al gewicht
     * hadden worden aangepast: een dagdeel mag geen genre binnenhalen dat je nooit kiest.
     */
    fun adjusted(weights: Map<String, Double>, multipliers: Map<String, Double>): Map<String, Double> {
        if (multipliers.isEmpty() || weights.isEmpty()) return weights
        val result = LinkedHashMap(weights)
        for ((genre, factor) in multipliers) {
            val value = result[genre] ?: continue
            result[genre] = (value * factor).coerceIn(0.0, 1.0)
        }
        return result
    }

    /**
     * De voorbeelden uit de eigen kijkgeschiedenis, één per titel (afleveringen van dezelfde
     * serie tellen samen, zoals Apple's `VeyraTasteSignals.titleKey`). Alleen kijkbeurten met
     * genres uit de catalogus doen mee; wat van Trakt of Kronix kwam draagt die niet.
     */
    fun examples(events: List<WatchEvent>): List<Example> {
        data class Seed(val genres: MutableSet<String> = LinkedHashSet(), var watchedAt: Long = 0L)
        val grouped = LinkedHashMap<String, Seed>()
        for (event in events) {
            if (event.genres.isEmpty()) continue
            val key = titleKey(event.contentId)
            val seed = grouped.getOrPut(key) { Seed() }
            seed.genres.addAll(event.genres)
            if (event.startedAt > seed.watchedAt) seed.watchedAt = event.startedAt
        }
        return grouped.values.map { Example(it.genres.toList(), it.watchedAt) }
    }

    /** De sleutel op titelniveau: een aflevering hoort bij haar serie (`tmdb:tv:<id>:<s>:<e>`). */
    fun titleKey(contentId: String): String {
        if (contentId.startsWith("tmdb:tv:")) {
            val parts = contentId.split(':')
            if (parts.size >= 3) return "tmdb:tv:${parts[2]}"
        }
        return contentId
    }
}
