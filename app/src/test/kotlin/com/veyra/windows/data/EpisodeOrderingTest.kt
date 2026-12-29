package com.veyra.windows.data

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EpisodeOrderingTest {
    private fun entry(id: Int, season: Int, episode: Int, order: Int, name: String? = "Aflevering $episode") =
        EpisodeGroupEntry(
            id = id,
            order = order,
            seasonNumber = season,
            episodeNumber = episode,
            name = name,
            overview = null,
            airDate = "2020-01-0${episode.coerceAtMost(9)}",
            stillPath = "/still$id.jpg",
            voteAverage = 7.5,
            runtime = 42,
        )

    @Test
    fun layoutNumbersGroupsAsSeasonsAndKeepsCanonicalNumbers() {
        // Specials staan tussen de groepen, maar horen als seizoen 0 vooraan; binnen een groep telt `order`.
        val details = EpisodeGroupDetails(
            id = "abc",
            name = "DVD Order",
            groups = listOf(
                EpisodeGroupSection(
                    id = "g2", name = "Seizoen 2", order = 2,
                    episodes = listOf(entry(2, season = 2, episode = 5, order = 2), entry(1, season = 2, episode = 4, order = 1)),
                ),
                EpisodeGroupSection(
                    id = "g0", name = "Specials", order = 3,
                    episodes = listOf(entry(9, season = 0, episode = 9, order = 1)),
                ),
                EpisodeGroupSection(
                    id = "g1", name = "Seizoen 1", order = 1,
                    episodes = listOf(entry(3, season = 1, episode = 1, order = 1), entry(4, season = 1, episode = 2, order = 2)),
                ),
            ),
        )
        val seasons = EpisodeOrderingLayout.build(details, stillUrl = { path -> path?.let { "https://img$it" } })
        assertEquals(listOf(0, 1, 2), seasons.map { it.number })
        assertEquals("Specials", seasons[0].name)
        val first = seasons[1]
        assertEquals("Seizoen 1", first.name)
        assertEquals(listOf(1, 2), first.episodes.map { it.shownEpisode })
        assertEquals(listOf(1, 2), first.episodes.map { it.number })
        val second = seasons[2]
        // Groep "Seizoen 2" wordt weergaveseizoen 2, maar de canonieke nummers zijn 4 en 5.
        assertEquals(listOf(1, 2), second.episodes.map { it.shownEpisode })
        assertEquals(listOf(4, 5), second.episodes.map { it.number })
        assertEquals(2, second.episodes.first().season)
        assertEquals(2, second.episodes.first().shownSeason)
        assertEquals("Seizoen 2", second.name)
        assertEquals(2, second.posterSeasonNumber)
        assertTrue(second.episodes.first().stillUrl!!.startsWith("https://img"))
    }

    @Test
    fun layoutUsesFallbackNameForBlankTitles() {
        val details = EpisodeGroupDetails(
            id = "x", name = "Absoluut",
            groups = listOf(EpisodeGroupSection(id = "g", name = "Alles", order = 1, episodes = listOf(entry(1, 1, 7, 1, name = "  ")))),
        )
        val seasons = EpisodeOrderingLayout.build(details, stillUrl = { null })
        assertEquals("Aflevering 7", seasons.single().episodes.single().name)
        assertNull(seasons.single().episodes.single().stillUrl)
    }

    @Test
    fun orderingTitleShowsKindExceptOriginalOrder() {
        assertEquals("DVD Order · DVD", EpisodeGroup(id = "a", name = "DVD Order", type = 3).orderingTitle)
        assertEquals("Eigen volgorde · Absoluut", EpisodeGroup(id = "b", name = "  ", type = 2).orderingTitle)
        assertEquals("Uitzending", EpisodeGroup(id = "c", name = "Uitzending", type = 1).orderingTitle)
        assertEquals("Zonder soort", EpisodeGroup(id = "d", name = "Zonder soort", type = null).orderingTitle)
    }

    @Test
    fun storeRemembersChoicePerSeriesAndClearsOnNull() {
        val file = Files.createTempDirectory("episode-ordering").resolve("orderings.json")
        val store = EpisodeOrderingStore(file)
        assertNull(store.selected(1399))
        store.select(1399, "group-a")
        store.select(1400, "group-b")
        assertEquals("group-a", store.selected(1399))
        assertEquals("group-b", EpisodeOrderingStore(file).selected(1400))
        store.select(1399, null)
        assertNull(store.selected(1399))
        assertEquals("group-b", store.selected(1400))
        store.select(1399, "  ")
        assertNull(store.selected(1399))
    }
}
