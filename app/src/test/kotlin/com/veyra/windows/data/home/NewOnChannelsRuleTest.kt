package com.veyra.windows.data.home

import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NewOnChannelsRuleTest {
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L
    private val channel = IptvChannel(id = "c1", name = "NPO 1", streamUrl = "http://example.test/live.m3u8")

    private fun programme(
        title: String,
        start: Long,
        end: Long = start + 45 * 60_000L,
        season: Int? = null,
        episode: Int? = null,
        repeat: Boolean = false,
    ) = IptvProgramme(
        channelId = channel.id,
        title = title,
        start = start,
        end = end,
        season = season,
        episode = episode,
        isRepeat = repeat,
    )

    @Test
    fun numberedFirstEpisodeOfSeasonIsNew() {
        val found = NewOnChannelsRule.items(
            listOf(channel to listOf(programme("De Kust", now + hour, season = 1, episode = 1))),
            now = now,
        )
        assertEquals(1, found.size)
        assertEquals(1, found[0].season)
        assertEquals("Nieuwe serie", found[0].label)
    }

    @Test
    fun laterEpisodeIsNoLongerNew() {
        val found = NewOnChannelsRule.items(
            listOf(channel to listOf(programme("De Kust", now + hour, season = 1, episode = 4))),
            now = now,
        )
        assertTrue(found.isEmpty())
    }

    @Test
    fun textMarkersCountWhenTheGuideHasNoNumbers() {
        val found = NewOnChannelsRule.items(
            listOf(channel to listOf(programme("Nieuw seizoen 2: De Kust", now + hour))),
            now = now,
        )
        assertEquals(1, found.size)
        assertEquals(0, found[0].season)
        assertEquals("Nieuw seizoen", found[0].label)
        assertNull(NewOnChannelsRule.newSeason(programme("De Kust", now + hour)))
    }

    @Test
    fun repeatsShortItemsAndFillerAreSkipped() {
        val found = NewOnChannelsRule.items(
            listOf(
                channel to listOf(
                    programme("De Kust", now + hour, season = 1, episode = 1, repeat = true),
                    programme("Kort programma", now + hour, end = now + hour + 5 * 60_000L, season = 1, episode = 1),
                    programme("Geen uitzending", now + hour, season = 1, episode = 1),
                    programme("De Kust", now + 2 * hour, season = 1, episode = 1),
                ),
            ),
            now = now,
        )
        // Alleen de laatste is echt nieuw; de eerste twee tellen als hetzelfde seizoen en worden ontdubbeld.
        assertEquals(1, found.size)
        assertEquals(now + 2 * hour, found[0].start)
    }

    @Test
    fun earliestAiringWinsAndTitlesAreCleaned() {
        val found = NewOnChannelsRule.items(
            listOf(
                channel to listOf(
                    programme("De Kust [Nieuw]", now + 3 * hour, season = 1, episode = 2),
                    programme("Nieuw: De Kust", now + hour, season = 1, episode = 2),
                ),
            ),
            now = now,
        )
        assertEquals(1, found.size)
        assertEquals("De Kust", found[0].title)
        assertEquals("Nieuwe serie · aflevering 2", found[0].label)
    }

    @Test
    fun oldAndFarFutureAiringsFallOutsideTheWindow() {
        val found = NewOnChannelsRule.items(
            listOf(
                channel to listOf(
                    programme("Oud", now - 20 * 86_400_000L, season = 1, episode = 1),
                    programme("Ver weg", now + 10 * 86_400_000L, season = 1, episode = 1),
                ),
            ),
            now = now,
        )
        assertTrue(found.isEmpty())
    }
}
