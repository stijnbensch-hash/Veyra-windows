package com.veyra.windows.data.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Welke beoordelingsbronnen Veyra toont (Apple: `MetadataRatingProvider` + Instellingen >
 * Metadata > Ratings): IMDb, TMDB, Rotten Tomatoes, Metacritic, Trakt, Popcornmeter, Letterboxd
 * en MyAnimeList. Standaard staan ze allemaal aan, zoals bij Apple.
 */
enum class RatingSource(val key: String, val label: String) {
    IMDb("imdb", "IMDb"),
    TMDB("tmdb", "TMDB"),
    Tomatometer("tomatometer", "Rotten Tomatoes"),
    Metacritic("metacritic", "Metacritic"),
    Trakt("trakt", "Trakt"),
    Popcornmeter("popcornmeter", "Popcornmeter"),
    Letterboxd("letterboxd", "Letterboxd"),
    Mal("mal", "MyAnimeList"),
    ;

    companion object {
        val allKeys: Set<String> = entries.mapTo(LinkedHashSet()) { it.key }
    }
}

/** Eén plek voor de zichtbare beoordelingsbronnen, net als [VeyraClock]. */
object RatingVisibility {
    var enabled by mutableStateOf(RatingSource.allKeys)
        private set

    fun configure(keys: Set<String>) {
        enabled = keys
    }

    fun shows(source: RatingSource): Boolean = source.key in enabled
}
