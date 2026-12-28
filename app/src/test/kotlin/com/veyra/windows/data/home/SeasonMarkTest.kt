package com.veyra.windows.data.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SeasonMarkTest {
    @Test
    fun premiereFallbackOnlyRecognisesEpisodeOne() {
        assertEquals("premiere", SeasonMark.premiereFallback("S2E1"))
        assertEquals("premiere", SeasonMark.premiereFallback("S02E01"))
        assertEquals("premiere", SeasonMark.premiereFallback("s1e01"))
        assertNull(SeasonMark.premiereFallback("S2E2"))
        assertNull(SeasonMark.premiereFallback("S2E11"))
        assertNull(SeasonMark.premiereFallback("S2E10"))
        assertNull(SeasonMark.premiereFallback("Film"))
        assertNull(SeasonMark.premiereFallback(null))
        assertNull(SeasonMark.premiereFallback(""))
    }

    @Test
    fun kronixMarkWinsOverTheFallback() {
        assertEquals("finale", SeasonMark.resolved("finale", "S2E1"))
        assertEquals("premiere", SeasonMark.resolved("premiere", "S2E5"))
        assertEquals("premiere", SeasonMark.resolved(null, "S2E1"))
        assertNull(SeasonMark.resolved(null, "S2E5"))
        assertNull(SeasonMark.resolved("  ", "S2E5"))
    }

    @Test
    fun titleOnlyForKnownMarks() {
        assertEquals("SEIZOENSPREMIÈRE", SeasonMark.title("premiere"))
        assertEquals("SEIZOENSFINALE", SeasonMark.title("finale"))
        assertNull(SeasonMark.title(null))
        assertNull(SeasonMark.title("iets anders"))
    }
}
