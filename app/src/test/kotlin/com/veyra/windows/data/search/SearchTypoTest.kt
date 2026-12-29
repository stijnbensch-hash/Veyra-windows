package com.veyra.windows.data.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchTypoTest {
    @Test
    fun fuzzyMatchToleratesOneOrTwoEditsByLength() {
        assertEquals(0, FuzzyMatch.allowedEdits(3))
        assertEquals(1, FuzzyMatch.allowedEdits(4))
        assertEquals(1, FuzzyMatch.allowedEdits(6))
        assertEquals(2, FuzzyMatch.allowedEdits(7))
        assertTrue(FuzzyMatch.wordMatches("breking", "breaking"))
        assertFalse(FuzzyMatch.wordMatches("teh", "the"))
        assertTrue(FuzzyMatch.wordMatches("intersteller", "interstellar"))
        assertFalse(FuzzyMatch.wordMatches("1918", "1917"))
        assertTrue(FuzzyMatch.distance("teh", "the", limit = 1) <= 1)
    }

    @Test
    fun variantsDropEachWordOrShortenASingleWord() {
        assertEquals(listOf("bad", "breking"), SearchTypo.variants("breking bad").sorted())
        assertTrue(SearchTypo.variants("opppenheimer").contains("oppenheimer"))
        assertFalse(SearchTypo.variants("ab").isNotEmpty())
    }

    @Test
    fun correctionPicksTheTitleTheTypedWordsAlmostMatch() {
        val known = listOf(
            SearchTypo.Known("Breaking Bad"),
            SearchTypo.Known("The Boring Badger"),
        )
        assertEquals("breaking bad", SearchTypo.correction("breking bad", known))
        assertNull(SearchTypo.correction("breaking bad", known))
        assertTrue(SearchTypo.Known("Breaking Bad").popularity == 0.0)
    }

    @Test
    fun knownPopularityBreaksTiesBetweenEquallyCloseTitles() {
        // "breking" ligt één letter van zowel "breaking" als "braking"; de bekendste titel hoort te winnen.
        val famous = SearchTypo.Known("Breaking Bad", popularity = 120.0)
        val unknown = SearchTypo.Known("Braking Bad", popularity = 5.0)
        assertEquals("breaking bad", SearchTypo.correction("breking bad", listOf(famous, unknown)))
        assertEquals("breaking bad", SearchTypo.correction("breking bad", listOf(unknown, famous)))
    }

    @Test
    fun looksWrongOnlyWhenFewHitsAndNoTitleContainsTheTypedText() {
        assertTrue(SearchTypo.looksWrong(listOf("Some Movie", "Another"), "breking bad"))
        assertTrue(SearchTypo.looksWrong(emptyList(), "breking bad"))
        assertFalse(SearchTypo.looksWrong(listOf("Breaking Bad", "Some Movie"), "break"))
        assertFalse(SearchTypo.looksWrong(listOf("A", "B", "C", "D", "E"), "breking bad"))
    }

    @Test
    fun heldKeysCollapseAndNormalizationIgnoresCaseAndPunctuation() {
        assertEquals("oppenheimer", SearchTypo.withoutHeldKeys("opppenheimer"))
        assertEquals("fast and furious 9", SearchText.normalized("Fast & Furious 9"))
        assertEquals("matrix", SearchText.searchKey("The Matrix"))
    }
}
