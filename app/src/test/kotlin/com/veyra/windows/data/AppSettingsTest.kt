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
        assertEquals(
            "https://kronix.example/art/b1280/abcdefghijklmnopqrstuvwxyz1.jpg",
            TmdbImages.hd("https://kronix.example/art/b300/abcdefghijklmnopqrstuvwxyz1.jpg"),
        )
        assertNull(TmdbImages.hd(null))
    }

    @Test
    fun imageSizeMatchesAppleRules() {
        // Dezelfde stappen en grenzen als Apples `VeyraImageSize`.
        assertEquals(240, VeyraImageSize.pixels(0f))
        assertEquals(240, VeyraImageSize.pixels(10f))
        assertEquals(256, VeyraImageSize.pixels(200f))
        assertEquals(1536, VeyraImageSize.pixels(4000f))
        assertEquals(1088, VeyraImageSize.pixels(1024f))
        assertEquals(256, VeyraImageSize.pixels(128f, scale = 2f))

        val tmdb = "https://image.tmdb.org/t/p/"
        val hash = "abcdefghijklmnopqrstuvwxyz1"
        // Staand beeld op w500 blijft w500 voor kleine kaarten; een groot scherm vraagt w780.
        // Niet 1024 gebruiken: dat is juist de `unknown`-stand waarop niets wordt opgehoogd; de
        // opmeting levert 1088 voor een scherm van 1024 punten.
        assertEquals("${tmdb}w500/$hash.jpg", VeyraImageSize.best("${tmdb}w500/$hash.jpg", 400))
        assertEquals("${tmdb}w780/$hash.jpg", VeyraImageSize.best("${tmdb}w500/$hash.jpg", 1088))
        // Liggend beeld: klein wordt w300, groot vraagt w1280; nog groter wordt original.
        assertEquals("${tmdb}w300/$hash.jpg", VeyraImageSize.best("${tmdb}w1280/$hash.jpg", 300))
        assertEquals("${tmdb}w1280/$hash.jpg", VeyraImageSize.best("${tmdb}w780/$hash.jpg", 1088))
        assertEquals("${tmdb}original/$hash.jpg", VeyraImageSize.best("${tmdb}w1280/$hash.jpg", 1536))
        // Logo's gaan omhoog van w500 naar w780 en daarna original; w780 gaat niet terug.
        assertEquals("${tmdb}w780/$hash.png", VeyraImageSize.best("${tmdb}w500/$hash.png", 800))
        assertEquals("${tmdb}original/$hash.png", VeyraImageSize.best("${tmdb}w500/$hash.png", 1088))
        assertEquals("${tmdb}w780/$hash.png", VeyraImageSize.best("${tmdb}w780/$hash.png", 400))
        // Onbekende beelden en andere hosts blijven zoals ze zijn.
        assertEquals("https://example.com/image.jpg", VeyraImageSize.best("https://example.com/image.jpg", 1088))
        // De `unknown`-stand (1024) maakt niets groter, zoals Apple's VeyraImageSize.
        assertEquals("${tmdb}w500/$hash.jpg", VeyraImageSize.best("${tmdb}w500/$hash.jpg", 1024))
        // Kronix: klein vraagt w185 (maar w500 gaat nooit omlaag), een eigen foto blijft op w500
        // en een TMDB-naam mag naar TMDB.
        val kronix = "https://kronix.example/art/"
        assertEquals("${kronix}w185/$hash.jpg", VeyraImageSize.best("${kronix}w342/$hash.jpg", 300))
        assertEquals("${kronix}w500/$hash.jpg", VeyraImageSize.best("${kronix}w500/$hash.jpg", 300))
        assertEquals("${kronix}w500/eigen-foto.jpg", VeyraImageSize.best("${kronix}w500/eigen-foto.jpg", 1088))
        assertEquals("${tmdb}w780/$hash.jpg", VeyraImageSize.best("${kronix}w500/$hash.jpg", 1088))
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
