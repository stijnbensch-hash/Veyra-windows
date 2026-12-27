package com.veyra.windows.data.podcast

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

class PodcastSearchTest {
    private val key = "key"
    private val secret = "secret"
    private val time = "1700000000"
    private val now = 1_700_000_000_000L

    private fun result(feed: String, title: String = feed, author: String? = null, language: String? = null, id: Long = 0) =
        PodcastSearchResult(feedUrl = feed, title = title, author = author, artworkUrl = null, language = language, indexId = id)

    @Test
    fun autorisatieIsDeSha1VanSleutelGeheimEnTijd() {
        val client = PodcastSearchClient(keyProvider = { key }, secretProvider = { secret }, clock = { now })
        assertEquals("abaf71c02050c31e4d4e6b08c1625173af0445ba", client.authorization(key, secret, time))
        assertTrue(client.isAvailable)
        assertFalse(PodcastSearchClient(keyProvider = { "" }, secretProvider = { secret }).isAvailable)
        assertFalse(PodcastSearchClient(keyProvider = { key }, secretProvider = { " " }).isAvailable)
    }

    @Test
    fun talenVoorDeZoekdienst() {
        val client = PodcastSearchClient({ key }, { secret })
        assertEquals("nl,nl-be,nl-nl", client.languages(Locale("nl", "BE")))
        assertEquals("en,en-us,en-gb", client.languages(Locale.US))
        assertEquals("de,de-de", client.languages(Locale.GERMANY))
        assertEquals("en,en-us,en-gb", client.languages(Locale.ROOT))
    }

    @Test
    fun aanbiedersPerTaal() {
        val client = PodcastSearchClient({ key }, { secret })
        assertEquals("VRT", client.providers(Locale("nl", "BE")).first())
        assertTrue("NPO" in client.providers(Locale("nl", "NL")))
        assertTrue("VRT" in client.providers(Locale("nl", "NL")))
        assertEquals("RTBF", client.providers(Locale("fr", "BE")).first())
        assertTrue("BBC" in client.providers(Locale.UK))
        assertTrue("ARD" in client.providers(Locale.GERMANY))
    }

    @Test
    fun alleenEchteUitgavenVanDeAanbieder() {
        val client = PodcastSearchClient({ key }, { secret })
        val results = listOf(
            result("a", author = "VRT NWS"),
            result("b", author = "VRTMAX"),
            result("c", title = "De VRT podcast"),
            result("d", author = "Iemand anders", title = "Over VRT"),
        )
        val byAuthor = client.publishedBy("VRT", results)
        assertEquals(listOf("a"), byAuthor.map { it.feedUrl })
        val noAuthorMatch = listOf(
            result("b", author = "VRTMAX"),
            result("c", title = "De VRT podcast"),
        )
        assertEquals(listOf("c"), client.publishedBy("VRT", noAuthorMatch).map { it.feedUrl })
        assertTrue(client.publishedBy("VRT", emptyList()).isEmpty())
    }

    @Test
    fun resultatenLezenEnDeTaalVanHetToestelEerst() {
        val client = PodcastSearchClient({ key }, { secret })
        val body = """
            {"feeds":[
              {"id":2,"url":"https://b.be/rss","title":"B","author":"","image":"https://b.be/img.jpg","language":"en-us"},
              {"id":1,"url":"https://a.be/rss","title":"A","author":"Maker","artwork":"https://a.be/art.jpg","language":"nl-be"},
              {"id":3,"url":"ftp://fout/rss","title":"Fout"},
              {"id":4,"url":"https://c.be/rss","title":""}
            ]}
        """.trimIndent()
        val results = client.results(body, Locale("nl", "BE"))
        assertEquals(listOf("a.be", "b.be"), results.map { it.feedUrl.substringAfter("https://").substringBefore("/") })
        val first = results[0]
        assertEquals(1L, first.indexId)
        assertEquals("Maker", first.author)
        assertEquals("https://a.be/art.jpg", first.artworkUrl)
        assertEquals("nl-be", first.language)
        assertEquals("https://b.be/img.jpg", results[1].artworkUrl)
        assertTrue(client.results("geen json", Locale.US).isEmpty())
    }

    @Test
    fun afleveringenVanAanbiedersLezen() {
        val client = PodcastSearchClient({ key }, { secret })
        val shows = listOf(result("https://vrt.be/rss", "VRT NWS", id = 9))
        val body = """
            {"items":[
              {"feedId":9,"guid":"g1","title":"Afl","enclosureUrl":"https://cdn/a.mp4","enclosureType":"video/mp4",
               "datePublished":1700000000,"duration":300,"explicit":1,"image":"https://cdn/a.jpg"},
              {"feedId":8,"guid":"x","title":"Onbekend","enclosureUrl":"https://cdn/b.mp3"},
              {"feedId":9,"guid":"y","title":"Geen adres","enclosureUrl":"ftp://c.mp3"}
            ]}
        """.trimIndent()
        val items = client.providerItems(body, shows)
        assertEquals(1, items.size)
        val item = items.single()
        assertEquals("VRT NWS", item.show.title)
        assertEquals("Afl", item.episode.title)
        assertTrue(item.episode.isVideo)
        assertEquals(1_700_000_000_000L, item.episode.published)
        assertEquals("https://cdn/a.jpg", item.episode.artworkUrl)
        assertTrue(item.episode.isExplicit)
        assertEquals(300L, item.episode.duration)
        assertTrue(client.providerItems("{}", shows).isEmpty())
    }

    @Test
    fun aanbiederMixHoogstensTweePerPodcastEnOmEnOm() {
        val client = PodcastSearchClient({ key }, { secret })
        fun item(feed: String, show: String, pub: Long) = PodcastProviderItem(
            result(feed, show),
            PodcastEpisode(id = "$show-$pub", title = "Ep", published = pub, mediaUrl = "https://cdn/$show.mp3"),
        )
        val a = listOf(item("a", "A", 500), item("a", "A", 400), item("a", "A", 300))
        val b = listOf(item("b", "B", 450))
        val mixed = client.spread(listOf(a, b), limit = 10)
        assertEquals(listOf("A-500", "B-450", "A-400"), mixed.map { it.episode.id })
        assertEquals(listOf("A-500", "B-450"), client.spread(listOf(a, b), limit = 2).map { it.episode.id })
    }

    @Test
    fun gemengdEerstDichtbijDanAlgemeen() {
        val client = PodcastSearchClient({ key }, { secret })
        val local = listOf(result("l1"), result("l2"))
        val general = listOf(result("g1"), result("l1"))
        val mixed = client.mixed(local, general, limit = 4)
        assertEquals(listOf("l1", "g1", "l2"), mixed.map { it.feedUrl })
        assertEquals(listOf("l1", "g1"), client.mixed(local, general, limit = 2).map { it.feedUrl })
    }

    @Test
    fun videoDetecterenInAfleveringen() {
        val client = PodcastSearchClient({ key }, { secret })
        assertTrue(client.hasVideoEpisode("""{"items":[{"enclosureType":"video/mp4"}]}"""))
        assertFalse(client.hasVideoEpisode("""{"items":[{"enclosureType":"audio/mpeg"}]}"""))
        assertFalse(client.hasVideoEpisode("""{"items":[]}"""))
        assertFalse(client.hasVideoEpisode("geen json"))
    }

    @Test
    fun zoekenStuurtSleutelTijdEnHandtekeningMee() = runBlocking {
        val requests = ArrayList<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request
            val body = when {
                request.url.encodedPath.endsWith("/search/byterm") ->
                    """{"feeds":[{"id":5,"url":"https://vrt.be/rss","title":"VRT NWS","author":"VRT NWS","language":"nl-be"}]}"""
                request.url.encodedPath.endsWith("/episodes/byfeedid") && request.url.queryParameter("id") == "5" ->
                    """{"items":[{"enclosureType":"video/mp4","enclosureUrl":"https://cdn/v.mp4"}]}"""
                else -> """{"items":[{"enclosureType":"audio/mpeg","enclosureUrl":"https://cdn/a.mp3"}]}"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val search = PodcastSearchClient(
            keyProvider = { key },
            secretProvider = { secret },
            localeProvider = { Locale("nl", "BE") },
            baseUrl = "https://api.example.test",
            http = client,
            clock = { now },
        )
        val results = search.search("vrt")
        assertEquals("https://vrt.be/rss", results.single().feedUrl)
        val first = requests.single()
        assertEquals("/api/1.0/search/byterm", first.url.encodedPath)
        assertEquals("vrt", first.url.queryParameter("q"))
        assertEquals("40", first.url.queryParameter("max"))
        assertEquals("key", first.header("X-Auth-Key"))
        assertEquals("1700000000", first.header("X-Auth-Date"))
        assertEquals("abaf71c02050c31e4d4e6b08c1625173af0445ba", first.header("Authorization"))

        val video = search.videoIds(results)
        assertEquals(setOf("https://vrt.be/rss"), video)
        assertEquals(2, requests.size)
        assertEquals("5", requests[1].url.queryParameter("id"))
    }

    @Test
    fun nieuweAfleveringenVanGevolgdeAanbieder() = runBlocking {
        val requests = ArrayList<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request
            val body = when {
                request.url.encodedPath.endsWith("/search/byterm") ->
                    """{"feeds":[{"id":9,"url":"https://vrt.be/rss","title":"VRT NWS","author":"VRT NWS","language":"nl-be"}]}"""
                request.url.encodedPath.endsWith("/episodes/byfeedid") ->
                    """{"items":[{"feedId":9,"guid":"g1","title":"Afl","enclosureUrl":"https://cdn/a.mp3","enclosureType":"audio/mpeg","datePublished":${now / 1000 - 3600}}]}"""
                else -> "{}"
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val search = PodcastSearchClient(
            keyProvider = { key },
            secretProvider = { secret },
            localeProvider = { Locale("nl", "BE") },
            http = client,
            clock = { now },
        )
        val items = search.newFromProviders(listOf("VRT"), limit = 5)
        assertEquals(1, items.size)
        assertEquals("Afl", items.single().episode.title)
        assertEquals("VRT NWS", items.single().show.title)
        assertEquals(2, requests.size)
        val episodesRequest = requests[1]
        assertEquals("9", episodesRequest.url.queryParameter("id"))
        assertEquals((now / 1000 - 14 * 86_400).toString(), episodesRequest.url.queryParameter("since"))
    }

    @Test
    fun zoekenZonderSleutelGeeftNetteFout() = runBlocking {
        val search = PodcastSearchClient(keyProvider = { "" }, secretProvider = { "" })
        val error = assertFailsWith<PodcastException> { search.search("iets") }
        assertEquals("Zoeken lukt nu niet.", error.message)
    }
}
