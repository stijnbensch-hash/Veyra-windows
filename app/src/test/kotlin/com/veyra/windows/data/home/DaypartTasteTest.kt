package com.veyra.windows.data.home

import com.veyra.windows.data.personal.WatchEvent
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DaypartTasteTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun event(
        id: String,
        contentId: String,
        genres: List<String>,
        watchedAt: Long,
    ) = WatchEvent(
        id = id,
        contentId = contentId,
        title = "Titel $id",
        kind = "movie",
        startedAt = watchedAt,
        genres = genres,
    )

    @Test
    fun bucketsSeparateWeekdayFromWeekendAndDayparts() {
        // 28 december 2026 is een maandag; 2 januari 2027 een zaterdag.
        assertEquals("weekday-evening", DaypartTaste.bucket(at(2026, 12, 28, 21), zone))
        assertEquals("weekday-night", DaypartTaste.bucket(at(2026, 12, 28, 3), zone))
        assertEquals("weekday-morning", DaypartTaste.bucket(at(2026, 12, 28, 6), zone))
        assertEquals("weekday-afternoon", DaypartTaste.bucket(at(2026, 12, 28, 12), zone))
        assertEquals("weekend-morning", DaypartTaste.bucket(at(2027, 1, 2, 10), zone))
        assertEquals("weekend-evening", DaypartTaste.bucket(at(2027, 1, 3, 23), zone))
    }

    @Test
    fun tooFewExamplesInTheDaypartChangesNothing() {
        val examples = List(5) { index ->
            DaypartTaste.Example(listOf("crime"), at(2026, 12, 28, 21) + index * 60_000)
        }
        assertTrue(
            DaypartTaste.multipliers(examples, "weekday-evening", zone).isEmpty(),
            "vijf titels is toeval, geen gewoonte",
        )
    }

    @Test
    fun aGenreYouWatchMoreInThisDaypartGetsABoostAndNeverMoreThanFifteenPercent() {
        // Acht avonden: zes keer misdaad (75% tegen 50% gemiddeld, ratio 1,5 → 1,075) en twee keer
        // komedie (25% tegen 50%, ratio 0,5 → 0,925); daarnaast vier ochtenden komedie.
        // Alles op werkdagen en binnen hetzelfde dagdeel: één avond (maandag 28 december) voor de
        // acht avondtitels, één ochtend (dinsdag 29 december) voor de vier ochtendtitels.
        val eveningCrime = List(6) { DaypartTaste.Example(listOf("crime"), at(2026, 12, 28, 21) + it * 60_000L) }
        val eveningComedy = List(2) { DaypartTaste.Example(listOf("comedy"), at(2026, 12, 28, 22) + it * 60_000L) }
        val morning = List(4) { DaypartTaste.Example(listOf("comedy"), at(2026, 12, 29, 10) + it * 60_000L) }
        val multipliers = DaypartTaste.multipliers(eveningCrime + eveningComedy + morning, "weekday-evening", zone)
        assertEquals(1.075, multipliers["crime"]!!, 1e-9)
        assertEquals(0.925, multipliers["comedy"]!!, 1e-9)
    }

    @Test
    fun aDaypartNeverAddsAGenreThatHadNoWeight() {
        val weights = mapOf("crime" to 0.6, "drama" to 0.4)
        val adjusted = DaypartTaste.adjusted(weights, mapOf("crime" to 1.15, "comedy" to 1.15))
        assertEquals(0.69, adjusted["crime"]!!, 1e-9)
        assertEquals(0.4, adjusted["drama"]!!, 1e-9)
        assertEquals(setOf("crime", "drama"), adjusted.keys)
    }

    @Test
    fun episodesOfOneSeriesCountAsOneExampleWithTheLatestWatchTime() {
        val events = listOf(
            event("1", "tmdb:tv:100:1:1", listOf("drama"), at(2026, 12, 28, 20)),
            event("2", "tmdb:tv:100:1:2", listOf("drama"), at(2026, 12, 28, 21)),
            event("3", "tmdb:movie:5", listOf("comedy"), at(2026, 12, 28, 22)),
            event("4", "tmdb:movie:6", emptyList(), at(2026, 12, 28, 23)),
        )
        val examples = DaypartTaste.examples(events)
        assertEquals(2, examples.size, "twee afleveringen van dezelfde serie zijn één titel; zonder genres telt niet mee")
        val series = examples.first { it.genres == listOf("drama") }
        assertEquals(at(2026, 12, 28, 21), series.watchedAt)
    }
}
