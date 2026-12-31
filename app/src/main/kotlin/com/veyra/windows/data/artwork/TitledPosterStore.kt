package com.veyra.windows.data.artwork

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.ImageStore
import com.veyra.windows.data.PosterRatingSource
import com.veyra.windows.data.kronix.KronixConfiguration
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.concurrent.ConcurrentHashMap

/**
 * De poster met het titellogo erop (Apple: `VeyraTitledPoster`, 31 december 2026, `291637fc`).
 * Kronix levert één beeld waarop logo, genre en cijfer al op hun plek staan
 * (`/art/bp/movie-278-gr-tm-nl.webp`). Alleen met Kronix gekoppeld, en alleen voor een titel met
 * een TMDB-nummer; zonder koppeling of voor een titel die Kronix niet heeft, toont de kaart de
 * gewone poster met de badge erop en de titel eronder.
 */
data class TitledPoster(val name: String, val url: String) {
    companion object {
        /** `null` als er voor deze kaart niets te vragen valt. */
        fun request(
            tmdbId: Int?,
            isMovie: Boolean,
            genre: Boolean,
            rating: Boolean,
            age: Boolean,
            source: PosterRatingSource,
        ): TitledPoster? {
            if (tmdbId == null || tmdbId <= 0 || !TitledPosterStore.active) return null
            val name = name(tmdbId, isMovie, genre, rating, age, source, "nl")
            if (TitledPosterStore.isUnavailable(name)) return null
            return TitledPoster(name, TitledPosterStore.baseURL + "/art/bp/$name.webp")
        }

        /** De naam zoals de server hem kent: "movie-278-gr-tm-nl". */
        fun name(
            tmdbId: Int,
            isMovie: Boolean,
            genre: Boolean,
            rating: Boolean,
            age: Boolean,
            source: PosterRatingSource,
            language: String,
        ): String {
            var line = (if (genre) "g" else "") + (if (rating) "r" else "")
            if (line.isEmpty()) line = "n"
            if (age) line += "a"
            return "${if (isMovie) "movie" else "tv"}-$tmdbId-$line-${code(source)}-${tag(language)}"
        }

        private fun code(source: PosterRatingSource): String = when (source) {
            PosterRatingSource.TMDB -> "tm"
            PosterRatingSource.IMDb -> "im"
            PosterRatingSource.Tomatometer -> "rt"
            PosterRatingSource.Metacritic -> "mc"
            PosterRatingSource.Letterboxd -> "lb"
            PosterRatingSource.Popcornmeter -> "avg"
        }

        private fun tag(language: String): String {
            val parts = language.lowercase().split('-', '_')
            val first = parts.firstOrNull() ?: return "en"
            if (first.length != 2 || !first.all { it.isLetter() }) return "en"
            if (first == "pt" && parts.size > 1 && (parts[1] == "br" || parts[1] == "pt")) return "$first-${parts[1]}"
            return first
        }
    }
}

/**
 * Onthoudt welke posters met logo er zijn en welke net niet (Apple: `VeyraTitledPosterStore`).
 * Een raster vraagt zo een titel die Kronix niet heeft niet telkens opnieuw. [active] en [baseURL]
 * volgen de Kronix-koppeling (zie `VeyraRoot`).
 */
object TitledPosterStore {
    /** Zo lang blijft "Kronix heeft hem niet" staan. */
    private const val MISSING_FOR_MS = 30 * 60 * 1000L
    private const val FAILURE_LIMIT = 3
    private const val PAUSE_MS = 3 * 60 * 1000L

    var active by mutableStateOf(false)
        private set

    var baseURL by mutableStateOf(KronixConfiguration.baseURL.trimEnd('/'))
        private set

    private val known = mutableStateMapOf<String, Boolean>()
    private val missing = ConcurrentHashMap<String, Long>()
    @Volatile
    private var failures = 0
    @Volatile
    private var pausedUntil = 0L
    private val lock = Any()

    fun configure(active: Boolean, baseURL: String) {
        this.active = active
        this.baseURL = baseURL.trimEnd('/')
    }

    fun isKnown(name: String): Boolean = known[name] == true

    fun isUnavailable(name: String): Boolean {
        if (known[name] == true) return false
        val now = System.currentTimeMillis()
        if (now < pausedUntil) return true
        val until = missing[name] ?: return false
        return now < until
    }

    /** Laadt de poster in de beeldcache en zegt of hij er is. */
    suspend fun load(poster: TitledPoster): Boolean {
        val image = ImageStore.load(poster.url)
        if (image != null) {
            noteLoaded(poster)
            return true
        }
        // Een kaart die wegscrolt krijgt ook geen beeld terug; dat is geen afgekeurde poster.
        currentCoroutineContext().ensureActive()
        noteFailed(poster.name, unanswered = ImageStore.wasUnanswered(poster.url))
        return false
    }

    private fun noteLoaded(poster: TitledPoster) {
        synchronized(lock) {
            failures = 0
            missing.remove(poster.name)
        }
        known[poster.name] = true
    }

    /**
     * Een antwoord zonder beeld zegt iets over deze titel; geen antwoord zegt iets over Kronix (Apple: `noteFailed`). Alleen
     * het tweede telt mee voor de pauze, anders zetten drie titels die Kronix niet heeft alle posters met logo uit.
     */
    internal fun noteFailed(name: String, unanswered: Boolean) {
        val now = System.currentTimeMillis()
        missing[name] = now + MISSING_FOR_MS
        known.remove(name)
        synchronized(lock) {
            if (!unanswered) {
                failures = 0
                return
            }
            failures += 1
            if (failures >= FAILURE_LIMIT) {
                failures = 0
                missing.clear()
                pausedUntil = now + PAUSE_MS
            }
        }
    }

    fun clear() {
        known.clear()
        missing.clear()
        synchronized(lock) {
            failures = 0
            pausedUntil = 0L
        }
    }
}
