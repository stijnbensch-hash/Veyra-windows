package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExposureTest {
    @Test
    fun eenAvondTeltEenKeer() {
        val start = 1_800_000_000_000L
        var state = ExposureState()
        for (minute in 0 until 10) {
            state = state.recording(listOf("tmdb:movie:1"), start + minute * 600_000L)
        }
        assertEquals(1, state.entries["tmdb:movie:1"]?.shown)
        state = state.recording(listOf("tmdb:movie:1"), start + 24 * 3_600_000L)
        assertEquals(2, state.entries["tmdb:movie:1"]?.shown)
    }

    @Test
    fun nieuweTitelBlijftInEenVolBestand() {
        val start = 1_800_000_000_000L
        val entries = (0 until ExposureState.MAX_ENTRIES).associate { index ->
            "tmdb:movie:$index" to ExposureEntry(shown = 9, opened = 0, lastShown = start + index)
        }
        val state = ExposureState(entries).recording(listOf("tmdb:tv:1"), start + 9_000L)
        assertEquals(ExposureState.MAX_ENTRIES, state.entries.size)
        assertNotNull(state.entries["tmdb:tv:1"])
        assertNull(state.entries["tmdb:movie:0"])
    }

    @Test
    fun deKortingZaktEnVervaltEnVerdwijntNaKijken() {
        val start = 1_800_000_000_000L
        var state = ExposureState()
        repeat(4) { round ->
            state = state.recording(listOf("tmdb:movie:1"), start + round * 24 * 3_600_000L)
        }
        val penalty = state.penalty("tmdb:movie:1", start + 4 * 24 * 3_600_000L)
        assertTrue(penalty > 0.0 && penalty <= ExposureState.MAXIMUM_PENALTY)
        assertTrue("tmdb:movie:1" in state.stale(start + 4 * 24 * 3_600_000L))
        val later = state.penalty("tmdb:movie:1", start + 60 * 24 * 3_600_000L)
        assertTrue(later < penalty)
        assertNull(state.settling(listOf("tmdb:movie:1")).entries["tmdb:movie:1"])
    }

    @Test
    fun vaakGetoondZaktBinnenDezelfdeFitbonus() {
        fun item(id: Int, runtime: Int) = CatalogItem(
            id = id,
            kind = MediaKind.Movie,
            title = "Titel $id",
            overview = "",
            posterPath = null,
            backdropPath = null,
            year = "2024",
            rating = 7.5,
            runtimeMinutes = runtime,
        )
        val now = LocalDateTime.of(2026, 12, 29, 20, 0)
        val items = listOf(item(1, 90), item(2, 120), item(3, 60))
        val ordered = ViewingWindow.orderByFit(items, now, bedtimeMinutes = 0) { candidate ->
            if (candidate.id == 1) 0.72 else 0.0
        }
        assertEquals(listOf(2, 3, 1), ordered.map { it.id })
    }
}
