package com.veyra.windows.data.kronix

import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.personal.CollectionItem
import com.veyra.windows.data.personal.CollectionSortMode
import com.veyra.windows.data.personal.CollectionType
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.personal.VeyraCollection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

/**
 * Collecties in twee richtingen met Kronix (Apple: `KronixCollectionSync`).
 *
 * Wat Kronix kent: per collectie naam, volgorde, sorteerstand en artwork (alleen TMDB-afbeeldingen),
 * en per titel de plek en de chronologie als `collectionEntry` met `tmdb:movie:N` of `tmdb:tv:N`.
 * Een omschrijving, het eigen TMDB-reeksnummer en titelgegevens (poster, jaar) blijven lokaal en
 * worden bij een ronde over de binnenkomende regels heen gelegd.
 *
 * Schrijven: een wijziging van de gebruiker gaat als `collection`/`collectionEntry` in de kleine
 * wachtrij ([KronixOutbox]) en wordt door de controller verstuurd. Lezen: elke ronde haalt de
 * rijen op, behalve zolang er nog wijzigingen van deze soort wachten (dan zou de stand terugspringen).
 * Een collectie die al op deze pc stond toen Kronix gekoppeld werd, gaat eenmalig mee (`migrated`).
 */
class KronixCollectionSync(
    private val api: KronixApi,
    private val collections: CollectionsStore,
    private val outbox: KronixOutbox,
    private val statePath: Path,
    private val clock: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope,
    private val active: () -> Boolean = { true },
    private val onQueued: () -> Unit = {},
) {
    @Serializable
    private data class SyncState(val migrated: Boolean = false)

    private data class GroupSig(
        val name: String,
        val order: Int,
        val sort: String,
        val artwork: String? = null,
    )

    private data class EntrySig(
        val collectionKey: String,
        val contentID: String,
        val position: Double,
        val chronology: Int? = null,
    )

    private data class Described(
        val groups: HashMap<String, GroupSig>,
        val entries: HashMap<String, EntrySig>,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    private var groups = HashMap<String, GroupSig>()
    private var entries = HashMap<String, EntrySig>()
    private var rawGroup = HashMap<String, JSONObject>()
    private var rawEntry = HashMap<String, JSONObject>()
    private var collectionKeyByID = HashMap<String, String>()
    private var entryKeyByPair = HashMap<String, String>()
    private var migrated = false

    @Volatile
    private var loaded = false

    @Volatile
    private var applying = false

    init {
        runCatching {
            if (Files.exists(statePath)) {
                migrated = json.decodeFromString<SyncState>(Files.readString(statePath)).migrated
            }
        }
    }

    // ---- Ronde ----

    /** Uit de ronde van de controller: eerst Kronix lezen, dan eenmalig wat hier al stond aanbieden. */
    suspend fun cycle() {
        mutex.withLock {
            if (!migrated) {
                val localBefore = collections.all()
                pull(keepLocal = localBefore)
                migrateLocalOnce(localBefore)
            } else {
                pull(keepLocal = emptyList())
            }
        }
    }

    /** Live: de collecties opnieuw lezen na een wijziging op een ander toestel. */
    suspend fun refresh() {
        mutex.withLock { pull(keepLocal = emptyList()) }
    }

    private suspend fun pull(keepLocal: List<VeyraCollection>) {
        val pending = outbox.pendingLibrary()
        if (loaded && pending.any { it.kind in KINDS_COLLECTION }) return
        val groupRows = api.libraryRows("collection")
        val entryRows = api.libraryRows("collectionEntry")
        val existing = collections.all().associateBy { it.id }

        val entriesByCollection = HashMap<String, MutableList<KronixLibraryRow>>()
        for (row in entryRows) {
            val key = runCatching { JSONObject(row.valueJSON) }.getOrNull()?.optString("collectionKey", "").orEmpty()
            if (key.isNotEmpty()) entriesByCollection.getOrPut(key) { ArrayList() }.add(row)
        }

        collectionKeyByID = HashMap()
        entryKeyByPair = HashMap()
        rawGroup = HashMap()
        rawEntry = HashMap()
        for (row in entryRows) runCatching { JSONObject(row.valueJSON) }.getOrNull()?.let { rawEntry[row.key.ifEmpty { row.contentID }] = it }

        val built = ArrayList<Triple<Double, String, VeyraCollection>>()
        val remoteNames = HashSet<String>()
        for (row in groupRows) {
            val value = runCatching { JSONObject(row.valueJSON) }.getOrNull() ?: JSONObject()
            rawGroup[row.key] = value
            collectionKeyByID[collectionIdForRow(row.key)] = row.key
            val id = collectionIdForRow(row.key)
            val known = existing[id]
            val name = value.optString("name", "").trim().ifEmpty { row.key }.take(60)
            remoteNames += name.lowercase()
            val sort = sortFromWire(value.optString("sort", ""))
            val ref = value.optString("artwork", "").takeIf { isArtworkRef(it) }
            val artworkUrl = when {
                ref != null -> artworkUrlFor(ref)
                known?.artworkUrl != null && kronixArtworkRef(known.artworkUrl) == null -> known.artworkUrl
                else -> null
            }
            val items = ArrayList<CollectionItem>()
            for (entry in entriesByCollection[row.key].orEmpty()) {
                val item = itemFromRow(entry, known) ?: continue
                items.add(item)
                entryKeyByPair["${row.key}|${entry.contentID}"] = entry.key.ifEmpty { KronixListRule.stableId("collectionEntry|${row.key}|${entry.contentID}") }
            }
            val collection = VeyraCollection(
                id = id,
                name = name,
                description = known?.description,
                type = known?.type ?: CollectionType.Manual,
                items = items.sortedBy { it.manualSortIndex },
                sortMode = sort,
                artworkUrl = artworkUrl,
                tmdbCollectionId = known?.tmdbCollectionId,
                copiedFromTmdbCollectionId = known?.copiedFromTmdbCollectionId,
                createdAt = known?.createdAt ?: row.updatedAt,
                updatedAt = row.updatedAt,
            )
            built.add(Triple(value.optDouble("order", 0.0), row.key, collection))
        }
        val list = built.sortedWith(compareBy({ it.first }, { it.second })).map { it.third }.toMutableList()
        // Een collectie die al op deze pc stond en nog niet bij Kronix is, blijft staan tot de eenmalige
        // overdracht hem verstuurd heeft. Anders zou hij bij het eerste koppelen uit beeld verdwijnen.
        if (keepLocal.isNotEmpty()) {
            val remoteIDs = list.mapTo(HashSet()) { it.id }
            for (local in keepLocal) {
                if (local.id in remoteIDs || local.name.lowercase() in remoteNames) continue
                list.add(local)
            }
        }

        val described = describe(list.filter { collectionKeyByID[it.id] != null })
        groups = HashMap(described.groups)
        entries = HashMap(described.entries)
        loaded = true
        applying = true
        try {
            collections.replaceFromCloud(list)
        } finally {
            applying = false
        }
    }

    /**
     * Wat al op deze pc stond (van voor het koppelen) gaat eenmalig naar Kronix, behalve wat daar al
     * staat onder dezelfde naam. Alleen titels met een TMDB-nummer gaan mee.
     */
    private suspend fun migrateLocalOnce(localBefore: List<VeyraCollection>) {
        val remoteIDs = collectionKeyByID.keys.mapTo(HashSet()) { it }
        val remoteNames = groups.values.mapTo(HashSet()) { it.name.lowercase() }
        val missing = localBefore.filter {
            it.id !in remoteIDs && it.name.trim().lowercase() !in remoteNames
        }
        if (missing.isNotEmpty() && active()) {
            val now = clock()
            val changes = ArrayList<KronixLibraryChange>()
            val pushed = describe(missing)
            for ((key, sig) in pushed.groups) {
                changes += groupChange(key, sig, previous = null, at = now, deleted = false)
            }
            for ((key, sig) in pushed.entries) {
                changes += entryChange(key, sig, previous = null, at = now, deleted = false)
            }
            if (changes.isNotEmpty()) {
                api.pushLibrary(changes)
                groups.putAll(pushed.groups)
                entries.putAll(pushed.entries)
            }
        }
        migrated = true
        persist()
    }

    // ---- Wijzigingen van de gebruiker ----

    /** Een wijziging op dit toestel (maken, hernoemen, verplaatsen, titel erbij of eraf). */
    fun onLocalChanged() {
        if (applying || !loaded || !active()) return
        scope.launch {
            mutex.withLock {
                if (applying || !loaded || !active()) return@withLock
                val current = describe(collections.all())
                val now = clock()
                val changes = ArrayList<KronixLibraryChange>()
                for ((key, sig) in current.groups) {
                    val previous = groups[key]
                    if (previous != sig) changes += groupChange(key, sig, previous, now, deleted = false)
                }
                for (key in groups.keys) {
                    if (current.groups[key] == null) {
                        changes += KronixLibraryChange("collection", "", "", null, now, deleted = true, itemKey = key)
                    }
                }
                for ((key, sig) in current.entries) {
                    val previous = entries[key]
                    if (previous != sig) changes += entryChange(key, sig, previous, now, deleted = false)
                }
                for ((key, old) in entries) {
                    if (current.entries[key] == null) {
                        changes += KronixLibraryChange("collectionEntry", old.contentID, "", null, now, deleted = true, itemKey = key)
                    }
                }
                if (changes.isEmpty()) return@withLock
                groups = HashMap(current.groups)
                entries = HashMap(current.entries)
                outbox.addLibrary(changes)
                onQueued()
            }
        }
    }

    private fun groupChange(key: String, sig: GroupSig, previous: GroupSig?, at: Long, deleted: Boolean): KronixLibraryChange {
        val value = rawGroup[key]?.let { runCatching { JSONObject(it.toString()) }.getOrNull() } ?: JSONObject()
        value.put("name", sig.name)
        value.put("order", sig.order)
        value.put("sort", sig.sort)
        if (sig.artwork != null) {
            value.put("artwork", sig.artwork)
        } else if (previous?.artwork != null) {
            // De gebruiker haalde de afbeelding in de app weg: bij Kronix ook weg (een lege tekst wist hem).
            value.put("artwork", "")
        }
        rawGroup[key] = value
        return KronixLibraryChange(
            kind = "collection",
            contentID = "",
            title = "",
            score = null,
            updatedAt = at,
            deleted = deleted,
            itemKey = key,
            valueJSON = value.toString(),
        )
    }

    private fun entryChange(key: String, sig: EntrySig, previous: EntrySig?, at: Long, deleted: Boolean): KronixLibraryChange {
        val value = rawEntry[key]?.let { runCatching { JSONObject(it.toString()) }.getOrNull() } ?: JSONObject()
        value.put("collectionKey", sig.collectionKey)
        value.put("position", sig.position)
        if (sig.chronology != null) value.put("chronology", sig.chronology) else value.remove("chronology")
        rawEntry[key] = value
        return KronixLibraryChange(
            kind = "collectionEntry",
            contentID = sig.contentID,
            title = "",
            score = null,
            updatedAt = at,
            deleted = deleted,
            itemKey = key,
            valueJSON = value.toString(),
        )
    }

    // ---- Beschrijven (app → Kronix) ----

    private fun describe(list: List<VeyraCollection>): Described {
        val groupSigs = HashMap<String, GroupSig>()
        val entrySigs = HashMap<String, EntrySig>()
        for ((index, collection) in list.withIndex()) {
            val key = collectionKeyByID[collection.id] ?: collectionKeyFor(collection.id)
            collectionKeyByID[collection.id] = key
            val name = collection.name.trim().take(60).ifEmpty { "—" }
            val sort = sortToWire(collection.sortMode)
            val artwork = kronixArtworkRef(collection.artworkUrl)
            groupSigs[key] = GroupSig(name = name, order = index, sort = sort, artwork = artwork)
            for (item in collection.items) {
                val contentID = contentIdOf(item) ?: continue
                val pair = "$key|$contentID"
                val entryKey = entryKeyByPair[pair] ?: KronixListRule.stableId("collectionEntry|$pair")
                entryKeyByPair[pair] = entryKey
                entrySigs[entryKey] = EntrySig(
                    collectionKey = key,
                    contentID = contentID,
                    position = item.manualSortIndex.toDouble(),
                    chronology = item.chronologyIndex,
                )
            }
        }
        return Described(groupSigs, entrySigs)
    }

    /** Stopt met synchroniseren bij ontkoppelen of een verlopen koppeling; de collecties blijven staan. */
    suspend fun reset() {
        mutex.withLock {
            loaded = false
            migrated = false
            groups = HashMap()
            entries = HashMap()
            rawGroup = HashMap()
            rawEntry = HashMap()
            collectionKeyByID = HashMap()
            entryKeyByPair = HashMap()
            runCatching { Files.deleteIfExists(statePath) }
        }
    }

    private fun persist() {
        runCatching {
            statePath.parent?.let { Files.createDirectories(it) }
            Files.writeString(statePath, json.encodeToString(SyncState(migrated)))
        }
    }

    companion object {
        private val KINDS_COLLECTION = setOf("collection", "collectionEntry")
        private val ARTWORK_REF = Regex("^(w185|w342|w500|b300|b780)/[A-Za-z0-9_-]{5,60}$")
        private val TMDB_SIZES = mapOf(
            "w185" to "w185", "w342" to "w342", "w500" to "w500",
            "w300" to "b300", "w780" to "b780", "w1280" to "b780", "original" to "b780",
        )

        private fun isArtworkRef(ref: String): Boolean = ARTWORK_REF.matches(ref)

        private fun artBase(): String = KronixConfiguration.baseURL.trimEnd('/') + "/art/"

        /** Een artworkadres van de app naar de verwijzing die Kronix bewaart (`b780/naam`), of `null`. */
        fun kronixArtworkRef(reference: String?): String? {
            val clean = reference?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val base = artBase()
            if (clean.startsWith(base)) {
                val ref = clean.substring(base.length).substringBefore('.')
                return ref.takeIf { isArtworkRef(it) }
            }
            val host = runCatching { java.net.URI(clean).host }.getOrNull()?.lowercase() ?: return null
            if (!host.contains("tmdb.org")) return null
            val parts = runCatching { java.net.URI(clean).path }.getOrNull()?.split('/')?.filter { it.isNotEmpty() } ?: return null
            val at = parts.indexOf("p")
            if (at < 0 || parts.size < at + 3) return null
            val mapped = TMDB_SIZES[parts[at + 1]] ?: return null
            val name = parts[at + 2].substringBefore('.')
            val ref = "$mapped/$name"
            return ref.takeIf { isArtworkRef(it) }
        }

        fun artworkUrlFor(ref: String): String? {
            if (!isArtworkRef(ref)) return null
            return artBase() + ref
        }

        private fun sortToWire(mode: CollectionSortMode): String = when (mode) {
            CollectionSortMode.Manual -> "manual"
            CollectionSortMode.ReleaseDate -> "releaseDate"
            CollectionSortMode.Title -> "title"
            CollectionSortMode.DateAdded -> "dateAdded"
            CollectionSortMode.Chronological -> "chronological"
        }

        private fun sortFromWire(raw: String): CollectionSortMode = when (raw) {
            "releaseDate" -> CollectionSortMode.ReleaseDate
            "title" -> CollectionSortMode.Title
            "dateAdded" -> CollectionSortMode.DateAdded
            "chronological" -> CollectionSortMode.Chronological
            else -> CollectionSortMode.Manual
        }

        private fun contentIdOf(item: CollectionItem): String? {
            val tmdb = item.tmdbId ?: return null
            if (tmdb <= 0) return null
            return when (item.kind) {
                MediaKind.Movie -> "tmdb:movie:$tmdb"
                MediaKind.Series -> "tmdb:tv:$tmdb"
                else -> null
            }
        }

        private fun collectionKeyFor(id: String): String {
            val uuid = runCatching { UUID.fromString(id) }.getOrNull()
            return if (uuid != null) uuid.toString().lowercase() else KronixListRule.stableId("collection|$id")
        }

        private fun collectionIdForRow(key: String): String {
            val uuid = runCatching { UUID.fromString(key) }.getOrNull()
            return if (uuid != null) uuid.toString().lowercase() else KronixListRule.stableId("collection|$key")
        }

        private fun itemFromRow(row: KronixLibraryRow, collection: VeyraCollection?): CollectionItem? {
            val parts = row.contentID.split(':')
            if (parts.size != 3 || parts[0] != "tmdb") return null
            val tmdb = parts[2].toLongOrNull()?.takeIf { it > 0 } ?: return null
            val isMovie = when (parts[1]) {
                "movie" -> true
                "tv", "show" -> false
                else -> return null
            }
            val value = runCatching { JSONObject(row.valueJSON) }.getOrDefault(JSONObject())
            val position = value.optInt("position", 0)
            val chronology = if (value.has("chronology")) value.optInt("chronology") else null
            val known = collection?.items?.firstOrNull { item ->
                item.tmdbId == tmdb && (item.kind == MediaKind.Movie) == isMovie
            }
            val poster = row.poster?.takeIf { it.isNotBlank() }?.let { KronixSocialRule.posterUrl(it) }
            return CollectionItem(
                id = KronixListRule.stableId("collection-item|${row.key.ifEmpty { row.contentID }}"),
                mediaId = if (isMovie) "tmdb:$tmdb" else "tmdb:tv:$tmdb",
                kind = if (isMovie) MediaKind.Movie else MediaKind.Series,
                tmdbId = tmdb,
                imdbId = known?.imdbId,
                title = known?.title?.ifBlank { null }
                    ?: row.title.takeIf { it.isNotBlank() }
                    ?: row.contentID,
                posterUrl = known?.posterUrl ?: poster,
                backdropUrl = known?.backdropUrl,
                year = known?.year,
                addedAt = known?.addedAt ?: row.updatedAt,
                manualSortIndex = position,
                chronologyIndex = chronology,
            )
        }
    }
}
