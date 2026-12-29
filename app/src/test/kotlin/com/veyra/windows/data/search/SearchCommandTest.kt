package com.veyra.windows.data.search

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchCommandTest {
    private fun item(
        title: String,
        kind: MediaKind = MediaKind.Movie,
        votes: Int = 5000,
        year: String? = "2010",
    ) = CatalogItem(
        id = 1,
        kind = kind,
        title = title,
        overview = "",
        posterPath = null,
        backdropPath = null,
        year = year,
        rating = 7.5,
        voteCount = votes,
    )

    @Test
    fun `zinsopdrachten worden herkend`() {
        assertTrue(SearchCommand.isCommand("zweedse misdaadserie uit de jaren 90"))
        assertTrue(SearchCommand.isCommand("film met Tom Hanks"))
        assertTrue(SearchCommand.isCommand("iets ontspannends, niet te donker"))
        assertTrue(SearchCommand.isCommand("iets zoals Dark"))
    }

    @Test
    fun `gewone titels blijven titels`() {
        assertFalse(SearchCommand.isCommand("Oppenheimer"))
        // Deze titels bevatten een genre- of stemmingswoord, maar zijn geen pure opdracht.
        assertFalse(SearchCommand.isPureCommand("The Dark Knight"))
        assertFalse(SearchCommand.isPureCommand("Family Guy"))
        assertFalse(SearchCommand.isPureCommand("Civil War"))
        // Een enkel genrewoord vraagt wel om een catalogusopdracht.
        assertTrue(SearchCommand.isPureCommand("horror"))
    }

    @Test
    fun `horror met een echte titel erin blijft een titel`() {
        val exact = item("#Horror", votes = 2500)
        assertNotNull(SearchCommand.strongTitle(listOf(exact), "horror"))
        // Zonder duizend stemmen telt een exacte toevallige titel niet als bedoelde titel.
        assertNull(SearchCommand.strongTitle(listOf(item("#Horror", votes = 800)), "horror"))
    }

    @Test
    fun `dark knight family guy en civil war blijven titels`() {
        assertNotNull(SearchCommand.strongTitle(listOf(item("The Dark Knight", votes = 30000)), "The Dark Knight"))
        assertNotNull(SearchCommand.strongTitle(listOf(item("Family Guy", kind = MediaKind.Series, votes = 9000)), "Family Guy"))
        assertNotNull(SearchCommand.strongTitle(listOf(item("Civil War", votes = 4000)), "Civil War"))
    }

    @Test
    fun `een landgenrejaren zin is een pure opdracht`() {
        assertTrue(SearchCommand.isPureCommand("zweedse misdaadserie uit de jaren 90"))
        assertFalse(SearchCommand.isPureCommand("The Dark Knight"))
    }
}
