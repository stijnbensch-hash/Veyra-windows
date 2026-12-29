package com.veyra.windows.data.home

import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.data.iptv.LiveCatchUp
import java.time.Instant
import java.time.ZoneId

/** Eén zender met zijn uitzendingen, zoals de TV-gids op Home hem toont (Apple: `VeyraGuideChannel`). */
data class HomeGuideRow(val channel: IptvChannel, val programmes: List<IptvProgramme>)

/**
 * Welke uitzendingen van één zender de TV-gids op Home toont (Apple: `VeyraHomeTVGuide.channelRow`):
 * eerst de laatste terug-te-kijken uitzendingen (hooguit zes, oudste eerst), dan wat er nu en tot het
 * einde van de uitzenddag komt. Een uitzenddag loopt tot 06:00 de volgende ochtend.
 */
data class HomeGuidePlacement(
    val past: List<IptvProgramme>,
    val upcoming: List<IptvProgramme>,
    /** De uitzending van nu, als er een loopt. */
    val current: IptvProgramme?,
    /** De laatst afgelopen uitzending is terug te kijken: het logo krijgt het terugkijk-teken. */
    val finishedCatchUp: Boolean,
) {
    /** De kaarten in de rij, in de volgorde van de gids. */
    val shown: List<IptvProgramme> get() = past + upcoming

    /** De gids loopt niet meer tot nu: alles is afgelopen, de rij eindigt met een "geen gidsinformatie"-kaart. */
    val behind: Boolean get() = upcoming.isEmpty() && shown.isNotEmpty()
}

/** Het rekenwerk van de TV-gids op Home, zonder netwerk of Compose (Apple: `VeyraHomeTVGuide`). */
object HomeGuideLogic {
    /** Zoveel zenders staan er, de laatst bekeken bovenaan (Apple: `channelCount`). */
    const val CHANNEL_LIMIT = 4
    /** Hoeveel uitzendingen er per zender hoogstens vooruit in de rij staan (Apple: `programmeCap`). */
    const val PROGRAMME_CAP = 52
    /** Zoveel afgelopen, terug te kijken uitzendingen staan er links van nu (Apple: `pastCount`). */
    const val PAST_COUNT = 6

    /** Waar de programmakaart op de klok begint: 06:00 van de uitzenddag van [nowMillis], of morgen 06:00. */
    fun horizon(nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val six = now.toLocalDate().atStartOfDay(zone).plusHours(6)
        val end = if (now.isBefore(six)) six else six.plusDays(1)
        return end.toInstant().toEpochMilli()
    }

    /**
     * De uitzendingen voor de rij van [channel], op [nowMillis].
     *
     * Overlappende gidsgegevens: wat al begonnen is gaat voor wat eerder begon, en per begintijd is er
     * één kaart. Van de afgelopen uitzendingen komt alleen wat de zender echt kan terugspelen.
     */
    fun placement(
        channel: IptvChannel,
        programmes: List<IptvProgramme>,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): HomeGuidePlacement {
        val end = horizon(nowMillis, zone)
        val open = programmes
            .filter { it.end > nowMillis && it.start < end }
            .sortedBy { it.start }
        val current = open.lastOrNull { it.start <= nowMillis }

        val upcoming = ArrayList<IptvProgramme>()
        val seenStarts = HashSet<Long>()
        for (programme in open) {
            if (current != null && programme.start <= nowMillis && programme.id != current.id) continue
            if (!seenStarts.add(programme.start)) continue
            upcoming.add(programme)
            if (upcoming.size >= PROGRAMME_CAP) break
        }

        val past = ArrayList<IptvProgramme>()
        val pastStarts = HashSet<Long>()
        val ended = programmes.filter { it.end <= nowMillis }.sortedByDescending { it.start }
        for (programme in ended) {
            if (past.size >= PAST_COUNT) break
            if (programme.start in pastStarts) continue
            if (LiveCatchUp.source(channel, programme, nowMillis) == null) continue
            pastStarts.add(programme.start)
            past.add(programme)
        }
        past.reverse()

        val finished = programmes.lastOrNull { it.end <= nowMillis }
        val catchUp = finished != null && LiveCatchUp.source(channel, finished, nowMillis) != null
        return HomeGuidePlacement(
            past = past,
            upcoming = upcoming,
            current = current,
            finishedCatchUp = catchUp,
        )
    }

    /**
     * Of het programma dat nu loopt van het begin te zien is (Apple: `VeyraEPGStore.canWatchFromStart`):
     * het is al even bezig en de zender heeft een archief. Korter dan drie minuten is gewoon live kijken.
     */
    fun canWatchFromStart(channel: IptvChannel, programme: IptvProgramme, nowMillis: Long): Boolean =
        programme.start <= nowMillis && programme.end > nowMillis &&
            LiveCatchUp.source(channel, programme, nowMillis) != null

    /** De plek van de programmakaart op de rij, voor het verloop van cyaan naar rood (Apple: `VeyraGuideTint`). */
    fun tint(index: Int, count: Int): Pair<Float, Float> {
        val last = maxOf(1, count - 1).toFloat()
        return (index.coerceAtLeast(0) / last).coerceIn(0f, 1f) to
            (minOf(count, index + 1) / last).coerceIn(0f, 1f)
    }
}
