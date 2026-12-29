package com.veyra.windows.data.home

import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.personal.WatchEvent
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Bewaart de kijkpatroonmatrix op schijf (Apple's `VeyraCoWatchStore`: `veyra-cowatch.json`),
 * zodat Home hem niet bij elke ronde opnieuw uit de geschiedenis hoeft op te bouwen.
 *
 * De vingerafdruk van de geschiedenis gaat mee in het bestand: alleen de tmdb-titels en hun
 * laatste kijktijd bepalen de matrix, dus zolang die gelijk blijven is de bewaarde matrix exact
 * dezelfde. Beschadigd of onbekend formaat: opnieuw bouwen en overschrijven, nooit een fout
 * naar het scherm.
 */
class CoWatchStore(
    private val file: Path = AppPaths.cacheDir().resolve(FILE_NAME),
) {
    @Serializable
    private data class Cached(
        val fingerprint: String = "",
        val matrix: CoWatchMatrix = CoWatchMatrix(),
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var cached: Cached? = null
    private var loaded = false

    /** De bewaarde matrix zonder hem opnieuw te bouwen (voor "Wat Veyra onthoudt"). */
    @Synchronized
    fun matrix(): CoWatchMatrix {
        loadIfNeeded()
        return cached?.matrix ?: CoWatchMatrix()
    }

    /**
     * De matrix voor deze geschiedenis: uit de cache als de vingerafdruk klopt, anders bouwen
     * met [build] en meteen bewaren. De aanroeper hoeft niets om de opslag te weten.
     */
    @Synchronized
    fun matrix(fingerprint: String, build: () -> CoWatchMatrix): CoWatchMatrix {
        loadIfNeeded()
        val hit = cached
        if (hit != null && hit.fingerprint == fingerprint) return hit.matrix
        val built = build()
        val next = Cached(fingerprint, built)
        cached = next
        save(next)
        return built
    }

    /** "Vergeet wat Veyra leerde" of cache legen: het bestand weg en de volgende ronde bouwt opnieuw. */
    @Synchronized
    fun reset() {
        cached = null
        loaded = true
        runCatching { Files.deleteIfExists(file) }
    }

    private fun loadIfNeeded() {
        if (loaded) return
        loaded = true
        val text = runCatching { if (Files.exists(file)) Files.readString(file) else null }.getOrNull() ?: return
        cached = runCatching { json.decodeFromString<Cached>(text) }.getOrNull()
    }

    private fun save(value: Cached) {
        runCatching {
            val parent = file.parent
            if (parent != null) Files.createDirectories(parent)
            val temp = file.resolveSibling("${file.fileName}.tmp")
            Files.writeString(temp, json.encodeToString(value))
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    companion object {
        const val FILE_NAME = "veyra-cowatch.json"

        /** Een kleine vingerafdruk van wat de matrix bepaalt: tmdb-titel en kijktijd, ongesorteerd ontvangen maar vast gesorteerd. */
        fun fingerprint(events: List<WatchEvent>): String {
            val parts = events.mapNotNull { event ->
                CoWatchMatrix.titleKey(event.contentId)?.let { key -> "$key@${event.startedAt}" }
            }.sorted()
            val digest = MessageDigest.getInstance("SHA-256").digest(parts.joinToString("\n").toByteArray())
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
