package com.veyra.windows.data.playback

import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.data.servers.PlayableSource
import java.util.Locale

/**
 * Wat er nu in de speler gaat: één gekozen bron plus de titelgegevens die de speler nodig heeft voor
 * voortgang, ondertitels, skipmarkers en de volgende aflevering. De bron (met koppen en tokens) blijft
 * binnen deze sessie; alleen de titelgegevens gaan naar `progress.json`.
 */
data class PlaybackRequest(
    val source: PlayableSource,
    val title: String,
    val subtitle: String? = null,
    val seriesTitle: String? = null,
    /** Waarop de bronzoeker zoekt: de serietitel bij een aflevering, de filmtitel bij een film. */
    val queryTitle: String,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val tmdbId: Long? = null,
    val imdbId: String? = null,
    /** TMDB's `original_language`, voor de instelling "Oorspronkelijke taal" (Apple: `VeyraOriginalLanguage`). */
    val originalLanguage: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val imageHeaders: Map<String, String> = emptyMap(),
    val contentId: String,
    /**
     * Een live-zender of archiefuizending: de speler bewaart er geen voortgang of kijkgeschiedenis
     * voor (Apple: `PlayableSource.kind == .liveTV`). De gezien-markering van een uitzending loopt via
     * `LiveEpisodeWatch`, niet via `progress.json`.
     */
    val isLive: Boolean = false,
    /**
     * De gids van de zender zoals die al in het geheugen stond toen de speler openging (Apple:
     * `PlayableSource.epgProgrammes`). De spelerbalk toont daaruit "NU" en "HIERNA"; tijdens het
     * afspelen gaat de balk zelf nooit het netwerk op.
     */
    val epgProgrammes: List<IptvProgramme> = emptyList(),
    /**
     * Waar deze afspeelbeurt begint in seconden, los van de bewaarde voortgang. Alleen gevuld na een
     * bronwissel tijdens het haperen, zodat de nieuwe bron op dezelfde plek verdergaat (Apple:
     * `PlaybackViewModel.switchSource`).
     */
    val startAt: Double? = null,
    /** De bronnen uit de laatste bronkeuze, om na herhaald haperen een lichtere te kunnen kiezen. */
    val alternatives: List<PlayableSource> = emptyList(),
    /** De genreslugs van de titel, voor het dagdeel-profiel in de kijkgeschiedenis. */
    val genres: List<String> = emptyList(),
    /** De beschrijving van de titel, voor de sfeerwoorden in de smaakrij (Apple: `VeyraTextMatch`). */
    val overview: String = "",
) {
    val isEpisode: Boolean get() = season != null && episode != null

    val episodeCode: String?
        get() = if (season != null && episode != null) "S%02dE%02d".format(season, episode) else null

    val releaseName: String? get() = source.releaseName ?: source.name

    /** De naam waaronder de aflevering of film in de geschiedenis en het overzicht staat. */
    val displayTitle: String
        get() = listOfNotNull(seriesTitle.takeIf { isEpisode && !it.isNullOrBlank() }, episodeCode, title)
            .distinct()
            .joinToString(" · ")
            .ifBlank { title }

    companion object {
        /**
         * De vaste sleutel van een titel of aflevering. TMDB gaat voor (Apple: `tmdb:movie:ID` /
         * `tmdb:tv:ID:S:E`), anders de bibliotheek-id, anders titel + seizoen/aflevering.
         */
        fun contentId(
            tmdbId: Long?,
            isEpisode: Boolean,
            season: Int?,
            episode: Int?,
            fallbackKey: String?,
        ): String {
            val id = tmdbId?.takeIf { it > 0 }
            if (id != null) {
                return when {
                    isEpisode && season != null && episode != null -> "tmdb:tv:$id:$season:$episode"
                    isEpisode -> "tmdb:series:$id"
                    else -> "tmdb:movie:$id"
                }
            }
            val fallback = fallbackKey?.trim()?.takeIf { it.isNotEmpty() } ?: "local"
            return "local:${fallback.lowercase(Locale.ROOT)}"
        }
    }
}
