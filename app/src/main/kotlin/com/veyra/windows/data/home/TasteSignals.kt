package com.veyra.windows.data.home

import com.veyra.windows.data.personal.WatchEvent
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Zet de lokale kijkgeschiedenis om in gewogen signalen voor de zaadjes van de smaakrij
 * (Apple's `VeyraTasteSignals`, 29 december 2026). Alleen rekenwerk, geen netwerk.
 *
 * Regels: afleveringen van dezelfde serie tellen samen met een plafond, recent weegt zwaarder
 * (halfwaardetijd 60 dagen, nooit onder 10%), een vroegtijdig gestopte titel telt licht mee en
 * een titel waar je na een paar minuten mee stopte seedt niets.
 */
data class TasteSignal(
    /** Titelsleutel: `tmdb:movie:<id>` of `tmdb:tv:<id>`. */
    val key: String,
    val tmdbId: Long?,
    val isMovie: Boolean,
    val title: String,
    val weight: Double,
    val plays: Int,
    val lastWatchedAt: Long,
    /** Aangezet maar nooit echt gekeken: telt nauwelijks mee en is geen zaadje. */
    val abandoned: Boolean = false,
    /** De genreslugs van de titel, voor de rem op genres waar je vaak mee stopt (Apple: `cachedGenres`). */
    val genres: List<String> = emptyList(),
    /** De sfeerwoorden uit de beschrijving van de titel (Apple: `VeyraTextMatch.tokens`). */
    val tokens: List<String> = emptyList(),
    /** De oorspronkelijke taal van de titel, voor smaaktaal en herkomstregio uit de geschiedenis. */
    val language: String? = null,
)

object TasteSignals {
    const val HALF_LIFE_DAYS = 60.0
    const val MAX_WEIGHT = 6.0
    private const val DAY_MS = 86_400_000.0

    private data class Summary(
        val contentId: String,
        val title: String,
        val completed: Boolean,
        val positionSeconds: Double,
        val durationSeconds: Double,
        val startedAt: Long,
        val genres: List<String>,
        val overview: String,
        val originalLanguage: String?,
    )

    /** Een kijkbeurt die nooit echt begon: niet voltooid, onder tien minuten en onder 15%. */
    private fun isAbandoned(summary: Summary): Boolean {
        if (summary.completed) return false
        val watched = if (summary.durationSeconds > 0.0) min(summary.positionSeconds, summary.durationSeconds) else 0.0
        val percent = if (summary.durationSeconds > 0.0) summary.positionSeconds / summary.durationSeconds * 100.0 else 0.0
        return watched < 600.0 && percent < 15.0
    }

    private fun baseWeight(summary: Summary): Double {
        if (summary.completed) return 1.0
        if (isAbandoned(summary)) return 0.1
        val percent = if (summary.durationSeconds > 0.0) summary.positionSeconds / summary.durationSeconds * 100.0 else 0.0
        val watched = if (summary.durationSeconds > 0.0) min(summary.positionSeconds, summary.durationSeconds) else 0.0
        if (percent >= 40.0 || watched >= 600.0) return 0.8
        return 0.25
    }

    fun build(
        events: List<WatchEvent>,
        now: Long = System.currentTimeMillis(),
        limit: Int = 200,
        halfLifeDays: Double = HALF_LIFE_DAYS,
    ): List<TasteSignal> {
        val byTitle = HashMap<String, MutableList<WatchEvent>>()
        for (event in events) {
            val key = DaypartTaste.titleKey(event.contentId)
            byTitle.getOrPut(key) { ArrayList() }.add(event)
        }
        val signals = ArrayList<TasteSignal>(byTitle.size)
        for ((key, rawList) in byTitle) {
            val list = rawList.map { event ->
                Summary(
                    contentId = event.contentId,
                    title = event.seriesTitle?.takeIf { it.isNotBlank() && event.kind == "episode" } ?: event.title,
                    completed = event.completed,
                    positionSeconds = event.positionSeconds.coerceAtLeast(0.0),
                    durationSeconds = event.durationSeconds.coerceAtLeast(0.0),
                    startedAt = event.startedAt,
                    genres = event.genres,
                    overview = event.overview,
                    originalLanguage = event.originalLanguage,
                )
            }
            var weight = 0.0
            var plays = 0
            var last = Long.MIN_VALUE
            var title = ""
            var genres: List<String> = emptyList()
            var overview = ""
            var language: String? = null
            val abandoned = list.all { isAbandoned(it) }
            for (summary in list) {
                val ageDays = max(0.0, (now - summary.startedAt) / DAY_MS)
                val recency = max(0.1, 0.5.pow(ageDays / halfLifeDays))
                weight += baseWeight(summary) * recency
                // Een echte kijkbeurt: voltooid of minstens tien minuten / deels gezien.
                if (summary.completed || !isAbandoned(summary)) plays += 1
                if (summary.startedAt > last) {
                    last = summary.startedAt
                    title = summary.title
                    if (summary.genres.isNotEmpty()) genres = summary.genres
                    if (summary.overview.isNotBlank()) overview = summary.overview
                    if (!summary.originalLanguage.isNullOrBlank()) language = summary.originalLanguage
                }
                if (genres.isEmpty() && summary.genres.isNotEmpty()) genres = summary.genres
                if (overview.isBlank() && summary.overview.isNotBlank()) overview = summary.overview
                if (language == null && !summary.originalLanguage.isNullOrBlank()) language = summary.originalLanguage
            }
            val repeats = 1.0 + 0.5 * (min(max(plays, 1), 6) - 1)
            val tmdbId = tmdbId(key)
            signals.add(
                TasteSignal(
                    key = key,
                    tmdbId = tmdbId,
                    isMovie = key.startsWith("tmdb:movie:"),
                    title = title,
                    weight = min(MAX_WEIGHT, weight * repeats),
                    plays = plays,
                    lastWatchedAt = last,
                    abandoned = abandoned,
                    genres = genres,
                    tokens = TasteTextMatch.tokens(overview),
                    language = language,
                ),
            )
        }
        return signals
            .sortedWith(compareByDescending<TasteSignal> { it.weight }.thenByDescending { it.lastWatchedAt })
            .take(max(0, limit))
    }

    private fun tmdbId(key: String): Long? {
        val parts = key.split(':')
        if (parts.size != 3 || parts[0] != "tmdb") return null
        return parts[2].toLongOrNull()?.takeIf { it > 0 }
    }
}
