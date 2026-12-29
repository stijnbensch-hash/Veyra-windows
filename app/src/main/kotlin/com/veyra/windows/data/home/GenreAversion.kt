package com.veyra.windows.data.home

import kotlin.math.max
import kotlin.math.min

/**
 * Welke genres je aanzet en weer weglegt (Apple's `VeyraGenreAversion`, 29 december 2026).
 *
 * Het smaakprofiel telt op wat je keek. Een titel die je na twintig minuten weglegde telt daar nog
 * licht positief; wie drie horrors aanzette en alle drie weglegde, houdt toch horror in het
 * profiel. Deze maat geeft per genre de kans dat je iets vroegtijdig weglegt, begrensd op
 * [MAXIMUM] zodat één slechte avond geen genre wegzet. In de rangorde is afkeer een rem: een
 * titel uit zo'n genre zakt, maar een uitzonderlijk goede titel wint alsnog.
 */
object GenreAversion {
    /** Zoveel aanzettingen in een genre voordat er iets te zeggen valt. */
    const val MINIMUM_ATTEMPTS = 3.0
    /** De grootste rem op de affiniteit. Klein houden: dit mag smaak bijstellen, niet vervangen. */
    const val MAXIMUM = 0.45
    /** Bij een afhaakkans van 100% is de rem op zijn maximum. */
    const val STRENGTH = 1.0

    /** De afhaakkans per genre, 0...1, uit gewogen aanzettingen en gewogen weggelegde titels. */
    fun rates(attempts: Map<String, Double>, abandoned: Map<String, Double>): Map<String, Double> {
        val result = HashMap<String, Double>()
        for ((genre, stopped) in abandoned) {
            val total = attempts[genre] ?: 0.0
            if (total < MINIMUM_ATTEMPTS || stopped <= 0.0) continue
            result[genre] = min(1.0, max(0.0, stopped / total))
        }
        return result
    }

    /** De rem per genre (0...0,45): afhaakkans maal de sterkte. */
    fun penalties(rates: Map<String, Double>): Map<String, Double> =
        rates.mapValues { (_, rate) -> min(MAXIMUM, max(0.0, rate * STRENGTH)) }

    /**
     * De rem voor één titel: het eerste genre telt, het tweede half, samen begrensd op
     * [MAXIMUM] (Apple's `VeyraGenreAversion.penalty`).
     */
    fun penalty(genreSlugs: List<String>, penalties: Map<String, Double>): Double {
        if (genreSlugs.isEmpty() || penalties.isEmpty()) return 0.0
        val first = penalties[genreSlugs[0]] ?: 0.0
        val second = if (genreSlugs.size > 1) (penalties[genreSlugs[1]] ?: 0.0) * 0.5 else 0.0
        return min(MAXIMUM, first + second)
    }

    /**
     * De rem per genre uit de signalen van de smaakrij: elk genre van een titel telt één keer mee
     * met het gewicht van het signaal, en voor een afgehaakte titel ook in het weggelegde deel
     * (Apple's `VeyraTasteProfile` neemt `Set(cachedGenres)` per titel).
     */
    fun fromSignals(signals: List<TasteSignal>): Map<String, Double> {
        val attempts = HashMap<String, Double>()
        val abandoned = HashMap<String, Double>()
        for (signal in signals) {
            for (genre in signal.genres.toSet()) {
                attempts[genre] = (attempts[genre] ?: 0.0) + signal.weight
                if (signal.abandoned) {
                    abandoned[genre] = (abandoned[genre] ?: 0.0) + signal.weight
                }
            }
        }
        return penalties(rates(attempts, abandoned))
    }
}
