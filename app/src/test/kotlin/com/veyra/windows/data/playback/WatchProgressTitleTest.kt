package com.veyra.windows.data.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WatchProgressTitleTest {
    @Test
    fun ruweTmdbSleutelWordtGeenTitelOpEenKaart() {
        assertTrue(isRawContentTitle("tmdb:tv:1399:2:1"))
        assertTrue(isRawContentTitle("TMDB:movie:603"))
        assertFalse(isRawContentTitle("House of the Dragon"))
        assertFalse(isRawContentTitle(""))
        assertEquals("", cleanEntryTitle("tmdb:movie:603"))
        assertEquals("", cleanEntryTitle("tmdb:tv:1399:2:1"))
        assertEquals("", cleanEntryTitle("   "))
        assertEquals("", cleanEntryTitle(null))
        assertEquals("House of the Dragon", cleanEntryTitle(" House of the Dragon "))
    }
}
