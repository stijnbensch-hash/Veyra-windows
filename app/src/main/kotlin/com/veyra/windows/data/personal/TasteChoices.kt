package com.veyra.windows.data.personal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Je eigen genrekeuze voor Veyra Now (Apple: `VeyraTasteChoices`). Zonder kijkgeschiedenis leert
 * Veyra Now van deze genres; met geschiedenis blijven ze licht meetellen. Maximaal vijf, opgeslagen
 * in `settings.json` (`AppSettings.tasteGenres`).
 */
object TasteChoices {
    const val maxChoices = 5

    /** TMDB-slugs met hun Nederlandse naam, in dezelfde volgorde als Apple's `available`. */
    val available: List<Pair<String, String>> = listOf(
        "action" to "Actie",
        "adventure" to "Avontuur",
        "animation" to "Animatie",
        "comedy" to "Komedie",
        "crime" to "Misdaad",
        "documentary" to "Documentaire",
        "drama" to "Drama",
        "family" to "Familie",
        "fantasy" to "Fantasie",
        "history" to "Geschiedenis",
        "horror" to "Horror",
        "mystery" to "Mysterie",
        "romance" to "Romantiek",
        "science-fiction" to "Sciencefiction",
        "thriller" to "Thriller",
        "war" to "Oorlog",
        "western" to "Western",
    )

    val availableSlugs: List<String> = available.map { it.first }

    var genres by mutableStateOf(emptyList<String>())
        private set

    fun label(slug: String): String = available.firstOrNull { it.first == slug }?.second ?: slug

    fun configure(chosen: List<String>) {
        val clean = normalize(chosen)
        if (clean != genres) genres = clean
    }

    /** Alleen bekende slugs, zonder dubbele, in de volgorde van [available], maximaal [maxChoices]. */
    fun normalize(chosen: List<String>): List<String> =
        availableSlugs.filter { it in chosen }.take(maxChoices)

    /**
     * Zet een genre aan of uit. Geeft `null` als het maximum van vijf is bereikt, anders de nieuwe
     * lijst. Apple's `toggle` weigert de zesde keuze met `false`.
     */
    fun toggling(slug: String, current: List<String> = genres): List<String>? {
        val clean = normalize(current)
        if (slug in clean) return clean - slug
        if (slug !in availableSlugs || clean.size >= maxChoices) return null
        return normalize(clean + slug)
    }
}
