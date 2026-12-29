package com.veyra.windows.data.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Door de gebruiker aangeleverde ratingsymbolen (Apple: `MetadataRatingIconCatalog` in
 * `Shared/Metadata/MetadataRatingIconCatalog.swift`). De app bundelt geen merkenlogo's; een
 * JSON-lijst of https-link levert de afbeeldingen. Leeg betekent: het standaardsymbool (wit
 * symbool, geen achtergrondvak) naast de score.
 */
object MetadataRatingIconCatalog {
    const val explanation =
        "Veyra levert geen logo's van beoordelingssites mee. Plak een JSON-lijst met name en url, " +
            "of een https-link naar zo'n bestand. De symbolen komen dan van die adressen en staan " +
            "zonder extra achtergrond, gecentreerd naast de score. Leeg laat een standaardsymbool zien."

    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** De geladen symbooladressen per [RatingSource.key], snapshot-state zodat de rijen bijtekenen. */
    var urls by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    /** De melding onder het veld in Instellingen (Apple: `MetadataRatingIconCatalog.status`). */
    var status by mutableStateOf<String?>(null)
        private set

    private var appliedSource: String? = null

    @Serializable
    private data class IconLink(val name: String = "", val url: String = "")

    private class IconSourceException(val userMessage: String) : Exception(userMessage)

    /**
     * Laadt de bron als hij sinds de vorige keer veranderd is. Een lege bron wist de symbolen.
     * Netwerk en JSON-lezen gebeuren buiten de hoofdthread; de uitkomst landt terug als state.
     */
    suspend fun reload(raw: String) {
        val trimmed = normalize(raw)
        if (trimmed == appliedSource) return
        if (trimmed.isEmpty()) {
            urls = emptyMap()
            status = null
            appliedSource = trimmed
            return
        }
        val outcome = withContext(Dispatchers.IO) { runCatching { load(trimmed) } }
        outcome.fold(
            onSuccess = { parsed ->
                urls = parsed
                status = when (parsed.size) {
                    0 -> "Geen bruikbare symbolen. Elke regel heeft een name en een https-url nodig."
                    1 -> "1 symbool geladen."
                    else -> "${parsed.size} symbolen geladen."
                }
                appliedSource = trimmed
            },
            onFailure = { error ->
                urls = emptyMap()
                status = (error as? IconSourceException)?.userMessage
                    ?: "De JSON is geen lijst met name en url."
                appliedSource = trimmed
            },
        )
    }

    private fun normalize(raw: String): String {
        var text = raw.trim()
        if (text.startsWith("```")) {
            val newline = text.indexOf('\n')
            if (newline >= 0) {
                text = text.substring(newline + 1).trim()
                if (text.endsWith("```")) text = text.dropLast(3).trim()
            }
        }
        return text
    }

    private fun sourceData(trimmed: String): String {
        val lower = trimmed.lowercase()
        if (lower.startsWith("https://")) return fetch(trimmed)
        if (lower.startsWith("http://")) throw IconSourceException("Gebruik een https-link.")
        return trimmed
    }

    private fun fetch(url: String): String {
        val parsed = url.toHttpUrlOrNull() ?: throw IconSourceException("Gebruik een geldige https-link.")
        if (!parsed.scheme.equals("https", ignoreCase = true)) {
            throw IconSourceException("Gebruik een https-link.")
        }
        val request = Request.Builder().url(parsed).header("Accept", "application/json").build()
        try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IconSourceException("De link gaf geen JSON terug.")
                val body = response.body
                if ((body?.contentLength() ?: -1L) > MAX_BYTES) {
                    throw IconSourceException("Het bestand is te groot.")
                }
                val text = body?.string().orEmpty()
                if (text.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
                    throw IconSourceException("Het bestand is te groot.")
                }
                return text
            }
        } catch (error: IconSourceException) {
            throw error
        } catch (_: Exception) {
            throw IconSourceException("De link kon niet worden geladen.")
        }
    }

    private fun load(trimmed: String): Map<String, String> {
        val data = sourceData(trimmed)
        val items = try {
            json.decodeFromString<List<IconLink>>(data)
        } catch (_: Exception) {
            throw IconSourceException("De JSON is geen lijst met name en url.")
        }
        val result = linkedMapOf<String, String>()
        for (item in items) {
            val key = providerKey(item.name) ?: continue
            val address = item.url.trim()
            if (!address.startsWith("https://", ignoreCase = true)) continue
            if (address.toHttpUrlOrNull() == null) continue
            result[key] = address
        }
        return result
    }

    /** "IMDb", "themoviedb", "Rotten Tomatoes" en "rt" wijzen allemaal naar het juiste symbool. */
    private fun providerKey(name: String): String? {
        val key = name.lowercase().filter { it.isLetter() }
        return when (key) {
            "imdb" -> RatingSource.IMDb.key
            "tmdb", "themoviedb", "themoviedatabase" -> RatingSource.TMDB.key
            "tomatometer", "rottentomatoes", "rotten", "rt" -> RatingSource.Tomatometer.key
            "metacritic" -> RatingSource.Metacritic.key
            "trakt" -> RatingSource.Trakt.key
            "popcornmeter", "popcorn" -> RatingSource.Popcornmeter.key
            "letterboxd" -> RatingSource.Letterboxd.key
            "mal", "myanimelist" -> RatingSource.Mal.key
            else -> null
        }
    }

    private const val MAX_BYTES = 200_000
}
