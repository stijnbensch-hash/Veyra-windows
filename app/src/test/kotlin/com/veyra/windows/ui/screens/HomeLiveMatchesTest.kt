package com.veyra.windows.ui.screens

import com.veyra.windows.data.sports.SportsLeague
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.data.sports.SportsTeam
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** De livebalkjes van Apple's `VeyraHomeLiveMatches` op Home (W1389). */
class HomeLiveMatchesTest {
    private val now = 1_000_000_000L
    private val league = SportsLeague.byId("bel.1")!!

    private fun team(id: String) = SportsTeam(id = id, name = "Team $id", abbreviation = "T$id")

    private fun match(
        id: String,
        date: Long,
        phase: SportsMatch.Phase = SportsMatch.Phase.Scheduled,
        home: String = "soccer:1",
        away: String = "soccer:2",
    ) = SportsMatch(
        id = id,
        league = league,
        date = date,
        home = team(home),
        away = team(away),
        phase = phase,
    )

    private val favorites = setOf("soccer:1")

    @Test
    fun liveMatchOfFavoriteTeamShows() {
        val live = match("live", date = now - 1_800_000L, phase = SportsMatch.Phase.Live)
        assertTrue(HomeLiveMatches.shows(live, favorites, now))
    }

    @Test
    fun liveMatchWithoutFavoriteTeamIsHidden() {
        val live = match("live", date = now, phase = SportsMatch.Phase.Live, home = "soccer:3", away = "soccer:4")
        assertFalse(HomeLiveMatches.shows(live, favorites, now))
    }

    @Test
    fun scheduledFavoriteShowsFromHalfAnHourBeforeKickoff() {
        assertTrue(HomeLiveMatches.shows(match("soon", date = now + HomeLiveMatches.LEAD_MS), favorites, now))
        assertTrue(HomeLiveMatches.shows(match("later", date = now + 60_000L), favorites, now))
        assertFalse(HomeLiveMatches.shows(match("too-late", date = now + HomeLiveMatches.LEAD_MS + 1L), favorites, now))
        assertFalse(HomeLiveMatches.shows(match("started", date = now, phase = SportsMatch.Phase.Scheduled), favorites, now))
    }

    @Test
    fun finishedAndPostponedNeverShow() {
        assertFalse(HomeLiveMatches.shows(match("done", date = now - 7_200_000L, phase = SportsMatch.Phase.Finished), favorites, now))
        assertFalse(HomeLiveMatches.shows(match("postponed", date = now + 60_000L, phase = SportsMatch.Phase.Postponed), favorites, now))
    }

    @Test
    fun orderedPutsLiveFirstThenSoonestKickoff() {
        val soon = match("soon", date = now + 20 * 60_000L)
        val live = match("live", date = now - 60_000L, phase = SportsMatch.Phase.Live)
        val close = match("close", date = now + 5 * 60_000L)
        val other = match("other", date = now, phase = SportsMatch.Phase.Live, home = "soccer:3", away = "soccer:4")
        val result = HomeLiveMatches.ordered(listOf(soon, live, close, other), favorites, now)
        assertEquals(listOf("live", "close", "soon"), result.map { it.id })
    }

    @Test
    fun refreshIsEveryMinuteOnlyWhileAFavoriteMatchIsLive() {
        val live = match("live", date = now - 60_000L, phase = SportsMatch.Phase.Live)
        val soon = match("soon", date = now + 5 * 60_000L)
        val otherLive = match("other", date = now - 60_000L, phase = SportsMatch.Phase.Live, home = "soccer:3", away = "soccer:4")
        assertEquals(HomeLiveMatches.LIVE_REFRESH_MS, HomeLiveMatches.refreshIntervalMs(listOf(live, soon), favorites, now))
        assertEquals(HomeLiveMatches.IDLE_REFRESH_MS, HomeLiveMatches.refreshIntervalMs(listOf(soon), favorites, now))
        assertEquals(HomeLiveMatches.IDLE_REFRESH_MS, HomeLiveMatches.refreshIntervalMs(listOf(otherLive), favorites, now))
        assertEquals(HomeLiveMatches.IDLE_REFRESH_MS, HomeLiveMatches.refreshIntervalMs(emptyList(), favorites, now))
        assertEquals(60_000L, HomeLiveMatches.LIVE_REFRESH_MS)
        assertEquals(300_000L, HomeLiveMatches.IDLE_REFRESH_MS)
    }
}
