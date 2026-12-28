package com.veyra.windows.data.artwork

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.MediaKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/** Soort beeld dat je per titel kunt kiezen (Apple: `VeyraArtworkType`). */
enum class ArtworkType(val key: String) {
    Poster("poster"),
    Backdrop("backdrop"),
}

@Serializable
data class ArtworkOverridesData(val paths: Map<String, String> = emptyMap())

/**
 * Per-titel gekozen beeld (Apple: `VeyraArtworkOverrideStore`, `Shared/Metadata/ArtworkOverride.swift`):
 * dezelfde canonieke sleutel ("movie:603#backdrop") zodat de keuze overal meegaat waar de titel
 * opduikt. Alleen een TMDB-pad per titel en soort; een lege waarde of ontbrekende sleutel betekent
 * automatisch.
 */
class ArtworkOverrideStore(val file: Path) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    @Volatile
    private var cache: Map<String, String>? = null

    private fun read(): Map<String, String> {
        cache?.let { return it }
        val loaded = runCatching {
            if (!Files.exists(file)) return@runCatching emptyMap()
            json.decodeFromString<ArtworkOverridesData>(Files.readString(file)).paths
        }.getOrDefault(emptyMap())
        cache = loaded
        return loaded
    }

    private fun save(paths: Map<String, String>) {
        cache = paths
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(ArtworkOverridesData(paths)))
        }
    }

    private fun storageKey(kind: MediaKind, tmdbId: Int, type: ArtworkType): String =
        "${if (kind == MediaKind.Movie) "movie" else "series"}:$tmdbId#${type.key}"

    fun all(): Map<String, String> = read()

    fun path(kind: MediaKind, tmdbId: Int, type: ArtworkType): String? {
        if (tmdbId <= 0) return null
        return read()[storageKey(kind, tmdbId, type)]?.takeIf { it.isNotBlank() }
    }

    fun set(kind: MediaKind, tmdbId: Int, type: ArtworkType, path: String?) {
        if (tmdbId <= 0) return
        val key = storageKey(kind, tmdbId, type)
        val current = read().toMutableMap()
        if (path.isNullOrBlank()) {
            if (current.remove(key) == null) return
        } else {
            if (current[key] == path) return
            current[key] = path
        }
        save(current)
    }

    fun clear(kind: MediaKind, tmdbId: Int) {
        if (tmdbId <= 0) return
        val prefix = "${if (kind == MediaKind.Movie) "movie" else "series"}:$tmdbId#"
        val current = read()
        val next = current.filterKeys { !it.startsWith(prefix) }
        if (next.size != current.size) save(next)
    }

    fun clearAll() {
        if (read().isNotEmpty()) save(emptyMap())
    }
}

/** De gekozen beelden, bereikbaar vanuit [com.veyra.windows.data.CatalogItem] zoals Apple's store. */
object ArtworkOverrides {
    @Volatile
    var store: ArtworkOverrideStore? = null

    /**
     * "Clearlogo verbergen" (Apple: `ArtworkClearLogo.hideKey`, Instellingen > Metadata > Artwork):
     * overal de gewone titeltekst in plaats van het clearlogo. In snapshot-state zodat elk scherm
     * meteen bijtekent.
     */
    var hideClearLogo by mutableStateOf(false)

    /** "Titelweergave" (Apple: `ArtworkSettings.titleDisplay`); snapshot-state zodat kaarten bijtekenen. */
    var titleDisplay by mutableStateOf(ArtworkTitleDisplay.Automatic)

    /** Taalvoorkeur en terugval voor clearlogo's (Apple: `ArtworkSettings.language` / `fallbackLanguage`). */
    var logoLanguage by mutableStateOf(ArtworkLanguage.Dutch)
    var logoFallbackLanguage by mutableStateOf(ArtworkLanguage.English)

    /** Mag het clearlogo getoond worden? "Altijd tekst" en "Clearlogo verbergen" zetten het logo uit. */
    val showsClearLogo: Boolean
        get() = !hideClearLogo && titleDisplay != ArtworkTitleDisplay.AlwaysText

    /** "ClearLogo + tekst": toon naast het logo ook de gewone titeltekst. */
    val showsTextUnderLogo: Boolean
        get() = !hideClearLogo && titleDisplay == ArtworkTitleDisplay.ClearLogoPlusText

    fun path(kind: MediaKind, tmdbId: Int, type: ArtworkType): String? =
        store?.path(kind, tmdbId, type)
}
