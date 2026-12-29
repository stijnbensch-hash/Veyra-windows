package com.veyra.windows.data.playback

/**
 * Onthoudt binnen één afspeelsessie dat de kijker de ondertitels zelf uit zette (Apple:
 * `VeyraNativeSubtitleHost.userTurnedSubtitlesOff`, 25 december 2026). Een automatisch gestarte
 * volgende aflevering of een herlaadbeurt zet dan geen ondertitel meer aan; alleen een spoor dat
 * de kijker zelf kiest (of een gedownloade ondertitel) draait dat terug. De stand valt weg zodra
 * de speler dichtgaat.
 */
data class SubtitleSessionState(val userTurnedOff: Boolean = false) {
    /** Mag de speler na het laden zelf een ondertitel kiezen? */
    fun shouldAutoSelect(): Boolean = !userTurnedOff

    /** De kijker koos een ingebakken of online ondertitel: de speler mag weer automatisch kiezen. */
    fun afterUserChoice(): SubtitleSessionState = copy(userTurnedOff = false)

    /** De kijker koos "Uit": die keuze houdt de rest van de sessie stand. */
    fun afterUserTurnedOff(): SubtitleSessionState = copy(userTurnedOff = true)
}
