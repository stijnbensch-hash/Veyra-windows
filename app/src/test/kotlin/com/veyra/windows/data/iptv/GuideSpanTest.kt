package com.veyra.windows.data.iptv

import java.io.ByteArrayInputStream
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Alleen de nodige gidsdagen, en wat er van een afgebroken gids binnen is. */
class GuideSpanTest {
    private val hour = 3_600_000L
    private val day = 24 * hour
    private var now = 1_800_000_000_000L
    private val span = GuideSpan(Files.createTempDirectory("veyra-gidsdagen").resolve("span.json")) { now }

    @Test
    fun alleenDeNodigeDagenWordenGevraagd() {
        assertEquals(
            "http://g.test/xmltv.php?username=a%40b&password=x%2By&prev_days=1&next_days=3",
            span.address("http://g.test/xmltv.php?username=a%40b&password=x%2By", now - 3 * hour, now + 36 * hour, now),
        )
        assertEquals(1 to 2, GuideSpan.days(now, now + 6 * hour, now))
    }

    @Test
    fun andereAdressenBlijvenZoalsZeZijn() {
        assertNull(span.address("http://g.test/gids.xml.gz", now, now + hour, now))
        assertNull(span.address("http://g.test/xmltv.php", now, now + hour, now))
        assertNull(span.address("http://g.test/xmltv.php?username=a&password=b&next_days=2", now, now + hour, now))
    }

    @Test
    fun eenWeigeringGeldtEenMaandPerServer() {
        val url = "http://g.test/xmltv.php?username=a&password=b"
        span.noteRefused(url)
        assertNull(span.address(url, now, now + hour, now))
        assertFalse(span.isRefused("http://h.test/xmltv.php?username=a&password=b"))
        now += 29 * day
        assertTrue(span.isRefused(url))
        now += 2 * day
        assertFalse(span.isRefused(url))
    }

    @Test
    fun alleenEenAntwoordKanEenWeigeringZijn() {
        assertTrue(GuideSpan.mayBeRefusal(IptvFailure("x", 404)))
        assertTrue(GuideSpan.mayBeRefusal(GuideUnreadable("x")))
        assertFalse(GuideSpan.mayBeRefusal(IptvFailure("x", 401)))
        assertFalse(GuideSpan.mayBeRefusal(IptvFailure("x", 429)))
        assertFalse(GuideSpan.mayBeRefusal(IptvFailure("x")))
    }

    private fun programme(channel: String, title: String, at: Int) =
        IptvProgramme(channel, title, start = now + at * hour, end = now + (at + 1) * hour)

    @Test
    fun deBewaardeGidsVultAlleenAanWatOntbreekt() {
        val joined = GuideSpan.joined(
            fresh = mapOf("een" to listOf(programme("een", "nieuw 0", 0), programme("een", "nieuw 1", 1))),
            saved = mapOf(
                "een" to listOf(programme("een", "oud 1", 1), programme("een", "oud 2", 2)),
                "twee" to listOf(programme("twee", "gisteren", -30), programme("twee", "straks", 1)),
            ),
            from = now - hour,
        )
        assertEquals(listOf("nieuw 0", "nieuw 1", "oud 2"), joined.getValue("een").map { it.title })
        assertEquals(listOf("straks"), joined.getValue("twee").map { it.title })
    }

    @Test
    fun eenBestandDatAfbreektHoudtWatErvoorStond() {
        val text = """<?xml version="1.0"?><tv>
            <programme start="20270115200000 +0100" stop="20270115210000 +0100" channel="een"><title>Journaal</title></programme>
            <programme start="20270115210000 +0100" stop="2027011"""
        val from = XmltvParser.parseDate("20270115190000 +0100")!!
        val notes = XmltvParser.Notes()
        val found = XmltvParser.parse(ByteArrayInputStream(text.toByteArray()), setOf("een"), from, from + day, notes = notes)
        assertEquals("Journaal", found.getValue("een").single().title)
        assertTrue(notes.isPartial)
        // Zonder aantekeningen blijft een kapot bestand gewoon een fout.
        assertFailsWith<Exception> { XmltvParser.parse(ByteArrayInputStream(text.toByteArray()), setOf("een"), from, from + day) }
    }
}
