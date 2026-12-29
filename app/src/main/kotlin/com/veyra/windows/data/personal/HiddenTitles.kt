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
    /**
     * Wat dit toestel verbergt maar niet naar Kronix kon sturen (geen koppeling, of de rij wacht nog
     * in de wachtrij). Zo'n keuze overleeft een ronde van Kronix die hem niet kent (Apple:
     * `VeyraHiddenTitles.unsentKey`).
     */
    val unsent: List<String> = emptyList(),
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
        save(HiddenTitles(keys = keys.sorted(), names = names, unsent = current.unsent))
        onLocalChange?.invoke(key, title, true)
    }

    fun unhide(key: String) {
        val current = load()
        if (key !in current.keys && key !in current.names && key !in current.unsent) {
            onLocalChange?.invoke(key, null, false)
            return
        }
        save(
            HiddenTitles(
                keys = current.keys.filterNot { it == key },
                names = current.names.filterKeys { it != key },
                unsent = current.unsent.filterNot { it == key },
            ),
        )
        onLocalChange?.invoke(key, null, false)
    }

    /**
     * Deze verberging staat (nog) niet bij Kronix: geen koppeling, of de rij wacht nog in de
     * wachtrij. Een ronde van Kronix laat hem staan (Apple: `markUnsent`).
     */
    fun markUnsent(key: String) {
        val current = load()
        if (key in current.unsent) return
        save(current.copy(unsent = (current.unsent + key).sorted()))
    }

    /** De rij is bij Kronix aangekomen; de titel hoeft niet meer apart te blijven staan (Apple: `clearUnsent`). */
    fun clearUnsent(key: String) {
        val current = load()
        if (key !in current.unsent) return
        save(current.copy(unsent = current.unsent.filterNot { it == key }))
    }

    /**
     * Wat Kronix zegt (alle `hidden`-rijen van het profiel). Vervangt de lijst van dit toestel;
     * wat dit toestel verbergt en niet kon versturen blijft staan (Apple: `replaceFromKronix`).
     * Namen van titels die niet meer verborgen zijn gaan mee weg.
     */
    fun replaceFromKronix(keys: Set<String>) {
        val current = load()
        val combined = keys + current.unsent
        val names = current.names.filterKeys { it in combined }
        save(HiddenTitles(keys = combined.sorted(), names = names, unsent = current.unsent.sorted()))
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
