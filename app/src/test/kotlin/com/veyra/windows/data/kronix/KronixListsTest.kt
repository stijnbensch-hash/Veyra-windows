package com.veyra.windows.data.kronix

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KronixListsTest {
    private fun row(kind: String, key: String, contentID: String, value: String, poster: String? = null) =
        KronixLibraryRow(
            kind = kind,
            contentID = contentID,
            title = "",
            score = null,
            updatedAt = 1_000L,
            poster = poster,
            key = key,
            valueJSON = JSONObject(value).toString(),
        )

    @Test
    fun lezerMaaktLijstenMetHunTitels() {
        val lists = KronixListParsers.lists(
            listRows = listOf(
                row("list", "list-b", "", """{"name":"Zaterdagavond","order":2,"kind":"titles"}"""),
                row("list", "list-a", "", """{"name":"Misdaad","order":1,"kind":"titles"}"""),
            ),
            entryRows = listOf(
                row("listEntry", "e1", "tmdb:movie:949", """{"listKey":"list-b","title":"Heat","position":2}"""),
                row("listEntry", "e2", "tmdb:tv:1396", """{"listKey":"list-b","title":"Breaking Bad","position":1}""", poster = "/art/w342/x.jpg"),
                row("listEntry", "e3", "tmdb:movie:603", """{"title":"zonder lijst","position":1}"""),
            ),
        )
        assertEquals(listOf("list-a", "list-b"), lists.map { it.id })
        assertEquals("Misdaad", lists.first().name)
        val second = lists.last()
        assertEquals(listOf("Breaking Bad", "Heat"), second.entries.map { it.title })
        assertEquals("/art/w342/x.jpg", second.entries.first().poster)
        assertTrue(second.contains("tmdb:movie:949"))
        assertFalse(second.contains("tmdb:movie:603"))
    }

    @Test
    fun alleenFilmEnSerieLijstenTellenAlsTitellijst() {
        val titleList = KronixList("a", "Films", 0.0, kind = "titles")
        val clipList = KronixList("b", "Clips", 1.0, entries = listOf(KronixListEntry("k", "musicvideo:itunes:1", "Clip", 1.0)), kind = null)
        val library = KronixList("musicvideo:library", "Bibliotheek", -1.0, kind = "musicvideo")
        val result = KronixListRule.titleLists(listOf(titleList, clipList, library))
        assertEquals(listOf("a"), result.map { it.id })
    }

    @Test
    fun inhoudsSleutelEnStabieleRegelSleutel() {
        val movie = CatalogItem(id = 603, kind = MediaKind.Movie, title = "The Matrix", overview = "", posterPath = null, backdropPath = null, year = "1999", rating = null)
        assertEquals("tmdb:movie:603", KronixListRule.contentIdFor(movie))
        val series = movie.copy(id = 1399, kind = MediaKind.Series, title = "Game of Thrones")
        assertEquals("tmdb:tv:1399", KronixListRule.contentIdFor(series))
        assertNull(KronixListRule.contentIdFor(movie.copy(id = 0)))
        // Zelfde lijst en titel geven altijd dezelfde sleutel; een andere lijst een andere.
        assertEquals(KronixListRule.stableKey("lijst-x", "tmdb:movie:603"), KronixListRule.stableKey("lijst-x", "tmdb:movie:603"))
        assertTrue(KronixListRule.stableKey("lijst-x", "tmdb:movie:603") != KronixListRule.stableKey("lijst-y", "tmdb:movie:603"))
    }
}
