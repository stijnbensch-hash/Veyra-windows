package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PairwiseTasteTest {
    private val drama = PairwiseCandidate("Drama film", genres = listOf("drama"), decade = 1990, isMovie = true)
    private val comedy = PairwiseCandidate("Komedie film", genres = listOf("comedy"), decade = 2010, isMovie = true)

    private fun choices(vararg pairs: Pair<PairwiseCandidate, PairwiseCandidate>) =
        pairs.mapIndexed { index, (winner, loser) -> PairwiseChoice(winner, loser, at = 1000L + index) }

    private fun movie(id: Int, title: String, genreId: Int): CatalogItem = CatalogItem(
        id = id,
        kind = MediaKind.Movie,
        title = title,
        overview = "",
        posterPath = "/poster$id.jpg",
        backdropPath = null,
        year = "1994",
        rating = 7.5,
        genreIds = listOf(genreId),
        releaseDate = "1994-05-01",
    )

    @Test
    fun fitLeertHetGenreDatSteedsWint() {
        val learned = choices(
            drama to comedy,
            drama to comedy,
            drama to comedy,
            drama to comedy,
        )
        val weights = PairwiseTaste.fit(learned)
        assertTrue(weights.isNotEmpty())
        assertTrue((weights["genre:drama"] ?: 0.0) > 0.0)
        assertTrue((weights["genre:comedy"] ?: 0.0) < 0.0)
        assertEquals(listOf("drama"), PairwiseTaste.preferredGenres(weights))
        assertTrue(PairwiseTaste.probability(drama, comedy, weights) > 0.5)
        assertTrue(PairwiseTaste.probability(comedy, drama, weights) < 0.5)
        // Deterministisch: dezelfde keuzes geven altijd dezelfde gewichten.
        assertEquals(weights, PairwiseTaste.fit(learned))
    }

    @Test
    fun minderDanDrieKeuzesGeeftLeegModel() {
        assertTrue(PairwiseTaste.fit(choices(drama to comedy, drama to comedy)).isEmpty())
        assertTrue(PairwiseTaste.fit(emptyList()).isEmpty())
    }

    @Test
    fun normalizedSchaaltNaarEenEnLaatRuisVallen() {
        val result = PairwiseTaste.normalized(mapOf("a" to 2.0, "b" to 1.0, "c" to 0.05))
        assertEquals(1.0, result["a"]!!, absoluteTolerance = 1e-9)
        assertEquals(0.5, result["b"]!!, absoluteTolerance = 1e-9)
        assertNull(result["c"])
        assertTrue(PairwiseTaste.normalized(mapOf("a" to 0.01)).isEmpty())
        assertTrue(PairwiseTaste.normalized(emptyMap()).isEmpty())
    }

    @Test
    fun genreBonusGeeftSterksteGenreHetMaximum() {
        val weights = mapOf(
            "genre:drama" to 1.0,
            "genre:comedy" to 0.5,
            "genre:action" to 0.3,
            "genre:horror" to 0.2,
            "genre:western" to 0.1,
            "decade:1990" to 1.0,
            "genre:thriller" to -0.9,
        )
        val bonus = PairwiseTaste.genreBonus(weights, maximum = 0.25)
        assertEquals(0.25, bonus["drama"]!!, absoluteTolerance = 1e-9)
        assertEquals(0.25 * 0.7 / 2, bonus["comedy"]!!, absoluteTolerance = 1e-9)
        assertEquals(0.25 * 0.7 / 3, bonus["action"]!!, absoluteTolerance = 1e-9)
        assertEquals(0.25 * 0.7 / 4, bonus["horror"]!!, absoluteTolerance = 1e-9)
        // Alleen genres, de vier sterkste; negatief of te licht weegt niet mee.
        assertNull(bonus["western"])
        assertNull(bonus["thriller"])
        assertNull(bonus["decade:1990"])
        assertTrue(PairwiseTaste.genreBonus(emptyMap(), 0.25).isEmpty())
        assertTrue(PairwiseTaste.genreBonus(weights, 0.0).isEmpty())
    }

    @Test
    fun storeBewaartKeuzesEnModelEnLaadtOpnieuw() {
        val file = Files.createTempFile("pairwise-test-", ".json")
        Files.deleteIfExists(file)
        try {
            val store = PairwiseTasteStore(file, now = { 5000L })
            assertTrue(store.preferredGenres().isEmpty())
            assertFalse(store.hasLearned())
            store.record(drama, comedy)
            store.record(drama, comedy)
            store.record(drama, comedy)
            assertEquals(3, store.count())
            assertTrue(store.hasLearned())
            assertEquals(listOf("drama"), store.preferredGenres())
            assertTrue(store.isColdStartDone().not())

            val weights = store.weights()
            val reloaded = PairwiseTasteStore(file)
            assertEquals(3, reloaded.count())
            assertEquals(weights, reloaded.weights())
            assertEquals(listOf("drama"), reloaded.preferredGenres())

            reloaded.reset()
            assertEquals(0, reloaded.count())
            assertFalse(reloaded.hasLearned())
            assertFalse(Files.exists(file))
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun storeSkipGeeftEenWeekRustEnIsDueVolgtDeRegels() {
        val file = Files.createTempFile("pairwise-due-", ".json")
        Files.deleteIfExists(file)
        try {
            val at = 10_000_000L
            val store = PairwiseTasteStore(file, now = { at })
            // Koude start mag meteen, ook zonder kijkgeschiedenis.
            assertTrue(store.isDue(at = at, watchEvents = 0))
            store.markAsked(at = at)
            // Daarna een week rust, ook voor de koude start.
            assertFalse(store.isDue(at = at + 86_400_000L, watchEvents = 0))
            assertTrue(store.isDue(at = at + PairwiseTaste.questionIntervalMs, watchEvents = 0))

            store.skip(at = at)
            assertFalse(store.isDue(at = at + 6 * 86_400_000L, watchEvents = 0))
            assertTrue(store.isDue(at = at + PairwiseTaste.questionIntervalMs + 86_400_000L, watchEvents = 0))

            // Koude start klaar en het model twijfelt niet meer: geen nieuwe vraag.
            val done = PairwiseTasteStore(file, now = { at })
            done.reset()
            repeat(PairwiseTaste.coldStartThreshold) { done.record(drama, comedy, at = at) }
            assertTrue(done.isColdStartDone())
            assertTrue(done.isDue(at = at + PairwiseTaste.questionIntervalMs, watchEvents = 10, modelConfidence = 0.3))
            assertFalse(done.isDue(at = at + PairwiseTaste.questionIntervalMs, watchEvents = 10, modelConfidence = 0.9))
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun vragenPaartVerschillendeGenresEnZijnDeterministisch() {
        val candidates = listOf(
            movie(1, "Drama een", 18),
            movie(2, "Komedie een", 35),
            movie(3, "Actie een", 28),
            movie(4, "Horror een", 27),
            movie(5, "Drama twee", 18),
            movie(6, "Komedie twee", 35),
            movie(7, "Actie twee", 28),
            movie(8, "Horror twee", 27),
        )
        val questions = PairwiseQuestions.build(candidates)
        assertEquals(4, questions.size)
        assertEquals(questions, PairwiseQuestions.build(candidates))
        questions.forEach { question ->
            val a = question.first.candidate
            val b = question.second.candidate
            assertTrue(a.genres.isNotEmpty() && b.genres.isNotEmpty())
            assertTrue(a.genres.intersect(b.genres.toSet()).isEmpty(), "paren hebben verschillende genres")
            assertEquals("Film · ", question.first.meta!!.take(7))
            assertTrue(question.first.posterUrl != null)
        }
        // De dubbele titelnaam valt af: negen titels geven niet meer paren dan acht.
        assertEquals(questions, PairwiseQuestions.build(candidates + candidates.first()))
    }

    @Test
    fun fallbackEnAanvullingTotZesVragen() {
        val fallback = PairwiseQuestions.fallback()
        assertEquals(PairwiseTaste.coldStartPairs, fallback.size)
        fallback.forEach { question ->
            assertTrue(question.first.candidate.genres.isNotEmpty())
            assertTrue(question.second.candidate.genres.isNotEmpty())
            assertNull(question.first.posterUrl)
            assertTrue(question.first.symbol != null)
        }
        assertEquals(fallback, PairwiseQuestions.withFallback(emptyList()))
        val one = PairwiseQuestions.withFallback(listOf(movie(1, "Drama een", 18), movie(2, "Komedie een", 35)))
        assertEquals(PairwiseTaste.coldStartPairs, one.size)
        assertEquals(listOf("drama"), one.first().first.candidate.genres)
    }

    @Test
    fun smaakprofielTeltKoudeStartLichterDanEigenKeuze() {
        val withBoth = NowLogic.genreWeights(
            favorites = emptyList(),
            watchlist = emptyList(),
            chosen = listOf("drama"),
            pairwiseWeights = mapOf("genre:comedy" to 1.0),
        )
        assertEquals(listOf("drama", "comedy"), withBoth.map { it.first })
        assertTrue(withBoth[0].second > withBoth[1].second)
        assertEquals(1.0, withBoth.sumOf { it.second }, absoluteTolerance = 1e-9)

        val onlyPairwise = NowLogic.genreWeights(
            favorites = emptyList(),
            watchlist = emptyList(),
            pairwiseWeights = mapOf("genre:comedy" to 1.0),
        )
        assertEquals(listOf("comedy" to 1.0), onlyPairwise)

        val taste = NowLogic.taste(
            favorites = emptyList(),
            watchlistCount = 0,
            ratings = emptyList(),
            events = emptyList(),
            chosenGenres = emptyList(),
            pairwiseWeights = mapOf("genre:comedy" to 1.0),
        )
        assertFalse(taste.isEmpty)
        assertEquals(listOf("comedy"), taste.pairwiseGenres)
        assertTrue(taste.summary.contains("beginstand uit je keuzes"))
    }
}
