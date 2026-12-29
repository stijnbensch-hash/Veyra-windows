package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ViewingWindowTest {
    private fun item(id: Int, runtime: Int?) = CatalogItem(
        id = id,
        kind = MediaKind.Movie,
        title = "Titel $id",
        overview = "",
        posterPath = null,
        backdropPath = null,
        year = "2026",
        rating = null,
        runtimeMinutes = runtime,
    )

    @Test
    fun endMinuteTreatsAutomaticAndOffAsNoLimit() {
        assertNull(ViewingWindow.endMinute(null))
        assertNull(ViewingWindow.endMinute(0))
        assertEquals(1380, ViewingWindow.endMinute(1380))
    }

    @Test
    fun remainingMinutesWorksAroundMidnight() {
        assertEquals(90, ViewingWindow.remainingMinutes(endMinute = 1440, nowMinutes = 23 * 60))
        assertEquals(60, ViewingWindow.remainingMinutes(endMinute = 1500, nowMinutes = 30))
        assertNull(ViewingWindow.remainingMinutes(endMinute = 1440, nowMinutes = 30))
        // Midden op de dag zegt het avondeinde niets over je kijktijd.
        assertNull(ViewingWindow.remainingMinutes(endMinute = 1440, nowMinutes = 10 * 60))
    }

    @Test
    fun availableMinutesCapsTheEstimateAndKeepsAFloor() {
        assertEquals(60, ViewingWindow.availableMinutes(base = 60, endMinute = 1440, nowMinutes = 23 * 60))
        assertEquals(90, ViewingWindow.availableMinutes(base = 150, endMinute = 1440, nowMinutes = 23 * 60))
        assertEquals(150, ViewingWindow.availableMinutes(base = 150, endMinute = 1440, nowMinutes = 10 * 60))
        assertEquals(20, ViewingWindow.availableMinutes(base = 10, endMinute = 1440, nowMinutes = 23 * 60 + 55))
        assertEquals(150, ViewingWindow.availableMinutes(base = 150, endMinute = null, nowMinutes = 23 * 60))
    }

    @Test
    fun defaultEstimateFollowsTheHourAndTheWeekend() {
        assertEquals(30, ViewingWindow.defaultAvailableMinutes(2 * 60, weekend = false))
        assertEquals(40, ViewingWindow.defaultAvailableMinutes(7 * 60, weekend = false))
        assertEquals(60, ViewingWindow.defaultAvailableMinutes(10 * 60, weekend = false))
        assertEquals(150, ViewingWindow.defaultAvailableMinutes(10 * 60, weekend = true))
        assertEquals(150, ViewingWindow.defaultAvailableMinutes(20 * 60, weekend = false))
        assertEquals(180, ViewingWindow.defaultAvailableMinutes(20 * 60, weekend = true))
        assertEquals(30, ViewingWindow.defaultAvailableMinutes(22 * 60 + 30, weekend = false))
    }

    @Test
    fun availableNowUsesTheManualBedtimeAsACap() {
        val evening = LocalDateTime.of(2026, 12, 29, 21, 0)
        assertEquals(120, ViewingWindow.availableNow(evening, bedtimeMinutes = null))
        assertEquals(120, ViewingWindow.availableNow(evening, bedtimeMinutes = 0))
        assertEquals(90, ViewingWindow.availableNow(evening, bedtimeMinutes = 1320))
        assertEquals(120, ViewingWindow.availableNow(evening, bedtimeMinutes = 1380))
    }

    @Test
    fun fitBoostMatchesApplesStepsAndIgnoresUnknownRuntime() {
        assertEquals(8.0, ViewingWindow.fitBoost(45, availableMinutes = 60))
        assertEquals(0.0, ViewingWindow.fitBoost(75, availableMinutes = 60))
        assertEquals(-12.0, ViewingWindow.fitBoost(90, availableMinutes = 60))
        assertEquals(0.0, ViewingWindow.fitBoost(null, availableMinutes = 60))
        assertEquals(0.0, ViewingWindow.fitBoost(0, availableMinutes = 60))
    }

    @Test
    fun orderByFitPutsWhatFitsFirstAndKeepsTheRestStable() {
        val items = listOf(item(1, 120), item(2, 30), item(3, null), item(4, 70))
        val ordered = ViewingWindow.orderByFit(
            items,
            LocalDateTime.of(2026, 12, 29, 22, 30),
            bedtimeMinutes = 1380,
        )
        assertEquals(listOf(2, 3, 1, 4), ordered.map { it.id })
    }
}
