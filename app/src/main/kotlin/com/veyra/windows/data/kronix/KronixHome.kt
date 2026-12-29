package com.veyra.windows.data.kronix

import com.veyra.windows.data.personal.NowReminder
import com.veyra.windows.data.playback.WatchProgressEntry
import com.veyra.windows.data.playback.cleanEntryTitle
import java.util.Locale

/**
 * De regels die Kronix' eigen Home-gegevens (rails en agenda) omzetten naar wat Home op
 * Windows toont (Apple: `VeyraBentoTrakt.kronixOrLocalContinue`, `continueItem(from:)` en
 * `kronixUpcoming(days:)`). Zonder netwerk of Compose, zodat de regels te toetsen zijn.
 */
object KronixHomeRule {
    const val CONTINUE_LIMIT = 20

    /**
     * "Verder kijken" met Kronix als bron: eerst de rails van Kronix (`continue` en `next`), daarna
     * de eigen onderbroken titels die nog niet in de rails staan of nieuwer zijn. Eén kaart per titel.
     */
    fun continueEntries(
        rails: KronixHomeRails,
        local: List<WatchProgressEntry>,
        limit: Int = CONTINUE_LIMIT,
    ): List<WatchProgressEntry> {
        val merged = ArrayList<WatchProgressEntry>()
        val index = HashMap<String, Int>()
        fun titleKey(entry: WatchProgressEntry): String? {
            val tmdb = entry.tmdbId?.takeIf { it > 0 } ?: return null
            return "${if (entry.isEpisode) "t" else "m"}$tmdb"
        }
        fun add(item: WatchProgressEntry) {
            val key = titleKey(item) ?: return
            val position = index[key]
            if (position != null) {
                if (item.updatedAt > merged[position].updatedAt) {
                    // De nieuwere lokale kaart wint voor de voortgang, maar de gegevens die alleen
                    // Kronix' rail kent (aflevering, ondertitel, beeld, logo, "N te gaan") blijven.
                    val previous = merged[position]
                    merged[position] = item.copy(
                        subtitle = item.subtitle ?: previous.subtitle,
                        seriesTitle = item.seriesTitle ?: previous.seriesTitle,
                        season = item.season ?: previous.season,
                        episode = item.episode ?: previous.episode,
                        posterUrl = item.posterUrl ?: previous.posterUrl,
                        backdropUrl = item.backdropUrl ?: previous.backdropUrl,
                        logoUrl = item.logoUrl ?: previous.logoUrl,
                        episodesLeft = item.episodesLeft ?: previous.episodesLeft,
                    )
                }
            } else {
                index[key] = merged.size
                merged += item
            }
        }
        for (raw in rails.continueItems) railEntry(raw, upNext = false)?.let(::add)
        for (raw in rails.next) railEntry(raw, upNext = true)?.let(::add)
        for (item in local) add(item)
        return merged.sortedByDescending { it.updatedAt }.take(limit.coerceAtLeast(0))
    }

    /** Eén rail-item van Kronix als kaart voor "Verder kijken", of `null` als het geen titel met TMDB-id is. */
    fun railEntry(raw: KronixHomeItem, upNext: Boolean): WatchProgressEntry? {
        val parts = raw.contentID.split(':')
        if (parts.size < 3 || parts[0] != "tmdb") return null
        val tmdbId = parts[2].toLongOrNull()?.takeIf { it > 0 } ?: return null
        val backdrop = raw.backdrop?.let { KronixSocialRule.posterUrl(it) }
        val logo = raw.logo?.let { KronixSocialRule.posterUrl(it) }
        // Kronix geeft soms de ruwe TMDB-sleutel als titel mee; die hoort niet op een kaart.
        val title = cleanEntryTitle(raw.title)
        val isMovie = raw.kind == "movie" || parts[1] == "movie"
        if (isMovie) {
            return WatchProgressEntry(
                contentId = raw.contentID,
                kind = "movie",
                title = title,
                queryTitle = title,
                tmdbId = tmdbId,
                backdropUrl = backdrop,
                logoUrl = logo,
                positionSeconds = 0.0,
                durationSeconds = 0.0,
                updatedAt = raw.updatedAt,
                remotePercent = if (upNext) null else raw.percent,
                isUpNext = upNext,
            )
        }
        val season = raw.season ?: parts.getOrNull(3)?.toIntOrNull() ?: return null
        val episode = raw.episode ?: parts.getOrNull(4)?.toIntOrNull() ?: return null
        return WatchProgressEntry(
            contentId = raw.contentID,
            kind = "episode",
            title = title,
            subtitle = raw.episodeTitle,
            seriesTitle = title,
            queryTitle = title,
            season = season,
            episode = episode,
            tmdbId = tmdbId,
            backdropUrl = backdrop,
            logoUrl = logo,
            episodesLeft = raw.episodesLeft?.takeIf { it > 0 },
            positionSeconds = 0.0,
            durationSeconds = 0.0,
            updatedAt = raw.updatedAt,
            remotePercent = if (upNext) null else raw.percent,
            isUpNext = upNext,
        )
    }

    private fun titleKey(isMovie: Boolean, tmdbId: Int?, title: String): String =
        if (tmdbId != null && tmdbId > 0) {
            "tmdb:${if (isMovie) "movie" else "tv"}:$tmdbId"
        } else {
            "kronix:cal:${title.trim().lowercase(Locale.ROOT)}"
        }

    /** De agenda van Kronix als herinneringen voor "Binnenkort": alleen wat je nog niet zag. */
    fun reminders(calendar: List<KronixCalendarRow>): List<NowReminder> = calendar
        .filterNot { it.watched }
        .mapNotNull { row ->
            val date = row.date.trim()
            if (!DATE.matches(date)) return@mapNotNull null
            val isMovie = row.kind == "movie"
            val code = if (isMovie) null else "S%02dE%02d".format(Locale.ROOT, row.season, row.episode)
            NowReminder(
                titleKey = titleKey(isMovie, row.tmdbID, row.title),
                title = row.title,
                isMovie = isMovie,
                tmdbId = row.tmdbID?.takeIf { it > 0 }?.toLong(),
                posterUrl = row.backdrop?.let { KronixSocialRule.posterUrl(it) },
                airDate = date,
                episodeCode = code,
                episodeName = row.name.trim().takeIf { it.isNotEmpty() },
                seasonMark = row.seasonMark,
            )
        }

    /** Het clearlogo per titel (zelfde sleutel als [reminders]) uit de agenda van Kronix. */
    fun calendarLogos(calendar: List<KronixCalendarRow>): Map<String, String> {
        val logos = HashMap<String, String>()
        for (row in calendar) {
            val logo = row.logo?.let { KronixSocialRule.posterUrl(it) } ?: continue
            val key = titleKey(row.kind == "movie", row.tmdbID, row.title)
            logos.putIfAbsent(key, logo)
        }
        return logos
    }

    private val DATE = Regex("""\d{4}-\d{2}-\d{2}""")
}
