package com.veyra.windows.data.iptv

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.nio.file.Files

/**
 * Per-host stroomonderbreker voor IPTV-aanbieders (Apple: `IPTVHostCircuit`, 27 december 2026):
 * na drie mislukkingen 90 seconden rust, daarna 3 en 10 minuten; één antwoord heft de rust op en
 * de rust overleeft een herstart.
 */
class IptvHostCircuitTest {
    private val url = "https://iptv.example.com:8080/player_api.php?username=u&password=p&action=get_live_streams"
    private val other = "http://andere.example.net/player_api.php?action=get_live_streams"

    private fun circuit(clock: () -> Long, path: java.nio.file.Path? = null) = IptvHostCircuit(path = path, clock = clock)

    @Test
    fun drieMislukkingenGevenNegentigSecondenRust() {
        var now = 1_000_000L
        val c = circuit({ now })
        c.noteReset(url)
        c.noteReset(url)
        assertTrue(c.canProbe(url))
        c.noteReset(url)
        assertFalse(c.canProbe(url))
        assertEquals(IptvHostCircuit.FIRST_WAIT_MS, c.remainingWaitMs(url))
        // Een andere host heeft geen last van de rust.
        assertTrue(c.canProbe(other))
        now += IptvHostCircuit.FIRST_WAIT_MS - 1
        assertFalse(c.canProbe(url))
        now += 1
        assertTrue(c.canProbe(url))
    }

    @Test
    fun naDeRustWordtDeWachttijdLangerTotTienMinuten() {
        var now = 1_000_000L
        val c = circuit({ now })
        repeat(3) { c.noteReset(url) }
        assertEquals(90_000L, c.remainingWaitMs(url))

        now += 90_000L
        c.noteReset(url)
        assertEquals(180_000L, c.remainingWaitMs(url))

        now += 180_000L
        c.noteReset(url)
        assertEquals(360_000L, c.remainingWaitMs(url))

        now += 360_000L
        c.noteReset(url)
        assertEquals(600_000L, c.remainingWaitMs(url))

        now += 600_000L
        c.noteReset(url)
        assertEquals(600_000L, c.remainingWaitMs(url))
    }

    @Test
    fun watAlOnderwegWasVerlengtDeRustNiet() {
        var now = 1_000_000L
        val c = circuit({ now })
        repeat(3) { c.noteReset(url, timedOut = true) }
        val until = now + 90_000L
        // Tien verzoeken die al liepen toen de rust inging.
        repeat(10) { c.noteReset(url, timedOut = true) }
        assertFalse(c.canProbe(url))
        assertEquals(90_000L, c.remainingWaitMs(url))
        assertEquals(until, now + c.remainingWaitMs(url))
        // Na de rust telt de eerstvolgende mislukking wel: dan wordt de wachttijd langer.
        now = until + 1
        assertTrue(c.canProbe(url))
        c.noteReset(url, timedOut = true)
        assertEquals(180_000L, c.remainingWaitMs(url))
    }

    @Test
    fun eenAntwoordHeftDeRustOp() {
        var now = 1_000_000L
        val c = circuit({ now })
        repeat(3) { c.noteReset(url, timedOut = true) }
        assertTrue(c.isDown(url))
        c.noteSuccess(url)
        assertTrue(c.canProbe(url))
        assertFalse(c.isDown(url))
        assertEquals(0L, c.remainingWaitMs(url))
        assertTrue(c.answered(url))
    }

    @Test
    fun geenVerbindingTeltZwaarderDanEenVerbrokenVerbinding() {
        var now = 1_000_000L
        val c = circuit({ now })
        c.noteAbsent(url)
        assertTrue(c.isDown(url))
        assertFalse(c.canProbe(url))
        assertEquals(IptvHostCircuit.FIRST_WAIT_MS, c.remainingWaitMs(url))
    }

    @Test
    fun deRustOverleeftEenHerstart() {
        var now = 1_000_000L
        val path = Files.createTempFile("veyra-circuit", ".json")
        try {
            val first = circuit({ now }, path)
            repeat(3) { first.noteReset(url, timedOut = true) }
            assertTrue(Files.exists(path))

            val restarted = circuit({ now + 10_000L }, path)
            assertFalse(restarted.canProbe(url))
            assertEquals(80_000L, restarted.remainingWaitMs(url))
            assertTrue(restarted.canProbe(url, now + 91_000L))

            restarted.noteSuccess(url)
            assertFalse(Files.exists(path))
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun hostNamenZijnHoofdletterongevoelig() {
        var now = 1_000_000L
        val c = circuit({ now })
        repeat(3) { c.noteReset("HTTP://IPTV.EXAMPLE.COM/player_api.php") }
        assertFalse(c.canProbe("http://iptv.example.com/live/u/p/1.ts"))
        assertEquals("iptv.example.com", IptvHostCircuit.hostOf("https://IPTV.Example.com/x"))
        assertTrue(c.canProbe("niet eens een adres"))
    }

    @Test
    fun handmatigVernieuwenControleertDeHostEnHeftDeRustOp() = runBlocking {
        val now = 1_000_000L
        val c = circuit({ now })
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val live = "http://127.0.0.1:${server.localPort}/player_api.php?action=get_live_streams"
            repeat(3) { c.noteReset(live) }
            assertFalse(c.canProbe(live))
            assertTrue(c.recheck(live, withinMs = 2_000L))
            assertTrue(c.canProbe(live))
            assertFalse(c.isDown(live))
            assertEquals(0L, c.remainingWaitMs(live))
        }
    }

    @Test
    fun handmatigVernieuwenLaatDeRustStaanAlsDeHostNietAntwoordt() = runBlocking {
        val now = 1_000_000L
        val c = circuit({ now })
        val port = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        val dead = "http://127.0.0.1:$port/player_api.php?action=get_live_streams"
        repeat(3) { c.noteReset(dead) }
        assertFalse(c.recheck(dead, withinMs = 500L))
        assertFalse(c.canProbe(dead))
        assertEquals(IptvHostCircuit.FIRST_WAIT_MS, c.remainingWaitMs(dead))
    }

    @Test
    fun hercontroleZonderRustGeeftMeteenToestemming() = runBlocking {
        val now = 1_000_000L
        val c = circuit({ now })
        assertTrue(c.recheck("niet eens een adres", withinMs = 1L))
        assertTrue(c.recheck("http://192.0.2.1:1/player_api.php", withinMs = 100L))
    }

    @Test
    fun timeOutEnOnbereikbaarTellenMee() {
        assertTrue(iptvConnectionFailure(SocketTimeoutException("tijd")))
        assertTrue(iptvConnectionFailure(RuntimeException("omhuld", java.net.ConnectException("geen"))))
        assertFalse(iptvConnectionFailure(IllegalStateException("iets anders")))
    }
}
