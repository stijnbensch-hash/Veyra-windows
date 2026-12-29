package com.veyra.windows.data.home

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.personal.ExposureKeys
import com.veyra.windows.data.personal.TasteRegions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TasteRailRuleTest {
    private fun item(
        id: Int,
        rating: Double? = 8.0,
        votes: Int? = 5000,
        popularity: Double? = 50.0,
        genres: List<Int> = listOf(18),
        language: String? = "en",
        country: String? = null,
        movie: Boolean = true,
    ) = CatalogItem(
        id = id,
        kind = if (movie) MediaKind.Movie else MediaKind.Series,
        title = "Titel $id",
        overview = "",
        posterPath = null,
        backdropPath = null,
        year = "2020",
        rating = rating,
        genreIds = genres,
        originalLanguage = language,
        originCountry = country,
        popularity = popularity,
        voteCount = votes,
    )

    @Test
    fun manyVotesBeatAHighAverageWithFewVotes() {
        val popular = item(1, rating = 8.4, votes = 20_000, popularity = 50.0)
        val obscure = item(2, rating = 9.1, votes = 3, popularity = 50.0)
        val weights = mapOf("drama" to 0.5)
        val scorePopular = TasteRailRule.score(popular, weights, emptyList())
        val scoreObscure = TasteRailRule.score(obscure, weights, emptyList())
        assertTrue(scorePopular > scoreObscure, "$scorePopular hoort boven $scoreObscure")
    }

    @Test
    fun regionMatchesExplicitCountryOrImpliedLanguage() {
        val nordic = TasteRegions.nordicCountries
        // Deens zonder land: de landen van de taal zijn Denemarken → binnen Scandinavië.
        assertTrue(TasteRailRule.isFrom(nordic, country = null, originalLanguage = "da"))
        // Engels hoort bij US en GB; dat is niet allemaal Scandinavië.
        assertFalse(TasteRailRule.isFrom(nordic, country = null, originalLanguage = "en"))
        // Een expliciet land gaat vóór de taal.
        assertTrue(TasteRailRule.isFrom(nordic, country = "SE", originalLanguage = "en"))
        assertFalse(TasteRailRule.isFrom(nordic, country = "US", originalLanguage = "da"))
    }

    @Test
    fun regionalTitleWinsFromAnEquallyRatedTitle() {
        val regional = item(1, language = "da", country = "DK")
        val foreign = item(2, language = "en", country = "US")
        val weights = mapOf("drama" to 0.5)
        val ranked = TasteRailRule.rank(
            items = listOf(foreign, regional),
            weights = weights,
            region = TasteRegions.nordicCountries,
        )
        assertEquals(regional.id, ranked.first().id)
    }

    @Test
    fun titleRecommendedByMoreSeedsWeighsMore() {
        val one = item(1)
        val multiple = item(2)
        val weights = mapOf("drama" to 0.5)
        val ranked = TasteRailRule.rank(
            items = listOf(one, multiple),
            weights = weights,
            seedCounts = mapOf(one.key to 1, multiple.key to 3),
        )
        assertEquals(multiple.id, ranked.first().id)
    }

    @Test
    fun exposurePenaltyMovesATitleDown() {
        val stale = item(1)
        val fresh = item(2)
        val weights = mapOf("drama" to 0.5)
        val ranked = TasteRailRule.rank(
            items = listOf(stale, fresh),
            weights = weights,
            exposurePenalty = { if (it.id == stale.id) 1.2 else 0.0 },
        )
        assertEquals(fresh.id, ranked.first().id)
    }

    @Test
    fun oneGenreDoesNotFillTheRow() {
        val actions = (1..5).map { item(it, genres = listOf(28)) }
        val drama = item(6, genres = listOf(18), rating = 7.5)
        val ranked = TasteRailRule.rank(
            items = actions + drama,
            weights = mapOf("action" to 0.8, "drama" to 0.2),
            limit = 4,
            perGenreLimit = 2,
        )
        assertEquals(4, ranked.size)
        // De rem is zacht: de kop houdt twee actiefilms en de dramafilm, de rest schuift naar achteren.
        assertEquals(drama.id, ranked[2].id)
        assertEquals(3, ranked.count { 28 in it.genreIds })
        // Wat te veel van hetzelfde was valt niet weg: het vult de staart.
        assertEquals(28, ranked[3].genreIds.first())
    }

    @Test
    fun aTitleCloserInYourOwnWatchPatternWinsFromAnEquallyRatedTitle() {
        val near = item(1)
        val other = item(2)
        val ranked = TasteRailRule.rank(
            items = listOf(other, near),
            weights = mapOf("drama" to 0.5),
            graphRanks = mapOf("movie:1" to 1.0),
        )
        assertEquals(near.id, ranked.first().id)
    }

    @Test
    fun genrePriorComesFromThePoolWhenThereAreEnoughTitles() {
        val items = (1..6).map { item(it, rating = 6.0, votes = 500, genres = listOf(28)) } +
            item(7, rating = 8.0, votes = 500, genres = listOf(18))
        val priors = TasteRailRule.genrePriors(items)
        assertEquals(6.0, priors["action"] ?: 0.0, 1e-9)
        assertFalse("drama" in priors)
    }

    @Test
    fun aTitleInYourOwnLanguageGetsALightBoost() {
        // Zonder taaldruk wint het laagste id bij een gelijke score; met Zweeds als voorkeur wint de Zweedse titel.
        val foreign = item(1, language = "en", country = "SE")
        val swedish = item(2, language = "sv", country = "SE")
        val weights = mapOf("drama" to 0.5)
        val ranked = TasteRailRule.rank(
            items = listOf(foreign, swedish),
            weights = weights,
            preferredLanguage = "sv",
        )
        assertEquals(swedish.id, ranked.first().id)
        assertEquals(
            TasteRailRule.PREFERRED_LANGUAGE_BOOST,
            TasteRailRule.affinity(swedish, weights, emptyList(), preferredLanguage = "sv") -
                TasteRailRule.affinity(swedish, weights, emptyList(), preferredLanguage = "en"),
            1e-9,
        )
    }

    @Test
    fun excludedTitlesLeaveNoGapAndFillFromTheNextCandidate() {
        val items = (1..10).map { item(it) }
        val excluded = setOf(TasteRailRule.graphKey(items[0]))
        val selected = TasteRailRule.rank(
            items = items,
            weights = mapOf("drama" to 0.5),
            limit = 3,
            excluding = excluded,
        )
        assertEquals(listOf(2, 3, 4), selected.map { it.id })
    }

    @Test
    fun theHeadStaysAndTheTailRotatesPerBucket() {
        // 18 titels, limit 9: kop = min(6, 9/3) = 3, staart 6 uit de overige 15.
        val ranked = (1..18).map { item(it) }
        val first = TasteRailRule.rotatingSelection(ranked, limit = 9, bucket = 0L)
        val same = TasteRailRule.rotatingSelection(ranked, limit = 9, bucket = 0L)
        val next = TasteRailRule.rotatingSelection(ranked, limit = 9, bucket = 1L)
        assertEquals(first.map { it.id }, same.map { it.id })
        assertEquals(9, first.size)
        assertEquals(9, next.size)
        // De kop staat er in beide tijdvakken, in dezelfde volgorde.
        assertEquals(listOf(1, 2, 3), first.take(3).map { it.id })
        assertEquals(listOf(1, 2, 3), next.take(3).map { it.id })
        // Tijdvak 0 pakt 4..9, tijdvak 1 verschuift drie op en pakt 7..12; alles in rangorde.
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8, 9), first.map { it.id })
        assertEquals(listOf(1, 2, 3, 7, 8, 9, 10, 11, 12), next.map { it.id })
    }

    @Test
    fun staleTitlesDropOutOfThePinnedHead() {
        val ranked = (1..18).map { item(it) }
        val stale = setOf(ExposureKeys.of(ranked[0]), ExposureKeys.of(ranked[1]))
        val selected = TasteRailRule.rotatingSelection(ranked, limit = 9, bucket = 0L, stale = stale)
        assertEquals(9, selected.size)
        // De eerste twee zakken naar de staart en de kop wordt 3, 4, 5; niemand staat dubbel.
        assertEquals(listOf(3, 4, 5), selected.take(3).map { it.id })
        assertFalse(selected.any { it.id == 1 || it.id == 2 })
        assertEquals(selected.size, selected.map { it.id }.toSet().size)
    }

    @Test
    fun aShortRowReturnsEverythingWithoutRotating() {
        val ranked = (1..4).map { item(it) }
        assertEquals(
            listOf(1, 2, 3, 4),
            TasteRailRule.rotatingSelection(ranked, limit = 9, bucket = 7L).map { it.id },
        )
    }
}
