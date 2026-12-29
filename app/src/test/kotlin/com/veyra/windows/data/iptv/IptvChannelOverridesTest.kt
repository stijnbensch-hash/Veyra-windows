package com.veyra.windows.data.iptv

import kotlin.test.Test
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
}
