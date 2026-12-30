package com.veyra.windows.data.musicvideo

import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.servers.MediaServerAccount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Wat het muziekscherm toont: de populaire lijst, je eigen clips, je lijsten, een zoekactie en de tellingen. */
data class MusicVideoState(
    val popular: List<MusicVideo> = emptyList(),
    val own: List<MusicVideo> = emptyList(),
    val lists: List<MusicVideoList> = emptyList(),
    val searchTerm: String = "",
    val results: List<MusicVideo>? = null,
    val searching: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val loadedAt: Long = 0L,
    /** Uitgekeken beurten per clip (Apple: `WatchEvent`-telling, Google TV's `MusicVideoFavorites.plays`). */
    val plays: Map<String, Int> = emptyMap(),
) {
    /** De lijsten die een muziekvideolijst zijn (Apple: `VeyraMusicVideoListRule`). */
    val musicVideoLists: List<MusicVideoList>
        get() = lists.filter { MusicVideoListRule.isMusicVideoList(it.kind, it.contentIds) }

    fun list(id: String): MusicVideoList? = lists.firstOrNull { it.id == id }
}

/** De soorten kijkfilters en sorteringen op een lijst staan in [MusicVideoSort] en [MusicVideoFilterRule]. */

@Serializable
private data class MusicVideoStorage(
    val lists: List<MusicVideoList> = emptyList(),
    val queue: List<MusicVideo> = emptyList(),
    val taste: MusicVideoTaste = MusicVideoTaste(),
    val watches: List<MusicVideoWatch> = emptyList(),
)

/**
 * De muziekvideo's op dit toestel (Apple: `VeyraMusicVideoQueue` + de laadwegen eromheen, Google TV's
 * `MusicVideoStore`).
 *
 * De clips zelf worden niet bewaard, behalve de wachtrij: een streamadres verloopt en hoort niet in de voorkeuren.
 * De lijsten (Bibliotheek, Favorieten en je eigen lijsten) staan in `musicvideos.json`, net als de wachtrij, wat de
 * slimme shuffle leerde en de uitgekeken beurten. Er is nog geen Kronix-koppeling op Windows, dus de lijsten leven op
 * deze pc; de vorm van een lijst (`kind` = `musicvideo`) is dezelfde als bij Apple en Google TV, zodat een latere
 * koppeling ze zonder ombouw kan overnemen.
 */
class MusicVideoStore(
    val path: Path = AppPaths.dataDir().resolve("musicvideos.json"),
    private val catalog: MusicVideoSource = MusicVideoCatalog.shared,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val lock = Any()
    private var storage: MusicVideoStorage = load()

    private val mutable = MutableStateFlow(
        MusicVideoState(
            lists = visibleLists(storage.lists),
            plays = MusicVideoFavorites.plays(storage.watches),
        ),
    )
    val state: StateFlow<MusicVideoState> = mutable.asStateFlow()

    private fun load(): MusicVideoStorage = runCatching {
        if (!Files.exists(path)) return@runCatching MusicVideoStorage()
        val text = Files.readString(path)
        runCatching { json.decodeFromString<MusicVideoStorage>(text) }
            .getOrElse {
                runCatching { Files.writeString(path.resolveSibling("${path.fileName}.unreadable"), text) }
                MusicVideoStorage()
            }
    }.getOrDefault(MusicVideoStorage()).let { clean(it) }

    private fun clean(raw: MusicVideoStorage): MusicVideoStorage {
        val lists = raw.lists
            .filter { it.id.isNotBlank() && it.name.isNotBlank() }
            .distinctBy { it.id }
            .map { list ->
                list.copy(entries = list.entries.distinctBy { it.contentId }.sortedBy { it.position })
            }
        val tastes = MusicVideoShuffleRule.trim(raw.taste)
        return raw.copy(
            lists = lists,
            queue = raw.queue.map { it.withoutStream() }.filter { it.title.isNotBlank() },
            taste = tastes,
            watches = raw.watches.filter { it.contentId.isNotBlank() }.sortedByDescending { it.endedAt }.take(MAX_WATCHES),
        )
    }

    private fun persist(next: MusicVideoStorage) {
        synchronized(lock) {
            runCatching {
                Files.createDirectories(path.parent)
                val temp = path.resolveSibling("${path.fileName}.tmp")
                val text = json.encodeToString(next)
                Files.writeString(temp, text)
                runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }
                    .getOrElse {
                        Files.deleteIfExists(temp)
                        Files.writeString(path, text)
                    }
            }
        }
    }

    private fun updateStorage(transform: (MusicVideoStorage) -> MusicVideoStorage): MusicVideoStorage {
        val next = synchronized(lock) {
            val changed = transform(storage)
            storage = changed
            persist(changed)
            changed
        }
        return next
    }

    private fun publish(transform: (MusicVideoState) -> MusicVideoState = { it }) {
        val next = transform(mutable.value).copy(
            lists = visibleLists(storage.lists),
            plays = MusicVideoFavorites.plays(storage.watches),
        )
        mutable.value = next
    }

    /**
     * De lijsten zoals het scherm ze toont: Bibliotheek en Favorieten staan er altijd (ook als ze nog leeg zijn), en
     * daarna je eigen lijsten in de volgorde waarin je ze maakte.
     */
    private fun visibleLists(lists: List<MusicVideoList>): List<MusicVideoList> {
        val library = lists.firstOrNull { it.id == MusicVideoListRule.LIBRARY_KEY }
            ?: MusicVideoList(MusicVideoListRule.LIBRARY_KEY, "Bibliotheek", MusicVideoListRule.KIND)
        val favorites = lists.firstOrNull { it.id == MusicVideoListRule.FAVORITES_KEY }
            ?: MusicVideoList(MusicVideoListRule.FAVORITES_KEY, "Favorieten", MusicVideoListRule.KIND)
        return listOf(library, favorites) + lists.filter {
            it.id != MusicVideoListRule.LIBRARY_KEY && it.id != MusicVideoListRule.FAVORITES_KEY
        }
    }

    // ---- Catalogus en eigen bibliotheek ----

    /**
     * Ververs de catalogus. De populaire lijst en je eigen clips komen naast elkaar; een van de twee die niet antwoordt
     * maakt de andere niet leeg. Binnen [POPULAR_TTL] gebeurt er niets, tenzij [force].
     */
    suspend fun refresh(accounts: List<MediaServerAccount>, force: Boolean = false) {
        val current = mutable.value
        if (!force && current.loadedAt > 0 && clock() - current.loadedAt < POPULAR_TTL) return
        mutable.value = current.copy(loading = true, error = null)
        val (popular, own) = coroutineScope {
            val popularTask = async {
                try {
                    catalog.top(30)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            }
            val ownTask = async {
                try {
                    MusicVideoLibrary.clips(accounts)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            }
            popularTask.await() to ownTask.await()
        }
        publish { state ->
            state.copy(
                popular = popular.ifEmpty { state.popular.ifEmpty { current.popular } },
                own = own,
                loading = false,
                error = if (popular.isEmpty() && own.isEmpty() && state.popular.isEmpty() && current.popular.isEmpty()) {
                    "De catalogus antwoordde niet."
                } else {
                    null
                },
                loadedAt = clock(),
            )
        }
    }

    /** Alleen je eigen clips, voor een snelle eerste vulling die niet op de winkel wacht. */
    suspend fun refreshOwn(accounts: List<MediaServerAccount>) {
        val own = try {
            MusicVideoLibrary.clips(accounts)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return
        }
        publish { it.copy(own = own) }
    }

    suspend fun search(term: String, accounts: List<MediaServerAccount>? = null) {
        val query = term.trim()
        mutable.value = mutable.value.copy(searchTerm = query, results = null, error = null)
        if (query.isEmpty()) return
        mutable.value = mutable.value.copy(searching = true)
        val found = try {
            catalog.search(query, 30)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            mutable.value = mutable.value.copy(searching = false, error = error.message ?: "Zoeken lukte niet.")
            return
        }
        // Een nieuwe vraag heeft de oude al ingehaald: het antwoord van een verlaten zoekactie hoort niet op het scherm.
        if (mutable.value.searchTerm != query) return
        val own = mutable.value.own.ifEmpty {
            if (accounts != null) runCatching { MusicVideoLibrary.clips(accounts) }.getOrDefault(emptyList()) else emptyList()
        }
        publish { it.copy(searching = false, results = MusicVideoSearchRule.merge(found, own, 30)) }
    }

    fun clearSearch() {
        mutable.value = mutable.value.copy(searchTerm = "", results = null, searching = false)
    }

    /** De artiest: de catalogus geeft de clips en de naam; je eigen clips van dezelfde artiest komen ernaast. */
    suspend fun artist(artistId: Int, name: String, accounts: List<MediaServerAccount>): MusicVideoArtist? {
        val fromCatalog = if (artistId > 0) {
            try {
                catalog.artist(artistId, 50)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        val own = (mutable.value.own.ifEmpty { MusicVideoLibrary.clips(accounts) })
            .filter { MusicVideoSearchRule.normalize(it.artist) == MusicVideoSearchRule.normalize(name) }
        val videos = MusicVideoSearchRule.merge(fromCatalog?.videos.orEmpty(), own, 50)
        if (fromCatalog == null && own.isEmpty()) return null
        return MusicVideoArtist(
            contentId = MusicVideoIdentity.artist(artistId),
            artistId = artistId,
            name = fromCatalog?.name?.takeIf { it.isNotBlank() } ?: name,
            genre = fromCatalog?.genre,
            artworkUrl = fromCatalog?.artworkUrl ?: own.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl,
            videos = videos,
            storeUrl = fromCatalog?.storeUrl,
        )
    }

    // ---- Lijsten ----

    /**
     * Wordt geroepen na een wijziging aan de lijsten op dit toestel (lijst maken, hernoemen,
     * verwijderen, clip erop of eraf), zodat de Kronix-sync de wijziging kan aanbieden. Een ronde
     * van Kronix ([replaceListsFromCloud]) zwijgt.
     */
    @Volatile
    var onListsChanged: (() -> Unit)? = null

    /** Vervangt alle lijsten door wat van Kronix kwam, zonder het als eigen wijziging te melden. */
    internal fun replaceListsFromCloud(lists: List<MusicVideoList>) {
        updateStorage { it.copy(lists = lists) }
        publish()
    }

    private fun notifyListsChanged() {
        onListsChanged?.invoke()
    }

    fun lists(): List<MusicVideoList> = mutable.value.lists

    fun list(id: String): MusicVideoList? = mutable.value.lists.firstOrNull { it.id == id }

    fun listSources(lists: List<MusicVideoList> = mutable.value.lists): List<MusicVideoAddRule.Source> =
        lists.map { MusicVideoAddRule.Source(it.id, it.name, it.kind, it.contentIds) }

    fun createList(name: String): MusicVideoList {
        val clean = name.trim().take(60).ifEmpty { "Nieuwe lijst" }
        val list = MusicVideoList(
            id = java.util.UUID.randomUUID().toString().lowercase(),
            name = clean,
            kind = MusicVideoListRule.KIND,
            createdAt = clock(),
        )
        updateStorage { it.copy(lists = it.lists + list) }
        publish()
        notifyListsChanged()
        return list
    }

    fun renameList(id: String, name: String) {
        if (id == MusicVideoListRule.LIBRARY_KEY || id == MusicVideoListRule.FAVORITES_KEY) return
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return
        updateStorage { storage ->
            storage.copy(lists = storage.lists.map { if (it.id == id) it.copy(name = clean) else it })
        }
        publish()
        notifyListsChanged()
    }

    fun deleteList(id: String) {
        if (id == MusicVideoListRule.LIBRARY_KEY || id == MusicVideoListRule.FAVORITES_KEY) return
        updateStorage { storage -> storage.copy(lists = storage.lists.filterNot { it.id == id }) }
        publish()
        notifyListsChanged()
    }

    /** Kan deze clip in deze lijst? Een eigen mediabestand heeft geen identiteit die een lijst kent. */
    fun canAddToList(video: MusicVideo, list: MusicVideoList): Boolean =
        MusicVideoAddRule.canAdd(video.contentId) &&
            MusicVideoListRule.canTakeClip(list.kind, list.contentIds) &&
            list.entries.none { it.contentId == video.contentId }

    fun addToList(video: MusicVideo, listId: String): Boolean {
        if (!MusicVideoAddRule.canAdd(video.contentId)) return false
        val current = mutable.value.lists.firstOrNull { it.id == listId } ?: return false
        if (!canAddToList(video, current)) return false
        val entry = MusicVideoListEntry(
            contentId = video.contentId,
            title = video.title,
            artist = video.artist,
            artworkUrl = video.artworkUrl,
            year = video.year,
            kind = video.kind,
            album = video.album,
            addedAt = clock(),
            position = (current.entries.maxOfOrNull { it.position } ?: -1) + 1,
        )
        updateStorage { storage ->
            val lists = if (storage.lists.any { it.id == current.id }) storage.lists else storage.lists + current
            storage.copy(lists = lists.map { list ->
                if (list.id != listId) list else list.copy(entries = list.entries + entry)
            })
        }
        publish()
        notifyListsChanged()
        return true
    }

    fun removeFromList(contentId: String, listId: String) {
        mutable.value.lists.firstOrNull { it.id == listId } ?: return
        updateStorage { storage ->
            storage.copy(lists = storage.lists.map { list ->
                if (list.id != listId) list else list.copy(entries = list.entries.filterNot { it.contentId == contentId })
            })
        }
        publish()
        notifyListsChanged()
    }

    /** Maakt een muziekvideolijst en zet de clip erin; een bestaande lijst met dezelfde naam wordt hergebruikt. */
    fun createAndAdd(name: String, video: MusicVideo): Boolean {
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return false
        val existing = MusicVideoAddRule.listNamed(clean, listSources())
            ?: MusicVideoAddRule.listNamed(clean, listSources(visibleLists(storage.lists)))
        val list = existing?.let { found -> mutable.value.lists.firstOrNull { it.id == found.id } } ?: createList(clean)
        return addToList(video, list.id)
    }

    fun isInLibrary(video: MusicVideo): Boolean =
        mutable.value.list(MusicVideoListRule.LIBRARY_KEY)?.entries?.any { it.contentId == video.contentId } == true

    fun isFavorite(video: MusicVideo): Boolean =
        mutable.value.list(MusicVideoListRule.FAVORITES_KEY)?.entries?.any { it.contentId == video.contentId } == true

    /** Een clip in de bibliotheek zetten of eruit halen (Apple: `toggleInLibrary`, W684). */
    fun toggleInLibrary(video: MusicVideo) {
        if (!MusicVideoAddRule.canAdd(video.contentId)) return
        if (isInLibrary(video)) {
            removeFromList(video.contentId, MusicVideoListRule.LIBRARY_KEY)
        } else {
            addToList(video, MusicVideoListRule.LIBRARY_KEY)
        }
    }

    /** Een clip in Favorieten zetten of eruit halen. */
    fun toggleFavorite(video: MusicVideo) {
        if (!MusicVideoAddRule.canAdd(video.contentId)) return
        if (isFavorite(video)) {
            removeFromList(video.contentId, MusicVideoListRule.FAVORITES_KEY)
        } else {
            addToList(video, MusicVideoListRule.FAVORITES_KEY)
        }
    }

    // ---- Wachtrij, smaak en kijkbeurten ----

    /** De wachtrij zoals hij bewaard is; leeg als er nog niets gespeeld is. */
    fun restoredQueue(): List<MusicVideo> = storage.queue.toList()

    /**
     * Wat de slimme shuffle van dit toestel heeft geleerd. Een clip die je uitspeelde weegt mee als een stem vóór, een
     * weggezapte als een stem tegen; de laatste speelbeurten bepalen hoe lang hij wacht ([MusicVideoShuffleRule]).
     */
    fun taste(): MusicVideoTaste = storage.taste

    /** De uitkomst van één clip bewaren. Wat hier staat overleeft een herstart, want anders leert de shuffle bij elke start opnieuw. */
    fun note(id: String, outcome: MusicVideoShuffleRule.Outcome) {
        val next = MusicVideoShuffleRule.learn(storage.taste, id, outcome, clock())
        if (next == storage.taste) return
        updateStorage { it.copy(taste = next) }
    }

    /** Bewaart de wachtrij, zodat hij een herstart overleeft. Zonder streamadressen: die vraagt de speler opnieuw. */
    fun saveQueue(videos: List<MusicVideo>) {
        updateStorage { it.copy(queue = videos.map { video -> video.withoutStream() }) }
    }

    /**
     * Eén kijkbeurt van een clip bewaren. Alleen als de clip is uitgespeeld; een voorbeeld van dertig seconden telt
     * nooit. De telling "bekeken" volgt dezelfde regel als Apple en Google TV: een volgende telt pas tien minuten na de
     * vorige en na minstens de helft spelen.
     */
    fun recordWatch(
        video: MusicVideo,
        startedAt: Long,
        endedAt: Long,
        positionMs: Long,
        durationMs: Long,
        completed: Boolean,
    ) {
        if (!MusicVideoIdentity.isMusicVideo(video.contentId)) return
        val watch = MusicVideoWatch(
            contentId = video.contentId,
            startedAt = startedAt,
            endedAt = endedAt,
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            completed = completed,
        )
        updateStorage { storage ->
            storage.copy(watches = (listOf(watch) + storage.watches).sortedByDescending { it.endedAt }.take(MAX_WATCHES))
        }
        publish()
    }

    /** Alleen voor een test: de smaak van dit toestel wissen, zodat de ene test de andere niet leert. */
    internal fun forgetTaste() {
        updateStorage { it.copy(taste = MusicVideoTaste()) }
    }

    companion object {
        const val POPULAR_TTL = 30 * 60_000L
        const val MAX_WATCHES = 1000
    }
}
