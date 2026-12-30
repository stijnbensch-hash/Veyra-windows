package com.veyra.windows.data.shelves

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UserShelvesTest {
    private fun sample(): List<UserShelf> = listOf(
        UserShelf(
            id = "folder-1",
            title = "Avond",
            source = ShelfSource.Folder,
            children = listOf(
                UserShelf(
                    id = "discover-1",
                    title = "Verborgen parels",
                    source = ShelfSource.TmdbDiscover(
                        TmdbDiscoverQuery(
                            sortBy = "vote_average.desc",
                            voteCountGte = 250,
                            voteAverageGte = 7.5,
                            originalLanguage = "ja",
                            genres = listOf(28, 12),
                            yearFrom = 1990,
                            yearTo = 1999,
                            pages = 2,
                        ),
                        "Movie",
                    ),
                ),
                UserShelf(id = "trakt-1", title = "Mijn top", source = ShelfSource.Trakt("1234", "Mijn top")),
                UserShelf(id = "public-1", title = "Openbaar", source = ShelfSource.TraktPublic("999", "Openbaar")),
                UserShelf(id = "mdb-1", title = "MDB", source = ShelfSource.Mdb(42, "MDB")),
                UserShelf(id = "coll-1", title = "Collectie", source = ShelfSource.Collection("c1", "Collectie")),
                UserShelf(id = "preset-1", title = "Trending", source = ShelfSource.Tmdb(TmdbPreset.Trending)),
                UserShelf(id = "series-1", title = "Reeks", source = ShelfSource.TmdbCollection(10, "Star Wars")),
            ),
        ),
        UserShelf(id = "off-1", title = "Uit", enabled = false, source = ShelfSource.Tmdb(TmdbPreset.PopularMovies)),
    )

    @Test
    fun storageRoundTripsEverySourceAndKeepsTheTree() {
        val dir = Files.createTempDirectory("veyra-shelves-test")
        val file = dir.resolve("shelves.json")
        val store = UserShelfStore(file)
        val original = sample()
        store.save(original)
        assertEquals(original, store.load())
    }

    @Test
    fun anUnreadableFileIsKeptAsideAndLoadsEmpty() {
        val dir = Files.createTempDirectory("veyra-shelves-bad")
        val file = dir.resolve("shelves.json")
        Files.writeString(file, "{not json")
        val store = UserShelfStore(file)
        assertTrue(store.load().isEmpty())
        assertTrue(Files.exists(dir.resolve("shelves.unreadable.json")))
        assertFalse(Files.exists(file))
    }

    @Test
    fun leavesSkipDisabledShelvesAndOpenFolders() {
        val leaves = sample().flatMap { it.leaves }
        assertEquals(7, leaves.size)
        assertTrue(leaves.none { it.id == "off-1" })
        assertTrue(leaves.any { it.id == "discover-1" })
    }

    @Test
    fun logicLimitsDepthAndTotalAndSupportsMoveInto() {
        val item = UserShelf(id = "a", title = "A", source = ShelfSource.Tmdb(TmdbPreset.Trending))
        val folder = UserShelf(id = "f", title = "F", source = ShelfSource.Folder)
        val deepFolder = UserShelf(id = "g", title = "G", source = ShelfSource.Folder)
        val list = UserShelfLogic.add(UserShelfLogic.add(emptyList(), folder), item)
        assertEquals(2, UserShelfLogic.count(list))
        val nested = UserShelfLogic.add(list, deepFolder, parentId = "f")
        assertNotNull(UserShelfLogic.find(nested, "g"))
        // A folder at level 3 with a child shelf would exceed the three-level limit.
        val third = UserShelfLogic.add(
            nested,
            UserShelf(id = "h", title = "H", source = ShelfSource.Folder),
            parentId = "g",
        )
        val tooDeep = assertFailsWith<IllegalArgumentException> {
            UserShelfLogic.add(
                third,
                UserShelf(id = "i", title = "I", source = ShelfSource.Tmdb(TmdbPreset.Trending)),
                parentId = "h",
            )
        }
        assertTrue(tooDeep.message!!.isNotBlank())
        val moved = UserShelfLogic.moveInto(third, "a", "g")
        assertTrue(UserShelfLogic.find(moved, "a")!!.id == "a")
        assertEquals(4, UserShelfLogic.count(moved))
        val movedBack = UserShelfLogic.moveInto(moved, "a", null)
        assertNull(UserShelfLogic.parentOf(movedBack, "a"))
    }

    @Test
    fun titlesAreTrimmedAndImagesMustBeHttps() {
        assertEquals("Mijn plank", UserShelfLogic.cleanTitle("  Mijn plank  "))
        assertFailsWith<IllegalArgumentException> { UserShelfLogic.cleanTitle("   ") }
        assertEquals("https://example.com/a.jpg", UserShelfLogic.cleanImage(" https://example.com/a.jpg "))
        assertNull(UserShelfLogic.cleanImage("  "))
        assertFailsWith<IllegalArgumentException> { UserShelfLogic.cleanImage("http://example.com/a.jpg") }
    }

    @Test
    fun curatedCatalogHasCategoriesWithUniqueShelves() {
        val categories = VeyraCuratedCatalog.categories()
        assertTrue(categories.size >= 10)
        val ids = categories.flatMap { it.shelves }.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        assertTrue(categories.all { it.shelves.isNotEmpty() })
        val folder = categories.first().makeFolder()
        assertTrue(folder.isFolder)
        assertEquals(categories.first().shelves.size, folder.children.size)
    }

    @Test
    fun discoverQuerySerializesFilters() {
        val query = TmdbDiscoverQuery(
            voteCountGte = 100,
            voteAverageGte = 7.0,
            genres = listOf(28),
            companies = listOf(420),
            crew = listOf(525),
            networks = listOf(213),
            keywords = listOf(1),
            watchProviderIDs = listOf(8),
            watchRegion = "NL",
            yearFrom = 2020,
            yearTo = 2024,
            pages = 2,
        )
        val shelf = UserShelf(id = "d", title = "D", source = ShelfSource.TmdbDiscover(query, "Series"))
        val dir = Files.createTempDirectory("veyra-shelves-query")
        val store = UserShelfStore(dir.resolve("shelves.json"))
        store.save(listOf(shelf))
        assertEquals(listOf(shelf), store.load())
    }
}
