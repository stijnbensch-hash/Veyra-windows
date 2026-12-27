package com.veyra.windows.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LaunchMetricsTest {
    @Test
    fun opstartAnimatieDuurtMinimaal2Komma6Seconde() {
        assertEquals(2.6f, VeyraLaunchMetrics.MINIMUM_VISIBLE_SECONDS, 0.0001f)
        assertEquals(
            VeyraLaunchMetrics.MINIMUM_VISIBLE_SECONDS,
            VeyraLaunchMetrics.REDUCE_MOTION_HOLD_SECONDS + VeyraLaunchMetrics.FADE_OUT_SECONDS,
            0.0001f,
        )
        assertEquals(0.45f, VeyraLaunchMetrics.FADE_OUT_SECONDS, 0.0001f)
        assertEquals(6.0f, VeyraLaunchMetrics.HOME_DEADLINE_SECONDS, 0.0001f)
    }

    @Test
    fun wachtOpHomeTotDeUitersteGrens() {
        assertTrue(VeyraLaunchMetrics.waitsForHome(homeReady = false, elapsedSeconds = 2.6f))
        assertFalse(VeyraLaunchMetrics.waitsForHome(homeReady = true, elapsedSeconds = 2.6f))
        assertTrue(VeyraLaunchMetrics.waitsForHome(homeReady = false, elapsedSeconds = 5.99f))
        assertFalse(VeyraLaunchMetrics.waitsForHome(homeReady = false, elapsedSeconds = 6.0f))
        assertFalse(VeyraLaunchMetrics.waitsForHome(homeReady = false, elapsedSeconds = 9.0f))
    }
}
