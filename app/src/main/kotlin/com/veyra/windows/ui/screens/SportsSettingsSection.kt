package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.sports.EspnSportsClient
import com.veyra.windows.data.sports.SportCategory
import com.veyra.windows.data.sports.SportsLeague
import com.veyra.windows.data.sports.SportsStore
import com.veyra.windows.data.sports.SportsTeam
import com.veyra.windows.data.sports.SportsTeamDirectory
import com.veyra.windows.data.sports.StoredFavoriteTeam
import com.veyra.windows.data.sports.TheSportsDbClient
import com.veyra.windows.data.sports.toStored
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.delay

/**
 * Instellingen > Sport (Apple: `SportsFavoritesSettingsView` + `SportsDisplaySettingsView`):
 * favoriete teams zoeken en volgen (ESPN's teamlijst en TheSportsDB), per sport en competitie
 * aan- of uitzetten, en de weergavevoorkeuren voor logo's en uitslagen. Alles wordt direct
 * bewaard in `%APPDATA%\Veyra\sports.json`.
 */
@Composable
fun SportsSettingsSection(
    store: SportsStore,
    directory: SportsTeamDirectory,
    sportsDb: TheSportsDbClient,
    hideScoreSpoilers: Boolean = false,
    onToggleHideScoreSpoilers: (() -> Unit)? = null,
    chooseChannelOnTap: Boolean = true,
    onToggleChooseChannelOnTap: (() -> Unit)? = null,
) {
    val state = store.state
    var query by remember { mutableStateOf("") }
    var espnLoading by remember { mutableStateOf(false) }
    var espnResults by remember { mutableStateOf<List<SportsTeam>>(emptyList()) }
    var sportsDbResults by remember { mutableStateOf<List<SportsTeam>>(emptyList()) }
    var sportsDbLoading by remember { mutableStateOf(false) }

    // De teamlijst één keer per sessie laden, zodra de kijker Sport in Instellingen opent.
    LaunchedEffect(Unit) {
        if (!directory.loaded) {
            espnLoading = true
            runCatching { directory.load() }
            espnLoading = false
        }
        if (query.trim().length >= 2) espnResults = directory.search(query)
    }

    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            espnResults = emptyList()
            sportsDbResults = emptyList()
            return@LaunchedEffect
        }
        if (!directory.loaded) {
            espnLoading = true
            runCatching { directory.load() }
            espnLoading = false
        }
        espnResults = directory.search(trimmed)
        // TheSportsDB pas na een korte pauze, zodat niet elke toetsaanslag een aanvraag doet.
        delay(400L)
        sportsDbLoading = true
        sportsDbResults = runCatching { sportsDb.searchTeams(trimmed) }.getOrDefault(emptyList())
        sportsDbLoading = false
    }

    val leaguesByNamespace = remember {
        SportsLeague.all
            .filter { it.groups == null && !it.rankedOnly && !it.postseasonOnly }
            .associateBy { SportsLeague.teamNamespace(it.path) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
    ) {
        Text("Sport", style = MaterialTheme.typography.h4, color = Color.White)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Wedstrijden, standen en nieuws komen rechtstreeks van ESPN; ontbrekende teamlogo's kunnen uit TheSportsDB worden aangevuld. Je favoriete teams en aangezette competities staan alleen op deze pc in sports.json.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )
        Spacer(Modifier.height(14.dp))

        // Favoriete teams
        Text("Jouw teams", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        val favorites = state.favoriteTeams
        if (favorites.isEmpty()) {
            Text(
                text = "Nog geen favoriete teams. Zoek hieronder op naam en druk op de ster.",
                color = VeyraColors.faint,
                fontSize = 13.sp,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (team in favorites) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        SportsLogo(team.logoUrl, 28.dp)
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = team.name,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOfNotNull(
                                    team.abbreviation.takeIf { it.isNotBlank() },
                                    team.leagueId?.let { SportsLeague.byId(it)?.name },
                                ).joinToString(" · "),
                                color = VeyraColors.faint,
                                fontSize = 11.sp,
                            )
                        }
                        SportsFavoriteStar(favorite = true, onToggle = { store.removeFavorite(team.id) }, size = 16.dp)
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        // Teams zoeken
        Text("Team zoeken", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        VeyraTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Naam of afkorting van een team, bv. Club Brugge of Lakers",
            modifier = Modifier.fillMaxWidth(),
        )
        if (query.trim().length in 1..1) {
            Spacer(Modifier.height(6.dp))
            Text("Typ minstens twee letters om te zoeken.", color = VeyraColors.faint, fontSize = 12.sp)
        }
        if (espnLoading) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(color = VeyraColors.cyan, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Text("Teams van ESPN laden…", color = VeyraColors.secondary, fontSize = 12.sp)
            }
        }
        if (query.trim().length >= 2 && !espnLoading && espnResults.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("ESPN", color = VeyraColors.cyan.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (team in espnResults.take(12)) {
                    val namespace = team.id.substringBeforeLast(':')
                    val league = leaguesByNamespace[namespace]
                    SportsSearchResultRow(
                        team = team,
                        subtitle = league?.name ?: namespace,
                        favorite = store.isFavoriteTeam(team.id),
                        onToggle = { store.toggleFavorite(team, league) },
                    )
                }
            }
        }
        if (query.trim().length >= 2 && (sportsDbLoading || sportsDbResults.isNotEmpty())) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("THE SPORTSDB", color = VeyraColors.cyan.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                if (sportsDbLoading) {
                    CircularProgressIndicator(color = VeyraColors.cyan, strokeWidth = 2.dp, modifier = Modifier.size(12.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            val espnNames = espnResults.map { it.name.lowercase() }.toSet()
            val extra = sportsDbResults.filter { it.name.lowercase() !in espnNames }.take(6)
            if (extra.isEmpty() && !sportsDbLoading) {
                Text("Geen extra teams gevonden bij TheSportsDB.", color = VeyraColors.faint, fontSize = 12.sp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (team in extra) {
                    SportsSearchResultRow(
                        team = team,
                        subtitle = "TheSportsDB",
                        favorite = store.isFavoriteTeam(team.id),
                        onToggle = { store.toggleFavorite(team, null) },
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))

        // Competities per sport
        Text("Competities", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Zonder wijziging staan alle competities aan. Zet een sport of losse competitie uit om hem van de Sport-pagina te halen.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            for (category in SportCategory.entries) {
                val categoryOn = store.isCategoryEnabled(category)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VeyraChip(
                            text = if (categoryOn) "${category.displayName} · aan" else "${category.displayName} · uit",
                            selected = categoryOn,
                            onClick = { store.setCategory(category, !categoryOn) },
                        )
                    }
                    if (categoryOn) {
                        val leagues = SportsLeague.all.filter { it.sport == category }
                        for (chunk in leagues.chunked(3)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                for (league in chunk) {
                                    VeyraChip(
                                        text = league.name,
                                        selected = store.isLeagueEnabled(league.id),
                                        onClick = { store.setLeague(league.id, !store.isLeagueEnabled(league.id)) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))

        // Weergave
        Text("Weergave", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VeyraChip(
                text = "Ontbrekende logo's uit TheSportsDB",
                selected = state.extraTeamBadges,
                onClick = { store.setExtraTeamBadges(!state.extraTeamBadges) },
            )
            VeyraChip(
                text = "Uitslagen verbergen",
                selected = state.hideScores,
                onClick = { store.setHideScores(!state.hideScores) },
            )
            VeyraChip(
                text = "Doelpuntmelding tijdens het kijken",
                selected = state.goalAlerts,
                onClick = { store.setGoalAlerts(!state.goalAlerts) },
            )
            if (onToggleHideScoreSpoilers != null) {
                VeyraChip(
                    text = "Uitslag verbergen tot tik",
                    selected = hideScoreSpoilers,
                    onClick = onToggleHideScoreSpoilers,
                )
            }
            if (onToggleChooseChannelOnTap != null) {
                VeyraChip(
                    text = "Zender kiezen bij tik",
                    selected = chooseChannelOnTap,
                    onClick = onToggleChooseChannelOnTap,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Uitslag verbergen tot tik vervaagt de stand op live en afgelopen wedstrijden tot je erop tikt — in Sport en op de wedstrijdpagina (Apple: Algemeen → Sport).",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Teams: ${state.favoriteTeams.size} favoriet · Competities aan: ${store.enabledLeagues().size} van ${SportsLeague.all.size}",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun SportsSearchResultRow(
    team: SportsTeam,
    subtitle: String,
    favorite: Boolean,
    onToggle: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (hovered) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.035f))
            .border(1.dp, if (favorite) VeyraColors.cyan.copy(alpha = 0.4f) else Color.Transparent, RoundedCornerShape(10.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        SportsLogo(team.logoUrl, 26.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = team.name,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(team.abbreviation.takeIf { it.isNotBlank() }, subtitle).joinToString(" · "),
                color = VeyraColors.faint,
                fontSize = 11.sp,
            )
        }
        SportsFavoriteStar(favorite = favorite, onToggle = onToggle, size = 16.dp)
    }
}
