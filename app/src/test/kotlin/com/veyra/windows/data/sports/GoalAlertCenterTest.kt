package com.veyra.windows.data.sports

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class GoalAlertCenterTest {
    private val league = SportsLeague.byId("bel.1")!!
    private val home = SportsTeam("soccer:1", "Club Brugge", "CLU")
    private val away = SportsTeam("soccer:2", "Anderlecht", "AND")

    private fun match(phase: SportsMatch.Phase, homeScore: String?, awayScore: String?) = SportsMatch(
        id = "m1",
        league = league,
        date = 1_800_000_000_000L,
        home = home,
        away = away,
        homeScore = homeScore,
        awayScore = awayScore,
        phase = phase,
    )

    @Test
    fun `first sighting only seeds the baseline`() {
        val draft = GoalAlertDetector.detect(
            match = match(SportsMatch.Phase.Live, "1", "0"),
            favoriteIds = setOf(home.id),
            prevPhase = null,
            prevScore = null,
            hideScores = false,
        )
        assertNull(draft)
    }

    @Test
    fun `a goal for a favorite team gives an alert with the score`() {
        val draft = GoalAlertDetector.detect(
            match = match(SportsMatch.Phase.Live, "1", "0"),
            favoriteIds = setOf(home.id),
            prevPhase = SportsMatch.Phase.Live,
            prevScore = 0 to 0,
            hideScores = false,
        )
        assertEquals("Doelpunt voor Club Brugge", draft?.title)
        assertEquals("Club Brugge 1 – 0 Anderlecht", draft?.subtitle)
    }

    @Test
    fun `hiding scores keeps the score out of the alert`() {
        val draft = GoalAlertDetector.detect(
            match = match(SportsMatch.Phase.Live, "0", "1"),
            favoriteIds = setOf(away.id),
            prevPhase = SportsMatch.Phase.Live,
            prevScore = 0 to 0,
            hideScores = true,
        )
        assertEquals("Doelpunt voor Anderlecht", draft?.title)
        assertEquals("Club Brugge – Anderlecht", draft?.subtitle)
    }

    @Test
    fun `an opponent goal is not a favorite goal alert`() {
        val draft = GoalAlertDetector.detect(
            match = match(SportsMatch.Phase.Live, "0", "1"),
            favoriteIds = setOf(home.id),
            prevPhase = SportsMatch.Phase.Live,
            prevScore = 0 to 0,
            hideScores = false,
        )
        assertNull(draft)
    }

    @Test
    fun `kickoff and final whistle give their own alert`() {
        val start = GoalAlertDetector.detect(
            match = match(SportsMatch.Phase.Live, "0", "0"),
            favoriteIds = setOf(home.id),
            prevPhase = SportsMatch.Phase.Scheduled,
            prevScore = null,
            hideScores = false,
        )
        assertEquals("Begint nu", start?.title)
        val end = GoalAlertDetector.detect(
            match = match(SportsMatch.Phase.Finished, "1", "0"),
            favoriteIds = setOf(home.id),
            prevPhase = SportsMatch.Phase.Live,
            prevScore = 1 to 0,
            hideScores = false,
        )
        assertEquals("Eindstand", end?.title)
        assertEquals("Club Brugge 1 – 0 Anderlecht", end?.subtitle)
    }

    @Test
    fun `american football names touchdowns and field goals`() {
        val nfl = SportsLeague.byId("nfl")!!
        val base = match(SportsMatch.Phase.Live, "7", "0").copy(league = nfl)
        val touchdown = GoalAlertDetector.detect(
            match = base,
            favoriteIds = setOf(home.id),
            prevPhase = SportsMatch.Phase.Live,
            prevScore = 0 to 0,
            hideScores = false,
        )
        assertEquals("Touchdown voor Club Brugge", touchdown?.title)
        val fieldGoal = GoalAlertDetector.detect(
            match = base.copy(homeScore = "3"),
            favoriteIds = setOf(home.id),
            prevPhase = SportsMatch.Phase.Live,
            prevScore = 0 to 0,
            hideScores = false,
        )
        assertEquals("Field goal voor Club Brugge", fieldGoal?.title)
    }

    @Test
    fun `a favorite starting within the lead time gets a kickoff alert once`() {
        val start = 1_800_000_000_000L
        val scheduled = match(SportsMatch.Phase.Scheduled, null, null).copy(date = start)
        val now = start - 8 * 60_000L
        val draft = GoalAlertDetector.kickoff(scheduled, setOf(home.id), now, leadMinutes = 10, alreadyShown = emptySet())
        assertEquals("Begint over 8 minuten", draft?.title)
        assertEquals("Club Brugge – Anderlecht", draft?.subtitle)
        assertNull(GoalAlertDetector.kickoff(scheduled, setOf(home.id), now, 10, setOf("m1")))
        assertNull(GoalAlertDetector.kickoff(scheduled, setOf(home.id), start - 30 * 60_000L, 10, emptySet()))
        assertNull(GoalAlertDetector.kickoff(scheduled, setOf(home.id), start + 60_000L, 10, emptySet()))
    }

    @Test
    fun `start and end alerts follow their switches`() {
        val favs = setOf(home.id)
        val live = match(SportsMatch.Phase.Live, "0", "0")
        val finished = match(SportsMatch.Phase.Finished, "2", "1")
        assertNotNull(
            GoalAlertDetector.detect(live, favs, SportsMatch.Phase.Scheduled, null, false),
        )
        assertNull(
            GoalAlertDetector.detect(live, favs, SportsMatch.Phase.Scheduled, null, false, startAlerts = false),
        )
        assertNotNull(
            GoalAlertDetector.detect(finished, favs, SportsMatch.Phase.Live, 0 to 0, false),
        )
        assertNull(
            GoalAlertDetector.detect(finished, favs, SportsMatch.Phase.Live, 0 to 0, false, endAlerts = false),
        )
    }
}
