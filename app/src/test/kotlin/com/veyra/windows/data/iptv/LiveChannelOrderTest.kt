package com.veyra.windows.data.iptv

import kotlin.test.Test
import kotlin.test.assertEquals

class LiveChannelOrderTest {
    private val ids = listOf("a", "weg", "b", "c")
    private val shown = listOf("a", "b", "c")

    @Test
    fun aChannelMovesOnePlaceInWhatTheViewerSees() {
        assertEquals(listOf("weg", "b", "a", "c"), LiveChannelOrder.moved(ids, shown, "a", 1))
        assertEquals(listOf("a", "weg", "c", "b"), LiveChannelOrder.moved(ids, shown, "c", -1))
    }

    @Test
    fun theEndsStayPut() {
        assertEquals(ids, LiveChannelOrder.moved(ids, shown, "a", -1))
        assertEquals(ids, LiveChannelOrder.moved(ids, shown, "c", 1))
        assertEquals(ids, LiveChannelOrder.moved(ids, shown, "onbekend", 1))
    }
}
