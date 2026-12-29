package com.veyra.windows.data

import com.veyra.windows.data.mdblist.MdbScores
import kotlin.test.Test
import kotlin.test.assertEquals

class DetailRefreshRuleTest {
    @Test
    fun emptyAnswerKeepsWhatTheTitleAlreadyShowed() {
        assertEquals("oud", DetailRefreshRule.keep("oud", null))
        assertEquals("nieuw", DetailRefreshRule.keep("oud", "nieuw"))
        assertEquals(listOf(1, 2), DetailRefreshRule.keepList(listOf(1, 2), emptyList()))
        assertEquals(listOf(3), DetailRefreshRule.keepList(listOf(1, 2), listOf(3)))
    }

    @Test
    fun allEmptyScoresDoNotWipeExistingScoresButFirstScoresDoLand() {
        val existing = MdbScores(imdb = 8.1)
        assertEquals(existing, DetailRefreshRule.keepScores(existing, MdbScores()))
        assertEquals(existing, DetailRefreshRule.keepScores(existing, null))
        assertEquals(existing, DetailRefreshRule.keepScores(null, existing))
        // Een eerste leeg antwoord hoeft niets te verzinnen.
        assertEquals(MdbScores(), DetailRefreshRule.keepScores(null, MdbScores()))
    }
}
