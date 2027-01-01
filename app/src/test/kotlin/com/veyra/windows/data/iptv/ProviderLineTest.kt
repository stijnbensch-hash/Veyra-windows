package com.veyra.windows.data.iptv

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Dezelfde regels als in de tests van Apple en Google TV: nooit een tweede verbinding met een aanbieder. */
class ProviderLineTest {
    private val accounts = IptvAccounts(path = null)
    private val film = "http://panel.example:8080/movie/u/p/7.mkv"
    private val account = assertNotNull(accounts.subscription(film))
    private var maximum: Int? = null
    private var taken = false

    private fun channel(id: Int) = "http://panel.example:8080/live/u/p/$id.ts"

    private fun line(rest: Long = 60, patience: Long = 400) = ProviderLine(
        accountOf = { if ("/live/" in it || "/movie/" in it) accounts.subscription(it) else null },
        maximum = { maximum },
        otherViewer = { _, _ -> if (taken) LineRefused.OTHER_DEVICE else null },
        used = {},
        restMs = rest,
        patienceMs = patience,
    )

    private fun reason(block: () -> Unit): String? = try {
        block()
        null
    } catch (refused: LineRefused) {
        refused.message
    }

    @Test
    fun deVolgendeZenderWachtTotDeVorigeDichtIs() {
        val line = line()
        val viewing = ProviderLine.Viewing()
        line.begin(viewing)
        val first = assertNotNull(line.take(channel(1), viewing))
        val closed = AtomicBoolean(false)
        val closing = thread {
            Thread.sleep(120)
            closed.set(true)
            line.give(first)
        }
        val started = System.nanoTime()
        assertNotNull(line.take(channel(2), viewing))
        assertTrue(closed.get())
        assertTrue(System.nanoTime() - started >= 170_000_000, "rust na het sluiten")
        assertEquals(1, line.openCount)
        closing.join()
    }

    @Test
    fun nietsGaatOpenAlsDeVorigeNietSluit() {
        val line = line(patience = 120)
        val viewing = ProviderLine.Viewing()
        line.take(channel(1), viewing)
        assertEquals(LineRefused.STILL_OPEN, reason { line.take(film, viewing) })
        assertEquals(1, line.openCount)
    }

    @Test
    fun eenIngehaaldeSpelerSluitEnKomtNietTerug() {
        val line = line()
        val old = ProviderLine.Viewing()
        val new = ProviderLine.Viewing()
        var hold: ProviderLine.Hold? = null
        old.closers.add { hold?.let(line::give) }
        line.begin(old)
        hold = line.take(channel(1), old)
        line.begin(new)
        assertNotNull(line.take(film, new))
        assertEquals(LineRefused.OVERTAKEN, reason { line.take(channel(1), old) })
        assertEquals(1, line.openCount)
    }

    @Test
    fun deVakkenDelenHetMaximum() {
        val line = line(patience = 80)
        val screen = ProviderLine.Viewing()
        val tiles = List(3) { ProviderLine.Viewing(screen) }
        line.begin(tiles[0])
        maximum = 2
        assertNotNull(line.take(channel(1), tiles[0]))
        assertNotNull(line.take(channel(2), tiles[1]))
        assertEquals(LineRefused.STILL_OPEN, reason { line.take(channel(3), tiles[2]) })
        maximum = null
        assertEquals(LineRefused.STILL_OPEN, reason { line.take(channel(3), tiles[2]) }, "onbekend telt als één")
    }

    @Test
    fun eenAnderToestelGaatVoor() {
        val line = line()
        taken = true
        val viewing = ProviderLine.Viewing()
        assertEquals(LineRefused.OTHER_DEVICE, reason { line.take(channel(1), viewing) })
        assertEquals(0, line.openCount)
        assertNull(line.take("https://server.example/Videos/9/stream", viewing), "een eigen server heeft geen abonnement")
    }

    @Test
    fun eenVraagWordtGeweigerdNaastEenStroom() {
        val line = line()
        val viewing = ProviderLine.Viewing()
        line.begin(viewing)
        line.answered(line.ask(account))
        val hold = assertNotNull(line.take(channel(1), viewing))
        assertEquals(LineRefused.BUSY, reason { line.ask(account) })
        line.give(hold)
        assertEquals(LineRefused.BUSY, reason { line.ask(account) }, "ook tussen twee zenders")
        assertEquals(0, line.missed.value)
        line.end(viewing)
        assertEquals(1, line.missed.value, "de gids mag opnieuw gevraagd worden")
        assertNotNull(line.ask(account))
    }

    @Test
    fun eenStroomBreektEenVraagAfEnWachtTotDieWegIs() {
        val line = line()
        val gone = AtomicBoolean(false)
        var question: ProviderLine.Question? = null
        question = line.ask(
            account,
            cancel = {
                thread {
                    Thread.sleep(100)
                    gone.set(true)
                    question?.let(line::answered)
                }
            },
        )
        val viewing = ProviderLine.Viewing()
        line.begin(viewing)
        assertNotNull(line.take(channel(1), viewing))
        assertTrue(gone.get())
        assertTrue(question.dropped)
    }

    @Test
    fun telkensOpnieuwVerbindenVertraagt() {
        assertEquals(0L, ProviderLine.spacing(listOf(1_000, 3_000, 20_000)))
        assertEquals(5_000L, ProviderLine.spacing(List(10) { it * 5_000L }))
        assertEquals(10_000L, ProviderLine.spacing(List(40) { it * 14_000L }))
    }

    @Test
    fun deStandWordtOpHetGoedeAdresGevraagd() {
        val expected = "http://panel.example:8080/player_api.php?username=u&password=p"
        assertEquals(expected, IptvLineWatch.accountUrl(channel(1)).toString())
        assertEquals(expected, IptvLineWatch.accountUrl(film).toString())
        assertEquals(expected, IptvLineWatch.accountUrl("http://panel.example:8080/u/p/12").toString())
        assertNull(IptvLineWatch.accountUrl("https://server.example/Videos/9/stream?static=true"))
    }

    @Test
    fun eenVolAbonnementWordtHerkend() {
        assertTrue(IptvLineWatch.isFull("""{"user_info":{"max_connections":"1","active_cons":"1"}}"""))
        assertFalse(IptvLineWatch.isFull("""{"user_info":{"max_connections":"2","active_cons":1}}"""))
        assertFalse(IptvLineWatch.isFull("""{"user_info":{"max_connections":"0","active_cons":"3"}}"""), "zonder maximum is er niets te tellen")
        assertFalse(IptvLineWatch.isFull("geen json"))
    }
}
