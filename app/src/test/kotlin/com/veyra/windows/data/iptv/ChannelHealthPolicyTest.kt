package com.veyra.windows.data.iptv

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger

/** Het bolletje opent nooit een zender (Apple: `IPTVChannelHealthTests`). */
class ChannelHealthPolicyTest {
    private val now = 1_800_000_000_000L
    private val channel = channel(1)
    private val other = channel(2)
    private lateinit var folder: Path
    private lateinit var circuit: IptvHostCircuit
    private val questions = AtomicInteger()

    private fun channel(number: Int) = IptvChannel(
        id = "$number",
        name = "Zender $number",
        streamUrl = "http://aanbieder.test:8080/live/naam/code/$number.ts",
    )

    private fun store() = ChannelHealthStore(
        path = folder.resolve("iptv-health.json"),
        reach = { questions.incrementAndGet(); true },
        // Zonder echte wachttijd: elke vraag loopt meteen af in dezelfde draad.
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        clock = { now },
        betweenTriesMs = 0L,
        hostCircuit = circuit,
    )

    @Before
    fun prepare() {
        folder = Files.createTempDirectory("veyra-bolletje")
        circuit = IptvHostCircuit(path = null, clock = { now })
        questions.set(0)
    }

    @Test
    fun deKleurVolgtWatDeSpelerZag() {
        val store = store()
        assertEquals(ChannelHealthStatus.Unknown, store.status(channel.streamUrl))
        store.note(channel.streamUrl, works = true, keep = true)
        assertEquals(ChannelHealthStatus.Online, store.status(channel.streamUrl))
        assertEquals(ChannelHealthStatus.Unknown, store.status(other.streamUrl))
    }

    @Test
    fun eenMislukkingIsNaEenUurWeerGrijs() {
        val store = store()
        store.note(channel.streamUrl, works = false, keep = true)
        assertEquals(ChannelHealthStatus.Offline, store.status(channel.streamUrl))
        val later = now + ChannelHealthPolicy.FAILURE_LIFETIME_MS
        assertEquals(ChannelHealthStatus.Unknown, store.status(channel.streamUrl, now = later))
    }

    @Test
    fun hetAdresZelfWordtNooitBewaard() {
        store().note(channel.streamUrl, works = true, keep = true)
        val text = Files.readString(folder.resolve("iptv-health.json"))
        assertFalse(text.contains("naam"))
        assertFalse(text.contains("aanbieder"))
        assertEquals(ChannelHealthStatus.Online, store().status(channel.streamUrl))
    }

    @Test
    fun watNietBewaardMagWordenIsNaEenHerstartWeg() {
        store().note(channel.streamUrl, works = true, keep = false)
        assertEquals(ChannelHealthStatus.Unknown, store().status(channel.streamUrl))
    }

    @Test
    fun eenVraagPerAanbiederEnGeenTijdensHetKijken() {
        val store = store()
        store.beginPlayback()
        store.checkProvider(channel)
        assertEquals(0, questions.get())
        store.endPlayback()
        store.checkProvider(channel)
        store.checkProvider(other)
        assertEquals(1, questions.get())
    }

    @Test
    fun eenAanbiederWaarvanDeLijstNetKwamWordtNietGevraagd() {
        circuit.noteSuccess(channel.streamUrl)
        store().checkProvider(channel)
        assertEquals(0, questions.get())
    }

    @Test
    fun eenZwijgendeAanbiederMaaktAlZijnZendersRood() {
        val store = ChannelHealthStore(
            path = folder.resolve("iptv-health.json"),
            reach = { false },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            clock = { now },
            betweenTriesMs = 0L,
            hostCircuit = circuit,
        )
        store.checkProvider(channel)
        assertEquals(ChannelHealthStatus.Offline, store.status(other.streamUrl))
        assertTrue(circuit.isDown(channel.streamUrl))
    }
}
