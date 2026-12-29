package com.veyra.windows.data.personal

import com.veyra.windows.data.kronix.KronixWatchedKeys
import com.veyra.windows.data.trakt.WatchedShowDetails

/**
 * De kijkstand van alle titels tezamen, uit drie bronnen zoals Apple's `TraktStore` +
 * `KronixWatchedMirror` + `VeyraLocalWatchStatus`:
 *
 * - de eigen kijkgeschiedenis ([WatchEvent]s in `history.json`);
 * - Trakt: bekeken films en per serie gezien/uitgezonden afleveringen (`WatchedShowDetails`);
 * - Kronix: `watched-keys` (bekeken titels, begonnen series en hoeveel afleveringen er nog open staan).
 *
 * De verzameling gedraagt zich als de oude `watchedKeys`-set (`"tmdb:movie:123"`), zodat schermen die
 * alleen tellen ("hoeveel films van deze collectie gezien") ongewijzigd blijven werken. Voor series
 * draagt [partial] het aantal resterende afleveringen (of `null` als dat aantal onbekend is: dan
 * toont de poster het compacte halve merkteken, net als Apple).
 */
class WatchedStatusKeys(
    private val watched: Set<String>,
    private val partial: Map<String, Int?>,
    /** Per serie (TMDB-id) gezien tegenover uitgezonden (Apple: `watchedEpisodes` / `airedEpisodes`). */
    private val episodes: Map<Long, Pair<Int, Int>> = emptyMap(),
) : Set<String> by watched {
    fun isWatchedKey(contentId: String): Boolean = contentId in watched

    fun hasPartialKey(contentId: String): Boolean = partial.containsKey(contentId)

    fun partialRemaining(contentId: String): Int? = partial[contentId]

    /**
     * De voortgangsbalk van een serie (Apple's `VeyraHomeGroups.continueProgress`): gezien plus het
     * stuk van de lopende aflevering, gedeeld door het aantal uitgezonden afleveringen. Zonder
     * bekende aantallen of bij een film blijft het de voortgang in de lopende aflevering zelf.
     */
    fun continueProgress(tmdbId: Long?, fraction: Float, isUpNext: Boolean = false): Float {
        val base = fraction.coerceIn(0f, 1f)
        // Apple's `VeyraHomeGroups.continueProgress`: bij "volgende aflevering nog niet begonnen"
        // telt het lopende stuk 0 (`item.isUpNext ? 0 : item.progress`).
        val played = if (isUpNext) 0f else base
        val id = tmdbId?.takeIf { it > 0 } ?: return base
        val (seen, aired) = episodes[id] ?: return base
        if (aired <= 0) return base
        return ((seen + played) / aired).coerceIn(0f, 1f)
    }

    override fun equals(other: Any?): Boolean = when (other) {
        is WatchedStatusKeys -> watched == other.watched && partial == other.partial && episodes == other.episodes
        is Set<*> -> watched == other
        else -> false
    }

    override fun hashCode(): Int = watched.hashCode()

    override fun toString(): String =
        "WatchedStatusKeys(watched=${watched.size}, partial=${partial.size}, episodes=${episodes.size})"
}

private val MOVIE_ID = Regex("^tmdb:movie:(\\d+)$")
private val SHOW_ID = Regex("^tmdb:tv:(\\d+)$")
private val EPISODE_ID = Regex("^tmdb:tv:(\\d+):(\\d+):(\\d+)$")

/**
 * Bouwt de kijkstand uit de eigen geschiedenis, Trakt en Kronix. Kronix gaat vóór Trakt en de
 * geschiedenis (Apple: `TraktStore.usesTraktShapedWatchState` + `applyKronixWatched`); Trakt en
 * Kronix kennen het aantal uitgezonden afleveringen en dus of een serie "Bekeken" is of nog
 * "N te gaan" heeft.
 */
fun buildWatchedStatus(
    events: List<WatchEvent>,
    traktMovies: Set<Long> = emptySet(),
    traktShows: WatchedShowDetails = WatchedShowDetails(emptyMap(), emptySet(), emptyMap()),
    kronix: KronixWatchedKeys = KronixWatchedKeys(),
): WatchedStatusKeys {
    val watched = HashSet<String>()
    val partial = HashMap<String, Int?>()
    val episodeCounts = HashMap<Long, Pair<Int, Int>>()

    fun markWatched(key: String) {
        watched += key
        partial.remove(key)
    }

    fun markPartial(key: String, remaining: Int?) {
        if (key in watched) return
        val current = partial[key]
        if (remaining != null) {
            partial[key] = remaining.coerceAtLeast(0)
        } else if (!partial.containsKey(key) && current == null) {
            partial[key] = null
        }
    }

    // Eigen kijkgeschiedenis: films en hele series die afgekeken zijn, en per serie de gezien
    // afleveringen (seizoen 0, de specials, telt nergens mee).
    val watchedEpisodes = HashMap<Long, MutableSet<Pair<Int, Int>>>()
    for (event in events) {
        if (!event.completed) continue
        val id = event.contentId
        MOVIE_ID.matchEntire(id)?.let {
            markWatched(id)
            return@let
        } ?: SHOW_ID.matchEntire(id)?.let {
            markWatched(id)
            return@let
        }
        val episode = EPISODE_ID.matchEntire(id) ?: continue
        val showId = episode.groupValues[1].toLongOrNull()?.takeIf { it > 0 } ?: continue
        val season = episode.groupValues[2].toIntOrNull()?.takeIf { it > 0 } ?: continue
        val number = episode.groupValues[3].toIntOrNull()?.takeIf { it > 0 } ?: continue
        watchedEpisodes.getOrPut(showId) { HashSet() } += season to number
    }

    // Trakt: bekeken films.
    for (id in traktMovies) {
        if (id > 0) markWatched("tmdb:movie:$id")
    }

    // Trakt: per serie gezien tegenover uitgezonden.
    val traktIds = HashSet<Long>()
    traktIds += traktShows.counts.keys
    traktIds += traktShows.totals.keys
    for (id in traktIds) {
        if (id <= 0) continue
        val key = "tmdb:tv:$id"
        val count = traktShows.counts[id] ?: 0
        val total = traktShows.totals[id]
        if (total != null && total > 0) episodeCounts[id] = count.coerceAtLeast(0) to total
        when {
            count > 0 && total != null && total > 0 && count >= total -> markWatched(key)
            total != null && total > count && count > 0 -> markPartial(key, total - count)
            count > 0 && (total == null || total <= 0) -> markPartial(key, null)
        }
    }

    // Wat je hier zelf keek: een serie waarvan je afleveringen zag krijgt een half merkteken
    // (of "N te gaan" als Trakt het totaal kent). Specials tellen niet mee.
    for ((id, episodes) in watchedEpisodes) {
        val key = "tmdb:tv:$id"
        val total = traktShows.totals[id]
        // Eigen gezien afleveringen vullen de telling aan als ze meer weten dan wat Trakt meldde.
        if (total != null && total > 0) {
            val seen = maxOf(episodes.size, episodeCounts[id]?.first ?: 0)
            episodeCounts[id] = seen to total
        }
        if (key in watched) continue
        when {
            total != null && total > 0 && episodes.size >= total -> markWatched(key)
            total != null && total > episodes.size -> markPartial(key, total - episodes.size)
            else -> markPartial(key, null)
        }
    }

    // Kronix gaat vóór (Apple: `TraktStore.usesTraktShapedWatchState` + `applyKronixWatched`):
    // zodra Kronix actief is, komt de kijkstand uit Kronix en niet uit Trakt of de eigen
    // geschiedenis. Voor elke titel of serie waar Kronix iets over zegt, bepaalt Kronix dus de
    // stand en het aantal openstaande afleveringen; Trakt en de geschiedenis wijken daarvoor.
    val kronixKeys = LinkedHashSet<String>()
    kronixKeys += kronix.titles
    kronixKeys += kronix.started
    kronixKeys += kronix.left.keys
    for (key in kronixKeys) {
        val isShow = SHOW_ID.matches(key)
        if (!isShow && !key.startsWith("tmdb:movie:")) continue
        if (!isShow) {
            markWatched(key)
            continue
        }
        val id = SHOW_ID.matchEntire(key)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 } ?: continue
        val left = kronix.left[key]
        val fullyWatched = key in kronix.titles || (left != null && left <= 0)
        // Wat er gezien is: de eigen geschiedenis telt (Apple's `KronixWatchedMirror.build` rekent
        // uit de kijkbeurten); alleen zonder eigen afleveringen valt het terug op Trakt's telling.
        val seen = watchedEpisodes[id]?.size?.takeIf { it > 0 } ?: (episodeCounts[id]?.first ?: 0)
        if (fullyWatched) {
            markWatched(key)
            if (seen > 0) episodeCounts[id] = seen to seen else episodeCounts.remove(id)
            continue
        }
        // Kronix zegt dat de serie nog niet af is: dat gaat vóór een Trakt- of lokale "bekeken".
        watched.remove(key)
        partial[key] = left?.takeIf { it > 0 }
        // Het aantal uitgezonden afleveringen uit Kronix' openstaande afleveringen plus wat er
        // gezien is: Apple's `KronixWatchedMirror.build` rekent `aired = watched + left`. Zonder
        // openstaande afleveringen geen telling.
        if (left != null && left > 0 && seen > 0) {
            episodeCounts[id] = seen to (seen + left)
        } else {
            episodeCounts.remove(id)
        }
    }

    return WatchedStatusKeys(watched, partial, episodeCounts)
}
