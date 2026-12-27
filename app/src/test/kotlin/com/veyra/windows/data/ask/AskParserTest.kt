package com.veyra.windows.data.ask

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AskParserTest {
    @Test
    fun korteSpanningWordtThrillerOnderEenUur() {
        val intent = AskParser.parse("Iets korts en spannends")
        assertEquals(AskMedia.Any, intent.media)
        assertEquals(listOf("thriller"), intent.genres)
        assertEquals(60, intent.maxMinutes)
        // "spannend" zit al in thriller en voegt als stemming niets toe.
        assertTrue(intent.moods.isEmpty())
        assertTrue(intent.asksForTitles)
    }

    @Test
    fun komedieZonderHorrorIsEenNieuweVraag() {
        val intent = AskParser.parse("Een komedie zonder horror")
        assertEquals(listOf("comedy"), intent.genres)
        assertEquals(listOf("horror"), intent.excludedGenres)
        assertFalse(AskIntent.isFollowUp("Een komedie zonder horror"))
        assertTrue(AskIntent.isFollowUp("zonder horror"))
        assertTrue(AskIntent.isFollowUp("iets korter graag"))
        assertFalse(AskIntent.isFollowUp("Iets zoals Dark"))
    }

    @Test
    fun liveEnSportVragen() {
        assertTrue(AskParser.parse("Wat is er nu live op tv?").wantsLive)
        val sport = AskParser.parse("Voetbal vandaag")
        assertTrue(sport.wantsLive)
        assertTrue(sport.wantsSport)
        assertFalse(sport.isEmpty)
    }

    @Test
    fun voorbeeldEnPersoonBlijvenBuitenDeRest() {
        val dark = AskParser.parse("series zoals Dark")
        assertEquals("Dark", dark.like)
        assertEquals(AskMedia.Series, dark.media)
        // "dark" is hier de titel, geen stemming.
        assertTrue(dark.moods.isEmpty())

        val hanks = AskParser.parse("een film met Tom Hanks")
        assertEquals("Tom Hanks", hanks.person)
        assertEquals(AskMedia.Movie, hanks.media)
        assertEquals("Tom Hanks", AskPerson.name("een film met Tom Hanks"))

        // "met zwarte humor" gaat over niemand.
        assertNull(AskPerson.name("met veel humor"))
    }

    @Test
    fun landJaarEnSoortUitEenZin() {
        val intent = AskParser.parse("franse misdaadserie uit de jaren 90")
        assertEquals(AskMedia.Series, intent.media)
        assertEquals(listOf("crime"), intent.genres)
        assertEquals(listOf("FR", "BE"), intent.countries)
        assertEquals(1990, intent.startYear)
        assertEquals(1999, intent.endYear)
        assertEquals("Scandinavië", AskRegions.regionName(AskRegions.countries("scandinavische")))
        assertEquals(1990 to 1999, AskRegions.decade("jaren negentig", 2026))
        // "Indiana Jones" is geen zoektocht naar India.
        assertTrue(AskRegions.countries("indiana jones").isEmpty())
    }

    @Test
    fun vervolgvraagPastDeVorigeAan() {
        val previous = AskParser.parse("iets spannends")
        val korter = previous.refined(AskParser.parse("korter"), "korter")
        assertEquals(60, korter.maxMinutes)
        assertEquals(listOf("thriller"), korter.genres)

        val lieverFilm = previous.refined(AskParser.parse("Liever een film"), "Liever een film")
        assertEquals(AskMedia.Movie, lieverFilm.media)

        // Wat je nu vraagt is niet langer uitgesloten, en andersom.
        val zonder = AskParser.parse("zonder horror")
        val refined = AskParser.parse("iets spannends").refined(zonder, "zonder horror")
        assertEquals(listOf("horror"), refined.excludedGenres)
    }

    @Test
    fun filtersDieTmdbBegrijpt() {
        val film = AskFilter(genres = listOf("comedy"), excludedGenres = listOf("horror"), maxMinutes = 60, wantsOnlyMovies = true)
        val params = film.params(isMovie = true)!!
        assertEquals("35", params["with_genres"])
        assertEquals("27", params["without_genres"])
        // "Iets korts" is een uur: voor een film hooguit anderhalf uur.
        assertEquals("95", params["with_runtime.lte"])
        assertEquals(65, film.runtimeLimit(isMovie = false))

        // TMDB kent geen thriller voor series: via de keywords.
        val series = AskFilter(genres = listOf("thriller"))
        assertEquals("316362|12565|288394|470|10410", series.params(isMovie = false)?.get("with_keywords"))
        assertNull(series.params(isMovie = true)?.get("with_keywords"))
    }

    @Test
    fun stemmingGaatViaGenresEnKeywords() {
        val cozy = AskFilter(moods = listOf("cozy"))
        val params = cozy.params(isMovie = true)!!
        assertEquals("35|10751|10749|16", params["with_genres"])
        assertTrue(params["without_genres"]!!.contains("27"))
        assertTrue(params["without_genres"]!!.contains("28"))

        val tense = AskFilter(moods = listOf("tense"))
        assertTrue(tense.params(isMovie = false)!!["with_genres"]!!.contains("9648"))
        // Naar landen gaat via dezelfde tabel.
        val dutch = AskFilter(countries = listOf("NL", "BE")).params(isMovie = true)!!
        assertEquals("NL|BE", dutch["with_origin_country"])
    }
}
