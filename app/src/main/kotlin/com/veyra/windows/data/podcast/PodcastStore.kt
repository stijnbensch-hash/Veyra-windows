package com.veyra.windows.data.podcast

import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.credential.SecretKeys
import com.veyra.windows.data.credential.SecretVault
import com.veyra.windows.data.credential.SecretVaults
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PodcastLibrary(
    val podcasts: List<Podcast> = emptyList(),
    val progress: Map<String, PodcastProgress> = emptyMap(),
    /** Wat je zelf achter elkaar zette. */
    val queue: List<PodcastQueueEntry> = emptyList(),
    val autoplay: Boolean = true,
    /** Nieuwe afleveringen, na [PodcastStore.refreshNew]. */
    val fresh: List<PodcastQueueEntry> = emptyList(),
    val refreshingNew: Boolean = false,
    /** "Tot hier beluisterd", per podcast. */
    val marks: Map<String, PodcastHeardMark> = emptyMap(),
    /** Gekozen volgorde per podcast; ontbreekt = nieuwste eerst. */
    val orders: Map<String, PodcastOrder> = emptyMap(),
    /** Aanbieders die je volgt. */
    val providers: List<String> = emptyList(),
    /** Afspeelsnelheid van de podcastspeler (Apple en Google TV bewaren die ook). */
    val speed: Float = 1.0f,
    /** Abonnementen die je hier opzegde (feedadres → tijdstip), voor de Kronix-sync. */
    val removedFeeds: Map<String, Long> = emptyMap(),
) {
    fun follows(provider: String) = providers.any { it.equals(provider, ignoreCase = true) }
    fun order(feedId: String) = orders[feedId] ?: PodcastOrder.Newest
    val continueListening: List<PodcastProgress>
        get() = PodcastRules.continueListening(progress.values, podcasts.map { it.id }.toSet())
            .filter { !isHeard(it.episode, it.feedId) }
    fun isHeard(episode: PodcastEpisode, feedId: String) =
        PodcastRules.isHeard(episode.published, progress(feedId, episode.id), marks[feedId])

    /** De podcasts in de volgorde van Mijn podcasts; [episodes] zijn de al opgehaalde afleveringen per podcast. */
    fun ordered(episodes: Map<String, List<PodcastEpisode>>, now: Long = System.currentTimeMillis()): List<Podcast> {
        val ids = podcasts.map { it.id }
        val last = progress.values.filter {
            it.feedId in ids && (it.completed || it.position >= PodcastRules.STARTED_AFTER)
        }.maxByOrNull { it.updatedAt }?.feedId
        val latest = episodes.mapNotNull { (id, list) ->
            list.mapNotNull { it.published }.maxOrNull()?.let { id to it }
        }.toMap()
        val share = episodes.filterValues { it.isNotEmpty() }.mapValues { (id, list) ->
            list.count { isHeard(it, id) }.toDouble() / list.size
        }
        return PodcastRules.libraryOrder(ids, last, latest, share, now).mapNotNull { podcast(it) }
    }

    fun podcast(id: String) = podcasts.firstOrNull { it.id == id }
    fun progress(feedId: String, episodeId: String) = progress[PodcastProgress.key(feedId, episodeId)]
}

class PodcastException(message: String) : Exception(message)

@Serializable
private data class PodcastStorage(
    val podcasts: List<Podcast> = emptyList(),
    val progress: List<PodcastProgress> = emptyList(),
    val queue: List<PodcastQueueEntry> = emptyList(),
    val autoplay: Boolean = true,
    val marks: Map<String, PodcastHeardMark> = emptyMap(),
    val orders: Map<String, PodcastOrder> = emptyMap(),
    val providers: List<String> = emptyList(),
    val speed: Float = 1.0f,
    val removedFeeds: Map<String, Long> = emptyMap(),
)

/**
 * Abonnementen en voortgang op dit toestel (Apple: `VeyraPodcastStore`, Google TV: `PodcastStore`),
 * bewaard in `podcasts.json` naast de andere gegevens van Veyra. De sleutel en het geheim van
 * Podcast Index staan in de Windows Credential Manager ([SecretVault]), nooit in dit bestand.
 * Feedadressen worden nooit gelogd: een persoonlijke feed kan een sleutel in het adres hebben.
 */
class PodcastStore(
    val path: Path = AppPaths.dataDir().resolve("podcasts.json"),
    private val cacheDir: Path = AppPaths.dataDir().resolve("podcasts-cache"),
    private val vault: SecretVault = SecretVaults.platform(AppPaths.dataDir()),
    private val client: OkHttpClient = defaultClient(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val lock = Any()

    private val mutable = MutableStateFlow(PodcastLibrary())
    val state: StateFlow<PodcastLibrary> = mutable.asStateFlow()

    private val feeds = ConcurrentHashMap<String, Pair<PodcastFeed, Long>>()
    private var freshAt = 0L

    /** Wordt geroepen voordat "Voortgang wissen" de voortgang van een spelende aflevering wist. */
    @Volatile
    var onResetProgress: ((feedId: String, episodeId: String) -> Unit)? = null

    init {
        mutable.value = load()
    }

    private fun load(): PodcastLibrary {
        val stored = runCatching {
            if (!Files.exists(path)) PodcastStorage()
            else json.decodeFromString<PodcastStorage>(Files.readString(path))
        }.getOrDefault(PodcastStorage())
        return PodcastLibrary(
            podcasts = sorted(stored.podcasts),
            progress = stored.progress.associateBy { it.key },
            queue = stored.queue,
            autoplay = stored.autoplay,
            marks = stored.marks,
            orders = stored.orders,
            providers = stored.providers,
            speed = stored.speed.takeIf { it in PODCAST_SPEEDS } ?: 1.0f,
            removedFeeds = stored.removedFeeds,
        )
    }

    private fun persist(library: PodcastLibrary) {
        synchronized(lock) {
            runCatching {
                Files.createDirectories(path.parent)
                val storage = PodcastStorage(
                    podcasts = library.podcasts,
                    progress = library.progress.values.sortedByDescending { it.updatedAt },
                    queue = library.queue,
                    autoplay = library.autoplay,
                    marks = library.marks,
                    orders = library.orders,
                    providers = library.providers,
                    speed = library.speed,
                    removedFeeds = library.removedFeeds,
                )
                val temp = path.resolveSibling("${path.fileName}.tmp")
                val text = json.encodeToString(storage)
                Files.writeString(temp, text)
                runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }
                    .getOrElse {
                        Files.deleteIfExists(temp)
                        Files.writeString(path, text)
                    }
            }
        }
    }

    /**
     * Wordt geroepen na een wijziging op dit toestel (abonneren, opzeggen, afspeelstand), zodat de
     * Kronix-sync de wijziging kan aanbieden. Een ronde van Kronix gebruikt `notify = false`.
     */
    @Volatile
    var onLocalChange: (() -> Unit)? = null

    private fun update(notify: Boolean = true, transform: (PodcastLibrary) -> PodcastLibrary) {
        synchronized(lock) {
            val next = transform(mutable.value)
            mutable.value = next
            persist(next)
        }
        if (notify) onLocalChange?.invoke()
    }

    // ---- Sleutel van Podcast Index ----

    fun podcastIndexKey(): String = runCatching { vault.get(SecretKeys.PODCAST_INDEX_KEY) }.getOrNull().orEmpty()

    fun podcastIndexSecret(): String = runCatching { vault.get(SecretKeys.PODCAST_INDEX_SECRET) }.getOrNull().orEmpty()

    val indexConfigured: Boolean get() = podcastIndexKey().isNotBlank() && podcastIndexSecret().isNotBlank()

    fun savePodcastIndex(key: String, secret: String) {
        runCatching {
            val cleanKey = key.trim()
            val cleanSecret = secret.trim()
            if (cleanKey.isEmpty()) vault.delete(SecretKeys.PODCAST_INDEX_KEY) else vault.put(SecretKeys.PODCAST_INDEX_KEY, cleanKey)
            if (cleanSecret.isEmpty()) vault.delete(SecretKeys.PODCAST_INDEX_SECRET) else vault.put(SecretKeys.PODCAST_INDEX_SECRET, cleanSecret)
        }
    }

    // ---- Abonnementen ----

    suspend fun subscribe(input: String): Podcast {
        val url = PodcastRules.feedUrl(input) ?: throw PodcastException("Dat is geen geldig webadres.")
        if (mutable.value.podcast(url) != null) throw PodcastException("Je bent al op deze podcast geabonneerd.")
        val feed = download(url)
        feeds[url] = feed to clock()
        val subscribed = feed.podcast.copy(addedAt = clock())
        update { library ->
            if (library.podcast(url) != null) library
            else library.copy(
                podcasts = sorted(library.podcasts + subscribed),
                removedFeeds = library.removedFeeds - url,
            )
        }
        freshAt = 0L
        return subscribed
    }

    fun unsubscribe(podcast: Podcast) {
        unsubscribe(podcast, fromCloud = false)
    }

    /**
     * Opzeggen. Van Kronix (`fromCloud = true`) telt niet als eigen opzegging: er hoeft geen wissing
     * terug. Een eigen opzegging onthoudt het tijdstip, zodat een apparaat dat de podcast nog had
     * hem niet opnieuw aanbiedt en de opzegging bij Kronix terechtkomt.
     */
    fun unsubscribe(podcast: Podcast, fromCloud: Boolean) {
        val at = clock()
        update(notify = !fromCloud) { library ->
            library.copy(
                podcasts = library.podcasts.filter { it.id != podcast.id },
                progress = library.progress.filterValues { it.feedId != podcast.id },
                queue = library.queue.filter { it.feedId != podcast.id },
                marks = library.marks - podcast.id,
                orders = library.orders - podcast.id,
                fresh = library.fresh.filter { it.feedId != podcast.id },
                removedFeeds = if (fromCloud) library.removedFeeds else library.removedFeeds + (podcast.id to at),
            )
        }
        feeds.remove(podcast.id)
        runCatching { Files.deleteIfExists(cacheFile(podcast.id)) }
    }

    /**
     * Een abonnement dat een ander toestel toevoegde (Kronix `podcastfeed`). De feed wordt hier
     * opgehaald; lukt dat niet, dan blijft het bij deze ronde en probeert de volgende het opnieuw.
     */
    suspend fun addFromCloud(url: String, addedAt: Long): Boolean {
        val canonical = PodcastRules.feedUrl(url) ?: return false
        if (mutable.value.podcast(canonical) != null) return true
        return try {
            val feed = download(canonical)
            feeds[canonical] = feed to clock()
            update(notify = false) { library ->
                if (library.podcast(canonical) != null) library
                else library.copy(
                    podcasts = sorted(library.podcasts + feed.podcast.copy(addedAt = addedAt)),
                    removedFeeds = library.removedFeeds - canonical,
                )
            }
            freshAt = 0L
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    /** De opzeggingen op dit toestel (feedadres → tijdstip), voor de Kronix-sync. */
    fun removedFeeds(): Map<String, Long> = mutable.value.removedFeeds

    /** Onthoudt wanneer een abonnement van vóór het `addedAt`-veld begon (Kronix-sync). */
    fun stampAddedAt(feedId: String, at: Long) {
        update(notify = false) { library ->
            if (library.podcasts.none { it.id == feedId && it.addedAt == 0L }) return@update library
            library.copy(podcasts = sorted(library.podcasts.map { if (it.id == feedId && it.addedAt == 0L) it.copy(addedAt = at) else it }))
        }
    }

    // ---- Wachtrij ----

    fun isQueued(feedId: String, episodeId: String) =
        mutable.value.queue.any { it.feedId == feedId && it.episode.id == episodeId }

    fun enqueue(episode: PodcastEpisode, feedId: String) {
        if (isQueued(feedId, episode.id) || mutable.value.queue.size >= PodcastRules.QUEUE_LIMIT) return
        update { library ->
            library.copy(queue = library.queue + PodcastQueueEntry(feedId, episode.copy(summary = null)))
        }
    }

    fun dequeue(feedId: String, episodeId: String) {
        if (!isQueued(feedId, episodeId)) return
        update { library ->
            library.copy(queue = library.queue.filterNot { it.feedId == feedId && it.episode.id == episodeId })
        }
    }

    /** De eerste uit de wachtrij die je nog hebt; ze gaat er meteen uit. */
    fun takeNextQueued(): Pair<Podcast, PodcastEpisode>? {
        while (true) {
            val entry = mutable.value.queue.firstOrNull() ?: return null
            dequeue(entry.feedId, entry.episode.id)
            mutable.value.podcast(entry.feedId)?.let { return it to entry.episode }
        }
    }

    /** Een aanbieder volgen of niet meer volgen; hoogstens tien. */
    fun toggleProvider(raw: String) {
        val name = raw.trim().take(60)
        if (name.isEmpty()) return
        update { library ->
            val list = library.providers
            val next = when {
                library.follows(name) -> list.filterNot { it.equals(name, ignoreCase = true) }
                list.size < PROVIDER_LIMIT -> list + name
                else -> list
            }
            library.copy(providers = next)
        }
    }

    fun setOrder(order: PodcastOrder, feedId: String) {
        update { it.copy(orders = it.orders + (feedId to order)) }
    }

    fun setAutoplay(on: Boolean) {
        update { it.copy(autoplay = on) }
    }

    fun setSpeed(value: Float) {
        val allowed = PODCAST_SPEEDS.firstOrNull { kotlin.math.abs(it - value) < 0.001f } ?: return
        update { it.copy(speed = allowed) }
    }

    /**
     * Wat "Verder spelen" start, voor één podcast of voor alles: de laatst beluisterde als die niet af is,
     * anders de wachtrij, anders de eerstvolgende die je nog niet hoorde.
     */
    suspend fun quickPlay(feedId: String? = null): Pair<Podcast, PodcastEpisode>? {
        val library = mutable.value
        val last = library.progress.values.filter {
            (feedId == null || it.feedId == feedId) && library.podcast(it.feedId) != null &&
                (it.completed || it.position >= PodcastRules.STARTED_AFTER)
        }.maxByOrNull { it.updatedAt }
        if (last != null && !library.isHeard(last.episode, last.feedId)) {
            library.podcast(last.feedId)?.let { return it to last.episode }
        }
        val candidates = ArrayList<String>()
        (feedId ?: last?.feedId)?.let { candidates.add(it) }
        if (feedId == null) {
            takeNextQueued()?.let { return it }
            mutable.value.continueListening.firstOrNull()?.let { going ->
                mutable.value.podcast(going.feedId)?.let { return it to going.episode }
            }
            mutable.value.podcasts.map { it.id }.filter { it !in candidates }.forEach { candidates.add(it) }
        }
        for (id in candidates) {
            val podcast = mutable.value.podcast(id) ?: continue
            val list = try {
                episodes(podcast)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            }
            val next = PodcastRules.nextToPlay(
                after = if (last?.feedId == id) last.episode.id else null,
                episodes = list,
                order = mutable.value.order(id),
            ) { mutable.value.isHeard(it, id) }
            if (next != null) return podcast to next
        }
        return null
    }

    /** Deze aflevering en alles wat ervoor verscheen als beluisterd zetten. */
    fun markHeard(episode: PodcastEpisode, feedId: String) {
        val published = episode.published ?: return setCompleted(true, episode, feedId)
        val now = clock()
        update { library ->
            val through = maxOf(library.marks[feedId]?.through ?: published, published)
            val marked = library.copy(
                marks = library.marks + (feedId to PodcastHeardMark(through, now)),
                queue = library.queue.filterNot {
                    it.feedId == feedId && (it.episode.published ?: Long.MAX_VALUE) <= published
                },
            )
            marked.copy(fresh = marked.fresh.filter { !marked.isHeard(it.episode, it.feedId) })
        }
    }

    // ---- Nieuw ----

    /**
     * Eerst meteen uit de bewaarde feeds, daarna ophalen, meerdere tegelijk; elke binnengekomen feed
     * werkt de rij bij. Zo wacht de rij niet op de traagste uitgever (Apple: `refreshNew`).
     */
    suspend fun refreshNew(force: Boolean = false) {
        if (mutable.value.refreshingNew) return
        if (!force && clock() - freshAt < FRESH_FOR) {
            update { library -> library.copy(fresh = library.fresh.filter { !library.isHeard(it.episode, it.feedId) }) }
            return
        }
        update { it.copy(refreshingNew = true) }
        try {
            val subscribed = mutable.value.podcasts
            val lists = ConcurrentHashMap<String, List<PodcastEpisode>>()
            for (podcast in subscribed) {
                val known = feeds[podcast.id]?.first?.episodes ?: storedEpisodes(podcast)
                if (known != null) lists[podcast.id] = known
            }
            if (lists.isNotEmpty()) showFresh(lists)
            coroutineScope {
                val gate = Semaphore(PARALLEL_FEEDS)
                subscribed.forEach { podcast ->
                    launch(Dispatchers.IO) {
                        gate.withPermit {
                            val list = try {
                                episodes(podcast, force)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                            if (list != null && list != lists[podcast.id]) {
                                lists[podcast.id] = list
                                showFresh(lists)
                            }
                        }
                    }
                }
            }
            freshAt = clock()
            showFresh(lists)
        } finally {
            update { it.copy(refreshingNew = false) }
        }
    }

    private fun showFresh(lists: Map<String, List<PodcastEpisode>>) {
        val now = clock()
        val snapshot = HashMap(lists)
        update { library ->
            val entries = library.podcasts.flatMap { podcast ->
                snapshot[podcast.id].orEmpty().take(30).map { PodcastQueueEntry(podcast.id, it.copy(summary = null)) }
            }
            library.copy(fresh = PodcastRules.fresh(entries, now) { library.isHeard(it.episode, it.feedId) })
        }
    }

    /** De bewaarde stand van een feed, zonder het netwerk. */
    private fun storedEpisodes(podcast: Podcast): List<PodcastEpisode>? {
        val file = cacheFile(podcast.id)
        return runCatching {
            if (!Files.exists(file)) null else PodcastFeedParser.parse(Files.readAllBytes(file), podcast.feedUrl)?.episodes
        }.getOrNull()
    }

    /** De afleveringen van een podcast; lukt ophalen niet, dan de laatst bewaarde stand. */
    suspend fun episodes(podcast: Podcast, force: Boolean = false): List<PodcastEpisode> {
        val cached = feeds[podcast.id]
        if (!force && cached != null && clock() - cached.second < FRESH_FOR) return cached.first.episodes
        return try {
            val feed = download(podcast.feedUrl)
            feeds[podcast.id] = feed to clock()
            updatePodcast(feed.podcast)
            feed.episodes
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            cached?.first?.episodes ?: storedEpisodes(podcast) ?: throw e
        }
    }

    fun knownEpisodes(feedId: String): List<PodcastEpisode> {
        feeds[feedId]?.first?.episodes?.let { return it }
        val podcast = mutable.value.podcast(feedId) ?: return emptyList()
        return storedEpisodes(podcast).orEmpty()
    }

    private suspend fun download(url: String): PodcastFeed = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/rss+xml, application/xml, text/xml;q=0.9, */*;q=0.5")
            .build()
        val bytes = try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw PodcastException("De feed is niet bereikbaar.")
                val total = response.body?.contentLength() ?: -1L
                if (total > MAX_FEED_BYTES) throw PodcastException("Deze feed is te groot om te openen.")
                val data = response.body?.bytes() ?: ByteArray(0)
                if (data.size > MAX_FEED_BYTES) throw PodcastException("Deze feed is te groot om te openen.")
                data
            }
        } catch (e: PodcastException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            throw PodcastException("De feed is niet bereikbaar.")
        }
        val feed = PodcastFeedParser.parse(bytes, url)
            ?: throw PodcastException("Op dit adres staat geen podcastfeed met afleveringen.")
        runCatching {
            val file = cacheFile(url)
            Files.createDirectories(cacheDir)
            Files.write(file, bytes)
        }
        feed
    }

    private fun updatePodcast(fresh: Podcast) {
        update(notify = false) { library ->
            val old = library.podcast(fresh.id) ?: return@update library
            val merged = if (fresh.addedAt == 0L) fresh.copy(addedAt = old.addedAt) else fresh
            if (old == merged) return@update library
            library.copy(podcasts = sorted(library.podcasts.map { if (it.id == merged.id) merged else it }))
        }
    }

    private fun cacheFile(id: String): Path {
        val name = MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).take(16)
            .joinToString("") { "%02x".format(it) }
        return cacheDir.resolve("$name.xml")
    }

    // ---- Voortgang ----

    fun record(episode: PodcastEpisode, feedId: String, position: Long, duration: Long) {
        if (position < 0 || duration <= 0) return
        put(
            PodcastProgress(
                feedId = feedId,
                episode = episode,
                position = position,
                duration = duration,
                completed = PodcastRules.isCompleted(position, duration),
                updatedAt = clock(),
            ),
        )
    }

    /** Terug naar het begin: niet begonnen en niet beluisterd. */
    fun resetProgress(episode: PodcastEpisode, feedId: String) {
        onResetProgress?.invoke(feedId, episode.id)
        setCompleted(false, episode, feedId)
    }

    fun setCompleted(completed: Boolean, episode: PodcastEpisode, feedId: String) {
        val duration = mutable.value.progress(feedId, episode.id)?.duration ?: episode.duration ?: 0
        put(
            PodcastProgress(
                feedId = feedId,
                episode = episode,
                position = if (completed) duration else 0,
                duration = duration,
                completed = completed,
                updatedAt = clock(),
            ),
        )
    }

    /** Voortgang van elders (later Kronix): alleen als hij nieuwer is dan wat hier staat. */
    fun merge(entry: PodcastProgress) {
        val local = mutable.value.progress[entry.key]
        if (local == null || local.updatedAt < entry.updatedAt) keep(entry)
    }

    private fun put(entry: PodcastProgress) = keep(entry)

    private fun keep(full: PodcastProgress) {
        update { library ->
            val entry = full.copy(episode = full.episode.copy(summary = null))
            var progress = library.progress + (entry.key to entry)
            if (progress.size > PodcastRules.PROGRESS_LIMIT) {
                progress = PodcastRules.trimmed(progress.values).associateBy { it.key }
            }
            library.copy(progress = progress)
        }
    }

    private fun sorted(list: List<Podcast>) = list.sortedBy { it.title.lowercase() }

    companion object {
        val PODCAST_SPEEDS = listOf(0.8f, 1.0f, 1.2f, 1.5f, 1.8f, 2.0f)
        const val PROVIDER_LIMIT = 10
        private const val MAX_FEED_BYTES = 25_000_000L
        private const val FRESH_FOR = 30 * 60_000L
        private const val PARALLEL_FEEDS = 6

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .build()
    }
}
