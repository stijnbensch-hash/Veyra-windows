package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PersonalBackupTest {
    private val movie = CatalogItem(
        id = 603,
        kind = MediaKind.Movie,
        title = "The Matrix",
        overview = "",
        posterPath = "/matrix.jpg",
        backdropPath = null,
        year = "1999",
        rating = 8.2,
    )

    private val series = CatalogItem(
        id = 1399,
        kind = MediaKind.Series,
        title = "Game of Thrones",
        overview = "",
        posterPath = "/got.jpg",
        backdropPath = null,
        year = "2011",
        rating = 8.4,
    )

    private class Fixture(dir: java.nio.file.Path, val clock: () -> Long) {
        val favorites = SavedTitlesStore(dir.resolve("favorites.json"))
        val watchlist = SavedTitlesStore(dir.resolve("watchlist.json"), limit = SavedTitlesStore.MAX_WATCHLIST)
        val ratings = TitleRatingsStore(dir.resolve("ratings.json"))
        val collections = CollectionsStore(dir.resolve("collections.json"))
        val history = WatchHistoryStore(dir.resolve("history.json"))
        val reminders = NowRemindersStore(dir.resolve("reminders.json"))
        val prefs = PersonalPreferencesStore(dir.resolve("personal.json"))
        val manager = PersonalBackupManager(
            favorites = favorites,
            watchlist = watchlist,
            ratings = ratings,
            collections = collections,
            history = history,
            reminders = reminders,
            preferences = prefs,
            backupDir = dir.resolve("backups"),
            now = clock,
        )
    }

    @Test
    fun backupCanBeSavedAtTheChosenFile() {
        val dir = Files.createTempDirectory("veyra-backup-chosen-test")
        val fixture = Fixture(dir) { 1_800_000_000_000L }
        fixture.favorites.add(movie)
        val chosen = dir.resolve("elders").resolve("mijn-veyra-backup.json")
        val saved = fixture.manager.createBackupAt(chosen).getOrThrow()
        assertEquals(chosen.toAbsolutePath(), saved.toAbsolutePath())
        assertTrue(Files.exists(chosen))
        val restored = PersonalBackupCodec.decode(Files.readString(chosen)).getOrThrow()
        assertEquals(1, restored.favorites.size)
        assertEquals("The Matrix", restored.favorites.single().title)
        assertTrue(fixture.manager.suggestedBackupName().startsWith("veyra-backup-"))
        // Een back-up buiten de vaste map blijft in "Laatste back-ups", ook na een herstart.
        assertTrue(fixture.manager.backups().any { it.toAbsolutePath() == chosen.toAbsolutePath() })
        assertTrue(
            PersonalPreferencesStore(dir.resolve("personal.json")).loadRecentBackups()
                .any { java.nio.file.Path.of(it).toAbsolutePath() == chosen.toAbsolutePath() },
        )
        // Een back-up in de vaste map staat er één keer en niet dubbel in de lijst.
        val inside = fixture.manager.createBackup().getOrThrow()
        assertEquals(1, fixture.manager.backups().count { it.toAbsolutePath() == inside.toAbsolutePath() })
    }

    @Test
    fun chosenBackupOutsideTheFolderStaysInTheRecentList() {
        val dir = Files.createTempDirectory("veyra-backup-recent-test")
        val fixture = Fixture(dir) { 1_800_000_000_000L }
        val chosen = dir.resolve("elders").resolve("gekozen-backup.json")
        Files.createDirectories(chosen.parent)
        Files.writeString(chosen, PersonalBackupCodec.encode(fixture.manager.snapshot()))
        fixture.manager.rememberBackup(chosen)
        assertTrue(fixture.manager.backups().any { it.toAbsolutePath() == chosen.toAbsolutePath() })
        // Een bestand in de vaste map hoeft niet apart onthouden te worden; het staat er al.
        val inside = dir.resolve("backups").resolve("veyra-backup-20261227-143000.json")
        Files.createDirectories(inside.parent)
        Files.writeString(inside, "{}")
        fixture.manager.rememberBackup(inside)
        assertEquals(1, fixture.manager.backups().count { it.toAbsolutePath() == inside.toAbsolutePath() })
    }

    @Test
    fun backupKeepsPersonalDataButNoSettingsOrServers() {
        val dir = Files.createTempDirectory("veyra-backup-test")
        val fixture = Fixture(dir) { 1_800_000_000_000L }
        fixture.favorites.add(movie)
        fixture.watchlist.add(series)
        fixture.ratings.setRating(movie, 9)
        val collection = fixture.collections.create("Matrix")
        assertTrue(fixture.collections.addItem(movie, collection.id))
        fixture.history.replaceAll(
            listOf(
                WatchEvent(
                    id = "e1",
                    contentId = "tmdb:movie:603",
                    title = "The Matrix",
                    kind = "movie",
                    startedAt = 500,
                    completed = true,
                ),
            ),
        )
        fixture.reminders.put(
            NowReminder(
                titleKey = "tmdb-t-1399",
                title = "Game of Thrones",
                isMovie = false,
                tmdbId = 1399,
                airDate = "2027-03-01",
                episodeCode = "S09E01",
            ),
        )
        fixture.prefs.saveFavoriteSort(FavoritesSort.Title)

        val snapshot = fixture.manager.snapshot()
        assertTrue(snapshot.summary.contains("1 favoriet"))
        assertTrue(snapshot.summary.contains("1 collectie"))

        val file = fixture.manager.createBackup().getOrThrow()
        assertTrue(Files.exists(file))
        assertTrue(file.fileName.toString().startsWith("veyra-backup-"))
        assertTrue(file.fileName.toString().endsWith(".json"))
        val text = Files.readString(file)
        assertTrue(text.contains("veyra-windows"))
        assertTrue(text.contains("The Matrix"))
        assertFalse(text.contains("token", ignoreCase = true))
        assertFalse(text.contains("password", ignoreCase = true))
        assertFalse(text.contains("servers", ignoreCase = true))
        assertFalse(text.contains("tmdbReadAccessToken"))

        // Maak de winkels leeg en zet er iets anders in: herstel moet vervangen, niet samenvoegen.
        fixture.favorites.clear()
        fixture.watchlist.clear()
        fixture.ratings.clear()
        fixture.collections.replaceAll(emptyList())
        fixture.history.clear()
        fixture.reminders.clear()
        fixture.prefs.saveFavoriteSort(FavoritesSort.Recent)
        val extra = CatalogItem(
            id = 99,
            kind = MediaKind.Movie,
            title = "Extra",
            overview = "",
            posterPath = null,
            backdropPath = null,
            year = "2020",
            rating = null,
        )
        fixture.favorites.add(extra)

        val restored = fixture.manager.restoreFromFile(file).getOrThrow()
        assertEquals(1, restored.favorites)
        assertEquals(1, restored.watchlist)
        assertEquals(1, restored.ratings)
        assertEquals(1, restored.collections)
        assertEquals(1, restored.history)
        assertEquals(1, restored.reminders)
        assertEquals(listOf("The Matrix"), fixture.favorites.all().map { it.title })
        assertEquals(listOf("Game of Thrones"), fixture.watchlist.all().map { it.title })
        assertEquals(9, fixture.ratings.rating(movie))
        assertEquals("Matrix", fixture.collections.all().single().name)
        assertEquals(1, fixture.history.count())
        assertEquals("S09E01", fixture.reminders.find("tmdb-t-1399")?.episodeCode)
        assertEquals(FavoritesSort.Title, fixture.prefs.loadFavoriteSort())
    }

    @Test
    fun restoreRejectsOtherFilesAndWrongVersionsWithoutTouchingData() {
        val dir = Files.createTempDirectory("veyra-backup-bad")
        val fixture = Fixture(dir) { 1_800_000_000_000L }
        fixture.favorites.add(movie)

        val broken = dir.resolve("kapot.json")
        Files.writeString(broken, "geen json")
        assertTrue(fixture.manager.restoreFromFile(broken).isFailure)
        assertEquals(1, fixture.favorites.count())

        val wrongApp = dir.resolve("ander.json")
        Files.writeString(wrongApp, PersonalBackupCodec.encode(PersonalBackup(app = "andere-app")))
        val appError = fixture.manager.restoreFromFile(wrongApp).exceptionOrNull()
        assertTrue(appError?.message?.contains("geen Veyra") == true)
        assertEquals(1, fixture.favorites.count())

        val wrongVersion = dir.resolve("versie.json")
        Files.writeString(wrongVersion, PersonalBackupCodec.encode(PersonalBackup(version = 99)))
        val versionError = fixture.manager.restoreFromFile(wrongVersion).exceptionOrNull()
        assertTrue(versionError?.message?.contains("versie 99") == true)
        assertEquals(1, fixture.favorites.count())

        assertTrue(fixture.manager.restoreFromFile(dir.resolve("bestaat-niet.json")).isFailure)
        assertEquals(1, fixture.favorites.count())
    }

    @Test
    fun backupKeepsNewestTenAndRestoreLatestUsesNewest() {
        val dir = Files.createTempDirectory("veyra-backup-prune")
        var clock = 1_800_000_000_000L
        val fixture = Fixture(dir) { clock }
        repeat(12) { index ->
            clock += 1_000
            if (index == 11) fixture.favorites.add(movie)
            fixture.manager.createBackup().getOrThrow()
        }
        val backups = fixture.manager.backups()
        assertEquals(10, backups.size)
        val files = Files.list(dir.resolve("backups")).use { it.toList() }
        assertEquals(10, files.size)

        assertTrue(fixture.manager.restoreLatest().getOrThrow().favorites == 1)
        assertEquals("The Matrix", fixture.favorites.all().single().title)
        assertEquals(movie.id, fixture.favorites.all().single().tmdbId?.toInt())

        val emptyDir = Files.createTempDirectory("veyra-backup-empty")
        val empty = Fixture(emptyDir) { clock }
        assertTrue(empty.manager.restoreLatest().isFailure)
        assertTrue(empty.manager.backups().isEmpty())
    }
}
