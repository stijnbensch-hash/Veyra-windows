package com.veyra.windows.data.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.poster.PosterEnrichmentStore
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AgeSuitabilityTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun store(): WatchProfilesStore =
        WatchProfilesStore(folder.newFolder().toPath().resolve("profiles.json")).also {
            it.add("Kinderen")
            it.setActive("Kinderen")
            it.setKind(ProfileKind.KIDS, profile = "Kinderen")
        }

    @Test
    fun `standard profile has no suitability limit`() {
        val profiles = WatchProfilesStore(folder.newFolder().toPath().resolve("profiles.json"))
        assertNull(AgeSuitability.current(profiles))
    }

    @Test
    fun `kids profile without explicit limit uses twelve`() {
        assertEquals(12, AgeSuitability.current(store())?.limit)
    }

    @Test
    fun `heavy genres are blocked below sixteen`() {
        val young = AgeSuitability(12)
        assertFalse(young.allows(listOf("thriller")))
        assertFalse(young.allows("6", listOf("horror")))
        assertTrue(young.allows("6", listOf("animation")))
        assertTrue(AgeSuitability(16).allows("16", listOf("thriller")))
    }

    @Test
    fun `playback blocks heavy genres and known certifications but allows unknown ones`() {
        val young = AgeSuitability(12)
        assertFalse(young.allowsPlayback(listOf("thriller"), null))
        assertFalse(young.allowsPlayback(listOf("drama"), "16"))
        assertTrue(young.allowsPlayback(listOf("drama"), "9"))
        assertTrue(young.allowsPlayback(listOf("drama"), null))
        assertTrue(AgeSuitability(16).allowsPlayback(listOf("thriller"), "16"))
    }

    @Test
    fun `without a certification only family genres pass below sixteen`() {
        val young = AgeSuitability(12)
        assertFalse(young.allows(null, listOf("drama")))
        assertTrue(young.allows(null, listOf("animation")))
        assertFalse(young.allows("16", listOf("drama")))
        assertTrue(young.allows("9", listOf("drama")))
    }

    @Test
    fun `fitting keeps teen titles out and uses the remembered certification`() = runBlocking {
        val young = AgeSuitability(12)
        val horror = CatalogItem(1, MediaKind.Movie, "Horror", "", null, null, null, null, genreIds = listOf(27))
        val family = CatalogItem(2, MediaKind.Movie, "Familie", "", null, null, null, null, genreIds = listOf(10751))
        val drama = CatalogItem(3, MediaKind.Movie, "Drama", "", null, null, null, null, genreIds = listOf(18))
        val teen = CatalogItem(4, MediaKind.Movie, "Tieners", "", null, null, null, null, genreIds = listOf(18))
        PosterEnrichmentStore.rememberCertification(MediaKind.Movie, 3, "9")
        PosterEnrichmentStore.rememberCertification(MediaKind.Movie, 4, "16")
        val kept = young.fitting(listOf(horror, family, drama, teen), client = null)
        assertEquals(listOf(2, 3), kept.map { it.id })
    }
}
