package com.veyra.windows.data.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TasteGraphTest {
    @Test
    fun expansionRunsFromTheSeedsThroughThePatternAndDropsTheSeeds() {
        val edges = mapOf(
            "movie:1" to listOf("movie:2", "movie:3"),
            "movie:2" to listOf("movie:1", "movie:4"),
            "movie:3" to listOf("movie:1"),
            "movie:4" to listOf("movie:2"),
        )
        val ranks = TasteGraph.expansion(edges, mapOf("movie:1" to 1.0))
        assertFalse("movie:1" in ranks, "het zaadje zelf is al gezien")
        assertTrue((ranks["movie:2"] ?: 0.0) > 0.0)
        assertTrue((ranks["movie:3"] ?: 0.0) > 0.0)
        // movie:4 ligt twee stappen van het zaadje en krijgt daardoor minder dan de directe buren.
        assertTrue(ranks["movie:2"]!! > ranks["movie:4"]!!)
        assertTrue(ranks.values.all { it in 0.0..1.0 })
        assertTrue(ranks.values.max() > 0.0)
    }

    @Test
    fun aTitleReachableFromTwoSeedsRanksHigherThanOneFromOneSeed() {
        val edges = mapOf(
            "movie:1" to listOf("movie:9", "movie:10"),
            "movie:2" to listOf("movie:9"),
            "movie:3" to listOf("movie:10"),
            "movie:10" to listOf("movie:3"),
            "movie:9" to listOf("movie:1", "movie:2"),
        )
        val ranks = TasteGraph.expansion(
            edges,
            mapOf("movie:1" to 1.0, "movie:2" to 1.0),
        )
        assertTrue(ranks["movie:9"]!! > ranks["movie:10"]!!)
    }

    @Test
    fun aNodeWithoutNeighboursGetsNoRank() {
        val ranks = TasteGraph.ranks(
            mapOf("movie:1" to listOf("movie:2"), "movie:2" to listOf("movie:1")),
            mapOf("movie:3" to 1.0),
        )
        // Alleen het losse zaadje krijgt massa; de rest is niet bereikbaar.
        assertEquals(setOf("movie:3"), ranks.keys)
        assertEquals(1.0, ranks["movie:3"]!!, 1e-9)
    }

    @Test
    fun bonusUsesTheGraphWeightAndNodeKeyStripsTmdb() {
        val ranks = mapOf("tv:100" to 0.5)
        assertEquals(0.5 * TasteGraph.WEIGHT, TasteGraph.bonus("tv:100", ranks), 1e-9)
        assertEquals(0.0, TasteGraph.bonus("movie:9", ranks), 1e-9)
        assertEquals("tv:100", TasteGraph.nodeKey("tmdb:tv:100"))
        assertEquals("movie:9", TasteGraph.nodeKey("movie:9"))
    }
}
