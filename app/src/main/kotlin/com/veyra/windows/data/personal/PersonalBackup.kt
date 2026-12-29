package com.veyra.windows.data.personal

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Bewaarde voorkeuren in een back-up (`personal.json`): nu alleen de volgorde van Favorieten. */
@Serializable
data class BackupPreferences(val favoritesSort: String? = null)

/**
 * Eén back-upbestand met al je persoonlijke gegevens van Veyra voor Windows (favorieten, kijklijst,
 * cijfers, collecties, geschiedenis, herinneringen en lijstvoorkeuren). Bewust **geen** instellingen,
 * mediaservers, wachtwoorden of tokens: die horen niet in een deelbaar bestand.
 */
@Serializable
data class PersonalBackup(
    val app: String = PersonalBackupCodec.APP_ID,
    val version: Int = PersonalBackupCodec.VERSION,
    val exportedAt: Long = 0L,
    val favorites: List<SavedTitle> = emptyList(),
    val watchlist: List<SavedTitle> = emptyList(),
    val ratings: Map<String, TitleRating> = emptyMap(),
    val collections: List<VeyraCollection> = emptyList(),
    val history: List<WatchEvent> = emptyList(),
    val reminders: List<NowReminder> = emptyList(),
    val preferences: BackupPreferences? = null,
) {
    val summary: String get() = PersonalBackupCodec.summary(this)
}

/** Wat er na een herstel in de winkels staat, voor de melding in Instellingen. */
data class RestoreSummary(
    val favorites: Int,
    val watchlist: Int,
    val ratings: Int,
    val collections: Int,
    val history: Int,
    val reminders: Int,
) {
    val text: String
        get() = listOf(
            "$favorites ${if (favorites == 1) "favoriet" else "favorieten"}",
            "$watchlist kijklijstitels",
            "$ratings ${if (ratings == 1) "cijfer" else "cijfers"}",
            "$collections ${if (collections == 1) "collectie" else "collecties"}",
            "$history kijkbeurten",
            "$reminders ${if (reminders == 1) "herinnering" else "herinneringen"}",
        ).joinToString(" · ")
}

/** Lezen en schrijven van het back-upbestand als leesbare JSON, met een vaste app-naam en versie. */
object PersonalBackupCodec {
    const val APP_ID = "veyra-windows"
    const val VERSION = 1
    private const val EXTENSION = ".json"

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun encode(backup: PersonalBackup): String = json.encodeToString(backup)

    /** Leest een back-up en weigert een ander bestand of een onbekende versie met een duidelijke reden. */
    fun decode(text: String): Result<PersonalBackup> = runCatching {
        val trimmed = text.trim()
        require(trimmed.startsWith("{")) { "Dit is geen Veyra-back-up (geen JSON-object)." }
        val backup = json.decodeFromString<PersonalBackup>(trimmed)
        require(backup.app == APP_ID) { "Dit bestand is geen Veyra voor Windows-back-up." }
        require(backup.version == VERSION) {
            "Deze back-up heeft versie ${backup.version}; deze app leest versie $VERSION."
        }
        backup
    }

    fun summary(backup: PersonalBackup): String {
        val ratingCount = backup.ratings.size
        return listOf(
            "${backup.favorites.size} ${if (backup.favorites.size == 1) "favoriet" else "favorieten"}",
            "${backup.watchlist.size} kijklijstitels",
            "$ratingCount ${if (ratingCount == 1) "cijfer" else "cijfers"}",
            "${backup.collections.size} ${if (backup.collections.size == 1) "collectie" else "collecties"}",
            "${backup.history.size} kijkbeurten",
            "${backup.reminders.size} ${if (backup.reminders.size == 1) "herinnering" else "herinneringen"}",
        ).joinToString(" · ")
    }

    fun fileName(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(Instant.ofEpochMilli(epochMillis).atZone(zone))
        return "veyra-backup-$stamp$EXTENSION"
    }
}

/**
 * Maakt en herstelt back-ups van je persoonlijke gegevens in `%APPDATA%\Veyra\backups\`. De laatste
 * tien back-ups blijven staan; een herstel vervangt per onderdeel de huidige lijst en telt niet af
 * op een extern account, zoals Apple's eigen iCloud-synchronisatie dat ook niet doet.
 */
class PersonalBackupManager(
    private val favorites: SavedTitlesStore,
    private val watchlist: SavedTitlesStore,
    private val ratings: TitleRatingsStore,
    private val collections: CollectionsStore,
    private val history: WatchHistoryStore,
    private val reminders: NowRemindersStore,
    private val preferences: PersonalPreferencesStore,
    val backupDir: Path,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** De huidige stand van alle persoonlijke opslag als één bundel. */
    fun snapshot(): PersonalBackup = PersonalBackup(
        exportedAt = now(),
        favorites = favorites.all(),
        watchlist = watchlist.all(),
        ratings = ratings.all(),
        collections = collections.all(),
        history = history.all(),
        reminders = reminders.all(),
        preferences = BackupPreferences(favoritesSort = preferences.loadFavoriteSort().key),
    )

    /** Schrijft een nieuwe back-up en houdt de nieuwste [MAX_BACKUPS] over. */
    fun createBackup(): Result<Path> = runCatching {
        val stamp = now()
        Files.createDirectories(backupDir)
        var target = backupDir.resolve(PersonalBackupCodec.fileName(stamp))
        var suffix = 2
        while (Files.exists(target)) {
            target = backupDir.resolve(PersonalBackupCodec.fileName(stamp).removeSuffix(".json") + "-$suffix.json")
            suffix += 1
        }
        Files.writeString(target, PersonalBackupCodec.encode(snapshot()))
        prune()
        target
    }

    /**
     * Schrijft een back-up naar de plek die de kijker kiest in het venster van Windows
     * (Apple: `fileExporter`). De map wordt aangemaakt als die nog niet bestaat; staat het
     * bestand in [backupDir], dan ruimt [prune] de oudere back-ups op.
     */
    fun createBackupAt(target: Path): Result<Path> = runCatching {
        target.toAbsolutePath().parent?.let { Files.createDirectories(it) }
        Files.writeString(target, PersonalBackupCodec.encode(snapshot()))
        if (target.toAbsolutePath().parent == backupDir.toAbsolutePath()) {
            prune()
        } else {
            rememberBackup(target)
        }
        target
    }

    /**
     * Onthoudt een back-up die de kijker buiten de vaste map koos of bewaarde, zodat hij in
     * "Laatste back-ups" blijft staan (ook wanneer hij alleen met "Kies een back-up…" geopend is).
     */
    fun rememberBackup(path: Path) {
        val target = path.toAbsolutePath()
        if (target.parent != backupDir.toAbsolutePath()) {
            preferences.rememberRecentBackup(target.toString())
        }
    }

    /** De voorgestelde naam in de kies-dialoog: dezelfde tijdstempel als [createBackup] gebruikt. */
    fun suggestedBackupName(): String = PersonalBackupCodec.fileName(now())

    /**
     * De gemaakte back-ups, nieuwste eerst. De volgorde komt uit de tijd in de bestandsnaam
     * (`veyra-backup-20261227-143000.json`, met `-2` en verder als twee back-ups in dezelfde
     * seconde vallen), niet uit de bestandstijd: twee back-ups die in dezelfde milliseconde
     * geschreven worden hebben dezelfde tijd, en een gekopieerde of opnieuw geplaatste back-up
     * houdt zijn oude tijd niet. Alleen als de naam geen tijd bevat valt het terug op de tijd.
     */
    fun backups(): List<Path> {
        val inDir = if (!Files.exists(backupDir)) {
            emptyList()
        } else {
            runCatching {
                Files.list(backupDir).use { stream ->
                    stream.filter { path ->
                        val name = path.fileName.toString()
                        name.startsWith("veyra-backup-") && name.endsWith(".json")
                    }.toList()
                }
            }.getOrDefault(emptyList())
        }
        // Een back-up die de kijker buiten de vaste map bewaarde, blijft ook in "Laatste back-ups"
        // staan (W1462). Weggehaalde of verdwenen bestanden vallen stil weg.
        val elsewhere = preferences.loadRecentBackups().mapNotNull { text ->
            runCatching { Path.of(text).toAbsolutePath() }.getOrNull()
                ?.takeIf { it.parent != backupDir.toAbsolutePath() && Files.isRegularFile(it) }
        }
        return (inDir + elsewhere)
            .distinctBy { it.toAbsolutePath() }
            .sortedWith(
                compareByDescending<Path> { backupStamp(it).first }
                    .thenByDescending { backupStamp(it).second }
                    .thenByDescending { runCatching { Files.getLastModifiedTime(it).toMillis() }.getOrDefault(0L) },
            )
    }

    /** De tijd in de bestandsnaam (`yyyyMMdd-HHmmss`) en het volgnummer als dezelfde seconde meerdere keren voorkomt. */
    private fun backupStamp(path: Path): Pair<String, Int> {
        val stem = path.fileName.toString().removePrefix("veyra-backup-").removeSuffix(".json")
        val match = Regex("^(\\d{8}-\\d{6})(?:-(\\d+))?$").matchEntire(stem)
            ?: return "" to 0
        return match.groupValues[1] to (match.groupValues[2].toIntOrNull() ?: 1)
    }

    /** Herstelt de nieuwste back-up uit de back-upmap. */
    fun restoreLatest(): Result<RestoreSummary> =
        backups().firstOrNull()?.let { restoreFromFile(it) }
            ?: Result.failure(IllegalStateException("Er is nog geen back-up gemaakt."))

    /** Leest een back-upbestand en zet alle persoonlijke onderdelen op de inhoud ervan. */
    fun restoreFromFile(path: Path): Result<RestoreSummary> = runCatching {
        val target = path.toAbsolutePath()
        require(target.fileName?.toString()?.endsWith(".json", ignoreCase = true) == true) {
            "Kies een Veyra-back-upbestand (.json)."
        }
        require(Files.isRegularFile(target)) { "Het bestand $target bestaat niet." }
        val text = Files.readString(target)
        val backup = PersonalBackupCodec.decode(text).getOrElse { error ->
            throw IllegalArgumentException(error.message ?: "Het back-upbestand kon niet worden gelezen.")
        }
        restore(backup)
    }

    /** Vervangt de huidige persoonlijke opslag door de inhoud van [backup]. */
    fun restore(backup: PersonalBackup): RestoreSummary {
        favorites.replaceAll(backup.favorites)
        watchlist.replaceAll(backup.watchlist)
        ratings.replaceAll(backup.ratings)
        collections.replaceAll(backup.collections)
        history.replaceAll(backup.history)
        reminders.replaceAll(backup.reminders)
        backup.preferences?.favoritesSort?.let { preferences.saveFavoriteSort(FavoritesSort.of(it)) }
        return RestoreSummary(
            favorites = favorites.count(),
            watchlist = watchlist.count(),
            ratings = ratings.count(),
            collections = collections.all().size,
            history = history.count(),
            reminders = reminders.count(),
        )
    }

    private fun prune() {
        backups().drop(MAX_BACKUPS).forEach { old -> runCatching { Files.deleteIfExists(old) } }
    }

    companion object {
        const val MAX_BACKUPS = 10
    }
}
