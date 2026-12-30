package com.veyra.windows.data.iptv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "Vorige zender" en "Volgende zender" in de speler (Apple: `changeLiveChannel`). */
class LiveZapListTest {
    private fun channel(id: String) = IptvChannel(
        id = id,
        name = id,
        streamUrl = "http://iptv.example.com/$id.ts",
        providerId = "p1",
        providerName = "Provider",
    )

    private val abc = listOf(channel("a"), channel("b"), channel("c"))

    @Test
    fun walksThroughTheListAndStartsAgainAtTheEnd() {
        val list = LiveZapList(abc) { _, _ -> }
        assertEquals("b", list.neighbour("a", 1)?.id)
        assertEquals("a", list.neighbour("c", 1)?.id)
        assertEquals("c", list.neighbour("a", -1)?.id)
    }

    @Test
    fun aSingleChannelHasNowhereToGo() {
        val list = LiveZapList(listOf(channel("a"))) { _, _ -> }
        assertNull(list.neighbour("a", 1))
        assertFalse(list.step("a", 1))
    }

    @Test
    fun aChannelThatLeftTheListStartsAtAnEnd() {
        val list = LiveZapList(abc) { _, _ -> }
        assertEquals("a", list.neighbour("weg", 1)?.id)
        assertEquals("c", list.neighbour("weg", -1)?.id)
    }

    @Test
    fun theSameListComesAlongToTheNextChannel() {
        val opened = mutableListOf<String>()
        lateinit var kept: LiveZapList
        val list = LiveZapList(abc) { next, same ->
            opened += next.id
            kept = same
        }
        assertTrue(list.step("a", 1))
        assertTrue(kept.step("b", 1))
        assertEquals(listOf("b", "c"), opened)
    }

    @Test
    fun onlyAChannelCanBeZapped() {
        assertEquals("p1:7", LiveZapList.channelId("live:p1:7"))
        assertNull(LiveZapList.channelId("live-catchup:p1:7:1000"))
        assertNull(LiveZapList.channelId("tmdb:movie:1"))
    }
}
