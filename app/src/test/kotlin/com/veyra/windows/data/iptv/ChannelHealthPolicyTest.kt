package com.veyra.windows.data.iptv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelHealthPolicyTest {
    @Test
    fun eenZenderDieWerktBlijftEenHalfUurGroen() {
        val at = 1_000L
        val status = ChannelHealthStatus.Online
        assertFalse(ChannelHealthPolicy.mayCheck(status, at, at + ChannelHealthPolicy.ONLINE_CACHE_MS - 1))
        assertTrue(ChannelHealthPolicy.mayCheck(status, at, at + ChannelHealthPolicy.ONLINE_CACHE_MS))
    }

    @Test
    fun eenRodeOfOnbekendeZenderMagNaVijfMinutenOpnieuw() {
        val at = 1_000L
        for (status in listOf(ChannelHealthStatus.Offline, ChannelHealthStatus.Unknown, null)) {
            assertFalse(ChannelHealthPolicy.mayCheck(status, at, at + ChannelHealthPolicy.CACHE_MS - 1))
            assertTrue(ChannelHealthPolicy.mayCheck(status, at, at + ChannelHealthPolicy.CACHE_MS))
        }
        assertTrue(ChannelHealthPolicy.mayCheck(ChannelHealthStatus.Offline, null, at))
    }

    @Test
    fun tijdensEnVlakNaAfspelenWordtErNietGecontroleerd() {
        assertTrue(ChannelHealthPolicy.mayQueue(activePlayers = 0, quietUntil = 0L, now = 1_000L))
        assertFalse(ChannelHealthPolicy.mayQueue(activePlayers = 1, quietUntil = 0L, now = 1_000L))
        assertFalse(ChannelHealthPolicy.mayQueue(activePlayers = 0, quietUntil = 16_000L, now = 1_000L))
        assertTrue(ChannelHealthPolicy.mayQueue(activePlayers = 0, quietUntil = 16_000L, now = 16_000L))
    }
}
