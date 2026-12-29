package com.veyra.windows.data.home

import com.veyra.windows.data.personal.NowSeed
import com.veyra.windows.data.trakt.TraktTitle

/**
 * De zaadjes voor de smaakrij, gewogen per strategie (Apple's `VeyraHomeTasteRail.seeds`,
 * `seedFactor` en `ratingMultiplier`, 29 december 2026).
 *
 * Een titel waar je vroegtijdig mee stopte seedt niets, je eigen cijfer maakt een zaadje zwaarder
 * of lichter, en de bandiet-strategie bepaalt of kijkclusters of je cijfers zwaarder wegen.
 */
object TasteSeeds {
    const val MAX_SEEDS = 4

    /** Hoe zwaar je eigen cijfer een zaadje maakt: 9-10 sterk omhoog, 8 omhoog, 5-6 omlaag, 4 en lager weg. */
    fun ratingMultiplier(rating: Int?): Double? = when (rating) {
        null -> 1.0
        10, 9 -> 1.7
        8 -> 1.35
        7 -> 1.0
        6, 5 -> 0.6
        else -> null
    }

    /** Hoe zwaar een zaadje weegt, per strategie. */
    fun seedFactor(strategy: RailStrategy, factor: Double, cluster: Double): Double = when (strategy) {
        RailStrategy.RECENT -> factor
        RailStrategy.CLUSTERED -> factor * (1.0 + CoWatchMatrix.SEED_BOOST * cluster)
        // Beoordeeld: het cijfer telt dubbel (1,7 wordt 2,9; 0,6 wordt 0,36). Onbeoordeeld:
        // lichter, want dan is er over deze titel niets gezegd.
        RailStrategy.RATED -> if (factor > 1.0) factor * factor else factor * 0.6
    }

    /**
     * De zwaarste zaadjes: wat je recent en vaak keek en waar je niet vroegtijdig mee stopte,
     * gewogen met je eigen cijfers en per strategie. [ratings] is gesleuteld op `movie:<id>` /
     * `tv:<id>` (zie `TitleRatingsStore.contentKey`).
     *
     * Zwaar beoordeelde titels die (nog) niet in de lokale geschiedenis staan -- bijvoorbeeld
     * elders gekeken en op Trakt beoordeeld -- doen ook mee als [traktRatings] een cijfer van 9
     * of hoger geeft en er lokaal geen lager cijfer tegenover staat. Zo iemand met een 8 of
     * lager in Veyra zelf, blijft weg. Ze wegen de helft van het zwaarste lokale zaadje
     * (Apple's `VeyraHomeTasteRail.seeds`).
     */
    fun seeds(
        signals: List<TasteSignal>,
        ratings: Map<String, Int> = emptyMap(),
        strategy: RailStrategy = RailStrategy.CLUSTERED,
        coWatch: CoWatchMatrix? = null,
        limit: Int = MAX_SEEDS,
        traktRatings: List<TraktTitle> = emptyList(),
    ): List<NowSeed> {
        if (limit <= 0) return emptyList()
        val usable = coWatch?.takeIf { it.isUsable }
        val result = ArrayList<NowSeed>()
        val seen = HashSet<String>()
        for (signal in signals) {
            if (signal.abandoned) continue
            val tmdbId = signal.tmdbId ?: continue
            if (signal.title.isBlank()) continue
            val key = "${if (signal.isMovie) "movie" else "tv"}:$tmdbId"
            val factor = ratingMultiplier(ratings[key]) ?: continue
            seen.add(key)
            val cluster = usable?.clusterWeight(key) ?: 0.0
            result.add(
                NowSeed(
                    contentId = "tmdb:$key",
                    title = signal.title,
                    isMovie = signal.isMovie,
                    tmdbId = tmdbId,
                    weight = signal.weight * seedFactor(strategy, factor, cluster),
                ),
            )
        }
        // Zwaar beoordeeld maar niet in de lokale geschiedenis.
        val topWeight = result.maxOfOrNull { it.weight } ?: 1.0
        for (entry in traktRatings.take(200)) {
            if (entry.kind != "movie" && entry.kind != "show") continue
            val rating = entry.rating ?: continue
            val tmdbId = entry.tmdbId?.takeIf { it > 0 } ?: continue
            if (entry.title.isBlank()) continue
            val isMovie = entry.kind == "movie"
            val key = "${if (isMovie) "movie" else "tv"}:$tmdbId"
            // Je eigen cijfer in Veyra gaat voor: een titel die je daar lager zet is geen voorbeeld
            // meer, wat Trakt ook zegt.
            if ((ratings[key] ?: rating) < 9 || key in seen) continue
            seen.add(key)
            result.add(
                NowSeed(
                    contentId = "tmdb:$key",
                    title = entry.title,
                    isMovie = isMovie,
                    tmdbId = tmdbId,
                    weight = topWeight * 0.5,
                ),
            )
        }
        return result
            .sortedByDescending { it.weight }
            .take(limit)
    }
}
