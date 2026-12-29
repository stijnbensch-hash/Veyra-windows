package com.veyra.windows.data.iptv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IptvChannelOverridesTest {
    @Test
    fun verborgenZenderEnVerborgenCategorieHoudenDeZenderWeg() {
        assertFalse(IptvChannelOverrides.isVisible("xt-p1-1", setOf("xt-p1-1")))
        assertFalse(IptvChannelOverrides.isVisible("xt-p1-1", emptySet(), "p1:radio", setOf("p1:radio")))
        assertTrue(IptvChannelOverrides.isVisible("xt-p1-1", setOf("xt-p1-2"), "p1:nieuws", setOf("p1:radio")))
    }

    @Test
    fun zenderZonderCategorieBlijftZichtbaar() {
        assertTrue(IptvChannelOverrides.isVisible("m3u-p1-1", emptySet(), null, emptySet()))
    }

    @Test
    fun eigenNaamBlijftOngewijzigdEnLogoVervangtHetBronlogo() {
        val channel = IptvChannel(
            id = "xt-p1-1",
            name = "NL: NPO 1 · HD",
            streamUrl = "https://example.com/1.m3u8",
            logoUrl = "https://example.com/bron.png",
        )
        val state = IptvPersistedState(
            channelNames = mapOf("xt-p1-1" to "NL: Mijn zender · HD"),
            channelLogos = mapOf("xt-p1-1" to "https://example.com/eigen.png"),
        )
        val applied = IptvChannelOverrides.apply(channel, state)
        assertEquals("NL: Mijn zender · HD", applied.name)
        assertEquals("https://example.com/eigen.png", applied.logoUrl)
        assertEquals(IptvPlayback.channelName(channel.name), IptvChannelOverrides.effectiveName(channel, emptyMap()))
        assertEquals("https://example.com/bron.png", IptvChannelOverrides.effectiveLogoUrl(channel, emptyMap()))
    }
}
