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
import java.util.UUID

/** Hoe een collectie is ontstaan (Apple: `VeyraCollectionType`). */
@Serializable
enum class CollectionType { Manual, Official, Imported }

/** Hoe de films binnen een collectie gesorteerd worden (Apple: `VeyraCollectionSortMode`). */
@Serializable
enum class CollectionSortMode(val label: String) {
    Manual("Handmatig"),
    ReleaseDate("Releasedatum"),
    Title("Alfabetisch"),
    DateAdded("Toegevoegd"),
    Chronological("Chronologie"),
}

/**
 * Eén film of serie binnen een collectie (Apple: `VeyraCollectionItem`). De identiteit (TMDB/IMDb)
 * is canoniek voor ontdubbelen; titel en poster staan erbij zodat de collectie ook zonder catalogusronde
 * te tonen is. Bewust geen bron-URL's, streams of tokens: een collectie hangt niet aan een server of
 * provider.
 */
@Serializable
data class CollectionItem(
    val id: String,
    val mediaId: String,
    val kind: MediaKind,
    val tmdbId: Long? = null,
    val imdbId: String? = null,
    val title: String,
    val posterUrl: String? = null,
    /** Brede afbeelding (16:9) van de titel, voor de collectiekaart en de achtergrond (Apple: backdrop). */
    val backdropUrl: String? = null,
    val year: Int? = null,
    val addedAt: Long = 0L,
    val manualSortIndex: Int = 0,
    val chronologyIndex: Int? = null,
) {
    fun toCatalogItem(): CatalogItem = CatalogItem(
        id = tmdbId?.toInt() ?: 0,
        kind = kind,
        title = title,
        overview = "",
        posterPath = null,
        backdropPath = null,
        year = year?.toString(),
        rating = null,
        imdbId = imdbId,
        posterUrlOverride = posterUrl,
        backdropUrlOverride = backdropUrl,
    )

    /** Zelfde titel, ongeacht welke velden van de titel op dit moment bekend zijn (Apple: `matches`). */
    fun matches(item: CatalogItem): Boolean {
        if ((kind == MediaKind.Series) != (item.kind == MediaKind.Series)) return false
        if (mediaId == canonicalId(item)) return true
        if (tmdbId != null && item.id > 0 && tmdbId == item.id.toLong()) return true
        if (!imdbId.isNullOrBlank() && imdbId == item.imdbId) return true
        return false
    }

    companion object {
        /**
         * Prioriteit TMDB → IMDb → titel (Apple: `VeyraCollectionItem.canonicalMediaID`). Een serie heeft
         * een eigen TMDB-id-ruimte: "tmdb:603" (film) en "tmdb:tv:603" (serie) zijn twee titels.
         */
        fun canonicalId(item: CatalogItem): String {
            if (item.id > 0) return if (item.kind == MediaKind.Series) "tmdb:tv:${item.id}" else "tmdb:${item.id}"
            if (!item.imdbId.isNullOrBlank()) return "imdb:${item.imdbId.trim().lowercase(Locale.ROOT)}"
            return "local:${TitleKey.normalized(item.title)}"
        }

        fun of(item: CatalogItem, index: Int, now: Long): CollectionItem = CollectionItem(
            id = UUID.randomUUID().toString(),
            mediaId = canonicalId(item),
            kind = item.kind,
            tmdbId = item.id.toLong().takeIf { it > 0 },
            imdbId = item.imdbId,
            title = item.title.take(300),
            posterUrl = item.posterUrl()?.takeIf { it.startsWith("https://") },
            backdropUrl = item.backdropUrl(780)?.takeIf { it.startsWith("https://") },
            year = item.year?.trim()?.take(4)?.toIntOrNull(),
            addedAt = now,
            manualSortIndex = index,
        )
    }
}

/**
 * Eén collectie (Apple: `VeyraCollection`): eigen lijst of bewaarde officiële TMDB-filmreeks. Bewaart
 * alleen identiteit en collectie-eigen velden, geen titelbeschrijvingen of streams.
 */
@Serializable
data class VeyraCollection(
    val id: String,
    val name: String,
    val description: String? = null,
    val type: CollectionType = CollectionType.Manual,
    val items: List<CollectionItem> = emptyList(),
    val sortMode: CollectionSortMode = CollectionSortMode.Manual,
    val artworkUrl: String? = null,
    val tmdbCollectionId: Int? = null,
    val copiedFromTmdbCollectionId: Int? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val isEmpty: Boolean get() = items.isEmpty()

    /**
     * De ene artwork-identiteit van deze collectie (Apple: `VeyraCollectionArtworkResolver`): eerst een
     * eigen gekozen afbeelding, anders de brede achtergrond van het eerste deel, en pas daarna de poster
     * van dat deel (nooit een staande poster op een brede kaart als er een backdrop is).
     */
    val coverUrl: String?
        get() = artworkUrl?.takeIf { it.isNotBlank() }
            ?: items.firstOrNull()?.backdropUrl?.takeIf { it.isNotBlank() }
            ?: items.firstOrNull()?.posterUrl?.takeIf { it.isNotBlank() }

    val hasChronology: Boolean get() = items.isNotEmpty() && items.all { it.chronologyIndex != null }

    /**
     * Items in weergavevolgorde. Handmatig en op toevoegdatum zijn volledig zelfvoorzienend; bij
     * releasedatum en titel sorteert het model zelf op wat er bekend is (jaartal, titel); chronologie
     * volgt alleen een door jou ingestelde volgorde en valt anders terug op de handmatige volgorde
     * (nooit gokken).
     */
    val orderedItems: List<CollectionItem>
        get() = when (sortMode) {
            CollectionSortMode.Manual, CollectionSortMode.Chronological ->
                if (sortMode == CollectionSortMode.Chronological && hasChronology) {
                    items.sortedWith(compareBy<CollectionItem> { it.chronologyIndex }.thenBy { it.manualSortIndex })
                } else {
                    items.sortedBy { it.manualSortIndex }
                }
            CollectionSortMode.DateAdded -> items.sortedWith(compareBy<CollectionItem> { it.addedAt }.thenBy { it.manualSortIndex })
            CollectionSortMode.ReleaseDate -> items.sortedWith(
                compareBy<CollectionItem> { it.year == null }
                    .thenBy { it.year ?: 0 }
                    .thenBy { it.manualSortIndex },
            )
            CollectionSortMode.Title -> items.sortedWith(byTitle)
        }

    companion object {
        private val collator: Collator = Collator.getInstance(Locale.forLanguageTag("nl-NL")).apply { strength = Collator.PRIMARY }
        private val byTitle: Comparator<CollectionItem> = Comparator { lhs, rhs -> collator.compare(lhs.title.trim(), rhs.title.trim()) }
    }
}

/**
 * Je collecties, bewaard in `collections.json` (Apple: `VeyraCollectionStore`). Maken, hernoemen,
 * verwijderen, films toevoegen (met ontdubbelen op identiteit), verplaatsen en chronologie instellen.
 */
class CollectionsStore(
    val file: Path,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val collections: MutableList<VeyraCollection> = load().toMutableList()

    private fun load(): List<VeyraCollection> = runCatching {
        if (!Files.exists(file)) return@runCatching emptyList()
        val text = Files.readString(file)
        runCatching { json.decodeFromString<List<VeyraCollection>>(text) }
            .getOrElse {
                runCatching { Files.writeString(file.resolveSibling("${file.fileName}.unreadable"), text) }
                emptyList()
            }
    }.getOrDefault(emptyList()).filter { it.id.isNotBlank() && it.name.isNotBlank() }

    @Synchronized
    fun all(): List<VeyraCollection> = collections.toList()

    @Synchronized
    fun collection(id: String): VeyraCollection? = collections.firstOrNull { it.id == id }

    @Synchronized
    fun create(
        name: String,
        description: String? = null,
        sortMode: CollectionSortMode = CollectionSortMode.ReleaseDate,
    ): VeyraCollection {
        val stamp = now()
        val collection = VeyraCollection(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "Nieuwe collectie" }.take(200),
            description = description?.trim()?.takeIf { it.isNotEmpty() },
            type = CollectionType.Manual,
            sortMode = sortMode,
            createdAt = stamp,
            updatedAt = stamp,
        )
        collections.add(collection)
        save()
        return collection
    }

    @Synchronized
    fun rename(id: String, name: String) {
        val index = collections.indexOfFirst { it.id == id }
        if (index < 0) return
        val cleaned = name.trim().take(200)
        if (cleaned.isEmpty() || cleaned == collections[index].name) return
        collections[index] = collections[index].copy(name = cleaned, updatedAt = now())
        save()
    }

    @Synchronized
    fun setDescription(id: String, description: String?) {
        val index = collections.indexOfFirst { it.id == id }
        if (index < 0) return
        val cleaned = description?.trim()?.takeIf { it.isNotEmpty() }
        if (cleaned == collections[index].description) return
        collections[index] = collections[index].copy(description = cleaned, updatedAt = now())
        save()
    }

    @Synchronized
    fun setSortMode(id: String, mode: CollectionSortMode) {
        val index = collections.indexOfFirst { it.id == id }
        if (index < 0 || collections[index].sortMode == mode) return
        collections[index] = collections[index].copy(sortMode = mode, updatedAt = now())
        save()
    }

    @Synchronized
    fun delete(id: String) {
        if (collections.removeAll { it.id == id }) save()
    }

    @Synchronized
    fun moveCollection(id: String, toIndex: Int) {
        val from = collections.indexOfFirst { it.id == id }
        if (from < 0) return
        val item = collections.removeAt(from)
        collections.add(toIndex.coerceIn(0, collections.size), item)
        save()
    }

    /**
     * Bewaart een officiële TMDB-filmreeks als eigen kopie (Apple: `saveAsOwnCollection`): de officiële
     * reeks zelf blijft ongemoeid, dit maakt een eigen collectie met dezelfde films.
     */
    @Synchronized
    fun saveAsOwn(name: String, tmdbCollectionId: Int, items: List<CatalogItem>): VeyraCollection {
        val stamp = now()
        val entries = items.mapIndexedNotNull { index, item ->
            if (item.id <= 0) null else CollectionItem.of(item, index, stamp)
        }.distinctBy { it.mediaId }
        val collection = VeyraCollection(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "Filmreeks" }.take(200),
            type = CollectionType.Manual,
            items = entries,
            sortMode = CollectionSortMode.ReleaseDate,
            tmdbCollectionId = tmdbCollectionId,
            copiedFromTmdbCollectionId = tmdbCollectionId,
            createdAt = stamp,
            updatedAt = stamp,
        )
        collections.add(collection)
        save()
        return collection
    }

    /** Voegt `item` toe aan de collectie, met ontdubbelen op identiteit. `false` als hij er al in zat. */
    @Synchronized
    fun addItem(item: CatalogItem, collectionId: String): Boolean {
        val index = collections.indexOfFirst { it.id == collectionId }
        if (index < 0) return false
        val collection = collections[index]
        if (collection.items.any { it.matches(item) }) return false
        val nextIndex = (collection.items.maxOfOrNull { it.manualSortIndex } ?: -1) + 1
        val entry = CollectionItem.of(item, nextIndex, now())
        collections[index] = collection.copy(items = collection.items + entry, updatedAt = now())
        save()
        return true
    }

    @Synchronized
    fun removeItem(itemId: String, collectionId: String) {
        val index = collections.indexOfFirst { it.id == collectionId }
        if (index < 0) return
        val collection = collections[index]
        val remaining = collection.items.filterNot { it.id == itemId }
        if (remaining.size == collection.items.size) return
        collections[index] = collection.copy(items = remaining, updatedAt = now())
        save()
    }

    /** Verplaatst een item in de handmatige volgorde met [delta] plekken (-1 = naar links, +1 = naar rechts). */
    @Synchronized
    fun moveItem(itemId: String, collectionId: String, delta: Int) {
        val index = collections.indexOfFirst { it.id == collectionId }
        if (index < 0) return
        val collection = collections[index]
        val ordered = collection.items.sortedBy { it.manualSortIndex }.toMutableList()
        val from = ordered.indexOfFirst { it.id == itemId }
        if (from < 0) return
        val to = (from + delta).coerceIn(0, ordered.size - 1)
        if (to == from) return
        val item = ordered.removeAt(from)
        ordered.add(to, item)
        val moved = ordered.mapIndexed { newIndex, value -> value.copy(manualSortIndex = newIndex) }
        collections[index] = collection.copy(items = moved, updatedAt = now())
        save()
    }

    /** Start de chronologie-editor vanaf de huidige handmatige volgorde (nog geen gokte volgorde). */
    @Synchronized
    fun seedChronology(collectionId: String) {
        val index = collections.indexOfFirst { it.id == collectionId }
        if (index < 0) return
        val collection = collections[index]
        if (collection.hasChronology) return
        val ordered = collection.items.sortedBy { it.manualSortIndex }
        val seeded = ordered.mapIndexed { newIndex, item -> item.copy(chronologyIndex = newIndex) }
        collections[index] = collection.copy(items = seeded, updatedAt = now())
        save()
    }

    /** Verplaatst een item in de chronologische volgorde met [delta] plekken. */
    @Synchronized
    fun moveChronology(itemId: String, collectionId: String, delta: Int) {
        val index = collections.indexOfFirst { it.id == collectionId }
        if (index < 0) return
        val collection = collections[index]
        val ordered = collection.orderedItems.toMutableList()
        val from = ordered.indexOfFirst { it.id == itemId }
        if (from < 0) return
        val to = (from + delta).coerceIn(0, ordered.size - 1)
        if (to == from) return
        val item = ordered.removeAt(from)
        ordered.add(to, item)
        val moved = ordered.mapIndexed { newIndex, value -> value.copy(chronologyIndex = newIndex) }
        collections[index] = collection.copy(items = moved, updatedAt = now())
        save()
    }

    @Synchronized
    fun toggleItem(item: CatalogItem, collectionId: String): Boolean {
        val collection = collection(collectionId) ?: return false
        val existing = collection.items.firstOrNull { it.matches(item) }
        if (existing != null) {
            removeItem(existing.id, collectionId)
            return false
        }
        addItem(item, collectionId)
        return true
    }

    @Synchronized
    fun collectionsContaining(item: CatalogItem): List<VeyraCollection> =
        collections.filter { collection -> collection.items.any { it.matches(item) } }

    /** Het aantal bekeken films in een collectie: afgekeken in de geschiedenis, op dezelfde identiteit. */
    @Synchronized
    fun watchedCount(collection: VeyraCollection, watchedContentIds: Set<String>): Int =
        collection.items.count { item ->
            if (item.kind != MediaKind.Movie || item.tmdbId == null) false
            else "tmdb:movie:${item.tmdbId}" in watchedContentIds
        }

    /**
     * Zet collecties uit een eerder bewaard JSON-bestand terug (Apple: `VeyraCollectionStore.importBackup`).
     * Bestaande collecties blijven staan; een collectie uit het bestand komt er alleen bij als er nog geen
     * collectie met dezelfde id of dezelfde naam is. Geeft het aantal toegevoegde collecties terug, of
     * `null` als het bestand geen collectielijst bevat.
     */
    @Synchronized
    fun importBackup(text: String): Int? {
        val imported = CollectionsExport.decode(text) ?: return null
        var added = 0
        for (collection in imported) {
            if (collection.id.isBlank() || collection.name.isBlank()) continue
            val idTaken = collections.any { it.id == collection.id }
            val nameTaken = collections.any { it.name.equals(collection.name, ignoreCase = true) }
            if (idTaken || nameTaken) continue
            collections.add(collection)
            added++
        }
        if (added > 0) save()
        return added
    }

    /** Vervangt alle collecties in een keer, bijvoorbeeld bij het herstellen van een back-up. */
    @Synchronized
    fun replaceAll(items: List<VeyraCollection>) {
        val clean = items.filter { it.id.isNotBlank() && it.name.isNotBlank() }.distinctBy { it.id }
        collections.clear()
        collections.addAll(clean)
        save()
    }

    /**
     * Wordt geroepen na een wijziging op dit toestel (maken, hernoemen, verplaatsen, verwijderen),
     * zodat de Kronix-sync de wijziging kan aanbieden. Een ronde van Kronix (`replaceFromCloud`)
     * zwijgt, anders zou wat van Kronix komt meteen teruggaan.
     */
    @Volatile
    var onLocalChange: (() -> Unit)? = null

    /** Vervangt alles wat van Kronix kwam, zonder het als een eigen wijziging te melden. */
    @Synchronized
    internal fun replaceFromCloud(items: List<VeyraCollection>) {
        val clean = items.filter { it.id.isNotBlank() && it.name.isNotBlank() }.distinctBy { it.id }
        collections.clear()
        collections.addAll(clean)
        save(notify = false)
    }

    private fun save(notify: Boolean = true) {
        runCatching {
            Files.createDirectories(file.parent)
            Files.writeString(file, json.encodeToString(collections.toList()))
        }
        if (notify) onLocalChange?.invoke()
    }

    val path: Path get() = file
}
