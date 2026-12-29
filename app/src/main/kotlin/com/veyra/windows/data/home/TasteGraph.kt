package com.veyra.windows.data.home

/**
 * Van je zaadjes naar de rest van je eigen kijkpatroon (Apple's `VeyraTasteGraph`, 29 december 2026).
 *
 * [CoWatchMatrix] telt hoe sterk een titel in een patroon zit en onthoudt de randen ertussen.
 * Deze graaf beantwoordt de vraag hoe *dichtbij* een onbekende titel bij je huidige stemming ligt:
 * personalised PageRank loopt met een demping door de graaf maar keert telkens terug naar de
 * zaadjes. Zo krijgt nabijheid bij déze stemming gewicht in plaats van populariteit in het
 * algemeen. Een titel die via twee of drie zaadjes bereikbaar is, zit midden in een patroon dat je
 * vaker volgde. Geen netwerk, klein en deterministisch.
 */
object TasteGraph {
    /** Standaarddemping: liever dicht bij de zaadjes dan ver weg verdwalen. */
    const val DAMPING = 0.85
    /** Twaalf rondjes is voor een graaf van deze omvang ruim genoeg om te convergeren. */
    const val ITERATIONS = 12
    /** Hoeveel een titel maximaal aan nabijheid kan bijdragen (in dezelfde orde als affiniteit). */
    const val WEIGHT = 1.1

    /**
     * Personalised PageRank over het eigen kijkpatroon.
     *
     * - [edges]: per titel de titels waarmee hij samen in een sessie zat (zie `CoWatchMatrix.edges`).
     * - [seeds]: je zaadjes met hun gewicht (0...1); dit is de herstartverdeling.
     * - Returns: per titel een score 0...1, geschaald op de sterkste titel. De zaadjes zelf blijven
     *   erin staan (voor de volledigheid), maar de aanbeveling gebruikt alleen de rest.
     */
    fun ranks(
        edges: Map<String, List<String>>,
        seeds: Map<String, Double>,
        damping: Double = DAMPING,
        iterations: Int = ITERATIONS,
    ): Map<String, Double> {
        if (seeds.isEmpty()) return emptyMap()
        val totalSeed = seeds.values.sum()
        if (totalSeed <= 0.0) return emptyMap()

        // Onbekende sleutels in de randen (weggevallen titels) doen niet mee: de graaf is gesloten.
        val adjacency = HashMap<String, List<String>>()
        for ((key, list) in edges) {
            val unique = list.toSet().filter { it != key }
            if (unique.isNotEmpty()) adjacency[key] = unique
        }
        val nodes = LinkedHashSet<String>()
        nodes.addAll(adjacency.keys)
        for (list in adjacency.values) nodes.addAll(list)
        nodes.addAll(seeds.keys)
        if (nodes.size <= 1) return emptyMap()

        // Randen zijn één richting opgeslagen; voor nabijheid telt de verbinding beide kanten op.
        val neighbours = HashMap<String, LinkedHashSet<String>>()
        for ((key, list) in adjacency) {
            for (other in list) {
                neighbours.getOrPut(key) { LinkedHashSet() }.add(other)
                neighbours.getOrPut(other) { LinkedHashSet() }.add(key)
            }
        }

        val restartMass = HashMap<String, Double>()
        for ((key, value) in seeds) {
            if (value > 0.0) restartMass[key] = value / totalSeed
        }

        var score: Map<String, Double> = restartMass
        for (round in 0 until maxOf(1, iterations)) {
            val next = HashMap<String, Double>()
            // De herstartmassa blijft waar hij is; de rest stroomt mee met de randen.
            for ((key, value) in restartMass) {
                next[key] = (next[key] ?: 0.0) + (1.0 - damping) * value
            }
            var danglingMass = 0.0
            for (node in nodes) {
                val value = score[node] ?: 0.0
                if (value <= 0.0) continue
                val out = neighbours[node]
                if (out.isNullOrEmpty()) {
                    danglingMass += value
                    continue
                }
                val share = damping * value / out.size
                for (other in out) next[other] = (next[other] ?: 0.0) + share
            }
            // Titels zonder buren in je patroon mogen niet verdampen: dat geld gaat terug naar de zaadjes.
            if (danglingMass > 0.0) {
                for ((key, value) in restartMass) {
                    next[key] = (next[key] ?: 0.0) + damping * danglingMass * value
                }
            }
            score = next
        }

        val peak = score.values.maxOrNull() ?: 0.0
        if (peak <= 0.0) return emptyMap()
        return score.mapValues { minOf(1.0, it.value / peak) }
    }

    /** De sleutel die [CoWatchMatrix] gebruikt, uit een smaaksleutel (`tmdb:tv:603` -> `tv:603`). */
    fun nodeKey(key: String): String =
        if (key.startsWith("tmdb:")) key.removePrefix("tmdb:") else key

    /** De nabijheid van kandidaten, zonder de zaadjes zelf: die heb je al gezien. */
    fun expansion(edges: Map<String, List<String>>, seeds: Map<String, Double>): Map<String, Double> {
        val result = ranks(edges, seeds).toMutableMap()
        for (key in seeds.keys) result.remove(key)
        return result
    }

    /** De nabijheidsbonus voor één kandidaat, in dezelfde orde als de affiniteitsscore. */
    fun bonus(key: String, ranks: Map<String, Double>): Double = (ranks[key] ?: 0.0) * WEIGHT
}
