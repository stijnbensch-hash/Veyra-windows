package com.veyra.windows.data.personal

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/**
 * Eén titel in "Mijn rij" (Apple: `VeyraNowQueueEntry`, `Shared/Bento/VeyraNowQueue.swift`):
 * een korte lijst titels die je straks wilt kijken, in de volgorde die je zelf kiest.
 */
@Serializable
data class NowQueueEntry(
    /** "tmdb-m-123" / "tmdb-t-123", of "title-<genormaliseerde titel>" als er geen TMDB-id is. */
    val id: String,
    val title: String,
    val detail: String? = null,
    val tmdbId: Long? = null,
    val isMovie: Boolean = true,
    val backdropUrl: String? = null,
    val logoUrl: String? = null,
    val addedAt: Long = 0L,
    /** Toegevoegd terwijl je ontgrendeld was: verborgen zodra Veyra vergrendeld is. */
    val privateEntry: Boolean = false,
)

/**
 * Bewaart "Mijn rij" in `now-queue.json` naast de andere persoonlijke bestanden. Een rij is een
 * korte lijst, geen archief: ouder dan [MAX_ENTRIES] valt eruit.
 */
class NowQueueStore(
    val file: Path,
    private val now: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val MAX_ENTRIES = 20

        /** Dezelfde titel krijgt altijd dezelfde sleutel, ook als de kaart van soort wisselt. */
        fun key(tmdbId: Long?, isMovie: Boolean, title: String): String {
            if (tmdbId != null && tmdbId > 0) return "tmdb-${if (isMovie) "m" else "t"}-$tmdbId"
            return "title-${normalized(title)}"
        }

        internal fun normalized(title: String): String =
            title.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
    }

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val entries: MutableList<NowQueueEntry> = load().toMutableList()

    private fun load(): List<NowQueueEntry> = runCatching {
        if (!Files.exists(file)) return@runCatching emptyList()
        val text = Files.readString(file)
        runCatching { json.decodeFromString<List<NowQueueEntry>>(text) }
            .getOrElse {
                runCatching { Files.writeString(file.resolveSibling("${file.fileName}.unreadable"), text) }
                emptyList()
            }
    }.getOrDefault(emptyList())
        .filter { it.id.isNotBlank() && it.title.isNotBlank() }
        .distinctBy { it.id }
        .take(MAX_ENTRIES)

    @Synchronized
    fun all(): List<NowQueueEntry> = entries.toList()

    @Synchronized
    fun contains(id: String): Boolean = entries.any { it.id == id }

    /** Voegt een titel toe aan de rij; een titel die er al in staat blijft staan zoals hij stond. */
    @Synchronized
    fun add(entry: NowQueueEntry): Boolean {
        if (entry.id.isBlank() || entry.title.isBlank() || contains(entry.id)) return false
        entries.add(entry.copy(title = entry.title.trim().take(300), detail = entry.detail?.trim()?.takeIf { it.isNotEmpty() }))
        while (entries.size > MAX_ENTRIES) entries.removeAt(0)
        save()
        return true
    }

    @Synchronized
    fun remove(id: String): Boolean {
        if (!entries.removeAll { it.id == id }) return false
        save()
        return true
    }

    /** Eén plek omhoog (-1) of omlaag (+1). */
    @Synchronized
    fun move(id: String, offset: Int): Boolean {
        val index = entries.indexOfFirst { it.id == id }
        if (index < 0) return false
        val target = index + offset
        if (target !in entries.indices) return false
        val moved = entries.removeAt(index)
        entries.add(target, moved)
        save()
        return true
    }

    @Synchronized
    fun clear() {
        if (entries.isEmpty()) return
        entries.clear()
        save()
    }

    /** Voegt een titel toe aan of haalt hem uit de rij. Geeft terug of hij nu in de rij staat. */
    @Synchronized
    fun toggle(
        title: String,
        detail: String? = null,
        tmdbId: Long? = null,
        isMovie: Boolean = true,
        backdropUrl: String? = null,
        logoUrl: String? = null,
        privateEntry: Boolean = false,
    ): Boolean {
        val id = key(tmdbId, isMovie, title)
        if (contains(id)) {
            remove(id)
            return false
        }
        add(
            NowQueueEntry(
                id = id,
                title = title,
                detail = detail,
                tmdbId = tmdbId?.takeIf { it > 0 },
                isMovie = isMovie,
                backdropUrl = backdropUrl,
                logoUrl = logoUrl,
                addedAt = now(),
                privateEntry = privateEntry,
            ),
        )
        return contains(id)
    }

    private fun save() {
        runCatching {
            Files.createDirectories(file.toAbsolutePath().parent)
            Files.writeString(file, json.encodeToString(entries.toList()))
        }
    }
}
