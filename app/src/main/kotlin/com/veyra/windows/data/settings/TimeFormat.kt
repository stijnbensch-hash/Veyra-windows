package com.veyra.windows.data.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalTime
import java.time.ZoneId
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale
import com.veyra.windows.data.TimeFormatStyle

/**
 * Eén plek voor de klokweergave in de hele app (Apple: `VeyraTimeFormat`): 24-uurs, 12-uurs of
 * zoals het apparaat is ingesteld. Elke formatter vraagt hier op het moment van tekenen, zodat het
 * omzetten van de instelling meteen op Home, in de gids, in Sport en in de geschiedenis doorwerkt.
 */
object VeyraClock {
    /** Apple: `veyra.timeFormat`. Stand in snapshot-state, zodat elke klok meteen bijtekent. */
    var style by mutableStateOf(TimeFormatStyle.System)

    fun configure(style: TimeFormatStyle) {
        this.style = style
    }

    private var cachedLocale: Locale? = null
    private var cachedStyle: TimeFormatStyle? = null
    private var cachedFormatter: DateTimeFormatter? = null

    /** True als de klok 12-uurs is: bij "Automatisch" bepaalt het taalpatroon van het apparaat. */
    fun uses12Hour(locale: Locale = Locale.getDefault()): Boolean = when (style) {
        TimeFormatStyle.Clock24 -> false
        TimeFormatStyle.Clock12 -> true
        TimeFormatStyle.System -> {
            val pattern = runCatching {
                DateTimeFormatterBuilder.getLocalizedDateTimePattern(
                    null,
                    FormatStyle.SHORT,
                    IsoChronology.INSTANCE,
                    locale,
                )
            }.getOrDefault("HH:mm")
            pattern.any { it == 'h' || it == 'K' || it == 'a' }
        }
    }

    /** Het klokpatroon: "HH:mm" of "h:mm a" (Apple's `twentyFour` / `twelve`). */
    fun pattern(locale: Locale = Locale.getDefault()): String =
        if (uses12Hour(locale)) "h:mm a" else "HH:mm"

    fun formatter(locale: Locale = Locale.getDefault()): DateTimeFormatter {
        val current = style
        val hit = cachedFormatter
        if (hit != null && cachedLocale == locale && cachedStyle == current) return hit
        val created = DateTimeFormatter.ofPattern(pattern(locale), locale)
        cachedLocale = locale
        cachedStyle = current
        cachedFormatter = created
        return created
    }

    /** "18:30" of "6:30 p.m." naar de gekozen tijdnotatie. */
    fun format(time: LocalTime, locale: Locale = Locale.getDefault()): String =
        formatter(locale).format(time)

    /** Hetzelfde voor een epoch-tijdstip, omgerekend naar [zone]. */
    fun formatEpoch(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        formatter(locale).format(java.time.Instant.ofEpochMilli(epochMillis).atZone(zone))

    /** Korte datum met klok ("30 dec 18:30" of "30 dec 6:30 p.m."), voor tijdstempels naast een datum. */
    fun stamp(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofPattern("d MMM ${pattern(locale)}", locale)
            .format(java.time.Instant.ofEpochMilli(epochMillis).atZone(zone))
}
