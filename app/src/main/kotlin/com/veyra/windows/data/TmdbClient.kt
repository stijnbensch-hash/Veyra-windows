package com.veyra.windows.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Serializable
private data class TmdbPage<T>(val results: List<T> = emptyList())

@Serializable
private data class TmdbItemDto(
    val id: Int = 0,
    val media_type: String? = null,
    val title: String? = null,
    val name: String? = null,
    val overview: String? = null,
    val poster_path: String? = null,
    val backdrop_path: String? = null,
    val release_date: String? = null,
    val first_air_date: String? = null,
    val vote_average: Double? = null,
)

private fun TmdbItemDto.toItem(kindHint: MediaKind? = null): CatalogItem? {
    val kind = kindHint ?: when (media_type) {
        "tv" -> MediaKind.Series
        "movie" -> MediaKind.Movie
        else -> return null // personen en verzamelreeksen horen niet in de catalogus
    }
    val displayName = (if (kind == MediaKind.Series) this.name ?: this.title else this.title ?: this.name)
        ?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val date = if (kind == MediaKind.Series) first_air_date ?: release_date else release_date ?: first_air_date
    return CatalogItem(
        id = id,
        kind = kind,
        title = displayName,
        overview = overview.orEmpty().trim(),
        posterPath = poster_path?.trim()?.takeIf { it.isNotEmpty() },
        backdropPath = backdrop_path?.trim()?.takeIf { it.isNotEmpty() },
        year = date?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) },
        rating = vote_average?.takeIf { it > 0.0 },
    )
}

/**
 * Catalogusclient voor TMDB, dezelfde bron en hetzelfde `Bearer`-token als de Apple-app en Google TV
 * (ontwikkeldeel: de sleutel komt uit Instellingen). Alleen lezen; er wordt niets naar de kijker teruggeschreven.
 */
class TmdbClient(
    private val token: String,
    private val language: String = "nl-NL",
    private val region: String = "NL",
    private val http: OkHttpClient = sharedHttp(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    val hasToken: Boolean get() = token.isNotBlank()

    suspend fun trending(): List<CatalogItem> =
        requestPage("trending/all/week").mapNotNull { it.toItem() }

    suspend fun popularMovies(page: Int = 1): List<CatalogItem> =
        requestPage("movie/popular", mapOf("page" to page.toString())).mapNotNull { it.toItem(MediaKind.Movie) }

    suspend fun popularSeries(page: Int = 1): List<CatalogItem> =
        requestPage("tv/popular", mapOf("page" to page.toString())).mapNotNull { it.toItem(MediaKind.Series) }

    suspend fun search(query: String): List<CatalogItem> {
        val text = query.trim()
        if (text.length < 2) return emptyList()
        return requestPage(
            "search/multi",
            mapOf("query" to text, "include_adult" to "false", "page" to "1"),
        ).mapNotNull { it.toItem() }
    }

    private suspend fun requestPage(path: String, query: Map<String, String> = emptyMap()): List<TmdbItemDto> {
        val params = if ("page" in query) query else query + ("page" to "1")
        val body = get(path, params)
        return json.decodeFromString<TmdbPage<TmdbItemDto>>(body).results
    }

    private suspend fun get(path: String, query: Map<String, String>): String = withContext(Dispatchers.IO) {
        if (token.isBlank()) throw CatalogFailure("Stel eerst de TMDB-toegang in bij Instellingen.")
        val builder = "https://api.themoviedb.org/3/$path".toHttpUrl().newBuilder()
        if (language.isNotBlank()) builder.addQueryParameter("language", language)
        if (region.isNotBlank() && path.startsWith("movie/")) builder.addQueryParameter("region", region)
        query.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        val request = Request.Builder()
            .url(builder.build())
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = when (response.code) {
                    401, 403 -> "Controleer de TMDB-toegang in Instellingen."
                    429 -> "TMDB vraagt om even te wachten. Probeer het zo opnieuw."
                    else -> "De catalogus is tijdelijk niet beschikbaar (HTTP ${response.code})."
                }
                throw CatalogFailure(message)
            }
            body
        }
    }

    companion object {
        fun sharedHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }
}
