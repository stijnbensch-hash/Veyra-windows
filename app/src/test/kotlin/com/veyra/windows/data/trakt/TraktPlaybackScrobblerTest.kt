package com.veyra.windows.data.trakt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TraktPlaybackScrobblerTest {
    private val events = ArrayList<Pair<String, Double>>()
    private fun scrobbler() = TraktPlaybackScrobbler { action, progress -> events += action to progress }

    @Test
    fun voortgangEnVroegAfgelopen() {
        assertNull(TraktPlaybackScrobbler.progress(10.0, 0.0))
        assertNull(TraktPlaybackScrobbler.progress(Double.NaN, 100.0))
        assertEquals(50.0, TraktPlaybackScrobbler.progress(50.0, 100.0))
        assertEquals(100.0, TraktPlaybackScrobbler.progress(200.0, 100.0))
        assertEquals(0.0, TraktPlaybackScrobbler.progress(-5.0, 100.0))

        // Een stream die bij 50 s van een film van 2 uur stopt, is geen kijkafronding.
        assertTrue(TraktPlaybackScrobbler.endedEarly(50.0, 7_200.0))
        assertFalse(TraktPlaybackScrobbler.endedEarly(7_200.0, 7_200.0))
        // Een film korter dan een minuut heeft die marge niet.
        assertFalse(TraktPlaybackScrobbler.endedEarly(5.0, 40.0))
    }

    @Test
    fun startEenKeerEnPauzeDaarna() {
        val s = scrobbler()
        // Nog geen duur: geen start, maar wel gezien dat er beeld was.
        s.playing(2.0, 0.0)
        assertTrue(events.isEmpty())
        s.playing(10.0, 100.0)
        assertEquals(listOf("start" to 10.0), events)
        // Volgende tikken tijdens afspelen sturen niet nog een start.
        s.playing(20.0, 100.0)
        assertEquals(1, events.size)
        s.paused(25.0, 100.0)
        assertEquals(listOf("start" to 10.0, "pause" to 25.0), events)
        // Tweede pauzemelding terwijl hij al pauze staat, telt niet.
        s.paused(26.0, 100.0)
        assertEquals(2, events.size)
        // Weer spelen: een nieuwe start.
        s.playing(30.0, 100.0)
        assertEquals("start" to 30.0, events.last())
    }

    @Test
    fun eindeStuurtStopOpHonderdProcent() {
        val s = scrobbler()
        s.playing(10.0, 100.0)
        s.ended(100.0, 100.0)
        assertEquals(listOf("start" to 10.0, "stop" to 100.0), events)
        // Daarna (sluiten) volgt niets meer.
        s.finish(time = 100.0, duration = 100.0)
        assertEquals(2, events.size)
    }

    @Test
    fun vroegAfgekapteStreamStuurtGeenStop() {
        val s = scrobbler()
        s.playing(720.0, 7_200.0)
        s.ended(60.0, 7_200.0)
        assertEquals(listOf("start" to 10.0), events)
    }

    @Test
    fun sluitenOfFoutStuurtStopMetLaatsteStand() {
        // Nooit echt gespeeld: sluiten stuurt niets.
        val untouched = scrobbler()
        untouched.finish(time = 0.0, duration = 0.0)
        assertTrue(events.isEmpty())

        val a = scrobbler()
        a.playing(30.0, 100.0)
        a.finish(time = 42.0, duration = 100.0)
        assertEquals(listOf("start" to 30.0, "stop" to 42.0), events)

        events.clear()
        val b = scrobbler()
        b.playing(10.0, 100.0)
        b.failed(55.0, 100.0)
        assertEquals(listOf("start", "stop"), events.map { it.first })
        assertEquals(55.0, events.last().second, 1e-9)

        events.clear()
        val c = scrobbler()
        c.playing(4.0, 100.0)
        c.finish(forceWatched = true, time = 4.0, duration = 100.0)
        assertEquals(listOf("start" to 4.0, "stop" to 100.0), events)
    }

    @Test
    fun zonderBekendeDuurMaarWelBeeldTeltSluitenAlsStop() {
        val s = scrobbler()
        s.playing(3.0, 0.0)
        s.finish(time = 6.0, duration = 0.0)
        assertEquals(listOf("stop" to 0.0), events)
    }
}
