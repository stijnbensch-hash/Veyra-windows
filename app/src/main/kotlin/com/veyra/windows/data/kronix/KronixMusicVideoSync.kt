package com.veyra.windows.data.kronix

import com.veyra.windows.data.musicvideo.MusicVideoIdentity
import com.veyra.windows.data.musicvideo.MusicVideoKind
import com.veyra.windows.data.musicvideo.MusicVideoList
import com.veyra.windows.data.musicvideo.MusicVideoListEntry
import com.veyra.windows.data.musicvideo.MusicVideoListRule
import com.veyra.windows.data.musicvideo.MusicVideoStore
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

/**
 * Muziekvideolijsten in twee richtingen met Kronix (Apple: `KronixListSync` voor de clips).
 *
 * Elke lijst is een `list` met `kind = musicvideo` en elke clip een `listEntry` met `listKey`,
 * positie en de velden die een clip op een ander toestel leesbaar maken: titel, uitvoerder, jaar,
 * soort en de hoes (alleen van de beeldhost van de catalogus, anders weigert de server hem).
 * Bibliotheek en Favorieten zijn gewone lijsten met vaste sleutels (`musicvideo:library`,
 * `musicvideo:favorites`), net als bij Apple.
 *
 * Schrijven: een wijziging op dit toestel gaat via de wachtrij van de controller. Lezen: elke
 * ronde haalt de lijsten op, behalve zolang er nog lijstwijzigingen wachten. Een lijst die al
 * op deze pc stond toen Kronix gekoppeld werd, gaat eenmalig mee.
 */
class KronixMusicVideoSync(
    private val api: KronixApi,
    private val store: MusicVideoStore,
    private val outbox: KronixOutbox,
    private val statePath: Path,
    private val clock: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope,
    private val active: () -> Boolean = { true },
    private val onQueued: () -> Unit = {},
) {
    @Serializable
    private data class SyncState(val migrated: Boolean = false)

    private data class ListSig(val name: String, val order: Double, val kind: String)

    private data class EntrySig(
        val listKey: String,
        val contentId: String,
        val title: String,
        val artist: String,
        val artwork: String? = null,
        val year: Int? = null,
        val kind: String? = null,
        val album: String? = null,
        val position: Double,
    )

    private data class Described(
        val lists: HashMap<String, ListSig>,
        val entries: HashMap<String, EntrySig>,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    /** Welke sleutel bij Kronix hoort bij een lijst-id op deze pc (bijv. Favorieten onder een andere sleutel). */
    private val listKeyByLocalId = HashMap<String, String>()
    private val entryKeyByPair = HashMap<String, String>()
    private var listSnapshot = HashMap<String, ListSig>()
    private var entrySnapshot = HashMap<String, EntrySig>()
    private var rawList = HashMap<String, JSONObject>()
    private var rawEntry = HashMap<String, JSONObject>()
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
                val localBefore = store.state.value.lists
                pull(keepLocal = localBefore)
                migrateLocalOnce(localBefore)
            } else {
                pull(keepLocal = emptyList())
            }
        }
    }

    /** Live: de lijsten opnieuw lezen na een wijziging op een ander toestel. */
    suspend fun refresh() {
        mutex.withLock { pull(keepLocal = emptyList()) }
    }

    private suspend fun pull(keepLocal: List<MusicVideoList>) {
        val pending = outbox.pendingLibrary()
        if (loaded && pending.any { it.kind == "list" || it.kind == "listEntry" }) return
        val listRows = api.libraryRows("list")
        val entryRows = api.libraryRows("listEntry")
        val existing = store.state.value.lists.associateBy { it.id }

        val entriesByList = HashMap<String, MutableList<KronixLibraryRow>>()
        for (row in entryRows) {
            val value = runCatching { JSONObject(row.valueJSON) }.getOrNull() ?: continue
            val listKey = value.optString("listKey", "")
            if (listKey.isNotEmpty()) entriesByList.getOrPut(listKey) { ArrayList() }.add(row)
        }

        rawList = HashMap()
        rawEntry = HashMap()
        listKeyByLocalId = HashMap()
        entryKeyByPair = HashMap()
        for (row in listRows) runCatching { JSONObject(row.valueJSON) }.getOrNull()?.let { rawList[row.key.ifEmpty { row.contentID }] = it }
        for (row in entryRows) runCatching { JSONObject(row.valueJSON) }.getOrNull()?.let { rawEntry[row.key.ifEmpty { row.contentID }] = it }

        val built = ArrayList<Pair<Double, MusicVideoList>>()
        val remoteKeys = HashSet<String>()
        val remoteNames = HashSet<String>()
        val usedIds = HashSet<String>()
        for (row in listRows) {
            val key = row.key.ifEmpty { row.contentID }
            if (key.isEmpty()) continue
            val value = runCatching { JSONObject(row.valueJSON) }.getOrDefault(JSONObject())
            val kind = value.optString("kind", "")
            val rows = entriesByList[key].orEmpty()
            val isMusicVideo = kind == MusicVideoListRule.KIND ||
                (kind.isEmpty() && rows.isNotEmpty() && rows.all { MusicVideoIdentity.isMusicVideo(it.contentID) })
            if (!isMusicVideo) continue
            val name = value.optString("name", "").trim().ifEmpty { row.title.ifEmpty { "Lijst" } }.take(60)
            remoteKeys += key
            remoteNames += name.lowercase()
            val localId = when {
                key == MusicVideoListRule.LIBRARY_KEY -> MusicVideoListRule.LIBRARY_KEY
                key == MusicVideoListRule.FAVORITES_KEY || name.equals("Favorieten", ignoreCase = true) -> MusicVideoListRule.FAVORITES_KEY
                name.equals("Bibliotheek", ignoreCase = true) -> MusicVideoListRule.LIBRARY_KEY
                else -> key
            }.let { candidate -> if (candidate in usedIds) key else candidate }
            usedIds += localId
            listKeyByLocalId[localId] = key
            val known = existing[localId]
            val knownEntries = known?.entries?.associateBy { it.contentId }.orEmpty()
            val entries = rows.sortedBy { runCatching { JSONObject(it.valueJSON) }.getOrDefault(JSONObject()).optDouble("position", 0.0) }
                .mapIndexedNotNull { index, entryRow ->
                    val ev = runCatching { JSONObject(entryRow.valueJSON) }.getOrDefault(JSONObject())
                    val contentId = entryRow.contentID
                    if (!MusicVideoIdentity.isMusicVideo(contentId)) return@mapIndexedNotNull null
                    entryKeyByPair["$key|$contentId"] = entryRow.key.ifEmpty { KronixListRule.stableKey(key, contentId) }
                    val prior = knownEntries[contentId]
                    val artwork = ev.optString("artwork", "").takeIf { isAllowedArtwork(it) } ?: prior?.artworkUrl
                    MusicVideoListEntry(
                        contentId = contentId,
                        title = ev.optString("title", "").ifEmpty { entryRow.title }.ifEmpty { prior?.title ?: contentId }.take(200),
                        artist = ev.optString("artist", "").ifEmpty { prior?.artist ?: "" }.take(200),
                        artworkUrl = artwork,
                        year = ev.optInt("year", 0).takeIf { it in 1900..2100 } ?: prior?.year,
                        kind = MusicVideoKind.fold(ev.optString("kind", "")) ?: prior?.kind,
                        album = ev.optString("album", "").ifEmpty { prior?.album },
                        addedAt = prior?.addedAt ?: entryRow.updatedAt,
                        position = index,
                    )
                }
            built += value.optDouble("order", 0.0) to MusicVideoList(
                id = localId,
                name = name,
                kind = MusicVideoListRule.KIND,
                entries = entries,
                createdAt = known?.createdAt ?: row.updatedAt,
            )
        }
        val list = built.sortedWith(compareBy({ it.first }, { it.second.id })).map { it.second }.toMutableList()
        // Een lijst die al op deze pc stond en nog niet bij Kronix is, blijft staan tot de eenmalige overdracht.
        if (keepLocal.isNotEmpty()) {
            val remoteIDs = list.mapTo(HashSet()) { it.id }
            for (local in keepLocal) {
                if (local.id in remoteIDs || local.name.trim().lowercase() in remoteNames) continue
                if (local.id in DEFAULT_KEYS && local.entries.isEmpty()) continue
                list.add(local)
            }
        }
        // De stand die met Kronix overeenkomt: alleen wat van Kronix kwam (de extra's gaan in de overdracht).
        val remoteLists = list.filter { local ->
            val key = listKeyByLocalId[local.id]
            key != null && key in remoteKeys
        }
        val described = describe(remoteLists)
        listSnapshot = HashMap(described.lists)
        entrySnapshot = HashMap(described.entries)
        loaded = true
        applying = true
        try {
            store.replaceListsFromCloud(list)
        } finally {
            applying = false
        }
    }

    /** Wat al op deze pc stond (van voor het koppelen) gaat eenmalig naar Kronix, behalve wat daar al staat. */
    private suspend fun migrateLocalOnce(localBefore: List<MusicVideoList>) {
        val remoteKeys = listSnapshot.keys
        val remoteNames = listSnapshot.values.mapTo(HashSet()) { it.name.lowercase() }
        val missing = localBefore.filter { list ->
            if (list.id in DEFAULT_KEYS && list.entries.isEmpty()) return@filter false
            val key = listKeyByLocalId[list.id] ?: listKeyFor(list.id)
            key !in remoteKeys && list.name.trim().lowercase() !in remoteNames
        }
        if (missing.isNotEmpty() && active()) {
            val now = clock()
            val described = describe(missing)
            val changes = ArrayList<KronixLibraryChange>()
            for ((key, sig) in described.lists) changes += listChange(key, sig, now, deleted = false)
            for ((key, sig) in described.entries) changes += entryChange(key, sig, now, deleted = false)
            if (changes.isNotEmpty()) {
                api.pushLibrary(changes)
                listSnapshot.putAll(described.lists)
                entrySnapshot.putAll(described.entries)
            }
        }
        migrated = true
        persist()
    }

    // ---- Wijzigingen van de gebruiker ----

    /** Een wijziging op dit toestel (lijst maken, hernoemen, wissen, clip erop of eraf). */
    fun onLocalChanged() {
        if (applying || !loaded || !active()) return
        scope.launch {
            mutex.withLock {
                if (applying || !loaded || !active()) return@withLock
                val current = describe(store.state.value.lists)
                val now = clock()
                val changes = ArrayList<KronixLibraryChange>()
                for ((key, sig) in current.lists) {
                    if (listSnapshot[key] != sig) changes += listChange(key, sig, now, deleted = false)
                }
                for (key in listSnapshot.keys) {
                    if (current.lists[key] == null) {
                        changes += KronixLibraryChange("list", "", "", null, now, deleted = true, itemKey = key)
                    }
                }
                for ((key, sig) in current.entries) {
                    if (entrySnapshot[key] != sig) changes += entryChange(key, sig, now, deleted = false)
                }
                for ((key, old) in entrySnapshot) {
                    if (current.entries[key] == null) {
                        val value = entryValue(old, rawEntry[key] ?: JSONObject()).toString()
                        changes += KronixLibraryChange(
                            kind = "listEntry",
                            contentID = old.contentId,
                            title = "",
                            score = null,
                            updatedAt = now,
                            deleted = true,
                            itemKey = key,
                            valueJSON = value,
                        )
                    }
                }
                if (changes.isEmpty()) return@withLock
                listSnapshot = HashMap(current.lists)
                entrySnapshot = HashMap(current.entries)
                outbox.addLibrary(changes)
                onQueued()
            }
        }
    }

    private fun listChange(key: String, sig: ListSig, at: Long, deleted: Boolean): KronixLibraryChange {
        val value = rawList[key]?.let { runCatching { JSONObject(it.toString()) }.getOrNull() } ?: JSONObject()
        value.put("name", sig.name)
        value.put("order", sig.order)
        value.put("kind", sig.kind)
        if (!value.has("clearLogo")) value.put("clearLogo", "")
        rawList[key] = value
        return KronixLibraryChange(
            kind = "list",
            contentID = "",
            title = "",
            score = null,
            updatedAt = at,
            deleted = deleted,
            itemKey = key,
            valueJSON = value.toString(),
        )
    }

    private fun entryChange(key: String, sig: EntrySig, at: Long, deleted: Boolean): KronixLibraryChange {
        val value = entryValue(sig, rawEntry[key] ?: JSONObject())
        rawEntry[key] = value
        return KronixLibraryChange(
            kind = "listEntry",
            contentID = sig.contentId,
            title = "",
            score = null,
            updatedAt = at,
            deleted = deleted,
            itemKey = key,
            valueJSON = value.toString(),
        )
    }

    /** De regel zoals Kronix hem bewaart; wat dit toestel niet kent (logo, maat, albumkoppeling) blijft uit [raw] staan. */
    private fun entryValue(sig: EntrySig, raw: JSONObject): JSONObject {
        val value = runCatching { JSONObject(raw.toString()) }.getOrDefault(JSONObject())
        value.put("listKey", sig.listKey)
        value.put("title", sig.title)
        value.put("position", sig.position)
        if (!value.has("clearLogo")) value.put("clearLogo", "")
        if (!value.has("metadataEdited")) value.put("metadataEdited", false)
        // Wat dit toestel niet weet (het beeld, de uitvoerder, het jaar, de soort, het album) blijft staan
        // in plaats van gewist te worden: de webconsole kan het hebben gezet.
        if (sig.artwork != null && isAllowedArtwork(sig.artwork)) value.put("artwork", sig.artwork)
        if (sig.artist.isNotEmpty()) value.put("artist", sig.artist)
        if (sig.year != null && sig.year in 1900..2100) value.put("year", sig.year)
        val kind = MusicVideoKind.fold(sig.kind)
        if (kind != null) value.put("kind", kind)
        if (!sig.album.isNullOrBlank()) value.put("album", sig.album)
        return value
    }

    // ---- Beschrijven (app → Kronix) ----

    private fun describe(lists: List<MusicVideoList>): Described {
        val listSigs = HashMap<String, ListSig>()
        val entrySigs = HashMap<String, EntrySig>()
        var order = 0.0
        for (list in lists) {
            val isDefault = list.id == MusicVideoListRule.LIBRARY_KEY || list.id == MusicVideoListRule.FAVORITES_KEY
            val key = listKeyByLocalId[list.id] ?: listKeyFor(list.id)
            // Een lege Bibliotheek of Favorieten die Kronix nog niet kent hoeft daar niet te verschijnen.
            if (isDefault && list.entries.isEmpty() && key !in listSnapshot && key !in rawList) continue
            listKeyByLocalId[list.id] = key
            val name = list.name.trim().take(60).ifEmpty { "Lijst" }
            listSigs[key] = ListSig(name = name, order = order, kind = MusicVideoListRule.KIND)
            order += 1.0
            for (entry in list.entries) {
                if (!MusicVideoIdentity.isMusicVideo(entry.contentId)) continue
                val pair = "$key|${entry.contentId}"
                val entryKey = entryKeyByPair[pair] ?: KronixListRule.stableKey(key, entry.contentId)
                entryKeyByPair[pair] = entryKey
                entrySigs[entryKey] = EntrySig(
                    listKey = key,
                    contentId = entry.contentId,
                    title = safeText(entry.title),
                    artist = safeText(entry.artist),
                    artwork = entry.artworkUrl?.takeIf { isAllowedArtwork(it) },
                    year = entry.year?.takeIf { it in 1900..2100 },
                    kind = MusicVideoKind.fold(entry.kind),
                    album = entry.album?.let { safeText(it) }?.takeIf { it.isNotEmpty() },
                    position = entry.position.toDouble(),
                )
            }
        }
        return Described(listSigs, entrySigs)
    }

    /** Stopt bij het ontkoppelen; de lijsten op deze pc blijven staan. */
    suspend fun reset() {
        mutex.withLock {
            loaded = false
            migrated = false
            listSnapshot = HashMap()
            entrySnapshot = HashMap()
            rawList = HashMap()
            rawEntry = HashMap()
            listKeyByLocalId.clear()
            entryKeyByPair.clear()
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
        private val DEFAULT_KEYS = setOf(MusicVideoListRule.LIBRARY_KEY, MusicVideoListRule.FAVORITES_KEY)

        /** De beeldhost die een muziekvideoregel mag dragen (zelfde regel als de server). */
        private val CLIP_ARTWORK = Regex("^https://[a-z0-9][a-z0-9.-]*\\.(mzstatic|ytimg)\\.com/[A-Za-z0-9._/-]{1,300}$")

        fun isAllowedArtwork(url: String): Boolean = url.length <= 400 && CLIP_ARTWORK.matches(url)

        private fun listKeyFor(id: String): String = id

        /** Alleen leesbare tekst: geen webadres in een titel of naam (de server weigert dat). */
        private fun safeText(raw: String): String {
            val clean = raw.replace(Regex("(?i)https?://\\S+"), "").trim()
            return clean.take(200)
        }
    }
}
