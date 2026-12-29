package com.veyra.windows.data.artwork

import com.veyra.windows.data.MediaKind
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ArtworkOverrideStoreTest {
    @Test
    fun setAndClearPerTitleAndType() {
        val file = Files.createTempFile("artwork-overrides", ".json")
        Files.delete(file)
        val store = ArtworkOverrideStore(file)
        assertNull(store.path(MediaKind.Movie, 603, ArtworkType.Backdrop))

        store.set(MediaKind.Movie, 603, ArtworkType.Backdrop, "/alt.jpg")
        assertEquals("/alt.jpg", store.path(MediaKind.Movie, 603, ArtworkType.Backdrop))
        assertNull(store.path(MediaKind.Series, 603, ArtworkType.Backdrop))
        assertNull(store.path(MediaKind.Movie, 603, ArtworkType.Poster))

        store.set(MediaKind.Movie, 603, ArtworkType.Poster, "/poster.jpg")
        store.clear(MediaKind.Movie, 603)
        assertNull(store.path(MediaKind.Movie, 603, ArtworkType.Backdrop))
        assertNull(store.path(MediaKind.Movie, 603, ArtworkType.Poster))
    }

    @Test
    fun clearLogoAndCardUseAppleStorageKeys() {
        val file = Files.createTempFile("artwork-overrides", ".json")
        Files.delete(file)
        val store = ArtworkOverrideStore(file)

        store.set(MediaKind.Movie, 603, ArtworkType.ClearLogo, "/logo.png")
        store.set(MediaKind.Series, 1396, ArtworkType.Card, "/card.jpg")
        assertEquals(
            mapOf(
                "movie:603#clearLogo" to "/logo.png",
                "series:1396#card" to "/card.jpg",
            ),
            store.all(),
        )
        assertEquals("/logo.png", store.path(MediaKind.Movie, 603, ArtworkType.ClearLogo))
        assertEquals("/card.jpg", store.path(MediaKind.Series, 1396, ArtworkType.Card))

        store.set(MediaKind.Movie, 603, ArtworkType.ClearLogo, null)
        assertNull(store.path(MediaKind.Movie, 603, ArtworkType.ClearLogo))
        assertEquals("/card.jpg", store.path(MediaKind.Series, 1396, ArtworkType.Card))
    }

    @Test
    fun ownAddressResolvesAsIsAndTmdbPathGetsTmdbPrefix() {
        val file = Files.createTempFile("artwork-overrides", ".json")
        Files.delete(file)
        val store = ArtworkOverrideStore(file)
        ArtworkOverrides.store = store
        try {
            store.set(MediaKind.Movie, 603, ArtworkType.ClearLogo, "https://example.com/logo.png")
            assertEquals("https://example.com/logo.png", ArtworkOverrides.clearLogoUrl(MediaKind.Movie, 603))

            store.set(MediaKind.Movie, 603, ArtworkType.Backdrop, "/backdrop.jpg")
            assertEquals(
                "https://image.tmdb.org/t/p/w1280/backdrop.jpg",
                ArtworkOverrides.url(MediaKind.Movie, 603, ArtworkType.Backdrop),
            )

            store.set(MediaKind.Movie, 603, ArtworkType.Card, "http://example.com/card.jpg")
            assertEquals("http://example.com/card.jpg", ArtworkOverrides.url(MediaKind.Movie, 603, ArtworkType.Card, 780))
        } finally {
            ArtworkOverrides.store = null
        }
    }

    @Test
    fun everyChangeBumpsRevisionForRecomposition() {
        val file = Files.createTempFile("artwork-overrides", ".json")
        Files.delete(file)
        val store = ArtworkOverrideStore(file)
        val before = store.revision

        store.set(MediaKind.Movie, 603, ArtworkType.Backdrop, "/alt.jpg")
        assertEquals(before + 1, store.revision)
        // Dezelfde waarde nogmaals zetten verandert niets en tikt dus niet.
        store.set(MediaKind.Movie, 603, ArtworkType.Backdrop, "/alt.jpg")
        assertEquals(before + 1, store.revision)
        store.set(MediaKind.Movie, 603, ArtworkType.Backdrop, null)
        assertEquals(before + 2, store.revision)
    }

    @Test
    fun applyBatchSetsAndClearsInOneRevision() {
        val file = Files.createTempFile("artwork-overrides", ".json")
        Files.delete(file)
        val store = ArtworkOverrideStore(file)
        store.set(MediaKind.Movie, 603, ArtworkType.Backdrop, "/old.jpg")
        store.set(MediaKind.Movie, 603, ArtworkType.Poster, "/poster.jpg")
        val before = store.revision

        store.applyBatch(
            set = mapOf(
                "movie:603#backdrop" to "/new.jpg",
                "series:1396#clearLogo" to "/logo.png",
            ),
            clear = listOf("movie:603#poster"),
        )
        assertEquals(before + 1, store.revision)
        assertEquals("/new.jpg", store.path(MediaKind.Movie, 603, ArtworkType.Backdrop))
        assertEquals("/logo.png", store.path(MediaKind.Series, 1396, ArtworkType.ClearLogo))
        assertNull(store.path(MediaKind.Movie, 603, ArtworkType.Poster))
    }

    @Test
    fun canonicalKeyRoundTrips() {
        assertEquals("movie:603", ArtworkOverrideStore.canonicalKey(MediaKind.Movie, 603))
        assertEquals("series:1396", ArtworkOverrideStore.canonicalKey(MediaKind.Series, 1396))
        assertEquals(MediaKind.Movie to 603, ArtworkOverrideStore.parseCanonicalKey("movie:603"))
        assertEquals(MediaKind.Series to 1396, ArtworkOverrideStore.parseCanonicalKey("series:1396"))
        assertNull(ArtworkOverrideStore.parseCanonicalKey("music:1"))
        assertNull(ArtworkOverrideStore.parseCanonicalKey("movie:0"))
        assertEquals("movie:603#clearLogo", ArtworkOverrideStore.storageKey("movie:603", ArtworkType.ClearLogo))
    }
}
