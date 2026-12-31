package com.veyra.windows.data.iptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class GuideDownloadPaceTest {
    @Test
    fun eersteRondeMagMeteen() {
        val pace = GuideDownloadPace()
        assertTrue(pace.mayStart(hasGuide = false, now = 0L))
        assertFalse(pace.hasFailed)
    }

    @Test
    fun naLadenWachtHijEenUurAlsErEenGidsIs() {
        val pace = GuideDownloadPace()
        pace.loaded(1_000L)
        assertFalse(pace.mayStart(hasGuide = true, now = 1_000L + GuideDownloadPace.AFTER_LOADING_MS - 1))
        assertTrue(pace.mayStart(hasGuide = true, now = 1_000L + GuideDownloadPace.AFTER_LOADING_MS))
        assertTrue(pace.mayStart(hasGuide = false, now = 1_000L + GuideDownloadPace.SHORTEST_MS))
    }

    @Test
    fun wachtenLooptOpNaElkeMislukkingEnStoptBijTweeUur() {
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
        assertEquals(60 * 60_000L, pace.waitMs(hasGuide = true))

        at += 60 * 60_000L
        pace.failed(at)
        assertEquals(120 * 60_000L, pace.waitMs(hasGuide = true))

        at += 120 * 60_000L
        pace.failed(at)
        assertEquals(120 * 60_000L, pace.waitMs(hasGuide = true))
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

    @Test
    fun deRuststandOverleeftEenHerstart() {
        val dir = Files.createTempDirectory("veyra-guide-pace")
        val file = dir.resolve("pace.json")
        val first = GuideDownloadPaceStore(file) { 1_000_000L }
        val pace = GuideDownloadPace()
        pace.failed(500_000L)
        pace.failed(620_000L)
        first.save("provider-a", pace)

        val restarted = GuideDownloadPaceStore(file) { 1_000_000L }
        val loaded = restarted.stored("provider-a")
        assertTrue(loaded.hasFailed)
        assertEquals(2, loaded.failures)
        assertEquals(10 * 60_000L, loaded.waitMs(hasGuide = false))
        assertFalse(loaded.mayStart(hasGuide = false, now = 620_000L + 10 * 60_000L - 1))
        assertTrue(loaded.mayStart(hasGuide = false, now = 620_000L + 10 * 60_000L))
    }

    @Test
    fun watOuderIsDanZevenDagenTeltNietMeer() {
        val dir = Files.createTempDirectory("veyra-guide-pace-stale")
        val file = dir.resolve("pace.json")
        val pace = GuideDownloadPace()
        pace.failed(1_000L)
        GuideDownloadPaceStore(file) { 1_000L }.save("provider-a", pace)
        val muchLater = 1_000L + GuideDownloadPaceStore.KEEP_MS + 1
        val fresh = GuideDownloadPaceStore(file) { muchLater }.stored("provider-a")
        assertEquals(GuideDownloadPace.Outcome.Open, fresh.outcome)
        assertTrue(fresh.mayStart(hasGuide = false, now = muchLater))
    }

    @Test
    fun forgetEnForgetAllWisenDeBewaardeStand() {
        val dir = Files.createTempDirectory("veyra-guide-pace-forget")
        val file = dir.resolve("pace.json")
        val store = GuideDownloadPaceStore(file) { 1_000L }
        val pace = GuideDownloadPace()
        pace.loaded(1_000L)
        store.save("a", pace)
        store.save("b", pace)
        store.forget("a")
        assertEquals(GuideDownloadPace.Outcome.Open, store.stored("a").outcome)
        assertEquals(GuideDownloadPace.Outcome.Loaded, store.stored("b").outcome)
        store.forgetAll()
        assertEquals(GuideDownloadPace.Outcome.Open, store.stored("b").outcome)
    }

    @Test
    fun eenBijnaLegeGidsWordtEenKeerGeweigerd() {
        assertTrue(ThinGuideRule.keepsSaved(fresh = 3, saved = 400, refusedBefore = false))
        assertFalse(ThinGuideRule.keepsSaved(fresh = 3, saved = 400, refusedBefore = true))
        assertFalse(ThinGuideRule.keepsSaved(fresh = 200, saved = 400, refusedBefore = false))
        assertFalse(ThinGuideRule.keepsSaved(fresh = 0, saved = 10, refusedBefore = false))
    }

    @Test
    fun alleenWatNogKomtTeltMee() {
        fun programme(start: Long, end: Long) = IptvProgramme(channelId = "a", title = "Nieuws", start = start, end = end)
        val guide = mapOf(
            "op" to listOf(programme(0, 10)),
            "bezig" to listOf(programme(0, 10), programme(10, 100)),
            "leeg" to emptyList(),
        )
        assertEquals(1, ThinGuideRule.coverage(guide, now = 50L))
    }
}
