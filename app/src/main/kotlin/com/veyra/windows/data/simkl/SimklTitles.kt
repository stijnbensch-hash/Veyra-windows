package com.veyra.windows.data.simkl

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import org.json.JSONObject

/**
 * De brug tussen een titel en Simkl (Apple: `SimklMediaItem`, Google TV: `SimklTitles`).
 * Simkl kent een titel aan zijn IMDb- of TMDB-id; de app stuurt wat hij heeft. Een Simkl-regel
 * wordt een gewone [CatalogItem] zodat de rest van de app hem kan tonen en openen.
 */
data class SimklRef(
    val isMovie: Boolean,
    val tmdbId: Long?,
    val imdbId: String?,
    val season: Int? = null,
    val number: Int? = null,
) {
    /** De ids die Simkl verwacht in een scrobble-body. */
    fun ids(): JSONObject {
        val ids = JSONObject()
        imdbId?.trim()?.takeIf { it.isNotEmpty() }?.let { ids.put("imdb", it) }
        tmdbId?.takeIf { it > 0 }?.let { ids.put("tmdb", it) }
        return ids
    }

    /** Een film kan altijd; een aflevering heeft de serie-ids plus seizoen en nummer nodig. */
    fun canScrobble(): Boolean {
        if (ids().length() == 0) return false
        if (isMovie) return true
        return season != null && number != null
    }
}

object SimklTitles {
    /** Het lichaam voor `POST /scrobble/{start,pause,stop}`, met het percentage erin. */
    fun scrobbleBody(ref: SimklRef, progress: Double): JSONObject? {
        if (!ref.canScrobble() || !progress.isFinite()) return null
        val bounded = progress.coerceIn(0.0, 100.0)
        return if (ref.isMovie) {
            JSONObject().put("movie", JSONObject().put("ids", ref.ids())).put("progress", bounded)
        } else {
            val season = ref.season ?: return null
            val number = ref.number ?: return null
            JSONObject()
                .put("show", JSONObject().put("ids", ref.ids()))
                .put("episode", JSONObject().put("season", season).put("number", number))
                .put("progress", bounded)
        }
    }

    fun posterUrl(poster: String?): String? {
        val name = poster?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return if (name.startsWith("http://") || name.startsWith("https://")) name else "https://simkl.in/posters/${name}_m.jpg"
    }

    /**
     * Een Simkl-regel als titel voor de app. De catalogus-id volgt uit het TMDB-id, zodat de
     * titelpagina achtergrond, omschrijving en afleveringen heeft. Zonder TMDB-id is de regel wel te
     * zien maar niet te openen; dan geeft dit `null` terug.
     */
    fun item(entry: SimklEntry): CatalogItem? {
        val media = entry.media ?: return null
        val tmdb = media.ids.tmdb?.takeIf { it > 0 } ?: return null
        return CatalogItem(
            id = tmdb.toInt(),
            kind = if (entry.isMovie) MediaKind.Movie else MediaKind.Series,
            title = media.title,
            overview = "",
            posterPath = null,
            backdropPath = null,
            year = media.year?.toString(),
            rating = null,
            imdbId = media.ids.imdb,
            posterUrlOverride = posterUrl(media.poster),
        )
    }
}
