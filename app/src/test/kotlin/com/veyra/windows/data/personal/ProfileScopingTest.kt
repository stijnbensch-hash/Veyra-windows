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

class ProfileScopedStoresTest {
    @Test
    fun search_history_follows_the_active_profile() {
        val dir = Files.createTempDirectory("profiles-search")
        var active = ""
        val store = com.veyra.windows.data.search.SearchHistoryStore(dir.resolve("search-history.json"), profile = { active })
        store.record("batman")
        active = "Kinderen"
        assertTrue(store.load().isEmpty())
        store.record("paw patrol")
        assertEquals(listOf("paw patrol"), store.load())
        active = ""
        assertEquals(listOf("batman"), store.load())
        store.clear()
        active = "Kinderen"
        assertEquals(listOf("paw patrol"), store.load())
    }

    @Test
    fun pairwise_taste_is_kept_per_profile() {
        val dir = Files.createTempDirectory("profiles-pairwise")
        var active = ""
        val store = PairwiseTasteStore(dir.resolve("pairwise-taste.json"), now = { 1_000L }, profile = { active })
        val a = PairwiseCandidate("A", listOf("drama"), 2000, true)
        val b = PairwiseCandidate("B", listOf("comedy"), 1990, true)
        store.record(a, b, 1_000L)
        assertEquals(1, store.count())
        active = "Kinderen"
        assertEquals(0, store.count())
        assertTrue(store.choices().isEmpty())
        store.record(b, a, 2_000L)
        assertEquals(1, store.count())
        assertEquals("B", store.choices().single().winner.title)
        active = ""
        assertEquals(1, store.count())
        assertEquals("A", store.choices().single().winner.title)
    }

    @Test
    fun surprise_shown_and_taste_are_scoped() {
        val dir = Files.createTempDirectory("profiles-surprise")
        var active = ""
        val shown = com.veyra.windows.data.ask.SurpriseShownStore(dir.resolve("surprise-shown.json"), now = { 1_000L }, profile = { active })
        val taste = com.veyra.windows.data.ask.SurpriseTasteStore(dir.resolve("surprise-taste.json"), profile = { active })
        shown.remember(listOf("tmdb:movie:1"), 1_000L)
        taste.record("tmdb:movie:1", liked = true)
        assertEquals(setOf("tmdb:movie:1"), shown.shown().keys)
        active = "Kinderen"
        assertTrue(shown.shown().isEmpty())
        assertTrue(taste.load().liked.isEmpty())
        shown.remember(listOf("tmdb:movie:2"), 2_000L)
        assertEquals(setOf("tmdb:movie:2"), shown.shown().keys)
        active = ""
        assertEquals(setOf("tmdb:movie:1"), shown.shown().keys)
        assertEquals(listOf("tmdb:movie:1"), taste.load().liked)
    }
}

class ProfileScopedJournalTest {
    @Test
    fun journal_notes_follow_the_active_profile() {
        val dir = Files.createTempDirectory("profiles-journal")
        var active = ""
        var clock = 1_000L
        val store = JournalStore(dir.resolve("journal.json"), profile = { active }, now = { clock })
        assertTrue(store.set("tmdb:movie:1", "Mooie film"))
        active = "Kinderen"
        assertTrue(store.notes().isEmpty())
        clock = 2_000L
        assertTrue(store.set("tmdb:movie:2", "Leuk voor kids"))
        assertEquals("Leuk voor kids", store.note("tmdb:movie:2")?.text)
        active = ""
        assertEquals("Mooie film", store.note("tmdb:movie:1")?.text)
        assertEquals(setOf("tmdb:movie:1"), store.notes().keys)
        assertTrue(Files.exists(dir.resolve("journal.Kinderen.json")))
    }
}

class ProfileRemovalTest {
    @Test
    fun removing_a_profile_cleans_its_history_and_progress() {
        val dir = Files.createTempDirectory("profiles-remove")
        val profiles = WatchProfilesStore(dir.resolve("profiles.json"))
        assertTrue(profiles.add("Kinderen"))
        var active = ""
        val history = WatchHistoryStore(dir.resolve("history.json"), now = { 1_000L }, profile = { active })
        val progress = WatchProgressStore(dir.resolve("progress.json"), now = { 1_000L }, profile = { active })
        val request = PlaybackRequest(
            source = com.veyra.windows.data.servers.PlayableSource(
                id = "bron-1", serverId = "server-1", serverName = "Eigen server",
                name = "Up.mkv", description = "", url = "https://example.invalid/stream",
            ),
            title = "Up", queryTitle = "Up", tmdbId = 12, contentId = "tmdb:movie:12",
        )
        history.begin(request, startedAt = 1_000L)
        progress.record(request, 30.0, 100.0)
        active = "Kinderen"
        history.begin(request, startedAt = 2_000L)
        progress.record(request, 50.0, 100.0)
        profiles.onRemoved = { name ->
            history.removeProfile(name)
            progress.removeProfile(name)
        }
        profiles.remove("Kinderen")
        assertEquals("", profiles.active)
        active = ""
        assertEquals(1, history.allProfiles().size)
        assertEquals("", history.allProfiles().first().profile.orEmpty())
        assertEquals(1, progress.allProfiles().size)
        assertEquals(30.0, progress.allProfiles().first().positionSeconds, 0.0)
    }
}
