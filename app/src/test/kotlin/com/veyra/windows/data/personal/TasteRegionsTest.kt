package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TasteRegionsTest {
    @Test
    fun scandinavischeTalenSamenGevenDeNoordseLanden() {
        assertEquals(
            listOf("SE", "DK", "NO", "FI", "IS"),
            TasteRegions.originCountries(mapOf("da" to 0.2, "sv" to 0.15)),
        )
        // Een overwegend Engelse geschiedenis met wat Zweeds levert geen Noordse regio op.
        assertTrue(TasteRegions.originCountries(mapOf("en" to 0.7, "sv" to 0.3)).isEmpty())
    }

    @Test
    fun engelsEnNederlandsGevenGeenRegioEnEenDuidelijkeTaalWel() {
        assertTrue(TasteRegions.originCountries(mapOf("en" to 0.6, "fr" to 0.4)).isEmpty())
        assertTrue(TasteRegions.originCountries(mapOf("nl" to 0.8, "de" to 0.2)).isEmpty())
        assertEquals(listOf("FR", "BE"), TasteRegions.originCountries(mapOf("fr" to 0.55, "en" to 0.45)))
        assertEquals(listOf("JP"), TasteRegions.originCountries(mapOf("jpn" to 1.0)))
        assertTrue(TasteRegions.originCountries(mapOf("ko" to 0.3, "fr" to 0.3, "de" to 0.4)).isEmpty())
    }

    @Test
    fun zonderDuidelijkeMeerderheidGeenRegio() {
        assertTrue(TasteRegions.originCountries(mapOf("ko" to 0.3, "fr" to 0.3, "de" to 0.4)).isEmpty())
        assertTrue(TasteRegions.originCountries(emptyMap()).isEmpty())
        assertTrue(TasteRegions.originCountries(mapOf("fr" to 0.0)).isEmpty())
    }

    @Test
    fun taalverhoudingPerGenreUitEigenTitels() {
        fun saved(id: String, language: String?, isMovie: Boolean = false, genres: List<Int> = listOf(80)) = SavedTitle(
            id = id, title = id, isMovie = isMovie, tmdbId = id.toLong(), genreIds = genres, originalLanguage = language,
        )
        val favorites = listOf(saved("1", "sv"), saved("2", "da"), saved("3", "en", genres = listOf(35)))
        val ratings = mapOf("1" to TitleRating(9))
        val regions = NowLogic.tasteRegionCountries(favorites, emptyList(), ratings, "crime")
        assertEquals(listOf("SE", "DK", "NO", "FI", "IS"), regions)
        // Zonder taal geen gok.
        assertTrue(NowLogic.tasteRegionCountries(listOf(saved("4", null)), emptyList(), emptyMap(), "crime").isEmpty())
    }

    @Test
    fun overheersendeTaalVraagtZesTitelsEnDeHelftVanHetGewicht() {
        fun saved(id: String, language: String?) = SavedTitle(
            id = id, title = id, isMovie = false, tmdbId = id.toLong(), originalLanguage = language,
        )
        val mostlySwedish = (1..4).map { saved("$it", "sv") } + listOf(saved("5", "en"), saved("6", "en"))
        assertEquals("sv", NowLogic.preferredLanguage(mostlySwedish, emptyList()))
        // Vijf titels is te weinig voor een voorkeur, ook al is de taal eenduidig.
        assertTrue(NowLogic.preferredLanguage(mostlySwedish.take(5), emptyList()) == null)
        // Engelse titels overheersen hier het gewicht.
        val mostlyEnglish = listOf(saved("1", "sv"), saved("2", "sv")) + (3..6).map { saved("$it", "en") }
        assertEquals("en", NowLogic.preferredLanguage(mostlyEnglish, emptyList()))
        // Zonder talen valt er niets te zeggen.
        assertTrue(NowLogic.preferredLanguage(listOf(saved("1", null)), emptyList()) == null)
    }

    @Test
    fun bewaardeTitelOnthoudtOorspronkelijkeTaal() {
        val item = CatalogItem(
            id = 42, kind = MediaKind.Series, title = "Broen", overview = "",
            posterPath = null, backdropPath = null, year = "2011", rating = 8.0,
            genreIds = listOf(80), originalLanguage = "sv",
        )
        val saved = SavedTitle.of(item, 1L)
        assertEquals("sv", saved.originalLanguage)
        assertEquals("sv", saved.toCatalogItem().originalLanguage)
    }
}
