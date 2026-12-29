package com.veyra.windows.ui

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.home.TasteRailRule
import com.veyra.windows.data.playback.WatchProgressEntry
import com.veyra.windows.data.servers.LibraryItem
import com.veyra.windows.data.servers.TitleQuery
import com.veyra.windows.data.servers.toTitleQuery

/**
 * Wat "Selecteer bron" zoekt: een titel uit de catalogus of een film, serie of aflevering uit een
 * eigen bibliotheek. De [libraryItem] is gevuld wanneer de kijker vanuit Bibliotheek kwam; dan vraagt
 * Veyra die server eerst rechtstreeks naar de bronnen van precies dat item.
 */
data class PlaybackTarget(
    val title: String,
    val subtitle: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val imageHeaders: Map<String, String> = emptyMap(),
    val query: TitleQuery,
    val libraryItem: LibraryItem? = null,
    /** TMDB's `original_language` van de catalogustitel, als die bekend is. */
    val originalLanguage: String? = null,
    /** De genreslugs van de titel, voor het dagdeel-profiel in de kijkgeschiedenis. */
    val genres: List<String> = emptyList(),
    /** De beschrijving van de titel, voor de sfeerwoorden in de smaakrij. */
    val overview: String = "",
) {
    /**
     * De regel onder "Selecteer bron" (Apple: `SourceSelectionView.mediaDescription`): het soort bron
     * of, bij een aflevering, het seizoen en het afleveringsnummer.
     */
    val mediaDescription: String
        get() = when {
            query.isEpisode && query.season != null && query.episode != null ->
                "Seizoen ${query.season} · Aflevering ${query.episode}"
            query.isSeries || query.isEpisode -> "Beschikbare seriebronnen"
            else -> "Beschikbare filmbronnen"
        }

    companion object {
        fun catalog(item: CatalogItem): PlaybackTarget = PlaybackTarget(
            title = item.title,
            subtitle = listOfNotNull(
                item.year,
                if (item.kind == MediaKind.Movie) "Film" else "Serie",
            ).joinToString(" · ").ifEmpty { null },
            posterUrl = item.posterUrl(),
            backdropUrl = item.backdropUrl(),
            query = item.toTitleQuery(),
            originalLanguage = item.originalLanguage,
            genres = TasteRailRule.genreSlugs(item).distinct(),
            overview = item.overview,
        )

        /** Een kaart uit "Verder kijken": opnieuw de bronzoeker in voor dezelfde film of aflevering. */
        fun fromProgress(entry: WatchProgressEntry): PlaybackTarget = PlaybackTarget(
            title = entry.title,
            subtitle = entry.subtitle ?: listOfNotNull(entry.seriesTitle, entry.episodeCode)
                .joinToString(" · ")
                .ifEmpty { null },
            posterUrl = entry.posterUrl,
            backdropUrl = entry.backdropUrl,
            query = TitleQuery(
                title = entry.queryTitle,
                year = entry.year,
                isEpisode = entry.isEpisode,
                season = entry.season,
                episode = entry.episode,
                tmdbId = entry.tmdbId,
                imdbId = entry.imdbId,
            ),
            genres = entry.genres,
            overview = entry.overview,
            originalLanguage = entry.originalLanguage,
        )

        fun libraryMovie(item: LibraryItem): PlaybackTarget = PlaybackTarget(
            title = item.name,
            subtitle = listOfNotNull(item.year?.toString(), "Film").joinToString(" · "),
            posterUrl = item.imageUrl,
            backdropUrl = item.backdropUrl,
            imageHeaders = item.imageHeaders,
            query = TitleQuery(
                title = item.name,
                year = item.year,
                tmdbId = item.tmdbId,
                imdbId = item.imdbId,
            ),
            libraryItem = item,
        )

        fun libraryEpisode(series: LibraryItem, episode: LibraryItem): PlaybackTarget {
            val season = episode.season
            val number = episode.episode
            val episodeLabel = if (season != null && number != null) "S%02dE%02d".format(season, number) else null
            return PlaybackTarget(
                title = episode.name,
                subtitle = listOfNotNull(series.name, episodeLabel).joinToString(" · ").ifEmpty { null },
                posterUrl = episode.imageUrl ?: series.imageUrl,
                backdropUrl = series.backdropUrl ?: episode.backdropUrl,
                imageHeaders = if (episode.imageUrl != null) episode.imageHeaders else series.imageHeaders,
                query = TitleQuery(
                    title = episode.seriesName ?: series.name,
                    year = series.year,
                    isEpisode = true,
                    season = season,
                    episode = number,
                    tmdbId = series.tmdbId ?: episode.tmdbId,
                    imdbId = series.imdbId ?: episode.imdbId,
                ),
                libraryItem = episode,
            )
        }

        /** Een film uit de videotheek van een IPTV-provider: de bronzoeker zoekt hem bij die provider. */
        fun iptvFilm(film: com.veyra.windows.data.iptv.IptvFilm): PlaybackTarget = PlaybackTarget(
            title = film.title,
            subtitle = listOfNotNull(film.year?.toString(), "Film", film.providerName).joinToString(" · ").ifEmpty { null },
            posterUrl = film.poster,
            query = TitleQuery(title = film.title, year = film.year, tmdbId = film.tmdbId),
        )

        /** Een serie uit de seriebibliotheek van een IPTV-provider, voor de bronzoeker. */
        fun iptvSeries(show: com.veyra.windows.data.iptv.IptvSeries): PlaybackTarget = PlaybackTarget(
            title = show.title,
            subtitle = listOfNotNull(show.year?.toString(), "Serie", show.providerName).joinToString(" · ").ifEmpty { null },
            posterUrl = show.poster,
            query = TitleQuery(title = show.title, year = show.year, isSeries = true, tmdbId = show.tmdbId),
        )

        fun catalogEpisode(catalog: CatalogItem, episode: LibraryItem): PlaybackTarget {
            val season = episode.season
            val number = episode.episode
            val episodeLabel = if (season != null && number != null) "S%02dE%02d".format(season, number) else null
            return PlaybackTarget(
                title = episode.name,
                subtitle = listOfNotNull(catalog.title, episodeLabel).joinToString(" · ").ifEmpty { null },
                posterUrl = episode.imageUrl ?: catalog.posterUrl(),
                backdropUrl = catalog.backdropUrl() ?: episode.backdropUrl,
                imageHeaders = episode.imageHeaders,
                query = TitleQuery(
                    title = episode.seriesName ?: catalog.title,
                    year = catalog.year?.toIntOrNull(),
                    isEpisode = true,
                    season = season,
                    episode = number,
                    tmdbId = catalog.id.toLong().takeIf { it > 0 },
                    imdbId = episode.imdbId,
                ),
                libraryItem = episode,
                originalLanguage = catalog.originalLanguage,
                genres = TasteRailRule.genreSlugs(catalog).distinct(),
                overview = catalog.overview,
            )
        }
    }
}
