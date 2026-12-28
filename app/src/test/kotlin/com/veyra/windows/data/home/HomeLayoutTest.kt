package com.veyra.windows.data.home

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeLayoutTest {
    @Test
    fun standardShowsEveryRowInAppleOrder() {
        val layout = HomeLayout.standard
        assertEquals(HomeRow.entries, layout.orderedRows)
        assertTrue(HomeRow.entries.all { layout.isVisible(it) })
        assertEquals("alles", layout.preset)
    }

    @Test
    fun hidingARowLeavesItOutAndTurningItBackOnRestoresIt() {
        val layout = HomeLayout.standard.setVisible(HomeRow.Streaming, false)
        assertFalse(layout.isVisible(HomeRow.Streaming))
        assertEquals(HomeRow.entries.size - 1, layout.orderedRows.count { layout.isVisible(it) })
        val back = layout.setVisible(HomeRow.Streaming, true)
        assertTrue(back.isVisible(HomeRow.Streaming))
        assertEquals(HomeLayout.defaultOrder, back.orderedKeys)
    }

    @Test
    fun moveSwapsWithTheNeighbourAndClearsThePreset() {
        val preset = HomePresets.all.first { it.id == "aanbevolen" }.layout
        assertEquals("voorJou", preset.orderedKeys.first())
        val moved = preset.move(HomeRow.Streaming, -1)
        assertNull(moved.preset)
        assertEquals(
            listOf("voorJou", "meerzoals", "streaming", "volgende", "vandaag"),
            moved.orderedKeys.take(5),
        )
        val first = preset.move(HomeRow.Recommended, -1)
        assertEquals(preset.orderedKeys, first.orderedKeys)
    }

    @Test
    fun unknownKeysFallAwayAndNewRowsComeAtTheirDefaultPlace() {
        val normalized = HomeLayout.normalized(listOf("onbekend", "streaming", "vandaag"))
        assertFalse(normalized.contains("onbekend"))
        assertEquals(HomeRow.entries.size, normalized.size)
        // Nieuwe rijen komen op hun standaardplek, direct na de dichtstbijzijnde voorganger die er
        // al staat (Apple's `insertionIndex`): Verder kijken vóór de gekozen rijen, de rijen na
        // Streaming schuiven daarlangs en de rest volgt na Binnenkort.
        assertEquals(
            listOf(
                "volgende", "podcasts", "podcastsNieuw", "streaming", "nieuwOpZenders", "nieuwAfgelopen", "jeVolgt", "collecties",
                "continueCollecties", "gedeeld", "vrienden", "kijklijst", "trending", "shelves", "muziekvideos",
                "releasesFilms", "releasesSeries", "vandaag",
                "live", "queue", "voorJou", "meerzoals", "smaak", "sport", "iptvFilms", "iptvSeries",
            ),
            normalized,
        )
    }

    @Test
    fun presetsKeepEveryRowOnAndStartWithTheChosenOrder() {
        for (preset in HomePresets.all) {
            assertTrue(HomeRow.entries.all { preset.layout.isVisible(it) })
            assertEquals(HomeRow.entries.size, preset.layout.orderedRows.size)
            assertEquals(preset.id, preset.layout.preset)
        }
    }

    @Test
    fun eachShelfGetsItsOwnEntryUnderShelvesAndKeepsItsPlace() {
        val first = HomeLayout.shelfEntry(12)
        val second = HomeLayout.shelfEntry(34)
        val adopted = HomeLayout.standard.adoptShelves(listOf(first, second))
        assertEquals("alles", adopted.preset)
        val keys = adopted.orderedKeys
        assertEquals(first, keys[keys.indexOf(HomeRow.Shelves.key) + 1])
        assertEquals(second, keys[keys.indexOf(HomeRow.Shelves.key) + 2])
        val moved = adopted.moveEntry(first, -1, listOf(first, second))
        assertEquals(HomeRow.Shelves.key, moved.orderedKeys[moved.orderedKeys.indexOf(first) + 1])
        assertNull(moved.preset)
        // Een plank zonder eigen plek staat direct onder "Eigen planken" in `visibleSections`.
        val sections = HomeLayout.standard.visibleSections(listOf(first, second))
        val shelfSections = sections.filterIsInstance<HomeSectionEntry.Shelf>().map { it.key }
        assertEquals(listOf(first, second), shelfSections)
        val shelvesIndex = sections.indexOfFirst { it is HomeSectionEntry.Row && it.row == HomeRow.Shelves }
        assertEquals(-1, shelvesIndex)
        val idx = sections.indexOfFirst { it is HomeSectionEntry.Row && it.row == HomeRow.MusicVideos }
        assertEquals(second, (sections[idx - 1] as HomeSectionEntry.Shelf).key)
    }

    @Test
    fun hidingShelfOrShelvesBlockRemovesTheShelfRow() {
        val key = HomeLayout.shelfEntry(7)
        val adopted = HomeLayout.standard.adoptShelves(listOf(key))
        assertTrue(adopted.isShelfVisible(key))
        assertFalse(adopted.setShelfVisible(key, false).isShelfVisible(key))
        assertTrue(adopted.setShelfVisible(key, false).visibleSections(listOf(key)).none { it is HomeSectionEntry.Shelf })
        val blockOff = adopted.setVisible(HomeRow.Shelves, false)
        assertFalse(blockOff.isShelfVisible(key))
        assertTrue(blockOff.visibleSections(listOf(key)).none { it is HomeSectionEntry.Shelf })
    }

    @Test
    fun shelvesThatNoLongerExistArePruned() {
        val keep = HomeLayout.shelfEntry(1)
        val gone = HomeLayout.shelfEntry(2)
        val layout = HomeLayout.standard
            .adoptShelves(listOf(keep, gone))
            .setShelfVisible(gone, false)
            .pruneShelves(listOf(keep))
        assertTrue(keep in layout.orderedKeys)
        assertFalse(gone in layout.orderedKeys)
        assertFalse(gone in layout.hidden)
    }

    @Test
    fun storeRoundTrips() {
        val file = Files.createTempFile("home-layout", ".json")
        Files.delete(file)
        val store = HomeLayoutStore(file)
        assertEquals(HomeLayout.standard, store.load())
        val saved = HomeLayout.standard
            .setVisible(HomeRow.Friends, false)
            .move(HomeRow.Collections, -1)
        store.save(saved)
        assertEquals(saved, store.load())
    }
}
