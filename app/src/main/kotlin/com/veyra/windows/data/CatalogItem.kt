package com.veyra.windows.data

import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.artwork.ArtworkType

enum class MediaKind { Movie, Series }

/**
 * Eén titel uit TMDB zoals de schermen hem nodig hebben. Dezelfde velden als Apple's `MediaItem` op de
 * punten die de catalogus toont (nummer, soort, naam, omschrijving, poster, achtergrond, jaar, cijfer).
 */
data class CatalogItem(
    val id: Int,
    val kind: MediaKind,
    val title: String,
    val overview: String,
    val posterPath: String?,
    val backdropPath: String?,
    val year: String?,
    val rating: Double?,
    /** IMDb-id, als de bron dat meegaf (een mediaserver of een titelvraag). */
    val imdbId: String? = null,
    /** Een volledig beeldadres uit een eigen lijst (favorieten, kijklijst, collectie); anders het TMDB-pad hierboven. */
    val posterUrlOverride: String? = null,
    val backdropUrlOverride: String? = null,
    /** De genre-nummers van TMDB, zodat "Vraag Veyra" en "Verras me" een reden en gewicht kunnen geven. */
    val genreIds: List<Int> = emptyList(),
    /** Speelduur in minuten als TMDB die meegaf (alleen de detailvraag `movie/{id}`/`tv/{id}` heeft hem). */
    val runtimeMinutes: Int? = null,
    /** Ruwe releasedatum ("yyyy-MM-dd") zoals TMDB die meegaf, voor het "Nieuw"-lint op de poster. */
    val releaseDate: String? = null,
    /** Oorspronkelijke taal (ISO 639-1) zoals TMDB die meegaf, voor de taalfilter op cataloguslijsten. */
    val originalLanguage: String? = null,
) {
    val key: String get() = "${kind.name}-$id"

    fun posterUrl(width: Int = 500): String? = posterUrlOverride
        ?: ArtworkOverrides.path(kind, id, ArtworkType.Poster)?.let { TmdbImages.url(it, width) }
        ?: TmdbImages.url(posterPath, width)

    fun backdropUrl(width: Int = 1280): String? = backdropUrlOverride
        ?: ArtworkOverrides.path(kind, id, ArtworkType.Backdrop)?.let { TmdbImages.url(it, width) }
        ?: TmdbImages.url(backdropPath, width)
}

object TmdbImages {
    fun url(path: String?, width: Int): String? {
        val clean = path?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return "https://image.tmdb.org/t/p/w$width$clean"
    }
}

class CatalogFailure(message: String) : Exception(message)
