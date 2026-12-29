package com.veyra.windows.data.iptv

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IptvPlaybackSettingsTest {
    @Test
    fun `defaults follow Apple`() {
        val settings = IptvPlaybackSettings()
        assertEquals(IptvGuideTheme.Colourful, settings.guideTheme)
        assertTrue(settings.hideCountryPrefix)
        assertEquals(IptvBufferDuration.None, settings.bufferDuration)
        assertEquals(IptvCatchUpOffsetMode.Automatic, settings.catchUpOffsetMode)
        assertEquals(IptvCacheRefreshInterval.SixHours, settings.refreshChannelsInterval)
        assertEquals(IptvCacheRefreshInterval.TwelveHours, settings.refreshEPGInterval)
        assertTrue(settings.autoRefreshOnForeground)
    }

    @Test
    fun `manual catch-up offset only counts when manual`() {
        val automatic = IptvPlaybackSettings(catchUpOffsetManualSeconds = 120)
        assertEquals(0, automatic.catchUpOffsetSeconds)
        val manual = automatic.copy(catchUpOffsetMode = IptvCatchUpOffsetMode.Manual)
        assertEquals(120, manual.catchUpOffsetSeconds)
        assertEquals(3_600, manual.copy(catchUpOffsetManualSeconds = 9_999).catchUpOffsetSeconds)
    }

    @Test
    fun `refresh interval millis and never`() {
        assertEquals(21_600_000L, IptvCacheRefreshInterval.SixHours.millis)
        assertEquals(Long.MAX_VALUE, IptvCacheRefreshInterval.Never.millis)
    }

    @Test
    fun `configure and update round trip through the settings file`() {
        val dir = Files.createTempDirectory("veyra-iptv-playback")
        val file = dir.resolve("iptv-settings.json")
        IptvPlayback.configure(file)
        assertTrue(IptvPlayback.settings.hideCountryPrefix)
        IptvPlayback.update(
            IptvPlaybackSettings(
                guideTheme = IptvGuideTheme.Black,
                hideCountryPrefix = false,
                bufferDuration = IptvBufferDuration.FiveSeconds,
                catchUpOffsetMode = IptvCatchUpOffsetMode.Manual,
                catchUpOffsetManualSeconds = -60,
                refreshChannelsInterval = IptvCacheRefreshInterval.OneHour,
                refreshEPGInterval = IptvCacheRefreshInterval.Never,
                autoRefreshOnForeground = false,
            ),
        )
        IptvPlayback.configure(file)
        val loaded = IptvPlayback.settings
        assertEquals(IptvGuideTheme.Black, loaded.guideTheme)
        assertFalse(loaded.hideCountryPrefix)
        assertEquals(IptvBufferDuration.FiveSeconds, loaded.bufferDuration)
        assertEquals(-60, loaded.catchUpOffsetSeconds)
        assertEquals(IptvCacheRefreshInterval.OneHour, loaded.refreshChannelsInterval)
        assertEquals(IptvCacheRefreshInterval.Never, loaded.refreshEPGInterval)
        assertFalse(loaded.autoRefreshOnForeground)
        assertEquals("NL: NPO 1", IptvPlayback.channelName("NL: NPO 1"))
    }

    @Test
    fun `channel name hides the country code only when asked`() {
        IptvPlayback.configure(Files.createTempDirectory("veyra-iptv-name").resolve("iptv-settings.json"))
        IptvPlayback.update(IptvPlaybackSettings(hideCountryPrefix = true))
        assertEquals("NPO 1", IptvPlayback.channelName("NL: NPO 1"))
        IptvPlayback.update(IptvPlaybackSettings(hideCountryPrefix = false))
        assertEquals("NL: NPO 1", IptvPlayback.channelName("NL: NPO 1"))
    }
}
