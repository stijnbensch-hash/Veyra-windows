package com.veyra.windows.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.playback.NextEpisode
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.servers.LibraryItem
import com.veyra.windows.data.servers.TitleQuery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** De afleveringen van de serie waar de kijker nu in zit, voor "volgende aflevering" na het einde. */
internal data class SeriesContext(val series: LibraryItem, val episodes: List<LibraryItem>) {
    /** Of [request] een aflevering van deze serie is; de lijst kan nog van een andere serie zijn. */
    fun covers(request: PlaybackRequest): Boolean {
        if (!request.isEpisode) return false
        val known = series.tmdbId
        val playing = request.tmdbId
        return if (known != null && playing != null) known == playing else series.name.equals(request.queryTitle, ignoreCase = true)
    }
}

/**
 * De aflevering na [request], als titel om af te spelen. De lijst van de eigen server gaat voor; anders TMDB, zodat het ook
 * werkt vanuit "Verder kijken". Een aflevering die nog niet is uitgezonden telt niet.
 */
internal suspend fun followingEpisode(request: PlaybackRequest, context: SeriesContext?, client: TmdbClient): PlaybackTarget? {
    val season = request.season ?: return null
    val episode = request.episode ?: return null
    if (request.isLive) return null
    val known = context?.takeIf { it.covers(request) }
    val own = known?.takeIf { it.series.serverId.isNotEmpty() }?.let { NextEpisode.after(season, episode, it.episodes) }
    if (known != null && own != null) return PlaybackTarget.libraryEpisode(known.series, own).carrying(request)

    val series = request.tmdbId?.toInt()?.takeIf { it > 0 } ?: return null
    val next = NextEpisode.following(season, episode) { number ->
        try {
            client.seasonEpisodes(series, number)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
    } ?: return null
    return PlaybackTarget(
        title = next.name.ifBlank { "Aflevering ${next.number}" },
        subtitle = "${request.queryTitle} · S%02dE%02d".format(next.season, next.number),
        posterUrl = next.stillUrl ?: request.posterUrl,
        backdropUrl = request.backdropUrl,
        query = TitleQuery(
            title = request.queryTitle,
            year = request.year,
            isEpisode = true,
            season = next.season,
            episode = next.number,
            tmdbId = request.tmdbId,
            // Een eigen server geeft soms het nummer van de aflevering zelf; alleen dat van de serie hoort bij de volgende.
            imdbId = request.imdbId?.takeIf { it == known?.series?.imdbId },
        ),
    ).carrying(request)
}

private fun PlaybackTarget.carrying(request: PlaybackRequest): PlaybackTarget =
    copy(originalLanguage = request.originalLanguage, genres = request.genres, overview = request.overview)

/**
 * Zoekt de bron van de volgende aflevering terwijl de huidige nog in beeld is (Apple: `NextEpisodeSourceResolver`). Eén
 * zoekopdracht per aflevering: wie doorklikt, krijgt het antwoord dat al onderweg was.
 */
internal class NextEpisodeHandoff(private val scope: CoroutineScope) {
    /** Er is doorgeklikt en er is nog geen bron. */
    var finding by mutableStateOf(false)
        private set

    private var contentId: String? = null
    private var search: Deferred<PlaybackRequest?>? = null
    private var waiting: Job? = null

    fun prepare(current: PlaybackRequest, find: suspend () -> PlaybackRequest?) {
        if (contentId == current.contentId && search != null) return
        search?.cancel()
        contentId = current.contentId
        search = scope.async {
            try {
                find()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    }

    /** [done] krijgt de volgende aflevering met haar bron, of `null` als dezelfde bron er niet is of te lang duurt. */
    fun advance(current: PlaybackRequest, find: suspend () -> PlaybackRequest?, done: (PlaybackRequest?) -> Unit) {
        if (finding) return
        prepare(current, find)
        val running = search ?: return
        finding = true
        waiting = scope.launch {
            val found = withTimeoutOrNull(NextEpisode.SEARCH_LIMIT_MS) { running.await() }
            reset()
            done(found)
        }
    }

    /** De speler is dicht: een antwoord dat nog komt mag niets meer openen. */
    fun cancel() {
        waiting?.cancel()
        reset()
    }

    private fun reset() {
        search?.cancel()
        search = null
        contentId = null
        waiting = null
        finding = false
    }
}
