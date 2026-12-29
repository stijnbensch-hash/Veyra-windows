package com.veyra.windows.data.kronix

import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.artwork.ArtworkOverrideStore
import com.veyra.windows.data.artwork.ArtworkType
import com.veyra.windows.data.credential.FileSecretVault
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.TitleRatingsStore
import com.veyra.windows.data.personal.WatchEvent
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.playback.WatchProgressStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** De vertaling tussen Kronix' `artwork`-rijen en de opslagsleutels van de app (Apple: `KronixArtworkSync`). */
class KronixArtworkSyncTranslationTest {
    @Test
    fun contentIdsAndCanonicalKeysRoundTrip() {
        assertEquals("movie:603", KronixArtworkSync.canonicalKeyForContentID("tmdb:movie:603"))
        assertEquals("series:1396", KronixArtworkSync.canonicalKeyForContentID("tmdb:tv:1396"))
        assertNull(KronixArtworkSync.canonicalKeyForContentID("tmdb:tv:1399:2:5"))
        assertNull(KronixArtworkSync.canonicalKeyForContentID("tmdb:person:1"))
        assertEquals("tmdb:movie:603", KronixArtworkSync.contentIDForCanonicalKey("movie:603"))
        assertEquals("tmdb:tv:1396", KronixArtworkSync.contentIDForCanonicalKey("series:1396"))
        assertNull(KronixArtworkSync.contentIDForCanonicalKey("music:1"))
    }

    @Test
    fun tmdbPathsAndKronixImagesTranslateInBothDirections() {
        assertEquals("abc12345", KronixArtworkSync.remoteValue("/abc12345.jpg"))
        assertEquals("abc12345", KronixArtworkSync.remoteValue("abc12345"))
        assertEquals("abc12345", KronixArtworkSync.remoteValue("/abc12345.jpeg"))
        assertNull(KronixArtworkSync.remoteValue("/ab.jpg"))
        assertNull(KronixArtworkSync.remoteValue("https://example.com/logo.png"))

        val prefix = KronixConfiguration.baseURL.trimEnd('/') + "/art/c/"
        assertEquals("c:0123456789abcdef01234567", KronixArtworkSync.remoteValue(prefix + "0123456789abcdef01234567.png"))
        assertNull(KronixArtworkSync.remoteValue(prefix + "0123456789ABCDEF01234567.png"))

        assertEquals("/abc12345.jpg", KronixArtworkSync.overridePathFor(ArtworkType.Backdrop, "abc12345"))
        assertEquals("/abc12345.png", KronixArtworkSync.overridePathFor(ArtworkType.ClearLogo, "abc12345"))
        assertEquals(prefix + "0123456789abcdef01234567.png", KronixArtworkSync.overridePathFor(ArtworkType.Card, "c:0123456789abcdef01234567"))
    }
}

class KronixArtworkSyncControllerTest {
    private val dir: Path = Files.createTempDirectory("veyra-kronix-artwork")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val vault = FileSecretVault(dir.resolve("vault.json"))
    private val store = KronixStore(dir.resolve("kronix.json"), vault)
    private val historyStore = WatchHistoryStore(dir.resolve("history.json"))
    private val progressStore = WatchProgressStore(dir.resolve("progress.json"))
    private val favorites = SavedTitlesStore(dir.resolve("favorites.json"))
    private val watchlist = SavedTitlesStore(dir.resolve("watchlist.json"))
    private val ratings = TitleRatingsStore(dir.resolve("ratings.json"))
    private val artwork = ArtworkOverrideStore(dir.resolve("artwork-overrides.json"))
    private val api = ArtworkSyncFakeApi()

    private fun controller(): KronixController = KronixController(
        store = store,
        historyStore = historyStore,
        progressStore = progressStore,
        favorites = favorites,
        watchlist = watchlist,
        ratings = ratings,
        api = api,
        clock = { 5_000_000L },
        scope = scope,
        artwork = artwork,
    )

    @AfterTest
    fun opruimen() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        dir.toFile().deleteRecursively()
    }

    private fun bookTokens() {
        store.saveTokens(KronixTokens("A", "R", 1_000_000_000L, "p1", "Stijn"))
        api.isAuthenticated = true
    }

    @Test
    fun artworkVanKronixKomtInDeStoreEnEigenKeuzeGaatDeDeurUit() = runBlocking {
        bookTokens()
        api.libraryRowsByKind["artwork"] = listOf(
            KronixLibraryRow(
                kind = "artwork",
                contentID = "tmdb:movie:604",
                title = "",
                score = null,
                updatedAt = 4_000L,
                poster = null,
                key = "tmdb:movie:604",
                valueJSON = """{"poster":"poster123","logo":"logo123"}""",
            ),
        )
        val c = controller()
        artwork.onChanged = { c.onArtworkChanged() }
        c.sync(full = true)

        assertEquals("/poster123.jpg", artwork.path(MediaKind.Movie, 604, ArtworkType.Poster))
        assertEquals("/logo123.png", artwork.path(MediaKind.Movie, 604, ArtworkType.ClearLogo))

        // Eigen keuze: in de wachtrij en na het versturen bij Kronix.
        artwork.set(MediaKind.Movie, 603, ArtworkType.Backdrop, "/eigen123.jpg")
        assertEquals(1, c.pendingOutbox)
        c.flushPending()
        assertEquals(0, c.pendingOutbox)
        var change = api.pushedLibrary.last { it.kind == "artwork" }
        assertEquals("tmdb:movie:603", change.contentID)
        assertFalse(change.deleted)
        assertEquals("eigen123", JSONObject(change.valueJSON!!).optString("backdrop"))

        // Terug naar automatisch: bij Kronix gaat de titel weg.
        artwork.set(MediaKind.Movie, 603, ArtworkType.Backdrop, null)
        c.flushPending()
        change = api.pushedLibrary.last { it.kind == "artwork" }
        assertEquals("tmdb:movie:603", change.contentID)
        assertTrue(change.deleted)

        // Een eigen webadres kan niet naar Kronix en blijft hier staan.
        artwork.set(MediaKind.Movie, 603, ArtworkType.ClearLogo, "https://example.com/logo.png")
        c.flushPending()
        assertEquals("https://example.com/logo.png", artwork.path(MediaKind.Movie, 603, ArtworkType.ClearLogo))
    }

    @Test
    fun andereKeuzeBijKronixWintMaarOngewijzigdeWaardeNiet() = runBlocking {
        bookTokens()
        api.libraryRowsByKind["artwork"] = listOf(
            KronixLibraryRow("artwork", "tmdb:tv:1396", "", null, 4_000L, null, "tmdb:tv:1396", """{"backdrop":"kronix123"}"""),
        )
        val c = controller()
        artwork.onChanged = { c.onArtworkChanged() }
        c.sync(full = true)
        assertEquals("/kronix123.jpg", artwork.path(MediaKind.Series, 1396, ArtworkType.Backdrop))

        // Eigen webadres blijft staan zolang Kronix niets nieuws zegt.
        artwork.set(MediaKind.Series, 1396, ArtworkType.Backdrop, "https://example.com/eigen.jpg")
        c.flushPending()
        c.sync(full = true)
        assertEquals("https://example.com/eigen.jpg", artwork.path(MediaKind.Series, 1396, ArtworkType.Backdrop))

        // Een nieuwe waarde bij Kronix wint wel.
        api.libraryRowsByKind["artwork"] = listOf(
            KronixLibraryRow("artwork", "tmdb:tv:1396", "", null, 5_000L, null, "tmdb:tv:1396", """{"backdrop":"nieuw123"}"""),
        )
        c.sync(full = true)
        assertEquals("/nieuw123.jpg", artwork.path(MediaKind.Series, 1396, ArtworkType.Backdrop))
    }

    @Test
    fun erEldersWeggehaaldeKeuzeGaatHierOokWeg() = runBlocking {
        bookTokens()
        api.libraryRowsByKind["artwork"] = listOf(
            KronixLibraryRow("artwork", "tmdb:movie:603", "", null, 4_000L, null, "tmdb:movie:603", """{"poster":"poster123"}"""),
        )
        val c = controller()
        c.sync(full = true)
        assertEquals("/poster123.jpg", artwork.path(MediaKind.Movie, 603, ArtworkType.Poster))

        api.libraryRowsByKind["artwork"] = emptyList()
        c.sync(full = true)
        assertNull(artwork.path(MediaKind.Movie, 603, ArtworkType.Poster))
    }
}

private class ArtworkSyncFakeApi : KronixApi {
    override val isConfigured: Boolean = true
    override var isAuthenticated: Boolean = false
    val pushedLibrary = ArrayList<KronixLibraryChange>()
    val libraryRowsByKind = HashMap<String, List<KronixLibraryRow>>()

    override fun signOut() {
        isAuthenticated = false
    }

    override suspend fun deviceCode(): KronixDeviceCode = error("geen code")
    override suspend fun pollDeviceToken(code: KronixDeviceCode): KronixTokens? = null
    override suspend fun pushEvents(events: List<WatchEvent>): KronixPushResult = KronixPushResult(events.size, 0)
    override suspend fun scrobblePause(contentID: String, title: String, percent: Double) = Unit
    override suspend fun removeFromHistory(contentID: String, at: Long) = Unit
    override suspend fun pushLibrary(changes: List<KronixLibraryChange>) {
        pushedLibrary += changes
    }

    override suspend fun libraryRows(kind: String): List<KronixLibraryRow> = libraryRowsByKind[kind].orEmpty()
    override suspend fun history(before: String?, limit: Int): Pair<List<KronixHistoryItem>, String?> = emptyList<KronixHistoryItem>() to null
    override suspend fun progress(maxRows: Int): List<KronixProgressRow> = emptyList()
    override suspend fun changes(after: Long?, limit: Int, wait: Int): KronixChangePage = KronixChangePage(emptyList(), 1L, false)
}
