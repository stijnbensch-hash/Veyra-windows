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
}
