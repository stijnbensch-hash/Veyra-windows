package com.veyra.windows.data.mdblist

import com.sun.net.httpserver.HttpServer
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.credential.FileSecretVault
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MdbScoresTest {
    @Test
    fun scoresPerBronWordenZoAlsBijAppleOmgezet() {
        val json = """
            {"ratings":[
              {"source":"imdb","value":8.1,"score":81},
              {"source":"tmdb","value":7.9,"score":79},
              {"source":"trakt","score":74},
              {"source":"tomatoes","value":94.0},
              {"source":"tomatoesaudience","score":88},
              {"source":"metacritic","value":76},
              {"source":"letterboxd","value":4.1},
              {"source":"myanimelist","score":84},
              {"source":"onbekend","value":5}
            ]}
        """.trimIndent()
        val scores = MdbListClient.parseScores(json)
        assertNotNull(scores)
        assertEquals(8.1, scores.imdb)
        assertEquals(7.9, scores.tmdb)
        assertEquals(7.4, scores.trakt)
        assertEquals(94, scores.tomatometer)
        assertEquals(88, scores.popcornmeter)
        assertEquals(76, scores.metacritic)
        assertEquals(4.1, scores.letterboxd)
        assertEquals(8.4, scores.mal)
        assertFalse(scores.isEmpty)
        assertEquals(
            listOf("IMDb 8.1", "RT 94%", "Popcorn 88%", "Metacritic 76", "Letterboxd 4.1", "Trakt 7.4", "TMDB 7.9", "MAL 8.4"),
            scores.chips,
        )
    }

    @Test
    fun foutVeldOfLeegAntwoordGeeftGeenScores() {
        assertNull(MdbListClient.parseScores("""{"error":"Invalid API key"}"""))
        assertNull(MdbListClient.parseScores("geen json"))
        val empty = MdbListClient.parseScores("""{"ratings":[]}""")
        assertNotNull(empty)
        assertTrue(empty.isEmpty)
        assertTrue(empty.chips.isEmpty())
        assertTrue(MdbScores().isEmpty)
    }

    @Test
    fun lijstenLezenUitArrayOfLosObject() {
        val many = MdbListClient.parseLists(
            """[{"id":12,"name":"Sci-fi","user_name":"alice","mediatype":"movie","items":40},{"id":13,"slug":"top-2026"}]""",
        )
        assertEquals(2, many.size)
        assertEquals(MdbShelfList(12, "Sci-fi", "alice", "movie", 40), many[0])
        assertEquals("alice · 40 titels", many[0].detail)
        assertEquals("top-2026", many[1].name)
        val one = MdbListClient.parseLists("""{"id":14,"name":"Series"}""")
        assertEquals(listOf(MdbShelfList(14, "Series")), one)
        // Zonder geldig nummer is het geen lijst.
        assertTrue(MdbListClient.parseLists("""[{"name":"geen id"}]""").isEmpty())
        assertTrue(MdbListClient.parseLists("kapot").isEmpty())
    }

    @Test
    fun itemsLezenFilmsEnSeriesOfEenLosseArray() {
        val objectText = """
            {"movies":[{"title":"Dune","tmdb_id":438631,"imdb_id":"tt1160419","release_year":2021}],
             "shows":[{"title":"Dark","tmdb_id":70523,"release_year":2017}]}
        """.trimIndent()
        val items = MdbListClient.parseItems(objectText)
        assertEquals(2, items.size)
        assertEquals(MdbListEntry("Dune", 438631, "tt1160419", 2021, false), items[0])
        assertEquals(MdbListEntry("Dark", 70523, null, 2017, true), items[1])
        val movie = items[0].toCatalogItem()
        assertNotNull(movie)
        assertEquals(MediaKind.Movie, movie.kind)
        assertEquals(438631, movie.id)
        assertEquals("2021", movie.year)
        assertNull(items[1].copy(tmdbId = 0).toCatalogItem())

        val arrayText = """[{"title":"Serie","tmdb_id":9,"mediatype":"show"},{"title":"Film","tmdb_id":10,"mediatype":"movie"}]"""
        val loose = MdbListClient.parseItems(arrayText)
        assertEquals(listOf(true, false), loose.map { it.isSeries })
        assertTrue(MdbListClient.parseItems("""{"movies":[{"title":"Zonder id"}]}""").isEmpty())
    }
}

class MdbListClientTest {
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
    private val base: String get() = "http://127.0.0.1:${server.address.port}"
    private val paths = ArrayList<String>()
    private val queries = ArrayList<String>()
    private var routed = false
    private var now = 1_000_000L
    private var scoreCalls = 0

    @AfterTest
    fun opruimen() {
        server.stop(0)
    }

    private fun route(handler: (path: String, query: String) -> Pair<Int, String>) {
        if (routed) server.removeContext("/")
        routed = true
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val query = exchange.requestURI.query.orEmpty()
            paths += path
            queries += query
            val (code, text) = handler(path, query)
            val bytes = text.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private fun client() = MdbListClient(
        scoresBase = "$base/api/".toHttpUrl(),
        apiBase = base.toHttpUrl(),
        clock = { now },
    )

    @Test
    fun scoresWordenGevraagdBewaardEnEenFoutPauzeertEven() {
        route { path, query ->
            scoreCalls += 1
            if (path.endsWith("/429")) {
                429 to "{}"
            } else {
                assertTrue(query.contains("apikey=key"))
                assertTrue(query.contains("tm=438631"))
                assertTrue(query.contains("m=movie"))
                200 to """{"ratings":[{"source":"imdb","value":8.1}]}"""
            }
        }
        val client = client()
        // Lege sleutel vraagt niets.
        assertNull(client.scores("  ", 438631, true))
        assertTrue(paths.isEmpty())
        val first = client.scores("key", 438631, true)
        assertNotNull(first)
        assertEquals(8.1, first.imdb)
        val second = client.scores("key", 438631, true)
        assertEquals(first, second)
        assertEquals(1, scoreCalls, "de tweede keer komt uit de bewaarde scores")

        // Een weigering (429/401/402/403) pauzeert alle aanvragen een half uur.
        route { _, _ -> 429 to "{}" }
        assertNull(client.scores("key", 999, false))
        val callsAfterPause = paths.size
        now += 10 * 60_000L
        assertNull(client.scores("key", 123, false))
        assertEquals(callsAfterPause, paths.size, "tijdens de pauze wordt er niets gevraagd")
        now += 30 * 60_000L
        route { _, _ -> 200 to """{"ratings":[{"source":"imdb","value":7.0}]}""" }
        assertEquals(7.0, client.scores("key", 123, false)?.imdb)
    }

    @Test
    fun lijstenZoekenEnItemsOphalen() {
        route { path, _ ->
            when {
                path == "/lists/user" -> 200 to """[{"id":1,"name":"Mijn lijst"}]"""
                path == "/lists/top" -> 200 to """[{"id":2,"name":"Populair"}]"""
                path == "/lists/search" -> 200 to """[{"id":3,"name":"Gevonden"}]"""
                path == "/lists/42" -> 200 to """{"id":42,"name":"Op nummer"}"""
                path == "/lists/alice/scifi" -> 200 to """{"id":43,"name":"Via link"}"""
                path == "/lists/42/items" -> 200 to """{"movies":[{"title":"Dune","tmdb_id":438631}]}"""
                else -> 404 to "{}"
            }
        }
        val client = client()
        assertEquals("Mijn lijst", client.myLists("key").single().name)
        assertEquals("Populair", client.topLists("key").single().name)
        assertEquals("Gevonden", client.search("key", "scifi").single().name)
        assertTrue(queries.any { it.contains("query=scifi") })
        assertEquals("Op nummer", client.resolve("key", "42")?.name)
        assertEquals("Via link", client.resolve("key", "https://mdblist.com/lists/alice/scifi")?.name)
        assertEquals("Via link", client.resolve("key", "mdblist.com/lists/alice/scifi")?.name)
        // Een andere host of een verkeerde link is geen MDBList-lijst.
        assertNull(client.resolve("key", "https://example.com/lists/alice/scifi"))
        assertNull(client.resolve("key", "https://mdblist.com/lists/alice"))
        assertNull(client.resolve("key", "  "))
        val items = client.items("key", 42)
        assertEquals("Dune", items.single().title)
        assertTrue(queries.last().contains("limit=100"))
    }
}

class MdbListStoreTest {
    private val tempDir: Path = Files.createTempDirectory("veyra-mdblist-test")

    @AfterTest
    fun opruimen() {
        tempDir.toFile().deleteRecursively()
    }

    private fun store(vault: FileSecretVault? = null): MdbListStore = MdbListStore(
        path = tempDir.resolve("mdblist.json"),
        vault = vault ?: FileSecretVault(tempDir.resolve("secrets.json")),
    )

    @Test
    fun sleutelStaatInDeKluisEnLijstenInHetBestand() {
        val vault = FileSecretVault(tempDir.resolve("secrets.json"))
        val store = store(vault)
        assertNull(store.apiKey())
        store.saveApiKey(" mijn-sleutel ")
        assertEquals("mijn-sleutel", store.apiKey())
        val lists = (1..12).map { MdbShelfList(it, "Lijst $it") }
        store.saveLists(lists + lists.first())
        assertEquals(MdbListStore.MAX_LISTS, store.lists().size)
        assertEquals(lists.take(8).map { it.id }, store(vault).lists().map { it.id })
        val saved = Files.readString(tempDir.resolve("mdblist.json"))
        assertFalse(saved.contains("mijn-sleutel"))
        store.clear()
        assertNull(store.apiKey())
        assertTrue(store.lists().isEmpty())
    }
}

class MdbListControllerTest {
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
    private val base: String get() = "http://127.0.0.1:${server.address.port}"
    private val tempDir: Path = Files.createTempDirectory("veyra-mdblistcontroller-test")
    private val paths = ArrayList<String>()
    private var topResponse = """[{"id":2,"name":"Populair"}]"""

    @AfterTest
    fun opruimen() {
        server.stop(0)
        tempDir.toFile().deleteRecursively()
    }

    private fun route() {
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            paths += path
            val text = when (path) {
                "/lists/top" -> topResponse
                "/lists/user" -> """[{"id":1,"name":"Mijn lijst"}]"""
                else -> "[]"
            }
            val bytes = text.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(if (path.startsWith("/lists")) 200 else 404, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private fun controller(store: MdbListStore) = MdbListController(
        store = store,
        client = MdbListClient(scoresBase = "$base/api/".toHttpUrl(), apiBase = base.toHttpUrl()),
    )

    @Test
    fun ongeldigeSleutelWordtNietBewaardEnGeldigeSleutelWel() {
        route()
        val store = MdbListStore(tempDir.resolve("mdblist.json"), FileSecretVault(tempDir.resolve("secrets.json")))
        val controller = controller(store)
        runBlocking {
            controller.saveKey("  ")
            assertNull(store.apiKey())
            assertTrue(controller.message.orEmpty().contains("zonder spaties"))
            controller.saveKey("key met spatie")
            assertNull(store.apiKey())
            topResponse = "[]"
            controller.saveKey("key")
            assertFalse(controller.hasKey)
            assertTrue(controller.message.orEmpty().contains("accepteert deze sleutel niet"))
            topResponse = """[{"id":2,"name":"Populair"}]"""
            controller.saveKey("key")
        }
        assertTrue(controller.hasKey)
        assertEquals("key", store.apiKey())
        assertEquals("MDBList is verbonden.", controller.message)
    }

    @Test
    fun lijstenKiezenTonenEnVerwijderenMetMaximaalAcht() {
        route()
        val store = MdbListStore(tempDir.resolve("mdblist.json"), FileSecretVault(tempDir.resolve("secrets.json")))
        store.saveApiKey("key")
        val controller = controller(store)
        runBlocking {
            controller.showMine()
            assertEquals("Mijn lijsten", controller.choicesTitle)
            assertEquals(listOf("Mijn lijst"), controller.choices?.map { it.name })
            controller.closeChoices()
            (1..9).forEach { controller.add(MdbShelfList(it, "Lijst $it")) }
        }
        assertEquals(8, controller.lists.size)
        assertEquals(8, store.lists().size)
        assertTrue(controller.message.orEmpty().contains("maximaal 8"))
        controller.remove(1)
        assertEquals(7, controller.lists.size)
        assertFalse(controller.lists.any { it.id == 1 })
        controller.add(MdbShelfList(2, "Populair"))
        assertTrue(controller.message.orEmpty().contains("staat al op Home"))
        controller.removeKey()
        assertFalse(controller.hasKey)
        assertTrue(controller.lists.isEmpty())
        assertNull(store.apiKey())
    }
}
