package com.veyra.windows.data.home

import java.nio.file.Files
import java.time.ZoneId
import java.time.ZonedDateTime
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
        assertEquals("smaak", preset.orderedKeys.first())
        val moved = preset.move(HomeRow.Streaming, -1)
        assertNull(moved.preset)
        assertEquals(
            listOf("smaak", "voorJou", "trending", "streaming", "volgende"),
            moved.orderedKeys.take(5),
        )
        val first = preset.move(HomeRow.Taste, -1)
        assertEquals(preset.orderedKeys, first.orderedKeys)
    }

    @Test
    fun defaultOrderFollowsApplesNowPageHomeOrder() {
        // Apple's Now-pagina op de Mac en Apple TV (`VeyraNowScreen.homeBlocks`): eerst Verder
        // kijken en Binnenkort, dan de gids, mijn rij, de tijdvakgroepen (JOUW TEAMS, NU, LATER
        // VANDAAG, ZOJUIST), de aanbevelingen, en daarna de rest.
        val nowPageOrder = listOf(
            "volgende", "vandaag", "live", "queue", "jouwTeams", "nu", "laterVandaag", "zojuist",
            "voorJou", "meerzoals", "streaming", "nieuwOpZenders", "nieuwAfgelopen", "collecties",
            "gedeeld", "shelves",
        )
        assertEquals(nowPageOrder, HomeLayout.defaultOrder.filter { it in nowPageOrder })
        assertEquals(nowPageOrder.take(16), HomeLayout.defaultOrder.take(16))
    }

    @Test
    fun aSavedLegacyDefaultLayoutMovesToTheNewDefaultOrder() {
        val legacy = HomeLayout(order = HomeLayout.legacyDefaultOrder)
        assertEquals(HomeLayout.defaultOrder, legacy.orderedKeys)
        // Ook de indeling van W1330 (BentoTile, de oude iPhone-Home) schuift naar Apple's Now-pagina.
        val bento = HomeLayout(order = HomeLayout.bentoTileDefaultOrder)
        assertEquals(HomeLayout.defaultOrder, bento.orderedKeys)
        // Een indeling die de gebruiker zelf verzette, blijft zoals hij hem achterliet.
        val own = listOf("trending", "streaming") + HomeLayout.defaultOrder.filter { it != "trending" && it != "streaming" }
        assertEquals(own, HomeLayout(order = own).orderedKeys)
    }

    @Test
    fun unknownKeysFallAwayAndNewRowsComeAtTheirDefaultPlace() {
        val normalized = HomeLayout.normalized(listOf("onbekend", "volgende", "vandaag"))
        assertFalse(normalized.contains("onbekend"))
        assertEquals(HomeRow.entries.size, normalized.size)
        // Nieuwe rijen komen op hun standaardplek, direct na de dichtstbijzijnde voorganger die er
        // al staat (Apple's `insertionIndex`); met verder kijken en binnenkort vooraan is dat
        // precies de standaardvolgorde.
        assertEquals(HomeLayout.defaultOrder, normalized)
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
        // De planken staan direct onder "Eigen planken" in de volgorde, op de plek van dat blok.
        val idx = sections.indexOfFirst { it is HomeSectionEntry.Shelf }
        assertEquals(HomeLayout.defaultOrder.indexOf(HomeRow.Shelves.key), idx)
        assertEquals(first, (sections[idx] as HomeSectionEntry.Shelf).key)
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
    fun showAllRestoresHiddenRowsForTheRowEditor() {
        val hidden = HomeLayout.standard
            .setVisible(HomeRow.Streaming, false)
            .setVisible(HomeRow.Friends, false)
        assertTrue(hidden.hidden.isNotEmpty())
        val restored = hidden.showAll()
        assertTrue(restored.hidden.isEmpty())
        assertTrue(HomeRow.entries.all { restored.isVisible(it) })
        // De volgorde die de gebruiker koos blijft staan; alleen de verborgen rijen komen terug.
        val moved = hidden.move(HomeRow.Collections, -1).showAll()
        assertEquals(hidden.move(HomeRow.Collections, -1).orderedKeys, moved.orderedKeys)
        // Zonder verborgen rijen verandert er niets.
        assertEquals(HomeLayout.standard, HomeLayout.standard.showAll())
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
            .setSchedule(HomeRow.Streaming.key, RowSchedule(dayparts = listOf("avond"), weekdays = listOf(3, 4)))
        store.save(saved)
        assertEquals(saved, store.load())
    }

    @Test
    fun aSavedLayoutWithoutSchedulesStillLoads() {
        val file = Files.createTempFile("home-layout-old", ".json")
        Files.writeString(file, """{"order":["volgende","vandaag"],"hidden":[],"preset":"alles"}""")
        val loaded = HomeLayoutStore(file).load()
        assertTrue(loaded.schedules.isEmpty())
        assertEquals(HomeLayout.defaultOrder, loaded.orderedKeys)
    }

    @Test
    fun rowScheduleLimitsDaypartAndWeekday() {
        val evening = RowSchedule(dayparts = listOf("avond"))
        val tuesdayEvening = ZonedDateTime.of(2026, 3, 3, 20, 0, 0, 0, ZoneId.of("Europe/Amsterdam"))
        val tuesdayMorning = tuesdayEvening.withHour(9)
        assertTrue(evening.allows(tuesdayEvening))
        assertFalse(evening.allows(tuesdayMorning))
        // Apple: zondag = 1, maandag = 2, dinsdag = 3.
        val tuesdaysAndSaturdays = RowSchedule(weekdays = listOf(3, 7))
        assertTrue(tuesdaysAndSaturdays.allows(tuesdayMorning))
        assertFalse(tuesdaysAndSaturdays.allows(tuesdayEvening.plusDays(2))) // donderdag
        assertTrue(RowSchedule().allows(tuesdayMorning))
        assertFalse(RowSchedule().isActive)
    }

    @Test
    fun scheduledRowDisappearsFromHomeOutsideItsWindow() {
        val evening = HomeLayout.standard.setSchedule(
            HomeRow.Streaming.key,
            RowSchedule(dayparts = listOf("avond")),
        )
        val at20 = ZonedDateTime.of(2026, 3, 3, 20, 0, 0, 0, ZoneId.of("Europe/Amsterdam"))
        val at9 = at20.withHour(9)
        assertTrue(evening.visibleSections(emptyList(), at20).any { it is HomeSectionEntry.Row && it.row == HomeRow.Streaming })
        assertFalse(evening.visibleSections(emptyList(), at9).any { it is HomeSectionEntry.Row && it.row == HomeRow.Streaming })
        // Een verborgen rij blijft weg, ook in het gekozen tijdvak; "Altijd tonen" haalt de planning weg.
        val hiddenEvening = evening.setVisible(HomeRow.Streaming, false)
        assertFalse(hiddenEvening.isAvailable(HomeRow.Streaming, at20))
        assertTrue(evening.setSchedule(HomeRow.Streaming.key, RowSchedule()).schedules.isEmpty())
    }

    @Test
    fun eigenPlankHeeftDezelfdePlanningEnVerbergknop() {
        val shelfKey = HomeLayout.shelfEntry(7)
        val evening = HomeLayout.standard.setSchedule(
            shelfKey, RowSchedule(dayparts = listOf("avond")),
        )
        val at20 = ZonedDateTime.of(2026, 3, 3, 20, 0, 0, 0, ZoneId.of("Europe/Amsterdam"))
        val at9 = at20.withHour(9)
        // De plank houdt zijn eigen plek in de volgorde, ook zonder dat "Eigen planken" aan staat.
        val entries20 = evening.visibleSections(listOf(shelfKey), at20)
        assertTrue(entries20.any { it is HomeSectionEntry.Shelf && it.key == shelfKey })
        assertFalse(evening.visibleSections(listOf(shelfKey), at9).any { it is HomeSectionEntry.Shelf && it.key == shelfKey })
        assertTrue(evening.isShelfAvailable(shelfKey, at20))
        assertFalse(evening.isShelfAvailable(shelfKey, at9))
        val hidden = evening.setVisibleKey(shelfKey, false)
        assertFalse(hidden.isVisibleKey(shelfKey))
        assertFalse(hidden.visibleSections(listOf(shelfKey), at20).any { it is HomeSectionEntry.Shelf && it.key == shelfKey })
        assertTrue(hidden.setVisibleKey(shelfKey, true).isVisibleKey(shelfKey))
    }
}
