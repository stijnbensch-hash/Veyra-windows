package com.veyra.windows.data.trakt

import com.sun.net.httpserver.HttpServer
import com.veyra.windows.data.personal.WatchEvent
import com.veyra.windows.data.personal.WatchHistoryStore
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TraktSyncTest {
    private val tempDir: Path = Files.createTempDirectory("veyra-trakt-test")
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
    private val base: String get() = "http://127.0.0.1:${server.address.port}"

    @AfterTest
    fun opruimen() {
        server.stop(0)
        tempDir.toFile().deleteRecursively()
    }

    private val t0 = 1_800_000_000_000L

    private fun done(content: String, at: Long = t0) = WatchEvent(
        id = "local:$content@$at",
        contentId = content,
        title = "Titel",
        kind = if (content.startsWith("tmdb:tv")) "episode" else "movie",
        startedAt = at,
        completed = true,
        source = WatchEvent.SOURCE_LOCAL,
    )

    @Test
    fun payloadGroepeertSeriesEnSlaatOnverstuurbaarOver() {
        val body = TraktSync.payload(
            listOf(
                done("tmdb:movie:7"),
                done("tmdb:tv:5:1:2"),
                done("tmdb:tv:5:1:3"),
                done("tmdb:tv:5:2:1"),
                done("server:abc"),
            ),
        )
        assertNotNull(body)
        assertEquals(1, body.getJSONArray("movies").length())
        val shows = body.getJSONArray("shows")
        assertEquals(1, shows.length())
        val seasons = shows.getJSONObject(0).getJSONArray("seasons")
        assertEquals(2, seasons.length())
        assertEquals(2, seasons.getJSONObject(0).getJSONArray("episodes").length())
        assertNull(TraktSync.payload(listOf(done("server:abc"))))
    }

    @Test
    fun geschiedenisLezenMaaktLokaleBeurtenEnNegeertDeRest() {
        val events = TraktSync.parseHistory(
            """[
              {"watched_at":"2026-10-01T20:00:00.000Z","type":"movie","movie":{"title":"Film","ids":{"tmdb":7}}},
              {"watched_at":"2026-10-02T20:00:00.000Z","type":"episode","episode":{"season":1,"number":2,"title":"Pilot"},"show":{"title":"Serie","ids":{"tmdb":5}}},
              {"watched_at":"slecht","type":"movie","movie":{"ids":{"tmdb":8}}},
              {"watched_at":"2026-10-03T20:00:00.000Z","type":"episode","episode":{"season":1,"number":3},"show":{"ids":{}}}
            ]""",
        )
        assertEquals(listOf("tmdb:movie:7", "tmdb:tv:5:1:2"), events.map { it.contentId })
        assertTrue(events.all { it.completed && it.syncedToTrakt && it.source == WatchEvent.SOURCE_TRAKT })
        assertTrue(TraktSync.parseHistory("kapot").isEmpty())
    }

    @Test
    fun backoffVerdubbeltEertRetryAfterEnIsBegrensd() {
        assertEquals(30, TraktSync.backoffSeconds(0, null))
        assertEquals(60, TraktSync.backoffSeconds(1, null))
        assertEquals(120, TraktSync.backoffSeconds(2, 120))
        assertEquals(6 * 3600L, TraktSync.backoffSeconds(30, null))
        assertEquals(6 * 3600L, TraktSync.backoffSeconds(0, 999999))
    }

    @Test
    fun rondeUploadtEenKeerEnImporteertZonderDubbel() {
        val calls = ArrayList<String>()
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val method = exchange.requestMethod
            calls += "$method $path"
            val text = if (method == "GET") {
                """[{"watched_at":"2026-10-05T20:00:00.000Z","type":"movie","movie":{"title":"Nieuw","ids":{"tmdb":9}}}]"""
            } else {
                """{"added":{"movies":1}}"""
            }
            val bytes = text.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        val client = TraktClient(TraktCredentials("id", "secret"), "Veyra-test", base, base)
        val history = WatchHistoryStore(tempDir.resolve("history.json"))
        val event = done("tmdb:movie:7")
        history.replaceAll(listOf(event))
        val first = TraktSync.run(client, "tok", history.all(), importedSince = 0L, upload = true, now = t0)
        assertNull(first.failure)
        assertEquals(1, first.uploaded)
        assertEquals(1, first.imported)
        assertEquals(setOf(event.id), first.syncedIds)
        assertTrue(calls.first().startsWith("POST"))
        history.markSynced(first.syncedIds)
        history.merge(first.importedEvents)
        assertTrue(history.unsyncedCompleted().isEmpty())
        assertEquals(2, history.count())

        val second = TraktSync.run(client, "tok", history.all(), importedSince = first.importedUpTo, upload = true, now = t0)
        assertEquals(0, second.uploaded)
        assertEquals(1, calls.count { it.startsWith("POST") })
        history.merge(second.importedEvents)
        assertEquals(2, history.count())
    }

    @Test
    fun uploadAlleenMetToestemmingEnImportBlijftLopen() {
        val calls = ArrayList<String>()
        server.createContext("/") { exchange ->
            calls += exchange.requestMethod
            val bytes = "[]".toByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        val client = TraktClient(TraktCredentials("id", "secret"), "Veyra-test", base, base)
        val history = WatchHistoryStore(tempDir.resolve("history.json"))
        history.replaceAll(listOf(done("tmdb:movie:7")))
        val out = TraktSync.run(client, "tok", history.all(), importedSince = 0L, upload = false, now = t0)
        assertEquals(0, out.uploaded)
        assertEquals(listOf("GET"), calls)
        assertTrue(out.syncedIds.isEmpty())
    }

    @Test
    fun rateLimitBewaartAllesEnMeldtRetryAfter() {
        server.createContext("/") { exchange ->
            val bytes = """{"error":"rate limit"}""".toByteArray()
            exchange.responseHeaders.add("Retry-After", "77")
            exchange.sendResponseHeaders(429, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        val client = TraktClient(TraktCredentials("id", "secret"), "Veyra-test", base, base)
        val history = WatchHistoryStore(tempDir.resolve("history.json"))
        history.replaceAll(listOf(done("tmdb:movie:7")))
        val out = TraktSync.run(client, "tok", history.all(), importedSince = 0L, upload = true, now = t0)
        assertEquals(77L, out.failure?.retryAfter)
        assertTrue(out.syncedIds.isEmpty())
        assertEquals(1, history.unsyncedCompleted().size)
    }
}
