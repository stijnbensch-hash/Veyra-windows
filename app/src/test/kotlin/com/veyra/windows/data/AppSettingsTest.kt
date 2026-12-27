package com.veyra.windows.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.nio.file.Files

class AppSettingsTest {
    @Test
    fun imagesUrlBuildsTmdbPath() {
        assertEquals("https://image.tmdb.org/t/p/w500/abc.jpg", TmdbImages.url("/abc.jpg", 500))
        assertNull(TmdbImages.url("", 500))
        assertNull(TmdbImages.url(null, 500))
    }

    @Test
    fun settingsRoundTripThroughFile() {
        val dir = Files.createTempDirectory("veyra-settings")
        val file = dir.resolve("settings.json")
        val store = SettingsStore(file)
        val original = AppSettings(
            tmdbReadAccessToken = "token-123",
            language = "en-US",
            region = "BE",
        )
        store.save(original)
        assertEquals(original, store.load())
        assertTrue(Files.readString(file).contains("token-123"))
        Files.deleteIfExists(file)
        Files.deleteIfExists(dir)
    }

    @Test
    fun settingsWithoutFileUsesDefaults() {
        val dir = Files.createTempDirectory("veyra-settings-empty")
        val store = SettingsStore(dir.resolve("missing.json"))
        assertEquals(AppSettings(), store.load())
        Files.deleteIfExists(dir)
    }
}
