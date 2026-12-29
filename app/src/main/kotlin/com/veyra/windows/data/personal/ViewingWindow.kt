package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import java.time.DayOfWeek
import java.time.LocalDateTime

/**
 * "Mijn avond stopt rond" (Apple: `VeyraViewingWindow` + `VeyraNowBrain.availableMinutes`):
 * hoeveel kijktijd je volgens je eigen avondeinde nog hebt, en welke titels daar dan nog in
 * passen. Een korte aflevering past om 22:40 nog, een film van twee uur niet meer.
 *
 * De handmatige keuze (`bedtimeMinutes`) is de bovengrens: `null` = automatisch (leren uit je
 * kijkgedrag; Windows heeft nog geen geleerd avondeinde en rekent dan met de standaardavond),
 * `0` = geen grens, anders minuten na middernacht (1320 = 22:00 t/m 1500 = 01:00).
 */
object ViewingWindow {
    /** Hoeveel ruimte na je gebruikelijke einde je nog gegund wordt: je kijkt vaak net iets langer door. */
    const val GRACE_MINUTES = 30
    /** Nooit minder dan dit aanbieden: anders zou Veyra alles afraden. */
    const val MINIMUM_AVAILABLE_MINUTES = 20

    /** Het einde dat voor vandaag geldt: `null` = leren/automatisch of geen grens, anders de gekozen minuten. */
    fun endMinute(manualMinutes: Int?): Int? = manualMinutes?.takeIf { it > 0 }

    /**
     * Hoeveel minuten het tot het avondeinde (inclusief marge) nog duurt, of `null` als dat einde
     * al voorbij is, ver weg ligt of er geen grens is (Apple: `VeyraViewingWindow.remainingMinutes`).
     */
    fun remainingMinutes(endMinute: Int, nowMinutes: Int, grace: Int = GRACE_MINUTES): Int? {
        var target = endMinute
        if (target >= 24 * 60) {
            // Een einde in de kleine uurtjes hoort bij de avond van gisteren: na middernacht reken je
            // met hetzelfde tijdstip, niet met een moment 24 uur later.
            if (nowMinutes < 12 * 60) target -= 24 * 60
        } else if (target < 12 * 60 && nowMinutes >= 12 * 60) {
            // Een einde van 00:30 betekent voor vanavond "na middernacht".
            target += 24 * 60
        }
        val remaining = target + grace - nowMinutes
        return remaining.takeIf { it > 0 && it <= 6 * 60 }
    }

    /**
     * De beschikbare kijktijd: nooit meer dan de gewone schatting [base], en nooit meer dan er tot
     * je eigen avondeinde (plus marge) over is. Na je gebruikelijke einde verandert er niets --
     * dan kijk je blijkbaar nog door en is er geen reden om alles af te raden.
     */
    fun availableMinutes(base: Int, endMinute: Int?, nowMinutes: Int, grace: Int = GRACE_MINUTES): Int {
        val remaining = endMinute?.let { remainingMinutes(it, nowMinutes, grace) } ?: return base
        return maxOf(MINIMUM_AVAILABLE_MINUTES, minOf(base, remaining))
    }

    /** De standaardschatting van Apple's `VeyraNowBrain.defaultAvailableMinutes`. */
    fun defaultAvailableMinutes(nowMinutes: Int, weekend: Boolean): Int {
        val hour = nowMinutes / 60
        val untilBed = maxOf(0, 23 * 60 - nowMinutes)
        return when (hour) {
            in 0..5 -> 30
            in 6..8 -> 40
            in 9..16 -> if (weekend) 150 else 60
            else -> minOf(untilBed, if (weekend) 210 else 150)
        }
    }

    /** Hoeveel kijktijd je nu hebt: de standaardschatting, begrensd door je avondeinde. */
    fun availableNow(now: LocalDateTime, bedtimeMinutes: Int?): Int {
        val weekend = now.dayOfWeek == DayOfWeek.SATURDAY || now.dayOfWeek == DayOfWeek.SUNDAY
        val minutes = now.hour * 60 + now.minute
        val base = defaultAvailableMinutes(minutes, weekend)
        return availableMinutes(base, endMinute(bedtimeMinutes), minutes)
    }

    /**
     * Apple's `VeyraNowBrain.fitBoost`: +8 als de titel in je tijd past, 0 als hij tot 30% langer
     * is, anders -12. Zonder speelduur oordeelt Veyra niet (0).
     */
    fun fitBoost(runtimeMinutes: Int?, availableMinutes: Int): Double {
        val runtime = runtimeMinutes?.takeIf { it > 0 } ?: return 0.0
        if (runtime <= availableMinutes) return 8.0
        if (runtime.toDouble() <= availableMinutes * 1.3) return 0.0
        return -12.0
    }

    /**
     * De volgorde zoals Apple's fitbonus hem vooraan zet: titels die in je resterende tijd passen
     * eerst, titels die er ver over gaan achteraan. Binnen dezelfde fitbonus gaan titels die al
     * vaak voorbij kwamen zonder opening (Apple: `VeyraExposure.penalty`) achter de verse titels,
     * zodat dezelfde paar titels niet maandenlang bovenaan blijven staan. Zonder korting blijft
     * de onderlinge volgorde gelijk.
     */
    fun orderByFit(
        items: List<CatalogItem>,
        now: LocalDateTime,
        bedtimeMinutes: Int?,
        penalty: (CatalogItem) -> Double = { 0.0 },
    ): List<CatalogItem> {
        val available = availableNow(now, bedtimeMinutes)
        return items.sortedWith(
            compareByDescending<CatalogItem> { fitBoost(it.runtimeMinutes, available) }
                .thenBy { penalty(it) },
        )
    }
}
