package com.veyra.windows.data.home

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.personal.NowSeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ForYouRuleTest {
    private fun seed(id: Int, movie: Boolean) =
        NowSeed("tmdb:${if (movie) "movie" else "tv"}:$id", "Titel $id", movie, id.toLong())

    private fun item(id: Int, movie: Boolean) =
        CatalogItem(
            id = id,
            kind = if (movie) MediaKind.Movie else MediaKind.Series,
            title = "Titel $id",
            overview = "",
            posterPath = null,
            backdropPath = null,
            year = null,
            rating = null,
        )

    @Test
    fun balancedKeepsBothKindsAmongEightSeeds() {
        // Acht series eerst, drie films achteraan.
        val seeds = (1..8).map { seed(it, movie = false) } + (9..11).map { seed(it, movie = true) }
        val chosen = ForYouRule.balanced(seeds)
        assertEquals(8, chosen.size)
        assertEquals(3, chosen.count { it.isMovie })
        assertEquals(5, chosen.count { !it.isMovie })
        // De zwaarste zaadjes blijven binnen.
        assertTrue(chosen.any { it.tmdbId == 1L })
    }

    @Test
    fun balancedDoesNothingWhenOneKindIsMissing() {
        val seeds = (1..10).map { seed(it, movie = false) }
        val chosen = ForYouRule.balanced(seeds)
        assertEquals(seeds.take(8), chosen)
    }

    @Test
    fun mixedAlternatesMoviesAndSeriesSoStrongSeriesDoNotFillTheRow() {
        val ranked = listOf(
            item(1, movie = false), item(2, movie = false), item(3, movie = false),
            item(4, movie = true), item(5, movie = true), item(6, movie = false), item(7, movie = true),
        )
        val mixed = ForYouRule.mixed(ranked, 6)
        // Eerste titel is een serie, dus serie/film afwisselend; films komen erin ondanks lagere rang.
        assertEquals(listOf(1, 4, 2, 5, 3, 7), mixed.map { it.id })
    }

    @Test
    fun mixedFillsRestWhenOneKindRunsOut() {
        val ranked = listOf(item(1, true), item(2, false))
        assertEquals(listOf(1, 2), ForYouRule.mixed(ranked, 10).map { it.id })
        assertEquals(listOf(1), ForYouRule.mixed(ranked, 1).map { it.id })
        assertTrue(ForYouRule.mixed(emptyList(), 5).isEmpty())
    }
}
