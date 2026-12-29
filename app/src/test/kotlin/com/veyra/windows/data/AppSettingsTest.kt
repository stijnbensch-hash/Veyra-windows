package com.veyra.windows.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.veyra.windows.data.credential.FileSecretVault
import com.veyra.windows.data.credential.SecretKeys
import java.nio.file.Files

class AppSettingsTest {
    @Test
    fun imagesUrlBuildsTmdbPath() {
        assertEquals("https://image.tmdb.org/t/p/w500/abc.jpg", TmdbImages.url("/abc.jpg", 500))
        assertNull(TmdbImages.url("", 500))
        assertNull(TmdbImages.url(null, 500))
        // Hero en grote detailachtergrond: kleine TMDB-maten worden HD, een eigen adres blijft.
        assertEquals("https://image.tmdb.org/t/p/w1280/abc.jpg", TmdbImages.hd("https://image.tmdb.org/t/p/w500/abc.jpg"))
        assertEquals("https://image.tmdb.org/t/p/w1280/abc.jpg", TmdbImages.hd("https://image.tmdb.org/t/p/w780/abc.jpg"))
        assertEquals("https://image.tmdb.org/t/p/original/abc.jpg", TmdbImages.hd("https://image.tmdb.org/t/p/original/abc.jpg"))
        assertEquals("https://example.com/w500/abc.jpg", TmdbImages.hd("https://example.com/w500/abc.jpg"))
        assertNull(TmdbImages.hd(null))
    }

    @Test
    fun settingsRoundTripThroughFile() {
        val dir = Files.createTempDirectory("veyra-settings")
        val file = dir.resolve("settings.json")
        val vaultFile = dir.resolve("secrets.json")
        val vault = FileSecretVault(vaultFile)
        val store = SettingsStore(file, vault)
        val original = AppSettings(
            tmdbReadAccessToken = "token-123",
            language = "en-US",
            region = "BE",
        )
        store.save(original)
        assertEquals(original, store.load())
        assertFalse(Files.readString(file).contains("token-123"))
        assertTrue(Files.readString(vaultFile).contains("token-123"))
        Files.deleteIfExists(file)
        Files.deleteIfExists(vaultFile)
        Files.deleteIfExists(dir)
    }

    @Test
    fun settingsVerhuistOudeTmdbSleutelNaarDeKluis() {
        val dir = Files.createTempDirectory("veyra-settings-legacy")
        val file = dir.resolve("settings.json")
        val vaultFile = dir.resolve("secrets.json")
        val vault = FileSecretVault(vaultFile)
        Files.writeString(file, """{"tmdbReadAccessToken":"oud-token","language":"nl-NL","region":"NL"}""")
        val store = SettingsStore(file, vault)
        assertEquals("oud-token", store.load().tmdbReadAccessToken)
        assertEquals("oud-token", vault.get(SecretKeys.TMDB_TOKEN))
        assertFalse(Files.readString(file).contains("oud-token"))
        Files.deleteIfExists(file)
        Files.deleteIfExists(vaultFile)
        Files.deleteIfExists(dir)
    }

    @Test
    fun posterEnrichmentDefaultsMatchApple() {
        val defaults = AppSettings()
        assertEquals(PosterEnrichmentMode.BetterPosters, defaults.posterEnrichmentMode)
        assertTrue(defaults.posterShowGenre)
        assertTrue(defaults.posterShowRating)
        assertTrue(defaults.posterShowTrending)
        assertTrue(defaults.posterShowDigitalRelease)
        assertTrue(defaults.backgroundGlow)
        assertTrue(defaults.eveningLight)
        assertFalse(defaults.hideClearLogo)
        assertFalse(defaults.streamingLogosWhite)
        assertTrue(defaults.showReleaseYear)
        assertFalse(defaults.hideTitlesUnderPosters)
        assertFalse(defaults.hideEpisodesRemaining)
        assertFalse(defaults.hideEpisodeSpoilers)
        assertFalse(defaults.hideScoreSpoilers)
        assertTrue(defaults.showPulseBadges)
        assertTrue(defaults.showReviews)
        assertEquals(CatalogLanguageFilter.DutchEnglish, defaults.catalogLanguageFilter)
        assertEquals(TimeFormatStyle.System, defaults.timeFormat)
        val dir = Files.createTempDirectory("veyra-settings-enrichment")
        val file = dir.resolve("settings.json")
        val vaultFile = dir.resolve("secrets.json")
        val store = SettingsStore(file, FileSecretVault(vaultFile))
        val changed = AppSettings(
            posterEnrichmentMode = PosterEnrichmentMode.Off,
            posterShowGenre = false,
            posterShowTrending = false,
            posterShowDigitalRelease = false,
            backgroundGlow = false,
            eveningLight = false,
            hideClearLogo = true,
            streamingLogosWhite = true,
            showReleaseYear = false,
            hideTitlesUnderPosters = true,
            hideEpisodesRemaining = true,
            hideEpisodeSpoilers = true,
            hideScoreSpoilers = true,
            showPulseBadges = false,
            showReviews = false,
            catalogLanguageFilter = CatalogLanguageFilter.All,
            timeFormat = TimeFormatStyle.Clock12,
        )
        store.save(changed)
        assertEquals(changed, store.load())
        Files.deleteIfExists(file)
        Files.deleteIfExists(vaultFile)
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
