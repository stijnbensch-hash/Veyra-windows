package com.veyra.windows.data.updater

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AppUpdaterTest {
    private val tempDir: Path = Files.createTempDirectory("veyra-appupdater-test")
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }

    @AfterTest
    fun opruimen() {
        server.stop(0)
        tempDir.toFile().deleteRecursively()
    }

    private fun serve(path: String, body: ByteArray, contentType: String = "application/octet-stream") {
        server.createContext(path) { exchange ->
            exchange.responseHeaders.add("Content-Type", contentType)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
    }

    private fun updater(currentVersion: String = "0.8.0") = AppUpdater(
        currentVersion = currentVersion,
        latestReleaseUrl = "http://127.0.0.1:${server.address.port}/latest",
        tempDir = tempDir,
        windows = false,
    )

    @Test
    fun nieuwereUitgaveWordtGevonden() {
        runBlocking {
            val json = """
                {"tag_name":"v0.9.0","name":"Veyra 0.9.0","body":"","html_url":"https://example.test/r",
                 "assets":[{"name":"Veyra-0.9.0.exe","browser_download_url":"https://example.test/Veyra-0.9.0.exe","size":10}]}
            """.trimIndent()
            serve("/latest", json.toByteArray(), "application/json")
            val result = updater().check()
            val available = assertIs<UpdateCheckResult.Available>(result)
            assertEquals("0.9.0", available.release.version)
            assertEquals("Veyra-0.9.0.exe", available.asset.name)
        }
    }

    @Test
    fun gelijkeVersieIsBijgewerkt() {
        runBlocking {
            serve(
                "/latest",
                """{"tag_name":"v0.8.0","assets":[{"name":"Veyra-0.8.0.exe","browser_download_url":"https://example.test/a.exe"}]}""".toByteArray(),
                "application/json",
            )
            assertEquals(UpdateCheckResult.UpToDate, updater().check())
        }
    }

    @Test
    fun uitgaveZonderInstallateurGeeftNetteUitkomst() {
        runBlocking {
            serve(
                "/latest",
                """{"tag_name":"v0.9.0","assets":[{"name":"Veyra-0.9.0.msi","browser_download_url":"https://example.test/a.msi"}]}""".toByteArray(),
                "application/json",
            )
            assertIs<UpdateCheckResult.NoInstaller>(updater().check())
        }
    }

    @Test
    fun downloadControleertControlegetalEnGrootte() {
        runBlocking {
            val bytes = ByteArray(300_000) { (it % 251).toByte() }
            serve("/Veyra-0.9.0.exe", bytes)
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val asset = ReleaseAsset(
                name = "Veyra-0.9.0.exe",
                downloadUrl = "http://127.0.0.1:${server.address.port}/Veyra-0.9.0.exe",
                sizeBytes = bytes.size.toLong(),
                sha256 = sha,
            )
            val progress = AtomicInteger()
            val file = updater().download(asset) { _, _ -> progress.incrementAndGet() }
            assertTrue(file.isFile)
            assertEquals(bytes.size.toLong(), file.length())
            assertTrue(progress.get() > 0)
            assertFalse(tempDir.resolve("Veyra-0.9.0.exe.part").toFile().exists())
        }
    }

    @Test
    fun beschadigdeDownloadWordtWeggegooid() {
        runBlocking {
            val bytes = "geen installateur".toByteArray()
            serve("/Veyra-0.9.0.exe", bytes)
            val asset = ReleaseAsset(
                name = "Veyra-0.9.0.exe",
                downloadUrl = "http://127.0.0.1:${server.address.port}/Veyra-0.9.0.exe",
                sizeBytes = bytes.size.toLong(),
                sha256 = "0".repeat(64),
            )
            val error = assertFailsWith<UpdateCheckException> { updater().download(asset) }
            assertTrue(error.message?.contains("controlegetal") == true)
            assertFalse(tempDir.resolve("Veyra-0.9.0.exe").toFile().exists())
            assertFalse(tempDir.resolve("Veyra-0.9.0.exe.part").toFile().exists())
        }
    }

    @Test
    fun installerenKanNietBuitenWindows() {
        assertFalse(updater().canInstall())
        assertFalse(updater().launchInstaller(tempDir.resolve("Veyra-0.9.0.exe").toFile(), null))
    }
}
