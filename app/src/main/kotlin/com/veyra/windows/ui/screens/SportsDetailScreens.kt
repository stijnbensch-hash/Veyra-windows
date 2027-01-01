package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.sports.EspnParsers
import com.veyra.windows.data.sports.EspnSportsClient
import com.veyra.windows.data.sports.SportsFormat
import com.veyra.windows.data.sports.SportsHighlight
import com.veyra.windows.data.sports.SportsLeague
import com.veyra.windows.data.sports.SportsLineupGroup
import com.veyra.windows.data.sports.SportsLogic
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.data.sports.SportsMatchDetail
import com.veyra.windows.data.sports.SportsNewsItem
import com.veyra.windows.data.sports.SportsRankingList
import com.veyra.windows.data.sports.SportsStandingGroup
import com.veyra.windows.data.sports.SportsStore
import com.veyra.windows.data.sports.SportsTeam
import com.veyra.windows.data.sports.StoredFavoriteTeam
import com.veyra.windows.data.sports.espnTeamId
import com.veyra.windows.data.sports.toStored
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.SpoilerScore
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// MARK: - Kleine bouwstenen

/** Een laadregel binnen een scrollend scherm (niet de volledige hoogte, anders past hij niet in een scrollkolom). */
@Composable
private fun SportsInlineLoading(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CircularProgressIndicator(color = VeyraColors.cyan, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        Text(text = text, color = VeyraColors.secondary, fontSize = 13.sp)
    }
}

@Composable
private fun SportsNote(text: String, color: Color = VeyraColors.secondary) {
    Text(text = text, color = color, fontSize = 13.sp)
}

/** Een terugknop bovenaan een detailscherm, zoals Apple's `veyraMacFloatingBack`. */
@Composable
private fun SportsBackBar(onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        VeyraButton(text = "Terug", onClick = onBack)
    }
}

private fun openInBrowser(url: String) {
    runCatching {
        val desktop = java.awt.Desktop.getDesktop()
        if (java.awt.Desktop.isDesktopSupported() && desktop.isSupported(java.awt.Desktop.Action.BROWSE)) {
            desktop.browse(java.net.URI(url))
        }
    }
}

// MARK: - Competitiedetail

/**
 * Competitiedetail (Apple: `VeyraSportsLeagueDetailView`): het programma van de competitie,
 * de stand (of de AP-peiling bij de virtuele "Top 25"-competitie), de ranking en het nieuws.
 */
@Composable
fun SportsLeagueDetailScreen(
    league: SportsLeague,
    store: SportsStore,
    client: EspnSportsClient,
    onBack: () -> Unit,
    onOpenTeam: (SportsTeam, SportsLeague) -> Unit,
    onOpenMatch: (SportsMatch) -> Unit,
) {
    val zone = remember { ZoneId.systemDefault() }
    val now = remember { System.currentTimeMillis() }
    var tab by remember(league.id) { mutableStateOf(SportsTab.Schedule) }
    var matches by remember(league.id) { mutableStateOf<List<SportsMatch>>(emptyList()) }
    var loadingSchedule by remember(league.id) { mutableStateOf(true) }
    var scheduleFailed by remember(league.id) { mutableStateOf(false) }

    val tabs = if (league.path == "football/college-football") {
        listOf(SportsTab.Schedule, SportsTab.Standings, SportsTab.Rankings, SportsTab.News)
    } else {
        listOf(SportsTab.Schedule, SportsTab.Standings, SportsTab.News)
    }

    LaunchedEffect(league.id) {
        loadingSchedule = true
        scheduleFailed = false
        val from = SportsFormat.startOfDay(now, zone) - 6L * 86_400_000L
        val to = SportsFormat.startOfDay(now, zone) + 9L * 86_400_000L
        val loaded = runCatching { client.scoreboardRange(league, from, to) }.getOrNull()
        matches = loaded.orEmpty()
        scheduleFailed = loaded == null
        loadingSchedule = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.widthIn(max = 1120.dp)) {
            SportsBackBar(onBack = onBack)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SportsLogo(league.logoUrl, 44.dp)
                Column {
                    SportsSectionLabel("Competitie")
                    Text(
                        text = league.name,
                        color = Color.White,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = league.sport.displayName + " · ESPN",
                        color = VeyraColors.secondary,
                        fontSize = 13.sp,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            SportsTabBar(tabs = tabs, selected = tab, onSelect = { tab = it })
            Spacer(Modifier.height(18.dp))

            when (tab) {
                SportsTab.Schedule -> SportsLeagueSchedule(
                    league = league,
                    matches = matches,
                    loading = loadingSchedule,
                    failed = scheduleFailed,
                    now = now,
                    zone = zone,
                    store = store,
                    onOpenMatch = onOpenMatch,
                    onOpenTeam = { team -> onOpenTeam(team, league) },
                )
                SportsTab.Standings -> SportsStandingsSection(
                    league = league,
                    store = store,
                    client = client,
                    highlightTeamId = null,
                    onSelectTeam = { team -> onOpenTeam(team, league) },
                )
                SportsTab.Rankings -> SportsRankingsSection(league = league, client = client)
                SportsTab.News -> SportsNewsSection(league = league, client = client)
                else -> Unit
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun SportsLeagueSchedule(
    league: SportsLeague,
    matches: List<SportsMatch>,
    loading: Boolean,
    failed: Boolean,
    now: Long,
    zone: ZoneId,
    store: SportsStore,
    onOpenMatch: (SportsMatch) -> Unit,
    onOpenTeam: (SportsTeam) -> Unit,
) {
    if (loading) {
        SportsInlineLoading("Wedstrijden laden…")
        return
    }
    if (failed && matches.isEmpty()) {
        VeyraEmptyState(
            title = "Geen wedstrijden gevonden",
            message = "De wedstrijden van ${league.name} konden niet bij ESPN opgehaald worden. Probeer het later opnieuw.",
        )
        return
    }
    if (matches.isEmpty()) {
        VeyraEmptyState(
            title = "Geen wedstrijden gevonden",
            message = "Er staan geen wedstrijden voor deze competitie in de komende dagen.",
        )
        return
    }
    val live = matches.filter { it.phase == SportsMatch.Phase.Live }
    val today = SportsFormat.startOfDay(now, zone)
    val endToday = SportsFormat.shiftDay(now, 1, zone)
    val todayMatches = matches.filter {
        it.phase != SportsMatch.Phase.Live &&
            it.phase != SportsMatch.Phase.Postponed &&
            it.date >= today && it.date < endToday
    }
    val upcoming = matches.filter { it.phase == SportsMatch.Phase.Scheduled && it.date >= endToday }.take(12)
    val latest = matches.filter { it.phase == SportsMatch.Phase.Finished }.sortedByDescending { it.date }.take(8)
    val postponed = matches.filter { it.phase == SportsMatch.Phase.Postponed }

    @Composable
    fun Section(title: String, rows: List<SportsMatch>) {
        if (rows.isEmpty()) return
        SportsSectionLabel(title)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (match in rows) {
                SportsMatchRow(
                    match = match,
                    now = now,
                    store = store,
                    onOpen = { onOpenMatch(match) },
                    onOpenTeam = onOpenTeam,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
    }

    Section("Live", live)
    Section("Vandaag", todayMatches)
    Section("Binnenkort", upcoming)
    Section("Laatste uitslagen", latest)
    Section("Uitgesteld", postponed)
}

// MARK: - Stand

/**
 * De stand van een competitie rechtstreeks van ESPN (Apple: `VeyraSportsStandingsView`). Voor de
 * virtuele "College Football · Top 25" levert ESPN geen stand maar wel de peiling; die wordt dan
 * als stand getoond. Favoriete teams zijn gemarkeerd en elke rij opent het teamscherm.
 */
@Composable
fun SportsStandingsSection(
    league: SportsLeague,
    store: SportsStore,
    client: EspnSportsClient,
    highlightTeamId: String?,
    onSelectTeam: ((SportsTeam) -> Unit)? = null,
) {
    var groups by remember(league.id) { mutableStateOf<List<SportsStandingGroup>>(emptyList()) }
    var pollRanks by remember(league.id) { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var loading by remember(league.id) { mutableStateOf(true) }
    val namespace = remember(league.path) { SportsLeague.teamNamespace(league.path) }

    LaunchedEffect(league.id) {
        loading = true
        groups = runCatching { client.standingsOrPoll(league) }.getOrDefault(emptyList())
        pollRanks = runCatching { client.pollRanks(league) }.getOrDefault(emptyMap())
        loading = false
    }

    if (loading) {
        SportsInlineLoading("Stand laden…")
        return
    }
    if (groups.isEmpty()) {
        SportsNote("Geen stand beschikbaar voor deze competitie.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        for (group in groups) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (group.name.isNotBlank() && (groups.size > 1 || group.name != league.name)) {
                    SportsSectionLabel(group.name)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text("#", color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(34.dp))
                    Text("Team", color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    for (header in group.headers) {
                        Text(
                            text = header,
                            color = VeyraColors.faint,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(72.dp),
                        )
                    }
                }
                for (row in group.rows) {
                    val teamId = "$namespace:${row.teamId}"
                    val favorite = store.isFavoriteTeam(teamId)
                    val highlighted = favorite || (highlightTeamId != null && highlightTeamId == row.teamId)
                    val interaction = remember(row.id) { MutableInteractionSource() }
                    val hovered by interaction.collectIsHoveredAsState()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (highlighted) VeyraColors.cyan.copy(alpha = 0.10f)
                                else if (hovered) Color.White.copy(alpha = 0.07f)
                                else Color.White.copy(alpha = 0.035f),
                            )
                            .hoverable(interaction)
                            .then(
                                if (onSelectTeam != null) {
                                    Modifier.clickable(interactionSource = interaction, indication = null) {
                                        val team = SportsTeam(
                                            id = teamId,
                                            name = row.name,
                                            abbreviation = row.name.take(3).uppercase(),
                                            logoUrl = row.logoUrl,
                                        )
                                        onSelectTeam(team)
                                    }
                                } else {
                                    Modifier
                                },
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = row.rank.toString(),
                            color = VeyraColors.secondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(34.dp),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            SportsLogo(row.logoUrl, 24.dp)
                            if (highlighted) {
                                Text(text = "★", color = VeyraColors.red, fontSize = 12.sp)
                            }
                            pollRanks[row.teamId]?.let { SportsRankTag(it) }
                            Text(
                                text = row.name,
                                color = if (highlighted) Color.White else Color.White.copy(alpha = 0.9f),
                                fontSize = 13.sp,
                                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        for (value in row.columns) {
                            Text(
                                text = value,
                                color = Color.White.copy(alpha = 0.82f),
                                fontSize = 13.sp,
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(72.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

// MARK: - Ranking

/** De peilingen van ESPN (college football), met de AP Top 25 bovenaan (Apple: `VeyraSportsRankingsView`). */
@Composable
fun SportsRankingsSection(league: SportsLeague, client: EspnSportsClient) {
    var lists by remember(league.id) { mutableStateOf<List<SportsRankingList>>(emptyList()) }
    var loading by remember(league.id) { mutableStateOf(true) }

    LaunchedEffect(league.id) {
        loading = true
        val loaded = runCatching { client.rankings(league.path) }.getOrDefault(emptyList())
        val ap = EspnParsers.apTop25(loaded)
        lists = if (ap != null) listOf(ap) + loaded.filter { it.id != ap.id } else loaded
        loading = false
    }

    if (loading) {
        SportsInlineLoading("Ranking laden…")
        return
    }
    if (lists.isEmpty()) {
        SportsNote("Geen ranking beschikbaar voor deze competitie.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        for (list in lists) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SportsSectionLabel(list.name)
                for (entry in list.entries) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.035f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = entry.rank.toString(),
                            color = VeyraColors.cyan,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.width(30.dp),
                        )
                        SportsLogo(entry.logoUrl, 24.dp)
                        Text(
                            text = entry.name,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        entry.record?.let {
                            Text(text = it, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        entry.points?.let {
                            Text(text = "$it pnt", color = VeyraColors.secondary, fontSize = 12.sp)
                        }
                        entry.trend?.let {
                            val color = when {
                                it.startsWith("+") -> VeyraColors.green
                                it.startsWith("-") -> VeyraColors.red
                                else -> VeyraColors.faint
                            }
                            Text(text = it, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(34.dp), textAlign = TextAlign.End)
                        }
                    }
                }
            }
        }
    }
}

// MARK: - Nieuws

/** Het laatste nieuws van ESPN over een competitie (Apple: `VeyraSportsNewsView`). */
@Composable
fun SportsNewsSection(league: SportsLeague, client: EspnSportsClient) {
    var items by remember(league.id) { mutableStateOf<List<SportsNewsItem>>(emptyList()) }
    var loading by remember(league.id) { mutableStateOf(true) }

    LaunchedEffect(league.id) {
        loading = true
        items = runCatching { client.news(league) }.getOrDefault(emptyList())
        loading = false
    }

    if (loading) {
        SportsInlineLoading("Nieuws laden…")
        return
    }
    if (items.isEmpty()) {
        SportsNote("Geen nieuws beschikbaar voor deze competitie.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (item in items) {
            val url = item.url
            val interaction = remember(item.id) { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            val shape = RoundedCornerShape(14.dp)
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(if (hovered) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.05f), shape)
                    .border(1.dp, if (hovered) VeyraColors.cyan.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.08f), shape)
                    .hoverable(interaction)
                    .then(
                        if (url != null) {
                            Modifier.clickable(interactionSource = interaction, indication = null) { openInBrowser(url) }
                        } else {
                            Modifier
                        },
                    )
                    .padding(12.dp),
            ) {
                if (!item.imageUrl.isNullOrBlank()) {
                    RemoteImage(
                        url = item.imageUrl,
                        contentDescription = null,
                        modifier = Modifier.width(168.dp).height(94.dp).clip(RoundedCornerShape(10.dp)),
                        contentScale = ContentScale.Crop,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = item.headline,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 19.sp,
                    )
                    if (!item.summary.isNullOrBlank()) {
                        Text(
                            text = item.summary!!,
                            color = VeyraColors.secondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (url != null) {
                        Text(
                            text = "Lees meer bij ESPN →",
                            color = VeyraColors.cyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

// MARK: - Teamdetail

/**
 * Teamdetail (Apple: `VeyraSportsTeamDetailView`): het programma, het seizoen (van ESPN's
 * team-schema), de stand van de competitie, de selectie en het nieuws.
 */
@Composable
fun SportsTeamDetailScreen(
    team: StoredFavoriteTeam,
    store: SportsStore,
    client: EspnSportsClient,
    onBack: () -> Unit,
    onOpenMatch: (SportsMatch) -> Unit,
    onOpenLeague: (SportsLeague) -> Unit,
    onOpenTeam: (StoredFavoriteTeam) -> Unit = {},
) {
    val zone = remember { ZoneId.systemDefault() }
    val now = remember { System.currentTimeMillis() }
    val espnId = remember(team.id) { team.espnTeamId() }
    val namespace = remember(team.id) { team.id.substringBeforeLast(':') }
    val league = remember(team.id) {
        team.leagueId?.let(SportsLeague::byId)
            ?: SportsLeague.all.firstOrNull {
                it.groups == null && !it.rankedOnly && !it.postseasonOnly &&
                    SportsLeague.teamNamespace(it.path) == namespace
            }
    }
    var tab by remember(team.id) { mutableStateOf(SportsTab.Schedule) }
    var matches by remember(team.id) { mutableStateOf<List<SportsMatch>>(emptyList()) }
    var loadingSchedule by remember(team.id) { mutableStateOf(true) }
    val favorite = store.isFavoriteTeam(team.id)

    val tabs = buildList {
        add(SportsTab.Schedule)
        add(SportsTab.Season)
        if (league != null) add(SportsTab.Standings)
        add(SportsTab.Roster)
        if (league != null) add(SportsTab.News)
    }

    LaunchedEffect(team.id, league?.id) {
        if (league == null) {
            loadingSchedule = false
            return@LaunchedEffect
        }
        loadingSchedule = true
        val from = SportsFormat.startOfDay(now, zone) - 12L * 86_400_000L
        val to = SportsFormat.startOfDay(now, zone) + 12L * 86_400_000L
        val loaded = runCatching { client.scoreboardRange(league, from, to) }.getOrDefault(emptyList())
        matches = SportsLogic.teamMatches(loaded, team.id)
        loadingSchedule = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.widthIn(max = 1120.dp)) {
            SportsBackBar(onBack = onBack)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SportsLogo(team.logoUrl, 48.dp)
                Column(Modifier.weight(1f)) {
                    SportsSectionLabel("Team")
                    Text(
                        text = team.name,
                        color = Color.White,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = listOfNotNull(team.abbreviation, league?.name).joinToString(" · "),
                        color = VeyraColors.secondary,
                        fontSize = 13.sp,
                    )
                }
                SportsFavoriteStar(
                    favorite = favorite,
                    onToggle = { store.toggleFavorite(team) },
                    size = 20.dp,
                )
                if (league != null) {
                    VeyraButton(text = league.name, onClick = { onOpenLeague(league) })
                }
            }
            Spacer(Modifier.height(16.dp))
            SportsTabBar(tabs = tabs, selected = tab, onSelect = { tab = it })
            Spacer(Modifier.height(18.dp))

            when (tab) {
                SportsTab.Schedule -> SportsTeamScheduleContent(
                    team = team,
                    matches = matches,
                    loading = loadingSchedule,
                    now = now,
                    store = store,
                    onOpenMatch = onOpenMatch,
                    onOpenTeam = { clicked ->
                        onOpenTeam(store.favoriteTeams().firstOrNull { it.id == clicked.id } ?: clicked.toStored(league))
                    },
                )
                SportsTab.Season -> if (league != null) {
                    SportsTeamSeasonSection(league = league, teamId = espnId, client = client)
                }
                SportsTab.Standings -> if (league != null) {
                    SportsStandingsSection(
                        league = league,
                        store = store,
                        client = client,
                        highlightTeamId = espnId,
                        onSelectTeam = { clicked ->
                            onOpenTeam(
                                store.favoriteTeams().firstOrNull { it.id == clicked.id }
                                    ?: clicked.toStored(league),
                            )
                        },
                    )
                }
                SportsTab.Roster -> if (league != null) {
                    SportsTeamRosterSection(league = league, teamId = espnId, client = client)
                }
                SportsTab.News -> if (league != null) {
                    SportsNewsSection(league = league, client = client)
                }
                SportsTab.Rankings -> Unit
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun SportsTeamScheduleContent(
    team: StoredFavoriteTeam,
    matches: List<SportsMatch>,
    loading: Boolean,
    now: Long,
    store: SportsStore,
    onOpenMatch: (SportsMatch) -> Unit,
    onOpenTeam: (SportsTeam) -> Unit,
) {
    if (loading) {
        SportsInlineLoading("Wedstrijden laden…")
        return
    }
    if (matches.isEmpty()) {
        VeyraEmptyState(
            title = "Geen wedstrijden gevonden",
            message = "Er zijn geen wedstrijden van ${team.name} gevonden in de komende dagen.",
        )
        return
    }
    val live = matches.filter { it.phase == SportsMatch.Phase.Live }
    val next = matches.filter { it.phase == SportsMatch.Phase.Scheduled && it.date >= now }.take(6)
    val recent = matches.filter { it.phase == SportsMatch.Phase.Finished }.sortedByDescending { it.date }.take(5)
    val postponed = matches.filter { it.phase == SportsMatch.Phase.Postponed }

    @Composable
    fun Section(title: String, rows: List<SportsMatch>) {
        if (rows.isEmpty()) return
        SportsSectionLabel(title)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (match in rows) {
                SportsMatchRow(
                    match = match,
                    now = now,
                    store = store,
                    onOpen = { onOpenMatch(match) },
                    onOpenTeam = onOpenTeam,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
    }

    Section("Live", live)
    Section("Binnenkort", next)
    Section("Recente resultaten", recent)
    Section("Uitgesteld", postponed)
}

/** Het seizoen van een team uit ESPN's teamschema (`/teams/{id}/schedule`), zoals Apple's `VeyraSportsTeamSeasonView`. */
@Composable
fun SportsTeamSeasonSection(league: SportsLeague, teamId: String, client: EspnSportsClient) {
    var games by remember(league.id, teamId) { mutableStateOf<List<com.veyra.windows.data.sports.SportsTeamGame>>(emptyList()) }
    var loading by remember(league.id, teamId) { mutableStateOf(true) }
    val zone = remember { ZoneId.systemDefault() }
    val formatter = remember { DateTimeFormatter.ofPattern("EEE d MMM", Locale.Builder().setLanguage("nl").setRegion("NL").build()) }

    LaunchedEffect(league.id, teamId) {
        loading = true
        games = runCatching { client.teamSchedule(league.path, teamId) }.getOrDefault(emptyList())
        loading = false
    }

    if (loading) {
        SportsInlineLoading("Seizoen laden…")
        return
    }
    if (games.isEmpty()) {
        SportsNote("Geen wedstrijden voor dit seizoen gevonden.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (game in games) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.035f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    text = game.date?.let { Instant.ofEpochMilli(it).atZone(zone).format(formatter) } ?: "–",
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                    modifier = Modifier.width(88.dp),
                )
                Text(
                    text = if (game.isHome) "thuis" else "uit",
                    color = VeyraColors.faint,
                    fontSize = 11.sp,
                    modifier = Modifier.width(38.dp),
                )
                SportsLogo(game.opponentLogo, 24.dp)
                Text(
                    text = game.opponent,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val score = if (game.myScore != null && game.opponentScore != null) {
                    "${game.myScore} – ${game.opponentScore}"
                } else {
                    null
                }
                if (score != null) {
                    SpoilerScore(text = score, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = when (game.won) {
                        true -> "W"
                        false -> "V"
                        null -> "–"
                    },
                    color = when (game.won) {
                        true -> VeyraColors.green
                        false -> VeyraColors.red
                        null -> VeyraColors.faint
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(22.dp),
                )
            }
        }
    }
}

/** De selectie van een team (`/teams/{id}/roster`), zoals Apple's `VeyraSportsRosterView`. */
@Composable
fun SportsTeamRosterSection(league: SportsLeague, teamId: String, client: EspnSportsClient) {
    var groups by remember(league.id, teamId) { mutableStateOf<List<SportsLineupGroup>>(emptyList()) }
    var loading by remember(league.id, teamId) { mutableStateOf(true) }

    LaunchedEffect(league.id, teamId) {
        loading = true
        groups = runCatching { client.roster(league.path, teamId) }.getOrDefault(emptyList())
        loading = false
    }

    if (loading) {
        SportsInlineLoading("Selectie laden…")
        return
    }
    if (groups.isEmpty()) {
        SportsNote("Geen selectie beschikbaar voor dit team.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        for (group in groups) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (group.title.isNotBlank()) SportsSectionLabel(group.title)
                for (entry in group.entries) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.035f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = entry.title,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        if (entry.detail.isNotBlank()) {
                            Text(text = entry.detail, color = VeyraColors.secondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

// MARK: - Wedstrijddetail

/**
 * Wedstrijddetail (Apple: `SportsMatchDetailIOS` + `SportsMatchDetail`): de teams met stand en
 * favorietster, de live-situatie, statistieken, het verloop, de opstelling of leiders en de
 * samenvattingen van ESPN. De samenvattingen openen in de eigen speler (via `onPlayHighlight`).
 */
@Composable
fun SportsMatchDetailScreen(
    match: SportsMatch,
    store: SportsStore,
    client: EspnSportsClient,
    onBack: () -> Unit,
    onPlayHighlight: (SportsHighlight, SportsMatch) -> Unit,
    onChooseChannel: (() -> Unit)? = null,
) {
    val zone = remember { ZoneId.systemDefault() }
    val now = remember { System.currentTimeMillis() }
    val eventId = remember(match.id) { match.id.substringAfter(':') }
    var detail by remember(match.id) { mutableStateOf<SportsMatchDetail?>(null) }
    var loadingDetail by remember(match.id) { mutableStateOf(true) }
    var detailFailed by remember(match.id) { mutableStateOf(false) }
    val hideScores = store.hideScores()

    LaunchedEffect(match.id) {
        loadingDetail = true
        detailFailed = false
        val loaded = runCatching { client.summary(match.league.path, eventId) }.getOrNull()
        detail = loaded
        detailFailed = loaded == null
        loadingDetail = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.widthIn(max = 980.dp)) {
            SportsBackBar(onBack = onBack)
            Spacer(Modifier.height(12.dp))
            SportsSectionLabel(match.league.name)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Wedstrijd",
                color = Color.White,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(Modifier.height(14.dp))

            // De scorekaart met beide teams.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .veyraCard(radius = 18.dp)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SportsMatchTeamLine(match.home, match.homeRank, if (match.showsScore && !hideScores) match.homeScore else null, match, store)
                SportsMatchTeamLine(match.away, match.awayRank, if (match.showsScore && !hideScores) match.awayScore else null, match, store)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (match.phase == SportsMatch.Phase.Live) SportsLivePill()
                    Text(
                        text = if (match.phase == SportsMatch.Phase.Scheduled) {
                            SportsFormat.whenLabel(match.date, now, zone)
                        } else {
                            match.statusLabel(zone)
                        },
                        color = if (match.phase == SportsMatch.Phase.Live) VeyraColors.red else VeyraColors.secondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (match.showsScore && hideScores) {
                    SportsNote("Uitslagen zijn verborgen in Instellingen.", VeyraColors.amber)
                }
                if (!match.venue.isNullOrBlank()) {
                    SportsNote("Stadion: ${match.venue}")
                }
                if (!match.tvBroadcast.isNullOrBlank()) {
                    SportsNote("Televisie: ${match.tvBroadcast}")
                }
                if (match.phase == SportsMatch.Phase.Live) {
                    val liveLines = listOfNotNull(
                        match.situation,
                        match.timeouts?.let { "Time-outs: $it" },
                        match.lastPlay,
                    ).filter { it.isNotBlank() }
                    if (liveLines.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (line in liveLines) SportsNote(line, Color.White.copy(alpha = 0.82f))
                        }
                    }
                    if (match.cards.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (card in match.cards) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(
                                        Modifier
                                            .width(9.dp)
                                            .height(13.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(if (card.isRed) VeyraColors.red else Color(0xFFF2C230)),
                                    )
                                    val teamName = when (card.teamId) {
                                        match.home.id.substringAfterLast(':') -> match.home.name
                                        match.away.id.substringAfterLast(':') -> match.away.name
                                        else -> null
                                    }
                                    SportsNote(
                                        text = listOfNotNull(card.minute, teamName, card.player).filter { it.isNotBlank() }.joinToString(" · "),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (onChooseChannel != null && match.phase != SportsMatch.Phase.Finished) {
                Spacer(Modifier.height(14.dp))
                VeyraButton(text = "Kijk op zender", onClick = onChooseChannel)
            }
            Spacer(Modifier.height(20.dp))

            if (loadingDetail) {
                SportsInlineLoading("Wedstrijddetails laden…")
                Spacer(Modifier.height(20.dp))
            } else if (detailFailed) {
                SportsNote("De wedstrijddetails zijn nu niet beschikbaar.")
                Spacer(Modifier.height(20.dp))
            }

            val loaded = detail
            if (loaded != null) {
                if (loaded.highlights.isNotEmpty()) {
                    SportsSectionLabel("Samenvatting")
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        for (highlight in loaded.highlights) {
                            SportsHighlightCard(highlight = highlight, onPlay = { onPlayHighlight(highlight, match) })
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }

                if (loaded.stats.isNotEmpty()) {
                    SportsSectionLabel("Statistieken")
                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = loaded.homeName.ifBlank { match.home.name },
                                color = VeyraColors.secondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = loaded.awayName.ifBlank { match.away.name },
                                color = VeyraColors.secondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        for (stat in loaded.stats) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stat.home,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(72.dp),
                                )
                                Text(
                                    text = stat.label,
                                    color = VeyraColors.secondary,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = stat.away,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.width(72.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }

                if (loaded.lineups.isNotEmpty()) {
                    SportsSectionLabel(if (loaded.lineupTitleIsLeaders) "Leiders" else "Opstelling")
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        for (group in loaded.lineups) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (group.title.isNotBlank()) {
                                    Text(
                                        text = group.title,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                for (entry in group.entries) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color.White.copy(alpha = 0.035f))
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                    ) {
                                        Text(
                                            text = entry.title,
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (entry.detail.isNotBlank()) {
                                            Text(text = entry.detail, color = VeyraColors.secondary, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }

                if (loaded.plays.isNotEmpty()) {
                    SportsSectionLabel("Verloop")
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (play in loaded.plays) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.035f))
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = play.clock,
                                    color = VeyraColors.cyan,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.width(74.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(text = play.text, color = Color.White, fontSize = 13.sp, lineHeight = 17.sp)
                                    if (!play.team.isNullOrBlank()) {
                                        Text(text = play.team!!, color = VeyraColors.faint, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun SportsMatchTeamLine(
    team: SportsTeam,
    rank: Int?,
    score: String?,
    match: SportsMatch,
    store: SportsStore,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SportsFavoriteStar(
            favorite = store.isFavoriteTeam(team.id),
            onToggle = { store.toggleFavorite(team, match.league) },
            size = 18.dp,
        )
        SportsLogo(team.logoUrl, 42.dp)
        if (rank != null) SportsRankTag(rank)
        Text(
            text = team.name,
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (score != null) {
            SpoilerScore(text = score, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun SportsHighlightCard(highlight: SportsHighlight, onPlay: () -> Unit) {
    val interaction = remember(highlight.id) { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .width(220.dp)
            .clip(shape)
            .background(if (hovered) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.06f), shape)
            .border(1.dp, if (hovered) VeyraColors.cyan.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.09f), shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onPlay)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(118.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center,
        ) {
            if (!highlight.thumbnailUrl.isNullOrBlank()) {
                RemoteImage(
                    url = highlight.thumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(50)),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "▶", color = Color.White, fontSize = 16.sp)
            }
            highlight.duration?.let { duration ->
                Text(
                    text = duration,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
        Text(
            text = highlight.headline,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 16.sp,
        )
    }
}
