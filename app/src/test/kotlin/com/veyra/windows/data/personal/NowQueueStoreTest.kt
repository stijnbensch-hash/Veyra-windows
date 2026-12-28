package com.veyra.windows.data.personal

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NowQueueStoreTest {
    @Test
    fun keyUsesTmdbIdWhenPresentOtherwiseNormalizedTitle() {
        assertEquals("tmdb-m-12", NowQueueStore.key(12, isMovie = true, title = "Heat"))
        assertEquals("tmdb-t-34", NowQueueStore.key(34, isMovie = false, title = "Dark"))
        assertEquals("title-dark  ways", NowQueueStore.key(null, isMovie = false, title = "  Dark   Ways "))
        assertEquals("title-x", NowQueueStore.key(0, isMovie = true, title = "X"))
    }

    @Test
    fun toggleAddsAndRemoves() {
        val file = Files.createTempFile("now-queue", ".json")
        Files.delete(file)
        val store = NowQueueStore(file) { 1000L }
        assertTrue(store.toggle("Heat", detail = "1995 · Misdaad", tmdbId = 949L, isMovie = true))
        assertTrue(store.contains("tmdb-m-949"))
        val entry = store.all().single()
        assertEquals("Heat", entry.title)
        assertEquals("1995 · Misdaad", entry.detail)
        assertEquals(1000L, entry.addedAt)

        // Nog eens toggelen haalt hem weg.
        assertFalse(store.toggle("Heat", tmdbId = 949L, isMovie = true))
        assertFalse(store.contains("tmdb-m-949"))

        // Dezelfde titel onder een andere noemer (titel i.p.v. id) is een andere sleutel.
        assertTrue(store.toggle("Heat", tmdbId = null, isMovie = true))
        assertEquals("title-heat", store.all().single().id)
    }

    @Test
    fun moveSwapsNeighboursAndKeepsBounds() {
        val file = Files.createTempFile("now-queue", ".json")
        Files.delete(file)
        val store = NowQueueStore(file)
        store.add(NowQueueEntry(id = "a", title = "A"))
        store.add(NowQueueEntry(id = "b", title = "B"))
        store.add(NowQueueEntry(id = "c", title = "C"))
        assertFalse(store.move("a", -1))
        assertFalse(store.move("c", 1))
        assertFalse(store.move("onbekend", 1))
        assertTrue(store.move("c", -1))
        assertEquals(listOf("a", "c", "b"), store.all().map { it.id })
        assertTrue(store.move("a", 1))
        assertEquals(listOf("c", "a", "b"), store.all().map { it.id })
    }

    @Test
    fun keepsAtMostTwentyAndPersists() {
        val file = Files.createTempFile("now-queue", ".json")
        Files.delete(file)
        val store = NowQueueStore(file)
        for (i in 1..25) store.add(NowQueueEntry(id = "t$i", title = "Titel $i"))
        assertEquals(20, store.all().size)
        assertNull(store.all().firstOrNull { it.id == "t1" })
        assertEquals("t25", store.all().last().id)

        val reloaded = NowQueueStore(file)
        assertEquals(store.all().map { it.id }, reloaded.all().map { it.id })
    }
}
