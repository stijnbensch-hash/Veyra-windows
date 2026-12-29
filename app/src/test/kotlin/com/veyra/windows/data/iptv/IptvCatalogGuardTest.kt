package com.veyra.windows.data.iptv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IptvCatalogGuardTest {
    private fun channel(id: String, group: String?) = IptvChannel(
        id = id,
        name = "Zender $id",
        streamUrl = "http://example.invalid/$id",
        group = group,
    )

    @Test
    fun aListWithOnlyRadioStreamsIsNotComplete() {
        val radio = IptvCatalogGuard.radioGroups(
            listOf(IptvCategory("1", "Nederland"), IptvCategory("2", "Radio")),
        )
        val channels = listOf(channel("a", "Radio"), channel("b", "Radio"))
        assertFalse(IptvCatalogGuard.looksComplete(channels, categoryCount = 2, radioGroups = radio))
        assertTrue(IptvCatalogGuard.isPartial(channels, 2, radio, previousCount = null))
    }

    @Test
    fun aListWithOneTvChannelIsCompleteEvenWithRadioCategories() {
        val radio = IptvCatalogGuard.radioGroups(
            listOf(IptvCategory("1", "Nederland"), IptvCategory("2", "Radio")),
        )
        val channels = listOf(channel("a", "Radio"), channel("b", "Nederland"))
        assertTrue(IptvCatalogGuard.looksComplete(channels, 2, radio))
        assertFalse(IptvCatalogGuard.isPartial(channels, 2, radio, previousCount = 2))

        // Een enige categorie mag nooit op radio worden afgekeurd.
        assertTrue(IptvCatalogGuard.looksComplete(listOf(channel("a", "Radio")), 1, radio))
    }

    @Test
    fun aSuddenShrinkOfMoreThanThreeQuartersIsPartial() {
        val previous = 100
        assertTrue(IptvCatalogGuard.isPartial(listOf(channel("a", "Nederland")), 2, emptySet(), previous))
        val kept = (1..26).map { channel("c$it", "Nederland") }
        assertFalse(IptvCatalogGuard.isPartial(kept, 2, emptySet(), previous))
        // Onder twintig eerdere zenders is een krimp geen bewijs van afkappen.
        assertFalse(IptvCatalogGuard.isPartial(listOf(channel("a", "Nederland")), 2, emptySet(), previousCount = 4))
    }

    @Test
    fun xTreamStreamsAllRadioLooksAtTheStreamType() {
        val radio = """
            [{"stream_id":1,"name":"Qmusic","stream_type":"radio_streams"},
             {"stream_id":2,"name":"Radio 2","stream_type":"radio"}]
        """.trimIndent()
        assertTrue(XtreamApi.streamsAllRadio(radio))
        val mixed = """
            [{"stream_id":1,"name":"NPO 1","stream_type":"live"},
             {"stream_id":2,"name":"Radio 2","stream_type":"radio"}]
        """.trimIndent()
        assertFalse(XtreamApi.streamsAllRadio(mixed))
        assertFalse(XtreamApi.streamsAllRadio("[]"))
        assertEquals(setOf("2", "radio"), IptvCatalogGuard.radioGroups(listOf(IptvCategory("1", "NL"), IptvCategory("2", "Radio"))))
    }
}
