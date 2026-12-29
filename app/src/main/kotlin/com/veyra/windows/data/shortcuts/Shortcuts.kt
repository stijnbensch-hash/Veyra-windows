package com.veyra.windows.data.shortcuts

/**
 * De sneltoetsen van Veyra voor Windows (muis en toetsenbord in plaats van een afstandsbediening).
 * Dezelfde lijst staat in Instellingen > Sneltoetsen.
 */
enum class VeyraShortcut(val keys: String, val label: String) {
    Search("Ctrl+F", "Zoeken"),
    Home("Ctrl+1", "Home"),
    Now("Ctrl+2", "Veyra Now"),
    Movies("Ctrl+3", "Films"),
    Series("Ctrl+4", "Series"),
    Library("Ctrl+5", "Bibliotheek"),
    Collections("Ctrl+6", "Collecties"),
    Favorites("Ctrl+7", "Favorieten"),
    Watchlist("Ctrl+8", "Kijklijst"),
    History("Ctrl+9", "Geschiedenis"),
    LiveTv("Ctrl+L", "Live tv"),
    Sports("Ctrl+Shift+S", "Sport"),
    Settings("Ctrl+,", "Instellingen"),
    Lock("Ctrl+Shift+L", "Nu vergrendelen"),
    Back("Alt+Links of Esc", "Terug"),
    Fullscreen("F11 of Alt+Enter", "Volledig scherm"),
}
