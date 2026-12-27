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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.sports.EspnSportsClient
import com.veyra.windows.data.sports.SportsBadgeStore
import com.veyra.windows.data.sports.SportsFilter
import com.veyra.windows.data.sports.SportsFormat
import com.veyra.windows.data.sports.SportsHighlight
import com.veyra.windows.data.sports.SportsLeague
import com.veyra.windows.data.sports.SportsLogic
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.data.sports.SportsStore
import com.veyra.windows.data.sports.theSportsDbSport
import com.veyra.windows.data.sports.SportsTeam
import com.veyra.windows.data.sports.TheSportsDbClient
import com.veyra.windows.data.sports.toStored
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.time.ZoneId

/**
 * De Sport-pagina van Veyra voor Windows (Apple: iOS' `SportsView` + `VeyraSportsHome`), met
 * dezelfde ESPN-bronnen: wedstrijden per dag uit alle aangezette competities (`SportsLeague.all`),
 * favoriete teams en competities bovenaan, live/vandaag/binnenkort/uitslagen en de competitie- en
 * teamdetail met stand, ranking, seizoen, selectie en nieuws.
 *
 * Windows-verschil: de dagkeuze staat als knoppenrij boven de wedstrijdlijst in plaats van een
 * veeggebaar; de rest volgt Apple.
 */
@Composable
fun SportsScreen(
    store: SportsStore,
    client: EspnSportsClient,
    sportsDb: TheSportsDbClient,
    badgeStore: SportsBadgeStore,
    onPlayHighlight: (SportsHighlight, SportsMatch) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val zone = remember { ZoneId.systemDefault() }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selectedDay by remember { mutableLongStateOf(SportsFormat.startOfDay(System.currentTimeMillis(), zone)) }
    var filter by remember { mutableStateOf(SportsFilter.All) }
    var query by remember { mutableStateOf("") }
    var onlyFavorites by remember { mutableStateOf(false) }
    var matches by remember { mutableStateOf<List<SportsMatch>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failedLeagues by remember { mutableStateOf<List<String>>(emptyList()) }
    var updatedAt by remember { mutableStateOf<Long?>(null) }
    var loadedDay by remember { mutableLongStateOf(-1L) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var badges by remember { mutableStateOf(badgeStore.all()) }

    var openLeague by remember { mutableStateOf<SportsLeague?>(null) }
    var openTeam by remember { mutableStateOf<com.veyra.windows.data.sports.StoredFavoriteTeam?>(null) }
    var openMatch by remember { mutableStateOf<SportsMatch?>(null) }

    val storeState = store.state
    val enabledLeagues = remember(storeState.enabledCategories, storeState.enabledLeagueIds) {
        store.enabledLeagues()
    }
    val enabledKey = remember(enabledLeagues) { enabledLeagues.joinToString(",") { it.id } }

    // De wedstrijden van de gekozen dag ophalen bij alle aangezette competities tegelijk.
    LaunchedEffect(selectedDay, enabledKey, reloadKey) {
        val day = selectedDay
        val leagues = enabledLeagues
        if (leagues.isEmpty()) {
            matches = emptyList()
            failedLeagues = emptyList()
            loading = false
            return@LaunchedEffect
        }
        loading = true
        val results = coroutineScope {
            leagues.map { league ->
                async { league.id to runCatching { client.scoreboard(league, day) }.getOrNull() }
            }.awaitAll()
        }
        val previous = if (day == loadedDay) matches else emptyList()
        var next = previous.filter { match -> leagues.any { it.id == match.league.id } }
        for ((leagueId, fresh) in results) {
            val kept = previous.filter { it.league.id == leagueId }
            val replacement = fresh ?: kept
            next = next.filterNot { it.league.id == leagueId } + replacement
        }
        matches = next
            .filter { store.isLeagueEnabled(it.league.id) }
            .distinctBy { it.id }
            .sortedWith(compareBy<SportsMatch> { it.date }.thenBy { it.id })
        failedLeagues = results.filter { it.second == null }.map { it.first }
        loadedDay = day
        loading = false
        if (failedLeagues.isEmpty()) updatedAt = System.currentTimeMillis()
    }

    // Elke minuut de klok en de live standen bijwerken zolang het scherm open is (Apple: 60 seconden).
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            now = System.currentTimeMillis()
            reloadKey += 1
        }
    }

    // Teams zonder ESPN-logo één voor één een TheSportsDB-badge geven (alleen als dat aanstaat).
    // Een naam die deze sessie al geprobeerd is (ook zonder resultaat), wordt niet elke minuut opnieuw gevraagd.
    val attemptedBadges = remember { mutableSetOf<String>() }
    LaunchedEffect(matches, storeState.extraTeamBadges) {
        if (!storeState.extraTeamBadges) return@LaunchedEffect
        val missing = matches
            .flatMap { listOf(it.home to it.league, it.away to it.league) }
            .filter { (team, _) -> team.logoUrl.isNullOrBlank() }
            .distinctBy { (team, _) -> team.name.lowercase() }
            .filter { (team, _) ->
                badgeStore.get(team.name) == null && attemptedBadges.add(team.name.lowercase())
            }
            .take(4)
        if (missing.isEmpty()) return@LaunchedEffect
        for ((team, league) in missing) {
            val url = badgeStore.lookup(team.name, league.sport.theSportsDbSport(), sportsDb) ?: continue
            badges = badges + (team.name.lowercase() to url)
            delay(2_300L)
        }
    }

    val shownMatches = remember(matches, badges) {
        if (badges.isEmpty()) matches else SportsLogic.withBadges(matches, badges)
    }
    val favorites = remember(storeState.favoriteTeams) { storeState.favoriteTeams.mapTo(HashSet()) { it.id } }
    val today = SportsFormat.startOfDay(now, zone)

    val matchScreen = openMatch
    val leagueScreen = openLeague
    val teamScreen = openTeam
    when {
        matchScreen != null -> SportsMatchDetailScreen(
            match = matchScreen,
            store = store,
            client = client,
            onBack = { openMatch = null },
            onPlayHighlight = onPlayHighlight,
        )
        leagueScreen != null -> SportsLeagueDetailScreen(
            league = leagueScreen,
            store = store,
            client = client,
            onBack = { openLeague = null },
            onOpenTeam = { team, league ->
                openTeam = store.favoriteTeams().firstOrNull { it.id == team.id } ?: team.toStored(league)
            },
            onOpenMatch = { openMatch = it },
        )
        teamScreen != null -> SportsTeamDetailScreen(
            team = teamScreen,
            store = store,
            client = client,
            onBack = { openTeam = null },
            onOpenMatch = { openMatch = it },
            onOpenLeague = { openLeague = it },
        )
        else -> {
            val openTeamFromMatch: (SportsTeam, SportsLeague) -> Unit = { team, league ->
                openTeam = store.favoriteTeams().firstOrNull { it.id == team.id } ?: team.toStored(league)
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(ScreenPadding),
            ) {
                // Kop met het cyaan streepje onder "Sport", zoals Apple's identity header.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(VeyraColors.cyan))
                    Text(
                        text = "VEYRA SPORT",
                        color = VeyraColors.cyan.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Sport",
                        color = Color.White,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.weight(1f))
                    VeyraButton(text = "Verversen", onClick = { reloadKey += 1 })
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .width(44.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                        .background(VeyraColors.cyan.copy(alpha = 0.7f)),
                )
                Spacer(Modifier.height(16.dp))

                // Dagnavigatie: gisteren tot en met vijf dagen vooruit, plus terug naar Vandaag.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SportsRoundIconButton(
                        icon = Icons.Filled.ChevronLeft,
                        label = "Vorige dag",
                        onClick = { selectedDay = SportsFormat.shiftDay(selectedDay, -1, zone) },
                    )
                    Row(
                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (offset in -1L..5L) {
                            val day = SportsFormat.shiftDay(today, offset, zone)
                            val label = when (offset) {
                                0L -> "Vandaag"
                                1L -> "Morgen"
                                -1L -> "Gisteren"
                                else -> SportsFormat.dayShort(day, zone)
                            }
                            VeyraChip(
                                text = label,
                                selected = SportsFormat.dayNumber(day, zone) == SportsFormat.dayNumber(selectedDay, zone),
                                onClick = { selectedDay = day },
                            )
                        }
                    }
                    SportsRoundIconButton(
                        icon = Icons.Filled.ChevronRight,
                        label = "Volgende dag",
                        onClick = { selectedDay = SportsFormat.shiftDay(selectedDay, 1, zone) },
                    )
                    if (SportsFormat.dayNumber(selectedDay, zone) != SportsFormat.dayNumber(today, zone)) {
                        VeyraChip(text = "Naar vandaag", selected = false, onClick = { selectedDay = today })
                    }
                }
                Spacer(Modifier.height(12.dp))

                // Filter, zoeken en alleen favorieten.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SportsFilter.entries.forEach { option ->
                        VeyraChip(
                            text = option.label,
                            selected = filter == option,
                            onClick = { filter = option },
                        )
                    }
                    VeyraChip(
                        text = "Alleen favorieten",
                        selected = onlyFavorites,
                        onClick = { onlyFavorites = !onlyFavorites },
                    )
                    Spacer(Modifier.weight(1f))
                    VeyraTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "Zoek op team of competitie",
                        modifier = Modifier.width(260.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = when {
                        updatedAt == null -> "Nog niet bijgewerkt"
                        else -> "Bijgewerkt om ${SportsFormat.time(updatedAt!!, zone)}"
                    } + if (failedLeagues.isNotEmpty()) {
                        " · niet bijgewerkt: " +
                            failedLeagues.joinToString(", ") { id -> SportsLeague.byId(id)?.name ?: id }
                    } else {
                        ""
                    },
                    color = if (failedLeagues.isNotEmpty()) VeyraColors.amber else VeyraColors.faint,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(20.dp))

                if (enabledLeagues.isEmpty()) {
                    VeyraEmptyState(
                        title = "Geen favoriete teams of competities",
                        message = "Kies je sporten en competities in Instellingen. Standaard staan alle competities aan.",
                        action = { VeyraButton(text = "Open instellingen", onClick = onOpenSettings) },
                    )
                    return@Column
                }

                // Jouw teams (favorieten), met de eerstvolgende wedstrijd van vandaag of morgen.
                val favoriteTeams = storeState.favoriteTeams
                if (favoriteTeams.isNotEmpty()) {
                    SportsSectionLabel("Jouw teams")
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        for (stored in favoriteTeams) {
                            val team = SportsTeam(
                                id = stored.id,
                                name = stored.name,
                                abbreviation = stored.abbreviation,
                                logoUrl = stored.logoUrl,
                            )
                            val teamToday = SportsLogic.teamMatches(shownMatches, stored.id)
                            val liveOrNext = teamToday.firstOrNull { it.phase == SportsMatch.Phase.Live }
                                ?: teamToday.firstOrNull { it.phase == SportsMatch.Phase.Scheduled && it.date >= now }
                            SportsTeamTile(
                                team = team,
                                nextLabel = when {
                                    liveOrNext == null -> "Geen wedstrijd vandaag"
                                    liveOrNext.phase == SportsMatch.Phase.Live -> "Nu live"
                                    else -> SportsFormat.whenLabel(liveOrNext.date, now, zone)
                                },
                                favorite = true,
                                onOpen = { openTeam = stored },
                                onToggleFavorite = { store.removeFavorite(stored.id) },
                            )
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }

                // Jouw competities: alle aangezette competities met het aantal live wedstrijden.
                SportsSectionLabel("Jouw competities")
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (league in enabledLeagues) {
                        val liveCount = shownMatches.count { it.league.id == league.id && it.phase == SportsMatch.Phase.Live }
                        SportsLeagueTile(league = league, liveCount = liveCount, onOpen = { openLeague = league })
                    }
                }
                Spacer(Modifier.height(22.dp))

                if (loading && matches.isEmpty()) {
                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                        VeyraLoading("Wedstrijden laden…")
                    }
                    return@Column
                }

                val visible = SportsLogic.visible(shownMatches, filter, query, favorites, onlyFavorites)
                val live = visible.filter { it.phase == SportsMatch.Phase.Live }
                val upcoming = visible.filter { it.phase == SportsMatch.Phase.Scheduled }.sortedBy { it.date }
                val finished = visible.filter { it.phase == SportsMatch.Phase.Finished }.sortedByDescending { it.date }
                val postponed = visible.filter { it.phase == SportsMatch.Phase.Postponed }

                // Highlights-rij bij "Alles" zonder zoekopdracht: live en favorieten eerst.
                if (filter == SportsFilter.All && query.isBlank() && !onlyFavorites) {
                    val highlights = SportsLogic.highlights(shownMatches, favorites)
                    if (highlights.isNotEmpty()) {
                        SportsSectionLabel("Highlights")
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            for (match in highlights) {
                                SportsMatchCard(
                                    match = match,
                                    now = now,
                                    store = store,
                                    onOpen = { openMatch = match },
                                )
                            }
                        }
                        Spacer(Modifier.height(22.dp))
                    }
                }

                if (visible.isEmpty() && !loading) {
                    VeyraEmptyState(
                        title = "Geen wedstrijden gevonden",
                        message = if (shownMatches.isEmpty()) {
                            "Op deze dag staan geen wedstrijden van je competities. Probeer een andere dag."
                        } else {
                            "Er zijn geen wedstrijden die bij het filter passen."
                        },
                    )
                }

                val openTeamFromRow: (SportsTeam) -> Unit = { team ->
                    val league = shownMatches.firstOrNull { it.home.id == team.id || it.away.id == team.id }?.league
                    if (league != null) openTeamFromMatch(team, league)
                }

                if (live.isNotEmpty()) {
                    SportsSectionLabel("Live")
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (match in live) {
                            SportsMatchRow(
                                match = match,
                                now = now,
                                store = store,
                                onOpen = { openMatch = match },
                                onOpenTeam = openTeamFromRow,
                            )
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }

                if (upcoming.isNotEmpty()) {
                    SportsSectionLabel(if (filter == SportsFilter.All) "Vandaag en binnenkort" else "Programma")
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (match in upcoming) {
                            SportsMatchRow(
                                match = match,
                                now = now,
                                store = store,
                                onOpen = { openMatch = match },
                                onOpenTeam = openTeamFromRow,
                            )
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }

                if (finished.isNotEmpty()) {
                    SportsSectionLabel("Uitslagen")
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (match in finished) {
                            SportsMatchRow(
                                match = match,
                                now = now,
                                store = store,
                                onOpen = { openMatch = match },
                                onOpenTeam = openTeamFromRow,
                            )
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }

                if (postponed.isNotEmpty()) {
                    SportsSectionLabel("Uitgesteld")
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (match in postponed) {
                            SportsMatchRow(
                                match = match,
                                now = now,
                                store = store,
                                onOpen = { openMatch = match },
                                onOpenTeam = openTeamFromRow,
                            )
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }
                Spacer(Modifier.height(ScreenPadding))
            }
        }
    }
}

/** Een klein rond pijltje voor de dagnavigatie. */
@Composable
fun SportsRoundIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = Modifier
            .size(34.dp)
            .hoverable(interaction)
            .clip(CircleShape)
            .background(if (hovered) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.05f))
            .border(1.dp, if (hovered) VeyraFrame.active else VeyraFrame.resting, CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White.copy(alpha = 0.8f),
            modifier = Modifier.size(20.dp),
        )
    }
}
