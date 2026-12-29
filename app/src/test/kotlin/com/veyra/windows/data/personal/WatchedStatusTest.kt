package com.veyra.windows.data.personal

import com.veyra.windows.data.kronix.KronixWatchedKeys
import com.veyra.windows.data.trakt.WatchedShowDetails
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WatchedStatusTest {
    @Test
    fun continueProgressCountsWatchedAndCurrentEpisodeAgainstAired() {
        val status = buildWatchedStatus(
            events = emptyList(),
            traktShows = WatchedShowDetails(
                counts = mapOf(1399L to 3),
                episodes = emptySet(),
                totals = mapOf(1399L to 10),
            ),
        )
        // (3 gezien + 0,5 van de lopende aflevering) / 10 uitgezonden = 0,35.
        assertEquals(0.35f, status.continueProgress(1399L, 0.5f), 0.0001f)
        // Zonder bekende aantallen blijft de voortgang in de lopende aflevering staan.
        assertEquals(0.4f, status.continueProgress(42L, 0.4f), 0.0001f)
        assertEquals(0.4f, status.continueProgress(null, 0.4f), 0.0001f)
    }

    @Test
    fun continueProgressUpNextCountsNoPartialEpisode() {
        val status = buildWatchedStatus(
            events = emptyList(),
            traktShows = WatchedShowDetails(
                counts = mapOf(1399L to 3),
                episodes = emptySet(),
                totals = mapOf(1399L to 10),
            ),
        )
        // Apple: bij "volgende aflevering nog niet begonnen" telt het lopende stuk 0: 3 / 10.
        assertEquals(0.3f, status.continueProgress(1399L, 0.5f, isUpNext = true), 0.0001f)
    }

    @Test
    fun continueProgressUsesKronixLeftPlusOwnWatchedEpisodesWhenTraktIsAbsent() {
        fun episode(show: Long, season: Int, episode: Int) = WatchEvent(
            id = "$show-$season-$episode",
            contentId = "tmdb:tv:$show:$season:$episode",
            title = "Afl. $episode",
            kind = "episode",
            seriesTitle = "Serie",
            season = season,
            episode = episode,
            completed = true,
        )
        val status = buildWatchedStatus(
            events = listOf(episode(1399, 1, 1), episode(1399, 1, 2)),
            kronix = KronixWatchedKeys(
                started = setOf("tmdb:tv:1399"),
                left = mapOf("tmdb:tv:1399" to 8),
            ),
        )
        // 2 gezien, 8 open van Kronix = 10 uitgezonden; (2 + 0,5) / 10 = 0,25.
        assertEquals(0.25f, status.continueProgress(1399L, 0.5f), 0.0001f)
        // Zonder eigen geziene afleveringen blijft de voortgang in de aflevering staan.
        val noSeen = buildWatchedStatus(
            events = emptyList(),
            kronix = KronixWatchedKeys(started = setOf("tmdb:tv:1399"), left = mapOf("tmdb:tv:1399" to 8)),
        )
        assertEquals(0.4f, noSeen.continueProgress(1399L, 0.4f), 0.0001f)
    }

    @Test
    fun kronixCountsTakePrecedenceOverTrakt() {
        fun episode(show: Long, season: Int, episode: Int) = WatchEvent(
            id = "$show-$season-$episode",
            contentId = "tmdb:tv:$show:$season:$episode",
            title = "Afl. $episode",
            kind = "episode",
            seriesTitle = "Serie",
            season = season,
            episode = episode,
            completed = true,
        )
        // Trakt kent 3 gezien van 10 (bar 0,35 bij 0,5 in de aflevering); Kronix zegt dat er nog
        // 5 open staan en de geschiedenis kent 3 geziene afleveringen: totaal 8, bar 0,4375.
        val status = buildWatchedStatus(
            events = listOf(episode(1399, 1, 1), episode(1399, 1, 2), episode(1399, 1, 3)),
            traktShows = WatchedShowDetails(
                counts = mapOf(1399L to 3),
                episodes = emptySet(),
                totals = mapOf(1399L to 10),
            ),
            kronix = KronixWatchedKeys(
                started = setOf("tmdb:tv:1399"),
                left = mapOf("tmdb:tv:1399" to 5),
            ),
        )
        assertEquals(0.4375f, status.continueProgress(1399L, 0.5f), 0.0001f)
        assertEquals(5, status.partialRemaining("tmdb:tv:1399"))
    }

    @Test
    fun kronixStartedBeatsTraktFullyWatched() {
        fun episode(show: Long, season: Int, episode: Int) = WatchEvent(
            id = "$show-$season-$episode",
            contentId = "tmdb:tv:$show:$season:$episode",
            title = "Afl. $episode",
            kind = "episode",
            seriesTitle = "Serie",
            season = season,
            episode = episode,
            completed = true,
        )
        // Trakt zegt 10 van 10 bekeken, maar Kronix zegt dat er nog 2 open staan: Kronix wint.
        val status = buildWatchedStatus(
            events = (1..8).map { episode(1399, 1, it) },
            traktShows = WatchedShowDetails(
                counts = mapOf(1399L to 10),
                episodes = emptySet(),
                totals = mapOf(1399L to 10),
            ),
            kronix = KronixWatchedKeys(
                started = setOf("tmdb:tv:1399"),
                left = mapOf("tmdb:tv:1399" to 2),
            ),
        )
        assertFalse(status.isWatchedKey("tmdb:tv:1399"))
        assertEquals(2, status.partialRemaining("tmdb:tv:1399"))
        assertEquals((8 + 0.5f) / 10f, status.continueProgress(1399L, 0.5f), 0.0001f)
    }

    @Test
    fun kronixFullyWatchedTitleIsWatchedWithoutPartial() {
        val status = buildWatchedStatus(
            events = emptyList(),
            kronix = KronixWatchedKeys(titles = setOf("tmdb:tv:1399", "tmdb:movie:603")),
        )
        assertTrue(status.isWatchedKey("tmdb:tv:1399"))
        assertTrue(status.isWatchedKey("tmdb:movie:603"))
        assertFalse(status.hasPartialKey("tmdb:tv:1399"))
    }
}
