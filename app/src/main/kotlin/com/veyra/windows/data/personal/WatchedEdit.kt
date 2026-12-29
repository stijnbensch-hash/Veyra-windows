package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.SeriesSeason
import com.veyra.windows.data.kronix.KronixController
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.playback.WatchProgressStore
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.trakt.TraktTitle
import com.veyra.windows.data.trakt.WatchedShowDetails

/**
 * "Markeer als bekeken" / "Markeer als niet bekeken" en "Voortgang resetten" buiten de titelpagina
 * (Apple: `traktMarkWatchedMenu` in `VeyraWatchedBadge.swift` en `VeyraProgressReset.swift`): dezelfde
 * schrijfacties als de oogknop en de herstelknop van `DetailActionRow`, zodat een kaart in een raster
 * (Kijklijst, Films, Series) dezelfde stand zet als de titelpagina. De aanroeper geeft na afloop een
 * teken (`onPersonalChange`) zodat elk scherm bijtekent.
 */
object WatchedEdit {
    fun contentId(item: CatalogItem): String? = TitleKey.contentId(TitleKey.of(item))

    /**
     * Afleveringen die Trakt als bekeken kent voor deze serie (en optioneel dit seizoen), als
     * content-id's. Apple's `KronixWatchWriter` haalt ze uit `TraktStore.watchedPositions`, zodat
     * "niet bekeken" ook op Kronix een wissing krijgt voor afleveringen die alleen daar bekend zijn.
     * Specials (seizoen 0) tellen niet mee, net als bij "bekeken" markeren.
     */
    fun traktWatchedEpisodeIds(seriesId: Long, season: Int?, details: WatchedShowDetails?): List<String> {
        if (seriesId <= 0 || details == null) return emptyList()
        return details.episodes
            .filter { it.show == seriesId && it.season > 0 && (season == null || it.season == season) }
            .map { "tmdb:tv:$seriesId:${it.season}:${it.number}" }
            .distinct()
    }

    /** Dezelfde stand als `WatchedToggleButton` op de titelpagina: geschiedenis of eigen voortgang. */
    fun isWatched(item: CatalogItem, history: WatchHistoryStore, progressStore: WatchProgressStore?): Boolean {
        if (item.id <= 0) return false
        val contentId = contentId(item)
        return when (item.kind) {
            MediaKind.Movie ->
                (contentId != null && history.isWatched(contentId)) ||
                    (contentId?.let { progressStore?.isWatched(it) } == true)
            MediaKind.Series -> {
                val seriesId = item.id.toLong().takeIf { it > 0 } ?: return false
                history.isWatched("tmdb:tv:$seriesId") ||
                    progressStore?.all()?.any { it.tmdbId == seriesId && it.isEpisode && it.finished } == true
            }
        }
    }

    /**
     * Is er een hervatpunt om te resetten? Apple's `VeyraProgressReset.canReset` kent alleen films en
     * losse afleveringen; een kaart in een raster is een film of een hele serie, dus alleen films.
     * Dezelfde regel als `DetailActionRow`: eigen voortgang (vanaf 3% bekeken, niet afgekeken) of een
     * Trakt-afspeelpunt.
     */
    fun canResetProgress(item: CatalogItem, progressStore: WatchProgressStore?, trakt: TraktController?): Boolean {
        if (item.kind != MediaKind.Movie) return false
        val contentId = contentId(item) ?: return false
        val local = progressStore?.entry(contentId)?.takeIf { entry ->
            !entry.finished && (entry.positionSeconds > 0.0 || (entry.remotePercent ?: 0.0) > 0.0)
        }
        if (local != null) return true
        return traktPlaybackId(item, trakt) != null
    }

    fun traktPlaybackId(item: CatalogItem, trakt: TraktController?): Long? =
        trakt?.library?.continueWatching.orEmpty().firstOrNull { title ->
            title.isMovie && item.id > 0 && title.tmdbId == item.id.toLong() && title.playbackId != null
        }?.playbackId

    /** Zet het hervatpunt van een film terug: lokaal weg en, als Trakt er een kent, ook daar (Apple: `VeyraProgressReset.reset`). */
    suspend fun resetProgress(item: CatalogItem, progressStore: WatchProgressStore?, trakt: TraktController?) {
        if (item.kind != MediaKind.Movie) return
        contentId(item)?.let { progressStore?.forget(it) }
        val playback = traktPlaybackId(item, trakt)
        if (playback != null && trakt != null) trakt.removePlaybackItem(playback)
    }

    /**
     * Zet "bekeken" of "niet bekeken" voor een film of een hele serie, precies zoals de oogknop van de
     * titelpagina: een film krijgt een kijkbeurt en een afgekeken voortgangsregel; een serie krijgt per
     * uitgezonden aflevering een regel en een kijkbeurt (Apple: "bekeken" voor een serie is de hele
     * serie). Met Kronix of Trakt gekoppeld gaat de wijziging ook daarheen. Geeft terug of er iets
     * gedaan is (zonder seizoenen kan een serie niet als bekeken gemarkeerd worden).
     */
    suspend fun setWatched(
        item: CatalogItem,
        mark: Boolean,
        seasons: List<SeriesSeason>,
        history: WatchHistoryStore,
        progressStore: WatchProgressStore?,
        trakt: TraktController? = null,
        kronix: KronixController? = null,
    ): Boolean {
        if (item.id <= 0) return false
        val isMovie = item.kind == MediaKind.Movie
        val seriesId = item.id.toLong().takeIf { it > 0 }
        val contentId = contentId(item)
        val seriesContentId = seriesId?.let { "tmdb:tv:$it" }
        val stamp = System.currentTimeMillis()
        val year = item.year?.trim()?.take(4)?.toIntOrNull()
        val tmdbId = item.id.toLong().takeIf { it > 0 }
        when {
            isMovie && contentId != null -> {
                if (mark) {
                    history.merge(
                        listOf(
                            WatchEvent(
                                id = "watched:$contentId:$stamp",
                                contentId = contentId,
                                title = item.title,
                                kind = "movie",
                                startedAt = stamp,
                                completed = true,
                                source = WatchEvent.SOURCE_LOCAL,
                            ),
                        ),
                    )
                    progressStore?.markWatched(
                        contentId = contentId,
                        kind = "movie",
                        title = item.title,
                        queryTitle = item.title,
                        year = year,
                        tmdbId = tmdbId,
                        imdbId = item.imdbId,
                        posterUrl = item.posterUrl(),
                        backdropUrl = item.backdropUrl(),
                    )
                } else {
                    val removed = history.removeContentAndEpisodes(contentId)
                    progressStore?.forget(contentId)
                    // "Niet bekeken" gaat ook naar Kronix als wissing (Apple: `KronixWatchWriter` +
                    // `KronixHistorySync`), anders komt de titel bij de volgende ronde terug.
                    if (kronix?.linked == true) kronix.onUnwatched(listOf(contentId) + removed)
                }
            }
            item.kind == MediaKind.Series && seriesId != null -> {
                if (mark) {
                    val events = ArrayList<WatchEvent>()
                    progressStore?.let { store ->
                        for (season in seasons.filter { it.number > 0 && it.episodeCount > 0 }) {
                            for (number in 1..season.episodeCount) {
                                val episodeId = PlaybackRequest.contentId(seriesId, true, season.number, number, null)
                                store.markWatched(
                                    contentId = episodeId,
                                    kind = "episode",
                                    title = "Aflevering $number",
                                    seriesTitle = item.title,
                                    queryTitle = item.title,
                                    season = season.number,
                                    episode = number,
                                    year = year,
                                    tmdbId = seriesId,
                                    posterUrl = item.posterUrl(),
                                    backdropUrl = item.backdropUrl(),
                                )
                                // Ook als kijkbeurt in de geschiedenis, zodat Kronix (en Trakt) de
                                // gemarkeerde afleveringen van deze pc meekrijgen.
                                events += WatchEvent(
                                    id = "watched:$episodeId:$stamp",
                                    contentId = episodeId,
                                    title = "Aflevering $number",
                                    kind = "episode",
                                    seriesTitle = item.title,
                                    season = season.number,
                                    episode = number,
                                    startedAt = stamp,
                                    completed = true,
                                    source = WatchEvent.SOURCE_LOCAL,
                                )
                            }
                        }
                    }
                    if (events.isNotEmpty()) history.merge(events)
                } else {
                    // Eerst ophalen wat als bekeken bekend stond: daarna is het uit voortgang en
                    // geschiedenis weg, maar Kronix moet de wissingen nog krijgen.
                    val known = progressStore?.finishedEpisodeIds(seriesId).orEmpty()
                    val traktKnown = traktWatchedEpisodeIds(seriesId, null, trakt?.library?.watchedDetails)
                    progressStore?.forgetSeriesEpisodes(seriesId)
                    val removed = seriesContentId?.let { history.removeContentAndEpisodes(it) }.orEmpty()
                    val prefix = "tmdb:tv:$seriesId:"
                    if (kronix?.linked == true) {
                        kronix.onUnwatched((removed + known + traktKnown).filter { it.startsWith(prefix) }.distinct())
                    }
                }
            }
            else -> return false
        }
        // Wat je net als bekeken markeerde gaat als kijkbeurt(en) de wachtrij in; een ronde stuurt ze
        // door (Apple: de kijkbeurt in `VeyraWatchHistory` met Kronix aan).
        if (mark && kronix?.linked == true) kronix.onWatchStopped()
        if (trakt?.linked == true && trakt.configured && tmdbId != null) {
            val title = TraktTitle(
                kind = if (isMovie) "movie" else "show",
                title = item.title,
                year = year,
                tmdbId = tmdbId,
            )
            trakt.markWatched(title, mark)
        }
        return true
    }

    /**
     * "Markeer seizoen N als bekeken / niet bekeken" (Apple: `VeyraSeasonWatch.setWatched` +
     * `VeyraLocalWatchWriter.markSeason`): dezelfde schrijfacties als [setWatched], maar beperkt
     * tot de afleveringen van dit seizoen. Alleen al uitgezonden afleveringen ([episodes]);
     * specials (seizoen 0) doen niet mee. Met Trakt gaat het seizoen in één verzoek mee.
     */
    suspend fun setSeasonWatched(
        item: CatalogItem,
        season: Int,
        episodes: List<Int>,
        mark: Boolean,
        history: WatchHistoryStore,
        progressStore: WatchProgressStore?,
        trakt: TraktController? = null,
        kronix: KronixController? = null,
    ): Boolean {
        if (item.id <= 0 || item.kind != MediaKind.Series || season <= 0) return false
        val seriesId = item.id.toLong()
        val seriesContentId = "tmdb:tv:$seriesId"
        val stamp = System.currentTimeMillis()
        val year = item.year?.trim()?.take(4)?.toIntOrNull()
        val numbers = episodes.filter { it > 0 }.distinct().sorted()
        if (mark) {
            if (numbers.isEmpty()) return false
            val events = ArrayList<WatchEvent>()
            progressStore?.let { store ->
                for (number in numbers) {
                    val episodeId = PlaybackRequest.contentId(seriesId, true, season, number, null)
                    store.markWatched(
                        contentId = episodeId,
                        kind = "episode",
                        title = "Aflevering $number",
                        seriesTitle = item.title,
                        queryTitle = item.title,
                        season = season,
                        episode = number,
                        year = year,
                        tmdbId = seriesId,
                        posterUrl = item.posterUrl(),
                        backdropUrl = item.backdropUrl(),
                    )
                    if (!history.isWatched(episodeId)) {
                        events += WatchEvent(
                            id = "watched:$episodeId:$stamp",
                            contentId = episodeId,
                            title = "Aflevering $number",
                            kind = "episode",
                            seriesTitle = item.title,
                            season = season,
                            episode = number,
                            startedAt = stamp,
                            completed = true,
                            source = WatchEvent.SOURCE_LOCAL,
                        )
                    }
                }
            }
            if (events.isNotEmpty()) history.merge(events)
            if (kronix?.linked == true) kronix.onWatchStopped()
        } else {
            val known = progressStore?.finishedEpisodeIds(seriesId, season).orEmpty()
            val traktKnown = traktWatchedEpisodeIds(seriesId, season, trakt?.library?.watchedDetails)
            progressStore?.forgetSeasonEpisodes(seriesId, season)
            val removed = history.removeSeasonEpisodes(seriesContentId, season)
            val prefix = "$seriesContentId:$season:"
            if (kronix?.linked == true) {
                kronix.onUnwatched((removed + known + traktKnown).filter { it.startsWith(prefix) }.distinct())
            }
        }
        if (trakt?.linked == true && trakt.configured) {
            trakt.markSeasonWatched(seriesId, season, mark)
        }
        return true
    }
}
