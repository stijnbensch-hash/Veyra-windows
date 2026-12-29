package com.veyra.windows.data.iptv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * De kijk-terug-regel voor een ontbrekende VOD-titel (Apple: `IPTVVODSourceProvider.mayLookAgain`,
 * `956563bc`): een catalogus van minder dan twee uur oud wordt niet opnieuw gedownload voor een titel
 * die er niet in staat, en de bewaarde lijst blijft tot zes uur bruikbaar.
 */
class IptvVodCatalogLookAgainTest {
    @Test
    fun binnenTweeUurNietOpnieuwVragen() {
        val loaded = 1_000_000L
        assertFalse(IptvVodCatalogLookAgain.mayLookAgain(loaded, loaded + 60 * 60_000L))
        assertFalse(IptvVodCatalogLookAgain.mayLookAgain(loaded, loaded + IptvVodCatalogLookAgain.LOOK_AGAIN_MS - 1))
    }

    @Test
    fun naTweeUurMagHetEenKeerOpnieuw() {
        val loaded = 1_000_000L
        assertTrue(IptvVodCatalogLookAgain.mayLookAgain(loaded, loaded + IptvVodCatalogLookAgain.LOOK_AGAIN_MS))
        assertTrue(IptvVodCatalogLookAgain.mayLookAgain(loaded, loaded + 3 * 60 * 60_000L))
    }

    @Test
    fun bewaardeLijstGeldtTotZesUur() {
        val loaded = 1_000_000L
        assertTrue(IptvVodCatalogLookAgain.fromCache(loaded, loaded + 5 * 60 * 60_000L))
        assertTrue(IptvVodCatalogLookAgain.mayLookAgain(loaded, loaded + 5 * 60 * 60_000L))
        assertFalse(IptvVodCatalogLookAgain.fromCache(loaded, loaded + IptvVodCatalogLookAgain.CACHE_LIFETIME_MS))
        assertFalse(IptvVodCatalogLookAgain.fromCache(loaded, loaded + 7 * 60 * 60_000L))
    }
}
