package com.veyra.windows.data.ask

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun title(
    id: Int,
    name: String,
    genreIds: List<Int>,
    rating: Double = 7.5,
    kind: MediaKind = MediaKind.Movie,
    poster: String? = "/p$id.jpg",
) = CatalogItem(
    id = id,
    kind = kind,
    title = name,
    overview = "",
    posterPath = poster,
    backdropPath = null,
    year = "2020",
    rating = rating,
    genreIds = genreIds,
)

class SurpriseTest {
    @Test
    fun gewichtenUitJeLijsten() {
        val items = listOf(
            title(1, "A", listOf(35, 18)), // comedy, drama
            title(2, "B", listOf(35)),     // comedy
            title(3, "C", listOf(27)),
        )
        val weights = Surprise.genreWeights(items)
        assertEquals(0.8, weights["comedy"]!!, 1e-9)
        assertEquals(0.45, weights["drama"]!!, 1e-9)
        assertEquals(0.45, weights["horror"]!!, 1e-9)
        assertTrue(weights["thriller"] == null)
        assertTrue(Surprise.genreWeights(emptyList()).isEmpty())
    }

    @Test
    fun kiestGevariedEnLaatGezienEnGetoondWeg() {
        val recs = listOf(
            SurpriseRecommendation(title(1, "Komedie A", listOf(35), 8.1), "comedy", "Modern Family"),
            SurpriseRecommendation(title(2, "Komedie B", listOf(35), 7.9), "comedy", null),
            SurpriseRecommendation(title(3, "Misdaad A", listOf(80), 8.5), "crime", null),
            SurpriseRecommendation(title(4, "Thriller A", listOf(53), 7.2), "thriller", null),
            SurpriseRecommendation(title(5, "Al gezien", listOf(18), 9.0), "drama", null),
            SurpriseRecommendation(title(6, "Vorig week", listOf(80), 9.1), "crime", null),
            SurpriseRecommendation(title(7, "Privé", listOf(80), 9.2), "crime", null),
        )
        val weights = mapOf("comedy" to 0.8, "crime" to 0.45, "thriller" to 0.28, "drama" to 0.1)
        val now = 10_000_000_000L
        val plan = Surprise.plan(
            count = 3,
            recommendations = recs,
            shelfTitles = emptyList(),
            genreWeights = weights,
            isWatched = { it.id == 5 },
            isBlocked = { it.id == 7 },
            recentlyShown = mapOf("Movie-6" to now - 2 * 86_400_000L),
            now = now,
            random = Random(7),
        )
        val ids = plan.suggestions.map { it.item.id }
        assertEquals(3, ids.size)
        assertFalse(5 in ids)
        assertFalse(6 in ids)
        assertFalse(7 in ids)
        // Drie verschillende hoofdgenres als ze er zijn.
        assertEquals(3, plan.suggestions.map { it.item.genreIds.first() }.distinct().size)
        assertEquals(ids.size, plan.pickedKeys.size)
        // De reden met het echte waarom.
        val comedyReason = plan.suggestions.firstOrNull { it.item.id == 1 }?.reason
        if (comedyReason != null) assertEquals("Lijkt op Modern Family, dat je keek.", comedyReason)
        assertTrue(plan.suggestions.none { it.reason.isBlank() })

        // Na 30 dagen mag dezelfde titel weer.
        val later = now + 31 * 86_400_000L
        val again = Surprise.plan(
            count = 3,
            recommendations = listOf(recs[5]),
            shelfTitles = emptyList(),
            genreWeights = weights,
            recentlyShown = mapOf("Movie-6" to now),
            now = later,
            random = Random(1),
        )
        assertEquals(listOf(6), again.suggestions.map { it.item.id })
    }

    @Test
    fun koudBeginValtTerugOpTitelsZonderAanbevelingen() {
        val fallback = listOf(title(20, "Populair", listOf(35), 7.4), title(21, "Zonder genre", emptyList(), 6.8))
        val plan = Surprise.plan(
            count = 5,
            recommendations = emptyList(),
            shelfTitles = emptyList(),
            fallbackTitles = fallback,
            random = Random(3),
        )
        assertEquals(2, plan.suggestions.size)
        assertTrue(plan.suggestions.all { it.reason == "Een goed beoordeelde titel die je nog niet zag." })
    }

    @Test
    fun redenKloptBijHetSmaakgewicht() {
        val weights = mapOf("comedy" to 0.7, "crime" to 0.4, "western" to 0.1)
        assertTrue(Surprise.reason("comedy", null, weights).startsWith("Je kijkt veel komedie"))
        assertTrue(Surprise.reason("crime", null, weights).startsWith("Past bij misdaad"))
        assertTrue(Surprise.reason("western", null, weights).startsWith("Iets anders dan je gewoonlijk kijkt"))
        assertEquals("Lijkt op Dark, dat je keek.", Surprise.reason("crime", "Dark", weights))
    }

    @Test
    fun kiezerVolgtDeShortlistEnHetTijdvenster() {
        val now = 1_000_000_000_000L
        val candidates = (1..10).map { i ->
            SurpriseCandidate("k$i", "Titel $i", listOf("comedy"), 7.0 + i * 0.1)
        }
        // Altijd de beste van de shortlist (randomUnit 0).
        val picked = SurprisePicker.pick(candidates, emptyMap(), emptySet(), emptySet(), emptyMap(), now, 0.0)
        assertEquals("k10", picked?.key)
        // Vorige week getoond: overslaan.
        val shown = SurprisePicker.pick(candidates, emptyMap(), emptySet(), emptySet(), mapOf("k10" to now - 86_400_000L), now, 0.0)
        assertEquals("k9", shown?.key)
        // Uitgesloten en geblokkeerd vallen weg.
        val blocked = SurprisePicker.pick(candidates, emptyMap(), setOf("comedy"), emptySet(), emptyMap(), now, 0.0)
        assertEquals(null, blocked)
    }

    @Test
    fun getoondeTitelsWordenBewaardEnBegrensd() {
        val dir = Files.createTempDirectory("veyra-surprise-test")
        val file = dir.resolve("surprise-shown.json")
        val store = SurpriseShownStore(file) { 123L }
        assertTrue(store.shown().isEmpty())

        store.remember(listOf("Movie-1", "Movie-2"))
        assertEquals(setOf("Movie-1", "Movie-2"), store.shown().keys)
        assertEquals(123L, store.shown()["Movie-1"])

        // Meer dan 200: de lijst blijft begrensd op 200.
        store.remember((1..250).map { "Item-$it" }, at = 500L)
        assertEquals(SurpriseShownStore.SHOWN_LIMIT, store.shown().size)
        store.remember(listOf("Movie-new"), at = 600L)
        assertEquals(600L, store.shown()["Movie-new"])
        assertEquals(SurpriseShownStore.SHOWN_LIMIT, store.shown().size)
        // De oudste (123) is er intussen uit.
        assertTrue("Movie-2" !in store.shown())

        store.clear()
        assertTrue(store.shown().isEmpty())

        // Een kapot bestand wordt apart bewaard en geeft een lege lijst, geen crash.
        Files.writeString(file, "{kapot")
        assertTrue(store.shown().isEmpty())
        assertTrue(Files.exists(dir.resolve("surprise-shown.json.unreadable")))
    }
}
