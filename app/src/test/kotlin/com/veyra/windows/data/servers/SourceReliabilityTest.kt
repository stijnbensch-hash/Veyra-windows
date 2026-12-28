package com.veyra.windows.data.servers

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
}
