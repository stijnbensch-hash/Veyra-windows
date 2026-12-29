package com.veyra.windows.data

import kotlin.test.Test
import kotlin.test.assertEquals

class PosterRatingSourceTest {
    @Test
    fun scoresOpTienMetNederlandseKomma() {
        assertEquals("★ 7,4", PosterRatingSource.TMDB.badgeText(7.42))
        assertEquals("★ 8,1", PosterRatingSource.IMDb.badgeText(8.1))
    }

    @Test
    fun procentenEnPuntenPerBron() {
        assertEquals("★ 85%", PosterRatingSource.Tomatometer.badgeText(85.0))
        assertEquals("★ 72%", PosterRatingSource.Popcornmeter.badgeText(71.6))
        assertEquals("★ 85", PosterRatingSource.Metacritic.badgeText(85.0))
        assertEquals("★ 4,2/5", PosterRatingSource.Letterboxd.badgeText(4.2))
    }
}
