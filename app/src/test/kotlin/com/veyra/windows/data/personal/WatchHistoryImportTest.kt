package com.veyra.windows.data.personal

import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.servers.PlayableSource
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WatchHistoryImportTest {
    private fun request(contentId: String, title: String = "De film") = PlaybackRequest(
        source = PlayableSource(
            id = "bron",
            serverId = "server",
            serverName = "Eigen server",
            name = "film.mkv",
            description = "",
            url = "https://example.invalid/stream",
        ),
        title = title,
        queryTitle = title,
        tmdbId = 603,
        contentId = contentId,
    )

    @Test
    fun exportEnImportRondtAfZonderDubbelen() {
        val dir = Files.createTempDirectory("veyra-history-import")
        val store = WatchHistoryStore(dir.resolve("history.json"), now = { 1_000L })
        val id = store.begin(request("tmdb:movie:603", "The Matrix"))
        store.update(id, 5_000.0, 10_000.0)

        val exported = store.exportJsonLines()
        assertEquals(1, exported.lines().count { it.isNotBlank() })

        val other = WatchHistoryStore(dir.resolve("other.json"), now = { 2_000L })
        assertEquals(1, other.importJsonLines(exported))
        assertEquals(0, other.importJsonLines(exported))
        val imported = other.all().single()
        assertEquals("The Matrix", imported.title)
        // Wat binnenkomt telt als import en gaat nooit meer naar Trakt.
        assertEquals("import", imported.source)
        assertTrue(imported.syncedToTrakt)
        // Onleesbare regels en lege regels worden overgeslagen.
        assertEquals(0, other.importJsonLines("geen json\n\n"))
    }

    @Test
    fun wissenVanTraktImportLaatEigenKijkbeurtenStaan() {
        val dir = Files.createTempDirectory("veyra-history-trakt")
        val store = WatchHistoryStore(dir.resolve("history.json"), now = { 1_000L })
        val own = store.begin(request("tmdb:movie:603"))
        store.update(own, 5_000.0, 10_000.0)
        store.merge(
            listOf(
                WatchEvent(
                    id = "trakt-1",
                    contentId = "tmdb:movie:55",
                    title = "Fight Club",
                    kind = "movie",
                    startedAt = 900L,
                    source = WatchEvent.SOURCE_TRAKT,
                ),
            ),
        )
        assertEquals(2, store.count())
        assertEquals(1, store.removeTraktImported())
        assertEquals(1, store.count())
        assertEquals("tmdb:movie:603", store.all().single().contentId)
    }
}
