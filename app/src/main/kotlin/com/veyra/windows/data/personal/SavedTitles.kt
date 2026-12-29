package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.text.Collator
import java.util.Locale

/**
 * Eén bewaarde titel in je eigen favorieten of kijklijst (Apple: `VeyraFavoriteTitle`, Google TV:
 * `FavoriteTitle`). Alles wat een posterraster en de titelpagina nodig hebben zit erin, zodat de lijst
 * ook zonder netwerk te tonen is. Alleen catalogusgegevens: geen server-id's, tokens of streamadressen.
 */
@Serializable
data class SavedTitle(
    val id: String,
    val title: String,
    val isMovie: Boolean,
    val tmdbId: Long? = null,
    val imdbId: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val year: Int? = null,
    val rating: Double? = null,
    val addedAt: Long = 0L,
    /** De genre-nummers van TMDB, voor "Verras me" en "Vraag Veyra". */
    val genreIds: List<Int> = emptyList(),
    /** Oorspronkelijke taal (ISO 639-1) zoals TMDB die meegaf, voor de smaakregio per genre. */
    val originalLanguage: String? = null,
) {
    fun toCatalogItem(): CatalogItem = CatalogItem(
        id = tmdbId?.toInt() ?: 0,
        kind = if (isMovie) MediaKind.Movie else MediaKind.Series,
        title = title,
        overview = "",
        posterPath = null,
        backdropPath = null,
        year = year?.toString(),
        rating = rating,
        imdbId = imdbId,
        posterUrlOverride = posterUrl,
        backdropUrlOverride = backdropUrl,
        genreIds = genreIds,
        originalLanguage = originalLanguage,
    )

    companion object {
        fun of(item: CatalogItem, addedAt: Long): SavedTitle = SavedTitle(
            id = TitleKey.of(item),
            title = item.title.take(300),
            isMovie = item.kind == MediaKind.Movie,
            tmdbId = item.id.toLong().takeIf { it > 0 },
            imdbId = item.imdbId?.take(40),
            posterUrl = item.posterUrl()?.takeIf { it.startsWith("https://") },
            backdropUrl = item.backdropUrl()?.takeIf { it.startsWith("https://") },
            year = item.year?.trim()?.take(4)?.toIntOrNull(),
            rating = item.rating,
            addedAt = addedAt,
            genreIds = item.genreIds,
            originalLanguage = item.originalLanguage?.trim()?.lowercase()?.takeIf { it.isNotEmpty() },
        )
    }
}

/**
 * Je eigen favorieten of je kijklijst, in Veyra zelf en altijd op dit apparaat (Apple:
 * `VeyraTitleFavorites` + `VeyraTitleWatchlist`, Google TV: `TitleFavorites`). Nieuwste bovenaan, één
 * regel per titel, bewaard als leesbaar JSON.
 */
class SavedTitlesStore(
    val file: Path,
    private val now: () -> Long = System::currentTimeMillis,
    private val limit: Int = MAX_FAVORITES,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val entries: MutableList<SavedTitle> = load().toMutableList()

    private fun load(): List<SavedTitle> = runCatching {
        if (!Files.exists(file)) return@runCatching emptyList()
        val text = Files.readString(file)
        runCatching { json.decodeFromString<List<SavedTitle>>(text) }
            .getOrElse {
                // Niet te lezen: apart bewaren, anders wist de eerstvolgende wijziging de oude lijst.
                runCatching { Files.writeString(file.resolveSibling("${file.fileName}.unreadable"), text) }
                emptyList()
            }
    }.getOrDefault(emptyList()).filter { it.id.isNotBlank() && it.title.isNotBlank() }
        .distinctBy { it.id }
        .sortedByDescending { it.addedAt }
        .take(limit)

    @Synchronized
    fun all(): List<SavedTitle> = entries.toList()

    @Synchronized
    fun count(): Int = entries.size

    @Synchronized
    fun contains(item: CatalogItem): Boolean = containsId(TitleKey.of(item))

    @Synchronized
    fun containsId(id: String): Boolean = entries.any { it.id == id }

    /** De titel als kaart, of `null` als hij niet bewaard is. */
    @Synchronized
    fun entry(item: CatalogItem): SavedTitle? = entries.firstOrNull { it.id == TitleKey.of(item) }

    /**
     * Bewaart de titel bovenaan. Staat hij er al, dan worden alleen de metadatavelden bijgewerkt en
     * blijft het tijdstip staan, zodat de volgorde niet verspringt als je de titel opnieuw tegenkomt.
     * Geeft terug of de titel nieuw in de lijst kwam.
     */
    @Synchronized
    fun add(item: CatalogItem): Boolean {
        val stamp = now()
        val id = TitleKey.of(item)
        val entry = SavedTitle.of(item, stamp)
        val index = entries.indexOfFirst { it.id == id }
        if (index >= 0) {
            val merged = entry.copy(addedAt = entries[index].addedAt)
            if (merged != entries[index]) {
                entries[index] = merged
                save()
            }
            return false
        }
        entries.add(0, entry)
        while (entries.size > limit) entries.removeAt(entries.size - 1)
        save()
        return true
    }

    @Synchronized
    fun remove(item: CatalogItem): Boolean = removeId(TitleKey.of(item))

    @Synchronized
    fun removeId(id: String): Boolean {
        val removed = entries.removeAll { it.id == id }
        if (removed) save()
        return removed
    }

    /**
     * Zet een titel direct voor of na een andere in de lijst (Apple: `VeyraTitleWatchlist.move`).
     * Nieuwste bovenaan: bij Kronix bepaalt het tijdstip van een rij de plek, en een rij kan daar
     * alleen een later tijdstip krijgen (de laatste wijziging wint). Daarom wordt er niets naar
     * beneden gezet: wat onder de nieuwe plek hoort houdt zijn tijdstip, en wat erboven hoort
     * krijgt zo nodig net een milliseconde meer dan de titel eronder. Alleen de titels die echt
     * verschuiven worden gewijzigd en teruggegeven, zodat de aanroeper ze naar Kronix kan sturen.
     */
    @Synchronized
    fun move(id: String, otherId: String, before: Boolean): List<SavedTitle> {
        if (id == otherId) return emptyList()
        val order = entries.sortedByDescending { it.addedAt }.toMutableList()
        val from = order.indexOfFirst { it.id == id }
        if (from < 0) return emptyList()
        val moving = order.removeAt(from)
        val target = order.indexOfFirst { it.id == otherId }
        if (target < 0) return emptyList()
        order.add(if (before) target else target + 1, moving)
        val changed = mutableListOf<SavedTitle>()
        if (order.size > 1) {
            for (index in order.size - 2 downTo 0) {
                val floor = order[index + 1].addedAt + 1
                if (order[index].addedAt < floor) {
                    order[index] = order[index].copy(addedAt = floor)
                    changed += order[index]
                }
            }
        }
        if (changed.isEmpty()) return emptyList()
        entries.clear()
        entries.addAll(order)
        save()
        return changed
    }

    /** Geeft terug of de titel er hierna in staat. */
    @Synchronized
    fun toggle(item: CatalogItem): Boolean {
        if (contains(item)) {
            remove(item)
            return false
        }
        add(item)
        return true
    }

    @Synchronized
    fun clear() {
        if (entries.isEmpty()) return
        entries.clear()
        save()
    }

    /**
     * Vervangt alle titels met een TMDB-id door wat Kronix heeft (Apple: `VeyraTitleFavorites.applyServer`,
     * Google TV: `KronixLibrarySync.applyFavorites`). Titels zonder TMDB-id bestaan alleen op dit toestel en blijven.
     */
    @Synchronized
    fun replaceTmdbEntries(items: List<SavedTitle>) {
        val remote = items
            .filter { it.id.isNotBlank() && it.title.isNotBlank() && (it.tmdbId ?: 0L) > 0 }
            .distinctBy { it.id }
        val localOnly = entries.filter { (it.tmdbId ?: 0L) <= 0 }
        entries.clear()
        entries.addAll((remote + localOnly).sortedByDescending { it.addedAt }.take(limit))
        save()
    }

    /** Vervangt de hele lijst in een keer, bijvoorbeeld bij het herstellen van een back-up. */
    @Synchronized
    fun replaceAll(items: List<SavedTitle>) {
        val clean = items
            .filter { it.id.isNotBlank() && it.title.isNotBlank() }
            .distinctBy { it.id }
            .sortedByDescending { it.addedAt }
            .take(limit)
        entries.clear()
        entries.addAll(clean)
        save()
    }

    private fun save() {
        runCatching {
            Files.createDirectories(file.parent)
            Files.writeString(file, json.encodeToString(entries.toList()))
        }
    }

    val path: Path get() = file

    companion object {
        const val MAX_FAVORITES = 300
        const val MAX_WATCHLIST = 500
    }
}

/**
 * De volgorde van het Favorieten-scherm (Apple: `VeyraFavoritesSort`, Google TV: `FavoritesSort`). Eén
 * keuze voor de lijst, bewaard op dit apparaat; sorteren werkt op wat al in de lijst staat, zonder
 * netwerkronde. Een ontbrekend jaartal of cijfer staat onderaan, in beide richtingen; bij gelijke
 * waarden beslist de titel en dan de oorspronkelijke volgorde.
 */
enum class FavoritesSort(val key: String, val label: String) {
    Recent("recent", "Recent toegevoegd"),
    Title("title", "Alfabetisch"),
    YearNewest("yearNewest", "Nieuwste jaartal"),
    YearOldest("yearOldest", "Oudste jaartal"),
    Rating("rating", "Best beoordeeld");

    fun sorted(items: List<CatalogItem>): List<CatalogItem> {
        if (this == Recent) return items
        return items.withIndex()
            .sortedWith(Comparator { left, right ->
                val order = compare(left.value, right.value)
                if (order != 0) order else left.index.compareTo(right.index)
            })
            .map { it.value }
    }

    private fun compare(lhs: CatalogItem, rhs: CatalogItem): Int = when (this) {
        Recent -> 0
        Title -> compareTitles(lhs, rhs)
        YearNewest, YearOldest -> {
            val left = yearOf(lhs)
            val right = yearOf(rhs)
            when {
                left != null && right != null ->
                    if (left == right) compareTitles(lhs, rhs)
                    else if (this == YearNewest) right.compareTo(left) else left.compareTo(right)
                left == null && right == null -> compareTitles(lhs, rhs)
                left == null -> 1
                else -> -1
            }
        }
        Rating -> {
            val left = lhs.rating
            val right = rhs.rating
            when {
                left != null && right != null ->
                    if (left == right) compareTitles(lhs, rhs) else right.compareTo(left)
                left == null && right == null -> compareTitles(lhs, rhs)
                left == null -> 1
                else -> -1
            }
        }
    }

    companion object {
        private val collator: Collator = Collator.getInstance(Locale.forLanguageTag("nl-NL")).apply {
            strength = Collator.PRIMARY
        }

        fun of(raw: String?): FavoritesSort =
            entries.firstOrNull { it.key.equals(raw?.trim(), ignoreCase = true) } ?: Recent

        fun yearOf(item: CatalogItem): Int? =
            item.year?.trim()?.take(4)?.toIntOrNull()

        private fun compareTitles(lhs: CatalogItem, rhs: CatalogItem): Int =
            collator.compare(lhs.title.trim(), rhs.title.trim())
    }
}

/** Kleine voorkeuren van de persoonlijke lijsten, zoals de gekozen volgorde van Favorieten (`personal.json`). */
class PersonalPreferencesStore(val file: Path) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    private data class Stored(
        val favoritesSort: String = FavoritesSort.Recent.key,
        /** Back-ups die buiten de vaste back-upmap bewaard zijn, nieuwste eerst. */
        val recentBackups: List<String> = emptyList(),
    )

    private fun read(): Stored = runCatching {
        if (Files.exists(file)) json.decodeFromString<Stored>(Files.readString(file)) else Stored()
    }.getOrDefault(Stored())

    private fun write(value: Stored) {
        runCatching {
            Files.createDirectories(file.parent)
            Files.writeString(file, json.encodeToString(value))
        }
    }

    fun loadFavoriteSort(): FavoritesSort = FavoritesSort.of(read().favoritesSort)

    fun saveFavoriteSort(sort: FavoritesSort) {
        write(read().copy(favoritesSort = sort.key))
    }

    fun loadRecentBackups(): List<String> = read().recentBackups

    /** Onthoudt een back-up buiten de vaste map zodat hij in "Laatste back-ups" blijft staan. */
    fun rememberRecentBackup(path: String, limit: Int = 10) {
        val current = read()
        val clean = current.recentBackups.filterNot { it == path }.toMutableList()
        clean.add(0, path)
        write(current.copy(recentBackups = clean.take(limit)))
    }
}
