package com.veyra.windows.data.servers

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceReliabilityTest {

    @Test
    fun `three failures out of five mark an origin as unreliable`() {
        val outcomes = listOf(false, true, false, true, false)
        assertTrue(StreamQuality.isUnreliable(outcomes))
    }

    @Test
    fun `a clean run is not unreliable`() {
        val outcomes = listOf(false, true, true, true, true)
        assertFalse(StreamQuality.isUnreliable(outcomes))
    }

    @Test
    fun `slow startups are flagged above the threshold`() {
        val outcomes = List(3) { StreamOutcome(date = it.toDouble(), ok = true, startSeconds = 20.0) }
        assertTrue(StreamQuality.isSlow(outcomes))
    }

    @Test
    fun `median start uses the middle sample`() {
        val outcomes = listOf(
            StreamOutcome(1.0, true, 1.0),
            StreamOutcome(2.0, true, 3.0),
            StreamOutcome(3.0, true, 9.0),
        )
        assertEquals(3.0, StreamQuality.medianStart(outcomes))
    }

    @Test
    fun `a likely mismatch sinks below a clean source`() {
        val signal = StreamQuality.signal(listOf(StreamOutcome(1.0, true, 1.0)))
        val clean = StreamQuality.rank(signal, likelyMismatch = false, useReliability = true)
        val mismatch = StreamQuality.rank(signal, likelyMismatch = true, useReliability = true)
        assertTrue(clean.order < mismatch.order)
    }

    @Test
    fun `repeated failures give the often fails badge`() {
        val now = 1_800_000_000.0
        val outcomes = listOf(
            StreamOutcome(now - 300, ok = false),
            StreamOutcome(now - 200, ok = false),
            StreamOutcome(now - 100, ok = false),
        )
        val assessment = SourceBadges.assess(outcomes, totalPlays = 0, nowSeconds = now)
        assertEquals(SourceBadges.Kind.OftenFails, assessment.kind)
    }

    @Test
    fun `frequent healthy plays give the often used badge`() {
        val now = 1_800_000_000.0
        val outcomes = List(4) { StreamOutcome(now - 100.0 - it * 60, ok = true, startSeconds = 2.0, playedSeconds = 600.0) }
        // Vier van de tien kijkbeurten: precies een vijfde, boven de drempel en zonder problemen.
        val assessment = SourceBadges.assess(outcomes, totalPlays = 10, nowSeconds = now)
        assertEquals(SourceBadges.Kind.OftenUsed, assessment.kind)
    }

    @Test
    fun `a quick failure streak never gives the used badge`() {
        val now = 1_800_000_000.0
        val outcomes = List(4) { StreamOutcome(now - 100.0 - it * 60, ok = false) }
        val assessment = SourceBadges.assess(outcomes, totalPlays = 10, nowSeconds = now)
        assertEquals(SourceBadges.Kind.OftenFails, assessment.kind)
    }

    @Test
    fun `store remembers outcomes for the badge`() {
        val dir = Files.createTempDirectory("veyra-reliability-")
        val file = dir.resolve("source-reliability.json")
        try {
            val nowMs = 1_800_000_000_000L
            val store = SourceReliabilityStore(file, now = { nowMs })
            repeat(4) { store.record("Usenet", ok = true, startSeconds = 3.0, playedSeconds = 600.0) }
            assertEquals(SourceBadges.Kind.OftenUsed, store.badge("usenet"))
            assertEquals(4, store.outcomes("Usenet").size)
            assertEquals(4, store.outcomeCount())
            store.reset()
            assertEquals(0, store.outcomeCount())
        } finally {
            Files.deleteIfExists(file)
            Files.deleteIfExists(dir)
        }
    }
}
