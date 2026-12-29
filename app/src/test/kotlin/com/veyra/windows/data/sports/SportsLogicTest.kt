package com.veyra.windows.data.sports

import java.nio.file.Files
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SportsLogicTest {
    private val bel = SportsLeague.byId("bel.1")!!
    private val nfl = SportsLeague.byId("nfl")!!
    private val nba = SportsLeague.byId("nba")!!

    private fun team(id: String, name: String, logo: String? = null) =
        SportsTeam(id = id, name = name, abbreviation = name.take(3).uppercase(), logoUrl = logo)

    private fun match(
        id: String,
        league: SportsLeague = bel,
        date: Long = 1_000L,
        home: SportsTeam = team("soccer:1", "Club Brugge"),
        away: SportsTeam = team("soccer:2", "Anderlecht"),
        phase: SportsMatch.Phase = SportsMatch.Phase.Scheduled,
        homeScore: String? = null,
        awayScore: String? = null,
    ) = SportsMatch(
        id = id,
        league = league,
        date = date,
        home = home,
        away = away,
        homeScore = homeScore,
        awayScore = awayScore,
        phase = phase,
    )

    @Test
    fun highlightsPutsLiveAndFavoritesFirstAndDedupes() {
        val fav = "soccer:1"
        val liveFavorite = match("live-fav", date = 300, phase = SportsMatch.Phase.Live, homeScore = "1", awayScore = "0")
        val liveOther = match("live-other", date = 100, phase = SportsMatch.Phase.Live, home = team("soccer:3", "Gent"), away = team("soccer:4", "Genk"))
        val scheduledFavorite = match("sch-fav", date = 200)
        val finished = match("fin", date = 50, phase = SportsMatch.Phase.Finished, homeScore = "2", awayScore = "2")
        val top25 = SportsLeague.byId("college-football-top25")!!
        val top25Match = match(
            "top25",
            league = top25,
            date = 700,
            phase = SportsMatch.Phase.Live,
            home = team("football/college-football:333", "Alabama"),
            away = team("football/college-football:2", "Auburn"),
        )

        val result = SportsLogic.highlights(listOf(finished, scheduledFavorite, liveOther, liveFavorite, top25Match), setOf(fav))
        // Op volgorde: live favoriet, live overig, live Top 25, programma favoriet, uitslag.
        assertEquals(listOf("live-fav", "live-other", "top25", "sch-fav", "fin"), result.map { it.id })

        val duplicated = SportsLogic.highlights(
            listOf(
                match("conf", league = SportsLeague.byId("college-football-sec")!!, date = 500),
                match("ranked", league = top25, date = 500),
            ),
            emptySet(),
        )
        // Conference wint van de Top 25-kopie.
        assertEquals(listOf("conf"), duplicated.map { it.id })
    }

    @Test
    fun visibleFixturesKeepsOneLinePerMatchAcrossCompetitions() {
        val big12 = SportsLeague.byId("college-football-big12")!!
        val bigTen = SportsLeague.byId("college-football-big-ten")!!
        val top25 = SportsLeague.byId("college-football-top25")!!
        val ohio = team("football/college-football:194", "Ohio State")
        val michigan = team("football/college-football:130", "Michigan")
        val duplicateA = match("dup", date = 900, league = bel)
        val duplicateB = match("dup", date = 900, league = nfl)
        val conferenceFirst = match("conf-1", league = big12, date = 5_000, home = ohio, away = michigan)
        val conferenceSecond = match("conf-2", league = bigTen, date = 5_000, home = ohio, away = michigan)
        val rankedCopy = match("ranked", league = top25, date = 5_000, home = ohio, away = michigan)
        val rankedAlone = match(
            "ranked-alone",
            league = top25,
            date = 7_000,
            home = team("football/college-football:87", "Notre Dame"),
            away = team("football/college-football:99", "Navy"),
        )
        // De vaste competitievolgorde beslist welke conference de wedstrijd bezit, niet de antwoordvolgorde.
        val order = mapOf(big12.id to 1, bigTen.id to 0, top25.id to 2)
        val visible = SportsLogic.visibleFixtures(
            listOf(duplicateA, duplicateB, conferenceFirst, conferenceSecond, rankedCopy, rankedAlone),
            order,
        )
        assertEquals(listOf("dup", "conf-2", "ranked-alone"), visible.map { it.id })
        // Zonder de conferences is een Top 25-wedstrijd gewoon zichtbaar.
        assertEquals(listOf("ranked"), SportsLogic.visibleFixtures(listOf(rankedCopy), order).map { it.id })
    }

    @Test
    fun visibleAppliesFilterSearchAndOnlyFavorites() {
        val live = match(
            "l",
            phase = SportsMatch.Phase.Live,
            home = team("soccer:10", "RSC Anderlecht"),
            away = team("soccer:11", "Club Brugge"),
        )
        val upcoming = match("u", date = 2_000, home = team("soccer:20", "Gent"), away = team("soccer:21", "Genk"))
        val finished = match(
            "f",
            date = 500,
            phase = SportsMatch.Phase.Finished,
            home = team("soccer:30", "Standard"),
            away = team("soccer:31", "Charleroi"),
        )
        val list = listOf(finished, live, upcoming)

        // Altijd op wedstrijdtijd: 500 (f), 1000 (l), 2000 (u).
        assertEquals(listOf("f", "l", "u"), SportsLogic.visible(list, SportsFilter.All).map { it.id })
        assertEquals(listOf("l"), SportsLogic.visible(list, SportsFilter.Live).map { it.id })
        assertEquals(listOf("u"), SportsLogic.visible(list, SportsFilter.Upcoming).map { it.id })
        assertEquals(listOf("f"), SportsLogic.visible(list, SportsFilter.Results).map { it.id })

        assertEquals(listOf("l"), SportsLogic.visible(list, SportsFilter.All, query = "anderlecht").map { it.id })
        assertEquals(listOf("f", "l", "u"), SportsLogic.visible(list, SportsFilter.All, query = "  ").map { it.id })
        assertEquals(listOf("f", "l", "u"), SportsLogic.visible(list, SportsFilter.All, query = "pro league").map { it.id })
        assertEquals(listOf("l"), SportsLogic.visible(list, SportsFilter.All, query = "pro league", favorites = setOf("soccer:10"), onlyFavorites = true).map { it.id })
    }

    @Test
    fun withBadgesOnlyFillsMissingLogos() {
        val withLogo = team("soccer:1", "Club Brugge", logo = "https://espn.example/1.png")
        val withoutLogo = team("soccer:2", "Anderlecht")
        val m = match("m", home = withLogo, away = withoutLogo)
        val enriched = SportsLogic.withBadges(listOf(m), mapOf("anderlecht" to "https://badge.example/and.png", "club brugge" to "https://badge.example/bru.png"))
        val result = enriched.single()
        assertEquals("https://espn.example/1.png", result.home.logoUrl)
        assertEquals("https://badge.example/and.png", result.away.logoUrl)
        assertEquals(listOf(m), SportsLogic.withBadges(listOf(m), emptyMap()))
        assertEquals(listOf(m), SportsLogic.withBadges(listOf(m), mapOf("onbekend" to "https://badge.example/x.png")))
    }

    @Test
    fun visibleScoresRespectSpoilerProtection() {
        val finished = match("f", phase = SportsMatch.Phase.Finished, homeScore = "2", awayScore = "1")
        val scheduled = match("s", phase = SportsMatch.Phase.Scheduled)
        assertEquals("2" to "1", SportsLogic.visibleScores(finished, hideScores = false))
        assertEquals(null to null, SportsLogic.visibleScores(finished, hideScores = true))
        assertEquals(null to null, SportsLogic.visibleScores(scheduled, hideScores = false))
    }

    @Test
    fun groupedByLeagueFollowsCatalogOrderAndMerges() {
        val nflMatch = match("n", league = nfl, date = 400, home = team("football/nfl:1", "Bills"), away = team("football/nfl:2", "Dolphins"))
        val belMatch = match("b", league = bel, date = 300)
        val nbaMatch = match("k", league = nba, date = 500, home = team("basketball/nba:1", "Celtics"), away = team("basketball/nba:2", "Lakers"))
        val grouped = SportsLogic.groupedByLeague(listOf(nflMatch, nbaMatch, belMatch))
        assertEquals(listOf("bel.1", "nfl", "nba"), grouped.map { it.first.id })

        val current = listOf(belMatch, nflMatch)
        // Mislukte aanvraag (null): oude wedstrijden van die competitie blijven staan.
        val kept = SportsLogic.mergeLeague(current, "bel.1", fresh = null) { true }
        assertEquals(listOf("b", "n"), kept.map { it.id })
        // Geslaagde aanvraag: vervangt de competitie, maar laat een uitgeschakelde competitie weg.
        val fresh = listOf(match("b2", league = bel, date = 100))
        val merged = SportsLogic.mergeLeague(current, "bel.1", fresh) { it != "nfl" }
        assertEquals(listOf("b2"), merged.map { it.id })
    }

    @Test
    fun onDayAndFormatRespectZone() {
        val amsterdam = ZoneId.of("Europe/Amsterdam")
        val start = Instant.parse("2026-12-27T00:00:00+01:00").toEpochMilli()
        val end = Instant.parse("2026-12-28T00:00:00+01:00").toEpochMilli()
        val inDay = match("in", date = start + 3_600_000)
        val before = match("before", date = start - 1)
        val atEnd = match("at-end", date = end)
        val onDay = SportsLogic.onDay(listOf(atEnd, before, inDay), start, amsterdam)
        assertEquals(listOf("in"), onDay.map { it.id })

        val lateEvening = Instant.parse("2026-12-27T23:30:00+01:00").toEpochMilli()
        assertEquals("2026-12-27", java.time.Instant.ofEpochMilli(SportsFormat.startOfDay(lateEvening, amsterdam)).atZone(amsterdam).toLocalDate().toString())
        assertEquals("Vandaag 23:30", SportsFormat.whenLabel(lateEvening, nowMillis = Instant.parse("2026-12-27T10:00:00+01:00").toEpochMilli(), zone = amsterdam))
        assertEquals("Morgen 23:30", SportsFormat.whenLabel(lateEvening, nowMillis = Instant.parse("2026-12-26T10:00:00+01:00").toEpochMilli(), zone = amsterdam))
        assertEquals("Vandaag", SportsFormat.dayName(lateEvening, nowMillis = Instant.parse("2026-12-27T10:00:00+01:00").toEpochMilli(), zone = amsterdam))
    }

    @Test
    fun activeLeaguesUsesEnabledSets() {
        val all = SportsLeague.all.mapTo(HashSet()) { it.id }
        val allCategories = SportCategory.entries.toSet()
        assertEquals(SportsLeague.all, SportsLogic.activeLeagues(all, allCategories))
        val onlyFootball = SportsLogic.activeLeagues(all, setOf(SportCategory.Football))
        assertTrue(onlyFootball.isNotEmpty())
        assertTrue(onlyFootball.all { it.sport == SportCategory.Football })
        assertTrue(SportsLogic.activeLeagues(emptySet(), allCategories).isEmpty())
    }

    @Test
    fun teamSearchNormalizesAccentsAndAbbreviations() {
        val anderlecht = SportsTeam("soccer:576", "RSC Anderlecht", "AND")
        val genk = SportsTeam("soccer:5", "KRC Genk", "GNK")
        assertTrue(SportsTeamSearch.matches(anderlecht, "anderlecht"))
        assertTrue(SportsTeamSearch.matches(anderlecht, "AND"))
        assertTrue(SportsTeamSearch.matches(anderlecht, "  rsc "))
        assertFalse(SportsTeamSearch.matches(genk, "anderlecht"))
        assertFalse(SportsTeamSearch.matches(anderlecht, "   "))
        assertEquals("sporting", SportsTeamSearch.normalize("Sporting"))
        assertEquals("ecole", SportsTeamSearch.normalize("École"))
    }

    @Test
    fun favoriteTeamKeepsLeagueAndStoreRoundTrips() {
        val dir = Files.createTempDirectory("veyra-sports-test")
        try {
            val file = dir.resolve("sports.json")
            val store = SportsStore(file)
            assertTrue(store.enabledCategories().containsAll(SportCategory.entries))
            assertEquals(SportsLeague.all.size, store.enabledLeagues().size)
            assertFalse(store.hideScores())
            assertTrue(store.extraTeamBadges())

            val bruges = SportsTeam("soccer:570", "Club Brugge KV", "BRU", "https://a.espncdn.com/i/teamlogos/soccer/500/570.png")
            store.toggleFavorite(bruges, bel)
            assertTrue(store.isFavoriteTeam("soccer:570"))
            assertEquals("bel.1", store.favoriteTeams().single().leagueId)
            // Tweede keer toggelen haalt het team weer weg.
            store.toggleFavorite(bruges, bel)
            assertFalse(store.isFavoriteTeam("soccer:570"))
            store.setFavorite(bruges, favorite = true, league = bel)

            val reloaded = SportsStore(file)
            assertEquals(listOf("soccer:570"), reloaded.favoriteIds().toList())
            assertEquals("Club Brugge KV", reloaded.favoriteTeams().single().name)
            assertEquals("bel.1", reloaded.favoriteTeams().single().leagueId)

            reloaded.setCategory(SportCategory.Basketball, enabled = false)
            assertFalse(reloaded.isCategoryEnabled(SportCategory.Basketball))
            assertFalse(reloaded.isLeagueEnabled("nba"))
            assertFalse(reloaded.isLeagueEnabled("euroleague"))
            assertEquals(SportsLeague.all.count { it.sport != SportCategory.Basketball }, reloaded.enabledLeagues().size)
            // Eén basketballcompetitie uitzetten en daarna de NBA aanzetten in de uitstaande sport:
            // de sport springt weer aan, de NBA ook, EuroLeague blijft uit.
            reloaded.setLeague("euroleague", enabled = false)
            reloaded.setLeague("nba", enabled = true)
            assertTrue(reloaded.isCategoryEnabled(SportCategory.Basketball))
            assertTrue(reloaded.isLeagueEnabled("nba"))
            assertFalse(reloaded.isLeagueEnabled("euroleague"))

            reloaded.setHideScores(true)
            reloaded.setExtraTeamBadges(false)
            val again = SportsStore(file)
            assertTrue(again.hideScores())
            assertFalse(again.extraTeamBadges())
            assertTrue(again.isLeagueEnabled("nba"))
            assertFalse(again.isLeagueEnabled("euroleague"))
        } finally {
            Files.walk(dir).sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }

    @Test
    fun badgeStoreKeysByLowercaseNameAndPersists() {
        val dir = Files.createTempDirectory("veyra-badges-test")
        try {
            val file = dir.resolve("sports-badges.json")
            val store = SportsBadgeStore(file)
            assertNull(store.get("Arsenal"))
            store.put("Arsenal", "https://badge.example/arsenal.png")
            assertEquals("https://badge.example/arsenal.png", store.get("arsenal"))
            assertEquals("https://badge.example/arsenal.png", store.get(" ARSENAL "))
            val reloaded = SportsBadgeStore(file)
            assertNotNull(reloaded.get("Arsenal"))
            assertEquals("https://badge.example/arsenal.png", reloaded.get("Arsenal"))
        } finally {
            Files.walk(dir).sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }

    @Test
    fun matchEndTimeFollowsSportDurationLikeApple() {
        val kickoff = 1_000_000L
        assertEquals(110 * 60_000L, match("soccer", league = bel, date = kickoff).endDate - kickoff)
        assertEquals(150 * 60_000L, match("basketball", league = nba, date = kickoff).endDate - kickoff)
        assertEquals(200 * 60_000L, match("football", league = nfl, date = kickoff).endDate - kickoff)
        assertEquals(kickoff + 110 * 60_000L, match("soccer", league = bel, date = kickoff).endDate)
    }

    @Test
    fun theSportsDbSportForEachCategory() {
        assertEquals("Soccer", SportCategory.Football.theSportsDbSport())
        assertEquals("American Football", SportCategory.AmericanFootball.theSportsDbSport())
        assertEquals("Basketball", SportCategory.Basketball.theSportsDbSport())
    }
}
