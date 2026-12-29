package com.veyra.windows.data.personal

import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.playback.WatchProgressStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class ProfileScopingTest {
    private val request = PlaybackRequest(
        source = PlayableSource(
            id = "bron-1",
            serverId = "server-1",
            serverName = "Eigen server",
            name = "Fight.Club.1999.mkv",
            description = "",
            url = "https://example.invalid/stream",
        ),
        title = "Fight Club",
        queryTitle = "Fight Club",
        tmdbId = 550,
        contentId = "tmdb:movie:550",
    )

    @Test
    fun history_and_progress_stay_within_active_profile() {
        val dir = Files.createTempDirectory("profiles-scope")
        var active = ""
        val history = WatchHistoryStore(dir.resolve("history.json"), now = { 1_000L }, profile = { active })
        val progress = WatchProgressStore(dir.resolve("progress.json"), now = { 1_000L }, profile = { active })

        active = "Kinderen"
        val kidsId = history.begin(request, startedAt = 1_000L)
        history.update(kidsId, 30.0, 100.0)
        history.finish(kidsId, completed = true)
        progress.record(request, 30.0, 100.0)
        assertEquals(1, history.all().size)
        assertNotNull(progress.entry(request.contentId))

        active = ""
        assertEquals(0, history.count())
        assertNull(progress.entry(request.contentId))
        assertTrue(progress.all().isEmpty())

        val defaultId = history.begin(request, startedAt = 2_000L)
        history.update(defaultId, 10.0, 100.0)
        assertEquals(1, history.all().size)
        assertTrue(history.unsyncedForKronix().any { it.id == defaultId })
        progress.record(request, 10.0, 100.0)
        assertEquals(10.0, progress.entry(request.contentId)!!.positionSeconds, 0.0)

        active = "Kinderen"
        assertEquals(1, history.all().size)
        assertEquals(30.0, progress.entry(request.contentId)!!.positionSeconds, 0.0)
        assertTrue(history.unsyncedForKronix().isEmpty())

        val reopened = WatchHistoryStore(dir.resolve("history.json"), now = { 3_000L }, profile = { active })
        assertEquals(1, reopened.all().size)
        assertEquals("Kinderen", reopened.all().first().profile)
    }

    @Test
    fun clearing_removes_only_the_active_profile() {
        val dir = Files.createTempDirectory("profiles-clear")
        var active = ""
        val history = WatchHistoryStore(dir.resolve("history.json"), now = { 1_000L }, profile = { active })
        history.begin(request, startedAt = 1_000L)
        active = "Kinderen"
        history.begin(request.copy(contentId = "tmdb:movie:12", title = "Up"), startedAt = 2_000L)
        history.clear()
        active = ""
        assertEquals(1, history.count())
        assertEquals("Fight Club", history.all().first().title)
        assertEquals(1, history.allProfiles().size)
    }
}
