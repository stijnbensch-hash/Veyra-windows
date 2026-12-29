package com.veyra.windows.data.playback

import kotlin.test.Test
import kotlin.test.assertEquals

class StillWatchingRuleTest {
    @Test
    fun asksAfterFourHoursAndStopsAfterAMinuteWithoutAnAnswer() {
        val start = 1_000_000L
        val fourHours = start + StillWatchingRule.IDLE_TIMEOUT_MS
        assertEquals(
            StillWatchingRule.Action.None,
            StillWatchingRule.action(fourHours - 1, start, promptShown = false, allowed = true),
        )
        assertEquals(
            StillWatchingRule.Action.Prompt,
            StillWatchingRule.action(fourHours, start, promptShown = false, allowed = true),
        )
        assertEquals(
            StillWatchingRule.Action.None,
            StillWatchingRule.action(fourHours + 30_000L, start, promptShown = true, allowed = true),
        )
        assertEquals(
            StillWatchingRule.Action.Stop,
            StillWatchingRule.action(
                fourHours + StillWatchingRule.PROMPT_GRACE_MS,
                start,
                promptShown = true,
                allowed = true,
            ),
        )
    }

    @Test
    fun doesNotAskWhenThereIsNothingToWatchAndAnswersResetTheClock() {
        val start = 1_000_000L
        val fourHours = start + StillWatchingRule.IDLE_TIMEOUT_MS
        assertEquals(
            StillWatchingRule.Action.None,
            StillWatchingRule.action(fourHours + 10_000L, start, promptShown = false, allowed = false),
        )
        // Een nieuwe handeling zet de klok terug; de vraag verschijnt pas na weer vier uur.
        val activity = fourHours - 10_000L
        assertEquals(
            StillWatchingRule.Action.None,
            StillWatchingRule.action(activity + StillWatchingRule.IDLE_TIMEOUT_MS - 1, activity, promptShown = false, allowed = true),
        )
        // Een aflevering die vanzelf doorloopt laat de laatste handeling staan.
        assertEquals(
            StillWatchingRule.Action.Prompt,
            StillWatchingRule.action(activity + StillWatchingRule.IDLE_TIMEOUT_MS, activity, promptShown = false, allowed = true),
        )
    }
}
