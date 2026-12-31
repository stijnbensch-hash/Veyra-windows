package com.veyra.windows.data.home

import com.veyra.windows.data.iptv.IptvCatchUpRule
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.data.sports.SportCategory
import com.veyra.windows.data.sports.SportsLeague
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.data.sports.SportsTeam
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NowTimedLogicTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private fun ms(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    // 29 december 2026, 15:00.
    private val now = ms(2026, 12, 29, 15, 0)
    private val minute = 60_000L
    private val league = SportsLeague("bel.1", "Belgische Pro League", "soccer/bel.1", SportCategory.Football)

    private fun team(id: String) = SportsTeam(id, "Team $id", id.uppercase())

    private fun match(
        id: String,
        home: String,
        away: String,
        date: Long,
        phase: SportsMatch.Phase = SportsMatch.Phase.Scheduled,
        homeScore: String? = null,
        awayScore: String? = null,
        detail: String = "",
    ) = SportsMatch(
        id = id,
        league = league,
        date = date,
        home = team(home),
        away = team(away),
        homeScore = homeScore,
        awayScore = awayScore,
        phase = phase,
        detail = detail,
    )

    private fun channel(id: String, name: String = "Zender $id") = IptvChannel(
        id = id,
        name = name,
        streamUrl = "http://example.com/live/user/pass/$id.ts",
        catchUp = IptvCatchUpRule("append", days = 3),
    )

    private fun programme(channelId: String, title: String, start: Long, end: Long, subtitle: String = "") =
        IptvProgramme(channelId = channelId, title = title, start = start, end = end, subtitle = subtitle)

    @Test
    fun groupForFollowsAppleNowGrouping() {
        assertEquals(NowTimedGroup.Teams, NowTimedLogic.groupFor(true, false, now + 30 * minute, now, zone))
        assertEquals(NowTimedGroup.Now, NowTimedLogic.groupFor(false, true, now, now, zone))
        // Een tijdstip binnen een kwartier rond nu is "Nu", ook zonder live-vlag.
        assertEquals(NowTimedGroup.Now, NowTimedLogic.groupFor(false, false, now + 10 * minute, now, zone))
        assertEquals(NowTimedGroup.Now, NowTimedLogic.groupFor(false, false, now - 10 * minute, now, zone))
        // "Zojuist" is wat al voorbij is; "Later vandaag" wat vandaag nog begint.
        assertEquals(NowTimedGroup.Recent, NowTimedLogic.groupFor(false, false, now - 30 * minute, now, zone))
        assertEquals(NowTimedGroup.Soon, NowTimedLogic.groupFor(false, false, now + 3 * 60 * minute, now, zone))
        // Een tijdstip zonder uur valt in geen van de tijdvakken zonder tijd: dan telt alleen de
        // live-vlag of het favoriete team.
        assertNull(NowTimedLogic.groupFor(false, false, null, now, zone))
        // Een andere dag is Apple's dagrij ("Binnenkort · wo 9 dec") en staat niet op Home.
        assertNull(NowTimedLogic.groupFor(false, false, ms(2026, 12, 30, 12, 0), now, zone))
    }

    @Test
    fun liveFavoriteGoesToTeamsWithLiveLabelAndScore() {
        val live = match("m1", "club", "other", now - 30 * minute, SportsMatch.Phase.Live, "2", "1", detail = "67'")
        val items = NowTimedLogic.sportItems(listOf(live), setOf("club"), now, zone)
        assertEquals(1, items.size)
        val item = items.single()
        assertEquals(NowTimedGroup.Teams, item.group)
        assertEquals("SPORT · LIVE", item.label)
        assertTrue(item.live)
        assertTrue(item.favorite)
        assertEquals("67'", item.detail)
        assertNull(item.reason)
        assertEquals("2 - 1", item.scoreText(hideScores = false))
        assertNull(item.scoreText(hideScores = true))
        assertEquals("ribbon-sport-m1", item.dismissalKey)
    }

    @Test
    fun favoriteUpcomingGoesToTeamsEarliestThree() {
        val events = listOf(
            match("m4", "club", "d", now + 5 * 60 * minute),
            match("m2", "b", "club", now + 2 * 60 * minute),
            match("m3", "club", "c", now + 3 * 60 * minute),
            match("m1", "club", "a", now + 60 * minute),
        )
        val items = NowTimedLogic.sportItems(events, setOf("club"), now, zone)
        assertEquals(listOf("m1", "m2", "m3"), items.map { it.match.id })
        assertTrue(items.all { it.group == NowTimedGroup.Teams })
        assertTrue(items.all { it.label == "SPORT · STRAKS" })
    }

    @Test
    fun finishedFavoriteWithinWindowShowsFinalScoreAsTeam() {
        val recent = match("m1", "club", "other", now - 60 * minute, SportsMatch.Phase.Finished, "3", "2")
        val old = match("m2", "club", "other", now - 4 * 60 * minute, SportsMatch.Phase.Finished, "1", "0")
        val items = NowTimedLogic.sportItems(listOf(recent, old), setOf("club"), now, zone)
        val item = items.single()
        assertEquals("m1", item.match.id)
        assertEquals(NowTimedGroup.Teams, item.group)
        assertEquals("SPORT · EINDSTAND", item.label)
        assertEquals("Afgelopen", item.detail)
        assertEquals("3 - 2", item.scoreText(hideScores = false))
        assertNull(item.reason)
    }

    @Test
    fun nonFavoriteLiveGoesToNow() {
        val live = match("m1", "a", "b", now - 20 * minute, SportsMatch.Phase.Live, "0", "0", detail = "12'")
        val items = NowTimedLogic.sportItems(listOf(live), emptySet(), now, zone)
        val item = items.single()
        assertEquals(NowTimedGroup.Now, item.group)
        assertEquals("SPORT · LIVE", item.label)
        assertTrue(!item.favorite)
        assertEquals("12'", item.detail)
    }

    @Test
    fun upcomingTodayGoesToLaterTodayAndOtherDaysAreLeftOut() {
        val today = match("m1", "a", "b", now + 90 * minute)
        val tomorrow = match("m2", "c", "d", ms(2026, 12, 30, 20, 0))
        val items = NowTimedLogic.sportItems(listOf(today, tomorrow), emptySet(), now, zone)
        val item = items.single()
        assertEquals("m1", item.match.id)
        assertEquals(NowTimedGroup.Soon, item.group)
        assertEquals("SPORT · STRAKS", item.label)
        assertEquals("Begint over 1u 30min", item.reason)
        assertEquals("Start 16:30", item.detail)
    }

    @Test
    fun programmeItemsCollectLiveTonightAndMissed() {
        val c1 = channel("1", "Nederland 1")
        val liveShow = programme("1", "Live Show", now - 30 * minute, now + 30 * minute)
        val tonight = programme("1", "Nieuwe Serie", now + 150 * minute, now + 180 * minute, subtitle = "S1 A2")
        val missed = programme("1", "Gemiste Serie", ms(2026, 12, 28, 20, 0), ms(2026, 12, 28, 21, 0))
        val rows = listOf(HomeGuideRow(c1, listOf(liveShow, tonight, missed)))
        val followed = setOf(
            com.veyra.windows.data.iptv.GuideLogic.followKey("Nieuwe Serie"),
            com.veyra.windows.data.iptv.GuideLogic.followKey("Gemiste Serie"),
        )
        val items = NowTimedLogic.programmeItems(rows, followed, now, zone)

        val live = items.single { it.kind == TimedProgrammeKind.Live }
        assertEquals(NowTimedGroup.Now, live.group)
        assertEquals("LIVE NU", live.label)
        assertEquals("nog 30 min", live.detail)
        assertEquals("Nu live", live.reason)
        assertEquals("ribbon-live-1", live.dismissalKey)

        val soon = items.single { it.kind == TimedProgrammeKind.Tonight }
        assertEquals(NowTimedGroup.Soon, soon.group)
        // 17:30 is na 17:00: Apple noemt dat "VANAVOND LIVE"; binnen drie uur "Begint over 2u 30min".
        assertEquals("VANAVOND LIVE", soon.label)
        assertTrue(soon.detail.startsWith("17:30 · "))
        assertTrue(soon.detail.endsWith(" · S1 A2"))
        assertEquals("Begint over 2u 30min", soon.reason)
        assertTrue(soon.dismissalKey.startsWith("ribbon-tv-"))

        val gone = items.single { it.kind == TimedProgrammeKind.Missed }
        assertEquals(NowTimedGroup.Recent, gone.group)
        assertEquals("GEMIST", gone.label)
        assertEquals("Terugkijken", gone.reason)
        assertTrue(gone.detail.startsWith("Gisteren 20:00 · "))
        assertTrue(gone.dismissalKey.startsWith("ribbon-missed-"))
    }

    @Test
    fun todayEveningBeforeFiveIsTodayLive() {
        val c1 = channel("1", "Nederland 1")
        val today = programme("1", "Middagshow", now + 30 * minute, now + 90 * minute)
        val rows = listOf(HomeGuideRow(c1, listOf(today)))
        val items = NowTimedLogic.programmeItems(
            rows,
            setOf(com.veyra.windows.data.iptv.GuideLogic.followKey("Middagshow")),
            now,
            zone,
        )
        val item = items.single { it.kind == TimedProgrammeKind.Tonight }
        // 15:30 ligt binnen een kwartier? nee, 30 minuten: "Later vandaag" met "VANDAAG LIVE".
        assertEquals(NowTimedGroup.Soon, item.group)
        assertEquals("VANDAAG LIVE", item.label)
        assertEquals("Begint over 30 min", item.reason)
    }

    @Test
    fun missedWithoutCatchUpIsNotShown() {
        val plain = IptvChannel("1", "Zender 1", "https://example.com/stream1.m3u8")
        val missed = programme("1", "Gemiste Serie", ms(2026, 12, 28, 20, 0), ms(2026, 12, 28, 21, 0))
        val items = NowTimedLogic.programmeItems(
            listOf(HomeGuideRow(plain, listOf(missed))),
            setOf(com.veyra.windows.data.iptv.GuideLogic.followKey("Gemiste Serie")),
            now,
            zone,
        )
        assertTrue(items.none { it.kind == TimedProgrammeKind.Missed })
    }

    @Test
    fun seenBroadcastIsNotReportedAsMissed() {
        val c1 = channel("1", "Nederland 1")
        val start = ms(2026, 12, 28, 20, 0)
        val missed = programme("1", "Gemiste Serie", start, start + 60 * minute)
        val rows = listOf(HomeGuideRow(c1, listOf(missed)))
        val followed = setOf(com.veyra.windows.data.iptv.GuideLogic.followKey("Gemiste Serie"))
        val seen = com.veyra.windows.data.iptv.SeenBroadcast(
            key = com.veyra.windows.data.iptv.SeenBroadcastRule.key("Gemiste Serie"),
            start = start,
            end = start + 60 * minute,
        )
        val items = NowTimedLogic.programmeItems(
            rows,
            followed,
            now,
            zone,
            seenBroadcasts = listOf(seen),
        )
        assertTrue(items.none { it.kind == TimedProgrammeKind.Missed })
    }

    @Test
    fun timeTextFollowsApple() {
        assertEquals("20:00", NowTimedLogic.timeText(ms(2026, 12, 29, 20, 0), now, zone))
        assertEquals("Vandaag", NowTimedLogic.timeText(ms(2026, 12, 29, 0, 0), now, zone))
        assertEquals("Morgen 09:30", NowTimedLogic.timeText(ms(2026, 12, 30, 9, 30), now, zone))
        assertEquals("Morgen", NowTimedLogic.timeText(ms(2026, 12, 30, 0, 0), now, zone))
        assertTrue(NowTimedLogic.timeText(ms(2027, 1, 2, 12, 0), now, zone).startsWith("za 2 jan"))
    }

    @Test
    fun durationTextFollowsApple() {
        assertEquals("0 min", NowTimedLogic.durationText(0))
        assertEquals("45 min", NowTimedLogic.durationText(45))
        assertEquals("1u", NowTimedLogic.durationText(60))
        assertEquals("1u 20min", NowTimedLogic.durationText(80))
    }
}
