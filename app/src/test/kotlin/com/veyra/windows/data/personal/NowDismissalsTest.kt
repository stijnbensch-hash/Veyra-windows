package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NowDismissalsTest {
    private fun item(id: Int, kind: MediaKind = MediaKind.Movie, title: String = "Titel") = CatalogItem(
        id = id,
        kind = kind,
        title = title,
        overview = "",
        posterPath = null,
        backdropPath = null,
        year = null,
        rating = null,
    )

    @Test
    fun idUsesTheTmdbContentKeyOrTheTitleKey() {
        assertEquals("tmdb:movie:603", NowDismissals.id(item(603)))
        assertEquals("tmdb:tv:1399", NowDismissals.id(item(1399, MediaKind.Series)))
        assertEquals("title-mijn film", NowDismissals.id(item(0, title = "Mijn film")))
    }

    @Test
    fun ribbonKeysFollowApplesContinueAndUpcomingPrefixes() {
        assertEquals("ribbon-continue-tmdb:movie:603", NowDismissals.continueId("tmdb:movie:603"))
        assertEquals("ribbon-upcoming-tmdb:tv:1399", NowDismissals.upcomingId("tmdb:tv:1399"))
    }

    @Test
    fun dismissKeepsTheTitleAwayAndReplacesAnEarlierSnooze() {
        val (dismissed, snoozed) = NowDismissals.dismiss(
            emptyList(),
            mapOf("tmdb:movie:603" to 2_000L),
            "tmdb:movie:603",
        )
        assertEquals(listOf("tmdb:movie:603"), dismissed)
        assertTrue(snoozed.isEmpty())
        assertTrue(NowDismissals.isHidden(dismissed, snoozed, "tmdb:movie:603", now = 500L))
        // Nog een keer weg tikken maakt geen dubbel.
        val again = NowDismissals.dismiss(dismissed, snoozed, "tmdb:movie:603")
        assertEquals(listOf("tmdb:movie:603"), again.first)
    }

    @Test
    fun snoozeForTodayComesBackAtTheStartOfTomorrow() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 12, 29, 22, 15, 0, 0, zone).toInstant().toEpochMilli()
        val tomorrow = ZonedDateTime.of(2026, 12, 30, 0, 0, 0, 0, zone).toInstant().toEpochMilli()
        val snoozed = NowDismissals.snoozeForToday(emptyMap(), "tmdb:tv:1399", now, zone)
        assertEquals(tomorrow, snoozed["tmdb:tv:1399"])
        assertTrue(NowDismissals.isHidden(emptyList(), snoozed, "tmdb:tv:1399", now))
        assertFalse(NowDismissals.isHidden(emptyList(), snoozed, "tmdb:tv:1399", tomorrow))
    }

    @Test
    fun restoreBringsTheTitleBackFromDismissedAndSnoozed() {
        val (dismissed, snoozed) = NowDismissals.restore(
            listOf("tmdb:movie:603", "tmdb:tv:1399"),
            mapOf("tmdb:movie:603" to 9_000L, "tmdb:tv:1399" to 9_000L),
            "tmdb:movie:603",
        )
        assertEquals(listOf("tmdb:tv:1399"), dismissed)
        assertEquals(mapOf("tmdb:tv:1399" to 9_000L), snoozed)
        assertFalse(NowDismissals.isHidden(dismissed, snoozed, "tmdb:movie:603", now = 500L))
        // Een titel die niet weg was, blijft ongewijzigd.
        val same = NowDismissals.restore(dismissed, snoozed, "tmdb:movie:1")
        assertEquals(dismissed, same.first)
        assertEquals(snoozed, same.second)
    }

    @Test
    fun snoozeCountsOneCalendarDayAcrossTheDstShift() {
        val zone = ZoneId.of("Europe/Amsterdam")
        val beforeShift = ZonedDateTime.of(2026, 3, 28, 23, 30, 0, 0, zone)
        val afterShift = ZonedDateTime.of(2026, 3, 29, 23, 30, 0, 0, zone)
        val expectedBefore = ZonedDateTime.of(2026, 3, 29, 0, 0, 0, 0, zone).toInstant().toEpochMilli()
        val expectedAfter = ZonedDateTime.of(2026, 3, 30, 0, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(
            expectedBefore,
            NowDismissals.snoozeForToday(emptyMap(), "a", beforeShift.toInstant().toEpochMilli(), zone)["a"],
        )
        assertEquals(
            expectedAfter,
            NowDismissals.snoozeForToday(emptyMap(), "a", afterShift.toInstant().toEpochMilli(), zone)["a"],
        )
    }

    @Test
    fun activeCountSkipsExpiredSnoozesAndDuplicates() {
        val dismissed = listOf("a", "b", "a")
        val snoozed = mapOf("c" to 3_000L, "d" to 500L, "a" to 9_000L)
        assertEquals(3, NowDismissals.activeCount(dismissed, snoozed, now = 1_000L))
        assertEquals(mapOf("c" to 3_000L, "a" to 9_000L), NowDismissals.prune(snoozed, now = 1_000L))
    }

    @Test
    fun visibleDropsDismissedAndSnoozedTitlesUntilTheSnoozeEnds() {
        val items = listOf(item(1), item(2), item(3))
        val dismissed = listOf("tmdb:movie:1")
        val snoozed = mapOf("tmdb:movie:2" to 2_000L)
        val shown = NowDismissals.visible(items, dismissed, snoozed, { NowDismissals.id(it) }, now = 1_000L)
        assertEquals(listOf(3), shown.map { it.id })
        val later = NowDismissals.visible(items, dismissed, snoozed, { NowDismissals.id(it) }, now = 2_000L)
        assertEquals(listOf(2, 3), later.map { it.id })
    }
}
