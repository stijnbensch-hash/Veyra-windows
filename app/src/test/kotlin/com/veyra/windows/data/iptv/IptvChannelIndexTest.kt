package com.veyra.windows.data.iptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IptvChannelIndexTest {
    private fun channel(id: String, name: String = id, group: String? = null) =
        IptvChannel(id = id, name = name, streamUrl = "http://example.test/$id.ts", group = group)

    @Test
    fun zoektEenZenderOpIdOp() {
        val first = channel("a", name = "Eerste")
        val second = channel("b", name = "Tweede")
        val index = IptvChannelIndex(listOf(first, second))
        assertEquals(first, index.channel("a"))
        assertEquals(second, index.channel("b"))
        assertNull(index.channel("ontbreekt"))
        assertTrue(index.contains("a"))
        assertFalse(index.contains("ontbreekt"))
    }

    @Test
    fun bijEenDubbeleIdWintDeEerste() {
        val first = channel("a", name = "Eerste")
        val duplicate = channel("a", name = "Tweede")
        val index = IptvChannelIndex(listOf(first, duplicate))
        assertEquals("Eerste", index.channel("a")?.name)
    }

    @Test
    fun deEersteZenderVanEenGroepWint() {
        val one = channel("a", group = "Sport")
        val two = channel("b", group = "Sport")
        val other = channel("c", group = "Nieuws")
        val index = IptvChannelIndex(listOf(channel("x"), one, two, other))
        assertEquals(one, index.firstInGroup("Sport"))
        assertEquals(other, index.firstInGroup("Nieuws"))
        assertNull(index.firstInGroup("Leeg"))
    }

    @Test
    fun eenLegeOfWitteGroepKrijgtGeenSleutel() {
        val index = IptvChannelIndex(listOf(channel("a", group = null), channel("b", group = ""), channel("c", group = "  ")))
        assertNull(index.firstInGroup(""))
        assertNull(index.firstInGroup("  "))
    }
}
