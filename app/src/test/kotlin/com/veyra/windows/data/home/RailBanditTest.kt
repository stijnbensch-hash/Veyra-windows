package com.veyra.windows.data.home

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RailBanditTest {
    @Test
    fun betaSampleIsDeterministicAndInsideZeroToOne() {
        val first = SeededGenerator(42)
        val second = SeededGenerator(42)
        repeat(50) {
            val a = BetaSampler.sample(2.0, 3.0, first)
            val b = BetaSampler.sample(2.0, 3.0, second)
            assertEquals(a, b, 0.0)
            assertTrue(a in 0.0..1.0, "waarde $a viel buiten 0..1")
        }
    }

    @Test
    fun theSameSeedAndCountsAlwaysGiveTheSameChoice() {
        val counts = mapOf(
            RailStrategy.RECENT to RailCount(shown = 20, watched = 10),
            RailStrategy.CLUSTERED to RailCount(shown = 20, watched = 3),
            RailStrategy.RATED to RailCount(shown = 2, watched = 0),
        )
        val first = RailBandit.choice(counts, seed = 12345L)
        val second = RailBandit.choice(counts, seed = 12345L)
        assertEquals(first, second)
        assertNotNull(first)
        assertNull(RailBandit.choice(counts, strategies = emptyList(), seed = 1L))
    }

    @Test
    fun anUnmeasuredStrategyStillGetsAChance() {
        val counts = mapOf(
            RailStrategy.RECENT to RailCount(shown = 500, watched = 500),
            RailStrategy.CLUSTERED to RailCount(shown = 500, watched = 0),
            RailStrategy.RATED to RailCount(shown = 0, watched = 0),
        )
        val chosen = (1L..200L).mapNotNull { seed -> RailBandit.choice(counts, seed = seed) }.toSet()
        // De nieuwe strategie sampelt uit Beta(1,1) en moet op zijn minst één keer winnen.
        assertTrue(RailStrategy.RATED in chosen, "de ongemeten strategie kreeg nooit een kans: $chosen")
    }

    @Test
    fun meanIsThePosteriorAverage() {
        assertEquals(0.5, RailBandit.mean(RailCount()), 1e-9)
        assertEquals((10.0 + 1.0) / (20.0 + 2.0), RailBandit.mean(RailCount(20, 10)), 1e-9)
        // Meer gekeken dan getoond telt niet zwaarder dan de rij lang was.
        assertEquals(1.0, RailCount(5, 9).openRate, 1e-9)
        assertTrue(RailBandit.mean(RailCount(5, 9)) <= RailBandit.mean(RailCount(5, 5)))
    }

    @Test
    fun settlingWaitsTwelveHoursAndCountsOnlyWhatWasWatched() {
        val file = Files.createTempFile("rail-ledger", ".json")
        Files.deleteIfExists(file)
        try {
            val ledger = RailLedger(file)
            val t0 = 1_800_000_000_000L
            ledger.record(RailStrategy.CLUSTERED, listOf("movie:1", "movie:2", "movie:3"), now = t0)
            // Te vroeg: de vraag blijft openstaan.
            assertNull(ledger.settle(setOf("movie:1"), now = t0 + 3_600_000L))
            assertNotNull(ledger.current)
            // Na twaalf uur: twee van de drie bekeken.
            val settled = ledger.settle(setOf("movie:1", "movie:3"), now = t0 + 13 * 3_600_000L)
            assertEquals(RailStrategy.CLUSTERED, settled?.strategy)
            assertEquals(2, settled?.hits)
            assertEquals(3, settled?.shown)
            assertNull(ledger.current)
            assertEquals(RailCount(shown = 3, watched = 2), ledger.countsSnapshot()[RailStrategy.CLUSTERED])
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun anExpiredRowDoesNotCountAndAnOpenRowIsNotOverwritten() {
        val file = Files.createTempFile("rail-ledger", ".json")
        Files.deleteIfExists(file)
        try {
            val ledger = RailLedger(file)
            val t0 = 1_800_000_000_000L
            ledger.record(RailStrategy.RECENT, listOf("movie:1", "movie:2"), now = t0)
            // Een tweede ronde binnen de week laat de openstaande vraag staan.
            ledger.record(RailStrategy.RATED, listOf("movie:5"), now = t0 + 86_400_000L)
            assertEquals(RailStrategy.RECENT, ledger.current?.strategy)
            // Na acht dagen is het antwoord te oud: geen telling, wel opgeruimd.
            assertNull(ledger.settle(setOf("movie:1"), now = t0 + 8 * 86_400_000L))
            assertNull(ledger.current)
            assertTrue(ledger.countsSnapshot().isEmpty())
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun theLedgerSurvivesAReopen() {
        val file = Files.createTempFile("rail-ledger", ".json")
        Files.deleteIfExists(file)
        try {
            val t0 = 1_800_000_000_000L
            val first = RailLedger(file)
            first.record(RailStrategy.RATED, listOf("movie:1"), now = t0)
            first.settle(setOf("movie:1"), now = t0 + 13 * 3_600_000L)
            val second = RailLedger(file)
            assertEquals(RailCount(shown = 1, watched = 1), second.countsSnapshot()[RailStrategy.RATED])
        } finally {
            Files.deleteIfExists(file)
        }
    }
}
