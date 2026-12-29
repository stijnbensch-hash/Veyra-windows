package com.veyra.windows.data.ask

import com.veyra.windows.data.PersonCredit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AskPersonCreditsTest {
    private fun credit(
        id: Int,
        title: String,
        character: String? = "Role",
        job: String? = null,
        episodeCount: Int? = 8,
        genres: List<Int> = listOf(18),
        votes: Int = 500,
    ) = PersonCredit(
        id = id,
        isMovie = false,
        title = title,
        character = character,
        job = job,
        posterPath = "/p$id.jpg",
        date = "2020-01-01",
        voteAverage = 8.0,
        voteCount = votes,
        popularity = 10.0,
        genreIds = genres,
        episodeCount = episodeCount,
    )

    @Test
    fun praatprogrammaEnNieuwsTellenNietAlsRol() {
        assertFalse(AskPersonCredits.isSeriesRole(credit(1, "Praatprogramma", character = "Self", genres = listOf(10767))))
        assertFalse(AskPersonCredits.isSeriesRole(credit(2, "Reality", genres = listOf(10764))))
        assertFalse(AskPersonCredits.isSeriesRole(credit(3, "Gastrol", episodeCount = 1)))
        assertTrue(AskPersonCredits.isSeriesRole(credit(4, "Serie", episodeCount = 2)))
    }

    @Test
    fun seriesKomenUitDeFilmografieOpStemmenEnVolgorde() {
        val credits = listOf(
            credit(1, "Praatprogramma", character = "Self", genres = listOf(10767)),
            credit(2, "Weinig stemmen", votes = 12),
            credit(3, "Minder", votes = 300),
            credit(4, "Meer", votes = 900),
        )
        val series = AskPersonCredits.seriesFromCredits(credits)
        assertEquals(listOf("Meer", "Minder"), series.map { it.title })
        assertEquals(2, series.size)
    }

    @Test
    fun filterSluitGenresUit() {
        val credits = listOf(
            credit(1, "Drama", genres = listOf(18), votes = 900),
            credit(2, "Komedie", genres = listOf(35), votes = 800),
            credit(3, "Horror", genres = listOf(27), votes = 700),
        )
        val series = AskPersonCredits.seriesFromCredits(credits, AskFilter(excludedGenres = listOf("comedy")))
        assertEquals(listOf("Drama", "Horror"), series.map { it.title })
    }
}
