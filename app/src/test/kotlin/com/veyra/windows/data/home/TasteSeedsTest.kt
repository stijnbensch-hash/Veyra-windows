package com.veyra.windows.data.home

import com.veyra.windows.data.personal.WatchEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TasteSeedsTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L

    private fun event(
        contentId: String,
        at: Long,
        position: Double = 1200.0,
        duration: Double = 3000.0,
        completed: Boolean = false,
        title: String = "Titel",
        seriesTitle: String? = null,
    ) = WatchEvent(
        id = "$contentId@$at",
        contentId = contentId,
        title = title,
        kind = if (contentId.contains(":tv:")) "episode" else "movie",
        seriesTitle = seriesTitle,
        startedAt = at,
        positionSeconds = position,
        durationSeconds = duration,
        completed = completed,
    )

    @Test
    fun episodesOfOneSeriesCountTogetherAndRecentWeighsMore() {
        val events = listOf(
            event("tmdb:tv:100:1:1", now - 20 * day, completed = true, seriesTitle = "Serie"),
            event("tmdb:tv:100:1:2", now - 2 * day, completed = true, seriesTitle = "Serie"),
            event("tmdb:movie:5", now - 90 * day, completed = true, title = "Oude film"),
        )
        val signals = TasteSignals.build(events, now = now)
        val series = signals.first { it.key == "tmdb:tv:100" }
        val movie = signals.first { it.key == "tmdb:movie:5" }
        // Twee afleveringen geven herhalingsbonus; de recente aflevering weegt zwaarder dan 90 dagen oud.
        assertTrue(series.weight > movie.weight)
        assertEquals("Serie", series.title)
        assertTrue(series.isMovie.not())
        assertEquals(2, series.plays)
    }

    @Test
    fun aTitleStoppedEarlyIsAbandonedAndDoesNotSeed() {
        val events = listOf(event("tmdb:movie:9", now - day, position = 120.0, duration = 3000.0))
        val signals = TasteSignals.build(events, now = now)
        assertTrue(signals.single().abandoned)
        assertTrue(TasteSeeds.seeds(signals, strategy = RailStrategy.CLUSTERED).isEmpty())
    }

    @Test
    fun yourOwnRatingMakesASeedHeavierOrDropsIt() {
        assertEquals(1.7, TasteSeeds.ratingMultiplier(10))
        assertEquals(1.35, TasteSeeds.ratingMultiplier(8))
        assertEquals(1.0, TasteSeeds.ratingMultiplier(7))
        assertEquals(0.6, TasteSeeds.ratingMultiplier(5))
        assertNull(TasteSeeds.ratingMultiplier(4))

        val signals = listOf(
            TasteSignal("tmdb:movie:1", 1, true, "Een", 2.0, 1, now),
            TasteSignal("tmdb:movie:2", 2, true, "Twee", 4.0, 1, now),
            TasteSignal("tmdb:movie:3", 3, true, "Drie", 5.0, 1, now),
        )
        val ratings = mapOf("movie:1" to 9, "movie:2" to 5, "movie:3" to 3)
        val seeds = TasteSeeds.seeds(signals, ratings = ratings, strategy = RailStrategy.RECENT)
        // Titel 3 is weggestemd; titel 1 krijgt 1,7x en gaat vóór titel 2 met 0,6x.
        assertEquals(listOf("tmdb:movie:1", "tmdb:movie:2"), seeds.map { it.contentId })
        assertEquals(2.0 * 1.7, seeds[0].weight, 1e-9)
        assertEquals(4.0 * 0.6, seeds[1].weight, 1e-9)
    }

    @Test
    fun aSeedFromAWatchingClusterWeighsMoreOnlyWithTheClusteredStrategy() {
        val t0 = now
        val events = ArrayList<WatchEvent>()
        events.add(event("tmdb:tv:1:1:1", t0))
        events.add(event("tmdb:tv:2:1:1", t0 + 3_600_000L))
        events.add(event("tmdb:tv:3:1:1", t0 + 2 * 3_600_000L))
        events.add(event("tmdb:movie:4", t0 + 30 * 3_600_000L))
        events.add(event("tmdb:movie:5", t0 + 31 * 3_600_000L))
        // Zes sessies en minstens tien titels zijn nodig voor een bruikbare matrix.
        val more = ArrayList<WatchEvent>()
        for (day in 2..6) {
            more.add(event("tmdb:movie:${20 + day * 2}", t0 + day * 24 * 3_600_000L))
            more.add(event("tmdb:movie:${21 + day * 2}", t0 + day * 24 * 3_600_000L + 3_600_000L))
        }
        val matrix = CoWatchMatrix.build(events + more)
        assertTrue(matrix.isUsable)
        val signals = listOf(TasteSignal("tmdb:tv:1", 1, false, "Serie 1", 2.0, 1, t0))
        val clustered = TasteSeeds.seeds(signals, strategy = RailStrategy.CLUSTERED, coWatch = matrix)
        val recent = TasteSeeds.seeds(signals, strategy = RailStrategy.RECENT, coWatch = matrix)
        assertEquals(2.0, recent.single().weight, 1e-9)
        assertTrue(clustered.single().weight > recent.single().weight)
    }
}
