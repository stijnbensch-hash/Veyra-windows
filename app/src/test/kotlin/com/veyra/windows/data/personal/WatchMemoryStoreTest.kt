package com.veyra.windows.data.personal

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WatchMemoryStoreTest {
    @Test
    fun followAndUnfollowByName() {
        val file = Files.createTempFile("watch-memory", ".json")
        Files.delete(file)
        val store = WatchMemoryStore(file) { 5000L }
        assertFalse(store.isFollowing("Dark"))

        store.follow("Dark", kind = "series", tmdbId = 70523L)
        assertTrue(store.isFollowing("  dark  "))
        val pinned = store.pinnedSeries().single()
        assertEquals("Dark", pinned.title)
        assertEquals(70523L, pinned.tmdbId)
        assertEquals(5000L, pinned.pinnedAt)

        store.unfollow("Dark")
        assertFalse(store.isFollowing("Dark"))
        assertTrue(store.pinnedSeries().isEmpty())
    }

    @Test
    fun moviesAreNotPinnedSeries() {
        val file = Files.createTempFile("watch-memory", ".json")
        Files.delete(file)
        val store = WatchMemoryStore(file)
        store.follow("Heat", kind = "movie", tmdbId = 949L)
        assertTrue(store.isFollowing("Heat"))
        assertTrue(store.pinnedSeries().isEmpty())
    }
}
