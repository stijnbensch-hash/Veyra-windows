package com.veyra.windows.data.home

import com.veyra.windows.data.personal.WatchEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoWatchTest {
    private val hour = 3_600_000L

    private fun event(contentId: String, at: Long) = WatchEvent(
        id = "$contentId@$at",
        contentId = contentId,
        title = "Titel $contentId",
        kind = if (contentId.contains(":tv:")) "episode" else "movie",
        startedAt = at,
    )

    @Test
    fun titlesWithinSixHoursFormOneSession() {
        val t0 = 1_800_000_000_000L
        val matrix = CoWatchMatrix.build(
            listOf(
                event("tmdb:movie:1", t0),
                event("tmdb:movie:2", t0 + 2 * hour),
                event("tmdb:movie:3", t0 + 9 * hour),
                event("tmdb:movie:4", t0 + 10 * hour),
            ),
        )
        assertEquals(2, matrix.sessions)
        assertEquals(listOf("movie:2"), matrix.neighbors("movie:1"))
        assertEquals(listOf("movie:4"), matrix.neighbors("movie:3"))
        assertEquals(1, matrix.entry("movie:1")?.links)
        assertEquals(1, matrix.entry("movie:2")?.sessions)
    }

    @Test
    fun episodesOfOneSeriesCountAsOneTitle() {
        val t0 = 1_800_000_000_000L
        val matrix = CoWatchMatrix.build(
            listOf(
                event("tmdb:tv:100:1:1", t0),
                event("tmdb:tv:100:1:2", t0 + hour),
                event("tmdb:movie:5", t0 + 2 * hour),
            ),
        )
        assertEquals(setOf("tv:100", "movie:5"), matrix.entries.keys)
        assertEquals(listOf("movie:5"), matrix.neighbors("tv:100"))
    }

    @Test
    fun aTitleInMoreSessionsGetsAStrongerClusterWeight() {
        val t0 = 1_800_000_000_000L
        val events = ArrayList<WatchEvent>()
        // Eén avond met drie titels (twee partners per titel), daarna een paar (één partner).
        events.add(event("tmdb:movie:1", t0))
        events.add(event("tmdb:movie:2", t0 + hour))
        events.add(event("tmdb:movie:3", t0 + 2 * hour))
        events.add(event("tmdb:movie:4", t0 + 24 * hour))
        events.add(event("tmdb:movie:5", t0 + 25 * hour))
        val matrix = CoWatchMatrix.build(events)
        assertEquals(2, matrix.sessions)
        assertEquals(1, matrix.entry("movie:1")?.sessions)
        assertEquals(2, matrix.entry("movie:1")?.links)
        assertEquals(1.0, matrix.clusterWeight("movie:1"), 1e-9)
        assertEquals(0.5, matrix.clusterWeight("movie:4"), 1e-9)
    }

    @Test
    fun titleKeyOnlyAcceptsTmdbMoviesAndSeries() {
        assertEquals("movie:603", CoWatchMatrix.titleKey("tmdb:movie:603"))
        assertEquals("tv:603", CoWatchMatrix.titleKey("tmdb:tv:603:1:2"))
        assertNull(CoWatchMatrix.titleKey("trakt:movie:603"))
        assertNull(CoWatchMatrix.titleKey("tmdb:person:603"))
        assertNull(CoWatchMatrix.titleKey("tmdb:movie:abc"))
    }

    @Test
    fun aThinMatrixIsNotUsableYet() {
        val t0 = 1_800_000_000_000L
        val matrix = CoWatchMatrix.build(
            listOf(event("tmdb:movie:1", t0), event("tmdb:movie:2", t0 + hour)),
        )
        assertFalse(matrix.isUsable)
        assertTrue(matrix.entries.isNotEmpty())
    }
}
