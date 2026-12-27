package com.veyra.windows.data.personal

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReplayTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private fun event(
        id: String,
        contentId: String,
        title: String,
        kind: String,
        at: ZonedDateTime,
        position: Double = 0.0,
        completed: Boolean = false,
        seriesTitle: String? = null,
    ) = WatchEvent(
        id = id,
        contentId = contentId,
        title = title,
        kind = kind,
        seriesTitle = seriesTitle,
        startedAt = at.toInstant().toEpochMilli(),
        positionSeconds = position,
        completed = completed,
    )

    private fun at(date: LocalDate, hour: Int = 20, minute: Int = 0): ZonedDateTime =
        date.atTime(hour, minute).atZone(zone)

    @Test
    fun titleKeyCollapsesEpisodesToTheSeries() {
        assertEquals("tmdb:tv:1399", Replay.titleKey("tmdb:tv:1399:s2e5"))
        assertEquals("tmdb:tv:1399", Replay.titleKey("tmdb:tv:1399"))
        assertEquals("tmdb:movie:603", Replay.titleKey("tmdb:movie:603"))
        assertEquals("live:zender", Replay.titleKey("live:zender"))
    }

    @Test
    fun yearsComeFromObservedEventsOnlyNewestFirst() {
        val events = listOf(
            event("a", "tmdb:movie:1", "Film", "movie", at(LocalDate.of(2025, 12, 31)), position = 60.0, completed = true),
            event("b", "tmdb:movie:2", "Film", "movie", at(LocalDate.of(2026, 3, 2)), position = 60.0, completed = true),
            event("c", "tmdb:movie:3", "Film", "movie", at(LocalDate.of(2026, 4, 2)), position = 0.0, completed = false),
            event("d", "tmdb:movie:4", "Film", "movie", at(LocalDate.of(2026, 5, 2)), position = 30.0, completed = false),
        )
        assertEquals(listOf(2026, 2025), Replay.years(events, zone))
        assertTrue(Replay.years(emptyList(), zone).isEmpty())
    }

    @Test
    fun summaryCountsTimeTitlesDaysStreakWeekdayAndMonths() {
        val monday = LocalDate.of(2026, 3, 2)
        val tuesday = monday.plusDays(1)
        val wednesday = monday.plusDays(2)
        val friday = monday.plusDays(4)
        val events = listOf(
            event("a1", "tmdb:movie:1", "Film Een", "movie", at(monday), position = 3600.0, completed = true),
            event("a2", "tmdb:movie:1", "Film Een", "movie", at(tuesday), position = 1800.0, completed = true),
            event("e1", "tmdb:tv:10:s1e1", "Afl 1", "episode", at(wednesday, 21), position = 1800.0, completed = true, seriesTitle = "Serie Tien"),
            event("e2", "tmdb:tv:10:s1e2", "Afl 2", "episode", at(friday, 21), position = 1800.0, completed = true, seriesTitle = "Serie Tien"),
            event("e3", "tmdb:tv:11:s1e1", "Afl 1", "episode", at(friday, 12), position = 0.0, completed = true, seriesTitle = "Serie Elf"),
            event("old", "tmdb:movie:2", "Vorig jaar", "movie", at(LocalDate.of(2025, 12, 31)), position = 7200.0, completed = true),
            event("skip", "tmdb:movie:3", "Niets", "movie", at(friday, 9)),
        )
        val summary = Replay.summary(events, 2026, zone)
        assertEquals(9000.0, summary.seconds)
        assertEquals(3, summary.hours)
        assertEquals(1, summary.movies)
        assertEquals(3, summary.episodes)
        assertEquals(listOf(ReplayShow("tmdb:tv:10", "Serie Tien", 2), ReplayShow("tmdb:tv:11", "Serie Elf", 1)), summary.topShows)
        assertEquals(DayOfWeek.MONDAY, summary.busiestWeekday)
        assertEquals(monday, summary.longestDay)
        assertEquals(3600.0, summary.longestDaySeconds)
        assertEquals(4, summary.watchedDays)
        assertEquals(3, summary.longestStreak)
        assertEquals(mapOf(3 to 9000.0), summary.months)
        assertTrue(!summary.isEmpty)

        val other = Replay.summary(events, 2025, zone)
        assertEquals(7200.0, other.seconds)
        assertEquals(1, other.movies)
        assertEquals(0, other.episodes)
        assertEquals(2, other.hours)
    }

    @Test
    fun emptyYearIsEmpty() {
        val summary = Replay.summary(emptyList(), 2026, zone)
        assertTrue(summary.isEmpty)
        assertNull(summary.busiestWeekday)
        assertNull(summary.longestDay)
        assertEquals(0, summary.hours)
        assertEquals(emptyList<ReplayShow>(), summary.topShows)
    }

    @Test
    fun topShowsAreCappedAtFiveAndTieOnTitle() {
        val day = LocalDate.of(2026, 6, 1)
        val events = (1..6).map { show ->
            event(
                id = "s$show",
                contentId = "tmdb:tv:${100 + show}:s1e1",
                title = "Afl",
                kind = "episode",
                at = at(day, 10 + show),
                position = 60.0,
                completed = true,
                seriesTitle = "Serie ${'A' + (6 - show)}",
            )
        } + listOf(
            event("t1", "tmdb:tv:200:s1e1", "Afl 1", "episode", at(day, 18), position = 60.0, completed = true, seriesTitle = "Extra"),
            event("t2", "tmdb:tv:200:s1e2", "Afl 2", "episode", at(day, 19), position = 60.0, completed = true, seriesTitle = "Extra"),
        )
        val shows = Replay.summary(events, 2026, zone).topShows
        assertEquals(5, shows.size)
        assertEquals("Extra", shows.first().title)
        assertEquals(2, shows.first().episodes)
        assertEquals(listOf("Serie A", "Serie B", "Serie C", "Serie D"), shows.drop(1).map { it.title })
    }

    @Test
    fun longestStreakCountsConsecutiveDaysOnly() {
        val start = LocalDate.of(2026, 1, 10)
        assertEquals(0, Replay.longestStreak(emptyList()))
        assertEquals(1, Replay.longestStreak(listOf(start)))
        assertEquals(2, Replay.longestStreak(listOf(start, start.plusDays(1))))
        assertEquals(
            3,
            Replay.longestStreak(listOf(start, start.plusDays(1), start.plusDays(2), start.plusDays(5), start.plusDays(6))),
        )
    }

    @Test
    fun namesMatchAppleStandaloneSymbols() {
        assertEquals("Oktober", Replay.monthName(10))
        assertEquals("Februari", Replay.monthName(2))
        assertEquals("Maandag", Replay.weekdayName(DayOfWeek.MONDAY))
        assertEquals("Zondag", Replay.weekdayName(DayOfWeek.SUNDAY))
        assertEquals("27 oktober", Replay.longestDayTitle(LocalDate.of(2026, 10, 27)))
        assertEquals(2, Replay.hoursOf(5400.0))
        assertEquals(0, Replay.hoursOf(0.0))
    }
}
