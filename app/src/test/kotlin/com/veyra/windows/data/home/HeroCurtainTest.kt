package com.veyra.windows.data.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HeroCurtainTest {
    @Test
    fun afterASwitchOnlyThePictureShowsForAMoment() {
        val now = 100_000L
        assertEquals(
            HeroCurtainStage.Picture,
            HeroCurtain.stand(now, freshSince = now - 600L, lastInput = now - 10_000L),
        )
        assertEquals(
            HeroCurtainStage.Resting,
            HeroCurtain.stand(now, freshSince = now - 2_000L, lastInput = now - 10_000L),
        )
    }

    @Test
    fun afterEightSecondsWithoutInputOnlyTheLogoRemains() {
        val now = 100_000L
        assertEquals(HeroCurtainStage.Open, HeroCurtain.stand(now, null, lastInput = now - 7_000L))
        assertEquals(HeroCurtainStage.Resting, HeroCurtain.stand(now, null, lastInput = now - 8_000L))
    }

    @Test
    fun touchingTheScreenBringsTheTextBackImmediately() {
        val now = 100_000L
        assertEquals(
            HeroCurtainStage.Open,
            HeroCurtain.stand(now, freshSince = now - 10_000L, lastInput = now - 100L, touched = true),
        )
    }

    @Test
    fun onLaunchEverythingStaysHiddenUntilTheFirstInput() {
        val now = 100_000L
        assertEquals(
            HeroCurtainStage.Picture,
            HeroCurtain.stand(now, freshSince = null, lastInput = now, touched = false),
        )
        assertEquals(
            HeroCurtainStage.Picture,
            HeroCurtain.stand(now, freshSince = now - 500L, lastInput = now, touched = false),
        )
        assertEquals(
            HeroCurtainStage.Resting,
            HeroCurtain.stand(now, freshSince = now - 2_000L, lastInput = now, touched = false),
        )
        assertEquals(
            HeroCurtainStage.Open,
            HeroCurtain.stand(now, freshSince = now - 2_000L, lastInput = now, touched = true),
        )
    }

    @Test
    fun theShadeUnderTheHeroHalvesInRestAndLeavesOnlyThePictureAtFirst() {
        assertEquals(1f, HeroCurtainStage.Open.shadeOpacity)
        assertEquals(0f, HeroCurtainStage.Picture.shadeOpacity)
        assertEquals(0.5f, HeroCurtainStage.Resting.shadeOpacity)
    }

    @Test
    fun userActivityStartsUntouchedAndNotesInput() {
        UserActivity.reset(1_000L, touched = false)
        assertTrue(!UserActivity.hasBeenTouched)
        UserActivity.note(2_500L)
        assertTrue(UserActivity.hasBeenTouched)
        assertEquals(2_500L, UserActivity.lastInputAt)
        UserActivity.reopened(3_000L)
        assertTrue(!UserActivity.hasBeenTouched)
        assertEquals(3_000L, UserActivity.lastInputAt)
        UserActivity.reset(System.currentTimeMillis(), touched = false)
    }
}
