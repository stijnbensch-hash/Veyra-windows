package com.veyra.windows.data.podcast

import com.veyra.windows.data.credential.FileSecretVault
import com.veyra.windows.data.credential.SecretKeys
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

class PodcastStoreTest {
    private val now = Instant.parse("2026-12-27T12:00:00Z").toEpochMilli()
    private val day = 86_400_000L

    private fun rfc1123(ms: Long): String =
        DateTimeFormatter.RFC_1123_DATE_TIME.withZone(ZoneId.of("GMT")).format(Instant.ofEpochMilli(ms))

    private fun feedXml(
        title: String,
        guid: String,
        episodeTitle: String = "Afl $guid",
        published: Long = now - day,
    ) = """
        <?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
        <channel>
          <title>$title</title>
          <itunes:author>Maker</itunes:author>
          <item>
            <title>$episodeTitle</title>
            <guid>$guid</guid>
            <pubDate>${rfc1123(published)}</pubDate>
            <itunes:duration>120</itunes:duration>
            <enclosure url="https://cdn.example.com/$guid.mp3" type="audio/mpeg"/>
          </item>
        </channel>
        </rss>
    """.trimIndent()

    private class Server(var body: String, var code: Int = 200) {
        var requests = 0
        val urls = ArrayList<String>()
        val client: OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
            requests++
            val request = chain.request()
            urls += request.url.toString()
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code == 200) "OK" else "Fout")
                .body(body.toResponseBody("application/rss+xml".toMediaType()))
                .build()
        }.build()
    }

    private fun tempDir(): Path = Files.createTempDirectory("veyra-podcast")

    private fun store(
        dir: Path,
        server: Server,
        vault: FileSecretVault = FileSecretVault(dir.resolve("secrets.json")),
    ) = PodcastStore(
        path = dir.resolve("podcasts.json"),
        cacheDir = dir.resolve("cache"),
        vault = vault,
        client = server.client,
        clock = { now },
    )

    @Test
    fun abonnerenEnDubbelAbonneren() = runBlocking {
        val dir = tempDir()
        val server = Server(feedXml("Mijn Podcast", "a1"))
        val store = store(dir, server)
        val podcast = store.subscribe("feed://example.com/rss")
        assertEquals("Mijn Podcast", podcast.title)
        assertEquals("https://example.com/rss", podcast.feedUrl)
        assertEquals(listOf("https://example.com/rss"), server.urls)
        assertEquals(1, store.state.value.podcasts.size)
        assertFailsWith<PodcastException> { store.subscribe("https://example.com/rss") }
        assertEquals(1, server.requests)
        assertEquals("Dat is geen geldig webadres.", assertFailsWith<PodcastException> { store.subscribe("geen adres") }.message)
        assertTrue(Files.exists(dir.resolve("cache")))
    }

    @Test
    fun abonnementenEnVoortgangBlijvenBewaard() = runBlocking {
        val dir = tempDir()
        val server = Server(feedXml("Bewaard", "a1"))
        val first = store(dir, server)
        val podcast = first.subscribe("https://example.com/rss")
        val episode = first.episodes(podcast).first()
        first.record(episode, podcast.id, 50, 120)
        first.enqueue(episode, podcast.id)
        first.setOrder(PodcastOrder.Oldest, podcast.id)
        first.setAutoplay(false)
        first.setSpeed(1.2f)
        first.toggleProvider("VRT")

        val second = store(dir, server)
        val library = second.state.value
        assertEquals("Bewaard", library.podcasts.single().title)
        assertEquals(50L, library.progress(podcast.id, episode.id)?.position)
        assertFalse(library.progress(podcast.id, episode.id)!!.completed)
        assertEquals(episode.id, library.queue.single().episode.id)
        assertNull(library.queue.single().episode.summary)
        assertEquals(PodcastOrder.Oldest, library.order(podcast.id))
        assertFalse(library.autoplay)
        assertEquals(1.2f, library.speed)
        assertEquals(listOf("VRT"), library.providers)
    }

    @Test
    fun sleutelVanPodcastIndexStaatInDeKluisEnNietInHetBestand() {
        val dir = tempDir()
        val vault = FileSecretVault(dir.resolve("secrets.json"))
        val server = Server(feedXml("X", "a1"))
        val store = store(dir, server, vault)
        store.setAutoplay(false)
        assertFalse(store.indexConfigured)
        store.savePodcastIndex(" key-abc123 ", " secret-xyz789 ")
        assertTrue(store.indexConfigured)
        assertEquals("key-abc123", store.podcastIndexKey())
        assertEquals("secret-xyz789", store.podcastIndexSecret())
        assertEquals("key-abc123", vault.get(SecretKeys.PODCAST_INDEX_KEY))
        val stored = Files.readString(dir.resolve("podcasts.json"))
        assertFalse(stored.contains("key-abc123"))
        assertFalse(stored.contains("secret-xyz789"))
        store.savePodcastIndex("", "")
        assertFalse(store.indexConfigured)
        assertNull(vault.get(SecretKeys.PODCAST_INDEX_KEY))
    }

    @Test
    fun afgelopenEnVoortgangWissen() = runBlocking {
        val dir = tempDir()
        val server = Server(feedXml("Voortgang", "a1"))
        val store = store(dir, server)
        val podcast = store.subscribe("https://example.com/rss")
        val episode = store.episodes(podcast).first()
        store.record(episode, podcast.id, 95, 100)
        assertTrue(store.state.value.progress(podcast.id, episode.id)!!.completed)
        assertTrue(store.state.value.isHeard(episode, podcast.id))
        var stopped: Pair<String, String>? = null
        store.onResetProgress = { feedId, episodeId -> stopped = feedId to episodeId }
        store.resetProgress(episode, podcast.id)
        assertEquals(podcast.id to episode.id, stopped)
        val reset = store.state.value.progress(podcast.id, episode.id)!!
        assertEquals(0L, reset.position)
        assertFalse(reset.completed)
        assertFalse(store.state.value.isHeard(episode, podcast.id))
    }

    @Test
    fun wachtrijWerktAlsFifoEnIsBeperkt() = runBlocking {
        val dir = tempDir()
        val server = Server(feedXml("Wachtrij", "a1"))
        val store = store(dir, server)
        val podcast = store.subscribe("https://example.com/rss")
        val episode = store.episodes(podcast).first()
        val second = episode.copy(id = "a2")
        store.enqueue(episode, podcast.id)
        store.enqueue(episode, podcast.id)
        store.enqueue(second, podcast.id)
        assertEquals(2, store.state.value.queue.size)
        assertTrue(store.isQueued(podcast.id, episode.id))
        val next = assertNotNull(store.takeNextQueued())
        assertEquals(podcast.id, next.first.id)
        assertEquals(episode.id, next.second.id)
        assertEquals(listOf("a2"), store.state.value.queue.map { it.episode.id })
        assertFalse(store.isQueued(podcast.id, episode.id))
        store.dequeue(podcast.id, "a2")
        assertNull(store.takeNextQueued())
        for (i in 1..120) store.enqueue(episode.copy(id = "e$i"), podcast.id)
        assertEquals(PodcastRules.QUEUE_LIMIT, store.state.value.queue.size)
    }

    @Test
    fun markeerTotHierBeluisterd() = runBlocking {
        val dir = tempDir()
        val server = Server(feedXml("Merken", "a1"))
        val store = store(dir, server)
        val podcast = store.subscribe("https://example.com/rss")
        val episode = store.episodes(podcast).first()
        val later = episode.copy(id = "a2", published = episode.published!! + day)
        store.enqueue(episode, podcast.id)
        store.enqueue(later, podcast.id)
        store.markHeard(episode, podcast.id)
        assertTrue(store.state.value.isHeard(episode, podcast.id))
        assertFalse(store.state.value.isHeard(later, podcast.id))
        assertEquals(listOf("a2"), store.state.value.queue.map { it.episode.id })
        val older = episode.copy(id = "a0", published = episode.published - day)
        assertTrue(store.state.value.isHeard(older, podcast.id))
        val withoutDate = PodcastEpisode(id = "z", title = "Z", mediaUrl = "https://cdn/z.mp3")
        store.markHeard(withoutDate, podcast.id)
        assertTrue(store.state.value.isHeard(withoutDate, podcast.id))
    }

    @Test
    fun nieuwOphalenEnDaarnaUitDeBewaardeFeed() = runBlocking {
        val dir = tempDir()
        val server = Server(feedXml("Nieuw", "a1"))
        val store = store(dir, server)
        val podcast = store.subscribe("https://example.com/rss")
        assertEquals(1, server.requests)
        // Tweede keer binnen het half uur gebruikt de bewaarde feed.
        assertEquals(1, store.episodes(podcast).size)
        assertEquals(1, server.requests)
        // Een verse feed wordt niet meteen opnieuw gedownload; de rij komt uit wat al binnen is.
        store.refreshNew(force = false)
        assertEquals(1, server.requests)
        assertEquals(listOf("a1"), store.state.value.fresh.map { it.episode.id })
        assertFalse(store.state.value.refreshingNew)
        store.refreshNew(force = false)
        assertEquals(1, server.requests)
        store.refreshNew(force = true)
        assertEquals(2, server.requests)
        val episode = store.episodes(podcast).first()
        store.markHeard(episode, podcast.id)
        assertTrue(store.state.value.fresh.isEmpty())
    }

    @Test
    fun kapotteFeedValtTerugOpDeLaatstBewaardeStand() = runBlocking {
        val dir = tempDir()
        val server = Server(feedXml("Terugval", "a1"))
        val store = store(dir, server)
        val podcast = store.subscribe("https://example.com/rss")
        val known = store.episodes(podcast)
        server.code = 500
        val fallback = store.episodes(podcast, force = true)
        assertEquals(known.map { it.id }, fallback.map { it.id })
        // Ook zonder geheugen (nieuwe winkel) komt de bewaarde feed van schijf.
        val fresh = store(dir, server)
        assertEquals(listOf("a1"), fresh.knownEpisodes(podcast.id).map { it.id })
    }

    @Test
    fun opzeggenWistAllesVanDiePodcast() = runBlocking {
        val dir = tempDir()
        val server = Server(feedXml("Weg", "a1"))
        val store = store(dir, server)
        val podcast = store.subscribe("https://example.com/rss")
        val episode = store.episodes(podcast).first()
        store.record(episode, podcast.id, 20, 100)
        store.enqueue(episode, podcast.id)
        store.markHeard(episode, podcast.id)
        store.setOrder(PodcastOrder.Unheard, podcast.id)
        store.refreshNew(force = true)
        assertTrue(Files.list(dir.resolve("cache")).use { it.findAny().isPresent })
        store.unsubscribe(podcast)
        val library = store.state.value
        assertTrue(library.podcasts.isEmpty())
        assertTrue(library.progress.isEmpty())
        assertTrue(library.queue.isEmpty())
        assertTrue(library.marks.isEmpty())
        assertTrue(library.fresh.isEmpty())
        assertFalse(Files.list(dir.resolve("cache")).use { it.findAny().isPresent })
        // Na opnieuw abonneren begint het schoon.
        val again = store.subscribe("https://example.com/rss")
        assertTrue(store.state.value.progress.isEmpty())
        assertEquals(PodcastOrder.Newest, store.state.value.order(again.id))
    }

    @Test
    fun aanbiedersVolgenEnSnelheid() = runBlocking {
        val dir = tempDir()
        val server = Server(feedXml("Aanbieder", "a1"))
        val store = store(dir, server)
        store.toggleProvider("VRT")
        store.toggleProvider("vrt")
        assertTrue(store.state.value.providers.isEmpty())
        for (i in 1..12) store.toggleProvider("Aanbieder $i")
        assertEquals(PodcastStore.PROVIDER_LIMIT, store.state.value.providers.size)
        store.toggleProvider("aanbieder 1")
        assertFalse(store.state.value.follows("Aanbieder 1"))
        store.setSpeed(1.2f)
        assertEquals(1.2f, store.state.value.speed)
        store.setSpeed(1.3f)
        assertEquals(1.2f, store.state.value.speed)
    }

    @Test
    fun snelSpelenKiestLaatsteOfWachtrijOfEerstvolgende() = runBlocking {
        val dir = tempDir()
        val server = Server(feedXml("Snel", "a1"))
        val store = store(dir, server)
        val podcast = store.subscribe("https://example.com/rss")
        val episode = store.episodes(podcast).first()
        // Niets beluisterd: pakt de eerste onbeluisterde.
        val first = assertNotNull(store.quickPlay())
        assertEquals("a1", first.second.id)
        // Begonnen aan a1: "verder spelen" gaat daar verder.
        store.record(episode, podcast.id, 30, 120)
        val resumed = assertNotNull(store.quickPlay())
        assertEquals("a1", resumed.second.id)
        // Afgelopen: niets anders onbeluisterd.
        store.record(episode, podcast.id, 118, 120)
        assertNull(store.quickPlay())
        // Wachtrij gaat voor de eerste onbeluisterde van dezelfde podcast.
        val queued = episode.copy(id = "wacht")
        store.setCompleted(false, episode, podcast.id)
        store.enqueue(queued, podcast.id)
        val fromQueue = assertNotNull(store.quickPlay())
        assertEquals("wacht", fromQueue.second.id)
        assertTrue(store.state.value.queue.isEmpty())
    }
}
