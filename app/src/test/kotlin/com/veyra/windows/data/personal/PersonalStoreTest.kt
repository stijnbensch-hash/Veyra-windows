package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.playback.PlaybackRequest
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PersonalStoreTest {
    private fun movie(
        id: Int,
        title: String,
        year: String? = "2020",
        rating: Double? = 7.0,
        imdb: String? = null,
    ) = CatalogItem(
        id = id,
        kind = MediaKind.Movie,
        title = title,
        overview = "",
        posterPath = "/p$id.jpg",
        backdropPath = null,
        year = year,
        rating = rating,
        imdbId = imdb,
    )

    private fun series(id: Int, title: String, year: String? = "2021") = CatalogItem(
        id = id,
        kind = MediaKind.Series,
        title = title,
        overview = "",
        posterPath = "/t$id.jpg",
        backdropPath = null,
        year = year,
        rating = 8.0,
    )

    private fun request(contentId: String, isEpisode: Boolean = false) = PlaybackRequest(
        source = PlayableSource(
            id = "bron",
            serverId = "server",
            serverName = "Eigen server",
            name = "film.mkv",
            description = "",
            url = "https://example.invalid/stream",
        ),
        title = if (isEpisode) "De aflevering" else "De film",
        seriesTitle = if (isEpisode) "De serie" else null,
        queryTitle = if (isEpisode) "De serie" else "De film",
        season = if (isEpisode) 2 else null,
        episode = if (isEpisode) 5 else null,
        tmdbId = 100,
        contentId = contentId,
    )

    @Test
    fun titleKeyStaysStableAcrossSources() {
        assertEquals("tmdb-m-603", TitleKey.make(603, true, "The Matrix"))
        assertEquals("tmdb-t-1399", TitleKey.make(1399, false, "Game of Thrones"))
        assertEquals("imdb-tt0133093", TitleKey.make(null, true, "The Matrix", "TT0133093"))
        assertEquals("title-the matrix", TitleKey.make(null, true, "  Thé   Matrix! "))
        assertEquals("title-amelie", TitleKey.make(0, true, "Amélie"))
        assertEquals("tmdb:movie:603", TitleKey.contentId("tmdb-m-603"))
        assertEquals("tmdb:tv:1399", TitleKey.contentId("tmdb-t-1399"))
        assertNull(TitleKey.contentId("imdb-tt0133093"))
        assertNull(TitleKey.contentId("title-the matrix"))
        assertEquals("tmdb:movie:603", TitleKey.contentId(TitleKey.of(movie(603, "The Matrix"))))
        assertEquals("movie:603", TitleRatingsStore.contentKey("tmdb-m-603"))
        assertEquals("tv:1399", TitleRatingsStore.contentKey("tmdb-t-1399"))
        assertNull(TitleRatingsStore.contentKey("imdb-tt0133093"))
    }

    @Test
    fun savedTitlesKeepOrderAndMetadata() {
        val dir = Files.createTempDirectory("veyra-favorites")
        val file = dir.resolve("favorites.json")
        var clock = 1_000L
        val store = SavedTitlesStore(file, now = { clock })

        assertTrue(store.add(movie(1, "Eerste")))
        clock = 2_000L
        assertTrue(store.add(series(2, "Tweede")))
        assertEquals(listOf("Tweede", "Eerste"), store.all().map { it.title })
        assertTrue(store.contains(movie(1, "Eerste")))

        // Zelfde titel nog eens: alleen de metadata wordt bijgewerkt, het tijdstip blijft staan.
        clock = 3_000L
        assertFalse(store.add(movie(1, "Eerste", rating = 9.1)))
        assertEquals(listOf("Tweede", "Eerste"), store.all().map { it.title })
        assertEquals(9.1, store.all().last().rating)
        assertEquals(1_000L, store.all().last().addedAt)

        // Opnieuw laden vanaf schijf geeft dezelfde lijst.
        val reloaded = SavedTitlesStore(file)
        assertEquals(listOf("Tweede", "Eerste"), reloaded.all().map { it.title })
        assertEquals("tmdb-m-1", reloaded.all().last().id)

        // De kaart behoudt zijn volledige posteradres.
        val card = reloaded.all().last().toCatalogItem()
        assertEquals("https://image.tmdb.org/t/p/w500/p1.jpg", card.posterUrl())

        assertFalse(store.toggle(movie(1, "Eerste")))
        assertEquals(1, store.count())
        assertTrue(store.toggle(movie(1, "Eerste")))
        assertEquals(2, store.count())
        assertEquals(listOf("Eerste", "Tweede"), store.all().map { it.title })

        // Beschadigde opslag wordt apart bewaard in plaats van stil gewist.
        Files.writeString(file, "{geen json")
        val broken = SavedTitlesStore(file)
        assertEquals(0, broken.count())
        assertTrue(Files.exists(dir.resolve("favorites.json.unreadable")))

        // De grens van de kijklijst houdt de nieuwste titels.
        val watchlistFile = dir.resolve("watchlist.json")
        var stamp = 10L
        val watchlist = SavedTitlesStore(watchlistFile, now = { stamp++ }, limit = 2)
        watchlist.add(movie(10, "A"))
        watchlist.add(movie(11, "B"))
        watchlist.add(movie(12, "C"))
        assertEquals(listOf("C", "B"), watchlist.all().map { it.title })
    }

    @Test
    fun watchlistMoveRaisesOnlyTheTimestampsThatNeedToShift() {
        val dir = Files.createTempDirectory("veyra-watchlist-move")
        val file = dir.resolve("watchlist.json")
        var clock = 1_000L
        val store = SavedTitlesStore(file, now = { clock }, limit = SavedTitlesStore.MAX_WATCHLIST)
        store.add(movie(1, "A")); clock = 2_000L
        store.add(movie(2, "B")); clock = 3_000L
        store.add(movie(3, "C"))
        assertEquals(listOf("C", "B", "A"), store.all().map { it.title })

        // Eén plek naar voren: alleen de verplaatste titel krijgt een tijdstip net boven zijn nieuwe buur.
        val up = store.move("tmdb-m-1", "tmdb-m-2", before = true)
        assertEquals(listOf("tmdb-m-1"), up.map { it.id })
        assertEquals(1L + 2_000L, up.single().addedAt)
        assertEquals(listOf("C", "A", "B"), store.all().map { it.title })

        // Naar het begin: alleen de titel bovenaan krijgt een tijdstip boven de vorige kop.
        val toStart = store.move("tmdb-m-1", "tmdb-m-3", before = true)
        assertEquals(listOf("tmdb-m-1"), toStart.map { it.id })
        assertEquals(listOf("A", "C", "B"), store.all().map { it.title })
        assertTrue(store.all().zipWithNext().all { (left, right) -> left.addedAt > right.addedAt })

        // Eén plek naar achteren en naar het einde: de titels erboven krijgen het nieuwere tijdstip.
        val down = store.move("tmdb-m-1", "tmdb-m-3", before = false)
        assertEquals(listOf("tmdb-m-3"), down.map { it.id })
        assertEquals(listOf("C", "A", "B"), store.all().map { it.title })
        val toEnd = store.move("tmdb-m-3", "tmdb-m-2", before = false)
        assertEquals(setOf("tmdb-m-1", "tmdb-m-2"), toEnd.map { it.id }.toSet())
        assertEquals(listOf("A", "B", "C"), store.all().map { it.title })
        assertTrue(store.all().zipWithNext().all { (left, right) -> left.addedAt > right.addedAt })

        // Niets verandert: geen wijzigingen en geen nieuw tijdstip.
        val before = store.all().map { it.addedAt }
        assertTrue(store.move("tmdb-m-1", "tmdb-m-1", before = true).isEmpty())
        assertTrue(store.move("tmdb-m-9", "tmdb-m-2", before = true).isEmpty())
        assertTrue(store.move("tmdb-m-1", "tmdb-m-2", before = true).isEmpty())
        assertEquals(before, store.all().map { it.addedAt })

        // Na herladen staat dezelfde volgorde op schijf.
        assertEquals(listOf("A", "B", "C"), SavedTitlesStore(file).all().map { it.title })
    }

    @Test
    fun favoritesSortPutsMissingValuesLast() {
        val a = movie(1, "Beta", year = "2001", rating = 7.0)
        val b = movie(2, "Alpha", year = "2018", rating = 8.0)
        val c = movie(3, "Élite", year = null, rating = null)

        assertEquals(listOf("Alpha", "Beta", "Élite"), FavoritesSort.Title.sorted(listOf(a, b, c)).map { it.title })
        assertEquals(listOf("Alpha", "Beta", "Élite"), FavoritesSort.YearNewest.sorted(listOf(a, b, c)).map { it.title })
        assertEquals(listOf("Beta", "Alpha", "Élite"), FavoritesSort.YearOldest.sorted(listOf(a, b, c)).map { it.title })
        assertEquals(listOf("Alpha", "Beta", "Élite"), FavoritesSort.Rating.sorted(listOf(a, b, c)).map { it.title })
        assertEquals(listOf(a, b, c), FavoritesSort.Recent.sorted(listOf(a, b, c)))
        assertEquals(FavoritesSort.Title, FavoritesSort.of("title"))
        assertEquals(FavoritesSort.Recent, FavoritesSort.of("onbekend"))
    }

    @Test
    fun ratingsAcceptOneToTenOnlyAndPersist() {
        val dir = Files.createTempDirectory("veyra-ratings")
        val file = dir.resolve("ratings.json")
        val store = TitleRatingsStore(file, now = { 5_000L })
        val matrix = movie(603, "The Matrix")

        assertTrue(store.setRating(matrix, 8))
        assertEquals(8, store.rating(matrix))
        assertFalse(store.setRating(matrix, 0))
        assertFalse(store.setRating(matrix, 11))
        assertEquals(8, store.rating(matrix))
        assertFalse(store.setRating(matrix, 8))
        assertTrue(store.setRating(matrix, null))
        assertNull(store.rating(matrix))

        store.setRating(matrix, 9)
        val reloaded = TitleRatingsStore(file)
        assertEquals(9, reloaded.rating(matrix))
        // Een oud, kapot cijfer telt niet mee.
        Files.writeString(file, """{"tmdb-m-603":{"value":42,"ratedAt":1}}""")
        assertEquals(0, TitleRatingsStore(file).count())
    }

    @Test
    fun collectionsAddDedupeReorderAndPersist() {
        val dir = Files.createTempDirectory("veyra-collections")
        val file = dir.resolve("collections.json")
        var clock = 100L
        val store = CollectionsStore(file, now = { clock })
        val collection = store.create("Matrix", description = "De reeks", sortMode = CollectionSortMode.Manual)
        clock = 101L
        assertTrue(store.addItem(movie(603, "The Matrix", year = "1999"), collection.id))
        assertFalse(store.addItem(movie(603, "The Matrix"), collection.id))
        assertTrue(store.addItem(movie(604, "The Matrix Reloaded", year = "2003"), collection.id))
        assertTrue(store.addItem(movie(605, "The Matrix Revolutions", year = "2003"), collection.id))
        assertTrue(store.addItem(series(700, "Matrix: The Animatrix", year = "2003"), collection.id))

        val current = store.collection(collection.id)!!
        assertEquals(4, current.items.size)
        assertEquals("The Matrix", current.orderedItems.first().title)

        // Handmatig verplaatsen.
        val first = current.items.first { it.title == "The Matrix" }
        store.moveItem(first.id, collection.id, 1)
        assertEquals("The Matrix Reloaded", store.collection(collection.id)!!.orderedItems.first().title)

        // Sorteren op titel en releasedatum.
        store.setSortMode(collection.id, CollectionSortMode.Title)
        assertEquals(listOf("Matrix: The Animatrix", "The Matrix", "The Matrix Reloaded", "The Matrix Revolutions"),
            store.collection(collection.id)!!.orderedItems.map { it.title })
        store.setSortMode(collection.id, CollectionSortMode.ReleaseDate)
        assertEquals(listOf("The Matrix", "The Matrix Reloaded", "The Matrix Revolutions", "Matrix: The Animatrix"),
            store.collection(collection.id)!!.orderedItems.map { it.title })

        // Chronologie wordt nooit gegokt en start bij de huidige handmatige volgorde.
        store.setSortMode(collection.id, CollectionSortMode.Chronological)
        assertFalse(store.collection(collection.id)!!.hasChronology)
        store.seedChronology(collection.id)
        val seeded = store.collection(collection.id)!!
        assertTrue(seeded.hasChronology)
        val second = seeded.orderedItems[1]
        store.moveChronology(second.id, collection.id, -1)
        assertEquals(second.id, store.collection(collection.id)!!.orderedItems.first().id)

        // Verwijderen raakt alleen het lidmaatschap.
        val entry = store.collection(collection.id)!!.items.first()
        store.removeItem(entry.id, collection.id)
        assertEquals(3, store.collection(collection.id)!!.items.size)

        // Ontdubbelt ook op IMDb-id als het TMDB-id ontbreekt elders.
        val custom = store.create("Godfather")
        assertTrue(store.addItem(movie(238, "The Godfather", imdb = "tt0068646"), custom.id))
        val withoutTmdb = movie(0, "The Godfather", imdb = "tt0068646")
        assertFalse(store.addItem(withoutTmdb, custom.id))

        // Bewaren van een officiële filmreeks maakt een eigen kopie.
        clock = 200L
        val official = store.saveAsOwn("Alien Collection", 8091, listOf(
            movie(348, "Alien", year = "1979"),
            movie(679, "Aliens", year = "1986"),
        ))
        assertEquals(2, official.items.size)
        assertEquals(8091, official.copiedFromTmdbCollectionId)
        assertNotNull(store.collection(official.id))

        // Na opnieuw laden staat alles er nog.
        val reloaded = CollectionsStore(file)
        assertEquals(listOf("Matrix", "Godfather", "Alien Collection"), reloaded.all().map { it.name })
        assertNull(reloaded.collection("bestaat-niet"))
        assertTrue(reloaded.collectionsContaining(movie(604, "The Matrix Reloaded")).any { it.name == "Matrix" })
        assertEquals(1, reloaded.collectionsContaining(movie(679, "Aliens")).size)

        reloaded.delete(official.id)
        assertEquals(2, CollectionsStore(file).all().size)
    }

    @Test
    fun collectionCoverPrefersOwnArtworkThenItemBackdrop() {
        val dir = Files.createTempDirectory("veyra-cover")
        val store = CollectionsStore(dir.resolve("collections.json"))
        val created = store.create("Matrix")
        val item = CatalogItem(
            id = 603,
            kind = MediaKind.Movie,
            title = "The Matrix",
            overview = "",
            posterPath = "/poster.jpg",
            backdropPath = "/backdrop.jpg",
            year = "1999",
            rating = 8.2,
        )
        assertTrue(store.addItem(item, created.id))
        val collection = store.collection(created.id)!!
        val entry = collection.items.first()
        assertTrue(entry.backdropUrl!!.endsWith("/w780/backdrop.jpg"))
        assertEquals(entry.backdropUrl, collection.coverUrl)
        assertEquals("https://example.com/eigen.jpg", collection.copy(artworkUrl = "https://example.com/eigen.jpg").coverUrl)
        assertEquals(entry.posterUrl, collection.copy(items = listOf(entry.copy(backdropUrl = null))).coverUrl)
        assertEquals(entry.backdropUrl, entry.toCatalogItem().backdropUrlOverride)
    }

    @Test
    fun historyRecordsSessionsAndBuildsTimeline() {
        val dir = Files.createTempDirectory("veyra-history")
        val file = dir.resolve("history.json")
        var clock = 1_000L
        val store = WatchHistoryStore(file, now = { clock })

        val movieEvent = store.begin(request("tmdb:movie:55"))
        store.update(movieEvent, 6_000.0, 6_000.0)
        assertTrue(store.isWatched("tmdb:movie:55"))

        clock = 2_000_000_000L
        val episodeEvent = store.begin(request("tmdb:tv:100:2:5", isEpisode = true))
        store.update(episodeEvent, 1_000.0, 2_000.0)
        assertFalse(store.isWatched("tmdb:tv:100:2:5"))
        store.finish(episodeEvent, completed = true)
        assertTrue(store.isWatched("tmdb:tv:100:2:5"))
        assertTrue(store.isWatched("tmdb:tv:100"))

        val keys = store.watchedKeys()
        assertTrue("tmdb:tv:100" in keys)
        assertTrue("tmdb:movie:55" in keys)

        val zone = ZoneId.of("Europe/Brussels")
        val days = HistoryTimeline.days(store.all(), zone)
        assertEquals(2, days.size)
        // Nieuwste kijkbeurt eerst.
        assertEquals("tmdb:tv:100:2:5", days.first().entries.first().contentId)
        val episode = days.first().entries.first()
        assertEquals("De serie", episode.heading)
        assertEquals("De aflevering", episode.title)
        assertEquals("S02E05", episode.episodeCode)
        assertEquals(100.0, episode.percent ?: -1.0, 0.001)
        assertEquals(
            "S02E05 · De aflevering · ${episode.clock(zone)} · Uitgekeken",
            HistoryTimeline.detail(episode, zone),
        )

        val movieMoment = days.last().entries.first()
        assertEquals("De film", movieMoment.heading)
        assertTrue(HistoryTimeline.detail(movieMoment, zone).endsWith("Uitgekeken"))

        // Een aflevering opent de serie, een film opent de film.
        val openedSeries = HistoryTimeline.openableItem(episode)
        assertNotNull(openedSeries)
        assertEquals(MediaKind.Series, openedSeries.kind)
        assertEquals(100, openedSeries.id)
        val openedMovie = HistoryTimeline.openableItem(movieMoment)
        assertEquals(MediaKind.Movie, openedMovie?.kind)
        assertEquals(55, openedMovie?.id)

        // Een lokale titel zonder TMDB-id is niet openbaar te openen.
        val localMoment = HistoryMoment("x", "local:abc", "Eigen film", "movie", 1_000L, null, false, null)
        assertNull(HistoryTimeline.openableItem(localMoment))

        // Dagen en titels.
        val date = LocalDate.of(2026, 10, 24)
        assertEquals("Vandaag", HistoryTimeline.dayTitle(date, today = date))
        assertEquals("Gisteren", HistoryTimeline.dayTitle(date.minusDays(1), today = date))
        assertEquals("zaterdag 24 oktober", HistoryTimeline.dayTitle(date, today = date.plusDays(5), locale = Locale("nl")))
        val grouped = HistoryTimeline.days(
            store.all(),
            zone,
        )
        val expectedDay = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(2_000_000_000L), zone).toLocalDate()
        assertEquals(expectedDay, grouped.first().date)

        // Opnieuw laden en wissen.
        val reloaded = WatchHistoryStore(file)
        assertEquals(2, reloaded.count())
        reloaded.clear()
        assertEquals(0, WatchHistoryStore(file).count())
        assertNotEquals(0, store.count())
    }

    @Test
    fun historyCachesSnapshotAndWatchedKeysUntilSomethingChanges() {
        val dir = Files.createTempDirectory("veyra-history-cache")
        val file = dir.resolve("history.json")
        val store = WatchHistoryStore(file, now = { 1_000L })
        val session = store.begin(request("tmdb:movie:77"))
        store.finish(session, completed = true)

        val firstAll = store.all()
        val firstKeys = store.watchedKeys()
        assertSame(firstAll, store.all())
        assertSame(firstKeys, store.watchedKeys())
        assertTrue(store.isWatched("tmdb:movie:77"))

        // Een wijziging in dezelfde beurt maakt de bewaarde stand ongeldig.
        store.finish(session, completed = false)
        assertFalse(store.isWatched("tmdb:movie:77"))
        assertFalse(firstAll === store.all())
        assertFalse(firstKeys === store.watchedKeys())

        // Ook een samenvoeging van buitenaf werkt de stand bij.
        store.merge(
            listOf(
                WatchEvent(
                    id = "aflevering-1",
                    contentId = "tmdb:tv:5:1:2",
                    title = "De aflevering",
                    kind = "episode",
                    startedAt = 2_000L,
                    completed = true,
                ),
            ),
        )
        assertTrue(store.isWatched("tmdb:tv:5:1:2"))
        assertTrue(store.isWatched("tmdb:tv:5"))

        // En het vervangen van de hele geschiedenis wist wat er eerst stond.
        store.replaceAll(
            listOf(
                WatchEvent(
                    id = "film-2",
                    contentId = "tmdb:movie:8",
                    title = "De film",
                    kind = "movie",
                    startedAt = 3_000L,
                    completed = true,
                ),
            ),
        )
        assertFalse(store.isWatched("tmdb:tv:5"))
        assertTrue(store.isWatched("tmdb:movie:8"))

        store.removeContent("tmdb:movie:8")
        assertTrue(store.watchedKeys().isEmpty())
        assertTrue(store.all().isEmpty())
    }
}
