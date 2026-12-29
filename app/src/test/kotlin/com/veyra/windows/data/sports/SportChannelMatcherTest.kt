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

    @Test
    fun `common team alias in guide still counts as a full name`() {
        val united = match.copy(
            home = SportsTeam("eng.1:3", "Manchester United", "MUN"),
            away = SportsTeam("eng.1:4", "Liverpool", "LIV"),
        )
        val channel = channel("sky", "Sky Sports Football")
        val programme = IptvProgramme(
            channelId = channel.id,
            title = "Man Utd vs Liverpool",
            start = united.date,
            end = united.date + 7_200_000L,
        )
        val result = SportChannelMatcher.search(united, listOf(channel), mapOf(channel.id to listOf(programme)))
        assertEquals(listOf(SportChannelConfidence.Named), result.matches.map { it.confidence })
    }

    @Test
    fun `women team in guide does not match a mens fixture`() {
        val klassieker = match.copy(
            home = SportsTeam("ned.1:1", "Ajax", "AJA"),
            away = SportsTeam("ned.1:2", "PSV", "PSV"),
            league = SportsLeague("ned.1", "Eredivisie", "soccer/ned.1", SportCategory.Football),
        )
        val channel = channel("espn1", "ESPN 1", group = "Sport")
        val women = IptvProgramme(
            channelId = channel.id,
            title = "Ajax Vrouwen - PSV Vrouwen",
            start = klassieker.date,
            end = klassieker.date + 7_200_000L,
        )
        val result = SportChannelMatcher.search(klassieker, listOf(channel), mapOf(channel.id to listOf(women)))
        assertTrue(result.isEmpty)
        assertTrue("women" in SportChannelMatcher.qualifiers("Ajax Vrouwen"))
        assertTrue("youth" in SportChannelMatcher.qualifiers("Nederland U19"))
        assertTrue("youth" in SportChannelMatcher.qualifiers("Nederland O19"))
        assertTrue("youth" in SportChannelMatcher.qualifiers("Nederland O21"))
        assertTrue("youth" in SportChannelMatcher.qualifiers("Onder 19"))
        assertTrue(!SportChannelMatcher.qualifierConflicts("Ajax Vrouwen PSV Vrouwen", "Ajax Vrouwen - PSV Vrouwen"))
    }

    @Test
    fun `guide that omits the women qualifier is allowed`() {
        val channel = channel("espn1", "ESPN 1", group = "Sport")
        val programme = IptvProgramme(
            channelId = channel.id,
            title = "Arsenal - Chelsea",
            start = match.date,
            end = match.date + 7_200_000L,
        )
        val result = SportChannelMatcher.search(match, listOf(channel), mapOf(channel.id to listOf(programme)))
        assertEquals(1, result.matches.size)
    }
}
