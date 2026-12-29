package com.veyra.windows.data.home

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GenreAversionTest {
    private fun signal(
        genre: String,
        weight: Double,
        abandoned: Boolean = false,
    ) = TasteSignal(
        key = "tmdb:movie:${genre.hashCode()}",
        tmdbId = 1,
        isMovie = true,
        title = genre,
        weight = weight,
        plays = 1,
        lastWatchedAt = 0,
        abandoned = abandoned,
        genres = listOf(genre),
    )

    private fun item(id: Int, genreId: Int) = CatalogItem(
        id = id,
        kind = MediaKind.Movie,
        title = "Titel $id",
        overview = "",
        posterPath = null,
        backdropPath = null,
        year = "2020",
        rating = 8.0,
        genreIds = listOf(genreId),
        originalLanguage = "en",
        popularity = 50.0,
        voteCount = 5000,
    )

    @Test
    fun aGenreNeedsThreeWeightedAttemptsBeforeItCanHoldYouBack() {
        assertTrue(GenreAversion.rates(mapOf("horror" to 2.5), mapOf("horror" to 2.5)).isEmpty())
        val rates = GenreAversion.rates(mapOf("horror" to 4.0), mapOf("horror" to 3.0))
        assertEquals(0.75, rates["horror"] ?: 0.0, 1e-9)
        assertEquals(0.45, GenreAversion.penalties(mapOf("horror" to 1.0))["horror"] ?: 0.0, 1e-9)
    }

    @Test
    fun theFirstGenreCountsAndTheSecondCountsHalf() {
        val penalties = mapOf("horror" to 0.4, "crime" to 0.3)
        assertEquals(0.4, GenreAversion.penalty(listOf("horror"), penalties), 1e-9)
        // Tweede genre telt half: 0,4 + 0,15 = 0,55, begrensd op het maximum van 0,45.
        assertEquals(0.45, GenreAversion.penalty(listOf("horror", "crime"), penalties), 1e-9)
        assertEquals(0.0, GenreAversion.penalty(listOf("drama"), penalties), 1e-9)
    }

    @Test
    fun abandonedTitlesBuildTheAversionFromSignals() {
        val signals = listOf(
            signal("horror", 1.0, abandoned = true),
            signal("horror", 1.0, abandoned = true),
            signal("horror", 1.0, abandoned = true),
            signal("drama", 3.0, abandoned = false),
        )
        val penalties = GenreAversion.fromSignals(signals)
        assertEquals(0.45, penalties["horror"] ?: 0.0, 1e-9)
        assertTrue("drama" !in penalties)
    }

    @Test
    fun aversionLowersATitleInThatGenreButDoesNotEraseIt() {
        val horror = item(1, 27)
        val drama = item(2, 18)
        val weights = mapOf("horror" to 1.0, "drama" to 1.0)
        val ranked = TasteRailRule.rank(
            items = listOf(horror, drama),
            weights = weights,
            aversion = mapOf("horror" to 0.45),
        )
        assertEquals(drama.id, ranked.first().id)
        assertTrue(TasteRailRule.affinity(horror, weights, emptyList(), aversion = mapOf("horror" to 0.45)) > 0.0)
    }
}
