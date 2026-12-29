package com.veyra.windows.data.personal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TasteChoicesTest {
    @Test
    fun bekendeGenresWordenBewaardInVasteVolgorde() {
        assertEquals(
            listOf("action", "comedy", "thriller"),
            TasteChoices.normalize(listOf("thriller", "action", "thriller", "onbekend", "comedy")),
        )
    }

    @Test
    fun hooguitVijfKeuzes() {
        val vijf = listOf("action", "comedy", "drama", "horror", "thriller")
        assertEquals(vijf, TasteChoices.normalize(vijf + "western"))
        val next = TasteChoices.toggling("western", vijf)
        assertNull(next)
    }

    @Test
    fun eenTweedeKeerTikkenZetHetGenreUit() {
        val chosen = listOf("action", "drama")
        assertEquals(listOf("action"), TasteChoices.toggling("drama", chosen))
        assertEquals(listOf("action", "drama", "western"), TasteChoices.toggling("western", chosen))
        assertNull(TasteChoices.toggling("onbekend", chosen))
    }

    @Test
    fun smaakprofielTeltGekozenGenresMee() {
        val taste = NowLogic.taste(
            favorites = emptyList(),
            watchlistCount = 0,
            ratings = emptyList(),
            events = emptyList(),
            chosenGenres = listOf("science-fiction", "thriller"),
        )
        assertFalse(taste.isEmpty)
        assertEquals(listOf("science-fiction", "thriller"), taste.chosenGenres)
        assertTrue(taste.summary.contains("gekozen genres"))
        assertTrue(taste.summary.contains("sciencefiction"))

        val leeg = NowLogic.taste(emptyList(), 0, emptyList(), emptyList(), chosenGenres = emptyList())
        assertTrue(leeg.isEmpty)
    }
}
