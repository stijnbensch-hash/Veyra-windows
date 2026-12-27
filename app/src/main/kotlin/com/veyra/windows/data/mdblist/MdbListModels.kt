package com.veyra.windows.data.mdblist

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** Scores van MDBList (Apple: `MDBListScores`); een null-veld betekent dat de bron geen waarde had. */
data class MdbScores(
    /** 0-10 */
    val imdb: Double? = null,
    /** 0-10 */
    val tmdb: Double? = null,
    /** 0-10 */
    val trakt: Double? = null,
    /** Percentage 0-100 */
    val tomatometer: Int? = null,
    /** Percentage 0-100 (publieksscore van Rotten Tomatoes) */
    val popcornmeter: Int? = null,
    /** 0-100 */
    val metacritic: Int? = null,
    /** 0-5 */
    val letterboxd: Double? = null,
    /** 0-10 */
    val mal: Double? = null,
) {
    val isEmpty: Boolean
        get() = imdb == null && tmdb == null && trakt == null && tomatometer == null &&
            popcornmeter == null && metacritic == null && letterboxd == null && mal == null

    /** Korte labels in Apple's volgorde voor de titelpagina: "IMDb 8.1", "RT 94%", ... */
    val chips: List<String>
        get() = buildList {
            imdb?.let { add("IMDb ${rating(it)}") }
            tomatometer?.let { add("RT $it%") }
            popcornmeter?.let { add("Popcorn $it%") }
            metacritic?.let { add("Metacritic $it") }
            letterboxd?.let { add("Letterboxd ${rating(it)}") }
            trakt?.let { add("Trakt ${rating(it)}") }
            tmdb?.let { add("TMDB ${rating(it)}") }
            mal?.let { add("MAL ${rating(it)}") }
        }

    companion object {
        fun rating(value: Double): String {
            val rounded = (value * 10).roundToInt()
            return "${rounded / 10}.${kotlin.math.abs(rounded % 10)}"
        }
    }
}

/** Een MDBList-lijst zoals die als plank-bron bewaard wordt (Apple: `MDBShelfList`). */
@Serializable
data class MdbShelfList(
    val id: Int,
    val name: String,
    val user: String? = null,
    /** "movie", "show" of null (gemengd/onbekend). */
    val mediaType: String? = null,
    val itemCount: Int? = null,
) {
    val detail: String
        get() = listOfNotNull(
            user?.takeIf { it.isNotBlank() },
            itemCount?.let { "$it titels" },
        ).joinToString(" · ")
}

/** Een regel uit een MDBList-lijst. */
data class MdbListEntry(
    val title: String,
    val tmdbId: Long,
    val imdbId: String? = null,
    val year: Int? = null,
    val isSeries: Boolean = false,
) {
    /** Een ruwe titel voor op Home; TMDB vult poster, omschrijving en cijfer aan. */
    fun toCatalogItem(): CatalogItem? {
        if (tmdbId <= 0 || tmdbId > Int.MAX_VALUE) return null
        return CatalogItem(
            id = tmdbId.toInt(),
            kind = if (isSeries) MediaKind.Series else MediaKind.Movie,
            title = title,
            overview = "",
            posterPath = null,
            backdropPath = null,
            year = year?.toString(),
            rating = null,
            imdbId = imdbId,
        )
    }
}
