package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.SeriesSeason
import com.veyra.windows.data.playback.WatchProgressStore
import com.veyra.windows.data.trakt.WatchedEpisode
import com.veyra.windows.data.trakt.WatchedShowDetails
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WatchedEditTest {
    private fun movie(id: Int, title: String = "Film") = CatalogItem(
        id = id,
        kind = MediaKind.Movie,
        title = title,
        overview = "",
        posterPath = "/p$id.jpg",
        backdropPath = null,
        year = "2020",
        rating = 7.0,
    )

    private fun series(id: Int, title: String = "Serie") = CatalogItem(
        id = id,
        kind = MediaKind.Series,
        title = title,
        overview = "",
        posterPath = "/s$id.jpg",
        backdropPath = null,
        year = "2021",
        rating = 8.0,
    )

    private fun season(number: Int, episodes: Int) =
        SeriesSeason(number = number, name = "Seizoen $number", episodeCount = episodes, posterUrl = null, airDate = null)

    @Test
    fun markMovieWatchedWritesHistoryAndProgressAndUnmarkClearsBoth() = runBlocking {
        val dir = Files.createTempDirectory("veyra-watched-edit")
        val history = WatchHistoryStore(dir.resolve("history.json"))
        val progress = WatchProgressStore(dir.resolve("progress.json"))
        val item = movie(550)

        assertFalse(WatchedEdit.isWatched(item, history, progress))
        val marked = WatchedEdit.setWatched(item, mark = true, seasons = emptyList(), history = history, progressStore = progress)
        assertTrue(marked)
        assertTrue(WatchedEdit.isWatched(item, history, progress))
        assertTrue(history.isWatched("tmdb:movie:550"))
        assertTrue(progress.isWatched("tmdb:movie:550"))

        val unmarked = WatchedEdit.setWatched(item, mark = false, seasons = emptyList(), history = history, progressStore = progress)
        assertTrue(unmarked)
        assertFalse(WatchedEdit.isWatched(item, history, progress))
        assertFalse(history.isWatched("tmdb:movie:550"))
        assertFalse(progress.isWatched("tmdb:movie:550"))
    }

    @Test
    fun markSeriesWatchedMarksEveryEpisodeOfEveryAiredSeason() = runBlocking {
        val dir = Files.createTempDirectory("veyra-watched-edit-series")
        val history = WatchHistoryStore(dir.resolve("history.json"))
        val progress = WatchProgressStore(dir.resolve("progress.json"))
        val item = series(1399)
        val seasons = listOf(season(0, 1), season(1, 3), season(2, 2))

        WatchedEdit.setWatched(item, mark = true, seasons = seasons, history = history, progressStore = progress)
        assertTrue(WatchedEdit.isWatched(item, history, progress))
        // Specials (seizoen 0) tellen niet mee; seizoen 1 en 2 samen zijn vijf afleveringen.
        val episodes = progress.all().filter { it.tmdbId == 1399L && it.isEpisode }
        assertEquals(5, episodes.size)
        assertTrue(episodes.all { it.finished })
        assertTrue(history.all().count { it.contentId.startsWith("tmdb:tv:1399:") } == 5)

        WatchedEdit.setWatched(item, mark = false, seasons = seasons, history = history, progressStore = progress)
        assertFalse(WatchedEdit.isWatched(item, history, progress))
        assertTrue(progress.all().none { it.tmdbId == 1399L && it.isEpisode })
        assertTrue(history.all().none { it.contentId.startsWith("tmdb:tv:1399:") })
    }

    @Test
    fun unwatchGivesTheRemovedEpisodesForKronixRemovals() = runBlocking {
        val dir = Files.createTempDirectory("veyra-watched-removals")
        val history = WatchHistoryStore(dir.resolve("history.json"))
        val progress = WatchProgressStore(dir.resolve("progress.json"))
        val item = series(1399)
        WatchedEdit.setWatched(
            item,
            mark = true,
            seasons = listOf(season(1, 2), season(2, 1)),
            history = history,
            progressStore = progress,
        )

        // Seizoen 1 "niet bekeken": de wissingen zijn precies de afleveringen van dat seizoen.
        assertEquals(
            setOf("tmdb:tv:1399:1:1", "tmdb:tv:1399:1:2"),
            progress.finishedEpisodeIds(1399, season = 1).toSet(),
        )
        val seasonRemoved = history.removeSeasonEpisodes("tmdb:tv:1399", 1)
        assertEquals(setOf("tmdb:tv:1399:1:1", "tmdb:tv:1399:1:2"), seasonRemoved.toSet())
        assertEquals(setOf("tmdb:tv:1399:2:1"), history.watchedKeys().filter { it.startsWith("tmdb:tv:1399:") }.toSet())

        // De rest van de serie "niet bekeken": alleen wat er nog stond, nooit de serie-sleutel zelf.
        val restRemoved = history.removeContentAndEpisodes("tmdb:tv:1399")
        assertEquals(listOf("tmdb:tv:1399:2:1"), restRemoved)
        assertTrue(history.all().none { it.contentId.startsWith("tmdb:tv:1399") })
    }

    @Test
    fun traktOnlyEpisodesGiveKronixRemovalsForSeasonAndSeries() {
        val details = WatchedShowDetails(
            counts = mapOf(1399L to 4),
            episodes = setOf(
                WatchedEpisode(1399L, 0, 1),
                WatchedEpisode(1399L, 1, 1),
                WatchedEpisode(1399L, 1, 2),
                WatchedEpisode(1399L, 2, 1),
                WatchedEpisode(50L, 1, 1),
            ),
            totals = mapOf(1399L to 10),
        )
        assertEquals(
            setOf("tmdb:tv:1399:1:1", "tmdb:tv:1399:1:2", "tmdb:tv:1399:2:1"),
            WatchedEdit.traktWatchedEpisodeIds(1399L, null, details).toSet(),
        )
        assertEquals(
            setOf("tmdb:tv:1399:1:1", "tmdb:tv:1399:1:2"),
            WatchedEdit.traktWatchedEpisodeIds(1399L, 1, details).toSet(),
        )
        assertTrue(WatchedEdit.traktWatchedEpisodeIds(1399L, null, null).isEmpty())
    }

    @Test
    fun canResetProgressOnlyForAMovieWithAResumePoint() = runBlocking {        val dir = Files.createTempDirectory("veyra-watched-reset")
        val progress = WatchProgressStore(dir.resolve("progress.json"))
        val movieItem = movie(42)
        val seriesItem = series(43)
        assertFalse(WatchedEdit.canResetProgress(movieItem, progress, trakt = null))

        progress.markWatched(
            contentId = "tmdb:movie:42",
            kind = "movie",
            title = movieItem.title,
            tmdbId = 42L,
        )
        // Afgekeken: geen hervatpunt meer, dus niets te resetten.
        assertFalse(WatchedEdit.canResetProgress(movieItem, progress, trakt = null))

        progress.applyRemote(
            contentId = "tmdb:movie:42",
            title = movieItem.title,
            percent = 40.0,
            completed = false,
            updatedAt = System.currentTimeMillis() + 10_000,
        )
        assertTrue(WatchedEdit.canResetProgress(movieItem, progress, trakt = null))
        assertFalse(WatchedEdit.canResetProgress(seriesItem, progress, trakt = null))

        WatchedEdit.resetProgress(movieItem, progress, trakt = null)
        assertFalse(WatchedEdit.canResetProgress(movieItem, progress, trakt = null))
    }
}
