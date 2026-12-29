package com.veyra.windows.data.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WatchProfilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `profiles are bounded, unique and persisted`() {
        val file = folder.newFolder("data").toPath().resolve("profiles.json")
        val store = WatchProfilesStore(file)
        assertTrue(store.isDefault)
        assertTrue(store.add("  Sanne  "))
        assertFalse(store.add("sanne"))
        assertFalse(store.add("   "))
        assertTrue(store.add("Kinderen"))
        assertTrue(store.add("Gasten"))
        assertTrue(store.add("Slaapkamer"))
        assertFalse(store.add("Vijfde"))

        store.setActive("Kinderen")
        val reloaded = WatchProfilesStore(file)
        assertEquals(listOf("Sanne", "Kinderen", "Gasten", "Slaapkamer"), reloaded.names)
        assertEquals("Kinderen", reloaded.active)
    }

    @Test
    fun `kids kind limits live tv and exposes an age limit only while kids`() {
        val file = folder.newFolder("kids").toPath().resolve("profiles.json")
        val store = WatchProfilesStore(file)
        store.add("Kinderen")
        store.setActive("Kinderen")
        store.setKind(ProfileKind.KIDS, profile = "Kinderen")
        assertEquals(ProfileKind.KIDS, store.activeKind)
        store.setAgeLimit(9, profile = "Kinderen")
        assertEquals(9, store.activeAgeLimit)
        assertTrue(store.blocksLiveTv())
        assertEquals("profiel:Kinderen:kids:9", store.suggestionMark)

        store.setKind(ProfileKind.STANDARD, profile = "Kinderen")
        assertNull(store.activeAgeLimit)
        assertFalse(store.blocksLiveTv())
        assertEquals("profiel:Kinderen:standard:0", store.suggestionMark)
    }

    @Test
    fun `removing the active profile returns to the default`() {
        val file = folder.newFolder("remove").toPath().resolve("profiles.json")
        val store = WatchProfilesStore(file)
        store.add("Sanne")
        store.setActive("Sanne")
        store.setKind(ProfileKind.KIDS, profile = "Sanne")
        store.setAgeLimit(12, profile = "Sanne")
        store.remove("Sanne")
        assertTrue(store.isDefault)
        assertEquals(emptyList<String>(), store.names)
        val reloaded = WatchProfilesStore(file).snapshot()
        assertTrue(reloaded.kinds.isEmpty())
        assertTrue(reloaded.ageLimits.isEmpty())
    }

    @Test
    fun `certification ages and unknown values`() {
        assertEquals(0, WatchProfilesStore.minimumAge("AL"))
        assertEquals(6, WatchProfilesStore.minimumAge("6"))
        assertEquals(12, WatchProfilesStore.minimumAge("PG-13"))
        assertEquals(16, WatchProfilesStore.minimumAge("16"))
        assertEquals(18, WatchProfilesStore.minimumAge("TV-MA"))
        assertNull(WatchProfilesStore.minimumAge("onbekend"))
        assertTrue(WatchProfilesStore.allows(null, 9))
        assertTrue(WatchProfilesStore.allows("onbekend", 9))
        assertTrue(WatchProfilesStore.allows("6", 9))
        assertFalse(WatchProfilesStore.allows("16", 9))
    }
}
