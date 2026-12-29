package com.veyra.windows.data.servers

import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StreamBitrateCapTest {
    @Test
    fun `only bitrates above the cap exceed it`() {
        assertFalse(StreamBitrateCap.exceeds(kbps = 12_000, limit = 0))
        assertFalse(StreamBitrateCap.exceeds(kbps = 8_000, limit = 8_000))
        assertTrue(StreamBitrateCap.exceeds(kbps = 8_001, limit = 8_000))
    }

    @Test
    fun `jellyfin bitrates are in bits per second`() {
        assertFalse(StreamBitrateCap.exceedsBps(bps = 8_000_000, limit = 8_000))
        assertTrue(StreamBitrateCap.exceedsBps(bps = 8_000_001, limit = 8_000))
    }

    @Test
    fun `plex transcode URL carries the cap and the title path`() {
        val url = StreamBitrateCap.plexUrl(
            serverUrl = "http://192.168.1.10:32400",
            token = "tok",
            ratingKey = "42",
            mediaIndex = 1,
            maxVideoBitrateKbps = 8_000,
            clientIdentifier = "device-1",
        )
        assertNotNull(url)
        assertTrue(url.startsWith("http://192.168.1.10:32400/video/:/transcode/universal/start.m3u8?"))
        assertTrue("path=%2Flibrary%2Fmetadata%2F42" in url)
        assertTrue("maxVideoBitrate=8000" in url)
        assertTrue("mediaIndex=1" in url)
        assertTrue("X-Plex-Token=tok" in url)
        assertNull(
            StreamBitrateCap.plexUrl("http://192.168.1.10:32400", "tok", "42", 1, 0, "device-1"),
        )
    }

    @Test
    fun `jellyfin transcode URL carries item source and cap`() {
        val base = "http://192.168.1.20:8096".toHttpUrl()
        val url = StreamBitrateCap.jellyfinUrl(base, "tok", "item9", "src7", 4_000, "device-2")
        assertNotNull(url)
        assertTrue(url.startsWith("http://192.168.1.20:8096/Videos/item9/master.m3u8?"))
        assertTrue("MediaSourceId=src7" in url)
        assertTrue("MaxStreamingBitrate=4000000" in url)
        assertTrue("api_key=tok" in url)
        assertEquals("4 Mbps", StreamBitrateCap.megabytesLabel(4_000))
    }
}
