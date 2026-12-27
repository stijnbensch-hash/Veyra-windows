package com.veyra.windows.data.podcast

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PodcastFeedParserTest {
    private val sample = """
        <?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
        <channel>
          <title>Test &amp; Zo</title>
          <description>&lt;p&gt;Een &lt;b&gt;podcast&lt;/b&gt; over nieuws&lt;/p&gt;</description>
          <itunes:author>De Maker</itunes:author>
          <itunes:image href="https://example.com/cover.jpg"/>
          <itunes:category text="Nieuws"/>
          <itunes:category text="Nieuws"><itunes:category text="Binnenland"/></itunes:category>
          <itunes:explicit>no</itunes:explicit>
          <item>
            <title>Afl 1</title>
            <guid>ep-1</guid>
            <description>Eerste aflevering</description>
            <pubDate>Wed, 02 Dec 2026 10:00:00 +0000</pubDate>
            <itunes:duration>1:02:05</itunes:duration>
            <enclosure url="https://cdn.example.com/1.mp3" type="audio/mpeg"/>
          </item>
          <item>
            <title>Afl 2 video</title>
            <guid>ep-2</guid>
            <pubDate>Thu, 03 Dec 2026 10:00:00 +0000</pubDate>
            <itunes:duration>3725</itunes:duration>
            <itunes:explicit>yes</itunes:explicit>
            <enclosure url="https://cdn.example.com/2.mp4" type="video/mp4"/>
            <itunes:image href="https://example.com/ep2.jpg"/>
          </item>
          <item>
            <title>Geen media</title>
            <enclosure url="https://cdn.example.com/notities.txt" type="text/plain"/>
          </item>
        </channel>
        </rss>
    """.trimIndent().toByteArray()

    @Test
    fun leestKanaalEnAfleveringen() {
        val feed = assertNotNull(PodcastFeedParser.parse(sample, "https://example.com/rss"))
        assertEquals("Test & Zo", feed.podcast.title)
        assertEquals("De Maker", feed.podcast.author)
        assertEquals("Een podcast over nieuws", feed.podcast.summary)
        assertEquals("https://example.com/cover.jpg", feed.podcast.artworkUrl)
        assertEquals(listOf("Nieuws", "Binnenland"), feed.podcast.categories)
        assertTrue(feed.podcast.hasVideo)
        assertEquals(listOf("ep-2", "ep-1"), feed.episodes.map { it.id })
        val video = feed.episodes[0]
        assertTrue(video.isVideo)
        assertTrue(video.isExplicit)
        assertEquals(3725L, video.duration)
        assertEquals("https://example.com/ep2.jpg", video.artworkUrl)
        assertEquals(Instant.parse("2026-12-03T10:00:00Z").toEpochMilli(), video.published)
        val first = feed.episodes[1]
        assertFalse(first.isVideo)
        assertFalse(first.isExplicit)
        assertEquals(3725L, first.duration)
        assertEquals(Instant.parse("2026-12-02T10:00:00Z").toEpochMilli(), first.published)
        assertEquals("https://cdn.example.com/1.mp3", first.mediaUrl)
    }

    @Test
    fun foutHalverwegeBewaartWatErAlStond() {
        val kapot = """
            <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
            <channel><title>Half</title>
            <item><title>Een</title><guid>a</guid><enclosure url="https://example.com/a.mp3" type="audio/mpeg"/></item>
            <item><title>Twee</title><guid>b</guid><enclosure url="https://example.com/b.mp3" type="audio/mpeg"/>
        """.trimIndent().toByteArray()
        val feed = assertNotNull(PodcastFeedParser.parse(kapot, "https://example.com/rss"))
        assertEquals("Half", feed.podcast.title)
        assertEquals(listOf("a"), feed.episodes.map { it.id })
    }

    @Test
    fun geenFeedOfGeenAfleveringenGeeftNull() {
        assertNull(PodcastFeedParser.parse("<html><body>geen feed</body></html>".toByteArray(), "https://example.com"))
        assertNull(PodcastFeedParser.parse("<rss><channel><title>Leeg</title></channel></rss>".toByteArray(), "https://example.com"))
    }

    @Test
    fun duurInSecondenMinutenEnUren() {
        assertEquals(3725L, PodcastFeedParser.duration("3725"))
        assertEquals(3725L, PodcastFeedParser.duration("62:05"))
        assertEquals(3725L, PodcastFeedParser.duration("1:02:05"))
        assertEquals(90L, PodcastFeedParser.duration("1:30"))
        assertNull(PodcastFeedParser.duration(""))
        assertNull(PodcastFeedParser.duration("0"))
        assertNull(PodcastFeedParser.duration("-5"))
        assertNull(PodcastFeedParser.duration("1:2:3:4"))
        assertNull(PodcastFeedParser.duration("abc"))
    }

    @Test
    fun datumsInVeelVoorkomendeVormen() {
        assertEquals(Instant.parse("2026-12-02T10:00:00Z").toEpochMilli(), PodcastFeedParser.date("Wed, 02 Dec 2026 10:00:00 +0000"))
        assertEquals(Instant.parse("2026-12-02T10:00:00Z").toEpochMilli(), PodcastFeedParser.date("2026-12-02T10:00:00Z"))
        assertNotNull(PodcastFeedParser.date("02 Dec 2026 10:00:00 GMT"))
        assertNull(PodcastFeedParser.date(""))
        assertNull(PodcastFeedParser.date("gisteren"))
    }

    @Test
    fun webadresEnSoortenMedia() {
        assertEquals("https://a.be/rss", PodcastFeedParser.webUrl("  https://a.be/rss  "))
        assertEquals("http://a.be/rss", PodcastFeedParser.webUrl("http://a.be/rss"))
        assertNull(PodcastFeedParser.webUrl("ftp://a.be/rss"))
        assertNull(PodcastFeedParser.webUrl("javascript:alert(1)"))
        assertNull(PodcastFeedParser.webUrl(null))
        assertTrue(PodcastFeedParser.isPlayable("audio/mpeg", "https://a/x"))
        assertTrue(PodcastFeedParser.isPlayable("", "https://a/x.ogg"))
        assertFalse(PodcastFeedParser.isPlayable("text/plain", "https://a/x.txt"))
        assertTrue(PodcastFeedParser.isVideo("video/mp4", "https://a/x"))
        assertTrue(PodcastFeedParser.isVideo("", "https://a/x.mp4?token=1"))
        assertFalse(PodcastFeedParser.isVideo("audio/mpeg", "https://a/x.mp3"))
        assertFalse(PodcastFeedParser.isVideo("", "https://a/x.mp3"))
    }

    @Test
    fun beschrijvingWordtPlatteTekst() {
        assertEquals("Regel een\nRegel twee", PodcastFeedParser.plainText("Regel een<br/>Regel twee"))
        assertEquals("A & B < C", PodcastFeedParser.plainText("<p>A &amp; B &lt; C</p>"))
        assertEquals("Een nieuwsbericht", PodcastFeedParser.plainText("<div>Een <b>nieuws</b>bericht</div>"))
        assertEquals("a\nb", PodcastFeedParser.plainText("a</p><p>b"))
    }
}
