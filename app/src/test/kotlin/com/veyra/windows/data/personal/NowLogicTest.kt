package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.SeriesAiring
import com.veyra.windows.data.UpcomingEpisode
import java.nio.file.Files
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NowLogicTest {
    private fun movie(id: Int, title: String) = CatalogItem(
        id = id,
        kind = MediaKind.Movie,
        title = title,
        overview = "",
        posterPath = null,
        backdropPath = null,
        year = "1994",
        rating = null,
    )

    private fun series(id: Int, title: String) = CatalogItem(
        id = id,
        kind = MediaKind.Series,
        title = title,
        overview = "",
        posterPath = null,
        backdropPath = null,
        year = "2024",
        rating = null,
    )

    private fun saved(item: CatalogItem, at: Long) = SavedTitle.of(item, at)

    @Test
    fun seedsPreferRecentWatchHistoryThenFavoritesThenWatchlist() {
        val favorites = listOf(saved(movie(1, "Film A"), 10), saved(series(2, "Serie B"), 20))
        val watchlist = listOf(saved(movie(3, "Film C"), 30))
        val events = listOf(
            WatchEvent(
                id = "e1",
                contentId = "tmdb:tv:9",
                title = "Afl 1",
                kind = "episode",
                seriesTitle = "Event Serie",
                startedAt = 100,
            ),
            WatchEvent(
                id = "e2",
                contentId = "tmdb:tv:9",
                title = "Afl 2",
                kind = "episode",
                seriesTitle = "Event Serie",
                startedAt = 120,
            ),
        )
        val seeds = NowLogic.seeds(favorites, watchlist, events, limit = 3)
        assertEquals(listOf("Event Serie", "Serie B", "Film A"), seeds.map { it.title })
        assertEquals(listOf("tmdb:tv:9", "tmdb:tv:2", "tmdb:movie:1"), seeds.map { it.contentId })
        assertTrue(seeds[0].isMovie.not())
        assertTrue(seeds[2].isMovie)
        // Zonder TMDB-id geen zaadje: aanbevelingen kunnen er niet op steunen.
        val noId = SavedTitle(id = "title-zonder-id", title = "Zonder id", isMovie = true)
        assertTrue(NowLogic.seeds(listOf(noId), emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun filterUnseenDropsTitlesAlreadyKnownAndDuplicates() {
        val known = movie(5, "Al gezien")
        val seen = NowLogic.seenIds(listOf(saved(known, 1)), emptyList(), emptyList())
        val fresh = movie(6, "Nieuw")
        val result = NowLogic.filterUnseen(listOf(known, fresh, fresh.copy()), seen)
        assertEquals(listOf("Nieuw"), result.map { it.title })
        assertEquals("Omdat je De serie keek", NowLogic.becauseLabel("De serie"))
    }

    @Test
    fun tasteProfileSummarisesListsRatingsAndHistory() {
        val favorites = listOf(saved(movie(1, "Klassieker"), 10), saved(series(2, "Serie"), 20))
        val ratings = listOf(TitleRating(9, 1), TitleRating(7, 2))
        val events = listOf(
            WatchEvent(id = "a", contentId = "tmdb:tv:100", title = "Afl 1", kind = "episode", seriesTitle = "De Serie", startedAt = 1),
            WatchEvent(id = "b", contentId = "tmdb:tv:100", title = "Afl 2", kind = "episode", seriesTitle = "De Serie", startedAt = 2),
            WatchEvent(id = "c", contentId = "tmdb:movie:55", title = "Een film", kind = "movie", startedAt = 3),
        )
        val taste = NowLogic.taste(favorites, watchlistCount = 2, ratings, events)
        assertFalse(taste.isEmpty)
        assertEquals(2, taste.favoriteCount)
        assertEquals(2, taste.watchlistCount)
        assertEquals(2, taste.ratedCount)
        assertEquals(8.0, taste.averageRating)
        assertEquals(1, taste.lovedCount)
        assertEquals(1, taste.watchedMovies)
        assertEquals(1, taste.watchedSeries)
        assertEquals(listOf("De Serie" to 2), taste.topSeries)
        assertEquals(1990, taste.topDecade)
        assertTrue(taste.summary.contains("films en series"))
        assertTrue(taste.summary.contains("De Serie (2x bekeken)"))
        assertTrue(taste.summary.contains("8"))
        assertTrue(taste.summary.contains("jaren 90"))
        val empty = NowLogic.taste(emptyList(), 0, emptyList(), emptyList())
        assertTrue(empty.isEmpty)
        assertNull(empty.averageRating)
        assertEquals("Veyra Now leert van wat je kijkt.", empty.summary)
    }

    @Test
    fun timelineGroupsUpcomingByDayAndSkipsPast() {
        val today = LocalDate.of(2027, 1, 12)
        fun reminder(title: String, date: String?, code: String? = null) = NowReminder(
            titleKey = "k-$title",
            title = title,
            isMovie = false,
            airDate = date,
            episodeCode = code,
        )
        val reminders = listOf(
            reminder("Gisteren", "2027-01-11"),
            reminder("Vandaag", "2027-01-12", "S01E02"),
            reminder("Morgen", "2027-01-13", "S02E01"),
            reminder("Later", "2027-01-15"),
            reminder("Ooit", null),
        )
        val days = NowLogic.timeline(reminders, today)
        assertEquals(listOf("Vandaag", "Morgen", "Vrijdag 15 januari", "Datum nog onbekend"), days.map { it.label })
        assertTrue(days.first().entries.none { it.reminder.title == "Gisteren" })
        assertEquals("S01E02", days.first().entries.single().detailLine)
        assertEquals("S01E02", days.first().entries.single().reminder.episodeCode)
        assertNull(days.last().date)
        assertEquals("Ooit", days.last().entries.single().reminder.title)
    }

    @Test
    fun reminderFromAiringUsesNextEpisode() {
        val show = saved(series(42, "Mijn Serie"), 10)
        val airing = SeriesAiring(
            id = 42,
            title = "Mijn Serie",
            status = "Returning Series",
            nextEpisode = UpcomingEpisode(airDate = "2027-02-01", season = 3, episode = 4, name = "De aflevering"),
            lastEpisode = null,
        )
        val reminder = NowLogic.reminderFromAiring(show, airing, now = 500)
        assertNotNull(reminder)
        assertEquals("tmdb-t-42", reminder.titleKey)
        assertEquals("2027-02-01", reminder.airDate)
        assertEquals("S03E04", reminder.episodeCode)
        assertEquals("De aflevering", reminder.episodeName)
        assertEquals(500, reminder.createdAt)
        assertNull(NowLogic.reminderFromAiring(show, airing.copy(nextEpisode = null), now = 500))
    }

    @Test
    fun remindersStorePersistsReplacesAndRecoversFromUnreadableFile() {
        val dir = Files.createTempDirectory("veyra-now-test")
        val file = dir.resolve("reminders.json")
        var clock = 100L
        val store = NowRemindersStore(file) { clock }
        val first = NowReminder(titleKey = "tmdb-t-1", title = "Serie", isMovie = false, tmdbId = 1, airDate = "2027-02-01")
        assertTrue(store.put(first))
        assertFalse(store.put(first.copy(createdAt = 100)))
        assertTrue(store.put(first.copy(airDate = "2027-02-08", episodeCode = "S02E01")))
        assertEquals(1, store.count())
        assertEquals("S02E01", store.find("tmdb-t-1")?.episodeCode)
        assertFalse(store.put(first.copy(titleKey = " ", title = "Leeg")))
        assertEquals(1, NowRemindersStore(file).count())

        val broken = dir.resolve("kapot.json")
        Files.writeString(broken, "{geen json")
        val recovered = NowRemindersStore(broken)
        assertEquals(0, recovered.count())
        assertTrue(Files.exists(dir.resolve("kapot.json.unreadable")))

        assertTrue(store.remove("tmdb-t-1"))
        assertFalse(store.remove("tmdb-t-1"))
        assertEquals(0, NowRemindersStore(file).count())
    }

    @Test
    fun `genreweights tellen favorieten zwaarder dan kijklijst en keuze licht mee`() {
        val fav = SavedTitle(id = "tmdb:movie:1", title = "Actie", isMovie = true, tmdbId = 1, genreIds = listOf(28, 878))
        val list = SavedTitle(id = "tmdb:series:2", title = "Serie", isMovie = false, tmdbId = 2, genreIds = listOf(10759, 35))
        val weights = NowLogic.genreWeights(listOf(fav), listOf(list), chosen = listOf("horror"))
        val bySlug = weights.toMap()
        assertEquals(weights.map { it.second }.sum(), 1.0, 1e-9)
        assertTrue((bySlug["action"] ?: 0.0) > (bySlug["comedy"] ?: 0.0))
        assertTrue((bySlug["science-fiction"] ?: 0.0) > (bySlug["horror"] ?: 0.0))
        assertTrue((bySlug["horror"] ?: 0.0) > 0.0)
        // Een hoog cijfer bij een bekende titel telt extra mee: met een tweede genre erbij krijgt
        // dat genre daardoor een groter aandeel dan zonder cijfer.
        val single = SavedTitle(id = "tmdb:movie:3", title = "Drama", isMovie = true, tmdbId = 3, genreIds = listOf(18))
        val other = SavedTitle(id = "tmdb:movie:4", title = "Komedie", isMovie = true, tmdbId = 4, genreIds = listOf(35))
        val plain = NowLogic.genreWeights(listOf(single, other), emptyList()).toMap()
        val rated = NowLogic.genreWeights(listOf(single, other), emptyList(), mapOf(single.id to TitleRating(9))).toMap()
        assertEquals(0.5, plain["drama"] ?: 0.0, 1e-9)
        assertTrue((rated["drama"] ?: 0.0) > (rated["comedy"] ?: 0.0))
        val taste = NowLogic.taste(listOf(fav), 1, emptyList(), emptyList(), chosenGenres = listOf("action"))
        assertEquals(setOf("action", "science-fiction"), taste.genreWeights.map { it.first }.toSet())
    }

    @Test
    fun `gekozen genres geven een discover-opdracht voor films en series`() {
        val movie = NowLogic.tasteDiscoverParams("action", isMovie = true)!!
        assertEquals("28", movie["with_genres"])
        assertEquals("vote_average.desc", movie["sort_by"])
        assertEquals("Je kijkt veel Actie", NowLogic.tasteReason("action"))
        val series = NowLogic.tasteDiscoverParams("comedy", isMovie = false)!!
        assertEquals("35", series["with_genres"])
        // Series kennen thriller niet als genre: via de trefwoorden van AskFilter.
        val thriller = NowLogic.tasteDiscoverParams("thriller", isMovie = false)!!
        assertTrue(thriller.containsKey("with_keywords"))
        assertFalse(thriller.containsKey("with_genres"))
        // Een onbekend genre geeft niets.
        assertEquals(null, NowLogic.tasteDiscoverParams("onbekend", isMovie = true))
    }

}
