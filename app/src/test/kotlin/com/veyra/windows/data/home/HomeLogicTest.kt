package com.veyra.windows.data.home

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.personal.NowLogic
import com.veyra.windows.data.personal.NowReminder
import com.veyra.windows.data.playback.WatchProgressEntry
import com.veyra.windows.data.trakt.TraktCalendarEntry
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeLogicTest {
    private fun item(id: Int, kind: MediaKind = MediaKind.Movie, title: String = "Titel $id", backdrop: String? = "/b$id.jpg") =
        CatalogItem(
            id = id,
            kind = kind,
            title = title,
            overview = "",
            posterPath = null,
            backdropPath = backdrop,
            year = "2024",
            rating = null,
        )

    private fun reminder(key: String, title: String, date: String?, episode: String? = null, movie: Boolean = false) =
        NowReminder(
            titleKey = key,
            title = title,
            isMovie = movie,
            airDate = date,
            episodeCode = episode,
        )

    @Test
    fun spotlightSkipsTitlesWithoutBackdropAndDuplicates() {
        val items = listOf(
            item(1),
            item(1, kind = MediaKind.Series, title = "Zelfde nummer, andere soort"),
            item(2, backdrop = null),
            item(3),
            item(1),
        )
        val spotlight = HomeLogic.spotlight(items)
        assertEquals(listOf("Movie-1", "Series-1", "Movie-3"), spotlight.map { it.key })
    }

    @Test
    fun rotationWrapsAroundAndResumesAfterTheLastShown() {
        assertEquals(6, HomeLogic.ROTATION_SECONDS)
        assertEquals(8, HomeLogic.CATALOG_ROTATION_SECONDS)
        assertTrue(HomeLogic.shouldRotate(3, hovered = false, playerOpen = false, rotates = true))
        assertFalse(HomeLogic.shouldRotate(3, hovered = true, playerOpen = false, rotates = true))
        assertFalse(HomeLogic.shouldRotate(3, hovered = false, playerOpen = true, rotates = true))
        assertFalse(HomeLogic.shouldRotate(3, hovered = false, playerOpen = false, rotates = false))
        assertFalse(HomeLogic.shouldRotate(1, hovered = false, playerOpen = false, rotates = true))
        assertEquals(1, HomeLogic.nextIndex(0, 3))
        assertEquals(0, HomeLogic.nextIndex(2, 3))
        assertEquals(0, HomeLogic.nextIndex(5, 1))
        assertEquals(0, HomeLogic.nextIndex(3, 0))

        assertEquals(1, HomeLogic.resumeIndex("a", listOf("a", "b", "c")))
        assertEquals(2, HomeLogic.resumeIndex("b", listOf("a", "b", "c")))
        assertEquals(0, HomeLogic.resumeIndex("c", listOf("a", "b", "c")))
        assertEquals(0, HomeLogic.resumeIndex("onbekend", listOf("a", "b", "c")))
        assertEquals(0, HomeLogic.resumeIndex(null, listOf("a", "b", "c")))
        assertEquals(0, HomeLogic.resumeIndex("a", emptyList()))
    }

    @Test
    fun genresUseDutchNamesForMoviesAndSeries() {
        assertEquals(listOf("Actie", "Sciencefiction"), HomeLogic.genreNames(MediaKind.Movie, listOf(28, 878, 53)).take(2))
        assertEquals("Actie, Sciencefiction", HomeLogic.genreLabel(MediaKind.Movie, listOf(28, 878)))
        assertEquals("Actie & avontuur", HomeLogic.genreLabel(MediaKind.Series, listOf(10759)))
        assertEquals("Sciencefiction", HomeLogic.genreLabel(MediaKind.Series, listOf(10765)))
        assertEquals("", HomeLogic.genreLabel(MediaKind.Movie, listOf(999999)))
    }

    @Test
    fun chooseLogoPrefersPrimaryLanguageThenFallbackThenLanguageNeutral() {
        val primary = LogoOption("/nl.png", "nl", 5.0, 4.0)
        val fallback = LogoOption("/en.png", "en", 8.0, 4.0)
        val neutral = LogoOption("/neutral.png", null, 9.0, 4.0)
        val chosen = HomeLogic.chooseLogo(listOf(fallback, neutral, primary), "nl", "en", "Gewone titel")
        assertEquals(primary, chosen)
        assertEquals(fallback, HomeLogic.chooseLogo(listOf(fallback, neutral), "nl", "en", "Gewone titel"))
        assertEquals(neutral, HomeLogic.chooseLogo(listOf(neutral), "nl", "en", "Gewone titel"))
        // Binnen dezelfde taalgroep wint de hoogste waardering.
        val high = LogoOption("/high.png", "nl", 7.5, 4.0)
        val higher = LogoOption("/higher.png", "nl", 8.5, 4.0)
        assertEquals(higher, HomeLogic.chooseLogo(listOf(high, higher), "nl", "en", "Gewone titel"))
    }

    @Test
    fun chooseLogoSkipsSvgAndPrefersWideLogoForSubtitledTitles() {
        val svg = LogoOption("/logo.svg", "nl", 10.0, 4.0)
        val png = LogoOption("/logo.png", "nl", 1.0, 4.0)
        assertEquals(png, HomeLogic.chooseLogo(listOf(svg, png), "nl", "en", "Gewone titel"))

        val square = LogoOption("/square.png", "nl", 9.0, 1.2)
        val wide = LogoOption("/wide.png", "nl", 6.0, 4.2)
        assertEquals(
            wide,
            HomeLogic.chooseLogo(listOf(square, wide), "nl", "en", "Monster: The Lizzie Borden Story"),
        )
        // Alleen een smal vierkant merk: liever geen logo dan een onleesbaar vierkant.
        assertNull(HomeLogic.chooseLogo(listOf(square), "nl", "en", "Monster: The Lizzie Borden Story"))
        assertFalse(HomeLogic.hasSubtitle("Gewone titel"))
        assertTrue(HomeLogic.hasSubtitle("Monster: The Lizzie Borden Story"))
        assertFalse(HomeLogic.hasSubtitle("Film: Deel"), "één woord na de dubbele punt is geen ondertitel")
    }

    @Test
    fun chooseLogoReturnsNullWhenNothingUsable() {
        assertNull(HomeLogic.chooseLogo(emptyList(), "nl", "en", "Titel"))
        assertNull(HomeLogic.chooseLogo(listOf(LogoOption("/a.svg", "nl", 5.0, 4.0)), "nl", "en", "Titel"))
    }

    @Test
    fun clockAndDateAreDutch() {
        val moment = LocalDateTime.of(2026, 12, 27, 21, 5)
        assertEquals("21:05", HomeLogic.clockText(moment))
        assertEquals("zondag 27 december", HomeLogic.dateText(moment))
    }

    @Test
    fun mergeRemindersKeepsStoredAndAddsDerivedOnce() {
        val stored = listOf(reminder("serie-1", "Mijn herinnering", "2027-01-05"))
        val derived = listOf(
            reminder("serie-1", "Zelfde sleutel", "2027-01-09"),
            reminder("serie-2", "Nieuwe aflevering", "2027-01-10", episode = "S02E03"),
        )
        val merged = HomeLogic.mergeReminders(stored, derived)
        assertEquals(listOf("serie-1", "serie-2"), merged.map { it.titleKey })
        assertEquals("Mijn herinnering", merged.first().title)
        assertEquals(stored + derived.drop(1), merged)
    }

    @Test
    fun mergeRemindersKeepsOneCardPerTitleEvenWhenDerivedRepeats() {
        // Kronix' agenda kan meerdere afleveringen van dezelfde serie bevatten; de eerstvolgende telt.
        val derived = listOf(
            reminder("serie-1", "Latere aflevering", "2027-01-20", episode = "S02E02"),
            reminder("serie-1", "Eerstvolgende", "2027-01-10", episode = "S02E01"),
            reminder("serie-2", "Zonder datum", null),
            reminder("film-1", "Film", "2027-01-15", movie = true),
        )
        val merged = HomeLogic.mergeReminders(emptyList(), derived)
        assertEquals(listOf("serie-1", "film-1", "serie-2"), merged.map { it.titleKey })
        assertEquals("Eerstvolgende", merged.first().title)
        // De rij "Binnenkort" krijgt zo unieke sleutels per kaart.
        val upcoming = HomeLogic.upcoming(merged, LocalDate.of(2026, 12, 28))
        assertEquals(upcoming.size, upcoming.map { it.reminder.titleKey }.distinct().size)
        assertEquals("Eerstvolgende", upcoming.first { it.reminder.titleKey == "serie-1" }.reminder.title)
    }

    @Test
    fun upcomingSkipsPastRemindersAndLabelsTheDate() {
        val today = LocalDate.of(2026, 12, 27)
        val items = listOf(
            reminder("oud", "Al voorbij", "2026-12-20"),
            reminder("vandaag", "Vandaag", "2026-12-27", episode = "S01E02"),
            reminder("morgen", "Morgen", "2026-12-28", episode = "S01E03"),
            reminder("zonder", "Onbekend", null, movie = true),
            reminder("serie", "Gewoon", "2026-12-28"),
        )
        val upcoming = HomeLogic.upcoming(items, today)
        assertEquals(listOf("vandaag", "morgen", "serie", "zonder"), upcoming.map { it.reminder.titleKey })
        assertEquals("VANDAAG", upcoming[0].dateLabel.uppercase())
        assertEquals("S01E02", upcoming[0].detail)
        // Apple's `UpcomingItem.subtitle`: een film of serie zonder code heeft geen ondertitel
        // (niet "Film" of "Nieuwe aflevering"), en een generieke afleveringstitel valt weg.
        assertEquals("", upcoming.last().detail)
        assertEquals("", upcoming.first { it.reminder.titleKey == "serie" }.detail)
        assertEquals("S02E03", HomeLogic.upcomingDetail("S02E03", "Episode 3"))
        assertEquals("S02E03 · De verrassing", HomeLogic.upcomingDetail("S02E03", "De verrassing"))
        assertEquals("", HomeLogic.upcomingDetail(null, "De verrassing"))
        assertTrue(HomeLogic.isGenericEpisodeTitle("Aflevering 03", code = "S01E3"))
        assertFalse(HomeLogic.isGenericEpisodeTitle("Pilot", code = "S01E1"))
        // Het label bij "morgen" bestaat en de datum staat vóór de onbekende datum.
        assertTrue(upcoming[1].dateLabel.isNotBlank())
        assertEquals("Datum nog onbekend", upcoming.last().dateLabel)
        assertEquals(2, HomeLogic.upcoming(items, today, limit = 2).size)
    }

    @Test
    fun airingTimeFollowsApplesTimeText() {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.of(2026, 12, 28)
        val now = LocalDateTime.of(2026, 12, 28, 12, 0)
        fun at(date: LocalDate, hour: Int, minute: Int): Long =
            date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

        assertEquals("20:30", HomeLogic.airingTime(at(today, 20, 30), now))
        assertEquals("Morgen 20:30", HomeLogic.airingTime(at(today.plusDays(1), 20, 30), now))
        // Verder vooruit alleen de korte dag en maand, zonder uur.
        assertEquals("di 5 jan", HomeLogic.airingTime(at(LocalDate.of(2027, 1, 5), 20, 30), now))
        // Een datum zonder uur (middernacht) is geen tijdstip.
        assertEquals("Vandaag", HomeLogic.airingTime(at(today, 0, 0), now))
        assertEquals("Morgen", HomeLogic.airingTime(at(today.plusDays(1), 0, 0), now))
    }

    @Test
    fun upcomingDateLabelsAreShortLikeApple() {
        val today = LocalDate.of(2026, 12, 28)
        assertEquals("Vandaag", HomeLogic.upcomingDateLabel(today, today))
        assertEquals("Morgen", HomeLogic.upcomingDateLabel(today.plusDays(1), today))
        assertEquals("di 5 jan", HomeLogic.upcomingDateLabel(LocalDate.of(2027, 1, 5), today))
        assertEquals("Datum nog onbekend", HomeLogic.upcomingDateLabel(null, today))
    }

    @Test
    fun continueSubtitleAndCollectionCountAndRecommendationDetail() {
        val film = WatchProgressEntry(contentId = "m1", kind = "movie", title = "Film", queryTitle = "Film")
        assertEquals("Film", HomeLogic.continueSubtitle(film))

        val aflevering = WatchProgressEntry(
            contentId = "s1e2",
            kind = "episode",
            title = "De aftrap",
            subtitle = "Pilot",
            seriesTitle = "Serie",
            queryTitle = "Serie",
            season = 1,
            episode = 2,
        )
        assertEquals("S01E02 · Pilot", HomeLogic.continueSubtitle(aflevering))
        val zonderSubtitle = aflevering.copy(subtitle = null)
        assertEquals("S01E02", HomeLogic.continueSubtitle(zonderSubtitle))
        // Apple's `ContinueItem.subtitle`: een generieke afleveringstitel naast de code valt weg.
        assertEquals("S01E02", HomeLogic.continueSubtitle(aflevering.copy(subtitle = "Aflevering 2")))
        // Zonder code valt Apple terug op het jaartal van de serie, en anders op niets.
        val zonderAflevering = aflevering.copy(season = null, episode = null, subtitle = null, year = 2020)
        assertEquals("2020", HomeLogic.continueSubtitle(zonderAflevering))
        assertEquals("", HomeLogic.continueSubtitle(zonderAflevering.copy(year = null)))
        // Ook met een afleveringstitel maar zonder code toont Apple het jaar, niet de titel.
        assertEquals("2020", HomeLogic.continueSubtitle(aflevering.copy(season = null, episode = null, year = 2020)))

        assertEquals("1 titel", HomeLogic.collectionCount(1))
        assertEquals("3 titels", HomeLogic.collectionCount(3))

        val withGenre = item(5).copy(year = "2024", genreIds = listOf(28, 878))
        assertEquals("2024 · Actie, Sciencefiction", HomeLogic.recommendationDetail(withGenre))
        assertEquals("2024", HomeLogic.recommendationDetail(item(5)))
    }

    @Test
    fun upcomingMetExacteTijdToontHetUurEnBegintBinnenDertigMinuten() {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.of(2026, 12, 28)
        val now = LocalDateTime.of(2026, 12, 28, 19, 45)
        fun at(date: LocalDate, hour: Int, minute: Int): Long =
            date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
        val todayAt = at(today, 20, 0)
        // Apple's `VeyraHomeFormat.when`: met uur "Vandaag 20:00" / "Morgen 20:00", op middernacht
        // (datum zonder uur) alleen de dag.
        assertEquals("Vandaag 20:00", NowLogic.upcomingWhen(today, todayAt, today, zone))
        assertEquals("Vandaag", NowLogic.upcomingWhen(today, at(today, 0, 0), today, zone))
        assertEquals("Morgen 20:00", NowLogic.upcomingWhen(today.plusDays(1), at(today.plusDays(1), 20, 0), today, zone))
        val timed = reminder("vandaag", "Vandaag", "2026-12-28", episode = "S01E02").copy(airAt = todayAt)
        val dateOnly = reminder("zonder-uur", "Zonder uur", "2026-12-28").copy(airAt = at(today, 0, 0))
        val upcoming = HomeLogic.upcoming(listOf(timed, dateOnly), today)
        assertEquals("Vandaag 20:00", upcoming.first { it.reminder.titleKey == "vandaag" }.dateLabel)
        assertEquals("Vandaag", upcoming.first { it.reminder.titleKey == "zonder-uur" }.dateLabel)
        // Apple's `UpcomingBentoCard.startsSoon`: alleen binnen dertig minuten en nog niet begonnen.
        val nowMillis = now.atZone(zone).toInstant().toEpochMilli()
        assertTrue(HomeLogic.startsSoon(todayAt, nowMillis))
        assertFalse(HomeLogic.startsSoon(todayAt, at(today, 19, 29)))
        assertFalse(HomeLogic.startsSoon(todayAt, todayAt))
        assertFalse(HomeLogic.startsSoon(null, nowMillis))
    }

    @Test
    fun exacteTijdVultBewaardeHerinneringAanEnTmdbIdVoorkomtDubbeleKaart() {
        val stored = listOf(
            NowReminder(
                titleKey = "tmdb-t-5",
                title = "Serie",
                isMovie = false,
                tmdbId = 5,
                airDate = "2027-01-10",
                episodeCode = "S02E01",
            ),
        )
        val exact = NowReminder(
            titleKey = "tmdb:tv:5",
            title = "Serie",
            isMovie = false,
            tmdbId = 5,
            airDate = "2027-01-10",
            airAt = 1_800_000_000_000L,
            episodeCode = "S02E01",
        )
        val merged = HomeLogic.mergeReminders(stored, listOf(exact))
        assertEquals(1, merged.size)
        assertEquals("tmdb-t-5", merged.single().titleKey)
        assertEquals(exact.airAt, merged.single().airAt)
        // Een andere dag laat de bewaarde datum staan en vult geen uur van een andere uitzending in.
        val otherDay = HomeLogic.mergeReminders(stored, listOf(exact.copy(airDate = "2027-01-17")))
        assertEquals(1, otherDay.size)
        assertNull(otherDay.single().airAt)
    }

    @Test
    fun traktKalenderWordtBinnenkortEnVultDeTijdAan() {
        val zone = ZoneId.of("Europe/Amsterdam")
        val now = LocalDate.of(2026, 12, 28).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val todayAt = LocalDate.of(2026, 12, 28).atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
        val entries = listOf(
            TraktCalendarEntry(
                isMovie = false, tmdbId = 5, title = "Serie", season = 2, number = 3,
                episodeTitle = "De aflevering", airAt = todayAt,
            ),
            TraktCalendarEntry(
                isMovie = true, tmdbId = 10, title = "Film",
                airAt = LocalDate.of(2027, 1, 15).atStartOfDay(zone).toInstant().toEpochMilli(),
                isDateOnly = true,
            ),
            TraktCalendarEntry(
                isMovie = false, tmdbId = 6, title = "Oud", season = 1, number = 1,
                airAt = LocalDate.of(2026, 12, 27).atTime(20, 0).atZone(zone).toInstant().toEpochMilli(),
            ),
        )
        val reminders = NowLogic.remindersFromCalendar(entries, now, zone)
        assertEquals(listOf("tmdb:tv:5", "tmdb:movie:10"), reminders.map { it.titleKey })
        assertEquals("2026-12-28", reminders[0].airDate)
        assertEquals(todayAt, reminders[0].airAt)
        assertEquals("S02E03", reminders[0].episodeCode)
        assertNull(reminders[1].airAt)
        assertEquals("2027-01-15", reminders[1].airDate)
    }

    @Test
    fun smaakRedenGebruiktDeSterksteGenresEnEenRegio() {
        assertEquals("Misdaad en Drama", HomeLogic.tasteRailReason(listOf("crime", "drama", "comedy")))
        assertEquals("Misdaad · Scandinavië", HomeLogic.tasteRailReason(listOf("crime"), listOf("SE", "DK", "NO", "FI", "IS")))
        assertEquals("Misdaad · SE, DK", HomeLogic.tasteRailReason(listOf("crime"), listOf("SE", "DK")))
        assertNull(HomeLogic.tasteRailReason(emptyList()))
        assertNull(HomeLogic.regionName(emptyList()))
    }
}
