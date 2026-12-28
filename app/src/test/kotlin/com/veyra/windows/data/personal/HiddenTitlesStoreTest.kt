package com.veyra.windows.data.personal

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HiddenTitlesStoreTest {
    @Test
    fun keyMatchesKronixShape() {
        assertEquals("tmdb:movie:603", HiddenTitlesStore.key(603, isMovie = true))
        assertEquals("tmdb:tv:1399", HiddenTitlesStore.key(1399, isMovie = false))
        assertNull(HiddenTitlesStore.key(null, isMovie = true))
        assertNull(HiddenTitlesStore.key(0, isMovie = false))
    }

    @Test
    fun hideAndUnhideRoundTrip() {
        val file = Files.createTempFile("hidden-titles", ".json")
        Files.delete(file)
        val store = HiddenTitlesStore(file)
        assertFalse(store.isHidden(603, isMovie = true))

        store.hide("tmdb:movie:603", "The Matrix")
        assertTrue(store.isHidden(603, isMovie = true))
        assertFalse(store.isHidden(603, isMovie = false))
        assertEquals(listOf(HiddenTitle("tmdb:movie:603", "The Matrix")), store.hiddenTitles())

        store.unhide("tmdb:movie:603")
        assertFalse(store.isHidden(603, isMovie = true))
        assertTrue(store.hiddenTitles().isEmpty())
    }
}
