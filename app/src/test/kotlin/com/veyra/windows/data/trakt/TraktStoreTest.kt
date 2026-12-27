package com.veyra.windows.data.trakt

import com.sun.net.httpserver.HttpServer
import com.veyra.windows.data.credential.FileSecretVault
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TraktStoreTest {
    private val tempDir: Path = Files.createTempDirectory("veyra-traktstore-test")
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
    private val base: String get() = "http://127.0.0.1:${server.address.port}"

    @AfterTest
    fun opruimen() {
        server.stop(0)
        tempDir.toFile().deleteRecursively()
    }

    private fun store(vault: FileSecretVault? = null): TraktStore = TraktStore(
        path = tempDir.resolve("trakt.json"),
        vault = vault ?: FileSecretVault(tempDir.resolve("secrets.json")),
    )

    @Test
    fun sleutelsEnTokenStaanInDeKluisNietInHetBestand() {
        val vault = FileSecretVault(tempDir.resolve("secrets.json"))
        val store = store(vault)
        store.saveCredentials(" cid ", " sec ")
        assertEquals(TraktCredentials("cid", "sec"), store.credentials())
        assertFalse(store.isLinked)
        store.saveToken(TraktToken("A-token", "R-token", 123456L))
        store.setImportHistory(true)
        assertTrue(store.isLinked)
        assertEquals(TraktToken("A-token", "R-token", 123456L), store.token())
        val prefs = Files.readString(tempDir.resolve("trakt.json"))
        assertFalse(prefs.contains("A-token"))
        assertFalse(prefs.contains("cid"))
        // Een nieuwe opslag ziet dezelfde koppeling (uit de kluis).
        assertEquals("A-token", store(vault).token()?.accessToken)
        store.clearToken()
        assertNull(store.token())
    }

    @Test
    fun voorkeurenBewarenEnLaden() {
        val store = store()
        assertTrue(store.load().uploadHistory)
        assertTrue(store.load().importHistory)
        store.setUploadHistory(false)
        store.setImportHistory(false)
        store.setImportedSince(5000L)
        val loaded = store.load()
        assertFalse(loaded.uploadHistory)
        assertFalse(loaded.importHistory)
        assertEquals(5000L, loaded.importedSince)
        store.saveToken(TraktToken("a", "r", 1L))
        store.clearAll()
        assertEquals(0L, store.load().importedSince)
        assertFalse(store.isLinked)
    }

    @Test
    fun geldigTokenBlijftStaanEnGeweigerdVerversenVerbreektDeKoppeling() {
        val store = store()
        store.saveCredentials("cid", "sec")
        val client = TraktClient(TraktCredentials("cid", "sec"), "test", base, base)
        val fresh = TraktSession(store, client, clock = { 1000L })
        store.saveToken(TraktToken("a", "r", 1000L + 3 * 24 * 3600_000L))
        assertEquals("a", fresh.accessToken())
        assertTrue(store.isLinked)

        var revoked = 0
        val expiring = TraktSession(store, client, clock = { 1000L })
        store.saveToken(TraktToken("oud", "r", 2000L))
        server.createContext("/") { exchange ->
            val bytes = """{"error":"invalid_grant"}""".toByteArray()
            exchange.sendResponseHeaders(401, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        assertNull(expiring.accessToken { revoked++ })
        assertEquals(1, revoked)
        assertFalse(store.isLinked)
    }
}
