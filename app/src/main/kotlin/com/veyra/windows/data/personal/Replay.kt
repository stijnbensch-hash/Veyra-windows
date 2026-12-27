package com.veyra.windows.data.personal

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * "Terugblik" (Apple: `VeyraReplay` in Shared/Core/History/VeyraReplay.swift): wat je in een jaar
 * keek, uitgerekend uit je eigen kijkgeschiedenis op dit toestel. Alleen wat er al staat; er gaat
 * niets naar buiten en er wordt niets extra bewaard.
 *
 * Afwijking van Apple: de Windows-opslag (`WatchEvent`) kent geen `endedAt`; jaar, maand en tijd
 * rekenen daarom met het begintijdstip (`startedAt`), zoals de geschiedenislijst dat ook doet.
 */
data class ReplayShow(
    val id: String,
    val title: String,
    val episodes: Int,
)

data class ReplaySummary(
    val seconds: Double = 0.0,
    val movies: Int = 0,
    val episodes: Int = 0,
    /** De series waarvan je de meeste afleveringen zag, hoogstens vijf. */
    val topShows: List<ReplayShow> = emptyList(),
    /** De weekdag waarop je het meest keek, of `null` zonder gemeten tijd. */
    val busiestWeekday: DayOfWeek? = null,
    val longestDay: LocalDate? = null,
    val longestDaySeconds: Double = 0.0,
    /** Dagen waarop je keek, en de langste reeks dagen achter elkaar. */
    val watchedDays: Int = 0,
    val longestStreak: Int = 0,
    /** Gekeken seconden per maand (1...12); alleen maanden met tijd. */
    val months: Map<Int, Double> = emptyMap(),
) {
    val hours: Int get() = Math.round(seconds / 3_600.0).toInt()
    val isEmpty: Boolean get() = seconds == 0.0 && movies == 0 && episodes == 0
}

object Replay {
    private const val HOUR = 3_600.0

    /**
     * De sleutel van een serie of film binnen de terugblik: "tmdb:tv:<id>:s2e5" → "tmdb:tv:<id>"
     * (Apple: `VeyraTasteSignals.titleKey(for:)`).
     */
    fun titleKey(contentId: String): String {
        if (contentId.startsWith("tmdb:tv:")) {
            val parts = contentId.split(':')
            if (parts.size >= 3) return "tmdb:tv:${parts[2]}"
        }
        return contentId
    }

    /** Een "niet gezien"-correctie is geen kijkbeurt (Apple: `VeyraReplay.counts`). */
    private fun counts(event: WatchEvent): Boolean = event.completed || event.positionSeconds > 0

    /** De jaren waarin iets gekeken is, nieuwste eerst. */
    fun years(events: List<WatchEvent>, zone: ZoneId = ZoneId.systemDefault()): List<Int> =
        events.asSequence()
            .filter(::counts)
            .map { Instant.ofEpochMilli(it.startedAt).atZone(zone).year }
            .toSet()
            .sortedDescending()

    fun summary(events: List<WatchEvent>, year: Int, zone: ZoneId = ZoneId.systemDefault()): ReplaySummary {
        var seconds = 0.0
        val movies = HashSet<String>()
        val episodes = HashSet<String>()
        val shows = LinkedHashMap<String, ShowBuilder>()
        val weekdays = HashMap<DayOfWeek, Double>()
        val days = HashMap<LocalDate, Double>()
        val months = HashMap<Int, Double>()

        for (event in events) {
            if (!counts(event)) continue
            val started = Instant.ofEpochMilli(event.startedAt).atZone(zone)
            if (started.year != year) continue
            val watched = event.positionSeconds.coerceAtLeast(0.0)
            seconds += watched
            if (watched > 0) {
                weekdays.merge(started.dayOfWeek, watched, Double::plus)
                days.merge(started.toLocalDate(), watched, Double::plus)
                months.merge(started.monthValue, watched, Double::plus)
            }
            if (!event.completed) continue
            when (event.kind) {
                "movie" -> movies.add(event.contentId)
                "episode" -> {
                    episodes.add(event.contentId)
                    val key = titleKey(event.contentId)
                    val title = event.seriesTitle?.takeIf { it.isNotBlank() } ?: event.title
                    val builder = shows.getOrPut(key) { ShowBuilder(title, event.startedAt) }
                    if (event.startedAt >= builder.latestAt) {
                        builder.title = title
                        builder.latestAt = event.startedAt
                    }
                    builder.episodes.add(event.contentId)
                }
            }
        }

        val topShows = shows.map { (key, builder) ->
            ReplayShow(id = key, title = builder.title, episodes = builder.episodes.size)
        }.sortedWith(compareByDescending<ReplayShow> { it.episodes }.thenBy { it.title })
            .take(5)

        // Bij gelijke tijd wint de vroegste weekdag (zondag eerst) en de vroegste dag, zoals Apple's
        // `max(by:)` met de sleutel als tweede vergelijking.
        val busiestWeekday = weekdays.entries
            .sortedWith(compareByDescending<Map.Entry<DayOfWeek, Double>> { it.value }.thenBy { sundayIndex(it.key) })
            .firstOrNull()?.key
        val longest = days.entries
            .sortedWith(compareByDescending<Map.Entry<LocalDate, Double>> { it.value }.thenBy { it.key })
            .firstOrNull()

        return ReplaySummary(
            seconds = seconds,
            movies = movies.size,
            episodes = episodes.size,
            topShows = topShows,
            busiestWeekday = busiestWeekday,
            longestDay = longest?.key,
            longestDaySeconds = longest?.value ?: 0.0,
            watchedDays = days.size,
            longestStreak = longestStreak(days.keys),
            months = months.toSortedMap(),
        )
    }

    /** De langste reeks opeenvolgende kalenderdagen. */
    fun longestStreak(days: Collection<LocalDate>): Int {
        var best = 0
        var run = 0
        var previous: LocalDate? = null
        for (day in days.sorted()) {
            run = if (previous != null && previous.plusDays(1) == day) run + 1 else 1
            if (run > best) best = run
            previous = day
        }
        return best
    }

    /** Zondag = 0, maandag = 1, ... zaterdag = 6 (de volgorde van Apple's `Calendar.weekday`). */
    private fun sundayIndex(day: DayOfWeek): Int = day.value % 7

    /** "oktober" → "Oktober" (Apple's `standaloneMonthSymbols` met hoofdletter). */
    fun monthName(month: Int, locale: Locale = Locale("nl")): String {
        val name = Month.of(month).getDisplayName(TextStyle.FULL_STANDALONE, locale)
        return name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    /** "maandag" → "Maandag" (Apple's `standaloneWeekdaySymbols` met hoofdletter). */
    fun weekdayName(day: DayOfWeek, locale: Locale = Locale("nl")): String {
        val name = day.getDisplayName(TextStyle.FULL_STANDALONE, locale)
        return name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    /** "27 december" (Apple: `.dateTime.day().month(.wide)`). */
    fun longestDayTitle(date: LocalDate, locale: Locale = Locale("nl")): String =
        DateTimeFormatter.ofPattern("d MMMM", locale).format(date)

    fun hoursOf(seconds: Double): Int = Math.round(seconds / HOUR).toInt()

    private class ShowBuilder(var title: String, var latestAt: Long) {
        val episodes = LinkedHashSet<String>()
    }
}
