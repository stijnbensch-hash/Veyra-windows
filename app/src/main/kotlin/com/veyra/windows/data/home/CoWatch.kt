package com.veyra.windows.data.home

import com.veyra.windows.data.personal.WatchEvent
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min

/**
 * Wat je achter elkaar keek, hoort bij elkaar (Apple's `VeyraCoWatch` en `VeyraCoWatchStore`,
 * 29 december 2026).
 *
 * De kijkgeschiedenis wordt als sessies gelezen: titels die binnen zes uur van elkaar zijn
 * gekeken. Een serie die je op één avond uitkeek is een sterker signaal dan een titel die je
 * alleen aanzette. De matrix geeft elke titel een clustergewicht (hoe sterk zit hij in een
 * terugkerend patroon) en onthoudt de sterkste randen tussen titels, zodat
 * [TasteGraph] vanuit je zaadjes door je eigen kijkpatroon kan lopen.
 */
@Serializable
data class CoWatchEntry(
    val sessions: Int = 0,
    val partners: Int = 0,
    val links: Int = 0,
)

@Serializable
data class CoWatchMatrix(
    /** Sleutel is `movie:<id>` of `tv:<id>`: precies de sleutel die een aanbeveling ook heeft. */
    val entries: Map<String, CoWatchEntry> = emptyMap(),
    /** Per titel de sterkste titels waarmee hij in een sessie zat. */
    val edges: Map<String, List<String>> = emptyMap(),
    val sessions: Int = 0,
    /** De grootste `links` in deze matrix; alleen om naar 0...1 te kunnen schalen. */
    val peak: Int = 1,
) {
    fun entry(key: String): CoWatchEntry? = entries[key]

    /** 0...1: hoe sterk deze titel in een terugkerend kijkpatroon zit. */
    fun clusterWeight(key: String): Double {
        val entry = entries[key] ?: return 0.0
        if (peak <= 0) return 0.0
        return min(1.0, entry.links.toDouble() / peak.toDouble())
    }

    /** Genoeg sessies om iets te durven zeggen. Anders blijft het bij de gewone weging. */
    val isUsable: Boolean get() = sessions >= 6 && entries.size >= 10

    fun neighbors(key: String): List<String> = edges[key].orEmpty()

    companion object {
        /** Zo lang na de vorige titel begint een nieuwe sessie. Zes uur: een avond, niet een week. */
        const val SESSION_GAP_MS: Long = 6 * 3_600_000L
        /** Meer titels dan dit is geen sessie meer maar een gewoonte; ze tellen dan niet als paar. */
        const val MAX_PER_SESSION = 8
        /** Begrensd bestand: de sterkste patronen blijven. */
        const val MAX_ENTRIES = 400
        /** Meer buren dan dit per titel maakt de graaf niet beter, alleen groter. */
        const val MAX_NEIGHBORS = 8
        /** Hoeveel een titel uit een kijkpatroon zwaarder als zaadje weegt. */
        const val SEED_BOOST = 0.35

        /**
         * De titelsleutel uit een content-id: `tmdb:movie:603:s1e2` wordt `movie:603`.
         * Alles wat geen tmdb-titel is, levert niets op: daar kan een aanbeveling niet naar wijzen.
         */
        fun titleKey(contentId: String): String? {
            val parts = contentId.split(':')
            if (parts.size < 3 || parts[0] != "tmdb") return null
            val kind = parts[1]
            if (kind != "movie" && kind != "tv") return null
            if (parts[2].toLongOrNull()?.takeIf { it > 0 } == null) return null
            return "$kind:${parts[2]}"
        }

        /**
         * Leest de geschiedenis als sessies en telt welke titels samen voorkomen. Eén titel per
         * sessie (afleveringen van dezelfde serie tellen samen), en alleen tmdb-titels.
         */
        fun build(events: List<WatchEvent>, sessionGapMs: Long = SESSION_GAP_MS): CoWatchMatrix {
            // Eén tijdstip per titel: het laatst bekeken moment, zoals Apple's samenvatting.
            val watched = LinkedHashMap<String, Long>()
            for (event in events) {
                val key = titleKey(event.contentId) ?: continue
                val existing = watched[key]
                if (existing == null || event.startedAt > existing) watched[key] = event.startedAt
            }
            val sorted = watched.entries.sortedBy { it.value }
            if (sorted.size < 2) return CoWatchMatrix()

            val grouped = ArrayList<Set<String>>()
            var current = LinkedHashSet<String>()
            var last = sorted.first().value
            for ((key, at) in sorted) {
                if (at - last > sessionGapMs) {
                    if (current.size >= 2) grouped.add(current.toSet())
                    current = LinkedHashSet()
                }
                current.add(key)
                last = at
            }
            if (current.size >= 2) grouped.add(current.toSet())

            val sessionsCount = HashMap<String, Int>()
            val linksCount = HashMap<String, Int>()
            val partnerSets = HashMap<String, MutableSet<String>>()
            val pairCounts = HashMap<String, HashMap<String, Int>>()
            for (session in grouped) {
                for (key in session) sessionsCount[key] = (sessionsCount[key] ?: 0) + 1
                for (key in session) {
                    val others = session.toSet() - key
                    linksCount[key] = (linksCount[key] ?: 0) + others.size
                    partnerSets.getOrPut(key) { LinkedHashSet() }.addAll(others)
                    for (other in others) {
                        val pairs = pairCounts.getOrPut(key) { HashMap() }
                        pairs[other] = (pairs[other] ?: 0) + 1
                    }
                }
            }

            // Begrenzen: de titels met de meeste verbindingen blijven. Daarna pas schalen, zodat
            // `peak` bij de bewaarde matrix hoort en niet bij wat is weggevallen.
            var entries = sessionsCount.mapValues { (key, sessions) ->
                CoWatchEntry(
                    sessions = sessions,
                    partners = partnerSets[key]?.size ?: 0,
                    links = linksCount[key] ?: 0,
                )
            }
            if (entries.size > MAX_ENTRIES) {
                entries = entries.entries
                    .sortedWith(compareByDescending<Map.Entry<String, CoWatchEntry>> { it.value.links }
                        .thenByDescending { it.value.sessions })
                    .take(MAX_ENTRIES)
                    .associate { it.key to it.value }
            }
            // De randen pas na het begrenzen: alleen tussen titels die zelf ook bewaard zijn.
            val alive = entries.keys
            val edges = HashMap<String, List<String>>()
            for (key in entries.keys) {
                val pairs = pairCounts[key] ?: continue
                val kept = pairs.entries
                    .filter { it.key in alive }
                    .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                    .take(MAX_NEIGHBORS)
                    .map { it.key }
                if (kept.isNotEmpty()) edges[key] = kept
            }
            return CoWatchMatrix(
                entries = entries,
                edges = edges,
                sessions = grouped.size,
                peak = max(1, entries.values.maxOfOrNull { it.links } ?: 1),
            )
        }
    }
}
