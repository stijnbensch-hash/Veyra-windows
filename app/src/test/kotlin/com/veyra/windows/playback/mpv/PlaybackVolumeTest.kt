package com.veyra.windows.playback.mpv

import kotlin.test.Test
import kotlin.test.assertEquals

class PlaybackVolumeTest {
    @Test
    fun staptBinnenDeGrenzen() {
        assertEquals(105, PlaybackVolume.step(100, 5))
        assertEquals(95, PlaybackVolume.step(100, -5))
    }

    @Test
    fun blijftTussenNulEnMaximum() {
        assertEquals(0, PlaybackVolume.step(2, -5))
        assertEquals(PlaybackVolume.MAX, PlaybackVolume.step(128, 5))
        assertEquals(130, PlaybackVolume.MAX)
    }
}
