package com.veyra.windows.data.home

import java.util.Locale

/**
 * "Zelfde sfeer" zonder taalmodel (Apple's `VeyraTextMatch`, 29 december 2026).
 *
 * De beschrijving van een titel zegt vaak meer over de toon dan het genre: "donkere misdaadserie in
 * een klein dorp" en "donker politiewerk in een afgelegen gemeenschap" delen geen genre maar wel
 * woorden. Dit maakt daar een klein signaal van: de inhoudswoorden uit de beschrijving en de
 * overlap met de titels die je keek. Alleen woorden die de app al heeft; geen embeddings, geen
 * netwerk.
 */
object TasteTextMatch {
    /** Hoeveel woorden we per titel bewaren: genoeg voor sfeer en houdt de kenmerken klein. */
    const val TOKEN_LIMIT = 8
    /** Kortere woorden zeggen te weinig ("van", "het", "een") en zijn meestal stopwoorden. */
    const val MINIMUM_LENGTH = 4
    /** Hoe zwaar een gedeeld woord meetelt in de rangorde (als deel van de affiniteit). */
    const val BOOST = 0.25

    /** De inhoudswoorden van een beschrijving, in leesvolgorde en zonder herhaling. */
    fun tokens(text: String?, limit: Int = TOKEN_LIMIT): List<String> {
        if (text.isNullOrEmpty()) return emptyList()
        val seen = HashSet<String>()
        val result = ArrayList<String>()
        val words = text.lowercase(Locale.ROOT).split(FILTER)
        for (token in words) {
            if (token.length < MINIMUM_LENGTH || token in STOPWORDS) continue
            if (!seen.add(token)) continue
            result.add(token)
            if (result.size >= limit) break
        }
        return result
    }

    /**
     * 0...1: welk deel van de sfeerwoorden van de kandidaat komt terug bij de titels die je keek.
     * Gedeeld door het aantal woorden van de kandidaat, niet van de hele verzameling.
     */
    fun overlap(candidate: List<String>?, with: Set<String>): Double {
        if (candidate.isNullOrEmpty() || with.isEmpty()) return 0.0
        var shared = 0
        for (token in candidate) if (token in with) shared += 1
        if (shared == 0) return 0.0
        return shared.toDouble() / candidate.size
    }

    private val FILTER = Regex("[^\\p{L}\\p{N}]+")

    /** Woorden die in bijna elke beschrijving staan en dus niets over de sfeer zeggen. */
    val STOPWORDS: Set<String> = setOf(
        "aan", "aangezien", "alle", "alleen", "als", "altijd", "andere", "ander", "bij", "blijkt",
        "daar", "daarna", "dan", "dat", "deze", "die", "dit", "doet", "door", "dus", "een", "eens",
        "eigen", "elk", "enige", "erin", "geen", "gewoon", "haar", "heeft", "hem", "het", "hier",
        "hoe", "hun", "iets", "in", "is", "jaar", "kan", "komt", "maar", "meer", "met", "moet",
        "naar", "niet", "nog", "nu", "omdat", "onder", "ons", "ook", "op", "over", "persoon",
        "probeert", "samen", "sinds", "staat", "tegen", "toch", "toen", "tussen", "van", "veel",
        "verhaal", "voor", "waar", "wanneer", "wat", "weer", "wel", "werd", "wie", "wil", "wordt",
        "zal", "ze", "zelf", "zich", "zij", "zijn", "zo", "zonder", "zou",
        "about", "after", "also", "and", "another", "are", "because", "been", "before", "being",
        "but", "can", "could", "does", "each", "even", "every", "find", "first", "for", "from",
        "gets", "has", "have", "her", "here", "him", "his", "how", "into", "its", "just", "life",
        "like", "make", "many", "more", "most", "must", "new", "not", "now", "only", "other",
        "over", "own", "same", "she", "should", "some", "story", "such", "than", "that", "the",
        "their", "them", "then", "there", "these", "they", "this", "those", "through", "time",
        "under", "very", "was", "way", "well", "were", "what", "when", "where", "which", "while",
        "who", "will", "with", "world", "would", "year", "you", "your",
    )
}
