package com.veyra.windows.data.playback

import com.veyra.windows.data.servers.PlayableSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AfterWatchRuleTest {
    @Test
    fun alleenMeteenTonenAlsUitgekekenFilmOfLaatsteAflevering() {
        assertEquals(
            AfterWatchRule.Decision.Suggest,
            AfterWatchRule.decide(true, true, false, false, false, AfterWatchRule.Kind.Movie),
        )
        assertEquals(
            AfterWatchRule.Decision.SuggestIfNoNextEpisode,
            AfterWatchRule.decide(true, true, false, false, false, AfterWatchRule.Kind.Episode),
        )
        assertEquals(
            AfterWatchRule.Decision.Skip,
            AfterWatchRule.decide(true, false, false, false, false, AfterWatchRule.Kind.Movie),
        )
        assertEquals(
            AfterWatchRule.Decision.Skip,
            AfterWatchRule.decide(false, true, false, false, false, AfterWatchRule.Kind.Movie),
        )
        assertEquals(
            AfterWatchRule.Decision.Skip,
            AfterWatchRule.decide(true, true, true, false, false, AfterWatchRule.Kind.Movie),
        )
        assertEquals(
            AfterWatchRule.Decision.Skip,
            AfterWatchRule.decide(true, true, false, true, false, AfterWatchRule.Kind.Movie),
        )
        assertEquals(
            AfterWatchRule.Decision.Skip,
            AfterWatchRule.decide(true, true, false, false, true, AfterWatchRule.Kind.Movie),
        )
        assertEquals(
            AfterWatchRule.Decision.Skip,
            AfterWatchRule.decide(true, true, false, false, false, AfterWatchRule.Kind.Other),
        )
    }

    @Test
    fun eenTitelKomtHooguitEensPerZesUur() {
        val key = "tmdb:movie:550"
        val now = 1_000_000_000L
        assertTrue(AfterWatchRule.mayShow(key, emptyMap(), now))
        assertFalse(AfterWatchRule.mayShow(key, mapOf(key to now - 60_000L), now))
        assertTrue(AfterWatchRule.mayShow(key, mapOf(key to now - AfterWatchRule.COOLDOWN_MS), now))
        // Een klok die terugspringt blokkeert het venster niet voor altijd.
        assertTrue(AfterWatchRule.mayShow(key, mapOf(key to now + 60_000L), now))
    }

    @Test
    fun titleKeyGebruiktTmdbEnSoort() {
        val movie = PlaybackRequest(
            source = PlayableSource(
                id = "s",
                serverId = "server-1",
                serverName = "Server",
                name = "Film.mkv",
                description = "",
                url = "https://example.invalid/stream",
            ),
            title = "Film",
            queryTitle = "Film",
            tmdbId = 550,
            contentId = "tmdb:movie:550",
        )
        assertEquals("tmdb:movie:550", AfterWatchRule.titleKey(movie))
        val episode = movie.copy(season = 1, episode = 2, tmdbId = 1399, contentId = "tmdb:tv:1399:1:2", seriesTitle = "Serie")
        assertEquals("tmdb:tv:1399", AfterWatchRule.titleKey(episode))
        assertEquals("Serie", AfterWatchRule.displayTitle(episode))
        assertNull(AfterWatchRule.titleKey(movie.copy(tmdbId = null)))
    }
}
