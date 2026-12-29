package com.veyra.windows.data.search

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.personal.WatchProfilesStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/** Welk soort resultaat je ziet, gelijk aan Apple's `VeyraSearchKind` (Films of Series). */
enum class SearchKind(val label: String) {
    Films("Films"),
    Series("Series");

    fun title(count: Int): String = "$label ($count)"

    companion object {
        /** Apple's `VeyraSearchKindSelection.resolved`: valt terug op de soort die wél resultaat heeft. */
        fun resolved(kind: SearchKind, movieCount: Int, seriesCount: Int): SearchKind {
            if (kind == Films && movieCount == 0 && seriesCount > 0) return Series
            if (kind == Series && seriesCount == 0 && movieCount > 0) return Films
            return kind
        }
    }
}

/**
 * De regels van het zoekscherm die Apple in `VeyraSearchKind.swift` en
 * `VeyraSearchHistoryList.swift` heeft: de soortkeuze, de tellingen en de recente zoekopdrachten.
 */
object SearchLogic {
    const val MIN_QUERY_LENGTH = 2
    const val HISTORY_LIMIT = 10
    const val HISTORY_MIN_LENGTH = 2
    const val HISTORY_VISIBLE = 6

    fun movieCount(items: List<CatalogItem>): Int = items.count { it.kind == MediaKind.Movie }

    fun seriesCount(items: List<CatalogItem>): Int = items.count { it.kind == MediaKind.Series }

    fun forKind(items: List<CatalogItem>, kind: SearchKind): List<CatalogItem> = items.filter { item ->
        when (kind) {
            SearchKind.Films -> item.kind == MediaKind.Movie
            SearchKind.Series -> item.kind == MediaKind.Series
        }
    }

    /**
     * Voegt een zoekopdracht vooraan toe (Apple's `VeyraSearchHistoryList.inserting`): een opdracht
     * die de vorige aanvult ("mat" na "ma") vervangt die; een bekende schuift naar voren; te korte
     * opdrachten tellen niet.
     */
    fun insertHistory(query: String, into: List<String>): List<String> {
        val trimmed = query.trim()
        if (trimmed.length < HISTORY_MIN_LENGTH) return into
        val result = into.filterNot { it.equals(trimmed, ignoreCase = true) }.toMutableList()
        val first = result.firstOrNull()
        if (first != null && trimmed.lowercase().startsWith(first.lowercase())) result.removeAt(0)
        result.add(0, trimmed)
        return result.take(HISTORY_LIMIT)
    }
}

/**
 * Je recente zoekopdrachten, lokaal op dit apparaat (Apple: `VeyraSearchHistory`), als leesbaar
 * JSON naast de andere persoonlijke bestanden.
 */
class SearchHistoryStore(
    val file: Path,
    /** Het actieve kijkprofiel; elke profiel krijgt zijn eigen recente zoekopdrachten (Apple: `scopedKey`). */
    private val profile: () -> String? = { null },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun activeFile(): Path = WatchProfilesStore.scopedFile(file, profile())

    @Serializable
    private data class Stored(val queries: List<String> = emptyList())

    fun load(): List<String> = runCatching {
        val active = activeFile()
        if (!Files.exists(active)) return@runCatching emptyList()
        json.decodeFromString<Stored>(Files.readString(active)).queries
    }.getOrDefault(emptyList())

    fun record(query: String): List<String> {
        val updated = SearchLogic.insertHistory(query, load())
        if (updated != load()) save(updated)
        return updated
    }

    fun clear() {
        runCatching {
            val active = activeFile()
            if (Files.exists(active)) Files.delete(active)
        }
    }

    private fun save(queries: List<String>) {
        runCatching {
            val active = activeFile()
            Files.createDirectories(active.parent)
            Files.writeString(active, json.encodeToString(Stored(queries)))
        }
    }
}
