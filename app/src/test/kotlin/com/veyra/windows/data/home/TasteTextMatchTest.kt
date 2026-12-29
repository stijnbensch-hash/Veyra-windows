package com.veyra.windows.data.home

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.personal.WatchEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TasteTextMatchTest {
    private fun item(id: Int, overview: String) = CatalogItem(
        id = id,
        kind = MediaKind.Movie,
        title = "Titel $id",
        overview = overview,
        posterPath = null,
        backdropPath = null,
        year = "2020",
        rating = 8.0,
        genreIds = listOf(18),
        originalLanguage = "en",
        popularity = 50.0,
        voteCount = 5000,
    )

    @Test
    fun tokensKeepContentWordsInOrderWithoutRepeats() {
        val tokens = TasteTextMatch.tokens(
            "Een donkere misdaadserie in een klein dorp. In hetzelfde dorp werkt een rechercheur aan een donker mysterie.",
        )
        assertEquals(listOf("donkere", "misdaadserie", "klein", "dorp", "hetzelfde", "werkt", "rechercheur", "donker"), tokens)
    }

    @Test
    fun emptyTextGivesNoTokensAndOverlapIsAFractionOfTheCandidate() {
        assertTrue(TasteTextMatch.tokens(null).isEmpty())
        assertTrue(TasteTextMatch.tokens("   ").isEmpty())
        assertEquals(0.0, TasteTextMatch.overlap(emptyList(), setOf("dorp")), 1e-9)
        // Twee van de vier kandidatwoorden komen terug: de helft, niet twee derde.
        assertEquals(0.5, TasteTextMatch.overlap(listOf("dorp", "rechercheur", "haven", "nacht"), setOf("dorp", "rechercheur", "storm")), 1e-9)
    }

    @Test
    fun aDescriptionWithTheSameWordsGetsABoostInTheTasteRail() {
        // Zonder woorden wint de laagste id bij een gelijke stand; met de gedeelde woorden moet de
        // titel met dezelfde sfeer erlangs.
        val match = item(2, "Een rechercheur zoekt in een mistige havenstad naar een vermiste zeeman.")
        val other = item(1, "Een groep vrienden opent een bakkerij in een zonnig dorp.")
        val weights = mapOf("drama" to 1.0)
        val seeds = TasteTextMatch.tokens("In de mistige havenstad onderzoekt een rechercheur een oude zaak.").toSet()

        val plain = TasteRailRule.rank(listOf(match, other), weights)
        val withSeeds = TasteRailRule.rank(listOf(match, other), weights, seedTokens = seeds)

        assertTrue(withSeeds.first().id == match.id, "de gedeelde sfeerwoorden horen de titel bovenaan te zetten")
        assertEquals(other.id, plain.first().id)
        val delta = TasteRailRule.affinity(match, weights, emptyList(), seedTokens = seeds) -
            TasteRailRule.affinity(match, weights, emptyList())
        assertEquals(TasteTextMatch.BOOST * TasteTextMatch.overlap(TasteTextMatch.tokens(match.overview), seeds), delta, 1e-9)
    }

    @Test
    fun withoutSeedWordsNothingChanges() {
        val match = item(1, "Een rechercheur zoekt in een mistige havenstad naar een vermiste zeeman.")
        val weights = mapOf("drama" to 1.0)
        assertEquals(
            TasteRailRule.affinity(match, weights, emptyList()),
            TasteRailRule.affinity(match, weights, emptyList(), seedTokens = emptySet()),
            1e-9,
        )
        val ranked = TasteRailRule.rank(listOf(match), weights, seedTokens = emptySet())
        assertEquals(match.id, ranked.single().id)
    }

    @Test
    fun signalsCarryTheSightWordsOfTheLatestDescription() {
        val event = WatchEvent(
            id = "tmdb:movie:7@1000",
            contentId = "tmdb:movie:7",
            title = "Havenstad",
            kind = "movie",
            startedAt = 1000,
            positionSeconds = 2500.0,
            durationSeconds = 3000.0,
            completed = true,
            overview = "Een rechercheur zoekt in een mistige havenstad naar een vermiste zeeman.",
        )
        val signal = TasteSignals.build(listOf(event), now = 2000).single()
        assertEquals(listOf("rechercheur", "zoekt", "mistige", "havenstad", "vermiste", "zeeman"), signal.tokens)
    }
}
