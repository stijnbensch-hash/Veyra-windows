package com.veyra.windows.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * De bestemmingen van de zijbalk, in dezelfde volgorde als Apple's `ContentView` (iPad/Mac):
 * Home, Films, Series, Favorieten, Geschiedenis, Kijklijst, Zoeken, Live, Sport, Instellingen,
 * met daaronder de acties Muziek, Podcasts, Vraag Veyra en Verras me.
 */
enum class VeyraDestination(val title: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Movies("Films", Icons.Filled.Movie),
    Series("Series", Icons.Filled.Tv),
    Library("Bibliotheek", Icons.Filled.VideoLibrary),
    Favorites("Favorieten", Icons.Filled.Favorite),
    History("Geschiedenis", Icons.Filled.History),
    Watchlist("Kijklijst", Icons.Filled.Bookmark),
    Search("Zoeken", Icons.Filled.Search),
    Live("Live", Icons.Filled.LiveTv),
    Sports("Sport", Icons.Filled.EmojiEvents),
    Collections("Collecties", Icons.Filled.CollectionsBookmark),
    Music("Muziek", Icons.Filled.MusicNote),
    Podcasts("Podcasts", Icons.Filled.Headphones),
    Ask("Vraag Veyra", Icons.Filled.Chat),
    Surprise("Verras me", Icons.Filled.AutoAwesome),
    Settings("Instellingen", Icons.Filled.Settings),
}

val VeyraDestination.placeholderMessage: String
    get() = when (this) {
        VeyraDestination.Favorites ->
            "Je eigen favorieten met Trakt als tweede tab, en de sorteerknop erbij, volgen in reeks 4."
        VeyraDestination.History ->
            "Je kijkgeschiedenis per dag (met alles wat je keek, ook live tv) volgt in reeks 4."
        VeyraDestination.Watchlist ->
            "De kijklijst met Trakt-koppeling volgt in reeks 4."
        VeyraDestination.Live ->
            "De tv-gids, M3U/Xtream/XMLTV en live afspelen volgen in reeks 5."
        VeyraDestination.Sports ->
            "Competities, teams, wedstrijden en het sportmenu volgen in reeks 6."
        VeyraDestination.Collections ->
            "Eigen collecties en officiële filmreeksen volgen in reeks 4."
        VeyraDestination.Music ->
            "Muziek en muziekvideo's volgen in reeks 6."
        VeyraDestination.Podcasts ->
            "Podcasts volgen in reeks 6."
        VeyraDestination.Ask ->
            "Vraag Veyra en Verras me volgen in reeks 6, op het leermodel van je smaak."
        VeyraDestination.Surprise ->
            "Verras me volgt in reeks 6, op het leermodel van je smaak."
        else -> "Deze pagina volgt in een latere reeks."
    }
