package com.veyra.windows.data.personal

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/** Titels die van de planken "Verder kijken" en "Binnenkort" gehaald zijn (Apple: `VeyraHiddenTitles`). */
@Serializable
data class HiddenTitles(
    val keys: List<String> = emptyList(),
    val names: Map<String, String> = emptyMap(),
)

/** Eén verborgen titel bij naam, voor Instellingen > Home. */
data class HiddenTitle(val key: String, val title: String)

/**
 * Onthoudt welke titels je met "Verwijder uit Verder kijken" verborg (Apple: `VeyraHiddenTitles`,
 * `Shared/Kronix/VeyraHiddenTitles.swift`): de kijkbeurten en bekeken-standen blijven staan, alleen
 * de kaarten verdwijnen. Opgeslagen in `hidden-titles.json`, met de titelsleutel die Kronix kent
 * ("tmdb:movie:603" of "tmdb:tv:1399").
 */
class HiddenTitlesStore(val file: Path) {
    /**
     * Wordt na een eigen verbergen of weer tonen geroepen (niet bij een ronde van Kronix), zodat
     * Kronix dezelfde rij krijgt (Apple: `VeyraHiddenTitles.pushToKronix` / `unhideInKronix`).
     */
    @Volatile
    var onLocalChange: ((key: String, title: String?, hidden: Boolean) -> Unit)? = null

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun load(): HiddenTitles = runCatching {
        if (!Files.exists(file)) return@runCatching HiddenTitles()
        json.decodeFromString<HiddenTitles>(Files.readString(file))
    }.getOrDefault(HiddenTitles())

    private fun save(value: HiddenTitles) {
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(value))
        }
    }

    fun contains(key: String?): Boolean {
        if (key.isNullOrBlank()) return false
        return load().keys.contains(key)
    }

    fun isHidden(tmdbId: Long?, isMovie: Boolean): Boolean =
        contains(key(tmdbId, isMovie))

    fun hide(key: String, title: String? = null) {
        val current = load()
        val keys = if (key in current.keys) current.keys else current.keys + key
        val names = if (!title.isNullOrBlank()) current.names + (key to title) else current.names
        save(HiddenTitles(keys = keys.sorted(), names = names))
        onLocalChange?.invoke(key, title, true)
    }

    fun unhide(key: String) {
        val current = load()
        if (key !in current.keys && key !in current.names) {
            onLocalChange?.invoke(key, null, false)
            return
        }
        save(
            HiddenTitles(
                keys = current.keys.filterNot { it == key },
                names = current.names.filterKeys { it != key },
            ),
        )
        onLocalChange?.invoke(key, null, false)
    }

    /**
     * Wat Kronix zegt (alle `hidden`-rijen van het profiel). Vervangt de lijst van dit toestel;
     * namen van titels die niet meer verborgen zijn gaan mee weg (Apple: `replaceFromKronix`).
     */
    fun replaceFromKronix(keys: Set<String>) {
        val current = load()
        val names = current.names.filterKeys { it in keys }
        save(HiddenTitles(keys = keys.sorted(), names = names))
    }

    fun hiddenTitles(): List<HiddenTitle> = load().keys
        .map { HiddenTitle(it, load().names[it] ?: it) }
        .sortedBy { it.title.lowercase() }

    companion object {
        /** De titelsleutel zoals Kronix hem kent: "tmdb:movie:603" of "tmdb:tv:1399". */
        fun key(tmdbId: Long?, isMovie: Boolean): String? {
            if (tmdbId == null || tmdbId <= 0) return null
            return "tmdb:${if (isMovie) "movie" else "tv"}:$tmdbId"
        }
    }
}
