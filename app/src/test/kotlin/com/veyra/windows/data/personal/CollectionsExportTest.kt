package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CollectionsExportTest {
    private fun item(id: Int, title: String, kind: MediaKind = MediaKind.Movie) = CatalogItem(
        id = id,
        kind = kind,
        title = title,
        overview = "",
        posterPath = "/p$id.jpg",
        backdropPath = "/b$id.jpg",
        year = "2020",
        rating = 8.0,
    )

    private fun sampleCollection(id: String, name: String): VeyraCollection = VeyraCollection(
        id = id,
        name = name,
        description = "Een reeks",
        items = listOf(
            CollectionItem.of(item(10, "Eerste"), 0, 1_000L),
            CollectionItem.of(item(20, "Tweede", MediaKind.Series), 1, 2_000L),
        ),
        sortMode = CollectionSortMode.ReleaseDate,
        artworkUrl = "https://image.tmdb.org/t/p/w780/art.jpg",
        createdAt = 1_000L,
        updatedAt = 3_000L,
    )

    @Test
    fun encodeAndDecodeRoundTrip() {
        val original = listOf(sampleCollection("c1", "Mijn reeks"))
        val decoded = CollectionsExport.decode(CollectionsExport.encode(original))
        assertEquals(original, decoded)
    }

    @Test
    fun fileNameFollowsAppleRules() {
        assertEquals(
            "Veyra-collectie-Alien-Predator",
            CollectionsExport.fileName(listOf(sampleCollection("c1", "Alien/Predator"))),
        )
        assertEquals(
            "Veyra-collecties",
            CollectionsExport.fileName(listOf(sampleCollection("c1", "Een"), sampleCollection("c2", "Twee"))),
        )
        assertEquals("Veyra-collectie", CollectionsExport.fileName(listOf(sampleCollection("c1", "   "))))
    }

    @Test
    fun importBackupSkipsExistingIdsAndNamesAndSaves() {
        val dir = Files.createTempDirectory("veyra-collections-export")
        val file = dir.resolve("collections.json")
        val store = CollectionsStore(file)
        val existing = store.create("Bestaand")
        val exported = listOf(
            sampleCollection("new-1", "Mijn reeks"),
            sampleCollection("new-2", "BESTAAND"),
            VeyraCollection(id = existing.id, name = "Andere naam"),
        )
        val text = CollectionsExport.encode(exported)

        val added = store.importBackup(text)
        assertEquals(1, added)
        assertEquals(listOf("Bestaand", "Mijn reeks"), store.all().map { it.name })
        // De toevoeging staat ook op schijf.
        val reloaded = CollectionsStore(file)
        assertEquals(listOf("Bestaand", "Mijn reeks"), reloaded.all().map { it.name })
        assertEquals(2, reloaded.collection("new-1")?.items?.size)
    }

    @Test
    fun importBackupRejectsNonCollectionFiles() {
        val dir = Files.createTempDirectory("veyra-collections-export")
        val store = CollectionsStore(dir.resolve("collections.json"))
        assertNull(store.importBackup("{\"geen\": \"lijst\"}"))
        assertNull(store.importBackup("geen json"))
        assertEquals(0, store.importBackup("[]"))
        assertTrue(store.all().isEmpty())
    }

    @Test
    fun writeAddsJsonExtensionAndRoundTrips() {
        val dir = Files.createTempDirectory("veyra-collections-write")
        val target = dir.resolve("export/Veyra-collecties")
        val collections = listOf(sampleCollection("c1", "Eén"))
        val written = CollectionsExport.write(target, collections).getOrThrow()
        assertEquals("Veyra-collecties.json", written.fileName.toString())
        assertNotNull(CollectionsExport.decode(Files.readString(written)))
        assertEquals(collections, CollectionsExport.decode(Files.readString(written)))
    }
}
