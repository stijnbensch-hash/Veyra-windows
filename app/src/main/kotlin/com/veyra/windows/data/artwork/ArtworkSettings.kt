package com.veyra.windows.data.artwork

/**
 * Titelweergave en clearlogo-taalkeuze (Apple: `ArtworkSettings.swift`). "Automatisch" en
 * "ClearLogo indien beschikbaar" doen hetzelfde: een logo als er een is, anders de titeltekst.
 */
enum class ArtworkTitleDisplay(val label: String) {
    Automatic("Automatisch"),
    ClearLogoIfAvailable("ClearLogo indien beschikbaar"),
    AlwaysText("Altijd tekst"),
    ClearLogoPlusText("ClearLogo + tekst"),
}

/** Taalvoorkeur en terugvaltaal voor TMDB-clearlogo's (Apple: `ArtworkLanguageOption`). */
enum class ArtworkLanguage(val code: String, val label: String) {
    Dutch("nl", "Nederlands"),
    English("en", "Engels"),
}
