package com.veyra.windows.data.ask

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.iptv.IptvChannel
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun film(
    id: Int,
    title: String,
    genreIds: List<Int> = listOf(53),
    rating: Double = 7.8,
    year: String? = "2020",
    poster: String? = "/p$id.jpg",
    kind: MediaKind = MediaKind.Movie,
) = CatalogItem(
    id = id,
    kind = kind,
    title = title,
    overview = "",
    posterPath = poster,
    backdropPath = null,
    year = year,
    rating = rating,
    genreIds = genreIds,
)

private class FakeCatalog(
    private val films: List<CatalogItem> = emptyList(),
    private val series: List<CatalogItem> = emptyList(),
    private val liked: List<CatalogItem> = emptyList(),
    private val withPerson: List<CatalogItem> = emptyList(),
) : AskCatalog {
    var lastFilter: AskFilter? = null
    override suspend fun byFilter(filter: AskFilter, isMovie: Boolean): List<CatalogItem> {
        lastFilter = filter
        return if (isMovie) films else series
    }
    override suspend fun like(name: String, media: AskMedia): List<CatalogItem> = liked
    override suspend fun person(name: String, filter: AskFilter, media: AskMedia): List<CatalogItem> = withPerson
}

class AskEngineTest {
    private val channel = IptvChannel(id = "c1", name = "NPO 1", streamUrl = "https://example.invalid/1")
    private val sport = IptvChannel(id = "c2", name = "Ziggo Sport", streamUrl = "https://example.invalid/2", group = "Sport")

    @Test
    fun zoektOpFiltersEnGeeftEenEchteReden() = runBlocking {
        val catalog = FakeCatalog(films = listOf(film(1, "Spannende film"), film(2, "Zonder poster", poster = null)))
        val result = AskEngine.answer("iets korts en spannends", emptyList(), catalog = catalog)

        assertEquals(listOf("thriller"), result.intent.genres)
        assertEquals(60, catalog.lastFilter?.maxMinutes)
        // Zonder poster tonen we niets.
        assertEquals(listOf("Spannende film"), result.titles.map { it.item.title })
        assertTrue(result.titles.single().reason.startsWith("Past bij je vraag (thriller)"))

        // Wat je al zag blijft weg.
        val watched = AskEngine.answer("iets korts en spannends", emptyList(), catalog = catalog, isWatched = { it.id == 1 })
        assertTrue(watched.titles.isEmpty())
        assertTrue(watched.isEmpty)
    }

    @Test
    fun nogNietUitEnAlGezienBlijvenWeg() = runBlocking {
        val catalog = FakeCatalog(films = listOf(film(1, "Oud", year = "2020"), film(2, "Morgen", year = "2099")))
        val result = AskEngine.answer("iets spannends", emptyList(), catalog = catalog)
        assertEquals(listOf("Oud"), result.titles.map { it.item.title })
    }

    @Test
    fun voorbeeldEnPersoonHoudenHunEigenReden() = runBlocking {
        val like = AskEngine.answer("iets zoals Dark", emptyList(), catalog = FakeCatalog(liked = listOf(film(9, "Donker"))))
        assertEquals("Lijkt op Dark.", like.titles.single().reason)

        val person = AskEngine.answer(
            "een film met Tom Hanks",
            emptyList(),
            catalog = FakeCatalog(withPerson = listOf(film(10, "Big"))),
        )
        assertEquals("Met of van Tom Hanks.", person.titles.single().reason)
    }

    @Test
    fun vervolgvraagSlaatEerderGetoondeTitelsOver() = runBlocking {
        val catalog = FakeCatalog(films = listOf(film(1, "Eerste"), film(2, "Tweede")))
        val first = AskEngine.answer("iets spannends", emptyList(), catalog = catalog)
        assertEquals(listOf("Eerste", "Tweede"), first.titles.map { it.item.title })

        val memory = AskMemory(first.intent, first.titles.map { it.item.id }.toSet())
        val second = AskEngine.answer("zonder horror", emptyList(), memory = memory, catalog = catalog)
        assertEquals(listOf("horror"), second.intent.excludedGenres)
        assertTrue(second.titles.isEmpty())
    }

    @Test
    fun liveTvKrijgtVoorrangBijSport() = runBlocking {
        val now = 1_000_000L
        val rows = listOf(
            AskLiveRow(channel, "Journaal", now, now + 600_000),
            AskLiveRow(sport, "Voetbal: finale", now, now + 600_000),
        )
        val live = AskEngine.answer("voetbal vandaag", rows, catalog = FakeCatalog())
        assertEquals(listOf("Voetbal: finale"), live.live.map { it.title })
        assertEquals("Sport, nu op tv.", live.live.single().reason)

        val all = AskEngine.answer("wat is er nu live op tv?", rows, catalog = FakeCatalog())
        assertEquals(2, all.live.size)
        assertTrue(all.live.any { it.reason == "Nu op tv." })
        assertFalse(all.live.any { it.channel.id == "c9" })
    }

    @Test
    fun zonderCatalogusBlijvenLiveAntwoordenWerken() = runBlocking {
        val rows = listOf(AskLiveRow(channel, "Journaal", 0, 1))
        val live = AskEngine.answer("wat is er nu live op tv?", rows, catalog = null)
        assertEquals(1, live.live.size)
        assertTrue(live.titles.isEmpty())

        val titles = AskEngine.answer("iets spannends", emptyList(), catalog = null)
        assertTrue(titles.isEmpty)
        assertFalse(titles.intent.isEmpty)
    }

    @Test
    fun legeZinGeeftEenLeegAntwoord() = runBlocking {
        val result = AskEngine.answer("   ", emptyList(), catalog = FakeCatalog())
        assertTrue(result.isEmpty)
        assertTrue(result.intent.isEmpty)
    }
}
