package com.veyra.windows.data.search

import java.text.Normalizer
import java.util.Locale

/** Normaliseren zoals Apple's `VeyraSearchRanking`: kleine letters, zonder accenten, leestekens of dubbele spaties. */
object SearchText {
    private val leadingArticles = setOf(
        "the", "a", "an", "de", "het", "een", "le", "la", "les", "el", "los", "das", "der", "die",
    )

    fun normalized(text: String): String {
        val value = text.replace("&", " and ").replace("+", " plus ")
        val folded = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)
        return folded.split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    }

    /** De vergelijkingsvorm zonder lidwoord aan het begin ("the matrix" → "matrix"). */
    fun searchKey(text: String): String {
        val words = normalized(text).split(" ").filter { it.isNotEmpty() }.toMutableList()
        if (words.size > 1 && words.first() in leadingArticles) words.removeAt(0)
        return words.joinToString(" ")
    }
}

/**
 * Zoeken met een tikfout, een op een naast Apple's `VeyraSearchTypo.swift`.
 *
 * TMDB vergeeft geen tikfouten: "breking bad" geeft niets. Zonder de juiste schrijfwijze te weten
 * laten we telkens één woord weg (of bij één woord het begin), zoeken die varianten, en zoeken in
 * de antwoorden de titel waar de getypte woorden bijna gelijk in staan. Met die titel wordt daarna
 * gewoon opnieuw gezocht.
 */
object SearchTypo {
    /** Een titel uit een van de tussenantwoorden. */
    data class Known(val title: String, val popularity: Double = 0.0)

    /** Hooguit zoveel woorden worden om de beurt weggelaten: elke variant is een verzoek. */
    private const val MAX_WORDS = 6

    /** De vragen waarin de bedoelde titel waarschijnlijk wel staat. */
    fun variants(query: String): List<String> {
        val words = SearchText.normalized(query).split(" ").filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val typed = words.joinToString(" ")
        val result = ArrayList<String>()
        fun add(value: String) {
            if (value.length >= 3 && value != typed && value !in result) result += value
        }
        // Een toets die bleef hangen: "opppenheimer".
        add(withoutHeldKeys(typed))
        if (words.size > 1) {
            for (index in words.indices.take(MAX_WORDS)) {
                add(words.filterIndexed { i, _ -> i != index }.joinToString(" "))
            }
        } else if (typed.length >= 5) {
            for (length in listOf(typed.length - 2, typed.length - 3, typed.length - 4, typed.length / 2)) {
                add(typed.take(length))
            }
        }
        return result
    }

    /** De vraag met de juiste schrijfwijze, of `null` als geen enkele titel er genoeg op lijkt. */
    fun correction(query: String, titles: List<Known>): String? {
        val words = withoutHeldKeys(SearchText.normalized(query)).split(" ").filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        val needed = if (words.size >= 3) words.size - 1 else words.size
        var best: Triple<Int, Double, Double>? = null
        var bestText: String? = null
        for (known in titles) {
            val titleWords = SearchText.normalized(known.title).split(" ").filter { it.isNotEmpty() }
            if (titleWords.isEmpty()) continue
            val found = words.mapNotNull { match(it, titleWords) }
            if (found.size < needed) continue
            val edits = found.sumOf { it.second }
            val score = Triple(found.size, -edits, known.popularity)
            val previous = best
            if (previous != null && compareValues(previous, score) >= 0) continue
            best = score
            bestText = found.joinToString(" ") { it.first }
        }
        val text = bestText ?: return null
        return text.takeIf { it != SearchText.normalized(query) }
    }

    private fun compareValues(a: Triple<Int, Double, Double>, b: Triple<Int, Double, Double>): Int {
        if (a.first != b.first) return a.first.compareTo(b.first)
        if (a.second != b.second) return a.second.compareTo(b.second)
        return a.third.compareTo(b.third)
    }

    /**
     * Weinig treffers en geen enkele titel waar de getypte tekst in voorkomt: waarschijnlijk een tikfout.
     * Apple's `VeyraSearchService.looksWrong`.
     */
    fun looksWrong(titles: List<String>, query: String): Boolean {
        if (titles.size >= 5) return false
        val wanted = SearchText.normalized(query)
        val wantedKey = SearchText.searchKey(query)
        if (wanted.isEmpty()) return false
        return titles.none { title ->
            val normalized = SearchText.normalized(title)
            normalized.contains(wanted) || SearchText.searchKey(title).contains(wantedKey)
        }
    }

    /** Drie of meer dezelfde letters achter elkaar worden er twee. */
    fun withoutHeldKeys(text: String): String {
        val result = StringBuilder()
        for (character in text) {
            val held = character.isLetter() && result.length >= 2 &&
                result[result.length - 1] == character && result[result.length - 2] == character
            if (!held) result.append(character)
        }
        return result.toString()
    }

    /** Het woord uit de titel dat hier bedoeld is: altijd het hele woord; een begin telt een halve fout. */
    private fun match(typed: String, titleWords: List<String>): Pair<String, Double>? {
        if (typed in titleWords) return typed to 0.0
        titleWords.firstOrNull { it.startsWith(typed) }?.let { return it to 0.5 }
        val limit = FuzzyMatch.allowedEdits(typed.length)
        if (limit <= 0 || typed.any { it.isDigit() }) return null
        var best: Pair<String, Double>? = null
        for (word in titleWords) {
            if (!FuzzyMatch.wordMatches(typed, word)) continue
            val whole = FuzzyMatch.distance(typed, word, limit)
            val edits = if (whole <= limit) whole.toDouble() else limit + 0.5
            if (best == null || edits < best.second) best = word to edits
        }
        return best
    }
}
