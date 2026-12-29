package com.veyra.windows.data.search

/**
 * Zoeken dat een typefout overleeft ("intersteller" vindt "Interstellar"), een op een naast
 * Apple's `Shared/Components/VeyraFuzzyMatch.swift`.
 *
 * Per getypt woord: het matcht als het letterlijk in het woord voorkomt, of bijna gelijk is aan
 * dat woord of aan het begin ervan (voor wie nog typt). De bewerkingsafstand (Damerau-Levenshtein
 * met omwisselen) groeit mee met de lengte: tot 3 tekens exact, 4 tot 6 één fout, 7 en meer twee.
 * Cijfers zijn nooit tolerant ("1917" is geen "1918") en het eerste teken moet kloppen of de eerste
 * twee tekens zijn omgewisseld.
 */
object FuzzyMatch {
    fun allowedEdits(length: Int): Int = when {
        length < 4 -> 0
        length <= 6 -> 1
        else -> 2
    }

    /** Optimal string alignment; stopt zodra de afstand zeker boven [limit] ligt en geeft dan `limit + 1`. */
    fun distance(a: String, b: String, limit: Int): Int {
        val x = a.toList()
        val y = b.toList()
        if (kotlin.math.abs(x.size - y.size) > limit) return limit + 1
        if (x.isEmpty()) return y.size
        if (y.isEmpty()) return x.size
        var previousPrevious = IntArray(y.size + 1)
        var previous = IntArray(y.size + 1) { it }
        var current = IntArray(y.size + 1)
        for (i in 1..x.size) {
            current[0] = i
            var rowMinimum = current[0]
            for (j in 1..y.size) {
                val cost = if (x[i - 1] == y[j - 1]) 0 else 1
                var value = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
                if (i > 1 && j > 1 && x[i - 1] == y[j - 2] && x[i - 2] == y[j - 1]) {
                    value = minOf(value, previousPrevious[j - 2] + 1)
                }
                current[j] = value
                if (value < rowMinimum) rowMinimum = value
            }
            if (rowMinimum > limit) return limit + 1
            val swap = previousPrevious
            previousPrevious = previous
            previous = current
            current = swap
        }
        return previous[y.size]
    }

    /** Past het getypte woord (al genormaliseerd) bij dit woord, als geheel of als begin? */
    fun wordMatches(typed: String, candidate: String): Boolean {
        if (candidate.contains(typed)) return true
        val limit = allowedEdits(typed.length)
        if (limit <= 0 || typed.any { it.isDigit() }) return false
        if (distance(typed, candidate, limit) <= limit && sameStart(typed, candidate)) return true
        if (candidate.length <= typed.length) return false
        val from = maxOf(1, typed.length - 1)
        val to = minOf(candidate.length, typed.length + 1)
        for (length in from..to) {
            if (distance(typed, candidate.take(length), limit) <= limit && sameStart(typed, candidate)) return true
        }
        return false
    }

    private fun sameStart(t: String, c: String): Boolean {
        val tf = t.firstOrNull() ?: return false
        val cf = c.firstOrNull() ?: return false
        if (tf == cf) return true
        return t.length > 1 && c.length > 1 && t[0] == c[1] && t[1] == c[0]
    }

    /** Alle getypte woorden moeten ergens in de tekst passen, letterlijk of met een kleine typefout. */
    fun matches(words: List<String>, haystackWords: List<String>): Boolean {
        if (words.isEmpty()) return true
        return words.all { typed -> haystackWords.any { wordMatches(typed, it) } }
    }
}
