package com.veyra.windows.data.iptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideDownloadPaceTest {
    @Test
    fun eersteRondeMagMeteen() {
        val pace = GuideDownloadPace()
        assertTrue(pace.mayStart(hasGuide = false, now = 0L))
        assertFalse(pace.hasFailed)
    }

    @Test
    fun naLadenWachtHijEenKwartierAlsErEenGidsIs() {
        val pace = GuideDownloadPace()
        pace.loaded(1_000L)
        assertFalse(pace.mayStart(hasGuide = true, now = 1_000L + GuideDownloadPace.AFTER_LOADING_MS - 1))
        assertTrue(pace.mayStart(hasGuide = true, now = 1_000L + GuideDownloadPace.AFTER_LOADING_MS))
        assertTrue(pace.mayStart(hasGuide = false, now = 1_000L + GuideDownloadPace.SHORTEST_MS))
    }

    @Test
    fun wachtenLooptOpNaElkeMislukkingEnStoptBijDertigMinuten() {
        val pace = GuideDownloadPace()
        var at = 0L
        pace.failed(at)
        assertEquals(2 * 60_000L, pace.waitMs(hasGuide = false))
        assertFalse(pace.mayStart(hasGuide = false, now = at + 2 * 60_000L - 1))
        assertTrue(pace.mayStart(hasGuide = false, now = at + 2 * 60_000L))

        at += 2 * 60_000L
        pace.failed(at)
        assertEquals(10 * 60_000L, pace.waitMs(hasGuide = false))
        assertTrue(pace.hasFailed)

        at += 10 * 60_000L
        pace.failed(at)
        assertEquals(30 * 60_000L, pace.waitMs(hasGuide = true))

        at += 30 * 60_000L
        pace.failed(at)
        assertEquals(30 * 60_000L, pace.waitMs(hasGuide = true))
    }

    @Test
    fun eenGeslaagdeRondeWisDeMislukkingen() {
        val pace = GuideDownloadPace()
        pace.failed(0L)
        pace.failed(2 * 60_000L)
        pace.loaded(12 * 60_000L)
        assertFalse(pace.hasFailed)
        assertEquals(GuideDownloadPace.AFTER_LOADING_MS, pace.waitMs(hasGuide = true))
    }
}
