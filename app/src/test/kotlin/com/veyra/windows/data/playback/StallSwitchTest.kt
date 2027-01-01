package com.veyra.windows.data.playback

import com.veyra.windows.data.servers.PlayableSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StallSwitchTest {

    private fun source(id: String, name: String = id, size: Long? = 1_000_000_000L, server: String = "Usenet"): PlayableSource =
        PlayableSource(
            id = id,
            serverId = "server-$server",
            serverName = server,
            name = name,
            description = "",
            url = "https://example.test/$id",
            sizeBytes = size,
        )

    @Test
    fun `three stalls within two and a half minutes trigger a switch`() {
        val tracker = StallTracker()
        val start = 100_000L
        assertFalse(tracker.note(start + 20_000, start, 0, wasPlaying = true, isBuffering = true))
        assertFalse(tracker.note(start + 35_000, start, 0, wasPlaying = true, isBuffering = true))
        assertTrue(tracker.note(start + 50_000, start, 0, wasPlaying = true, isBuffering = true))
    }

    @Test
    fun `stalls in the first twelve seconds do not count`() {
        val tracker = StallTracker()
        val start = 100_000L
        assertFalse(tracker.note(start + 5_000, start, 0, wasPlaying = true, isBuffering = true))
        assertFalse(tracker.note(start + 12_000, start, 0, wasPlaying = true, isBuffering = true))
        assertFalse(tracker.note(start + 20_000, start, 0, wasPlaying = true, isBuffering = true))
        assertFalse(tracker.note(start + 35_000, start, 0, wasPlaying = true, isBuffering = true))
    }

    @Test
    fun `stalls shortly after a seek do not count`() {
        val tracker = StallTracker()
        val start = 100_000L
        assertFalse(tracker.note(start + 20_000, start, start + 10_000, wasPlaying = true, isBuffering = true))
        assertFalse(tracker.note(start + 35_000, start, start + 10_000, wasPlaying = true, isBuffering = true))
    }

    @Test
    fun `repeated buffering within eight seconds counts once`() {
        val tracker = StallTracker()
        val start = 100_000L
        assertFalse(tracker.note(start + 20_000, start, 0, wasPlaying = true, isBuffering = true))
        assertFalse(tracker.note(start + 24_000, start, 0, wasPlaying = true, isBuffering = true))
        assertFalse(tracker.note(start + 28_000, start, 0, wasPlaying = true, isBuffering = true))
        assertFalse(tracker.note(start + 36_000, start, 0, wasPlaying = true, isBuffering = true))
    }

    @Test
    fun `stalls more than two and a half minutes apart do not add up`() {
        val tracker = StallTracker()
        val start = 100_000L
        assertFalse(tracker.note(start + 20_000, start, 0, wasPlaying = true, isBuffering = true))
        assertFalse(tracker.note(start + 200_000, start, 0, wasPlaying = true, isBuffering = true))
        assertFalse(tracker.note(start + 400_000, start, 0, wasPlaying = true, isBuffering = true))
    }

    @Test
    fun `only a transition from playing to buffering counts`() {
        val tracker = StallTracker()
        val start = 100_000L
        assertFalse(tracker.note(start + 20_000, start, 0, wasPlaying = false, isBuffering = true))
        assertFalse(tracker.note(start + 35_000, start, 0, wasPlaying = true, isBuffering = false))
    }

    @Test
    fun `a lighter source is chosen by reliability and then list order`() {
        val current = source("current", size = 1_000_000_000L)
        val big = source("big", size = 900_000_000L)
        val smallSlow = source("slow", size = 500_000_000L, server = "Traag")
        val smallFast = source("fast", size = 600_000_000L, server = "Snel")
        val unknown = source("unknown", size = null)
        val ranks = mapOf("slow" to 2, "fast" to 0, "big" to 0)
        val chosen = StallSwitchPolicy.alternative(
            sources = listOf(current, big, smallSlow, smallFast, unknown),
            currentId = "current",
            currentSizeBytes = current.sizeBytes,
            rank = { ranks[it.id] ?: 1 },
        )
        assertEquals("fast", chosen?.id)
    }

    @Test
    fun `no switch without a clearly lighter source`() {
        val current = source("current", size = 1_000_000_000L)
        val eighty = source("eighty", size = 800_000_000L)
        val seventy = source("seventy", size = 700_000_000L)
        assertNull(StallSwitchPolicy.alternative(listOf(current, eighty, seventy), "current", current.sizeBytes))
        assertNull(StallSwitchPolicy.alternative(listOf(current), "current", null))
    }

    @Test
    fun `the notice names origin and source`() {
        val label = StallSwitchPolicy.label(source("a", name = "S01E02 1080p", server = "Usenet"))
        assertEquals("Usenet · S01E02 1080p", label)
    }

    @Test
    fun eenBronDieNietSpeeltGaatNaDertigTellenTerug() {
        assertEquals(SourceReturn.Step.Wait, SourceReturn.step(waitedMs = 29_750, playingMs = 0))
        assertEquals(SourceReturn.Step.Back, SourceReturn.step(waitedMs = 30_000, playingMs = 0))
    }

    @Test
    fun deWisselIsPasGeslaagdAlsDeBronBlijftSpelen() {
        assertEquals(SourceReturn.Step.Wait, SourceReturn.step(waitedMs = 2_000, playingMs = 4_750))
        assertEquals(SourceReturn.Step.Settled, SourceReturn.step(waitedMs = 2_000, playingMs = 5_000))
    }
}
