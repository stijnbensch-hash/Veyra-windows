package com.veyra.windows.data.servers

import kotlin.math.pow

/**
 * Het oordeel over een bronherkomst voor de badge in "Selecteer bron" (Apple:
 * `VeyraSourceBadge`): "Vaak gebruikt" of een waarschuwing dat de bron vaak problemen gaf.
 * Alleen Kotlin, testbaar zonder de app.
 */
object SourceBadges {
    enum class Kind(val label: String) {
        OftenUsed("Vaak gebruikt"),
        OftenFails("Vaak mislukt"),
        OftenDrops("Valt vaak weg"),
        OftenStalls("Haperde vaak"),
        SlowStart("Start traag"),
    }

    const val WINDOW_DAYS = 45.0
    const val HALF_LIFE_DAYS = 10.0
    const val MAX_ATTEMPTS = 20

    /** Zoveel gewicht aan pogingen moet er minstens zijn voor een oordeel over problemen. */
    const val MINIMUM_WEIGHT = 2.5
    const val TROUBLE_THRESHOLD = 0.4
    const val SLOW_START_SECONDS = StreamQuality.SLOW_START_SECONDS

    /** Gebruik: minstens zoveel keer echt gekeken en zoveel kijkseconden per keer. */
    const val MINIMUM_PLAYS = 4
    const val MINIMUM_PLAYED_SECONDS = 300.0
    const val MINIMUM_SHARE = 0.2

    /** Een bron die vaak gebruikt wordt maar zelf problemen geeft, krijgt de waarschuwing in plaats van de lof. */
    const val HEALTHY_TROUBLE = 0.2

    data class Assessment(
        val kind: Kind?,
        /** Gewogen gemiddelde ernst (0...1); `null` zonder genoeg pogingen. */
        val trouble: Double?,
        val plays: Int,
    )

    /** Ernst van één poging (0...1) en waar die vandaan komt. */
    fun severity(outcome: StreamOutcome): Pair<Double, Kind?> {
        if (!outcome.ok) return 1.0 to Kind.OftenFails
        if (outcome.dropped == true) return 0.8 to Kind.OftenDrops
        var value = 0.0
        var reason: Kind? = null
        val stalls = outcome.stalls
        val played = outcome.playedSeconds
        if (stalls != null && played != null && played >= 120.0) {
            val perHour = stalls / maxOf(0.25, played / 3_600.0)
            if (perHour >= 3.0) {
                value = 0.5
                reason = Kind.OftenStalls
            } else if (perHour >= 1.5) {
                value = 0.25
                reason = Kind.OftenStalls
            }
        }
        val start = outcome.startSeconds
        if (start != null && start > SLOW_START_SECONDS && value < 0.25) {
            value = 0.25
            reason = Kind.SlowStart
        }
        return value to reason
    }

    /** Een poging die telt als "echt gekeken": geslaagd en (als we het weten) minstens vijf minuten. */
    fun isRealPlay(outcome: StreamOutcome): Boolean {
        if (!outcome.ok || outcome.dropped == true) return false
        val played = outcome.playedSeconds ?: return true
        return played >= MINIMUM_PLAYED_SECONDS
    }

    /**
     * Beoordeelt de pogingen van één herkomst (oud naar nieuw). [totalPlays] is het aantal echte
     * kijkbeurten van alle herkomsten samen in dezelfde periode, voor het aandeel.
     */
    fun assess(outcomes: List<StreamOutcome>, totalPlays: Int, nowSeconds: Double): Assessment {
        val cutoff = nowSeconds - WINDOW_DAYS * 86_400.0
        val recent = outcomes.filter { it.date >= cutoff }.takeLast(MAX_ATTEMPTS)
        val plays = recent.count(::isRealPlay)

        var weight = 0.0
        var total = 0.0
        val byReason = HashMap<Kind, Double>()
        for (outcome in recent) {
            val age = maxOf(0.0, nowSeconds - outcome.date) / 86_400.0
            val w = 0.5.pow(age / HALF_LIFE_DAYS)
            val (value, reason) = severity(outcome)
            weight += w
            total += w * value
            if (reason != null) byReason[reason] = (byReason[reason] ?: 0.0) + w * value
        }
        val trouble = if (weight >= MINIMUM_WEIGHT) total / weight else null
        val dominant = byReason.entries.sortedByDescending { it.value }.firstOrNull()?.key

        if (trouble != null && trouble >= TROUBLE_THRESHOLD) {
            return Assessment(dominant ?: Kind.OftenFails, trouble, plays)
        }
        // Alleen traag starten is mild (ernst 0,25): daar volgt al een badge bij de helft van de drempel.
        if (trouble != null && trouble >= HEALTHY_TROUBLE && dominant == Kind.SlowStart) {
            return Assessment(Kind.SlowStart, trouble, plays)
        }
        if (plays >= MINIMUM_PLAYS && totalPlays > 0 && plays.toDouble() / totalPlays >= MINIMUM_SHARE &&
            (trouble ?: 0.0) < HEALTHY_TROUBLE
        ) {
            return Assessment(Kind.OftenUsed, trouble, plays)
        }
        return Assessment(null, trouble, plays)
    }
}
