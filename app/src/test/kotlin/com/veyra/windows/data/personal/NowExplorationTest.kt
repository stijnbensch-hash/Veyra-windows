package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.ask.Surprise
import com.veyra.windows.data.ask.SurpriseCandidate
import com.veyra.windows.data.ask.SurprisePicker
import com.veyra.windows.data.ask.SurpriseRecommendation
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun title(id: Int, name: String, genreIds: List<Int>, rating: Double = 6.0) = CatalogItem(
    id = id,
    kind = MediaKind.Movie,
    title = name,
    overview = "",
    posterPath = "/p$id.jpg",
    backdropPath = null,
    year = "2020",
    rating = rating,
    genreIds = genreIds,
)

/** Altijd 0: kiest steeds de hoogst scorende kandidaat, zodat de toets niet van toeval afhangt. */
private object ZeroRandom : Random() {
    override fun nextBits(bitCount: Int): Int = 0
}

class NowExplorationTest {
    @Test
    fun niveausEnScherpteVolgenApple() {
        assertEquals(NowExploration.FAMILIAR, NowExploration.level(-3))
        assertEquals(NowExploration.SURPRISING, NowExploration.level(9))
        assertEquals(2.0, NowExploration.sharpness(NowExploration.FAMILIAR), 1e-9)
        assertEquals(1.0, NowExploration.sharpness(NowExploration.BALANCED), 1e-9)
        assertEquals(0.5, NowExploration.sharpness(NowExploration.SURPRISING), 1e-9)
        assertEquals(listOf("Vertrouwd", "Gebalanceerd", "Verrassend"), NowExploration.options.map { it.second })
        assertEquals("Verrassend", NowExploration.label(5))
        assertEquals(0.2, NowExploration.factor(NowExploration.FAMILIAR), 1e-9)
        assertEquals(2.2, NowExploration.factor(NowExploration.SURPRISING), 1e-9)
    }

    @Test
    fun vertrouwdScherptAanEnVerrassendVlaktAf() {
        val weights = mapOf("drama" to 0.7, "horror" to 0.2)
        val familiar = NowExploration.sharpen(weights, NowExploration.FAMILIAR)
        val balanced = NowExploration.sharpen(weights, NowExploration.BALANCED)
        val surprising = NowExploration.sharpen(weights, NowExploration.SURPRISING)
        assertEquals(0.49, familiar.getValue("drama"), 1e-9)
        assertEquals(0.7, balanced.getValue("drama"), 1e-9)
        assertEquals(sqrt(0.7), surprising.getValue("drama"), 1e-9)
        assertEquals(0.04, familiar.getValue("horror"), 1e-9)
        assertEquals(sqrt(0.2), surprising.getValue("horror"), 1e-9)
        // Vertrouwd zet je favoriet verder boven de rest (0,49 tegen 0,04); verrassend maakt het verschil klein.
        val familiarGap = familiar.getValue("drama") / familiar.getValue("horror")
        val surprisingGap = surprising.getValue("drama") / surprising.getValue("horror")
        assertTrue(familiarGap > surprisingGap)
    }

    @Test
    fun verkenningStuurtDeKeuzeVanVerrasMe() {
        val candidates = listOf(
            SurpriseCandidate("movie-1", "Vertrouwde film", listOf("drama"), 6.0),
            SurpriseCandidate("movie-2", "Onbekende film", listOf("horror"), 6.0),
        )
        val weights = mapOf("drama" to 0.7, "horror" to 0.2)
        val familiar = SurprisePicker.pick(
            candidates, NowExploration.sharpen(weights, NowExploration.FAMILIAR),
            emptySet(), emptySet(), emptyMap(), now = 0L, randomUnit = 0.0,
        )
        val balanced = SurprisePicker.pick(
            candidates, NowExploration.sharpen(weights, NowExploration.BALANCED),
            emptySet(), emptySet(), emptyMap(), now = 0L, randomUnit = 0.0,
        )
        val surprising = SurprisePicker.pick(
            candidates, NowExploration.sharpen(weights, NowExploration.SURPRISING),
            emptySet(), emptySet(), emptyMap(), now = 0L, randomUnit = 0.0,
        )
        assertEquals("movie-1", familiar?.key)
        assertEquals("movie-1", balanced?.key)
        assertEquals("movie-2", surprising?.key)
    }

    @Test
    fun planGeeftDeVerkenningDoorAanDeKiezer() {
        val favorite = title(1, "Vertrouwd", listOf(18))
        val unknown = title(2, "Onbekend", listOf(27))
        val recs = listOf(
            SurpriseRecommendation(favorite, "drama", null),
            SurpriseRecommendation(unknown, "horror", null),
        )
        val weights = mapOf("drama" to 0.7, "horror" to 0.2)
        val familiar = Surprise.plan(
            count = 1,
            recommendations = recs,
            shelfTitles = emptyList(),
            genreWeights = weights,
            explorationLevel = NowExploration.FAMILIAR,
            random = ZeroRandom,
        )
        val surprising = Surprise.plan(
            count = 1,
            recommendations = recs,
            shelfTitles = emptyList(),
            genreWeights = weights,
            explorationLevel = NowExploration.SURPRISING,
            random = ZeroRandom,
        )
        assertEquals(listOf(favorite.key), familiar.pickedKeys)
        assertEquals(listOf(unknown.key), surprising.pickedKeys)
    }
}
