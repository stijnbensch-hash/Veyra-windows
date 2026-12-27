package com.veyra.windows.data.trakt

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
import kotlin.test.assertTrue

class TraktScrobbleTest {
    private val tempDir: Path = Files.createTempDirectory("veyra-trakt-scrobble-test")
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
    private val base: String get() = "http://127.0.0.1:${server.address.port}"
    private val recorded = ArrayList<Triple<String, String, String>>()
    private var routed = false
    private var response: () -> Pair<Int, String> = { 200 to "{}" }

    @AfterTest
    fun opruimen() {
        server.stop(0)
        tempDir.toFile().deleteRecursively()
    }

    private fun route() {
        if (routed) return
        routed = true
        server.createContext("/") { exchange ->
            val body = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            recorded += Triple(exchange.requestMethod, exchange.requestURI.path, body)
            val (code, text) = response()
            val bytes = text.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private fun controller(now: Long = 10_000L): TraktController {
        route()
        val store = TraktStore(tempDir.resolve("trakt.json"), FileSecretVault(tempDir.resolve("secrets.json")))
        store.saveCredentials("cid", "sec")
        store.saveToken(TraktToken("A", "R", now + 365L * 86_400_000L))
        val outbox = TraktOutbox(tempDir.resolve("trakt-outbox.json"))
        return TraktController(store, clock = { now }, clientFactory = { TraktClient(it, "test", base, base) }, outbox = outbox)
    }

    @Test
    fun filmEnAfleveringScrobbelenMetDeJuisteVorm() = runBlocking {
        val c = controller()
        c.scrobble("start", TraktRef(false, 603), "The Matrix", 5.0)
        c.scrobble("start", TraktRef(true, 1399, season = 1, number = 2), "Game of Thrones", 12.0)
        assertEquals(2, recorded.size)
        assertEquals("/scrobble/start", recorded[0].second)
        val movie = JSONObject(recorded[0].third)
        assertEquals(603L, movie.getJSONObject("movie").getJSONObject("ids").getLong("tmdb"))
        assertEquals(5.0, movie.getDouble("progress"))
        val episode = JSONObject(recorded[1].third)
        assertEquals(1399L, episode.getJSONObject("show").getJSONObject("ids").getLong("tmdb"))
        assertEquals(1, episode.getJSONObject("episode").getInt("season"))
        assertEquals(2, episode.getJSONObject("episode").getInt("number"))
        // Geen wachtrij nodig: alles is rechtstreeks aangekomen.
        assertEquals(0, c.pendingOutbox)
    }

    @Test
    fun startEnPauzeBovenHonderdWordenAfgekapt() = runBlocking {
        val c = controller()
        c.scrobble("pause", TraktRef(false, 603), "The Matrix", 100.0)
        assertEquals(99.9, JSONObject(recorded.single().third).getDouble("progress"))
    }

    @Test
    fun mislukteScrobbleGaatDeWachtrijInEnWordtLaterVerstuurd() = runBlocking {
        val c = controller()
        response = { 500 to """{"error":"server_fout"}""" }
        c.scrobble("stop", TraktRef(false, 603), "The Matrix", 92.0)
        assertEquals(1, c.pendingOutbox)
        assertEquals("add", c.outbox.all().single().resolvedAction)

        recorded.clear()
        response = { 200 to "{}" }
        c.flushOutbox(force = true)
        assertEquals(0, c.pendingOutbox)
        assertEquals("/sync/history", recorded.single().second)
        val movie = JSONObject(recorded.single().third).getJSONArray("movies").getJSONObject(0)
        assertEquals(603L, movie.getJSONObject("ids").getLong("tmdb"))
        assertTrue(movie.has("watched_at"))
    }

    @Test
    fun hervatpuntBewaardAlleenDeLaatsteStand() = runBlocking {
        val c = controller()
        response = { 500 to "{}" }
        c.scrobble("pause", TraktRef(false, 603), "The Matrix", 35.0)
        c.scrobble("stop", TraktRef(false, 603), "The Matrix", 55.0)
        assertEquals(1, c.outbox.all().size)
        assertEquals(55.0, c.outbox.all().single().progressPercent)

        recorded.clear()
        response = { 200 to "{}" }
        c.flushOutbox(force = true)
        assertEquals("/scrobble/pause", recorded.single().second)
        assertEquals(55.0, JSONObject(recorded.single().third).getDouble("progress"))
        assertEquals(0, c.pendingOutbox)
    }

    @Test
    fun afleveringInDeWachtrijGebruiktSerieSeizoenNummer() = runBlocking {
        val c = controller()
        response = { 500 to "{}" }
        c.scrobble("stop", TraktRef(true, 1399, season = 1, number = 2), "Game of Thrones", 95.0)
        assertEquals(1, c.outbox.all().size)
        recorded.clear()
        response = { 200 to "{}" }
        c.flushOutbox(force = true)
        val body = JSONObject(recorded.single().third)
        val show = body.getJSONArray("shows").getJSONObject(0)
        assertEquals(1399L, show.getJSONObject("ids").getLong("tmdb"))
        val season = show.getJSONArray("seasons").getJSONObject(0)
        assertEquals(1, season.getInt("number"))
        assertEquals(2, season.getJSONArray("episodes").getJSONObject(0).getInt("number"))
    }

    @Test
    fun uitgezetteScrobbleVerstuurtNietsEnUitgezetteKoppelingOokNiet() = runBlocking {
        val c = controller()
        c.setScrobbleEnabled(false)
        c.scrobble("stop", TraktRef(false, 603), "The Matrix", 95.0)
        assertTrue(recorded.isEmpty())
        assertEquals(0, c.pendingOutbox)

        c.setScrobbleEnabled(true)
        c.scrobble("stop", TraktRef(false, 603), "The Matrix", 95.0)
        assertEquals(1, recorded.size)
    }

    @Test
    fun conflictVanTraktTeltAlsAangekomen() = runBlocking {
        val c = controller()
        response = { 409 to """{"error":"conflict"}""" }
        c.scrobble("stop", TraktRef(false, 603), "The Matrix", 95.0)
        assertEquals(0, c.pendingOutbox)
        assertTrue(c.outbox.all().isEmpty())
    }
}
