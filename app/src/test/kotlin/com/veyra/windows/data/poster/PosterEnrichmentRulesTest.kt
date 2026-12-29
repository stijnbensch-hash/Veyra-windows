package com.veyra.windows.data.poster

import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PosterEnrichmentRulesTest {
    private fun utcMillis(date: LocalDate): Long =
        date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    private val day = 86_400_000L

    @Test
    fun freshIsWithinTheLast21DaysAndNotInTheFuture() {
        val now = utcMillis(LocalDate.of(2026, 12, 28)) + 12 * 3_600_000L
        assertTrue(PosterEnrichmentRules.isFresh("2026-12-20", now))
        assertTrue(PosterEnrichmentRules.isFresh("2026-12-08T00:00:00.000Z", now))
        assertFalse(PosterEnrichmentRules.isFresh("2026-12-07", now), "meer dan 21 dagen geleden")
        assertFalse(PosterEnrichmentRules.isFresh("2026-12-29", now), "nog niet uitgebracht")
        assertFalse(PosterEnrichmentRules.isFresh(null, now))
        assertFalse(PosterEnrichmentRules.isFresh("onbekend", now))
    }

    @Test
    fun digitalDatePrefersTheNetherlandsThenBelgiumThenTheUs() {
        val nl = LocalDate.of(2026, 3, 10)
        val be = LocalDate.of(2026, 3, 5)
        val us = LocalDate.of(2026, 2, 1)
        val releases = listOf(
            PosterEnrichmentRules.Release("US", 4, us),
            PosterEnrichmentRules.Release("BE", 4, be),
            PosterEnrichmentRules.Release("NL", 4, nl),
            PosterEnrichmentRules.Release("NL", 4, LocalDate.of(2026, 4, 1)), // heruitgave telt niet
            PosterEnrichmentRules.Release("NL", 3, LocalDate.of(2025, 12, 1)), // bioscoop, geen digitaal
        )
        assertEquals(nl, PosterEnrichmentRules.digitalDate(releases))

        val withoutNl = releases.filter { it.country != "NL" }
        assertEquals(be, PosterEnrichmentRules.digitalDate(withoutNl))

        val withoutNlOrBe = releases.filter { it.country == "US" }
        assertEquals(us, PosterEnrichmentRules.digitalDate(withoutNlOrBe))

        val unknownOnly = listOf(PosterEnrichmentRules.Release("FR", 4, LocalDate.of(2026, 1, 2)))
        assertEquals(LocalDate.of(2026, 1, 2), PosterEnrichmentRules.digitalDate(unknownOnly))

        assertNull(PosterEnrichmentRules.digitalDate(releases.filter { it.type != 4 }))
    }

    @Test
    fun availableOnlyWhenTheDigitalDateHasPassed() {
        val now = utcMillis(LocalDate.of(2026, 6, 1)) + 3_600_000L
        assertTrue(
            PosterEnrichmentRules.isAvailable(
                PosterEnrichmentRules.DigitalRecord(LocalDate.of(2026, 5, 31), now - day),
                now,
            ),
        )
        assertTrue(
            PosterEnrichmentRules.isAvailable(
                PosterEnrichmentRules.DigitalRecord(LocalDate.of(2026, 6, 1), now - day),
                now,
            ),
        )
        assertFalse(
            PosterEnrichmentRules.isAvailable(
                PosterEnrichmentRules.DigitalRecord(LocalDate.of(2026, 6, 2), now),
                now,
            ),
        )
        assertFalse(PosterEnrichmentRules.isAvailable(null, now))
        assertFalse(
            PosterEnrichmentRules.isAvailable(
                PosterEnrichmentRules.DigitalRecord(null, now - 5 * day),
                now,
            ),
        )
    }

    @Test
    fun recheckFollowsTheAnnouncedOrUnknownInterval() {
        val now = utcMillis(LocalDate.of(2026, 6, 1))
        // Al digitaal verschenen: nooit opnieuw vragen.
        assertFalse(
            PosterEnrichmentRules.shouldRecheck(
                PosterEnrichmentRules.DigitalRecord(LocalDate.of(2026, 1, 1), now - 90 * day),
                now,
            ),
        )
        // Aangekondigd in de toekomst: na één dag opnieuw.
        val upcoming = PosterEnrichmentRules.DigitalRecord(LocalDate.of(2030, 1, 1), now)
        assertFalse(PosterEnrichmentRules.shouldRecheck(upcoming.copy(checkedAt = now - 12 * 3_600_000L), now))
        assertTrue(PosterEnrichmentRules.shouldRecheck(upcoming.copy(checkedAt = now - day), now))
        // Nog geen datum: pas na drie dagen.
        val unknown = PosterEnrichmentRules.DigitalRecord(null, now)
        assertFalse(PosterEnrichmentRules.shouldRecheck(unknown.copy(checkedAt = now - 2 * day), now))
        assertTrue(PosterEnrichmentRules.shouldRecheck(unknown.copy(checkedAt = now - 3 * day), now))
    }

    @Test
    fun prunedDropsOldRecordsAndKeepsTheNewestWhenTooMany() {
        val now = utcMillis(LocalDate.of(2026, 12, 28))
        val records = mapOf(
            1 to PosterEnrichmentRules.DigitalRecord(LocalDate.of(2026, 12, 1), now - day), // recent verschenen
            2 to PosterEnrichmentRules.DigitalRecord(LocalDate.of(2026, 1, 1), now - day), // oud, mag weg
            3 to PosterEnrichmentRules.DigitalRecord(null, now - 30 * day), // onbekend, te oud
            4 to PosterEnrichmentRules.DigitalRecord(null, now - 5 * day), // onbekend, nog interessant
            5 to PosterEnrichmentRules.DigitalRecord(LocalDate.of(2027, 1, 1), now - day), // aangekondigd
        )
        val kept = PosterEnrichmentRules.pruned(records, now)
        assertEquals(setOf(1, 4, 5), kept.keys)

        val many = (1..700).associateWith { PosterEnrichmentRules.DigitalRecord(LocalDate.of(2027, 1, 1), now - it) }
        val trimmed = PosterEnrichmentRules.pruned(many, now)
        assertEquals(PosterEnrichmentRules.MAX_RECORDS, trimmed.size)
        assertTrue(1 in trimmed, "de laatst gecontroleerde blijven")
    }

    @Test
    fun ribbonPicksOneLabelInApplyOrder() {
        // Bioscoop gaat voor alles.
        assertEquals(
            PosterRibbonKind.InCinema,
            PosterEnrichmentRules.ribbon(isMovie = true, inCinema = true, rank = 3, isFresh = true, returning = false),
        )
        // Top 10 van vandaag gaat voor "Nieuw" en "Keert terug".
        assertEquals(
            PosterRibbonKind.Rank(3),
            PosterEnrichmentRules.ribbon(isMovie = true, inCinema = false, rank = 3, isFresh = true, returning = false),
        )
        // Buiten de top 10: "Nieuw".
        assertEquals(
            PosterRibbonKind.Fresh,
            PosterEnrichmentRules.ribbon(isMovie = true, inCinema = false, rank = 11, isFresh = true, returning = false),
        )
        // Serie die terugkeert.
        assertEquals(
            PosterRibbonKind.Returning,
            PosterEnrichmentRules.ribbon(isMovie = false, inCinema = false, rank = null, isFresh = false, returning = true),
        )
        // Trending buiten de top 10 zonder nieuw/terugkeer.
        assertEquals(
            PosterRibbonKind.Trending,
            PosterEnrichmentRules.ribbon(isMovie = true, inCinema = false, rank = 12, isFresh = false, returning = false),
        )
        // Niets bekend: geen lint.
        assertNull(
            PosterEnrichmentRules.ribbon(isMovie = true, inCinema = false, rank = null, isFresh = false, returning = false),
        )
        // Een serie krijgt geen bioscooplint, ook als het id toevallig in de bioscooplijst staat.
        assertNull(
            PosterEnrichmentRules.ribbon(isMovie = false, inCinema = true, rank = null, isFresh = false, returning = false),
        )
    }

    @Test
    fun `certification prefers the Netherlands then the United States then the first value`() {
        assertEquals(
            "12",
            PosterEnrichmentRules.pickCertification(
                listOf("US" to listOf("PG-13"), "NL" to listOf("12")),
            ),
        )
        assertEquals(
            "PG-13",
            PosterEnrichmentRules.pickCertification(listOf("GB" to listOf("12A"), "US" to listOf("PG-13"))),
        )
        assertEquals(
            "12A",
            PosterEnrichmentRules.pickCertification(listOf("GB" to listOf("", "12A"))),
        )
        assertEquals(null, PosterEnrichmentRules.pickCertification(listOf("US" to listOf(""))))
    }

    @Test
    fun `movie certifications come from the release dates payload`() {
        val releases = listOf(
            PosterEnrichmentRules.Release("US", 3, null, "PG-13"),
            PosterEnrichmentRules.Release("NL", 3, null, "12"),
        )
        assertEquals("12", PosterEnrichmentRules.certification(releases))
        assertEquals(null, PosterEnrichmentRules.certification(listOf(PosterEnrichmentRules.Release("NL", 3, null, null))))
    }
}
