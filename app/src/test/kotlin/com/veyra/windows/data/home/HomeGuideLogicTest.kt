package com.veyra.windows.data.home

import com.veyra.windows.data.iptv.IptvCatchUpRule
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class HomeGuideLogicTest {
    private val zone = ZoneOffset.UTC

    private fun ms(text: String): Long = LocalDateTime.parse(text).toInstant(zone).toEpochMilli()

    private fun channel(catchUp: Boolean = true): IptvChannel = IptvChannel(
        id = "c1",
        name = "NPO 1",
        streamUrl = "http://example.test/live/npo1/index.m3u8",
        catchUp = if (catchUp) IptvCatchUpRule(mode = "append") else null,
    )

    private fun programme(start: String, end: String, title: String = "Programma"): IptvProgramme =
        IptvProgramme(
            channelId = "c1",
            title = title,
            start = ms(start),
            end = ms(end),
        )

    @Test
    fun horizonEndsAtSixTheNextMorning() {
        assertEquals(ms("2026-12-28T06:00"), HomeGuideLogic.horizon(ms("2026-12-28T03:00"), zone))
        assertEquals(ms("2026-12-29T06:00"), HomeGuideLogic.horizon(ms("2026-12-28T06:00"), zone))
        assertEquals(ms("2026-12-29T06:00"), HomeGuideLogic.horizon(ms("2026-12-28T23:30"), zone))
    }

    @Test
    fun placementShowsPastCatchUpCurrentAndTheRestOfTheBroadcastDay() {
        val programmes = listOf(
            programme("2026-12-28T10:00", "2026-12-28T11:00", "Tien"),
            programme("2026-12-28T11:00", "2026-12-28T12:00", "Elf"),
            programme("2026-12-28T11:30", "2026-12-28T12:30", "Overlap"),
            programme("2026-12-28T12:00", "2026-12-28T13:00", "Nu"),
            programme("2026-12-28T13:00", "2026-12-28T14:00", "Straks"),
            programme("2026-12-28T23:00", "2026-12-29T01:00", "Nacht"),
            programme("2026-12-29T07:00", "2026-12-29T08:00", "Morgen"),
        )
        val placement = HomeGuideLogic.placement(channel(), programmes, ms("2026-12-28T12:15"), zone)
        assertEquals(listOf("Tien", "Elf"), placement.past.map { it.title })
        assertEquals(listOf("Nu", "Straks", "Nacht"), placement.upcoming.map { it.title })
        assertEquals("Nu", placement.current?.title)
        assertTrue(placement.finishedCatchUp)
        assertFalse(placement.behind)
        assertEquals(listOf("Tien", "Elf", "Nu", "Straks", "Nacht"), placement.shown.map { it.title })
    }

    @Test
    fun placementWithoutCatchUpArchiveLeavesPastEmpty() {
        val programmes = listOf(
            programme("2026-12-28T10:00", "2026-12-28T11:00", "Tien"),
            programme("2026-12-28T12:00", "2026-12-28T13:00", "Nu"),
        )
        val placement = HomeGuideLogic.placement(channel(catchUp = false), programmes, ms("2026-12-28T12:15"), zone)
        assertTrue(placement.past.isEmpty())
        assertFalse(placement.finishedCatchUp)
        assertEquals(listOf("Nu"), placement.upcoming.map { it.title })
        assertEquals(listOf("Nu"), placement.shown.map { it.title })
        assertNotNull(placement.current)
    }

    @Test
    fun placementBehindWhenTheGuideStopped() {
        val programmes = listOf(
            programme("2026-12-28T09:00", "2026-12-28T10:00", "Oud"),
            programme("2026-12-28T10:00", "2026-12-28T11:00", "Ouder"),
        )
        val placement = HomeGuideLogic.placement(channel(), programmes, ms("2026-12-28T12:15"), zone)
        assertTrue(placement.upcoming.isEmpty())
        assertTrue(placement.behind)
        assertEquals(listOf("Oud", "Ouder"), placement.past.map { it.title })
    }

    @Test
    fun canWatchFromStartOnlyForALiveProgrammeWithArchiveAfterTheMinimum() {
        val live = programme("2026-12-28T12:00", "2026-12-28T13:00", "Nu")
        // Tien minuten onderweg: het archief kan het programma vanaf het begin terugspelen.
        assertTrue(HomeGuideLogic.canWatchFromStart(channel(), live, ms("2026-12-28T12:10")))
        // Net begonnen: gewoon live kijken.
        assertFalse(HomeGuideLogic.canWatchFromStart(channel(), live, ms("2026-12-28T12:02")))
        // Afgelopen of nog niet begonnen: geen "Kijk van begin" in het menu.
        assertFalse(HomeGuideLogic.canWatchFromStart(channel(), live, ms("2026-12-28T13:05")))
        val later = programme("2026-12-28T14:00", "2026-12-28T15:00", "Straks")
        assertFalse(HomeGuideLogic.canWatchFromStart(channel(), later, ms("2026-12-28T12:10")))
        // Zonder archief bij de zender kan het niet.
        assertFalse(HomeGuideLogic.canWatchFromStart(channel(catchUp = false), live, ms("2026-12-28T12:10")))
    }

    @Test
    fun tintRunsFromCyanToRedAcrossTheRow() {
        assertEquals(0f to 0.5f, HomeGuideLogic.tint(0, 3))
        assertEquals(0.5f to 1f, HomeGuideLogic.tint(1, 3))
        assertEquals(1f to 1f, HomeGuideLogic.tint(2, 3))
        assertEquals(0f to 1f, HomeGuideLogic.tint(0, 1))
    }
}
