package com.veyra.windows.data.diagnostics

import com.veyra.windows.data.kronix.KronixHealthReply
import com.veyra.windows.data.sports.SportsLeague
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.data.sports.SportsTeam
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SportMeasurementTest {
    private val minute = 60_000L
    private val day = 24 * 60 * minute

    private fun match(id: String, kickoff: Long, phase: SportsMatch.Phase, score: String? = null, league: String = "bel.1") = SportsMatch(
        id = id,
        league = SportsLeague.byId(league)!!,
        date = kickoff,
        home = SportsTeam("soccer:1", "Club Brugge", "CLU"),
        away = SportsTeam("soccer:2", "Anderlecht", "AND"),
        homeScore = score,
        awayScore = score,
        phase = phase,
    )

    @Test
    fun anEveningCountsEachCardOnceAndEveryGoalUntilItsBarCame() = runBlocking {
        val file = Files.createTempDirectory("veyra-sport").resolve("sport.json")
        // Gisteravond om acht uur: een afgesloten avond, want alleen die gaat weg.
        val evening = SportMeasurementCenter.dayOf(System.currentTimeMillis()) - 4 * 60 * minute
        SportMeasurementCenter.configure(file, on = true)
        val live = match("a", evening - 30 * minute, SportsMatch.Phase.Live, "1")
        SportMeasurementCenter.noteCard(live, evening)
        SportMeasurementCenter.noteCard(live, evening + minute)
        SportMeasurementCenter.noteCard(match("b", evening + 60 * minute, SportsMatch.Phase.Live, "0"), evening)

        SportMeasurementCenter.goalDetected(live, 1, evening)
        SportMeasurementCenter.goalShown("a", evening + 1_000)
        SportMeasurementCenter.goalDetected(live, 2, evening + 2 * minute)
        // Een basketbalploeg scoort de hele avond; dat zijn geen doelpunten.
        SportMeasurementCenter.goalDetected(match("c", evening, SportsMatch.Phase.Live, "40", league = "nba"), 3, evening + 2 * minute)

        SportMeasurementCenter.reminderPlanned("d", evening + 30 * minute, 10 * minute, evening)
        SportMeasurementCenter.reminderShown("d", evening + 20 * minute + 20_000)
        SportMeasurementCenter.reminderPlanned("e", evening + 40 * minute, 10 * minute, evening)
        SportMeasurementCenter.reminderShown("e", evening + 35 * minute)
        // De app ging pas open toen het moment al voorbij was: geen melding die te laat kwam.
        SportMeasurementCenter.reminderPlanned("f", evening + 5 * minute, 10 * minute, evening)

        val tally = SportMeasurementCenter.records().single()
        assertEquals(2, tally.cardsSeen)
        assertEquals(1, tally.imaginaryScore)
        assertEquals(2, tally.goals)
        assertEquals(3, tally.goalsInSource)
        assertEquals(1, tally.goalsUnmeasured)
        assertEquals(1, tally.goalsMissed)
        assertEquals(2, tally.reminders)
        assertEquals(1, tally.remindersLate)
        assertEquals(0, tally.remindersMissed)

        val sent = ArrayList<JSONObject>()
        SportMeasurementCenter.submitIfDue { _, body, _ -> sent += JSONObject(body); KronixHealthReply(201) }
        assertEquals("windows", sent.single().getString("platform"))
        assertEquals(1, sent.single().getInt("sessions"))
        assertTrue(SportMeasurementCenter.records().none { it.measuredAnything })
        SportMeasurementCenter.configure(file, on = false)
        assertTrue(!Files.exists(file))
    }

    @Test
    fun theSameEveningsKeepTheirNumber() {
        val tally = SportTally(day = day, cardsSeen = 4)
        assertEquals(SportUpload.submission(tally), SportUpload.submission(tally.copy()))
        assertNotEquals(SportUpload.submission(tally), SportUpload.submission(tally.copy(goals = 1)))
        assertEquals('8', SportUpload.submission(tally)[14])
        assertEquals(2, (tally + tally.copy(day = 2 * day)).sessions)
        assertTrue(!SportUpload.settled(503))
    }
}
