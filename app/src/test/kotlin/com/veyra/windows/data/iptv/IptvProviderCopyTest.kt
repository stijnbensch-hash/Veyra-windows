package com.veyra.windows.data.iptv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class IptvProviderCopyTest {
    private fun provider(id: String, name: String) = IptvProvider(
        id = id,
        kind = IptvSourceType.Xtream,
        name = name,
        serverUrl = "http://portal.example.com:8080",
        username = "user",
        password = "secret",
    )

    @Test
    fun naamWordtVolgnummerZonderCijferAchtePlakken() {
        assertEquals("Naam2", IptvProviderCopy.suggestedName("Naam", emptySet()))
        assertEquals("Naam3", IptvProviderCopy.suggestedName("Naam", setOf("Naam", "Naam2")))
        assertEquals("Naam3", IptvProviderCopy.suggestedName("Naam2", setOf("Naam", "Naam2")))
        assertEquals("Kanaal 24 2", IptvProviderCopy.suggestedName("Kanaal 24", setOf("Kanaal 24")))
        assertEquals("Kanaal 24 3", IptvProviderCopy.suggestedName("Kanaal 24", setOf("Kanaal 24", "Kanaal 24 2")))
    }

    @Test
    fun kopieNeemtFavorietenMappenEnVerborgenCategorieenMee() {
        val source = provider("p1", "Naam")
        val state = IptvPersistedState(
            providers = listOf(source),
            favoriteChannelIds = listOf("xt-p1-1", "xt-p1-2"),
            recentChannelIds = listOf("xt-p1-2"),
            multiviewChannelIds = listOf("m3u-p1-9"),
            folders = listOf(LiveFolder(id = "f1", title = "Sport", channelIds = listOf("xt-p1-1", "xt-ander-1"))),
            hiddenCategories = listOf("p1:films", "ander:films"),
            hiddenFilmCategories = listOf("p1:7"),
            hiddenSeriesCategories = listOf("ander:7"),
            hiddenChannelIds = listOf("xt-p1-1", "xt-ander-1"),
            channelNames = mapOf("xt-p1-1" to "Eigen 1", "xt-ander-1" to "Blijf"),
            channelLogos = mapOf("m3u-p1-9" to "https://example.com/logo.png"),
        )
        val next = assertNotNull(IptvProviderCopy.duplicate(state, "p1", newId = "p2"))
        assertEquals(2, next.providers.size)
        assertEquals("Naam2", next.providers.last().name)
        assertEquals("p2", next.providers.last().id)
        assertEquals("secret", next.providers.last().password)
        assertEquals(
            listOf("xt-p1-1", "xt-p1-2", "xt-p2-1", "xt-p2-2"),
            next.favoriteChannelIds,
        )
        assertEquals(listOf("xt-p1-2", "xt-p2-2"), next.recentChannelIds)
        assertEquals(listOf("m3u-p1-9", "m3u-p2-9"), next.multiviewChannelIds)
        assertEquals(listOf("xt-p1-1", "xt-ander-1", "xt-p2-1"), next.hiddenChannelIds)
        assertEquals(listOf("p1:films", "ander:films", "p2:films"), next.hiddenCategories)
        assertEquals(listOf("p1:7", "p2:7"), next.hiddenFilmCategories)
        assertEquals(listOf("ander:7"), next.hiddenSeriesCategories)
        assertEquals("Eigen 1", next.channelNames["xt-p1-1"])
        assertEquals("Eigen 1", next.channelNames["xt-p2-1"])
        assertEquals("Blijf", next.channelNames["xt-ander-1"])
        assertEquals("https://example.com/logo.png", next.channelLogos["m3u-p2-9"])
        val copiedFolder = next.folders.firstOrNull { it.id != "f1" }
        assertNotNull(copiedFolder)
        assertEquals("Sport", copiedFolder.title)
        assertEquals(listOf("xt-p2-1"), copiedFolder.channelIds)
        assertTrue(next.folders.any { it.id == "f1" && it.channelIds == listOf("xt-p1-1", "xt-ander-1") })
    }

    @Test
    fun onbekendeProviderGeeftNull() {
        val state = IptvPersistedState(providers = listOf(provider("p1", "Naam")))
        assertEquals(null, IptvProviderCopy.duplicate(state, "bestaat-niet"))
    }
}
