package com.veyra.windows.data.artwork

/**
 * De keuze van een beeld zonder titel erop (Apple: `VeyraTextlessPoster.ranked` en
 * `VeyraTMDBArtwork.bestTextlessBackdrop`). Veyra tekent de titel zelf; staat die ook al op de
 * poster of achtergrond, dan zie je hem twee keer. TMDB markeert tekstloze beelden met geen
 * taal (`iso_639_1` leeg); vorm, formaat, stemmen en scherpte bepalen daarna welke wint.
 *
 * Dezelfde regels als de Kronix-server (`internal/catalog/poster.go`), zodat wat de app zelf bij
 * TMDB opzoekt hetzelfde beeld kiest als wat Kronix al koos.
 */
data class TextlessImage(
    val path: String,
    val language: String?,
    val voteAverage: Double,
    val voteCount: Int,
    val width: Int,
    val height: Int,
) {
    val isJpeg: Boolean get() = path.lowercase().endsWith(".jpg")

    /** TMDB's stemmen zijn schaars: tot 1,5 punt ervoor, en een breder bestand krijgt een kleine voorsprong. */
    val score: Double
        get() = voteAverage + minOf(voteCount, 10) / 10.0 * 1.5 + width / 10_000.0
}

object TextlessArtworkRules {
    /** Minimale breedte van een tekstloze poster (Apple: `VeyraTextlessPoster.minimumWidth`). */
    const val POSTER_MIN_WIDTH = 400
    /** Minimale breedte van een tekstloze achtergrond. */
    const val BACKDROP_MIN_WIDTH = 700

    /**
     * De beste tekstloze poster: staand 2:3, jpeg, breed genoeg, en `iso_639_1` leeg. `null` als
     * TMDB er geen heeft: dan blijft de gewone poster staan.
     */
    fun bestPosterPath(images: List<TextlessImage>): String? =
        images
            .filter { image ->
                image.language.isNullOrBlank() &&
                    image.isJpeg &&
                    image.width >= POSTER_MIN_WIDTH &&
                    image.height > 0 &&
                    image.width.toDouble() / image.height.toDouble() in 0.58..0.75
            }
            .maxByOrNull { it.score }
            ?.path

    /**
     * De beste tekstloze achtergrond: breed (1,5–2,1), jpeg, minstens 700 breed, en `iso_639_1`
     * leeg. `null` als TMDB er geen heeft: liever geen beeld dan een plaat met de titel erop,
     * want de clearlogo of titel staat er al onder (Apple: `bestTextlessBackdrop`).
     */
    fun bestBackdropPath(images: List<TextlessImage>): String? =
        images
            .filter { image ->
                image.language.isNullOrBlank() &&
                    image.isJpeg &&
                    image.width >= BACKDROP_MIN_WIDTH &&
                    image.height > 0 &&
                    image.width.toDouble() / image.height.toDouble() in 1.5..2.1
            }
            .maxByOrNull { it.score }
            ?.path
}
