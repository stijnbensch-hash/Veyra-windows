package com.veyra.windows.data.artwork

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbImages
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/**
 * Soort beeld dat je per titel kunt kiezen (Apple: `VeyraArtworkType`, `Shared/Metadata/ArtworkOverride.swift`):
 * clearlogo, poster, achtergrond en het liggende kaartbeeld (Verder kijken, Binnenkort en de brede kaarten op
 * Home). De sleutel is dezelfde als op Apple: "clearLogo", "poster", "backdrop" en "card".
 */
enum class ArtworkType(val key: String, val title: String) {
    ClearLogo("clearLogo", "ClearLogo"),
    Poster("poster", "Poster"),
    Backdrop("backdrop", "Achtergrond"),
    Card("card", "Kaart"),
    ;

    companion object {
        /** De volgorde van de keuzelijst, gelijk aan Apple's `VeyraArtworkType.allCases`. */
        val pickerOrder = listOf(ClearLogo, Poster, Backdrop, Card)
    }
}

@Serializable
data class ArtworkOverridesData(val paths: Map<String, String> = emptyMap())

/**
 * Per-titel gekozen beeld (Apple: `VeyraArtworkOverrideStore`, `Shared/Metadata/ArtworkOverride.swift`):
 * dezelfde canonieke sleutel ("movie:603#backdrop") zodat de keuze overal meegaat waar de titel
 * opduikt. De waarde is een TMDB-pad ("/abc.jpg") of een volledig webadres ("https://…") voor een
 * eigen afbeelding; een lege waarde of ontbrekende sleutel betekent automatisch.
 *
 * [revision] is snapshot-state: elk scherm dat [path] leest, tekent meteen bij wanneer er een keuze
 * verandert (ook als die via Kronix of een ander scherm binnenkomt).
 */
class ArtworkOverrideStore(val file: Path) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    /** Telt op bij elke wijziging; in snapshot-state zodat kaarten en titelpagina's bijtekenen. */
    var revision by mutableIntStateOf(0)
        private set

    /**
     * Wordt na elke wijziging aangeroepen (Apple: de melding `.artworkOverridesChanged`), zodat de
     * Kronix-synchronisatie een eigen keuze meteen oppakt. `null` in tests en zonder koppeling.
     */
    @Volatile
    var onChanged: (() -> Unit)? = null

    @Volatile
    private var cache: Map<String, String>? = null

    private fun read(): Map<String, String> {
        // Snapshot-lezing: wie dit tijdens de compositie aanroept (via `path`), wordt afhankelijk
        // van een wijziging en tekent dus opnieuw zodra er een beeld gekozen of gewist wordt.
        revision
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
        revision++
        runCatching { onChanged?.invoke() }
    }

    private fun storageKey(kind: MediaKind, tmdbId: Int, type: ArtworkType): String =
        storageKey(canonicalKey(kind, tmdbId), type)

    fun all(): Map<String, String> = read()

    fun path(kind: MediaKind, tmdbId: Int, type: ArtworkType): String? {
        if (tmdbId <= 0) return null
        return read()[storageKey(kind, tmdbId, type)]?.takeIf { it.isNotBlank() }
    }

    /** De keuze op een canonieke sleutel ("movie:603") en soort (Apple: `override(canonicalKey:type:)`). */
    fun override(canonicalKey: String, type: ArtworkType): String? =
        read()[storageKey(canonicalKey, type)]?.takeIf { it.isNotBlank() }

    fun set(kind: MediaKind, tmdbId: Int, type: ArtworkType, path: String?) {
        if (tmdbId <= 0) return
        val key = storageKey(kind, tmdbId, type)
        val current = read().toMutableMap()
        if (path.isNullOrBlank()) {
            if (current.remove(key) == null) return
        } else {
            val clean = path.trim()
            if (current[key] == clean) return
            current[key] = clean
        }
        save(current)
    }

    fun clear(kind: MediaKind, tmdbId: Int) {
        if (tmdbId <= 0) return
        val prefix = "${canonicalKey(kind, tmdbId)}#"
        val current = read()
        val next = current.filterKeys { !it.startsWith(prefix) }
        if (next.size != current.size) save(next)
    }

    /**
     * Zet en wist meerdere keuzes in één keer, met één [revision]-tik. Sleutels zijn opslagsleutels
     * ("movie:603#backdrop"); de sleutel meegeven in `set` vervangt de waarde, in `clear` wist hem.
     * Voor wat van Kronix komt (Apple: `VeyraArtworkOverrideStore.applyBatch`).
     */
    fun applyBatch(set: Map<String, String>, clear: Collection<String>) {
        if (set.isEmpty() && clear.isEmpty()) return
        val current = read().toMutableMap()
        var changed = false
        for (key in clear) {
            if (current.remove(key) != null) changed = true
        }
        for ((key, value) in set) {
            val clean = value.trim()
            if (clean.isNotEmpty() && current[key] != clean) {
                current[key] = clean
                changed = true
            }
        }
        if (changed) save(current)
    }

    fun clearAll() {
        if (read().isNotEmpty()) save(emptyMap())
    }

    companion object {
        /** "movie:603" of "series:1396" (Apple: `VeyraArtworkOverrideStore.canonicalKey`). */
        fun canonicalKey(kind: MediaKind, tmdbId: Int): String =
            "${if (kind == MediaKind.Movie) "movie" else "series"}:$tmdbId"

        /** "movie:603#backdrop" (Apple: `storageKey(canonicalKey:type:)`). */
        fun storageKey(canonicalKey: String, type: ArtworkType): String = "$canonicalKey#${type.key}"

        /** Van "movie:603" terug naar soort en TMDB-id; `null` voor een onbekende sleutel. */
        fun parseCanonicalKey(canonicalKey: String): Pair<MediaKind, Int>? {
            val parts = canonicalKey.split(':')
            if (parts.size != 2) return null
            val id = parts[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
            return when (parts[0]) {
                "movie" -> MediaKind.Movie to id
                "series" -> MediaKind.Series to id
                else -> null
            }
        }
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

    fun path(kind: MediaKind, tmdbId: Int, type: ArtworkType): String? {
        val current = store ?: return null
        current.revision
        return current.path(kind, tmdbId, type)
    }

    /** Of een opgeslagen waarde een volledig webadres is (eigen keuze) in plaats van een TMDB-pad. */
    fun isAddress(value: String?): Boolean {
        val clean = value?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return clean.startsWith("https://", ignoreCase = true) || clean.startsWith("http://", ignoreCase = true)
    }

    /** Een opgeslagen waarde als volledig beeldadres: een eigen adres blijft staan, een TMDB-pad wordt opgebouwd. */
    fun resolvedUrl(value: String?, width: Int): String? {
        val clean = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (isAddress(clean)) return clean
        return TmdbImages.url(clean, width)
    }

    /** Het gekozen beeld als volledig adres; `null` als er niets gekozen is. */
    fun url(kind: MediaKind, tmdbId: Int, type: ArtworkType, width: Int? = null): String? {
        val chosen = path(kind, tmdbId, type) ?: return null
        val size = width ?: when (type) {
            ArtworkType.ClearLogo -> 500
            ArtworkType.Poster -> 500
            ArtworkType.Backdrop -> 1280
            ArtworkType.Card -> 780
        }
        return resolvedUrl(chosen, size)
    }

    /** Het gekozen clearlogo voor deze titel, als volledig adres; `null` = gebruik TMDB's logo. */
    fun clearLogoUrl(kind: MediaKind, tmdbId: Int): String? = url(kind, tmdbId, ArtworkType.ClearLogo, 500)
}
