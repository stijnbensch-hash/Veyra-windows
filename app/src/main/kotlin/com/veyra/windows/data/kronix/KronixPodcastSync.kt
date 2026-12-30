package com.veyra.windows.data.kronix

import com.veyra.windows.data.podcast.Podcast
import com.veyra.windows.data.podcast.PodcastProgress
import com.veyra.windows.data.podcast.PodcastStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.net.URI
import java.security.MessageDigest
import java.util.Locale

/**
 * Podcasts in twee richtingen met Kronix (Apple: `KronixPodcastSync`).
 *
 * - **Voortgang** gaat als `podcast`-rij naar Kronix: de sleutel bestaat uit twee afdrukken
 *   (feedadres en aflevering), de waarde uit alleen titel, shownaam, positie, duur en "uit".
 *   Afspeeladressen en omschrijvingen gaan nooit mee.
 * - **Abonnementen** gaan als `podcastfeed`-rij mee met het openbare feedadres, zodat een
 *   abonnement op je ene toestel op je andere verschijnt en een opzegging de andere bereikt.
 *   Een persoonlijke feed (adres met sleutel of wachtwoord) blijft op dit toestel.
 *
 * Wijzigingen van dit toestel gaan door de kleine wachtrij ([KronixOutbox]) van de controller;
 * een ronde leest wat Kronix heeft en wat hier nieuwer is gaat alsnog mee.
 */
class KronixPodcastSync(
    private val api: KronixApi,
    private val store: PodcastStore,
    private val outbox: KronixOutbox,
    private val clock: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope,
    private val active: () -> Boolean = { true },
    private val onQueued: () -> Unit = {},
) {
    private data class ProgressSig(
        val title: String,
        val show: String,
        val position: Long,
        val duration: Long,
        val completed: Boolean,
    )

    private data class FeedRemote(val url: String?, val updatedAt: Long)

    private val mutex = Mutex()

    /** De stand die dit toestel het laatst als gewijzigd aanbood (voortgangsregel → inhoud). */
    private val progressSnapshot = HashMap<String, ProgressSig>()

    /** De abonnementen die dit toestel het laatst kende (feedadres → tijdstip van abonneren). */
    private var subscriptionsSnapshot: Map<String, Long> = emptyMap()

    /** Per voortgangsregel wanneer hij het laatst verstuurd werd, voor het afremmen tijdens het luisteren. */
    private val lastQueuedAt = HashMap<String, Long>()

    @Volatile
    private var applying = false

    @Volatile
    private var loaded = false

    // ---- Ronde ----

    /** Uit de ronde van de controller: abonnementen gelijkzetten, voortgang halen en hier nieuwere aanbieden. */
    suspend fun cycle() {
        mutex.withLock {
            val remote = pullProgress()
            refreshSubscriptions()
            uploadNewerProgress(remote)
        }
    }

    /** Live: opnieuw lezen na een wijziging op een ander toestel. */
    suspend fun refresh() {
        mutex.withLock {
            val remote = pullProgress()
            refreshSubscriptions()
            uploadNewerProgress(remote)
        }
    }

    /** Stopt bij het ontkoppelen; wat hier staat blijft staan en wordt bij een nieuwe koppeling opnieuw aangeboden. */
    suspend fun reset() {
        mutex.withLock {
            loaded = false
            progressSnapshot.clear()
            subscriptionsSnapshot = emptyMap()
            lastQueuedAt.clear()
        }
    }

    // ---- Voortgang ----

    private data class RemoteProgress(val updatedAt: Long, val position: Double, val duration: Double, val completed: Boolean)

    private suspend fun pullProgress(): Map<String, RemoteProgress> {
        val rows = api.libraryRows("podcast")
        val remote = HashMap<String, RemoteProgress>()
        for (row in rows) {
            val id = row.contentID.ifEmpty { row.key }
            if (!id.startsWith("podcast:")) continue
            val value = runCatching { JSONObject(row.valueJSON) }.getOrNull() ?: continue
            val position = value.optDouble("positionSeconds", Double.NaN)
            val duration = value.optDouble("durationSeconds", Double.NaN)
            if (position.isNaN() || duration.isNaN()) continue
            remote[id] = RemoteProgress(row.updatedAt, position, duration, value.optBoolean("completed", false))
        }

        // Per podcast waar Kronix iets nieuwers van heeft: de afleveringen ophalen en de juiste terugvinden.
        for (podcast in store.state.value.podcasts) {
            val prefix = "podcast:" + digest(podcast.id) + ":"
            val wanted = remote.filterKeys { it.startsWith(prefix) }
            if (wanted.isEmpty()) continue
            val known = HashMap<String, PodcastProgress>()
            for (entry in store.state.value.progress.values) {
                if (entry.feedId == podcast.id) known["podcast:${digest(podcast.id)}:${digest(entry.episode.id)}"] = entry
            }
            val newer = wanted.filter { (key, row) ->
                val local = known[key]
                local == null || row.updatedAt - local.updatedAt > 1_000L
            }
            if (newer.isEmpty()) continue
            val episodes = runCatching { store.episodes(podcast) }.getOrNull() ?: continue
            applying = true
            try {
                for (episode in episodes) {
                    val key = "podcast:${digest(podcast.id)}:${digest(episode.id)}"
                    val row = newer[key] ?: continue
                    store.merge(
                        PodcastProgress(
                            feedId = podcast.id,
                            episode = episode,
                            position = row.position.toLong().coerceAtLeast(0L),
                            duration = row.duration.toLong().coerceAtLeast(0L),
                            completed = row.completed,
                            updatedAt = row.updatedAt,
                        ),
                    )
                }
            } finally {
                applying = false
            }
        }
        loaded = true
        // Wat na het samenvoegen lokaal staat is de stand die nu niet opnieuw aangeboden hoeft te worden.
        progressSnapshot.putAll(describeProgress().mapValues { it.value.second })
        return remote
    }

    /** Wat hier nieuwer is dan bij Kronix (bijvoorbeeld van voor het koppelen) gaat alsnog mee. */
    private fun uploadNewerProgress(remote: Map<String, RemoteProgress>) {
        val waiting = outbox.pendingLibrary().filter { it.kind == "podcast" }.mapTo(HashSet()) { it.itemKey ?: it.contentID }
        val described = describeProgress()
        val now = clock()
        val changes = ArrayList<KronixLibraryChange>()
        for ((key, pair) in described) {
            if (key in waiting) continue
            val (entry, sig) = pair
            val row = remote[key]
            val newer = row == null || entry.updatedAt - row.updatedAt > 1_000L
            if (!newer) continue
            changes += progressChange(key, sig, entry.updatedAt)
            lastQueuedAt[key] = now
        }
        if (changes.isNotEmpty()) {
            outbox.addLibrary(changes)
            onQueued()
        }
    }

    /** Een wijziging op dit toestel: abonnementen en voortgang die nog niet bij Kronix staan. */
    fun onLocalChanged() {
        if (applying || !active()) return
        if (!loaded) return
        scope.launch {
            mutex.withLock {
                if (applying || !active() || !loaded) return@withLock
                queueLocalProgress()
                queueLocalSubscriptions()
            }
        }
    }

    private fun queueLocalProgress() {
        if (!loaded) return
        val waiting = outbox.pendingLibrary().filter { it.kind == "podcast" }.mapTo(HashSet()) { it.itemKey ?: it.contentID }
        val described = describeProgress()
        val now = clock()
        val changes = ArrayList<KronixLibraryChange>()
        for ((key, pair) in described) {
            if (key in waiting) continue
            val (entry, sig) = pair
            val previous = progressSnapshot[key]
            if (previous == sig) continue
            val immediate = previous == null || previous.completed != sig.completed || sig.position < previous.position
            val last = lastQueuedAt[key]
            if (!immediate && last != null && now - last < PROGRESS_INTERVAL_MS) continue
            changes += progressChange(key, sig, entry.updatedAt)
            progressSnapshot[key] = sig
            lastQueuedAt[key] = now
        }
        if (changes.isEmpty()) return
        outbox.addLibrary(changes)
        onQueued()
    }

    private fun progressChange(key: String, sig: ProgressSig, updatedAt: Long): KronixLibraryChange {
        val value = JSONObject()
            .put("title", sig.title)
            .put("show", sig.show)
            .put("positionSeconds", sig.position.toDouble())
            .put("durationSeconds", sig.duration.toDouble())
            .put("completed", sig.completed)
        return KronixLibraryChange(
            kind = "podcast",
            contentID = key,
            title = sig.title,
            score = null,
            updatedAt = updatedAt,
            deleted = false,
            itemKey = key,
            valueJSON = value.toString(),
        )
    }

    /** De voortgang die naar Kronix kan, met de sleutel die Kronix gebruikt en de samengevatte inhoud. */
    private fun describeProgress(): Map<String, Pair<PodcastProgress, ProgressSig>> {
        val library = store.state.value
        val result = HashMap<String, Pair<PodcastProgress, ProgressSig>>()
        for (entry in library.progress.values) {
            val podcast = library.podcast(entry.feedId) ?: continue
            val key = "podcast:${digest(entry.feedId)}:${digest(entry.episode.id)}"
            val sig = ProgressSig(
                title = readable(entry.episode.title),
                show = readable(podcast.title),
                position = entry.position.coerceIn(0L, WEEK_SECONDS),
                duration = entry.duration.coerceIn(0L, WEEK_SECONDS),
                completed = entry.completed,
            )
            result[key] = entry to sig
        }
        return result
    }

    // ---- Abonnementen ----

    /** Leest de abonnementen van Kronix, voegt nieuwe toe, verwijdert elders opgezegde, en biedt hier toegevoegde aan. */
    private suspend fun refreshSubscriptions() {
        val rows = runCatching { api.libraryRowsIncludingDeleted("podcastfeed") }.getOrNull() ?: return
        val remote = HashMap<String, FeedRemote>()
        for (row in rows) {
            val key = row.contentID.ifEmpty { row.key }
            if (!key.startsWith("podcastfeed:")) continue
            val url = if (row.deleted) null else runCatching { JSONObject(row.valueJSON) }.getOrNull()?.optString("url", "")?.ifEmpty { null }
            remote[key] = FeedRemote(url, row.updatedAt)
        }
        val library = store.state.value
        val local = HashMap<String, Long>()
        for (podcast in library.podcasts) local[podcast.id] = addedAtOf(podcast)
        val removed = store.removedFeeds()
        val now = clock()
        val upload = ArrayList<String>()
        val removeLocal = ArrayList<String>()
        val addLocal = HashMap<URI, Long>()
        val deleteRemote = HashMap<String, Long>()

        for ((id, added) in local) {
            if (!isPublicFeed(id)) continue
            val key = feedKey(id)
            val row = remote[key]
            if (row == null) {
                upload += id
            } else if (row.url == null) {
                // Opgezegd op een ander toestel, tenzij je hier daarna opnieuw abonneerde.
                if (row.updatedAt > added) removeLocal += id else upload += id
            }
        }
        for (row in remote.values) {
            val url = row.url ?: continue
            if (!isPublicFeed(url) || local.containsKey(url)) continue
            val gone = removed[url]
            if (gone != null && gone >= row.updatedAt) deleteRemote[url] = gone else addLocal[URI(url)] = row.updatedAt
        }

        applying = true
        try {
            for (id in removeLocal) {
                library.podcast(id)?.let { store.unsubscribe(it, fromCloud = true) }
            }
        } finally {
            applying = false
        }
        for ((uri, date) in addLocal.entries.sortedBy { it.value }) {
            if (!active()) break
            runCatching { store.addFromCloud(uri.toString(), date) }
        }

        val changes = ArrayList<KronixLibraryChange>()
        for (id in upload.sorted()) {
            val podcast = store.state.value.podcast(id) ?: continue
            val title = readable(podcast.title)
            val stamp = local[id] ?: addedAtOf(podcast)
            val value = JSONObject().put("url", id).put("title", title)
            changes += KronixLibraryChange(
                kind = "podcastfeed",
                contentID = feedKey(id),
                title = title,
                score = null,
                updatedAt = stamp,
                deleted = false,
                itemKey = feedKey(id),
                valueJSON = value.toString(),
            )
        }
        for ((url, date) in deleteRemote) {
            changes += KronixLibraryChange(
                kind = "podcastfeed",
                contentID = feedKey(url),
                title = "",
                score = null,
                updatedAt = date,
                deleted = true,
                itemKey = feedKey(url),
            )
        }
        if (changes.isNotEmpty()) {
            outbox.addLibrary(changes)
            onQueued()
        }
        subscriptionsSnapshot = store.state.value.podcasts.associate { it.id to addedAtOf(it) }
        // Houd de tijdstippen van oude abonnementen (zonder addedAt) vast, zodat een latere ronde ze kan aanbieden.
        persistAddedAt(local, now)
    }

    /** Een lokaal abonnement of een lokale opzegging die nog niet bij Kronix staat. */
    private fun queueLocalSubscriptions() {
        val current = store.state.value.podcasts.associate { it.id to addedAtOf(it) }
        val previous = subscriptionsSnapshot
        val removed = store.removedFeeds()
        val changes = ArrayList<KronixLibraryChange>()
        for ((url, added) in current) {
            if (!isPublicFeed(url)) continue
            if (previous[url] != null && previous[url] == added) continue
            val podcast = store.state.value.podcast(url) ?: continue
            val title = readable(podcast.title)
            val value = JSONObject().put("url", url).put("title", title)
            changes += KronixLibraryChange(
                kind = "podcastfeed",
                contentID = feedKey(url),
                title = title,
                score = null,
                updatedAt = added,
                deleted = false,
                itemKey = feedKey(url),
                valueJSON = value.toString(),
            )
        }
        for (url in previous.keys) {
            if (current.containsKey(url)) continue
            val at = removed[url] ?: continue
            changes += KronixLibraryChange(
                kind = "podcastfeed",
                contentID = feedKey(url),
                title = "",
                score = null,
                updatedAt = at,
                deleted = true,
                itemKey = feedKey(url),
            )
        }
        subscriptionsSnapshot = current
        if (changes.isEmpty()) return
        outbox.addLibrary(changes)
        onQueued()
    }

    private fun addedAtOf(podcast: Podcast): Long {
        if (podcast.addedAt > 0L) return podcast.addedAt
        // Een abonnement van vóór dit veld: één vast tijdstip, nu, en dat onthouden we hieronder.
        val known = subscriptionsSnapshot[podcast.id]
        return known?.takeIf { it > 0L } ?: clock()
    }

    private var addedAtPersisted = false

    /**
     * Abonnementen van vóór het `addedAt`-veld krijgen hun tijdstip in het bestand, anders zou elke
     * ronde ze als "nieuw" aanbieden en zou een eerdere opzegging erdoor overschreven worden.
     */
    private fun persistAddedAt(local: Map<String, Long>, now: Long) {
        if (addedAtPersisted) return
        addedAtPersisted = true
        for (podcast in store.state.value.podcasts) {
            if (podcast.addedAt > 0L) continue
            local[podcast.id]?.let { stamp ->
                runCatching { store.stampAddedAt(podcast.id, if (stamp > 0L) stamp else now) }
            }
        }
    }

    companion object {
        private const val WEEK_SECONDS = 7L * 24 * 3600
        private const val PROGRESS_INTERVAL_MS = 45_000L
        private val PRIVATE_HOSTS = listOf("supercast.com", "supportingcast.fm", "patreon.com", "memberful.com", "glow.fm")
        private val SECRET_NAMES = listOf("token", "key", "auth", "secret", "pass", "sig", "session", "user", "uid", "member", "jwt", "code")

        /** Een afdruk als 16 bytes hex, de eerste helft van SHA-256 (Apple: `KronixPodcastSync.digest`). */
        fun digest(text: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            return bytes.take(16).joinToString("") { String.format(Locale.ROOT, "%02x", it) }
        }

        fun feedKey(feedUrl: String): String = "podcastfeed:" + digest(feedUrl)

        fun progressKey(feedUrl: String, episodeId: String): String =
            "podcast:" + digest(feedUrl) + ":" + digest(episodeId)

        /** Alleen leesbare tekst: Kronix weigert alles wat op een webadres lijkt, en hoogstens 200 bytes. */
        fun readable(text: String): String {
            val clean = text
                .replace(Regex("(?i)[a-z][a-z0-9+.-]*://\\S*|(api_key|token)=\\S*"), "")
                .replace("://", " ")
                .trim()
            var short = clean.take(200)
            while (short.toByteArray(Charsets.UTF_8).size > 200) short = short.dropLast(1)
            return short.ifEmpty { "Podcast" }
        }

        /**
         * Alleen een adres dat iedereen mag gebruiken gaat naar Kronix; een persoonlijke feed (adres =
         * wachtwoord) blijft op het toestel. Dezelfde regel als Apple en de server.
         */
        fun isPublicFeed(raw: String): Boolean {
            val uri = runCatching { URI(raw) }.getOrNull() ?: return false
            val scheme = uri.scheme?.lowercase() ?: return false
            if (scheme != "https" && scheme != "http") return false
            val host = uri.host?.lowercase() ?: return false
            if (!host.contains('.') || uri.userInfo != null || uri.fragment != null) return false
            if (raw.toByteArray(Charsets.UTF_8).size > 1000) return false
            if (PRIVATE_HOSTS.any { host == it || host.endsWith("." + it) }) return false
            val path = uri.rawPath.orEmpty()
            val segments = path.lowercase(Locale.ROOT).split('/').filter { it.isNotEmpty() }
            if (segments.any { it == "private" }) return false
            if (path.split('/').filter { it.isNotEmpty() }.any { looksLikeKey(it) }) return false
            val query = uri.rawQuery.orEmpty()
            if (query.isNotEmpty()) {
                for (pair in query.split('&')) {
                    val name = pair.substringBefore('=').lowercase(Locale.ROOT)
                    val value = pair.substringAfter('=', "")
                    if (SECRET_NAMES.any { name.contains(it) }) return false
                    if (looksLikeKey(value)) return false
                }
            }
            return true
        }

        /** Een stuk dat eruitziet als een persoonlijke sleutel: lang en willekeurig, of 32+ hex-tekens. */
        fun looksLikeKey(segment: String): Boolean {
            val name = segment.substringBefore('.')
            if (name.length >= 32 && name.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return true
            return name.split('-', '_').any { part ->
                part.length >= 16 && part.any { it.isUpperCase() } && part.any { it.isLowerCase() } && part.any { it.isDigit() }
            }
        }
    }
}
