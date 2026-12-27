package com.veyra.windows.data.kronix

import com.veyra.windows.data.personal.WatchEvent
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

@Serializable
data class KronixRemoval(val contentID: String, val at: Long)

@Serializable
private data class KronixOutboxFile(
    val events: List<WatchEvent> = emptyList(),
    val removals: List<KronixRemoval> = emptyList(),
    val library: List<KronixLibraryChange> = emptyList(),
)

/**
 * De kleine wachtrij voor wat Kronix nog niet kreeg: kijkbeurten, wissingen ("niet gezien",
 * geschiedenis wissen) en wijzigingen in favorieten, kijklijst en cijfers, bij geen verbinding of
 * een server die even weg is (Apple: `KronixOutbox`, Google TV: `KronixOutbox`). Bewaard in
 * `kronix-outbox.json`; wat Kronix bevestigt verdwijnt eruit. De laatste wijziging per titel wint.
 */
class KronixOutbox(
    val path: Path = com.veyra.windows.data.AppPaths.dataDir().resolve("kronix-outbox.json"),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private var loaded = false
    private var events = ArrayList<WatchEvent>()
    private var removals = ArrayList<KronixRemoval>()
    private var library = ArrayList<KronixLibraryChange>()

    /** Staat de wachtrij op schijf? `false` na een mislukte opslag. */
    var isDurable: Boolean = true
        private set

    private fun loadIfNeeded() {
        if (loaded) return
        val text = runCatching { if (Files.exists(path)) Files.readString(path) else null }.getOrNull()
        if (text != null) {
            runCatching { json.decodeFromString<KronixOutboxFile>(text) }.onSuccess { stored ->
                events.addAll(stored.events)
                removals.addAll(stored.removals)
                library.addAll(stored.library)
            }
        }
        loaded = true
    }

    private fun persist() {
        runCatching {
            if (events.isEmpty() && removals.isEmpty() && library.isEmpty()) {
                Files.deleteIfExists(path)
                isDurable = true
                return
            }
            Files.createDirectories(path.parent)
            val temp = path.resolveSibling("${path.fileName}.tmp")
            Files.writeString(
                temp,
                json.encodeToString(KronixOutboxFile(events.toList(), removals.toList(), library.toList())),
            )
            runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }
                .getOrElse {
                    Files.deleteIfExists(temp)
                    Files.writeString(path, json.encodeToString(KronixOutboxFile(events.toList(), removals.toList(), library.toList())))
                }
            isDurable = true
        }.onFailure { isDurable = false }
    }

    // MARK: - Kijkbeurten

    fun addEvents(new: List<WatchEvent>) {
        if (new.isEmpty()) return
        synchronized(lock) {
            loadIfNeeded()
            val known = events.mapTo(HashSet()) { it.id }
            var changed = false
            for (event in new) {
                if (known.add(event.id)) {
                    events += event
                    changed = true
                }
            }
            if (changed) persist()
        }
    }

    fun pendingEvents(): List<WatchEvent> = synchronized(lock) {
        loadIfNeeded()
        events.toList()
    }

    fun pendingEventCount(): Int = synchronized(lock) {
        loadIfNeeded()
        events.size
    }

    fun removeEvents(ids: Set<String>) {
        if (ids.isEmpty()) return
        synchronized(lock) {
            loadIfNeeded()
            if (events.removeAll { it.id in ids }) persist()
        }
    }

    // MARK: - Wissingen

    /** "niet gezien" van één titel, of `"*"` voor de hele geschiedenis; `"*"` vervangt losse wissingen. */
    fun addRemoval(contentID: String, at: Long) {
        if (contentID.isEmpty()) return
        synchronized(lock) {
            loadIfNeeded()
            if (contentID == "*") {
                removals.clear()
            } else {
                removals.removeAll { it.contentID == "*" || it.contentID == contentID }
            }
            removals += KronixRemoval(contentID, at)
            persist()
        }
    }

    fun pendingRemovals(): List<KronixRemoval> = synchronized(lock) {
        loadIfNeeded()
        removals.toList()
    }

    fun removeRemovals(done: List<KronixRemoval>) {
        if (done.isEmpty()) return
        synchronized(lock) {
            loadIfNeeded()
            val keys = done.map { it.contentID to it.at }.toSet()
            if (removals.removeAll { (it.contentID to it.at) in keys }) persist()
        }
    }

    // MARK: - Favorieten, kijklijst en cijfers

    fun addLibrary(incoming: List<KronixLibraryChange>) {
        if (incoming.isEmpty()) return
        synchronized(lock) {
            loadIfNeeded()
            for (change in incoming) {
                library.removeAll { it.queueKey == change.queueKey }
                library += change
            }
            persist()
        }
    }

    fun pendingLibrary(): List<KronixLibraryChange> = synchronized(lock) {
        loadIfNeeded()
        library.toList()
    }

    fun removeLibrary(done: List<KronixLibraryChange>) {
        if (done.isEmpty()) return
        synchronized(lock) {
            loadIfNeeded()
            val keys = done.map { it.queueKey }.toSet()
            if (library.removeAll { it.queueKey in keys }) persist()
        }
    }

    fun dropLibrary() {
        synchronized(lock) {
            loadIfNeeded()
            if (library.isNotEmpty()) {
                library.clear()
                persist()
            }
        }
    }

    fun pendingCount(): Int = synchronized(lock) {
        loadIfNeeded()
        events.size + removals.size + library.size
    }

    fun clear() {
        synchronized(lock) {
            loadIfNeeded()
            events.clear()
            removals.clear()
            library.clear()
            persist()
        }
    }
}
