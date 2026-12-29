package com.veyra.windows.data.artwork

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TextlessArtworkRulesTest {
    private fun image(
        path: String,
        language: String? = null,
        voteAverage: Double = 6.0,
        voteCount: Int = 0,
        width: Int = 1000,
        height: Int = 1500,
    ) = TextlessImage(path, language, voteAverage, voteCount, width, height)

    @Test
    fun posterPrefersTextlessJpegOfTwoByThree() {
        val images = listOf(
            // Een plaat met de titel erop wint het nooit, ook niet met een hoger cijfer.
            image("/titled.jpg", language = "nl", voteAverage = 10.0, width = 2000, height = 3000),
            // Verkeerde vorm: te breed voor een poster.
            image("/wide.jpg", voteAverage = 9.0, width = 1000, height = 800),
            // Te klein en geen jpeg.
            image("/small.jpg", voteAverage = 9.0, width = 300, height = 450),
            image("/png.png", voteAverage = 9.0, width = 1000, height = 1500),
            // De beste tekstloze poster: goede vorm, jpeg, breed genoeg, met stemmen.
            image("/clean.jpg", voteAverage = 5.0, voteCount = 10, width = 1000, height = 1500),
        )
        assertEquals("/clean.jpg", TextlessArtworkRules.bestPosterPath(images))
    }

    @Test
    fun posterScoreWeighsVotesAndWidth() {
        val images = listOf(
            image("/a.jpg", voteAverage = 6.0, voteCount = 0, width = 1000, height = 1500),
            image("/b.jpg", voteAverage = 5.5, voteCount = 8, width = 1200, height = 1800),
        )
        // 5.5 + 1.2 + 0.12 = 6.82 tegen 6.0 + 0 + 0.1 = 6.1.
        assertEquals("/b.jpg", TextlessArtworkRules.bestPosterPath(images))
    }

    @Test
    fun posterWithoutTextlessCandidateStaysEmpty() {
        val images = listOf(
            image("/titled.jpg", language = "en", width = 1000, height = 1500),
            image("/square.jpg", width = 1000, height = 1000),
        )
        assertNull(TextlessArtworkRules.bestPosterPath(images))
        assertNull(TextlessArtworkRules.bestPosterPath(emptyList()))
    }

    @Test
    fun backdropPrefersTextlessWideJpeg() {
        val images = listOf(
            image("/titled.jpg", language = "nl", voteAverage = 10.0, width = 1920, height = 1080),
            image("/four-three.jpg", voteAverage = 9.0, width = 1400, height = 1050),
            image("/narrow.jpg", voteAverage = 9.0, width = 640, height = 360),
            image("/clean.jpg", voteAverage = 4.0, voteCount = 10, width = 1920, height = 1080),
        )
        assertEquals("/clean.jpg", TextlessArtworkRules.bestBackdropPath(images))
    }

    @Test
    fun backdropWithoutTextlessCandidateStaysEmpty() {
        val images = listOf(
            image("/titled.jpg", language = "en", width = 1920, height = 1080),
            image("/tall.jpg", width = 1080, height = 1920),
        )
        assertNull(TextlessArtworkRules.bestBackdropPath(images))
        assertNull(TextlessArtworkRules.bestBackdropPath(emptyList()))
    }
}
