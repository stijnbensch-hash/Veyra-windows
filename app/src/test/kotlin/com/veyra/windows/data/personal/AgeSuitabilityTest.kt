package com.veyra.windows.data.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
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
    fun `without a certification only family genres pass below sixteen`() {
        val young = AgeSuitability(12)
        assertFalse(young.allows(null, listOf("drama")))
        assertTrue(young.allows(null, listOf("animation")))
        assertFalse(young.allows("16", listOf("drama")))
        assertTrue(young.allows("9", listOf("drama")))
    }
}
