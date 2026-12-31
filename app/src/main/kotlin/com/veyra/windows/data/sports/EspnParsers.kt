package com.veyra.windows.data.sports

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Het omzetten van ESPN-antwoorden naar de Veyra-modellen. Dezelfde regels als Apple's
 * `ESPNScoreboard.matches`, `SportsLeagueExtrasService`, `SportsTeamDirectory` en
 * `SportsFavorites` (Shared/Sports), met dezelfde tolerantie voor wat ESPN per sport of endpoint
 * anders teruggeeft (score als tekst, getal of object; team-id als getal; ranglijst 99 = niet
 * gerangschikt; ESPN-datums met of zonder seconden).
 *
 * Alle functies zijn puur (tekst in, modellen uit), zodat ze zonder netwerk te testen zijn.
 */
object EspnParsers {
    /** Maximumaantal wedstrijden per scoreboard-aanvraag (Apple: `scoreboardLimit`). */
    const val SCOREBOARD_LIMIT = 500

    /** `/teams` levert met deze limiet de volledige lijst (Apple: `teamsLimit`). */
    const val TEAMS_LIMIT = 1000

    // MARK: - Scoreboard

    fun parseScoreboard(json: String, league: SportsLeague): List<SportsMatch> {
        val root = JSONObject(json)
        val events = root.optJSONArray("events") ?: return emptyList()
        val out = ArrayList<SportsMatch>()
        for (i in 0 until events.length()) {
            val event = events.optJSONObject(i) ?: continue
            val seasonType = event.optJSONObject("season")?.opt("type")?.let { intOrNull(it) }
            if (league.postseasonOnly && seasonType != 3) continue
            val eventId = event.str("id") ?: continue
            val date = parseEspnDate(event.str("date") ?: continue) ?: continue
            val competition = event.optJSONArray("competitions")?.optJSONObject(0) ?: continue
            val competitors = competition.optJSONArray("competitors") ?: continue
            var home: Competitor? = null
            var away: Competitor? = null
            for (c in 0 until competitors.length()) {
                val node = competitors.optJSONObject(c) ?: continue
                val parsed = parseCompetitor(node) ?: continue
                when (node.optString("homeAway")) {
                    "home" -> home = parsed
                    "away" -> away = parsed
                }
            }
            if (home == null || away == null) continue
            if (league.rankedOnly && home.rank == null && away.rank == null) continue

            val status = event.optJSONObject("status")?.optJSONObject("type")
            val typeName = status?.optString("name") ?: ""
            val state = status?.optString("state") ?: ""
            val completed = status?.optBoolean("completed", false) ?: false
            val exceptionalStates = listOf("POSTPONED", "CANCELED", "CANCELLED", "SUSPENDED", "DELAYED")
            val exceptional = exceptionalStates.any { typeName.uppercase().contains(it) }
            val phase = when {
                exceptional -> SportsMatch.Phase.Postponed
                completed -> SportsMatch.Phase.Finished
                state == "in" -> SportsMatch.Phase.Live
                else -> SportsMatch.Phase.Scheduled
            }
            val detail = status?.str("shortDetail") ?: status?.str("detail") ?: typeName
            val situation = competition.optJSONObject("situation")
            val namespace = SportsLeague.teamNamespace(league.path)
            out += SportsMatch(
                id = "${league.id}:$eventId",
                league = league,
                date = date,
                home = home.team.copy(id = "$namespace:${home.rawId}"),
                away = away.team.copy(id = "$namespace:${away.rawId}"),
                homeScore = home.score,
                awayScore = away.score,
                phase = phase,
                detail = detail,
                venue = competition.optJSONObject("venue")?.str("fullName"),
                tvBroadcast = parseTvBroadcast(competition),
                situation = if (phase == SportsMatch.Phase.Live) situationText(situation) else null,
                timeouts = if (phase == SportsMatch.Phase.Live) timeoutsText(situation) else null,
                lastPlay = if (phase == SportsMatch.Phase.Live) lastPlayText(situation) else null,
                cards = if (phase == SportsMatch.Phase.Live) cardEvents(competition.optJSONArray("details")) else emptyList(),
                homeRank = home.rank,
                awayRank = away.rank,
                bowlName = if (league.path == "football/college-football" && seasonType == 3) {
                    parseBowlName(competition)
                } else {
                    null
                },
            )
        }
        return out
    }

    /**
     * De naam van de bowl of play-offronde uit `competitions[0].notes`: ESPN zet daar in het
     * na-seizoen bijvoorbeeld "College Football Playoff Quarterfinal at the Goodyear Cotton Bowl
     * Classic". Het voorvoegsel vóór " at the " en "Presented by ..." vallen weg.
     */
    private fun parseBowlName(competition: JSONObject): String? {
        val notes = competition.optJSONArray("notes") ?: return null
        var headline: String? = null
        for (i in 0 until notes.length()) {
            val note = notes.optJSONObject(i) ?: continue
            val type = note.str("type")
            if (type != null && !type.equals("event", ignoreCase = true)) continue
            val text = note.str("headline")?.trim().orEmpty()
            if (text.isNotEmpty()) {
                headline = text
                break
            }
        }
        var name = headline ?: return null
        val atIndex = name.indexOf(" at the ", ignoreCase = true)
        if (atIndex >= 0) {
            val tail = name.substring(atIndex + " at the ".length).trim()
            if (tail.isNotEmpty()) name = tail
        }
        val presentedIndex = name.indexOf(" presented by ", ignoreCase = true)
        if (presentedIndex >= 0) {
            val head = name.substring(0, presentedIndex).trim()
            if (head.isNotEmpty()) name = head
        }
        return name
    }

    private class Competitor(
        val rawId: String,
        val team: SportsTeam,
        val score: String?,
        val rank: Int?,
    )

    private fun parseCompetitor(node: JSONObject): Competitor? {
        val teamNode = node.optJSONObject("team") ?: return null
        val rawId = text(teamNode.opt("id")) ?: ""
        val displayName = teamNode.str("displayName") ?: ""
        val abbreviation = teamNode.str("abbreviation")
            ?: displayName.take(3).uppercase()
        val color = teamNode.str("color")
        val alternateColor = teamNode.str("alternateColor")

        // Ranglijst (`curatedRank.current`), alleen bij college-sporten. 99 = niet gerangschikt.
        val rank = node.optJSONObject("curatedRank")?.opt("current")?.let { intOrNull(it) }
            ?.takeIf { it in 1..25 }

        // ESPN geeft de stand meestal als tekst ("2"), soms als getal of als object
        // ({"displayValue": "2", "value": 2}). Alle drie moeten werken.
        val score: String? = when (val raw = node.opt("score")) {
            null, JSONObject.NULL -> null
            is String -> raw
            is Number -> formatNumber(raw.toDouble())
            is JSONObject -> raw.str("displayValue") ?: raw.opt("value")?.let { numberOrNull(it) }?.let(::formatNumber)
            else -> null
        }

        val team = SportsTeam(
            id = rawId,
            name = displayName,
            abbreviation = abbreviation,
            logoUrl = validLogoUrl(teamNode.str("logo")) ?: bestLogoUrl(teamNode.optJSONArray("logos")),
            accentRgb = SportsTeam.accent(color, alternateColor),
        )
        return Competitor(rawId, team, score, rank)
    }

    private fun cardEvents(details: JSONArray?): List<SportsCardEvent> {
        if (details == null) return emptyList()
        val out = ArrayList<SportsCardEvent>()
        for (i in 0 until details.length()) {
            val detail = details.optJSONObject(i) ?: continue
            val isRed = detail.optBoolean("redCard", false)
            val isYellow = detail.optBoolean("yellowCard", false)
            if (!isRed && !isYellow) continue
            val teamId = detail.optJSONObject("team")?.let { text(it.opt("id")) } ?: continue
            val player = detail.optJSONArray("athletesInvolved")?.optJSONObject(0)?.str("displayName") ?: ""
            val minute = detail.optJSONObject("clock")?.str("displayValue") ?: ""
            val id = "$teamId|$minute|$player|${if (isRed) "R" else "Y"}"
            out += SportsCardEvent(id = id, isRed = isRed, teamId = teamId, minute = minute, player = player)
        }
        return out
    }

    private fun situationText(situation: JSONObject?): String? {
        if (situation == null) return null
        val downDistance = situation.str("shortDownDistanceText") ?: situation.str("downDistanceText")
        val possession = situation.str("possessionText")
        val parts = listOfNotNull(downDistance, possession).map { it.trim() }.filter { it.isNotEmpty() }
        return if (parts.isEmpty()) null else parts.joinToString(" · ")
    }

    private fun timeoutsText(situation: JSONObject?): String? {
        if (situation == null) return null
        val home = situation.opt("homeTimeouts")?.let { intOrNull(it) } ?: return null
        val away = situation.opt("awayTimeouts")?.let { intOrNull(it) } ?: return null
        return "$home–$away"
    }

    private fun lastPlayText(situation: JSONObject?): String? {
        val text = situation?.optJSONObject("lastPlay")?.str("text")?.trim()
        return if (text.isNullOrEmpty()) null else text
    }

    private fun parseTvBroadcast(competition: JSONObject): String? {
        val television = ArrayList<String>()
        val geo = competition.optJSONArray("geoBroadcasts")
        if (geo != null) {
            for (i in 0 until geo.length()) {
                val item = geo.optJSONObject(i) ?: continue
                val typeShort = item.optJSONObject("type")?.str("shortName")
                if (!typeShort.equals("TV", ignoreCase = true)) continue
                item.optJSONObject("media")?.str("shortName")?.let { television.add(it) }
            }
        }
        val names = ArrayList<String>()
        if (television.isNotEmpty()) {
            names.addAll(television)
        } else {
            val broadcasts = competition.optJSONArray("broadcasts")
            if (broadcasts != null) {
                for (i in 0 until broadcasts.length()) {
                    val list = broadcasts.optJSONObject(i)?.optJSONArray("names") ?: continue
                    for (j in 0 until list.length()) {
                        val name = list.optString(j)
                        if (name.isNotEmpty()) names.add(name)
                    }
                }
            }
        }
        val seen = HashSet<String>()
        val unique = ArrayList<String>()
        for (name in names) {
            val clean = name.trim()
            if (clean.isEmpty() || !seen.add(clean.lowercase())) continue
            unique.add(clean)
        }
        return if (unique.isEmpty()) null else unique.take(2).joinToString(" · ")
    }

    // MARK: - Teams (teamzoeklijst)

    fun parseTeams(json: String, leaguePath: String): List<SportsTeam> {
        val root = JSONObject(json)
        val sports = root.optJSONArray("sports") ?: return emptyList()
        val namespace = SportsLeague.teamNamespace(leaguePath)
        val out = ArrayList<SportsTeam>()
        for (i in 0 until sports.length()) {
            val leagues = sports.optJSONObject(i)?.optJSONArray("leagues") ?: continue
            for (l in 0 until leagues.length()) {
                val teams = leagues.optJSONObject(l)?.optJSONArray("teams") ?: continue
                for (t in 0 until teams.length()) {
                    val team = teams.optJSONObject(t)?.optJSONObject("team") ?: continue
                    val rawId = text(team.opt("id")) ?: continue
                    val displayName = team.str("displayName") ?: continue
                    val abbreviation = team.str("abbreviation") ?: displayName.take(3).uppercase()
                    val logo = bestLogoUrl(team.optJSONArray("logos")) ?: validLogoUrl(team.str("logo"))
                    out += SportsTeam(
                        id = "$namespace:$rawId",
                        name = displayName,
                        abbreviation = abbreviation,
                        logoUrl = logo,
                        accentRgb = SportsTeam.accent(team.str("color"), team.str("alternateColor")),
                    )
                }
            }
        }
        return out
    }

    // MARK: - Stand

    fun parseStandings(json: String, groupFilter: String?): List<SportsStandingGroup> {
        val root = JSONObject(json)
        val groups = ArrayList<SportsStandingGroup>()
        collectStandings(root, depth = 0, groupFilter = groupFilter, into = groups)
        return groups
    }

    private fun collectStandings(node: JSONObject, depth: Int, groupFilter: String?, into: MutableList<SportsStandingGroup>) {
        val standings = node.optJSONObject("standings")
        val entries = standings?.optJSONArray("entries")
        if (entries != null) {
            val nodeId = text(node.opt("id")) ?: ""
            if (groupFilter == null || groupFilter == nodeId || depth > 1) {
                val name = node.str("name") ?: ""
                standingGroup(name, nodeId, entries)?.let { into.add(it) }
            }
        }
        val children = node.optJSONArray("children") ?: return
        for (i in 0 until children.length()) {
            val child = children.optJSONObject(i) ?: continue
            collectStandings(child, depth + 1, groupFilter, into)
        }
    }

    private fun standingGroup(name: String, id: String, entries: JSONArray): SportsStandingGroup? {
        val rows = ArrayList<SportsStandingRow>()
        var soccer = false
        for (index in 0 until entries.length()) {
            val entry = entries.optJSONObject(index) ?: continue
            val team = entry.optJSONObject("team") ?: continue
            val stats = entry.optJSONArray("stats")

            class Stat(val value: Double?, val text: String?)

            fun stat(vararg wanted: String): Stat {
                if (stats == null) return Stat(null, null)
                for (w in wanted) {
                    for (i in 0 until stats.length()) {
                        val s = stats.optJSONObject(i) ?: continue
                        if (s.optString("name") == w) {
                            val value = s.opt("value")?.let { numberOrNull(it) }
                            val textValue = s.str("displayValue")
                            return Stat(value, textValue)
                        }
                    }
                }
                return Stat(null, null)
            }

            val teamId = text(team.opt("id")) ?: index.toString()
            val displayName = team.str("displayName") ?: team.str("name") ?: "?"
            val logo = team.optJSONArray("logos")?.optJSONObject(0)?.str("href")?.let(::validLogoUrl)
            val played = stat("gamesPlayed")
            val wins = stat("wins")
            val losses = stat("losses")
            val ties = stat("ties")
            val points = stat("points")
            val rankStat = stat("rank", "playoffSeed")
            val columns: List<String>
            if (played.value != null && points.value != null) {
                // Voetbal en vergelijkbaar: gespeeld, doelsaldo, punten.
                soccer = true
                val diff = stat("pointDifferential", "differential")
                columns = listOf(played.text ?: "-", diff.text ?: "-", points.text ?: "-")
            } else {
                val w = (wins.value ?: 0.0).toInt()
                val l = (losses.value ?: 0.0).toInt()
                val t = (ties.value ?: 0.0).toInt()
                val record = stat("overall").text ?: if (t > 0) "$w-$l-$t" else "$w-$l"
                val pct = stat("winPercent", "leagueWinPercent").text ?: "-"
                val streak = stat("streak").text ?: "-"
                columns = listOf(record, pct, streak)
            }
            rows += SportsStandingRow(
                id = "$id|$teamId",
                teamId = teamId,
                rank = rankStat.value?.toInt() ?: (index + 1),
                name = displayName,
                logoUrl = logo,
                columns = columns,
            )
        }
        if (rows.isEmpty()) return null
        val sorted = rows.sortedBy { it.rank }
        val headers = if (soccer) listOf("G", "+/-", "Pnt") else listOf("W-V", "%", "Reeks")
        return SportsStandingGroup(id = id.ifEmpty { name }, name = name, headers = headers, rows = sorted)
    }

    // MARK: - Nieuws

    fun parseNews(json: String): List<SportsNewsItem> {
        val root = JSONObject(json)
        val articles = root.optJSONArray("articles") ?: return emptyList()
        val out = ArrayList<SportsNewsItem>()
        for (i in 0 until articles.length()) {
            val article = articles.optJSONObject(i) ?: continue
            val headline = article.str("headline") ?: continue
            val link = article.optJSONObject("links")?.optJSONObject("web")?.str("href")?.let(::validHttpUrl)
            val image = article.optJSONArray("images")?.optJSONObject(0)?.str("url")
            out += SportsNewsItem(
                id = link ?: headline,
                headline = headline,
                summary = article.str("description"),
                url = link,
                imageUrl = image?.let(::validHttpUrl),
            )
        }
        return out
    }

    // MARK: - Wedstrijddetail (samenvatting)

    fun parseSummary(json: String): SportsMatchDetail {
        val root = JSONObject(json)
        var homeName = ""
        var awayName = ""
        val stats = ArrayList<SportsMatchStatRow>()
        val plays = ArrayList<SportsMatchPlay>()
        val lineups = ArrayList<SportsLineupGroup>()
        val highlights = ArrayList<SportsHighlight>()
        var leadersTitle = false

        // Teamstatistieken naast elkaar.
        val teams = root.optJSONObject("boxscore")?.optJSONArray("teams")
        if (teams != null && teams.length() >= 2) {
            val first = teams.optJSONObject(0)
            val second = teams.optJSONObject(1)
            if (first != null && second != null) {
                data class TeamStat(val key: String, val label: String, val value: String)

                fun name(node: JSONObject): String = node.optJSONObject("team")?.str("displayName") ?: ""
                fun teamStats(node: JSONObject): List<TeamStat> {
                    val list = node.optJSONArray("statistics") ?: return emptyList()
                    val out = ArrayList<TeamStat>()
                    for (i in 0 until list.length()) {
                        val s = list.optJSONObject(i) ?: continue
                        val key = s.str("name") ?: s.str("label") ?: continue
                        val value = text(s.opt("displayValue")) ?: continue
                        out += TeamStat(key, s.str("label") ?: key, value)
                    }
                    return out
                }
                homeName = name(first)
                awayName = name(second)
                val a = teamStats(first)
                val b = teamStats(second)
                val bByKey = b.associateBy { it.key }
                for (entry in a) {
                    val other = bByKey[entry.key] ?: continue
                    stats += SportsMatchStatRow(id = entry.key, label = entry.label, home = entry.value, away = other.value)
                }
            }
        }

        // Verloop: belangrijke momenten, anders scorende acties, anders commentaar.
        fun clockOf(item: JSONObject): String {
            val clock = item.optJSONObject("clock")?.str("displayValue")
                ?: item.optJSONObject("time")?.str("displayValue") ?: ""
            val periodNode = item.opt("period")
            val period = when (periodNode) {
                is JSONObject -> text(periodNode.opt("number"))
                else -> text(periodNode)
            }
            val parts = listOfNotNull(period?.let { "K$it" }, clock.takeIf { it.isNotEmpty() })
            return parts.joinToString(" ")
        }

        fun collectPlays(key: String, textOf: (JSONObject) -> String?): List<SportsMatchPlay> {
            val array = root.optJSONArray(key) ?: return emptyList()
            val out = ArrayList<SportsMatchPlay>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val line = textOf(item) ?: continue
                if (line.isEmpty()) continue
                out += SportsMatchPlay(
                    id = "$key-$i",
                    clock = clockOf(item),
                    text = line,
                    team = item.optJSONObject("team")?.str("displayName"),
                )
            }
            return out
        }
        var list = collectPlays("keyEvents") { it.str("text") ?: it.str("shortText") }
        if (list.isEmpty()) list = collectPlays("scoringPlays") { it.str("text") }
        if (list.isEmpty()) list = collectPlays("commentary") { it.str("text") }
        plays.addAll(list.take(60))

        // Opstelling (voetbal) of seizoensleiders van deze wedstrijd.
        val rosters = root.optJSONArray("rosters")
        if (rosters != null && rosters.length() > 0) {
            for (r in 0 until rosters.length()) {
                val entry = rosters.optJSONObject(r) ?: continue
                val team = entry.optJSONObject("team")?.str("displayName") ?: ""
                val roster = entry.optJSONArray("roster") ?: continue
                val rows = ArrayList<SportsLineupEntry>()
                for (p in 0 until roster.length()) {
                    val player = roster.optJSONObject(p) ?: continue
                    val athlete = player.optJSONObject("athlete") ?: continue
                    val playerName = athlete.str("displayName") ?: continue
                    val position = player.optJSONObject("position")?.str("abbreviation") ?: ""
                    val jersey = text(player.opt("jersey")) ?: ""
                    val starter = player.optBoolean("starter", false)
                    val detail = listOf(position, if (starter) "" else "wissel")
                        .filter { it.isNotEmpty() }
                        .joinToString(" · ")
                    rows += SportsLineupEntry(
                        id = "$team-$p",
                        title = (if (jersey.isEmpty()) "" else "$jersey  ") + playerName,
                        detail = detail,
                    )
                }
                if (rows.isNotEmpty()) lineups += SportsLineupGroup(id = team, title = team, entries = rows)
            }
        } else {
            val leaders = root.optJSONArray("leaders")
            if (leaders != null) {
                leadersTitle = true
                for (l in 0 until leaders.length()) {
                    val entry = leaders.optJSONObject(l) ?: continue
                    val team = entry.optJSONObject("team")?.str("displayName") ?: ""
                    val categories = entry.optJSONArray("leaders") ?: continue
                    val rows = ArrayList<SportsLineupEntry>()
                    for (c in 0 until categories.length()) {
                        val category = categories.optJSONObject(c) ?: continue
                        val top = category.optJSONArray("leaders")?.optJSONObject(0) ?: continue
                        val athlete = top.optJSONObject("athlete")?.str("displayName") ?: continue
                        val label = category.str("displayName") ?: category.str("name") ?: ""
                        val detail = listOfNotNull(label, top.str("displayValue")).joinToString(" · ")
                        rows += SportsLineupEntry(id = "$team-$label", title = athlete, detail = detail)
                    }
                    if (rows.isNotEmpty()) lineups += SportsLineupGroup(id = team, title = team, entries = rows)
                }
            }
        }

        // Samenvattingen die ESPN naast de wedstrijd aanbiedt: alleen filmpjes met een rechtstreeks
        // afspeelbare video-URL (mp4/m3u8/mov). Een verwijzing naar een artikel is geen samenvatting.
        val videos = root.optJSONArray("videos")
        if (videos != null) {
            for (v in 0 until videos.length()) {
                val item = videos.optJSONObject(v) ?: continue
                val headline = item.str("headline") ?: item.str("description") ?: continue
                val urls = highlightUrls(item.opt("links"))
                val video = urls.firstOrNull(::isDirectVideoUrl) ?: continue
                val duration = highlightDuration(item.opt("duration"))
                val thumbnail = (item.str("thumbnail") ?: item.optJSONObject("image")?.str("url"))
                    ?.trim()?.takeIf { it.isNotEmpty() }
                val id = text(item.opt("id")) ?: "$headline-$v"
                highlights += SportsHighlight(
                    id = id,
                    headline = headline,
                    duration = duration,
                    thumbnailUrl = thumbnail?.let(::validHttpUrl),
                    videoUrl = video,
                )
            }
        }

        return SportsMatchDetail(
            homeName = homeName,
            awayName = awayName,
            stats = stats,
            plays = plays,
            lineups = lineups,
            highlights = highlights,
            lineupTitleIsLeaders = leadersTitle,
        )
    }

    private fun highlightUrls(node: Any?): List<String> {
        return when (node) {
            is JSONObject -> {
                val href = node.str("href")
                if (href != null) listOf(href)
                else node.keys().asSequence().flatMap { highlightUrls(node.opt(it)) }.toList()
            }
            is JSONArray -> (0 until node.length()).flatMap { highlightUrls(node.opt(it)) }
            else -> emptyList()
        }
    }

    private fun isDirectVideoUrl(raw: String): Boolean {
        val url = validHttpUrl(raw) ?: return false
        val lower = url.lowercase()
        return listOf(".mp4", ".m3u8", ".mov", ".m4v").any { lower.contains(it) }
    }

    private fun highlightDuration(value: Any?): String? {
        val raw = text(value) ?: return null
        val seconds = numberOrNull(value) ?: return raw.takeIf { it.isNotEmpty() }
        if (seconds <= 0) return null
        val total = seconds.toInt()
        return "%d:%02d".format(total / 60, total % 60)
    }

    // MARK: - Team: seizoen en selectie

    fun parseTeamSchedule(json: String, teamId: String): List<SportsTeamGame> {
        val root = JSONObject(json)
        val events = root.optJSONArray("events") ?: return emptyList()
        val out = ArrayList<SportsTeamGame>()
        for (i in 0 until events.length()) {
            val event = events.optJSONObject(i) ?: continue
            val competition = event.optJSONArray("competitions")?.optJSONObject(0) ?: continue
            val competitors = competition.optJSONArray("competitors") ?: continue
            var mine: JSONObject? = null
            var other: JSONObject? = null
            for (c in 0 until competitors.length()) {
                val node = competitors.optJSONObject(c) ?: continue
                val id = text(node.optJSONObject("team")?.opt("id"))
                if (id == teamId) mine = node else other = node
            }
            val otherNode = other ?: continue
            val otherTeam = otherNode.optJSONObject("team") ?: continue

            fun score(node: JSONObject?): String? {
                if (node == null) return null
                val raw = node.opt("score")
                return when (raw) {
                    null, JSONObject.NULL -> null
                    is JSONObject -> raw.str("displayValue") ?: raw.opt("value")?.let { numberOrNull(it) }?.let(::formatNumber)
                    else -> text(raw)
                }
            }
            val date = event.str("date")?.let(::parseEspnDate)
            out += SportsTeamGame(
                id = event.str("id") ?: "game-${out.size}",
                date = date,
                opponent = otherTeam.str("displayName") ?: "?",
                opponentLogo = otherTeam.optJSONArray("logos")?.optJSONObject(0)?.str("href")?.let(::validHttpUrl),
                isHome = mine?.optString("homeAway") == "home",
                myScore = score(mine),
                opponentScore = score(otherNode),
                won = when {
                    mine == null || !mine.has("winner") -> null
                    else -> mine.optBoolean("winner", false)
                },
            )
        }
        return out
    }

    fun parseRoster(json: String): List<SportsLineupGroup> {
        val root = JSONObject(json)
        val athletes = root.optJSONArray("athletes") ?: return emptyList()

        fun player(item: JSONObject, index: Int, group: String): SportsLineupEntry? {
            val name = item.str("displayName") ?: item.str("fullName") ?: return null
            val jersey = text(item.opt("jersey")) ?: ""
            val position = item.optJSONObject("position")?.str("abbreviation") ?: ""
            return SportsLineupEntry(
                id = "$group-$index",
                title = (if (jersey.isEmpty()) "" else "$jersey  ") + name,
                detail = position,
            )
        }

        // American football e.d.: groepen met `items`; voetbal/basketbal: een platte lijst spelers.
        if (athletes.optJSONObject(0)?.has("items") == true) {
            val groups = ArrayList<SportsLineupGroup>()
            for (g in 0 until athletes.length()) {
                val group = athletes.optJSONObject(g) ?: continue
                val title = (group.str("position") ?: "").replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                val items = group.optJSONArray("items")
                val rows = ArrayList<SportsLineupEntry>()
                if (items != null) {
                    for (i in 0 until items.length()) {
                        val item = items.optJSONObject(i) ?: continue
                        player(item, i, title)?.let { rows += it }
                    }
                }
                if (rows.isNotEmpty()) groups += SportsLineupGroup(id = title, title = title, entries = rows)
            }
            return groups
        }
        val rows = ArrayList<SportsLineupEntry>()
        for (i in 0 until athletes.length()) {
            val item = athletes.optJSONObject(i) ?: continue
            player(item, i, "selectie")?.let { rows += it }
        }
        return if (rows.isEmpty()) emptyList() else listOf(SportsLineupGroup(id = "selectie", title = "", entries = rows))
    }

    // MARK: - Ranking (college football)

    fun parseRankings(json: String): List<SportsRankingList> {
        val root = JSONObject(json)
        val lists = root.optJSONArray("rankings") ?: return emptyList()
        val out = ArrayList<SportsRankingList>()
        for (l in 0 until lists.length()) {
            val list = lists.optJSONObject(l) ?: continue
            val name = list.str("name") ?: list.str("shortName") ?: ""
            val ranks = list.optJSONArray("ranks") ?: continue
            val entries = ArrayList<SportsRankingEntry>()
            for (r in 0 until ranks.length()) {
                val rank = ranks.optJSONObject(r) ?: continue
                val team = rank.optJSONObject("team") ?: continue
                val location = team.str("location")
                val teamName = team.str("name")
                val display = team.str("displayName")
                var full = listOfNotNull(location, teamName).joinToString(" ")
                if (full.isEmpty()) full = display ?: ""
                if (full.isEmpty()) continue
                val rankText = text(rank.opt("current")) ?: ""
                entries += SportsRankingEntry(
                    id = "$name-$r",
                    rank = rankText.toIntOrNull() ?: (r + 1),
                    name = full,
                    logoUrl = team.optJSONArray("logos")?.optJSONObject(0)?.str("href")?.let(::validHttpUrl),
                    record = rank.str("recordSummary"),
                    points = text(rank.opt("points")),
                    teamId = text(team.opt("id")) ?: "",
                    trend = rank.str("trend"),
                )
            }
            if (entries.isNotEmpty()) out += SportsRankingList(id = name, name = name, entries = entries)
        }
        return out
    }

    /** De peiling die iedereen met "de Top 25" bedoelt: AP-peiling, anders de eerste Top 25, anders 25 teams. */
    fun apTop25(lists: List<SportsRankingList>): SportsRankingList? =
        lists.firstOrNull { it.name.contains("AP Top 25", ignoreCase = true) }
            ?: lists.firstOrNull { it.name.contains("Top 25", ignoreCase = true) }
            ?: lists.firstOrNull { it.entries.size == 25 }

    /** De AP Top 25 als stand-tabel, zodat een virtuele competitie als "Top 25" toch een stand toont. */
    fun pollStandings(lists: List<SportsRankingList>): List<SportsStandingGroup> {
        val list = apTop25(lists) ?: return emptyList()
        val rows = list.entries.map { entry ->
            SportsStandingRow(
                id = entry.id,
                teamId = entry.teamId,
                rank = entry.rank,
                name = entry.name,
                logoUrl = entry.logoUrl,
                columns = listOf(
                    entry.record ?: "–",
                    entry.points ?: "–",
                    entry.trend?.let { if (it == "-") "–" else it } ?: "–",
                ),
            )
        }
        return listOf(
            SportsStandingGroup(
                id = list.name,
                name = list.name,
                headers = listOf("W-V", "Ptn", "Trend"),
                rows = rows,
            ),
        )
    }

    /** Team-id → positie uit de AP-peiling (rijen zonder team-id vallen weg). */
    fun pollRanks(lists: List<SportsRankingList>): Map<String, Int> {
        val list = apTop25(lists) ?: return emptyMap()
        val ranks = HashMap<String, Int>()
        for (entry in list.entries) {
            if (entry.teamId.isNotEmpty()) ranks[entry.teamId] = entry.rank
        }
        return ranks
    }

    /** Of bij dit ESPN-pad een peiling hoort: alleen de college-sporten hebben er een. */
    fun hasPoll(leaguePath: String): Boolean = leaguePath.contains("college", ignoreCase = true)

    /** De rij uit de stand als favoriet-team, met dezelfde naamruimte als wedstrijden en favorieten. */
    fun rowAsTeam(row: SportsStandingRow, league: SportsLeague): StoredFavoriteTeam {
        val namespace = SportsLeague.teamNamespace(league.path)
        return StoredFavoriteTeam(
            id = "$namespace:${row.teamId}",
            name = row.name,
            abbreviation = row.name.take(3).uppercase(),
            logoUrl = row.logoUrl,
            leagueId = league.id,
        )
    }

    // MARK: - Datum en getallen

    private val lenientMinuteFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mmX")
    private val lenientMinuteZFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm'Z'")
    private val lenientSecondsFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssX")

    /** ESPN-datums: "2026-12-27T19:00Z", met seconden of met offset. Geeft epoch millis of null. */
    fun parseEspnDate(raw: String): Long? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        runCatching { Instant.parse(text) }.getOrNull()?.let { return it.toEpochMilli() }
        runCatching { OffsetDateTime.parse(text, DateTimeFormatter.ISO_OFFSET_DATE_TIME) }
            .getOrNull()?.let { return it.toInstant().toEpochMilli() }
        for (formatter in listOf(lenientMinuteFormat, lenientSecondsFormat, lenientMinuteZFormat)) {
            runCatching { OffsetDateTime.parse(text, formatter) }
                .getOrNull()?.let { return it.toInstant().toEpochMilli() }
            runCatching {
                java.time.LocalDateTime.parse(text, formatter).toInstant(ZoneOffset.UTC).toEpochMilli()
            }.getOrNull()?.let { return it }
        }
        return null
    }

    // MARK: - Kleine helpers

    private fun JSONObject.str(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key) ?: return null
        val s = when (value) {
            is String -> value
            is Number -> formatNumber(value.toDouble())
            else -> return null
        }
        return s.takeIf { it.isNotEmpty() }
    }

    /** Tekst uit een willekeurige JSON-waarde (tekst, geheel getal of decimaal), zoals Apple's `text(_:)`. */
    fun text(value: Any?): String? = when (value) {
        null, JSONObject.NULL -> null
        is String -> value.takeIf { it.isNotEmpty() }
        is Int -> value.toString()
        is Long -> value.toString()
        is Number -> formatNumber(value.toDouble())
        else -> null
    }

    private fun intOrNull(value: Any?): Int? = when (value) {
        is Int -> value
        is Long -> value.toInt()
        is Number -> value.toInt()
        is String -> value.trim().toIntOrNull()
        else -> null
    }

    private fun numberOrNull(value: Any?): Double? = when (value) {
        is Number -> value.toDouble()
        is String -> value.trim().toDoubleOrNull()
        else -> null
    }

    private fun formatNumber(value: Double): String =
        if (value == Math.rint(value)) value.toInt().toString() else value.toString()

    private fun validHttpUrl(raw: String?): String? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val lower = value.lowercase()
        return value.takeIf { lower.startsWith("http://") || lower.startsWith("https://") }
    }

    /** Gelijk aan Apple's `validLogoURL`: leeg, relatief of geen http(s) is geen logo. */
    fun validLogoUrl(raw: String?): String? = validHttpUrl(raw)

    private fun bestLogoUrl(logos: JSONArray?): String? {
        if (logos == null || logos.length() == 0) return null
        val candidates = ArrayList<Pair<Int, String>>()
        for (i in 0 until logos.length()) {
            val logo = logos.optJSONObject(i) ?: continue
            val url = validLogoUrl(logo.str("href")) ?: continue
            val area = (logo.optInt("width", 0)) * (logo.optInt("height", 0))
            candidates += area to url
        }
        return candidates.sortedByDescending { it.first }.firstOrNull()?.second
    }
}
