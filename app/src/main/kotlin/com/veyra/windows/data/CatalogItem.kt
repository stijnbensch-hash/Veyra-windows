package com.veyra.windows.data

import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.artwork.ArtworkType
import com.veyra.windows.data.artwork.TextlessArtworkStore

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
    /** Oorspronkelijk land (ISO 3166-1) zoals TMDB het bij een serie meegaf (Apple: `candidate.country`). */
    val originCountry: String? = null,
    /** Oorspronkelijke titel van TMDB, voor de rangorde van zoekresultaten (Apple's `VeyraSearchRanking`). */
    val originalTitle: String? = null,
    /** Populariteit van TMDB, als tiebreaker binnen dezelfde trede van de zoekrangorde. */
    val popularity: Double? = null,
    /** Aantal stemmen van TMDB, voor de gewogen kwaliteitsscore in de zoekrangorde. */
    val voteCount: Int? = null,
    /** TMDB-status ("Released", "Returning Series", …), voor "Over deze titel". */
    val status: String? = null,
    /** Budget in dollars (alleen films), voor "Over deze titel". */
    val budgetUsd: Long? = null,
    /** Opbrengst in dollars (alleen films), voor "Over deze titel". */
    val revenueUsd: Long? = null,
    /** Productielanden uit TMDB (ISO-code en naam), voor "Over deze titel". */
    val productionCountries: List<TmdbCountry> = emptyList(),
    /** Productiemaatschappijen uit TMDB, voor "Over deze titel". */
    val productionCompanies: List<String> = emptyList(),
    /** Zenders (networks) van een serie uit TMDB, voor "Over deze titel". */
    val networks: List<String> = emptyList(),
) {
    val key: String get() = "${kind.name}-$id"

    fun posterUrl(width: Int = 500): String? {
        // Beeld van Kronix of een eigen server (`/art/...`) is daar al gekozen en blijft staan.
        val override = posterUrlOverride
        if (override != null && !TmdbImages.isTmdbUrl(override)) return override
        // Een eigen keuze ("Artwork aanpassen") gaat vóór de tekstloze poster, zoals op Apple.
        ArtworkOverrides.url(kind, id, ArtworkType.Poster, width)?.let { return it }
        // Zonder titel erop, als TMDB die heeft (Apple: `VeyraTextlessPoster`).
        TextlessArtworkStore.cachedPosterPath(kind, id)?.let { return TmdbImages.url(it, width) }
        return override ?: TmdbImages.url(posterPath, width)
    }

    fun backdropUrl(width: Int = 1280): String? {
        val override = backdropUrlOverride
        if (override != null && !TmdbImages.isTmdbUrl(override)) return override
        ArtworkOverrides.url(kind, id, ArtworkType.Backdrop, width)?.let { return it }
        TextlessArtworkStore.cachedBackdropPath(kind, id)?.let { return TmdbImages.url(it, width) }
        return override ?: TmdbImages.url(backdropPath, width)
    }

    /**
     * Het liggende kaartbeeld (Apple: `VeyraArtworkOverrideStore.cardURL`): eerst de gekozen kaart,
     * anders de gekozen achtergrond van de titel, anders wat de aanroeper als terugval meegeeft.
     */
    fun cardUrl(width: Int = 780): String? {
        ArtworkOverrides.url(kind, id, ArtworkType.Card, width)?.let { return it }
        return backdropUrl(width)
    }
}

/** Een productieland uit TMDB, zoals "Over deze titel" het noemt (Apple: `TMDBCountryEntry`). */
data class TmdbCountry(val code: String? = null, val name: String? = null)

object TmdbImages {
    fun url(path: String?, width: Int): String? {
        val clean = path?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // Een eigen adres ("Artwork aanpassen" met een webadres) is al volledig; niet herbouwen.
        if (clean.startsWith("https://", ignoreCase = true) || clean.startsWith("http://", ignoreCase = true)) {
            return clean
        }
        return "https://image.tmdb.org/t/p/w$width$clean"
    }

    /** Of dit een beeld van TMDB is (dat de tekstloze keuze nog mag vervangen); Kronix-beeld niet. */
    fun isTmdbUrl(url: String?): Boolean =
        url?.trim()?.startsWith("https://image.tmdb.org/") == true

    /**
     * Beelden van een hero of grote detailachtergrond zijn minstens HD (1280 breed), zoals Apple's
     * `VeyraHDImage.url` (W1476): een kleinere TMDB-maat w300/w342/w500/w780 wordt opgehoogd.
     * Een eigen adres buiten TMDB blijft ongemoeid.
     */
    fun hd(url: String?): String? {
        val value = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (value.startsWith("https://image.tmdb.org/", ignoreCase = true)) {
            var text = value
            for (size in listOf("/t/p/w300/", "/t/p/w342/", "/t/p/w500/", "/t/p/w780/")) {
                text = text.replace(size, "/t/p/w1280/")
            }
            return text
        }
        // Kronix heeft dezelfde opzet (`/art/b300/`, `/art/b780/`); ook daar minstens b1280.
        var text = value
        for (size in listOf("/art/b300/", "/art/b780/")) {
            text = text.replace(size, "/art/b1280/")
        }
        return text
    }
}

class CatalogFailure(message: String) : Exception(message)
