package com.veyra.windows.data

import com.veyra.windows.data.settings.VeyraClock
import java.time.LocalTime
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TimeFormatTest {
    @Test
    fun twentyFourHourClockFormatsAsHHmm() {
        VeyraClock.configure(TimeFormatStyle.Clock24)
        val nl = Locale.forLanguageTag("nl-NL")
        assertEquals("18:30", VeyraClock.format(LocalTime.of(18, 30), nl))
        assertFalse(VeyraClock.uses12Hour(nl))
        VeyraClock.configure(TimeFormatStyle.System)
    }

    @Test
    fun twelveHourClockShowsAmPm() {
        VeyraClock.configure(TimeFormatStyle.Clock12)
        val us = Locale.US
        assertEquals("6:30 PM", VeyraClock.format(LocalTime.of(18, 30), us))
        assertTrue(VeyraClock.uses12Hour(us))
        VeyraClock.configure(TimeFormatStyle.System)
    }

    @Test
    fun systemFollowsLocalePattern() {
        VeyraClock.configure(TimeFormatStyle.System)
        assertTrue(VeyraClock.uses12Hour(Locale.US))
        assertFalse(VeyraClock.uses12Hour(Locale.forLanguageTag("nl-NL")))
    }
}
