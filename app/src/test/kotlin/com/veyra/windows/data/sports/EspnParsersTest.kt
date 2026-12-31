package com.veyra.windows.data.sports

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EspnParsersTest {
    private val bel = SportsLeague.byId("bel.1")!!

    private val scoreboardJson = """
        {
          "events": [
            {
              "id": "401",
              "date": "2026-12-27T15:00Z",
              "season": { "type": 2 },
              "status": { "type": { "name": "STATUS_IN_PROGRESS", "state": "in", "completed": false, "shortDetail": "67'" } },
              "competitions": [{
                "venue": { "fullName": "Jan Breydel" },
                "competitors": [
                  {
                    "homeAway": "home",
                    "score": "2",
                    "team": { "id": "570", "displayName": "Club Brugge KV", "abbreviation": "BRU", "logo": "https://a.espncdn.com/i/teamlogos/soccer/500/570.png", "color": "0a4c9c", "alternateColor": "000000" }
                  },
                  {
                    "homeAway": "away",
                    "score": { "displayValue": "1", "value": 1 },
                    "team": { "id": "576", "displayName": "Anderlecht", "abbreviation": "AND" }
                  }
                ],
                "broadcasts": [{ "names": ["ESPN+", "NL", "ESPN+"] }],
                "details": [
                  { "yellowCard": true, "team": { "id": "570" }, "athletesInvolved": [{ "displayName": "J. Speler" }], "clock": { "displayValue": "34'" } }
                ]
              }]
            },
            {
              "id": "402",
              "date": "2026-12-27T19:00Z",
              "status": { "type": { "name": "STATUS_FINAL", "state": "post", "completed": true, "shortDetail": "FT" } },
              "competitions": [{
                "competitors": [
                  { "homeAway": "away", "score": 17, "team": { "id": "12", "displayName": "Team A", "abbreviation": "TA" } },
                  { "homeAway": "home", "score": { "displayValue": "24", "value": 24 }, "team": { "id": "13", "displayName": "Team B", "abbreviation": "TB" } }
                ]
              }]
            },
            {
              "id": "403",
              "date": "2026-12-27T21:00Z",
              "status": { "type": { "name": "STATUS_SCHEDULED", "state": "pre", "completed": false } },
              "competitions": [{
                "competitors": [
                  { "homeAway": "home", "curatedRank": { "current": 4 }, "team": { "id": "333", "displayName": "Alabama" } },
                  { "homeAway": "away", "curatedRank": { "current": 99 }, "team": { "id": "2", "displayName": "Auburn" } }
                ]
              }]
            },
            {
              "id": "404",
              "date": "2026-12-27T22:00Z",
              "status": { "type": { "name": "STATUS_POSTPONED", "state": "post", "completed": false, "shortDetail": "Uitgesteld" } },
              "competitions": [{
                "competitors": [
                  { "homeAway": "home", "team": { "id": "200", "displayName": "Home" } },
                  { "homeAway": "away", "team": { "id": "201", "displayName": "Away" } }
                ]
              }]
            }
          ]
        }
    """.trimIndent()

    @Test
    fun scoreboardParsesPhasesScoresBroadcasterCardsAndNamespace() {
        val matches = EspnParsers.parseScoreboard(scoreboardJson, bel)
        assertEquals(4, matches.size)

        val live = matches[0]
        assertEquals("bel.1:401", live.id)
        assertEquals(Instant.parse("2026-12-27T15:00:00Z").toEpochMilli(), live.date)
        assertEquals("soccer:570", live.home.id)
        assertEquals("soccer:576", live.away.id)
        assertEquals("2", live.homeScore)
        assertEquals("1", live.awayScore)
        assertEquals(SportsMatch.Phase.Live, live.phase)
        assertEquals("67'", live.detail)
        assertEquals("Jan Breydel", live.venue)
        assertEquals("ESPN+ · NL", live.tvBroadcast)
        assertEquals(1, live.cards.size)
        assertFalse(live.cards[0].isRed)
        assertEquals("570", live.cards[0].teamId)
        assertEquals("J. Speler", live.cards[0].player)
        assertEquals("34'", live.cards[0].minute)
        assertEquals("LIVE · 67'", live.statusLabel(java.time.ZoneOffset.UTC))

        val finished = matches[1]
        assertEquals(SportsMatch.Phase.Finished, finished.phase)
        assertEquals("24", finished.homeScore)
        assertEquals("17", finished.awayScore)

        val scheduled = matches[2]
        assertEquals(SportsMatch.Phase.Scheduled, scheduled.phase)
        assertEquals(4, scheduled.homeRank)
        assertNull(scheduled.awayRank)
        assertEquals("#4 Alabama – Auburn", scheduled.rankedTitle)
        assertFalse(scheduled.showsScore)

        val postponed = matches[3]
        assertEquals(SportsMatch.Phase.Postponed, postponed.phase)
        assertEquals("Uitgesteld", postponed.detail)
    }

    @Test
    fun scoreboardRespectsRankedOnlyAndPostseasonOnly() {
        val top25 = SportsLeague.byId("college-football-top25")!!
        val ranked = EspnParsers.parseScoreboard(scoreboardJson, top25)
        assertEquals(listOf("college-football-top25:403"), ranked.map { it.id })
        assertEquals("football/college-football:333", ranked[0].home.id)

        val postseason = SportsLeague.byId("college-football-postseason")!!
        assertTrue(EspnParsers.parseScoreboard(scoreboardJson, postseason).isEmpty())

        // Alleen event 401 is een bowl/play-off (season.type 3); de rest valt weg.
        val bowlOnly = scoreboardJson.replace("\"season\": { \"type\": 2 }", "\"season\": { \"type\": 3 }")
        assertEquals(listOf("college-football-postseason:401"), EspnParsers.parseScoreboard(bowlOnly, postseason).map { it.id })
    }

    @Test
    fun scoreboardLiveFootballSituation() {
        val json = """
            {
              "events": [{
                "id": "77",
                "date": "2026-12-27T18:00Z",
                "status": { "type": { "name": "STATUS_IN_PROGRESS", "state": "in", "completed": false, "shortDetail": "Q3 04:21" } },
                "competitions": [{
                  "situation": {
                    "shortDownDistanceText": "3rd & 5",
                    "possessionText": "BUF 35",
                    "homeTimeouts": 2,
                    "awayTimeouts": 3,
                    "lastPlay": { "text": "Pass complete for 12 yards" }
                  },
                  "competitors": [
                    { "homeAway": "home", "score": { "value": 14 }, "team": { "id": "2", "displayName": "Buffalo Bills", "abbreviation": "BUF" } },
                    { "homeAway": "away", "score": { "value": 10 }, "team": { "id": "15", "displayName": "Miami Dolphins", "abbreviation": "MIA" } }
                  ]
                }]
              }]
            }
        """.trimIndent()
        val nfl = SportsLeague.byId("nfl")!!
        val match = EspnParsers.parseScoreboard(json, nfl).single()
        assertEquals("football/nfl:2", match.home.id)
        assertEquals("14", match.homeScore)
        assertEquals("3rd & 5 · BUF 35", match.situation)
        assertEquals("2–3", match.timeouts)
        assertEquals("Pass complete for 12 yards", match.lastPlay)
    }

    @Test
    fun teamsParseLogosAccentAndNamespace() {
        val json = """
            {
              "sports": [{
                "leagues": [{
                  "teams": [
                    {
                      "team": {
                        "id": 2555,
                        "displayName": "Buffalo Bills",
                        "abbreviation": "BUF",
                        "color": "00338d",
                        "alternateColor": "c60c30",
                        "logos": [{ "href": "https://a.espncdn.com/i/teamlogos/nfl/500/buf.png" }]
                      }
                    },
                    {
                      "team": {
                        "id": 12,
                        "displayName": "Team Zonder Logo",
                        "logo": "javascript:alert(1)"
                      }
                    }
                  ]
                }]
              }]
            }
        """.trimIndent()
        val teams = EspnParsers.parseTeams(json, "football/nfl")
        assertEquals(2, teams.size)
        assertEquals("football/nfl:2555", teams[0].id)
        assertEquals("Buffalo Bills", teams[0].name)
        assertEquals("BUF", teams[0].abbreviation)
        assertEquals("https://a.espncdn.com/i/teamlogos/nfl/500/buf.png", teams[0].logoUrl)
        assertEquals(0xc60c30, teams[0].accentRgb)
        assertEquals("Team Zonder Logo", teams[1].name)
        assertEquals("TEA", teams[1].abbreviation)
        assertNull(teams[1].logoUrl)
    }

    @Test
    fun standingsParseSoccerAndUsColumns() {
        val soccerJson = """
            {
              "name": "Premier League",
              "children": [{
                "id": "1",
                "name": "Premier League",
                "standings": {
                  "entries": [
                    {
                      "team": { "id": "364", "displayName": "Liverpool", "logos": [{ "href": "https://a.espncdn.com/i/teamlogos/soccer/500/364.png" }] },
                      "stats": [
                        { "name": "gamesPlayed", "value": 18, "displayValue": "18" },
                        { "name": "pointDifferential", "value": 15, "displayValue": "+15" },
                        { "name": "points", "value": 40, "displayValue": "40" },
                        { "name": "rank", "value": 2, "displayValue": "2" }
                      ]
                    },
                    {
                      "team": { "id": "359", "displayName": "Arsenal" },
                      "stats": [
                        { "name": "gamesPlayed", "value": 18, "displayValue": "18" },
                        { "name": "pointDifferential", "value": 20, "displayValue": "+20" },
                        { "name": "points", "value": 43, "displayValue": "43" },
                        { "name": "rank", "value": 1, "displayValue": "1" }
                      ]
                    }
                  ]
                }
              }]
            }
        """.trimIndent()
        val groups = EspnParsers.parseStandings(soccerJson, null)
        assertEquals(1, groups.size)
        val group = groups[0]
        assertEquals("Premier League", group.name)
        assertEquals(listOf("G", "+/-", "Pnt"), group.headers)
        assertEquals(listOf("Arsenal", "Liverpool"), group.rows.map { it.name })
        assertEquals(listOf("18", "+20", "43"), group.rows[0].columns)
        assertEquals(1, group.rows[0].rank)
        assertEquals("https://a.espncdn.com/i/teamlogos/soccer/500/364.png", group.rows[1].logoUrl)

        val usJson = """
            {
              "standings": {
                "entries": [{
                  "team": { "id": "2", "displayName": "Buffalo Bills" },
                  "stats": [
                    { "name": "wins", "value": 10, "displayValue": "10" },
                    { "name": "losses", "value": 4, "displayValue": "4" },
                    { "name": "ties", "value": 0, "displayValue": "0" },
                    { "name": "winPercent", "value": 0.714, "displayValue": ".714" },
                    { "name": "streak", "value": 2, "displayValue": "W2" },
                    { "name": "overall", "displayValue": "10-4" }
                  ]
                }]
              }
            }
        """.trimIndent()
        val usGroup = EspnParsers.parseStandings(usJson, null).single()
        assertEquals(listOf("W-V", "%", "Reeks"), usGroup.headers)
        assertEquals(listOf("10-4", ".714", "W2"), usGroup.rows.single().columns)
        assertEquals(1, usGroup.rows.single().rank)
    }

    @Test
    fun standingsGroupFilterChoosesOneConference() {
        val json = """
            {
              "children": [
                {
                  "id": "8", "name": "SEC",
                  "standings": { "entries": [{ "team": { "id": "333", "displayName": "Alabama" }, "stats": [{ "name": "wins", "value": 9 }, { "name": "losses", "value": 3 }] }] }
                },
                {
                  "id": "1", "name": "ACC",
                  "standings": { "entries": [{ "team": { "id": "200", "displayName": "Clemson" }, "stats": [{ "name": "wins", "value": 8 }, { "name": "losses", "value": 4 }] }] }
                }
              ]
            }
        """.trimIndent()
        val filtered = EspnParsers.parseStandings(json, "8")
        assertEquals(listOf("SEC"), filtered.map { it.name })
        assertEquals(2, EspnParsers.parseStandings(json, null).size)
    }

    @Test
    fun newsParsesArticlesAndRejectsBadLinks() {
        val json = """
            {
              "articles": [
                {
                  "headline": "Winst voor Club Brugge",
                  "description": "Een late goal bezorgde de thuisploeg drie punten.",
                  "links": { "web": { "href": "https://www.espn.com/soccer/story/1" } },
                  "images": [{ "url": "https://a.espncdn.com/photo/1.jpg" }]
                },
                {
                  "headline": "Artikel zonder link",
                  "links": { "web": { "href": "javascript:alert(1)" } }
                },
                { "description": "Geen kop" }
              ]
            }
        """.trimIndent()
        val items = EspnParsers.parseNews(json)
        assertEquals(2, items.size)
        assertEquals("Winst voor Club Brugge", items[0].headline)
        assertEquals("https://www.espn.com/soccer/story/1", items[0].url)
        assertEquals("https://a.espncdn.com/photo/1.jpg", items[0].imageUrl)
        assertEquals("Een late goal bezorgde de thuisploeg drie punten.", items[0].summary)
        assertNull(items[1].url)
        assertEquals("Artikel zonder link", items[1].id)
    }

    @Test
    fun summaryParsesStatsPlaysRostersAndHighlights() {
        val json = """
            {
              "boxscore": {
                "teams": [
                  {
                    "team": { "displayName": "Club Brugge KV" },
                    "statistics": [
                      { "name": "possession", "label": "Balbezit", "displayValue": "58%" },
                      { "name": "shots", "label": "Schoten", "displayValue": "14" }
                    ]
                  },
                  {
                    "team": { "displayName": "Anderlecht" },
                    "statistics": [
                      { "name": "possession", "label": "Balbezit", "displayValue": "42%" },
                      { "name": "shots", "label": "Schoten", "displayValue": "8" }
                    ]
                  }
                ]
              },
              "keyEvents": [
                { "text": "Doelpunt van Club Brugge", "clock": { "displayValue": "23'" }, "period": 1, "team": { "displayName": "Club Brugge KV" } }
              ],
              "rosters": [
                {
                  "team": { "displayName": "Club Brugge KV" },
                  "roster": [
                    { "athlete": { "displayName": "Simon Mignolet" }, "position": { "abbreviation": "GK" }, "jersey": "22", "starter": true },
                    { "athlete": { "displayName": "Reserve Speler" }, "position": { "abbreviation": "MF" }, "jersey": "8", "starter": false }
                  ]
                }
              ],
              "videos": [
                {
                  "id": 9001,
                  "headline": "Samenvatting Club Brugge – Anderlecht",
                  "duration": 154,
                  "thumbnail": "https://a.espncdn.com/thumb/9001.jpg",
                  "links": { "source": { "href": "https://media.espn.com/clip-9001.mp4" } }
                },
                {
                  "id": 9002,
                  "headline": "Lees het verslag",
                  "links": { "web": { "href": "https://www.espn.com/article/9002" } }
                }
              ]
            }
        """.trimIndent()
        val detail = EspnParsers.parseSummary(json)
        assertEquals("Club Brugge KV", detail.homeName)
        assertEquals("Anderlecht", detail.awayName)
        assertEquals(2, detail.stats.size)
        assertEquals(SportsMatchStatRow("possession", "Balbezit", "58%", "42%"), detail.stats[0])
        assertEquals(1, detail.plays.size)
        assertEquals("K1 23'", detail.plays[0].clock)
        assertEquals("Doelpunt van Club Brugge", detail.plays[0].text)
        assertEquals("Club Brugge KV", detail.plays[0].team)
        assertFalse(detail.lineupTitleIsLeaders)
        val lineup = detail.lineups.single()
        assertEquals("Club Brugge KV", lineup.title)
        assertEquals("22  Simon Mignolet", lineup.entries[0].title)
        assertEquals("GK", lineup.entries[0].detail)
        assertEquals("8  Reserve Speler", lineup.entries[1].title)
        assertEquals("MF · wissel", lineup.entries[1].detail)
        val highlight = detail.highlights.single()
        assertEquals("9001", highlight.id)
        assertEquals("Samenvatting Club Brugge – Anderlecht", highlight.headline)
        assertEquals("2:34", highlight.duration)
        assertEquals("https://media.espn.com/clip-9001.mp4", highlight.videoUrl)
        assertEquals("https://a.espncdn.com/thumb/9001.jpg", highlight.thumbnailUrl)
    }

    @Test
    fun summaryLeadersWhenNoRoster() {
        val json = """
            {
              "leaders": [{
                "team": { "displayName": "Buffalo Bills" },
                "leaders": [{
                  "displayName": "Passing Yards",
                  "leaders": [{ "athlete": { "displayName": "Josh Allen" }, "displayValue": "312 YDS" }]
                }]
              }]
            }
        """.trimIndent()
        val detail = EspnParsers.parseSummary(json)
        assertTrue(detail.lineupTitleIsLeaders)
        val group = detail.lineups.single()
        assertEquals("Buffalo Bills", group.title)
        assertEquals("Josh Allen", group.entries[0].title)
        assertEquals("Passing Yards · 312 YDS", group.entries[0].detail)
    }

    @Test
    fun teamScheduleParsesResultAndOpponent() {
        val json = """
            {
              "events": [
                {
                  "id": "500",
                  "date": "2026-12-20T18:00Z",
                  "competitions": [{
                    "competitors": [
                      { "homeAway": "home", "winner": true, "score": { "displayValue": "3" }, "team": { "id": "359", "displayName": "Arsenal" } },
                      { "homeAway": "away", "winner": false, "score": "1", "team": { "id": "363", "displayName": "Chelsea", "logos": [{ "href": "https://a.espncdn.com/i/teamlogos/soccer/500/363.png" }] } }
                    ]
                  }]
                },
                {
                  "id": "501",
                  "date": "2026-12-27T18:00Z",
                  "competitions": [{
                    "competitors": [
                      { "homeAway": "home", "team": { "id": "363", "displayName": "Chelsea" } },
                      { "homeAway": "away", "team": { "id": "359", "displayName": "Arsenal" } }
                    ]
                  }]
                }
              ]
            }
        """.trimIndent()
        val games = EspnParsers.parseTeamSchedule(json, "359")
        assertEquals(2, games.size)
        val home = games[0]
        assertEquals("500", home.id)
        assertEquals("Chelsea", home.opponent)
        assertEquals("https://a.espncdn.com/i/teamlogos/soccer/500/363.png", home.opponentLogo)
        assertTrue(home.isHome)
        assertEquals("3", home.myScore)
        assertEquals("1", home.opponentScore)
        assertEquals(true, home.won)
        val away = games[1]
        assertFalse(away.isHome)
        assertNull(away.myScore)
        assertNull(away.won)
        assertNotNull(away.date)
    }

    @Test
    fun rosterParsesGroupedAndFlatLists() {
        val grouped = EspnParsers.parseRoster("""
            {
              "athletes": [
                { "position": "quarterback", "items": [{ "displayName": "Josh Allen", "jersey": "17", "position": { "abbreviation": "QB" } }] },
                { "position": "running back", "items": [{ "displayName": "James Cook", "jersey": "4", "position": { "abbreviation": "RB" } }] }
              ]
            }
        """.trimIndent())
        assertEquals(listOf("Quarterback", "Running back"), grouped.map { it.title })
        assertEquals("17  Josh Allen", grouped[0].entries[0].title)
        assertEquals("QB", grouped[0].entries[0].detail)

        val flat = EspnParsers.parseRoster("""
            {
              "athletes": [
                { "displayName": "Bukayo Saka", "jersey": "7", "position": { "abbreviation": "RW" } }
              ]
            }
        """.trimIndent())
        assertEquals(1, flat.size)
        assertEquals("selectie", flat[0].id)
        assertEquals("", flat[0].title)
        assertEquals("7  Bukayo Saka", flat[0].entries[0].title)
        assertEquals("RW", flat[0].entries[0].detail)
    }

    @Test
    fun rankingsParseApTop25AndPollHelpers() {
        val json = """
            {
              "rankings": [
                {
                  "name": "AP Top 25",
                  "shortName": "AP Top 25",
                  "ranks": [
                    {
                      "current": 1, "recordSummary": "12-0", "points": 1620, "trend": "+1",
                      "team": { "id": "333", "location": "Alabama", "name": "Crimson Tide", "displayName": "Alabama Crimson Tide", "logos": [{ "href": "https://a.espncdn.com/i/teamlogos/ncaa/500/333.png" }] }
                    },
                    {
                      "current": 2, "recordSummary": "11-1", "points": 1580, "trend": "-",
                      "team": { "id": "61", "location": "Georgia", "name": "Bulldogs", "displayName": "Georgia Bulldogs" }
                    }
                  ]
                },
                {
                  "name": "USA Today Coaches Poll",
                  "ranks": [
                    { "current": 1, "team": { "id": "61", "location": "Georgia", "name": "Bulldogs" } }
                  ]
                }
              ]
            }
        """.trimIndent()
        val lists = EspnParsers.parseRankings(json)
        assertEquals(2, lists.size)
        val ap = EspnParsers.apTop25(lists)!!
        assertEquals("AP Top 25", ap.name)
        assertEquals(2, ap.entries.size)
        assertEquals("Alabama Crimson Tide", ap.entries[0].name)
        assertEquals(1, ap.entries[0].rank)
        assertEquals("12-0", ap.entries[0].record)
        assertEquals("1620", ap.entries[0].points)
        assertEquals("333", ap.entries[0].teamId)
        assertEquals("+1", ap.entries[0].trend)

        val standings = EspnParsers.pollStandings(lists).single()
        assertEquals(listOf("W-V", "Ptn", "Trend"), standings.headers)
        assertEquals(listOf("12-0", "1620", "+1"), standings.rows[0].columns)
        assertEquals(listOf("11-1", "1580", "–"), standings.rows[1].columns)

        assertEquals(mapOf("333" to 1, "61" to 2), EspnParsers.pollRanks(lists))
        assertTrue(EspnParsers.hasPoll("football/college-football"))
        assertFalse(EspnParsers.hasPoll("football/nfl"))

        val sec = SportsLeague.byId("college-football-sec")!!
        val favorite = EspnParsers.rowAsTeam(standings.rows[0], sec)
        assertEquals("football/college-football:333", favorite.id)
        assertEquals("Alabama Crimson Tide", favorite.name)
        assertEquals("ALA", favorite.abbreviation)
        assertEquals("football/college-football", SportsLeague.teamNamespace(sec.path))
        assertEquals("college-football-sec", favorite.leagueId)

        val soccerLeague = SportsLeague.byId("uefa.champions")!!
        assertEquals("soccer", SportsLeague.teamNamespace(soccerLeague.path))
    }

    @Test
    fun datesParseAllEspnForms() {
        val expected = Instant.parse("2026-12-27T19:00:00Z").toEpochMilli()
        assertEquals(expected, EspnParsers.parseEspnDate("2026-12-27T19:00Z"))
        assertEquals(expected, EspnParsers.parseEspnDate("2026-12-27T19:00:00Z"))
        assertEquals(expected, EspnParsers.parseEspnDate("2026-12-27T20:00+01:00"))
        assertEquals(expected, EspnParsers.parseEspnDate("2026-12-27T20:00:00+01:00"))
        assertNull(EspnParsers.parseEspnDate(""))
        assertNull(EspnParsers.parseEspnDate("morgen"))
    }

    @Test
    fun postseasonGamesCarryTheBowlName() {
        val postseason = SportsLeague.byId("college-football-postseason")!!
        val json = """
            {
              "events": [
                {
                  "id": "410",
                  "date": "2027-01-01T18:00:00Z",
                  "season": { "type": 3 },
                  "competitions": [
                    {
                      "notes": [
                        { "type": "event", "headline": "College Football Playoff Quarterfinal at the Goodyear Cotton Bowl Classic" }
                      ],
                      "competitors": [
                        { "homeAway": "home", "team": { "id": "52", "displayName": "Ohio State Buckeyes" } },
                        { "homeAway": "away", "team": { "id": "61", "displayName": "Georgia Bulldogs" } }
                      ]
                    }
                  ],
                  "status": { "type": { "name": "STATUS_SCHEDULED", "state": "pre", "completed": false } }
                },
                {
                  "id": "411",
                  "date": "2027-01-02T18:00:00Z",
                  "season": { "type": 3 },
                  "competitions": [
                    {
                      "notes": [
                        { "type": "event", "headline": "College Football Playoff Quarterfinal at the Rose Bowl Presented by Prudential" }
                      ],
                      "competitors": [
                        { "homeAway": "home", "team": { "id": "52", "displayName": "Ohio State Buckeyes" } },
                        { "homeAway": "away", "team": { "id": "61", "displayName": "Georgia Bulldogs" } }
                      ]
                    }
                  ],
                  "status": { "type": { "name": "STATUS_SCHEDULED", "state": "pre", "completed": false } }
                }
              ]
            }
        """.trimIndent()
        val matches = EspnParsers.parseScoreboard(json, postseason)
        assertEquals("Goodyear Cotton Bowl Classic", matches.first { it.id.endsWith(":410") }.bowlName)
        assertEquals("Rose Bowl", matches.first { it.id.endsWith(":411") }.bowlName)
        assertEquals("Goodyear Cotton Bowl Classic", matches.first { it.id.endsWith(":410") }.cardCompetition)
    }

    @Test
    fun theSportsDbSearchParsesBadgeAndFiltersSport() {
        val json = """
            {
              "teams": [
                { "idTeam": "133604", "strTeam": "Arsenal", "strTeamShort": "ARS", "strSport": "Soccer", "strBadge": "https://r2.thesportsdb.com/images/media/team/badge/abc.png", "strColour1": "#EF0107" },
                { "idTeam": "134149", "strTeam": "Los Angeles Lakers", "strSport": "Basketball", "strBadge": "https://r2.thesportsdb.com/images/media/team/badge/lal.png" },
                { "idTeam": "999", "strTeam": "Zonder Badge", "strSport": "Soccer", "strBadge": "" }
              ]
            }
        """.trimIndent()
        val soccer = TheSportsDbClient.parseSearchTeams(json, "Soccer")
        assertEquals(1, soccer.size)
        val arsenal = soccer[0]
        assertEquals("tsdb:133604", arsenal.id)
        assertEquals("Arsenal", arsenal.name)
        assertEquals("ARS", arsenal.abbreviation)
        assertEquals("https://r2.thesportsdb.com/images/media/team/badge/abc.png/medium", arsenal.logoUrl)
        assertEquals(2, TheSportsDbClient.parseSearchTeams(json).size)
    }
}
