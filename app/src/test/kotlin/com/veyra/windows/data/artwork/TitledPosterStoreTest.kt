package com.veyra.windows.data.artwork

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Welke titels de gewone poster krijgen als Kronix er geen met logo heeft (Apple: `VeyraTitledPosterStore`). */
class TitledPosterStoreTest {
    @AfterTest
    fun reset() = TitledPosterStore.clear()

    @Test
    fun titlesThatKronixDoesNotHaveDoNotSwitchOffTheOthers() {
        TitledPosterStore.clear()
        for (id in 1..5) TitledPosterStore.noteFailed("movie-$id-gr-tm-nl", unanswered = false)
        assertTrue(TitledPosterStore.isUnavailable("movie-1-gr-tm-nl"))
        assertFalse(TitledPosterStore.isUnavailable("movie-99-gr-tm-nl"))
    }

    @Test
    fun kronixOutOfReachPausesAllOfThem() {
        TitledPosterStore.clear()
        for (id in 1..3) TitledPosterStore.noteFailed("movie-$id-gr-tm-nl", unanswered = true)
        assertTrue(TitledPosterStore.isUnavailable("movie-99-gr-tm-nl"))
    }

    @Test
    fun anAnswerInBetweenStartsTheCountAgain() {
        TitledPosterStore.clear()
        TitledPosterStore.noteFailed("movie-1-gr-tm-nl", unanswered = true)
        TitledPosterStore.noteFailed("movie-2-gr-tm-nl", unanswered = true)
        TitledPosterStore.noteFailed("movie-3-gr-tm-nl", unanswered = false)
        TitledPosterStore.noteFailed("movie-4-gr-tm-nl", unanswered = true)
        assertFalse(TitledPosterStore.isUnavailable("movie-99-gr-tm-nl"))
    }
}
