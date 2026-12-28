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
                "volgende", "streaming", "nieuwOpZenders", "nieuwAfgelopen", "collecties",
                "gedeeld", "vrienden", "shelves", "muziekvideos", "vandaag", "live", "queue",
                "voorJou", "meerzoals",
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
