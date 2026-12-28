package com.veyra.windows.data.personal

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/** Eén titel in het kijkgeheugen (Apple: `VeyraMemoryEntry`), ingekort tot wat Windows gebruikt. */
@Serializable
data class WatchMemoryEntry(
    /** Genormaliseerde titel; dezelfde serie uit verschillende bronnen krijgt dezelfde sleutel. */
    val key: String,
    val title: String,
    /** "series", "movie" of "programme". */
    val kind: String = "series",
    val tmdbId: Long? = null,
    val pinned: Boolean = false,
    val pinnedAt: Long = 0L,
) {
    fun toSavedTitle(): SavedTitle = SavedTitle(
        id = TitleKey.make(tmdbId, isMovie = kind == "movie", title = title),
        title = title,
        isMovie = kind == "movie",
        tmdbId = tmdbId,
    )
}

@Serializable
data class WatchMemoryData(val entries: List<WatchMemoryEntry> = emptyList())

/**
 * Het kijkgeheugen van Veyra (Apple: `VeyraWatchMemory`, `Shared/Core/WatchState/VeyraWatchMemory.swift`):
 * titels die je volgt of eerder bekeek, zodat Veyra Now kan melden wanneer er iets nieuws van komt.
 * Dit deel onthoudt het volgen ("Volg deze film/serie" / "Niet meer volgen") in `watch-memory.json`.
 */
class WatchMemoryStore(
    val file: Path,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun load(): WatchMemoryData = runCatching {
        if (!Files.exists(file)) return@runCatching WatchMemoryData()
        json.decodeFromString<WatchMemoryData>(Files.readString(file))
    }.getOrDefault(WatchMemoryData())

    private fun save(data: WatchMemoryData) {
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(data))
        }
    }

    private fun keyOf(title: String): String = TitleKey.normalized(title)

    fun all(): List<WatchMemoryEntry> = load().entries

    fun isFollowing(title: String): Boolean {
        val key = keyOf(title)
        if (key.isEmpty()) return false
        return load().entries.any { it.key == key && it.pinned }
    }

    fun follow(title: String, kind: String = "series", tmdbId: Long? = null) {
        val key = keyOf(title)
        if (key.isEmpty()) return
        val current = load().entries.toMutableList()
        val index = current.indexOfFirst { it.key == key }
        val cleanId = tmdbId?.takeIf { it > 0 }
        if (index >= 0) {
            val old = current[index]
            current[index] = old.copy(
                title = title.trim().take(300),
                kind = kind,
                tmdbId = cleanId ?: old.tmdbId,
                pinned = true,
                pinnedAt = now(),
            )
        } else {
            current.add(
                WatchMemoryEntry(
                    key = key,
                    title = title.trim().take(300),
                    kind = kind,
                    tmdbId = cleanId,
                    pinned = true,
                    pinnedAt = now(),
                ),
            )
        }
        save(WatchMemoryData(current))
    }

    fun unfollow(title: String) {
        val key = keyOf(title)
        if (key.isEmpty()) return
        val current = load().entries
        if (current.none { it.key == key && it.pinned }) return
        save(WatchMemoryData(current.map { if (it.key == key) it.copy(pinned = false) else it }))
    }

    /** Wist het hele kijkgeheugen (Apple: `VeyraWatchMemory.clear()`), ook de gevolgde titels. */
    fun clear() {
        save(WatchMemoryData())
    }

    /** Gevolgde series met een TMDB-id, voor "Binnenkort" op Home. */
    fun pinnedSeries(): List<WatchMemoryEntry> = load().entries.filter {
        it.pinned && it.kind == "series" && (it.tmdbId ?: 0L) > 0L
    }

    fun search(query: String): List<WatchMemoryEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return all()
        return all().filter { it.title.lowercase(Locale.ROOT).contains(q) }
    }
}
