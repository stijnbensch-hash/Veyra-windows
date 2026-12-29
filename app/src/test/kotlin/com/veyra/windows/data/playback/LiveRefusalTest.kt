package com.veyra.windows.data.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Een paneel dat even geen plek heeft is geen kapotte zender. Deze tests leggen vast wat de speler
 * als weigering herkent en hoe vaak hij het opnieuw vraagt (Apple: `LiveRefusalTests`).
 */
class LiveRefusalTest {
    private fun bytes(text: String) = text.toByteArray(Charsets.UTF_8)

    @Test
    fun herkentWatDeAanbiederStuurde() {
        assertEquals(
            LiveRefusal.Status(509),
            LiveRefusal.read(status = 509, bytes = ByteArray(0), finished = true),
        )
        assertEquals(
            LiveRefusal.Empty,
            LiveRefusal.read(status = 200, bytes = ByteArray(0), finished = true),
        )
        assertEquals(
            LiveRefusal.Text,
            LiveRefusal.read(status = 200, bytes = bytes("CONNECTION LIMIT REACHED\n"), finished = true),
        )
        assertNull(
            "een afspeellijst is geen weigering",
            LiveRefusal.read(status = 200, bytes = bytes("#EXTM3U\n#EXT-X-VERSION:3"), finished = true),
        )
        assertNull(
            "een begin van een zender ook niet",
            LiveRefusal.read(status = 200, bytes = byteArrayOf(0x47, 0x40, 0x00, 0x10), finished = true),
        )
        assertNull(
            "de server is nog bezig",
            LiveRefusal.read(status = 200, bytes = ByteArray(0), finished = false),
        )
        assertNull(
            "een netwerkfout is geen weigering van de aanbieder",
            LiveRefusal.read(status = null, bytes = ByteArray(0), finished = false),
        )
    }

    @Test
    fun herkentEenGewoonMp4BestandMaarGeenLiveBrokken() {
        val ftyp = box("ftyp", "isom".toByteArray() + ByteArray(8))
        val moovPlain = box("moov", "mvhd".toByteArray() + ByteArray(8))
        val clip = ftyp + moovPlain
        assertEquals(true, LiveRefusal.isPlainFile(clip))
        assertEquals(LiveRefusal.Clip, LiveRefusal.read(status = 200, bytes = clip, finished = false))

        val moovFragmented = box("moov", "mvhd".toByteArray() + "mvex".toByteArray())
        assertEquals(false, LiveRefusal.isPlainFile(ftyp + moovFragmented))
        assertNull(LiveRefusal.read(status = 200, bytes = ftyp + moovFragmented, finished = false))

        val mdatFirst = box("mdat", ByteArray(8))
        assertEquals(true, LiveRefusal.isPlainFile(mdatFirst))
    }

    @Test
    fun eenBezettePlekWordtVakerGevraagdDanEenZenderDieNietBestaat() {
        val busy = listOf(
            LiveRefusal.Empty,
            LiveRefusal.Text,
            LiveRefusal.Status(429),
            LiveRefusal.Status(503),
            LiveRefusal.Status(509),
        )
        for (refusal in busy) {
            assertNotNull(refusal.pauseAfterAttempts(3))
            assertNull("nooit eindeloos", refusal.pauseAfterAttempts(4))
        }
        for (refusal in listOf(LiveRefusal.Clip, LiveRefusal.Status(403), LiveRefusal.Status(502))) {
            assertNotNull(refusal.pauseAfterAttempts(0))
            assertNull(refusal.pauseAfterAttempts(1))
        }
        assertNull(LiveRefusal.Status(404).pauseAfterAttempts(0))
        assertNull(LiveRefusal.Status(401).pauseAfterAttempts(0))
    }

    @Test
    fun deZinVoorHetLogboekBevatGeenInhoudVanHetAntwoord() {
        assertTrue(LiveRefusal.Text.text.contains("tekst"))
        assertTrue(LiveRefusal.Status(503).text.contains("503"))
        assertTrue(LiveRefusal.Clip.text.contains("bestand"))
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val size = 8 + payload.size
        return byteArrayOf(
            (size ushr 24).toByte(),
            (size ushr 16).toByte(),
            (size ushr 8).toByte(),
            size.toByte(),
        ) + type.toByteArray(Charsets.US_ASCII) + payload
    }
}
