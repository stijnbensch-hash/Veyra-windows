package com.veyra.windows.data.personal

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NowRegionalTest {
    @Test
    fun choosesOwnRegionOverTheDeviceAndFallsBack() {
        assertTrue("NL" in NowRegion.choices)
        assertTrue("BE" in NowRegion.choices)
        assertEquals("BE", NowRegion.country(override = "be", systemRegion = "NL"))
        assertEquals("NL", NowRegion.country(override = null, systemRegion = "nl"))
        assertEquals("FR", NowRegion.country(override = "XX", systemRegion = "FR"))
        assertNull(NowRegion.country(override = null, systemRegion = null))
        assertNull(NowRegion.country(override = null, systemRegion = "NLD"))
        assertNull(NowRegion.country(override = null, systemRegion = "12"))
    }

    @Test
    fun selectDropsSeenAndLowQualityTitles() {
        val picked = NowRegionalRule.select(
            listOf(
                NowRegionalRule.Entry("a", 8.0, seen = false),
                NowRegionalRule.Entry("b", 5.9, seen = false),
                NowRegionalRule.Entry("c", 9.0, seen = true),
                NowRegionalRule.Entry("d", 6.0, seen = false),
            ),
        )
        assertEquals(listOf("a", "d"), picked)
    }

    @Test
    fun weavePutsRegionalTitlesOnEveryThirdSlotAndCapsTheirShare() {
        val general = (0 until 12).map { "g$it" }
        val regional = (0 until 6).map { "r$it" }
        val woven = NowRegionalRule.weave(general, regional, limit = 10)
        // 35% van 10 = 3,5 → 4 regionale plekken; in 10 kaarten valt plek 1, 4 en 7 om de beurt regionaal,
        // de vierde regionale past niet meer binnen de limiet.
        assertEquals(10, woven.size)
        assertEquals(listOf("g0", "r0", "g1", "g2", "r1", "g3", "g4", "r2", "g5", "g6"), woven)
    }

    @Test
    fun weaveCountsATitleInBothListsOnceAtItsRegionalPlace() {
        val woven = NowRegionalRule.weave(
            general = listOf("a", "b", "share", "c", "d"),
            regional = listOf("share", "r2"),
            limit = 6,
        )
        assertEquals(1, woven.count { it == "share" })
        assertEquals("share", woven[1])
        assertEquals(listOf("a", "share", "b", "c", "r2", "d"), woven)
    }

    @Test
    fun weaveIsEmptyWithoutLimitAndFillsWithRegionalWhenGeneralRunsOut() {
        assertEquals(emptyList(), NowRegionalRule.weave(listOf("a"), listOf("r"), 0))
        assertEquals(listOf("a", "r0", "r1"), NowRegionalRule.weave(listOf("a"), listOf("r0", "r1"), 3))
    }

    @Test
    fun isNewUsesThe180DayWindowIncludingAnnouncedTitles() {
        val today = LocalDate.of(2026, 12, 29)
        assertTrue(NowRegionalRule.isNew("2026-12-29", today))
        assertTrue(NowRegionalRule.isNew("2026-07-02", today))
        assertFalse(NowRegionalRule.isNew("2026-07-01", today))
        assertTrue(NowRegionalRule.isNew("2027-01-15", today))
        assertFalse(NowRegionalRule.isNew(null, today))
        assertFalse(NowRegionalRule.isNew("geen datum", today))
    }
}
