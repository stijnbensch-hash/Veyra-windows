package com.veyra.windows.data.simkl

import com.sun.net.httpserver.HttpServer
import com.veyra.windows.data.credential.FileSecretVault
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SimklModelsTest {
    @Test
    fun bibliotheekLeestFilmsSeriesEnAnime() {
        val raw = """
            {
              "movies":[{"status":"plantowatch","movie":{"title":"Dune","year":2021,"poster":"abc","ids":{"simkl":1,"tmdb":438631,"imdb":"tt1160419"}}}],
              "shows":[{"status":"watching","next_to_watch":"S02E03","show":{"title":"Dark","year":2017,"ids":{"simkl":2,"tmdb":70523}}}],
              "anime":[{"status":"watching","show":{"title":"Cowboy Bebop","ids":{"simkl":3,"tmdb":30991}}}]
            }
        """.trimIndent()
        val library = SimklLibrary.parse(raw)
        assertEquals(3, library.all.size)
        assertEquals(listOf("Dune"), library.planToWatch.map { it.displayTitle })
        assertEquals(listOf("Dark", "Cowboy Bebop"), library.watching.map { it.displayTitle })
        val dark = library.watching.first()
        assertFalse(dark.isMovie)
        assertEquals("show:2", dark.key)
        assertEquals("S02E03", dark.nextToWatch)
        assertEquals(70523L, dark.media?.ids?.tmdb)
        assertTrue(library.all.first().isMovie)
        assertEquals("movie:1", library.all.first().key)
        assertEquals(438631L, library.all.first().media?.ids?.tmdb)
    }

    @Test
    fun legeOfOngeldigeRegelsVallenAf() {
        assertTrue(SimklLibrary.parse("").all.isEmpty())
        val parsed = SimklEntry.parse(JSONObject("""{"status":"watching"}"""))
        assertNull(parsed)
        val noTitle = SimklEntry.parse(JSONObject("""{"movie":{"ids":{"tmdb":5}}}"""))
        assertNull(noTitle)
    }

    @Test
    fun tokenVervaltEnWeetOfHetMagSchrijven() {
        val now = 1_000_000L
        val token = SimklToken("A", "R", "media:read media:write", 7200, now)
        assertEquals(now + 7200_000L, token.expiresAt)
        assertFalse(token.expiresSoon(now))
        assertTrue(token.expiresSoon(now + 6300_000L))
        assertTrue(token.canWrite)
        assertFalse(SimklToken("A", "R", "media:read", 7200, now).canWrite)
        val roundTrip = SimklToken.fromStore(SimklToken.toStore(token))
        assertEquals(token.accessToken, roundTrip.accessToken)
        assertEquals(token.refreshToken, roundTrip.refreshToken)
        assertEquals(token.scope, roundTrip.scope)
        assertEquals(token.expiresIn, roundTrip.expiresIn)
        assertEquals(token.obtainedAt, roundTrip.obtainedAt)
    }

    @Test
    fun koppelcodeGebruiktDeVolledigeLinkAlsDieErIs() {
        val code = SimklDeviceCode("d", "ABCD", "https://simkl.com/pin", "https://simkl.com/pin/ABCD", 900, 5)
        assertEquals("https://simkl.com/pin/ABCD", code.activationUrl)
        assertEquals("https://simkl.com/pin", code.copy(verificationComplete = null).activationUrl)
    }
}

class SimklTitlesTest {
    @Test
    fun filmEnAfleveringKrijgenHetJuisteLichaam() {
        val movie = SimklRef(isMovie = true, tmdbId = 438631, imdbId = "tt1160419")
        val movieBody = SimklTitles.scrobbleBody(movie, 42.5)
        assertNotNull(movieBody)
        assertEquals(438631, movieBody.getJSONObject("movie").getJSONObject("ids").getInt("tmdb"))
        assertEquals("tt1160419", movieBody.getJSONObject("movie").getJSONObject("ids").getString("imdb"))
        assertEquals(42.5, movieBody.getDouble("progress"))

        val episode = SimklRef(isMovie = false, tmdbId = null, imdbId = "tt1234567", season = 2, number = 3)
        val episodeBody = SimklTitles.scrobbleBody(episode, 120.0)
        assertNotNull(episodeBody)
        assertEquals("tt1234567", episodeBody.getJSONObject("show").getJSONObject("ids").getString("imdb"))
        assertEquals(2, episodeBody.getJSONObject("episode").getInt("season"))
        assertEquals(3, episodeBody.getJSONObject("episode").getInt("number"))
        assertEquals(100.0, episodeBody.getDouble("progress"))
    }

    @Test
    fun zonderIdsOfAfleveringGeenScrobble() {
        assertNull(SimklTitles.scrobbleBody(SimklRef(true, null, null), 10.0))
        assertNull(SimklTitles.scrobbleBody(SimklRef(false, 5, null, season = 1, number = null), 10.0))
        assertFalse(SimklRef(false, 5, null, season = null, number = 2).canScrobble())
        assertTrue(SimklRef(true, 0, "tt1").canScrobble())
    }

    @Test
    fun simklRegelWordtEenCatalogusTitel() {
        val entry = SimklEntry(
            status = "plantowatch",
            userRating = null,
            nextToWatch = null,
            movie = SimklMedia("Dune", 2021, "poster123", SimklIds(1, "dune", "tt1160419", 438631, null)),
            show = null,
            addedAt = null,
        )
        val item = SimklTitles.item(entry)
        assertNotNull(item)
        assertEquals(438631, item.id)
        assertEquals("Dune", item.title)
        assertEquals("https://simkl.in/posters/poster123_m.jpg", item.posterUrlOverride)
        assertEquals("tt1160419", item.imdbId)
        // Zonder TMDB-id is de regel wel te zien maar niet te openen.
        val noTmdb = entry.copy(movie = entry.movie?.copy(ids = SimklIds(1, null, "tt1", null, null)))
        assertNull(SimklTitles.item(noTmdb))
    }
}

class SimklClientTest {
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
    private val base: String get() = "http://127.0.0.1:${server.address.port}"
    private val paths = ArrayList<String>()
    private val queries = ArrayList<String>()
    private val bodies = ArrayList<String>()
    private val auths = ArrayList<String?>()
    private var routed = false

    @AfterTest
    fun opruimen() {
        server.stop(0)
    }

    private fun route(handler: (method: String, path: String, body: String) -> Pair<Int, String>) {
        if (routed) server.removeContext("/")
        routed = true
        server.createContext("/") { exchange ->
            val body = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            val path = exchange.requestURI.path
            paths += path
            queries += exchange.requestURI.query.orEmpty()
            bodies += body
            auths += exchange.requestHeaders.getFirst("Authorization")
            val (code, text) = handler(exchange.requestMethod, path, body)
            val bytes = text.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private fun client(now: () -> Long = { 1000L }) =
        SimklClient(SimklCredentials("cid"), "test", base, clock = now)

    @Test
    fun koppelcodeVraagtMediaLezenEnSchrijvenEnParseertAntwoord() {
        route { _, path, _ ->
            assertEquals("/oauth2/device", path)
            200 to """{"device_code":"dc","user_code":"WXYZ1234","verification_uri":"https://simkl.com/pin","verification_uri_complete":"https://simkl.com/pin/WXYZ1234","expires_in":900,"interval":5}"""
        }
        val code = client().deviceCode()
        assertEquals("WXYZ1234", code.userCode)
        assertEquals("https://simkl.com/pin/WXYZ1234", code.activationUrl)
        assertEquals(900L, code.expiresIn)
        assertEquals(5L, code.interval)
        assertTrue(queries.last().contains("client_id=cid"))
        assertTrue(queries.last().contains("app-name=Veyra"))
        val form = bodies.last()
        assertTrue(form.contains("scope=media%3Aread+media%3Awrite") || form.contains("scope=media%3Aread%20media%3Awrite"))
    }

    @Test
    fun wachtenOpGoedkeuringGeeftNullEnSlowDownEnVerlopenCodeGevenEenFout() {
        val code = SimklDeviceCode("dc", "U", "https://simkl.com/pin", null, 900, 5)
        route { _, _, _ -> 400 to """{"error":"authorization_pending"}""" }
        assertNull(client().pollToken(code, 1000))
        route { _, _, _ -> 400 to """{"error":"slow_down"}""" }
        assertEquals("slow_down", assertFailsWith<SimklFailure> { client().pollToken(code, 1000) }.reason)
        route { _, _, _ -> 400 to """{"error":"expired_token"}""" }
        val expired = assertFailsWith<SimklFailure> { client().pollToken(code, 1000) }
        assertTrue(expired.message.orEmpty().contains("verlopen"))
        route { _, _, _ -> 429 to "{}" }
        assertNull(client().pollToken(code, 1000))
    }

    @Test
    fun tokenAntwoordKrijgtHetOntvangstmomentEnVerversenWerkt() {
        route { _, path, body ->
            assertEquals("/oauth2/token", path)
            assertTrue(body.contains("grant_type=refresh_token"))
            assertTrue(body.contains("refresh_token=R"))
            200 to """{"access_token":"A2","refresh_token":"R2","scope":"media:read media:write","expires_in":3600}"""
        }
        val old = SimklToken("A", "R", "media:read media:write", 7200, 500)
        val renewed = client().refresh(old, 900)
        assertEquals("A2", renewed.accessToken)
        assertEquals("R2", renewed.refreshToken)
        assertEquals(900L, renewed.obtainedAt)
        assertEquals(900 + 3600_000L, renewed.expiresAt)
        assertTrue(renewed.canWrite)
        // Zonder refresh-token is verversen niet mogelijk.
        assertFailsWith<SimklFailure> { client().refresh(old.copy(refreshToken = null), 900) }
    }

    @Test
    fun bibliotheekLeestMetBearerEnScrobbleNegeertConflict() {
        route { _, path, _ ->
            when (path) {
                "/sync/all-items" -> 200 to """{"movies":[{"status":"watching","movie":{"title":"Dune","ids":{"tmdb":438631}}}]}"""
                "/users/settings" -> 200 to """{"user":{"name":"stijn"}}"""
                "/scrobble/start" -> 200 to "{}"
                "/scrobble/stop" -> 409 to """{"error":"conflict"}"""
                else -> 404 to "{}"
            }
        }
        val client = client()
        val library = client.library("TOKEN")
        assertEquals("Dune", library.watching.single().displayTitle)
        assertEquals("Bearer TOKEN", auths.last())
        assertTrue(queries.last().contains("extended=full"))
        assertEquals("stijn", client.userName("TOKEN"))
        client.scrobble("TOKEN", "start", JSONObject().put("progress", 12.5))
        assertTrue(bodies.last().contains("\"progress\""))
        // 409 betekent dat Simkl de melding al heeft; dat is geen fout.
        client.scrobble("TOKEN", "stop", JSONObject().put("progress", 100.0))
        assertTrue(paths.contains("/scrobble/stop"))
    }

    @Test
    fun foutcodesGevenDeZelfdeZinnenAlsApple() {
        route { _, _, _ -> 500 to "{}" }
        val failure = assertFailsWith<SimklFailure> { client().library("T") }
        assertEquals(500, failure.status)
        assertTrue(failure.message.orEmpty().contains("tijdelijk niet bereikbaar"))
        route { _, _, _ -> 404 to "{}" }
        assertTrue(assertFailsWith<SimklFailure> { client().library("T") }.message.orEmpty().contains("bestaat niet meer"))
    }
}

class SimklStoreTest {
    private val tempDir: Path = Files.createTempDirectory("veyra-simkl-test")

    @AfterTest
    fun opruimen() {
        tempDir.toFile().deleteRecursively()
    }

    private fun store(vault: FileSecretVault? = null): SimklStore = SimklStore(
        path = tempDir.resolve("simkl.json"),
        vault = vault ?: FileSecretVault(tempDir.resolve("secrets.json")),
    )

    @Test
    fun clientIdEnTokenStaanInDeKluisNietInHetBestand() {
        val vault = FileSecretVault(tempDir.resolve("secrets.json"))
        val store = store(vault)
        assertFalse(store.credentials().configured)
        store.saveClientId(" cid-123 ")
        assertEquals(SimklCredentials("cid-123"), store.credentials())
        store.saveToken(SimklToken("A-token", "R-token", "media:read media:write", 86400, 1000))
        store.scrobblingEnabled = true
        assertTrue(store.isLinked)
        assertTrue(store.scrobblingEnabled)
        val prefs = Files.readString(tempDir.resolve("simkl.json"))
        assertFalse(prefs.contains("A-token"))
        assertFalse(prefs.contains("cid-123"))
        // Een nieuwe opslag ziet dezelfde koppeling uit de kluis.
        assertEquals("A-token", store(vault).token()?.accessToken)
        assertTrue(store(vault).token()?.canWrite == true)
        // Koppeling weghalen wist ook de schakelaar en de client-id blijft staan.
        store.clear()
        assertNull(store.token())
        assertFalse(store.scrobblingEnabled)
        assertEquals("cid-123", store.clientId())
        store.saveClientId("")
        assertEquals("", store.clientId())
    }

    @Test
    fun sessieVerverstBijnaVerlopenTokenEnTrektInBijWeigering() {
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            server.createContext("/") { exchange ->
                val body = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
                val (code, text) = if (body.contains("grant_type=refresh_token")) {
                    if (body.contains("refresh_token=R-ok")) {
                        200 to """{"access_token":"A3","refresh_token":"R3","scope":"media:read media:write","expires_in":86400}"""
                    } else {
                        400 to """{"error":"invalid_grant"}"""
                    }
                } else {
                    200 to "{}"
                }
                val bytes = text.toByteArray()
                exchange.sendResponseHeaders(code, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            val vault = FileSecretVault(tempDir.resolve("secrets.json"))
            val store = store(vault)
            store.saveClientId("cid")
            store.scrobblingEnabled = true
            store.saveToken(SimklToken("A1", "R-ok", "media:read media:write", 7200, 0))
            val client = SimklClient(SimklCredentials("cid"), "test", base, clock = { 7_000_000L })
            val session = SimklSession(store, client) { 7_000_000L }
            assertEquals("A3", session.accessToken())
            assertEquals("A3", store.token()?.accessToken)
            assertEquals("R3", store.token()?.refreshToken)

            store.saveToken(SimklToken("A2", "R-bad", "media:read", 7200, 0))
            var revoked = false
            assertNull(session.accessToken { revoked = true })
            assertTrue(revoked)
            assertNull(store.token())
            assertFalse(store.scrobblingEnabled)
        } finally {
            server.stop(0)
        }
    }
}

class SimklControllerTest {
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
    private val base: String get() = "http://127.0.0.1:${server.address.port}"
    private val tempDir: Path = Files.createTempDirectory("veyra-simklcontroller-test")
    private val paths = ArrayList<String>()
    private val bodies = ArrayList<String>()
    private val auths = ArrayList<String?>()

    @AfterTest
    fun opruimen() {
        server.stop(0)
        tempDir.toFile().deleteRecursively()
    }

    private fun route(handler: (path: String) -> Pair<Int, String>) {
        server.createContext("/") { exchange ->
            val body = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            val path = exchange.requestURI.path
            paths += path
            bodies += body
            auths += exchange.requestHeaders.getFirst("Authorization")
            val (code, text) = handler(path)
            val bytes = text.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private fun controller(store: SimklStore, now: Long = 1_000_000L) = SimklController(
        store = store,
        clock = { now },
        clientFactory = { SimklClient(it, "test", base, clock = { now }) },
    )

    @Test
    fun zonderKoppelingOfSchakelaarGaatErNietsNaarSimkl() {
        route { 200 to "{}" }
        val store = SimklStore(tempDir.resolve("simkl.json"), FileSecretVault(tempDir.resolve("secrets.json")))
        val controller = controller(store)
        assertFalse(controller.configured)
        assertFalse(controller.connected)
        runBlocking {
            controller.scrobble("start", SimklRef(true, 438631, null), 10.0)
            controller.link()
            controller.refresh(force = true)
        }
        assertTrue(paths.isEmpty())
        assertNull(store.token())
    }

    @Test
    fun delenGaatAlleenMetSchakelaarEnMediaWrite() {
        route { 200 to "{}" }
        val store = SimklStore(tempDir.resolve("simkl.json"), FileSecretVault(tempDir.resolve("secrets.json")))
        store.saveClientId("cid")
        val now = 1_000_000L
        store.saveToken(SimklToken("A", "R", "media:read media:write", 86400, now))
        val controller = controller(store, now)
        assertTrue(controller.configured)
        assertTrue(controller.connected)
        assertTrue(controller.canWrite)
        assertFalse(controller.scrobbling)
        runBlocking {
            controller.scrobble("start", SimklRef(true, 438631, "tt1160419"), 12.5)
            controller.setScrobbleEnabled(true)
            controller.scrobble("start", SimklRef(true, 438631, "tt1160419"), 12.5)
            controller.scrobble("pause", SimklRef(true, 438631, "tt1160419"), 0.5)
        }
        assertEquals(listOf("/scrobble/start"), paths)
        assertEquals("Bearer A", auths.single())
        assertEquals(12.5, JSONObject(bodies.single()).getDouble("progress"))
        assertEquals(438631, JSONObject(bodies.single()).getJSONObject("movie").getJSONObject("ids").getInt("tmdb"))

        // Een alleen-lezen token mag niet aanzetten.
        store.saveToken(SimklToken("A", "R", "media:read", 86400, now))
        val readOnly = controller(store, now)
        assertFalse(readOnly.canWrite)
        readOnly.setScrobbleEnabled(true)
        assertFalse(readOnly.scrobbling)
        assertTrue(readOnly.message.orEmpty().contains("leestoegang"))
    }

    @Test
    fun ontkoppelenWistTokenSchakelaarEnBibliotheek() {
        route { path ->
            when (path) {
                "/sync/all-items" -> 200 to """{"shows":[{"status":"watching","show":{"title":"Dark","ids":{"tmdb":70523}}}]}"""
                "/users/settings" -> 200 to """{"user":{"username":"stijn"}}"""
                else -> 200 to "{}"
            }
        }
        val store = SimklStore(tempDir.resolve("simkl.json"), FileSecretVault(tempDir.resolve("secrets.json")))
        store.saveClientId("cid")
        val now = 1_000_000L
        store.saveToken(SimklToken("A", "R", "media:read media:write", 86400, now))
        val controller = controller(store, now)
        controller.setScrobbleEnabled(true)
        runBlocking { controller.refresh(force = true) }
        assertEquals("stijn", controller.userName)
        assertEquals(1, controller.watching.size)
        assertEquals(now, controller.lastSync)
        assertNull(controller.message)

        runBlocking { controller.disconnect() }
        assertFalse(controller.connected)
        assertFalse(controller.scrobbling)
        assertNull(store.token())
        assertTrue(controller.watching.isEmpty())
        assertEquals("Simkl is ontkoppeld.", controller.message)
        assertTrue(paths.contains("/oauth2/revoke"))
    }
}
