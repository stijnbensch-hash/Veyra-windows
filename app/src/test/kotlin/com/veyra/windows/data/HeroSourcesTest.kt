package com.veyra.windows.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HeroSourcesTest {
    @Test
    fun sleutelRondomLezenGeeftDezelfdeBron() {
        val source = HeroSource(MediaKind.Series, HeroList.TrendingWeek)
        assertEquals(source, HeroSource.parse(source.storageKey))
        assertEquals(HeroSourceDefaults.primary, HeroSource.parse("movie:trendingDay"))
        assertNull(HeroSource.parse(""))
        assertNull(HeroSource.parse("film:popular"))
        assertNull(HeroSource.parse(null))
    }

    @Test
    fun binnenkortAlleenVoorFilmsEnEigenLabelVoorSeries() {
        assertTrue(HeroList.Upcoming in HeroList.available(MediaKind.Movie))
        assertTrue(HeroList.Upcoming !in HeroList.available(MediaKind.Series))
        assertEquals("TMDB nu in de bioscoop", HeroList.NowPlayingOrOnTheAir.label(MediaKind.Movie))
        assertEquals("TMDB nu op tv", HeroList.NowPlayingOrOnTheAir.label(MediaKind.Series))
    }

    @Test
    fun mengenWisseltAfZonderDubbels() {
        val film = CatalogItem(1, MediaKind.Movie, "A", "", null, null, null, null)
        val serie = CatalogItem(2, MediaKind.Series, "B", "", null, null, null, null)
        val dubbel = CatalogItem(1, MediaKind.Movie, "A", "", null, null, null, null)
        val mixed = HeroSourceMix.alternate(listOf(film, dubbel), listOf(serie))
        assertEquals(listOf(film.key, serie.key), mixed.map { it.key })
        assertEquals(listOf(film.key), HeroSourceMix.alternate(listOf(film), emptyList()).map { it.key })
    }
}
