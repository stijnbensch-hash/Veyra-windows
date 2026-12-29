package com.veyra.windows.data.search

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRankingTest {
    @Test
    fun normalizedFoldsAccentsAmpersandAndPlus() {
        assertEquals("amelie", SearchRanking.normalized("Amélie"))
        assertEquals("fast and furious", SearchRanking.normalized("Fast & Furious"))
        assertEquals("a plus b", SearchRanking.normalized("A + B"))
        assertEquals("the matrix", SearchRanking.normalized("  The   MATRIX! "))
    }

    @Test
    fun searchKeyDropsALeadingArticleButKeepsItAlone() {
        assertEquals("matrix", SearchRanking.searchKey("The Matrix"))
        assertEquals("the", SearchRanking.searchKey("The"))
        assertEquals("meisje", SearchRanking.searchKey("Het meisje"))
    }

    @Test
    fun planTakesAYearFromTheEnd() {
        val dune = SearchRanking.plan("dune 2021")
        assertEquals("dune", dune.base)
        assertEquals(2021, dune.year)
        val bracketed = SearchRanking.plan("dune (2021)")
        assertEquals("dune", bracketed.base)
        assertEquals(2021, bracketed.year)
        val odyssey = SearchRanking.plan("2001 a space odyssey")
        assertEquals("2001 a space odyssey", odyssey.base)
        assertEquals(null, odyssey.year)
    }

    @Test
    fun exactTitleComesBeforePopularPartialMatch() {
        val exact = SearchRanking.Candidate(1, "The Matrix", year = 1999, popularity = 50.0, voteAverage = 8.2, voteCount = 25_000)
        val partial = SearchRanking.Candidate(0, "Matrix Reloaded", year = 2003, popularity = 90.0, voteAverage = 7.0, voteCount = 12_000)
        val order = SearchRanking.order(listOf(partial, exact), SearchRanking.plan("matrix"))
        assertEquals(listOf(1, 0), order)
    }

    @Test
    fun higherQualityWinsWithinTheSameTier() {
        val weak = SearchRanking.Candidate(0, "Matrix Stories", voteAverage = 5.0, voteCount = 3, popularity = 99.0)
        val strong = SearchRanking.Candidate(1, "Matrix Tales", voteAverage = 8.4, voteCount = 20_000, popularity = 10.0)
        val order = SearchRanking.order(listOf(weak, strong), SearchRanking.plan("matrix"))
        assertEquals(listOf(1, 0), order)
    }

    @Test
    fun familiarTitleGoesAheadOnlyWhenTheTextMatches() {
        val unfamiliar = SearchRanking.Candidate(0, "Matrix Stories", voteAverage = 8.0, voteCount = 5_000)
        val familiar = SearchRanking.Candidate(1, "Matrix Tales", voteAverage = 6.0, voteCount = 100, isFamiliar = true)
        assertEquals(listOf(1, 0), SearchRanking.order(listOf(unfamiliar, familiar), SearchRanking.plan("matrix")))
        val other = SearchRanking.Candidate(0, "Something Else", isFamiliar = false)
        val seen = SearchRanking.Candidate(1, "Another Film", isFamiliar = true)
        assertEquals(listOf(0, 1), SearchRanking.order(listOf(other, seen), SearchRanking.plan("matrix")))
    }

    @Test
    fun yearMismatchLosesWithinTheSameTier() {
        val old = SearchRanking.Candidate(0, "Dune", year = 1984, voteAverage = 8.0, voteCount = 10_000)
        val wanted = SearchRanking.Candidate(1, "Dune", year = 2021, voteAverage = 8.0, voteCount = 10_000)
        assertEquals(listOf(1, 0), SearchRanking.order(listOf(old, wanted), SearchRanking.plan("dune 2021")))
    }

    @Test
    fun rankedOrdersAndDedupesCatalogItems() {
        fun item(id: Int, title: String, kind: MediaKind = MediaKind.Movie, year: String? = "1999") = CatalogItem(
            id = id,
            kind = kind,
            title = title,
            overview = "",
            posterPath = null,
            backdropPath = null,
            year = year,
            rating = 8.0,
            voteCount = 10_000,
            popularity = 10.0,
        )

        val partial = item(1, "Matrix Stories")
        val exact = item(2, "The Matrix")
        val duplicate = item(3, "Matrix", kind = MediaKind.Series)
        // "The Matrix" (zonder lidwoord gelijk aan de zoekopdracht) komt boven "Matrix Stories".
        val ranked = SearchRanking.ranked(listOf(partial, exact), "matrix")
        assertEquals(exact, ranked[0])
        assertEquals(partial, ranked[1])
        // Wie "matrix" typt, krijgt "Matrix" (exacte titel) boven "The Matrix"; daarna valt de
        // dubbele titel weg omdat hetzelfde werk in hetzelfde jaar maar één regel is.
        val collapsed = SearchRanking.ranked(listOf(partial, exact, duplicate), "matrix")
        assertEquals(duplicate, collapsed[0])
        assertEquals(2, collapsed.size)
        val twice = SearchRanking.ranked(listOf(exact, exact.copy(id = 9)), "matrix")
        assertEquals(1, twice.size)
    }
}
