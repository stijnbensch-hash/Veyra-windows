package com.veyra.windows.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * De bestemmingen van de zijbalk, in dezelfde volgorde als Apple's `ContentView` (iPad/Mac):
 * Home, Veyra Now, Films, Series, Favorieten, Geschiedenis, Kijklijst, Zoeken, Live, Sport, Instellingen,
 * met daaronder de acties Muziek, Podcasts, Vraag Veyra en Verras me.
 */
enum class VeyraDestination(val title: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Now("Veyra Now", Icons.Filled.Explore),
    Movies("Films", Icons.Filled.Movie),
    Series("Series", Icons.Filled.Tv),
    Library("Bibliotheek", Icons.Filled.VideoLibrary),
    Favorites("Favorieten", Icons.Filled.Favorite),
    History("Geschiedenis", Icons.Filled.History),
    Watchlist("Kijklijst", Icons.Filled.Bookmark),
    Search("Zoeken", Icons.Filled.Search),
    Live("Live TV", Icons.Filled.LiveTv),
    Sports("Sport", Icons.Filled.EmojiEvents),
    Collections("Collecties", Icons.Filled.CollectionsBookmark),
    Trakt("Trakt", Icons.Filled.Sync),
    Simkl("Simkl", Icons.Filled.CheckCircle),
    Social("Sociaal", Icons.Filled.Group),
    Music("Muziek", Icons.Filled.MusicNote),
    Podcasts("Podcasts", Icons.Filled.Headphones),
    Ask("Vraag Veyra", Icons.Filled.Chat),
    Surprise("Verras me", Icons.Filled.AutoAwesome),
    Settings("Instellingen", Icons.Filled.Settings),
}

/**
 * De extra Windows-pagina's die niet in de zijbalk staan (Apple kent alleen de negen hierboven).
 * Ze zijn bereikbaar via Instellingen → Meer en via de Ctrl-sneltoetsen. Trakt, Simkl en Sociaal
 * (Kronix) hebben daarnaast hun eigen instellingenpagina.
 */
val MoreDestinations = listOf(
    VeyraDestination.Now,
    VeyraDestination.Watchlist,
    VeyraDestination.Library,
    VeyraDestination.Collections,
    VeyraDestination.Trakt,
    VeyraDestination.Simkl,
    VeyraDestination.Social,
)

val VeyraDestination.placeholderMessage: String
    get() = when (this) {
        VeyraDestination.Live ->
            "Live tv staat op het scherm Live zelf."
        VeyraDestination.Music ->
            "Muziek en muziekvideo's staan op het scherm Muziekvideo's zelf."
        VeyraDestination.Ask ->
            "Vraag Veyra staat op het scherm Vraag Veyra zelf."
        VeyraDestination.Surprise ->
            "Verras me staat op het scherm Verras me zelf."
        VeyraDestination.Trakt ->
            "Trakt staat op het scherm Trakt zelf."
        VeyraDestination.Simkl ->
            "Simkl staat op het scherm Simkl zelf."
        VeyraDestination.Social ->
            "Delen met Kronix staat op het scherm Sociaal zelf."
        else -> "Deze pagina volgt in een latere reeks."
    }
