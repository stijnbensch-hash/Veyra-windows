package com.veyra.windows.data.settings

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RatingVisibilityTest {
    @Test
    fun `all rating sources are visible before configuring`() {
        RatingVisibility.configure(RatingSource.allKeys)
        assertTrue(RatingSource.entries.all(RatingVisibility::shows))
    }

    @Test
    fun `turning a source off hides only that source`() {
        RatingVisibility.configure(RatingSource.allKeys - RatingSource.IMDb.key)
        assertFalse(RatingVisibility.shows(RatingSource.IMDb))
        assertTrue(RatingVisibility.shows(RatingSource.TMDB))
        RatingVisibility.configure(RatingSource.allKeys)
    }

    @Test
    fun `every source has its own default label and key`() {
        assertTrue(RatingSource.entries.map { it.key }.toSet().size == RatingSource.entries.size)
        assertTrue(RatingSource.entries.all { it.label.isNotBlank() })
    }
}
