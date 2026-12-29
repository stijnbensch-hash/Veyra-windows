package com.veyra.windows.data.personal

import kotlin.math.max
import kotlin.math.pow

/**
 * "Verkennen": hoeveel nieuwe dingen Veyra tussendoor probeert (Apple: `VeyraNowSettings.exploration`,
 * `VeyraNowExplorationOption` in `VeyraNowSettingsView`).
 *
 * De keuze scherpt je voorkeuren aan (vertrouwd) of vlakt ze af (verrassend) wanneer "Verras me"
 * titels kiest: bij vertrouwd wegen je favoriete genres zwaarder, bij verrassend juist minder, zodat
 * je vaker iets buiten je gewone genres te zien krijgt.
 */
object NowExploration {
    const val FAMILIAR = 0
    const val BALANCED = 1
    const val SURPRISING = 2

    /** Opties zoals Apple ze toont, in volgorde. */
    val options: List<Pair<Int, String>> = listOf(
        FAMILIAR to "Vertrouwd",
        BALANCED to "Gebalanceerd",
        SURPRISING to "Verrassend",
    )

    /** Begrenst de opgeslagen waarde tot 0, 1 of 2, zoals Apple's `explorationLevel`. */
    fun level(value: Int): Int = value.coerceIn(FAMILIAR, SURPRISING)

    fun label(value: Int): String =
        options.firstOrNull { it.first == level(value) }?.second ?: "Gebalanceerd"

    /**
     * Hoe sterk "Verras me" je favoriete genres volgt: vertrouwd scherpt aan, verrassend vlakt af
     * (Apple: `explorationSharpness`, 2,0 / 1,0 / 0,5).
     */
    fun sharpness(value: Int): Double = when (level(value)) {
        FAMILIAR -> 2.0
        SURPRISING -> 0.5
        else -> 1.0
    }

    /**
     * Factor op de verkenbonus van het leermodel (Apple: `explorationFactor`, 0,2 / 1,0 / 2,2).
     * Bewaard voor de aanbevelingen die met dat model werken.
     */
    fun factor(value: Int): Double = when (level(value)) {
        FAMILIAR -> 0.2
        SURPRISING -> 2.2
        else -> 1.0
    }

    /**
     * Past de instelling toe op de genregewichten voor "Verras me": elk gewicht tot de macht
     * [sharpness] (Apple's `pow(max(0.0001, gewicht), explorationSharpness)`).
     */
    fun sharpen(weights: Map<String, Double>, level: Int): Map<String, Double> {
        val exponent = sharpness(level)
        return weights.mapValues { (_, value) -> max(0.0001, value).pow(exponent) }
    }
}
