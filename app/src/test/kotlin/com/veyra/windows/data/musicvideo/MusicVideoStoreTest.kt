package com.veyra.windows.data.musicvideo

import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MusicVideoStoreTest {
    private class FakeCatalog(
        var search: List<MusicVideo> = emptyList(),
        var top: List<MusicVideo> = emptyList(),
        var artist: MusicVideoArtist? = null,
        var lookups: Map<Int, MusicVideo> = emptyMap(),
        var fail: Boolean = false,
    ) : MusicVideoSource {
        override suspend fun search(term: String, limit: Int): List<MusicVideo> {
            if (fail) throw MusicVideoCatalogException("storing")
            return search
        }

        override suspend fun top(limit: Int): List<MusicVideo> {
            if (fail) throw MusicVideoCatalogException("storing")
            return top
        }

        override suspend fun video(trackId: Int): MusicVideo? {
            if (fail) throw MusicVideoCatalogException("storing")
            return lookups[trackId]
        }

        override suspend fun artist(id: Int, limit: Int): MusicVideoArtist? {
            if (fail) throw MusicVideoCatalogException("storing")
            return artist
        }
    }

    private fun tempFile(): java.nio.file.Path {
        val dir = Files.createTempDirectory("veyra-musicvideo-test")
        return dir.resolve("musicvideos.json")
    }

    private fun clip(id: Int, title: String = "Clip $id", artist: String = "Anouk") =
        MusicVideo(
            contentId = MusicVideoIdentity.video(id),
            trackId = id,
            title = title,
            artist = artist,
            year = 2000 + id,
            artworkUrl = "https://is1-ssl.mzstatic.com/a.jpg",
        )

    @Test
    fun vasteLijstenBestaanEnCliptsKomenInDeJuisteLijst() {
        val path = tempFile()
        val store = MusicVideoStore(path = path, catalog = FakeCatalog())
        assertEquals(listOf("Bibliotheek", "Favorieten"), store.state.value.lists.map { it.name })

        val video = clip(1)
        store.toggleInLibrary(video)
        assertTrue(store.isInLibrary(video))
        assertEquals(listOf(video.contentId), store.list(MusicVideoListRule.LIBRARY_KEY)?.contentIds)
        assertEquals(0, store.list(MusicVideoListRule.LIBRARY_KEY)?.entries?.first()?.position)

        store.toggleFavorite(video)
        assertTrue(store.isFavorite(video))
        assertTrue(store.isInLibrary(video))

        store.toggleInLibrary(video)
        assertFalse(store.isInLibrary(video))
        assertTrue(store.isFavorite(video))

        // Herladen van schijf: de lijst en de inhoud blijven.
        val again = MusicVideoStore(path = path, catalog = FakeCatalog())
        assertTrue(again.isFavorite(video))
        assertFalse(again.isInLibrary(video))
    }

    @Test
    fun eigenLijstMakenHernoemenVerwijderenEnToevoegen() {
        val path = tempFile()
        var now = 1_000L
        val store = MusicVideoStore(path = path, catalog = FakeCatalog(), clock = { now })
        val list = store.createList("  Roadtrip  ")
        assertEquals("Roadtrip", list.name)
        assertEquals(MusicVideoListRule.KIND, list.kind)

        val video = clip(2)
        assertTrue(store.addToList(video, list.id))
        assertFalse(store.addToList(video, list.id), "dezelfde clip staat er niet twee keer in")
        assertFalse(store.canAddToList(video, store.list(list.id)!!))

        // Een eigen mediabestand heeft geen identiteit voor een lijst.
        val own = MusicVideo(contentId = "", title = "Eigen", libraryAccountId = "a", libraryItemId = "i")
        assertFalse(store.addToList(own, list.id))

        // createAndAdd hergebruikt een bestaande lijst met dezelfde naam.
        val third = clip(3)
        assertTrue(store.createAndAdd("roadtrip", third))
        assertEquals(1, store.state.value.lists.count { it.name.equals("Roadtrip", ignoreCase = true) })
        assertEquals(listOf(video.contentId, third.contentId), store.list(list.id)?.contentIds)

        store.renameList(list.id, "Zomer")
        assertEquals("Zomer", store.list(list.id)?.name)
        store.renameList(MusicVideoListRule.FAVORITES_KEY, "Mag niet")
        assertEquals("Favorieten", store.list(MusicVideoListRule.FAVORITES_KEY)?.name)

        store.removeFromList(video.contentId, list.id)
        assertEquals(listOf(third.contentId), store.list(list.id)?.contentIds)

        now = 2_000L
        store.deleteList(list.id)
        assertNull(store.list(list.id))
        store.deleteList(MusicVideoListRule.LIBRARY_KEY)
        assertNotNull(store.list(MusicVideoListRule.LIBRARY_KEY))
    }

    @Test
    fun wachtrijZonderStreamSmaakEnBekekenTellingBlijvenBewaard() {
        val path = tempFile()
        var now = 10_000L
        val store = MusicVideoStore(path = path, catalog = FakeCatalog(), clock = { now })
        val video = clip(1).copy(previewUrl = "https://example.com/p.m4v")
        store.saveQueue(listOf(video))
        assertNull(store.restoredQueue().single().previewUrl)

        store.note(video.contentId, MusicVideoShuffleRule.Outcome.Played)
        assertEquals(1, store.taste().clips[video.contentId]?.plays)

        store.recordWatch(video, startedAt = 0, endedAt = 60_000, positionMs = 60_000, durationMs = 60_000, completed = true)
        assertEquals(1, store.state.value.plays[video.contentId])
        // Te snel opnieuw: telt niet mee.
        store.recordWatch(video, startedAt = 120_000, endedAt = 180_000, positionMs = 60_000, durationMs = 60_000, completed = true)
        assertEquals(1, store.state.value.plays[video.contentId])
        // Geen kijkbeurt voor iets wat geen clip is.
        store.recordWatch(MusicVideo("tmdb:movie:1", title = "Film"), 0, 1_000, 1_000, 1_000, true)
        assertEquals(1, store.state.value.plays[video.contentId])

        val again = MusicVideoStore(path = path, catalog = FakeCatalog())
        assertEquals(listOf(video.contentId), again.restoredQueue().map { it.contentId })
        assertEquals(1, again.taste().clips[video.contentId]?.plays)
        assertEquals(1, again.state.value.plays[video.contentId])
        again.forgetTaste()
        assertTrue(again.taste().clips.isEmpty())
    }

    @Test
    fun zoekenEnVerversenVullenDeStand() = runBlocking {
        val found = clip(4, "Thriller", "Michael Jackson")
        val catalog = FakeCatalog(search = listOf(found), top = listOf(clip(5)))
        val store = MusicVideoStore(path = tempFile(), catalog = catalog)
        store.refresh(emptyList())
        assertEquals(listOf("Clip 5"), store.state.value.popular.map { it.title })
        assertNull(store.state.value.error)

        store.search("thriller")
        assertEquals("thriller", store.state.value.searchTerm)
        assertEquals(listOf("Thriller"), store.state.value.results?.map { it.title })

        store.clearSearch()
        assertNull(store.state.value.results)

        catalog.fail = true
        store.refresh(emptyList(), force = true)
        // De oude lijst blijft staan als de catalogus niet antwoordt.
        assertEquals(listOf("Clip 5"), store.state.value.popular.map { it.title })
        assertNull(store.state.value.error)

        val empty = MusicVideoStore(path = tempFile(), catalog = FakeCatalog(fail = true))
        empty.refresh(emptyList())
        assertEquals("De catalogus antwoordde niet.", empty.state.value.error)

        empty.search("x")
        assertEquals("storing", empty.state.value.error)
        assertNull(empty.state.value.results)
    }

    @Test
    fun artiestBevatCatalogusEnEigenClips() = runBlocking {
        val catalogClip = clip(1, "One", "Anouk")
        val catalog = FakeCatalog(artist = MusicVideoArtist("artist:itunes:9", 9, "Anouk", videos = listOf(catalogClip)))
        val store = MusicVideoStore(path = tempFile(), catalog = catalog)
        val artist = store.artist(9, "Anouk", emptyList())
        assertEquals("Anouk", artist?.name)
        assertEquals(listOf("One"), artist?.videos?.map { it.title })
        assertNull(store.artist(0, "Onbekend", emptyList()))
    }

    @Test
    fun voorbeeldViaDeCatalogusEnGeenBronZonderServer() = runBlocking {
        val lookup = clip(7, "Thriller").copy(previewUrl = "https://video-ssl.itunes.apple.com/p.m4v")
        val catalog = FakeCatalog(lookups = mapOf(7 to lookup))
        val stored = clip(7, "Thriller")
        val preview = MusicVideoPlayback.preview(stored, catalog)
        assertEquals("https://video-ssl.itunes.apple.com/p.m4v", preview?.url)
        assertTrue(preview?.isPreview == true)
        assertEquals(MusicVideoPlayback.USER_ASKED, preview?.reason)
        assertNull(MusicVideoPlayback.preview(clip(8, "Geen fragment"), catalog))
        assertNull(MusicVideoPlayback.resolve(stored, emptyList()))
        assertEquals(MusicVideoPlayback.NO_SERVER, musicVideoNoSourceReason(stored, emptyList()))
    }
}
