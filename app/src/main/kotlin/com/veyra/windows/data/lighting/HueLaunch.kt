package com.veyra.windows.data.lighting

/**
 * De regels voor "Lampen aan bij openen, uit bij sluiten" (Apple: `HueLightStore.turnsOnAtLaunch`, Google TV:
 * `lighting/HueLaunch.kt`), puur zodat de voorwaarden en het samenvallen van twee tikken te controleren zijn.
 */
object HueLaunch {
    /** Hoe lang een tweede dezelfde schakeling na de eerste wordt overgeslagen (Apple: `switchCoalescingWindow`). */
    const val COALESCING_MILLIS = 3_000L

    /** Doet de keuze mee, en is er een koppeling? Zonder alle drie raakt de app de lampen niet aan. */
    fun eligible(enabled: Boolean, turnsOnAtLaunch: Boolean, paired: Boolean): Boolean =
        enabled && turnsOnAtLaunch && paired

    /**
     * Mag er nu een schakeling naar de bridge? Een tweede keer dezelfde richting binnen het venster niet; een andere
     * richting altijd, en na het venster altijd.
     */
    fun shouldSwitch(on: Boolean, lastOn: Boolean?, lastAt: Long, now: Long): Boolean {
        if (lastOn != on) return true
        if (now < lastAt) return true
        return now - lastAt >= COALESCING_MILLIS
    }
}

/**
 * Het ene punt waar de speler de verlichting aanraakt (Apple: `VeyraLights`, Google TV: `lighting/VeyraLights.kt`).
 * De afspeellogica hoort niets te weten over bridges, sleutels of UDP. De Hue-laag schrijft zich bij het starten van
 * de app in; is er niets ingeschreven of staat de functie uit, dan gebeurt er niets en merkt de speler daar niets van.
 */
interface VeyraLightCoordinating {
    /**
     * Koppelt de verlichting aan de kijkbeurt die nu begint. `frameSourceProvider` geeft de beeldbron van de speler,
     * of `null` als die route er niet is; `isPlaying` zegt of er op dit moment beeld loopt.
     */
    fun beginPlayback(frameSourceProvider: () -> HueFrameSource?, isPlaying: () -> Boolean)

    /** De weergave is weg: de speler is gesloten of de app ging naar de achtergrond. De verlichting gaat terug naar hoe hij stond. */
    fun endPlayback()

    /** Een zenderwissel binnen dezelfde kijkbeurt: de verlichting blijft staan; alleen bij een echte stop gaat hij terug. */
    fun beginChannelHandoff()

    /**
     * De kijker zette de verlichting tijdens het kijken zelf uit ("Lampen loslaten") en nu weer aan
     * ("Lampen volgen") in dezelfde kijkbeurt (Apple: `VeyraLights.resumeAfterForeground`).
     */
    fun resumePlayback(frameSourceProvider: () -> HueFrameSource?, isPlaying: () -> Boolean) {}
}

object VeyraLights {
    /** Ingeschreven door de Hue-laag bij het starten van de app. */
    @Volatile
    var coordinator: VeyraLightCoordinating? = null

    fun beginPlayback(frameSourceProvider: () -> HueFrameSource?, isPlaying: () -> Boolean) {
        coordinator?.beginPlayback(frameSourceProvider, isPlaying)
    }

    fun endPlayback() {
        coordinator?.endPlayback()
    }

    fun beginChannelHandoff() {
        coordinator?.beginChannelHandoff()
    }

    /** "Lampen volgen" in het speler- of spelermenu nadat de kijker de lampen zelf had losgelaten. */
    fun resumePlayback(frameSourceProvider: () -> HueFrameSource?, isPlaying: () -> Boolean) {
        coordinator?.resumePlayback(frameSourceProvider, isPlaying)
    }
}
