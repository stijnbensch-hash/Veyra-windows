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

    @Test
    fun localChangesAreReportedAndKronixReplacesTheList() {
        val file = Files.createTempFile("hidden-titles", ".json")
        Files.delete(file)
        val store = HiddenTitlesStore(file)
        val changes = ArrayList<Triple<String, String?, Boolean>>()
        store.onLocalChange = { key, title, hidden -> changes += Triple(key, title, hidden) }

        store.hide("tmdb:movie:603", "The Matrix")
        store.unhide("tmdb:movie:603")
        assertEquals(
            listOf(
                Triple("tmdb:movie:603", "The Matrix", true),
                Triple("tmdb:movie:603", null, false),
            ),
            changes,
        )

        // Een ronde van Kronix meldt niets terug en laat de namen van niet-verborgen titels weg.
        store.hide("tmdb:movie:603", "The Matrix")
        changes.clear()
        store.replaceFromKronix(setOf("tmdb:tv:1399"))
        assertTrue(changes.isEmpty())
        assertFalse(store.isHidden(603, isMovie = true))
        assertTrue(store.isHidden(1399, isMovie = false))
        assertEquals(listOf("tmdb:tv:1399"), store.hiddenTitles().map { it.key })
    }

    @Test
    fun unsentHiddenTitlesSurviveAKronixRound() {
        val file = Files.createTempFile("hidden-titles", ".json")
        Files.delete(file)
        val store = HiddenTitlesStore(file)
        store.hide("tmdb:movie:603", "The Matrix")
        store.markUnsent("tmdb:movie:603")

        // Kronix kent de titel niet (geen koppeling bij het verbergen): hij blijft verborgen en bij naam.
        store.replaceFromKronix(setOf("tmdb:tv:1399"))
        assertTrue(store.isHidden(603, isMovie = true))
        assertTrue(store.isHidden(1399, isMovie = false))
        assertEquals(
            listOf(HiddenTitle("tmdb:movie:603", "The Matrix"), HiddenTitle("tmdb:tv:1399", "tmdb:tv:1399")),
            store.hiddenTitles(),
        )

        // Zodra Kronix hem heeft, valt hij niet weg bij de volgende ronde.
        store.clearUnsent("tmdb:movie:603")
        store.replaceFromKronix(setOf("tmdb:movie:603", "tmdb:tv:1399"))
        assertTrue(store.isHidden(603, isMovie = true))

        // Zonder Kronix-bevestiging verdwijnt hij wel bij de volgende ronde.
        store.hide("tmdb:tv:1399", "Dark")
        store.markUnsent("tmdb:tv:1399")
        store.unhide("tmdb:tv:1399")
        store.replaceFromKronix(setOf("tmdb:movie:603"))
        assertFalse(store.isHidden(1399, isMovie = false))
        assertTrue(store.load().unsent.isEmpty())
    }
}
