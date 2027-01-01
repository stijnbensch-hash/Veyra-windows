package com.veyra.windows.data.home

import com.veyra.windows.data.iptv.GuideLogic
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.data.iptv.LiveCatchUp
import com.veyra.windows.data.iptv.SeenBroadcast
import com.veyra.windows.data.iptv.SeenBroadcastRule
import com.veyra.windows.data.settings.VeyraClock
import com.veyra.windows.data.sports.SportsMatch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * De tijdvakgroepen van Apple's Now-pagina (`VeyraNowGroup` in `VeyraNowGrouping.swift`):
 * JOUW TEAMS, NU, LATER VANDAAG en ZOJUIST. De volgorde van de gevallen is de volgorde waarop
 * Apple's `VeyraNowGroup.allCases` ze op het scherm zet; "Verder kijken", "Voor jou" en
 * "Binnenkort" staan al op Home als eigen rij en horen hier niet bij.
 */
enum class NowTimedGroup(val title: String) {
    Teams("Jouw teams"),
    Now("Nu"),
    Soon("Later vandaag"),
    Recent("Zojuist"),
}

/** Eén wedstrijd in een tijdvakgroep (Apple: `VeyraRibbonItem` met `contentKind: .sport`). */
data class TimedSportItem(
    val match: SportsMatch,
    val group: NowTimedGroup,
    /** Het label links boven de kaart (Apple: "SPORT · LIVE", "SPORT · STRAKS", "SPORT", "SPORT · EINDSTAND"). */
    val label: String,
    val detail: String,
    /** De cyaan regel onder de ondertitel (Apple: `reasonText`, "Begint over 20min"). */
    val reason: String?,
    /** Epoch millis waarmee de kaart in zijn groep valt (Apple: `time`). */
    val time: Long,
    val live: Boolean,
    val favorite: Boolean,
) {
    val dismissalKey: String get() = "ribbon-sport-${match.id}"

    /** De stand rechtsonder op het beeld (Apple: `scoreText`), alleen als de uitslag niet verborgen is. */
    fun scoreText(hideScores: Boolean): String? {
        if (hideScores || !match.showsScore) return null
        val home = match.homeScore ?: return null
        val away = match.awayScore ?: return null
        return "$home - $away"
    }
}

/** Waar een tv-uitzending in de tijdvakgroepen vandaan komt. */
enum class TimedProgrammeKind { Live, Tonight, Missed }

/** Eén tv-uitzending in een tijdvakgroep (Apple: `VeyraRibbonItem` voor live tv en "Gemist"). */
data class TimedProgrammeItem(
    val group: NowTimedGroup,
    val channel: IptvChannel,
    val programme: IptvProgramme,
    val programmes: List<IptvProgramme>,
    val label: String,
    val detail: String,
    val reason: String?,
    val time: Long,
    val live: Boolean,
    val kind: TimedProgrammeKind,
    val dismissalKey: String,
)

/**
 * Het rekenwerk van de tijdvakgroepen "Nu", "Later vandaag", "Zojuist" en "Jouw teams" op Home,
 * naar Apple's `VeyraNowRibbonBuilder` en `VeyraNowGrouping`, met de bronnen die Windows heeft:
 * de gidsrijen van Home (`guideRows`) en de wedstrijden van Sport (`sportEvents`). Zonder netwerk
 * en zonder Compose, zodat `NowTimedLogicTest` de regels vastlegt.
 */
object NowTimedLogic {
    /** Het venster rond "nu" waarbinnen een tijdstip als "Nu" telt (Apple: `VeyraNowGrouping.nowWindow`). */
    const val NOW_WINDOW_MS = 15 * 60_000L

    /** Hoe ver vooruit "Later vandaag" kijkt (Apple: `horizon = now + 14 uur`). */
    const val TONIGHT_HORIZON_MS = 14 * 3600_000L

    /** Wedstrijden van favoriete teams waaruit gekozen wordt (Apple: `myTeamEvents(limit: 10)`). */
    const val FAVORITE_LIMIT = 10

    /** Hoogstens zoveel wedstrijden in de rij (Apple: `sportLimit`). */
    const val SPORT_LIMIT = 3

    /** Zoveel live wedstrijden van favoriete teams staan er tegelijk (Apple: `sportLimit` bij live favorieten). */
    const val FAVORITE_LIVE_LIMIT = 6

    /** Een afgelopen wedstrijd van je team blijft tot 2,5 uur na de aftrap als eindstand staan (Apple: `150 * 60`). */
    const val FINISHED_WINDOW_MS = 150 * 60_000L

    /** Hoogstens zoveel afgelopen wedstrijden van je team (Apple: `.prefix(2)`). */
    const val FINISHED_LIMIT = 2

    /** "Gemist" kijkt vierentwintig uur terug (Apple: `now - 24 * 3600`). */
    const val MISSED_WINDOW_MS = 24 * 3600_000L

    /** Hoogstens zoveel "vanavond"- en "gemist"-uitzendingen (Apple: `.prefix(2)`). */
    const val TONIGHT_LIMIT = 2

    private val locale = Locale.forLanguageTag("nl-NL")
    private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM", locale)

    /**
     * De groep waar een kaart in valt (Apple: `VeyraNowGrouping.group(for:now:calendar:)`):
     * een favoriet team gaat voor, dan live, dan de vijftien minuten rond nu, dan wat al voorbij
     * is ("Zojuist") en anders vandaag nog ("Later vandaag"). Wat pas een andere dag begint,
     * valt in Apple's dagrijen ("Binnenkort · wo 9 dec"); die staan op Home niet (Apple:
     * `dropsDayRows`) en leveren hier dus `null`.
     */
    fun groupFor(favorite: Boolean, live: Boolean, time: Long?, now: Long, zone: ZoneId = ZoneId.systemDefault()): NowTimedGroup? {
        if (favorite) return NowTimedGroup.Teams
        if (live) return NowTimedGroup.Now
        if (time == null) return null
        val delta = time - now
        if (delta in -NOW_WINDOW_MS..NOW_WINDOW_MS) return NowTimedGroup.Now
        if (delta < 0) return NowTimedGroup.Recent
        return if (sameDay(time, now, zone)) NowTimedGroup.Soon else null
    }

    /**
     * De wedstrijden voor de tijdvakgroepen, zoals Apple's `VeyraNowRibbonBuilder` ze kiest:
     * spelen je favoriete teams live, dan die (hoogstens zes); anders hun eerstvolgende
     * wedstrijden (hoogstens drie); anders de live wedstrijden van andere teams; anders de
     * eerstvolgende wedstrijden. Daarnaast de eindstand van een favoriet team dat net klaar is
     * (hoogstens twee, binnen 2,5 uur na de aftrap; Windows kent geen eindtijd, dus de aftrap telt).
     */
    fun sportItems(
        events: List<SportsMatch>,
        favoriteIds: Set<String>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        hideScores: Boolean = false,
    ): List<TimedSportItem> {
        if (events.isEmpty()) return emptyList()
        fun isFavorite(match: SportsMatch) = match.home.id in favoriteIds || match.away.id in favoriteIds
        fun isLive(match: SportsMatch) = match.phase == SportsMatch.Phase.Live
        fun isUpcoming(match: SportsMatch) =
            match.phase == SportsMatch.Phase.Scheduled && match.date >= now

        val favoriteLive = events.filter { isFavorite(it) && isLive(it) }.sortedBy { it.date }
        val favoriteUpcoming = events.filter { isFavorite(it) && isUpcoming(it) }
            .sortedBy { it.date }
            .take(FAVORITE_LIMIT)
        val otherLive = events.filter { !isFavorite(it) && isLive(it) }.sortedBy { it.date }
        val upcoming = events.filter { !isFavorite(it) && isUpcoming(it) }.sortedBy { it.date }
        val finishedFavorite = events
            .filter {
                isFavorite(it) && it.phase == SportsMatch.Phase.Finished &&
                    now - it.date in 0..FINISHED_WINDOW_MS &&
                    it.homeScore != null && it.awayScore != null
            }
            .sortedByDescending { it.date }
            .take(FINISHED_LIMIT)

        val selection: List<Pair<SportsMatch, Boolean>> = when {
            favoriteLive.isNotEmpty() -> favoriteLive.take(FAVORITE_LIVE_LIMIT).map { it to true }
            favoriteUpcoming.isNotEmpty() -> favoriteUpcoming.take(SPORT_LIMIT).map { it to true }
            otherLive.isNotEmpty() -> otherLive.take(SPORT_LIMIT).map { it to false }
            else -> upcoming.take(SPORT_LIMIT).map { it to false }
        }
        val items = ArrayList<TimedSportItem>()
        for ((match, favorite) in selection) {
            sportItem(match, favorite, now, zone)?.let { items.add(it) }
        }
        // Afgelopen wedstrijden van je team horen bij "Jouw teams" (Apple: `favoriteTeamIDs.insert(sportID)`).
        for (match in finishedFavorite) {
            sportItem(match, favorite = true, now = now, zone = zone)?.let { items.add(it) }
        }
        // Apple sorteert "Jouw teams" op live eerst, dan de komende wedstrijden op tijd en
        // tenslotte de eindstand (nieuwste eerst); de overige groepen op tijd.
        return items
            .sortedWith(
                compareBy<TimedSportItem> { it.group.ordinal }
                    .thenBy {
                        if (it.group == NowTimedGroup.Teams && !it.live) {
                            if (it.match.phase == SportsMatch.Phase.Finished) 2 else 1
                        } else {
                            0
                        }
                    }
                    .thenBy { if (it.match.phase == SportsMatch.Phase.Finished) -it.time else it.time },
            )
    }

    private fun sportItem(
        match: SportsMatch,
        favorite: Boolean,
        now: Long,
        zone: ZoneId,
    ): TimedSportItem? {
        val live = match.phase == SportsMatch.Phase.Live
        val finished = match.phase == SportsMatch.Phase.Finished
        val time = if (live) now else match.date
        val group = groupFor(favorite, live, time, now, zone) ?: return null
        val minutesUntilStart = (match.date - now) / 60_000L
        val startsSoon = !live && !finished && minutesUntilStart in 1..180
        val label = when {
            finished -> "SPORT · EINDSTAND"
            live -> "SPORT · LIVE"
            startsSoon -> "SPORT · STRAKS"
            else -> "SPORT"
        }
        val detail = when {
            live -> liveDetail(match)
            finished -> listOfNotNull(
                "Afgelopen",
                match.tvBroadcast?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            else -> {
                val startText = if (startsSoon) {
                    "Start ${VeyraClock.formatter(locale).format(Instant.ofEpochMilli(match.date).atZone(zone))}"
                } else {
                    "${dayFormat.format(Instant.ofEpochMilli(match.date).atZone(zone))} · " +
                        VeyraClock.formatter(locale).format(Instant.ofEpochMilli(match.date).atZone(zone))
                }
                listOfNotNull(startText, match.tvBroadcast?.takeIf { it.isNotBlank() }).joinToString(" · ")
            }
        }
        val reason = if (!live && !finished && startsSoon) "Begint over ${durationText(minutesUntilStart.toInt())}" else null
        return TimedSportItem(
            match = match,
            group = group,
            label = label,
            detail = detail,
            reason = reason,
            time = time,
            live = live,
            favorite = favorite,
        )
    }

    /** Apple's `liveLines`: de minuut, de situatie, time-outs en de zender, hoogstens twee regels. */
    private fun liveDetail(match: SportsMatch): String = listOfNotNull(
        match.detail.takeIf { it.isNotBlank() },
        match.situation?.takeIf { it.isNotBlank() },
        match.timeouts?.takeIf { it.isNotBlank() }?.let { "Time-outs $it" },
        match.lastPlay?.takeIf { it.isNotBlank() },
        match.tvBroadcast?.takeIf { it.isNotBlank() },
    ).take(2).joinToString(" · ").ifEmpty { "Live" }

    /**
     * De tv-uitzendingen voor de tijdvakgroepen:
     * - "Nu": per gidszender de uitzending van nu (Apple's `liveSelection`, label "LIVE NU",
     *   "nog 25 min", "Nu live");
     * - "Later vandaag": een titel uit "Verder kijken" of je volglijst die vandaag (binnen 14 uur)
     *   op een van je zenders komt, per titel het eerstvolgende moment, hoogstens twee (Apple's
     *   `tonightTargets` met "VANDAAG LIVE"/"VANAVOND LIVE"/"LIVE OP TV");
     * - "Zojuist": een gevolgde titel die de afgelopen 24 uur op een zender liep en terug te kijken
     *   is, hoogstens twee (Apple: "GEMIST", "Terugkijken").
     */
    fun programmeItems(
        rows: List<HomeGuideRow>,
        followedTitles: Set<String>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        seenBroadcasts: List<SeenBroadcast> = emptyList(),
        watchedEpisodes: Set<String> = emptySet(),
        tmdbIdForKey: (String) -> Long? = { null },
    ): List<TimedProgrammeItem> {
        if (rows.isEmpty()) return emptyList()
        val items = ArrayList<TimedProgrammeItem>()

        // "Nu": de uitzending die op dit moment loopt, per zender.
        val liveKeys = HashSet<String>()
        for (row in rows) {
            val current = GuideLogic.nowNext(row.programmes, now).now ?: continue
            liveKeys.add(GuideLogic.followKey(current.title))
            val remaining = ((current.end - now).coerceAtLeast(0) / 60_000L).toInt()
            items.add(
                TimedProgrammeItem(
                    group = NowTimedGroup.Now,
                    channel = row.channel,
                    programme = current,
                    programmes = row.programmes,
                    label = "LIVE NU",
                    detail = "nog ${durationText(remaining)}",
                    reason = "Nu live",
                    time = now,
                    live = true,
                    kind = TimedProgrammeKind.Live,
                    dismissalKey = "ribbon-live-${row.channel.id}",
                ),
            )
        }
        if (followedTitles.isEmpty()) return items

        // "Later vandaag": per gevolgde titel het eerstvolgende uitzendmoment op een gidszender.
        val horizon = now + TONIGHT_HORIZON_MS
        val upcomingBest = LinkedHashMap<String, Pair<HomeGuideRow, IptvProgramme>>()
        val candidates = rows.flatMapIndexed { index, row ->
            row.programmes.map { programme -> Triple(index, row, programme) }
        }.filter { (_, _, programme) ->
            val key = GuideLogic.followKey(programme.title)
            key in followedTitles && key !in liveKeys &&
                programme.end > now && programme.start < horizon
        }.sortedWith(compareBy({ it.third.start }, { it.first }))
        for ((_, row, programme) in candidates) {
            val key = GuideLogic.followKey(programme.title)
            if (key !in upcomingBest) upcomingBest[key] = row to programme
        }
        val todayNotice = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        for ((row, programme) in upcomingBest.values.sortedBy { it.second.start }.take(TONIGHT_LIMIT)) {
            val channelName = row.channel.name
            val start = Instant.ofEpochMilli(programme.start).atZone(zone)
            val live = programme.isOnAir(now)
            val startsInMinutes = (programme.start - now) / 60_000L
            val label = when {
                live -> "NU OP TV"
                start.toLocalDate() == todayNotice && start.hour >= 17 -> "VANAVOND LIVE"
                start.toLocalDate() == todayNotice -> "VANDAAG LIVE"
                else -> "LIVE OP TV"
            }
            val detail = listOfNotNull(
                if (live) "Nu" else VeyraClock.formatter(locale).format(start),
                channelName,
                programme.subtitle.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            val reason = when {
                live -> "Nu op $channelName"
                startsInMinutes in 1..180 -> "Begint over ${durationText(startsInMinutes.toInt())}"
                else -> "Op $channelName"
            }
            val time = if (live) now else programme.start
            val group = groupFor(favorite = false, live = live, time = time, now = now, zone = zone) ?: continue
            items.add(
                TimedProgrammeItem(
                    group = group,
                    channel = row.channel,
                    programme = programme,
                    programmes = row.programmes,
                    label = label,
                    detail = detail,
                    reason = reason,
                    time = time,
                    live = live,
                    kind = TimedProgrammeKind.Tonight,
                    dismissalKey = "ribbon-tv-${programme.id}",
                ),
            )
        }

        // "Zojuist": een gevolgde titel die de afgelopen 24 uur liep en terug te kijken is.
        val missedBest = LinkedHashMap<String, Pair<HomeGuideRow, IptvProgramme>>()
        for (row in rows) {
            for (programme in row.programmes) {
                val key = GuideLogic.followKey(programme.title)
                if (key !in followedTitles) continue
                if (programme.end > now || programme.end <= now - MISSED_WINDOW_MS) continue
                if (LiveCatchUp.source(row.channel, programme, now) == null) continue
                // Wat je zag is niet gemist: live gekeken, teruggekeken, of de aflevering staat al als bekeken.
                if (SeenBroadcastRule.isSeen(
                        entries = seenBroadcasts,
                        title = programme.title,
                        start = programme.start,
                        season = programme.season,
                        episode = programme.episode,
                        subtitle = programme.subtitle.takeIf { it.isNotBlank() },
                        tmdbId = tmdbIdForKey(key),
                        watchedEpisodes = watchedEpisodes,
                    )
                ) continue
                val existing = missedBest[key]
                if (existing == null || programme.start > existing.second.start) {
                    missedBest[key] = row to programme
                }
            }
        }
        for ((row, programme) in missedBest.values.sortedByDescending { it.second.start }.take(TONIGHT_LIMIT)) {
            val channelName = row.channel.name
            val start = Instant.ofEpochMilli(programme.start).atZone(zone)
            val dayText = if (start.toLocalDate() == todayNotice) "Vandaag" else "Gisteren"
            val detail = listOfNotNull(
                "$dayText ${VeyraClock.formatter(locale).format(start)}",
                channelName,
                programme.subtitle.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            items.add(
                TimedProgrammeItem(
                    group = NowTimedGroup.Recent,
                    channel = row.channel,
                    programme = programme,
                    programmes = row.programmes,
                    label = "GEMIST",
                    detail = detail,
                    reason = "Terugkijken",
                    time = programme.start,
                    live = false,
                    kind = TimedProgrammeKind.Missed,
                    dismissalKey = "ribbon-missed-${programme.id}",
                ),
            )
        }
        return items
    }

    /**
     * De tijd rechts in de labelregel boven een kaart (Apple's `timeText`): vandaag het tijdstip
     * ("20:00"), morgen "Morgen 20:00", verder de korte dag ("wo 9 dec"). Een tijdstip van precies
     * middernacht is een datum zonder uur ("Vandaag"/"Morgen"), zoals bij Apple.
     */
    fun timeText(time: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val at = Instant.ofEpochMilli(time).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val date = at.toLocalDate()
        val dateOnly = at.hour == 0 && at.minute == 0 && at.second == 0
        return when {
            date == today -> if (dateOnly) "Vandaag" else VeyraClock.formatter(locale).format(at)
            date == today.plusDays(1) -> if (dateOnly) "Morgen" else "Morgen ${VeyraClock.formatter(locale).format(at)}"
            else -> dayFormat.format(at)
        }
    }

    /** Apple's `VeyraDuration.text`: "45 min", "1u" of "1u 20min". */
    fun durationText(totalMinutes: Int): String {
        val minutes = totalMinutes.coerceAtLeast(0)
        if (minutes < 60) return "$minutes min"
        val rest = minutes % 60
        return if (rest == 0) "${minutes / 60}u" else "${minutes / 60}u ${rest}min"
    }

    private fun sameDay(a: Long, b: Long, zone: ZoneId): Boolean =
        Instant.ofEpochMilli(a).atZone(zone).toLocalDate() == Instant.ofEpochMilli(b).atZone(zone).toLocalDate()
}
