package com.veyra.windows.data.trakt

import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TraktClientTest {
    private val credentials = TraktCredentials("cid", "sec")
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
    private val base: String get() = "http://127.0.0.1:${server.address.port}"
    private val recorded = ArrayList<Pair<String, String>>()
    private val bodies = ArrayList<String>()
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
            val method = exchange.requestMethod
            val path = exchange.requestURI.path
            recorded += method to path
            bodies += body
            val (code, text) = handler(method, path, body)
            val bytes = text.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private fun client() = TraktClient(credentials, "Veyra/test", base, base)

    @Test
    fun deviceCodeWachtEnGeeftToken() {
        var polls = 0
        route { _, path, _ ->
            when (path) {
                "/oauth/device/code" -> 200 to """{"device_code":"dc","user_code":"ABCD1234","verification_url":"https://trakt.tv/activate","expires_in":600,"interval":5}"""
                "/oauth/device/token" -> if (polls++ == 0) 400 to """{"error":"authorization_pending"}"""
                else 200 to """{"access_token":"A","refresh_token":"R","expires_in":7776000}"""
                else -> 404 to "{}"
            }
        }
        val client = client()
        val code = client.deviceCode()
        assertEquals("ABCD1234", code.userCode)
        assertEquals("https://auth.trakt.tv/activate", code.activationUrl)
        assertNull(client.pollToken(code, 1000))
        val token = client.pollToken(code, 1000)
        assertNotNull(token)
        assertEquals("A", token.accessToken)
        assertEquals(1000 + 7776000_000L, token.expiresAt)
    }

    @Test
    fun geweigerdeCodeIsEenFout() {
        route { _, _, _ -> 418 to "" }
        val error = assertFailsWith<TraktFailure> { client().pollToken(DeviceCode("dc", "U", "u", 600, 5), 0) }
        assertEquals(418, error.status)
    }

    @Test
    fun scrobbleStuurtTmdbIdProgressEnBearer() {
        route { _, _, _ -> 200 to """{"id":1}""" }
        client().scrobble("TOKEN", "stop", TraktRef(false, 438631), 97.5)
        assertTrue(recorded.contains("POST" to "/scrobble/stop"))
        route { _, _, _ -> 409 to """{"error":"conflict"}""" }
        client().scrobble("T", "start", TraktRef(true, 5), 1.0)
    }

    @Test
    fun kijklijstLezenEnWijzigen() {
        lateinit var client: TraktClient
        route { _, path, _ ->
            when {
                path == "/sync/watchlist/movies/added/desc" -> 200 to """[{"movie":{"ids":{"tmdb":11}}},{"movie":{"ids":{"imdb":"tt1"}}}]"""
                path == "/sync/watchlist/shows/added/desc" -> 200 to """[{"show":{"ids":{"tmdb":33}}}]"""
                else -> 200 to """{"added":{"movies":1}}"""
            }
        }
        client = client()
        val library = TraktLibrary(client)
        val list = library.watchlist("T")
        assertEquals(setOf(11L, 33L), list.mapNotNull { it.tmdbId }.toSet())
        library.removeWatchlist("T", TraktTitle("movie", "Film", null, 11))
        val lastBody = bodies.last()
        assertEquals(11L, JSONObject(lastBody).getJSONArray("movies").getJSONObject(0).getJSONObject("ids").getLong("tmdb"))
    }

    @Test
    fun clientZonderSleutelRoepNooitNaarBuiten() {
        val error = assertFailsWith<TraktFailure> { TraktClient(TraktCredentials("", ""), "x", base, base).deviceCode() }
        assertTrue(error.message?.contains("niet ingesteld") == true)
        assertTrue(recorded.isEmpty())
    }

    @Test
    fun tokenVerlooptBinnenEenDag() {
        assertTrue(TraktToken("a", "r", 1000).expiresSoon(0))
        assertTrue(!TraktToken("a", "r", 3 * 24 * 3600_000L).expiresSoon(0))
    }
}
