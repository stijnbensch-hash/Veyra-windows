package com.veyra.windows.data.personal

import com.veyra.windows.data.home.GenreAversion
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TitleFeedbackTest {
    private fun TitleFeedback.repeated(judgement: TitleJudgement, times: Int): TitleFeedback =
        (1..times).fold(this) { state, _ -> state.with("movie:1", listOf("horror", "thriller", "drama"), judgement) }

    @Test
    fun moreAndLessCountForTheTitleAndItsFirstTwoGenres() {
        val more = TitleFeedback().repeated(TitleJudgement.More, 1)
        assertEquals(1, more.titles["movie:1"])
        assertEquals(mapOf("horror" to 1, "thriller" to 1), more.genres)
        assertEquals(TitleFeedback(), more.repeated(TitleJudgement.Less, 1))
    }

    @Test
    fun oneBadEveningDoesNotRunAway() {
        val less = TitleFeedback().repeated(TitleJudgement.Less, 12)
        assertEquals(-TitleFeedback.LIMIT, less.titles["movie:1"])
        assertTrue(less.aversion(mapOf("horror" to 0.4)).getValue("horror") <= GenreAversion.MAXIMUM)
        assertEquals(0.0, less.adjusted(mapOf("horror" to 0.2)).getValue("horror"))
    }

    @Test
    fun threeTimesLessCountsAsDismissed() {
        assertFalse(TitleFeedback().repeated(TitleJudgement.Less, 2).isRejected("movie:1"))
        assertTrue(TitleFeedback().repeated(TitleJudgement.Less, 3).isRejected("movie:1"))
    }

    @Test
    fun interestedAfterNotInterestedIsPositiveAgain() {
        val state = TitleFeedback().repeated(TitleJudgement.NotInterested, 1).repeated(TitleJudgement.Interested, 1)
        assertEquals(1, state.titles["movie:1"])
    }

    @Test
    fun aGenreYouWantMoreOfComesForward() {
        val state = TitleFeedback().repeated(TitleJudgement.More, 2)
        assertTrue(state.penalty("movie:9", listOf("horror")) < state.penalty("movie:9", listOf("comedy")))
        assertTrue(state.adjusted(emptyMap()).getValue("horror") > 0.0)
        assertEquals(mapOf("comedy" to 0.5), TitleFeedback().adjusted(mapOf("comedy" to 0.5)))
    }

    @Test
    fun aBrokenFileIsAnEmptyState() {
        val file = Files.createTempDirectory("veyra-feedback").resolve("title-feedback.json")
        Files.writeString(file, "{kapot")
        assertEquals(TitleFeedback(), TitleFeedbackStore(file).load())
    }
}
