package com.veyra.windows.data.search

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import java.text.Normalizer
import java.util.Locale

/**
 * De rangorde van zoekresultaten, los van het netwerk (Apple's `VeyraSearchRanking`, 26 december
 * 2026, commit 04b36130). TMDB sorteert op populariteit; wie "matrix" typt hoort The Matrix boven
 * een recente populaire film waarin het woord toevallig voorkomt. Alleen de duidelijke gevallen
 * schuiven naar voren; zonder tekstovereenkomst blijft TMDB's eigen volgorde staan.
 */
object SearchRanking {
    /** Eén resultaat zoals TMDB het teruggaf, vertaald naar wat de rangorde nodig heeft. */
    data class Candidate(
        /** De plek in TMDB's eigen antwoord (0 = eerste). Breekt alle gelijke gevallen. */
        val position: Int,
        val title: String?,
        val originalTitle: String? = null,
        val year: Int? = null,
        val popularity: Double? = null,
        val voteAverage: Double? = null,
        val voteCount: Int? = null,
        val imdb: Double? = null,
        /** Je kijkt of keek deze titel al. */
        val isFamiliar: Boolean = false,
    ) {
        val quality: Double
            get() = qualityScore(voteAverage, voteCount, imdb) ?: PRIOR_RATING
    }

    /** Hoe een getypte zoekopdracht gelezen wordt: de kale titel, een eventueel jaar en de varianten. */
    data class Plan(val base: String, val year: Int?, val original: String) {
        val query: String get() = base

        val fallbacks: List<String>
            get() = listOf(original, base, normalized(base))
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.contains("  ") }
                .distinct()
    }

    private val LEADING_ARTICLES = setOf(
        "the", "a", "an", "de", "het", "een", "le", "la", "les", "el", "los", "das", "der", "die",
    )

    const val PRIOR_VOTES: Double = 300.0
    const val PRIOR_RATING: Double = 6.8
    const val IMDB_SHARE: Double = 0.6

    /** Kleine letters, zonder accenten, leestekens of dubbele spaties; "&" en "+" worden woorden. */
    fun normalized(text: String): String {
        val value = text.replace("&", " and ").replace("+", " plus ")
        val folded = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
        val words = folded.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        return words.joinToString(" ")
    }

    /** De vergelijkingsvorm zonder lidwoord aan het begin ("the matrix" → "matrix"). */
    fun searchKey(text: String): String {
        val words = normalized(text).split(' ').filter { it.isNotEmpty() }.toMutableList()
        if (words.size > 1 && words.first() in LEADING_ARTICLES) words.removeAt(0)
        return words.joinToString(" ")
    }

    /** Haalt een jaar van het eind van de zoekopdracht ("dune 2021", "dune (2021)"). */
    fun plan(query: String): Plan {
        val trimmed = query.trim()
        val words = trimmed.split(' ').filter { it.isNotEmpty() }.toMutableList()
        var year: Int? = null
        val last = words.lastOrNull()
        if (last != null) {
            val cleaned = last.trim { it == '(' || it == ')' || it == '[' || it == ']' || it == '{' || it == '}' }
            val value = cleaned.toIntOrNull()
            if (cleaned.length == 4 && value != null && value in 1880..2100) {
                year = value
                words.removeAt(words.size - 1)
            }
        }
        val base = if (words.isEmpty()) trimmed else words.joinToString(" ")
        return Plan(base = base, year = year, original = trimmed)
    }

    /** Waar komt dit resultaat in de rangorde? Lager is beter: 0 exact, 1 zonder lidwoord, 2 begint ermee, 3 bevat het, 4 rest. */
    fun tier(candidate: Candidate, plan: Plan): Int {
        val wanted = normalized(plan.base)
        val wantedKey = searchKey(plan.base)
        if (wanted.isEmpty()) return 4
        val variants = listOfNotNull(candidate.title, candidate.originalTitle)
            .map { normalized(it) to searchKey(it) }
        if (variants.any { it.first == wanted }) return 0
        if (variants.any { it.second == wantedKey }) return 1
        if (variants.any { it.first.startsWith(wanted) || it.second.startsWith(wantedKey) }) return 2
        if (variants.any { it.first.contains(wanted) }) return 3
        return 4
    }

    /** De volgorde van de posities (indexen in [candidates]), beste eerst. */
    fun order(candidates: List<Candidate>, plan: Plan): List<Int> {
        data class Scored(
            val index: Int,
            val tier: Int,
            val unfamiliar: Int,
            val yearMiss: Int,
            val quality: Double,
            val popularity: Double,
        )

        val scored = candidates.mapIndexed { index, candidate ->
            val matched = tier(candidate, plan)
            val familiar = candidate.isFamiliar && matched in 2..3
            val yearMiss = if (plan.year != null && candidate.year != null && candidate.year != plan.year) 1 else 0
            Scored(
                index = index,
                tier = if (familiar) 2 else matched,
                unfamiliar = if (familiar) 0 else 1,
                yearMiss = yearMiss,
                quality = candidate.quality,
                popularity = candidate.popularity ?: 0.0,
            )
        }
        return scored.sortedWith { lhs, rhs ->
            when {
                lhs.tier != rhs.tier -> lhs.tier.compareTo(rhs.tier)
                lhs.tier == 4 -> lhs.index.compareTo(rhs.index)
                lhs.yearMiss != rhs.yearMiss -> lhs.yearMiss.compareTo(rhs.yearMiss)
                lhs.unfamiliar != rhs.unfamiliar -> lhs.unfamiliar.compareTo(rhs.unfamiliar)
                lhs.quality != rhs.quality -> rhs.quality.compareTo(lhs.quality)
                lhs.popularity != rhs.popularity -> rhs.popularity.compareTo(lhs.popularity)
                else -> lhs.index.compareTo(rhs.index)
            }
        }.map { it.index }
    }

    /** Dezelfde titel in hetzelfde jaar is hetzelfde werk. */
    fun dedupeKey(title: String?, year: Int?): String {
        val key = searchKey(title ?: "")
        if (key.isEmpty()) return ""
        return if (year != null) "$key|$year" else key
    }

    fun <T> deduped(items: List<T>, key: (T) -> String): List<T> {
        val seen = HashSet<String>()
        return items.filter { item ->
            val value = key(item)
            if (value.isEmpty()) true else seen.add(value)
        }
    }

    /** TMDB's score, gecorrigeerd voor het aantal stemmen (Apple's `VeyraQuality.score`). */
    fun qualityScore(average: Double?, votes: Int?, imdb: Double? = null, prior: Double = PRIOR_RATING): Double? {
        val tmdb = average?.takeIf { it > 0 }?.let { avg ->
            val count = maxOf(votes ?: 0, 0).toDouble()
            val weight = count / (count + PRIOR_VOTES)
            weight * avg + (1 - weight) * minOf(9.0, maxOf(3.0, prior))
        }
        return when {
            tmdb != null && imdb != null -> tmdb * (1 - IMDB_SHARE) + imdb * IMDB_SHARE
            tmdb != null -> tmdb
            imdb != null -> imdb
            else -> null
        }
    }

    /** De rangorde op de catalogusitems van het zoekscherm, met dedupe op titel en jaar. */
    fun ranked(items: List<CatalogItem>, query: String, watchedKeys: Set<String> = emptySet()): List<CatalogItem> {
        if (items.isEmpty()) return items
        val plan = plan(query)
        val candidates = items.mapIndexed { index, item ->
            val familiarKey = if (item.kind == MediaKind.Movie) "tmdb:movie:${item.id}" else "tmdb:tv:${item.id}"
            Candidate(
                position = index,
                title = item.title,
                originalTitle = item.originalTitle,
                year = item.year?.toIntOrNull(),
                popularity = item.popularity,
                voteAverage = item.rating,
                voteCount = item.voteCount,
                isFamiliar = familiarKey in watchedKeys,
            )
        }
        val ordered = order(candidates, plan).map { items[it] }
        return deduped(ordered) { dedupeKey(it.title, it.year?.toIntOrNull()) }
    }
}
