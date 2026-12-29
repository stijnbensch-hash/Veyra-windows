package com.veyra.windows.data.playback

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SubtitleSessionRuleTest {
    @Test
    fun turningSubtitlesOffKeepsThemOffUntilTheViewerPicksOne() {
        val fresh = SubtitleSessionState()
        assertTrue(fresh.shouldAutoSelect())

        val off = fresh.afterUserTurnedOff()
        assertFalse(off.shouldAutoSelect())
        // Een volgende aflevering erft dezelfde stand, zonder nog iets te veranderen.
        assertFalse(off.shouldAutoSelect())

        assertTrue(off.afterUserChoice().shouldAutoSelect())
    }
}
