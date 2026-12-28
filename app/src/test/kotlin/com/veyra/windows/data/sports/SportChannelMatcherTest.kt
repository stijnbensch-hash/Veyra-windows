package com.veyra.windows.data.sports

import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SportChannelMatcherTest {

    private val league = SportsLeague("eng.1", "Premier League", "soccer/eng.1", SportCategory.Football)
    private val match = SportsMatch(
        id = "eng.1:1",
        league = league,
        date = 1_800_000_000_000L,
        home = SportsTeam("eng.1:1", "Arsenal", "ARS"),
        away = SportsTeam("eng.1:2", "Chelsea", "CHE"),
    )

    private fun channel(id: String, name: String, group: String = "Sports") =
        IptvChannel(id = id, name = name, streamUrl = "http://example.invalid/$id", group = group)

    @Test
    fun `guide with both team names is a certain match`() {
        val channel = channel("sky", "Sky Sports Main Event")
        val programme = IptvProgramme(
            channelId = channel.id,
            title = "Arsenal vs Chelsea",
            start = match.date - 600_000L,
            end = match.date + 7_200_000L,
        )
        val result = SportChannelMatcher.search(match, listOf(channel), mapOf(channel.id to listOf(programme)))
        assertEquals(1, result.matches.size)
        assertEquals(SportChannelConfidence.Named, result.matches.first().confidence)
        assertTrue(result.matches.first().confidence.certain)
    }

    @Test
    fun `channel name with both teams matches without a guide`() {
        val channel = channel("sport", "Sport: Arsenal at Chelsea", group = "Sport")
        val result = SportChannelMatcher.search(match, listOf(channel))
        assertEquals(1, result.matches.size)
        assertEquals(SportChannelConfidence.Named, result.matches.first().confidence)
    }

    @Test
    fun `timeshift and archive channels are excluded`() {
        val channels = listOf(
            channel("a", "Sky Sports Main Event +1"),
            channel("b", "Sky Sports Classic"),
        )
        val result = SportChannelMatcher.search(match, channels)
        assertTrue(result.isEmpty)
        assertEquals(1, result.excludedTimeshift)
        assertEquals(1, result.excludedArchive)
    }

    @Test
    fun `companion channel without teams is not a match`() {
        val channel = channel("movies", "Sky Movies Premiere", group = "Entertainment")
        val programme = IptvProgramme(
            channelId = channel.id,
            title = "Some Movie",
            start = match.date,
            end = match.date + 7_200_000L,
        )
        val result = SportChannelMatcher.search(match, listOf(channel), mapOf(channel.id to listOf(programme)))
        assertTrue(result.isEmpty)
    }
}
