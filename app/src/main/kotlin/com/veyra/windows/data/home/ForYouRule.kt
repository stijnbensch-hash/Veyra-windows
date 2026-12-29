package com.veyra.windows.data.home

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.personal.NowSeed

/**
 * De keuze achter "Voor jou" (Apple: `VeyraForYou.balanced` en `VeyraSimilarPicksRule.selectMixed`,
 * 26 december 2026). De zaadjes worden verdeeld over films en series (hoogstens [SEED_LIMIT],
 * minstens drie van de kleinste soort als ze er zijn), zodat een serie — die per aflevering meetelt
 * en dus zwaarder weegt — de films niet wegduwt. De ranglijst wordt daarna om en om gevuld, niet
 * eerst samen afgekapt: zo blijft de rij ook bij sterke series films bevatten.
 */
object ForYouRule {
    /** Zo veel zaadjes gebruikt "Voor jou" (Apple: `VeyraForYou.seedCount`). */
    const val SEED_LIMIT = 8
    /** Zo veel zaadjes worden uit de lijst gehaald voor de verdeling. */
    const val SEED_POOL = 60
    /** Van elke soort minstens zo veel, als er genoeg zaadjes van die soort zijn. */
    const val MINIMUM_PER_KIND = 3

    fun balanced(seeds: List<NowSeed>, limit: Int = SEED_LIMIT, minimumPerKind: Int = MINIMUM_PER_KIND): List<NowSeed> {
        if (limit <= 0 || seeds.isEmpty()) return emptyList()
        val head = seeds.take(limit).toMutableList()
        if (head.size < limit) {
            // Te weinig zaadjes: niets te verdelen, wat er is telt.
            return head.toList()
        }
        for (isMovie in listOf(true, false)) {
            val present = head.count { it.isMovie == isMovie }
            val extras = seeds.drop(limit).filter { it.isMovie == isMovie }.take((minimumPerKind - present).coerceAtLeast(0))
            for (seed in extras) {
                val oppositeCount = head.count { it.isMovie != isMovie }
                if (oppositeCount <= minimumPerKind) break
                val weakest = head.indexOfLast { it.isMovie != isMovie }
                if (weakest < 0) break
                head.removeAt(weakest)
                head.add(seed)
            }
        }
        return head.toList()
    }

    /**
     * Films en series om en om, in de volgorde waarin ze binnenkwamen (die is al van beste naar
     * slechtste). De eerste titel bepaalt wie begint; raakt een soort op, dan vult de andere aan.
     */
    fun mixed(items: List<CatalogItem>, limit: Int): List<CatalogItem> {
        if (limit <= 0) return emptyList()
        val movies = items.filter { it.kind == MediaKind.Movie }
        val series = items.filter { it.kind != MediaKind.Movie }
        val result = ArrayList<CatalogItem>(minOf(limit, items.size))
        var movieIndex = 0
        var seriesIndex = 0
        var moviesTurn = items.firstOrNull()?.kind == MediaKind.Movie
        while (result.size < limit && (movieIndex < movies.size || seriesIndex < series.size)) {
            val takeMovie = if (moviesTurn) movieIndex < movies.size else seriesIndex >= series.size
            if (takeMovie) {
                result.add(movies[movieIndex])
                movieIndex += 1
            } else {
                result.add(series[seriesIndex])
                seriesIndex += 1
            }
            moviesTurn = !moviesTurn
        }
        return result
    }
}
