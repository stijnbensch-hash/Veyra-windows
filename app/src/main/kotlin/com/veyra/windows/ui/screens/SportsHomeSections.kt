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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.diagnostics.SportMeasurementCenter
import com.veyra.windows.data.sports.SportsFormat
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.data.sports.SportsStore
import com.veyra.windows.data.sports.SportsTeam
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.SpoilerScore
import com.veyra.windows.ui.RemoteImage
import java.time.LocalDate
import java.time.ZoneId

/**
 * De secties van Apple's Sport-home (`Shared/Bento/VeyraSportsHome`, `VeyraSportsStage`,
 * `VeyraSportsTodayTimeline`, `VeyraSportsUpcomingSection`, `VeyraSportsResultsSection` en
 * `VeyraSportMatchCard`), één op één overgenomen voor Windows: Live voor jou (grote stage +
 * chips), Vandaag (tijdlijn), Binnenkort (per dag gegroepeerd), Afgelopen (kaartenrij) en
 * Ontdek meer (kaartenrij). De maten zijn Apple's "regular" (iPad/Mac) maat.
 */

/** De eerste letter(s) van een teamnaam als er geen logo is (Apple: `VeyraSportFormat.initials`). */
private fun teamInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(2).uppercase()
        else -> (words[0].take(1) + words[1].take(1)).uppercase()
    }
}

/** Een teamlogo zonder eigen cirkelvorm; alleen de initialen-fallback krijgt een zacht rond vlak. */
@Composable
internal fun SportsTeamCrest(url: String?, name: String, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        if (!url.isNullOrBlank()) {
            RemoteImage(
                url = url,
                contentDescription = null,
                modifier = Modifier.size(size),
                contentScale = ContentScale.Fit,
            )
        } else {
            Box(
                modifier = Modifier.size(size).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = teamInitials(name),
                    color = Color.White,
                    fontSize = (size.value * 0.28f).sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

/** De competitie- of teamnaam met "#13" in cyaan ervoor (college-ranglijst). */
@Composable
private fun RankedName(
    name: String,
    rank: Int?,
    fontSize: Int,
    fontWeight: FontWeight,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    textAlign: TextAlign? = null,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (rank != null) {
            Text(
                text = "#$rank",
                color = VeyraColors.cyan,
                fontSize = (fontSize * 0.82f).sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            text = name,
            color = color,
            fontSize = fontSize.sp,
            fontWeight = fontWeight,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
        )
    }
}

/** Het wedstrijdresultaat als tekst, verborgen als de kijker uitslagen verbergt. */
internal fun matchScoreText(match: SportsMatch, hideScores: Boolean): String? {
    if (!match.showsScore || hideScores) return null
    val home = match.homeScore ?: return null
    val away = match.awayScore ?: return null
    return "$home-$away"
}

/** De kop van een wedstrijdkaart: klok + tijdstip, "BEGINT ZO", of live-status. */
@Composable
private fun MatchCardHeader(match: SportsMatch, now: Long, zone: ZoneId) {
    val live = match.phase == SportsMatch.Phase.Live
    val startsSoon = match.phase == SportsMatch.Phase.Scheduled && match.date > now && match.date - now <= 1_800_000L
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (live) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(VeyraColors.red))
            Text(
                text = match.detail.ifBlank { "LIVE" },
                color = VeyraColors.red,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            if (startsSoon) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(VeyraColors.red)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "BEGINT ZO",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    )
                }
            }
            Icon(
                imageVector = Icons.Filled.AccessTime,
                contentDescription = null,
                tint = VeyraColors.cyan,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = SportsFormat.time(match.date, zone),
                color = VeyraColors.cyan,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            if (SportsFormat.dayNumber(match.date, zone) != SportsFormat.dayNumber(now, zone)) {
                Text(
                    text = SportsFormat.dayShort(match.date, zone).uppercase(),
                    color = VeyraColors.cyan,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        if (!match.tvBroadcast.isNullOrBlank()) {
            Text(
                text = match.tvBroadcast,
                color = VeyraColors.red,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
            )
        }
    }
}

/** Eén teamregel in een wedstrijdkaart (logo 50, naam 20/17, live stand rechts in rood). */
@Composable
private fun MatchCardTeamRow(match: SportsMatch, team: SportsTeam, rank: Int?, score: String?, top: Boolean) {
    val live = match.phase == SportsMatch.Phase.Live
    val fontSize = if (top) 20 else 17
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SportsTeamCrest(team.logoUrl, team.name, 50.dp)
        RankedName(
            name = team.name,
            rank = rank,
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            modifier = Modifier.weight(1f),
        )
        if (live && score != null) {
            SpoilerScore(
                text = score,
                color = VeyraColors.red,
                fontSize = fontSize.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

/**
 * De compacte wedstrijdkaart voor "Ontdek meer", "Binnenkort" en "Afgelopen", gelijk aan Apple's
 * `VeyraSportMatchCard`: kop met klok en tijdstip, de twee teams onder elkaar, en onderaan het
 * competitielabel in kleine kapitalen. 360 breed, minstens 168 hoog, radius 18.
 */
@Composable
fun SportsMatchCard(
    match: SportsMatch,
    now: Long,
    store: SportsStore,
    onOpen: () -> Unit,
) {
    LaunchedEffect(match.id) { SportMeasurementCenter.noteCard(match) }
    val zone = remember { ZoneId.systemDefault() }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(18.dp)
    val hideScores = store.hideScores()
    val live = match.phase == SportsMatch.Phase.Live
    val startsSoon = match.phase == SportsMatch.Phase.Scheduled && match.date > now && match.date - now <= 1_800_000L
    Column(
        modifier = Modifier
            .width(360.dp)
            .heightIn(min = 168.dp)
            .hoverable(interaction)
            .clip(shape)
            .background(
                if (live) VeyraColors.red.copy(alpha = 0.22f)
                else VeyraColors.surface.copy(alpha = 0.92f),
                shape,
            )
            .border(
                width = if (startsSoon) 1.5.dp else 1.dp,
                color = when {
                    hovered -> VeyraColors.cyan.copy(alpha = 0.65f)
                    live || startsSoon -> VeyraColors.red.copy(alpha = 0.55f)
                    else -> Color.White.copy(alpha = 0.14f)
                },
                shape = shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MatchCardHeader(match, now, zone)
        if (live && !match.situation.isNullOrBlank()) {
            Text(
                text = match.situation,
                color = Color.White.copy(alpha = 0.75f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MatchCardTeamRow(
                match = match,
                team = match.home,
                rank = match.homeRank,
                score = if (live && !hideScores) match.homeScore else null,
                top = true,
            )
            MatchCardTeamRow(
                match = match,
                team = match.away,
                rank = match.awayRank,
                score = if (live && !hideScores) match.awayScore else null,
                top = false,
            )
        }
        Spacer(Modifier.weight(1f))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (!match.league.logoUrl.isNullOrBlank()) {
                RemoteImage(
                    url = match.league.logoUrl,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    contentScale = ContentScale.Fit,
                )
            }
            Text(
                text = match.cardCompetition.uppercase(),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // De naam van de bowl gaat voor; het stadion krijgt de ruimte die overblijft (Apple: `layoutPriority`).
            val venue = match.venue?.takeIf { it.isNotBlank() }
            if (venue != null) {
                Text(
                    text = venue,
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * "Live voor jou": de grote stage voor de belangrijkste live wedstrijd met daaronder de chips van
 * de overige live wedstrijden (Apple: `VeyraSportsLiveStage` + `VeyraSportsStage`).
 */
@Composable
fun SportsLiveStage(
    events: List<SportsMatch>,
    now: Long,
    store: SportsStore,
    onOpen: (SportsMatch) -> Unit,
) {
    if (events.isEmpty()) return
    var selectedId by remember { mutableStateOf<String?>(null) }
    val big = events.firstOrNull { it.id == selectedId } ?: events.first()
    val others = events.filter { it.id != big.id }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SportsSectionLabel("Live voor jou", live = true)
        SportsStageCard(match = big, now = now, store = store, onOpen = { onOpen(big) })
        if (others.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                for (event in others) {
                    val interaction = remember { MutableInteractionSource() }
                    val hovered by interaction.collectIsHoveredAsState()
                    val chipShape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier
                            .widthIn(min = 170.dp)
                            .hoverable(interaction)
                            .clip(chipShape)
                            .background(VeyraColors.surface, chipShape)
                            .border(
                                1.dp,
                                if (hovered) VeyraColors.cyan.copy(alpha = 0.65f) else VeyraColors.red.copy(alpha = 0.3f),
                                chipShape,
                            )
                            .clickable(interactionSource = interaction, indication = null) { selectedId = event.id }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(VeyraColors.red))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = event.rankedTitle,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (event.showsScore && event.homeScore != null && event.awayScore != null) {
                                SpoilerScore(
                                    text = "${event.homeScore}-${event.awayScore}",
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** De grote stage-kaart (Apple: `VeyraSportsStage`): competitie, live-status, logo's, stand en zender. */
@Composable
private fun SportsStageCard(match: SportsMatch, now: Long, store: SportsStore, onOpen: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(24.dp)
    val hideScores = store.hideScores()
    val live = match.phase == SportsMatch.Phase.Live
    val past = match.phase == SportsMatch.Phase.Finished
    val score = matchScoreText(match, hideScores)
    val zone = remember { ZoneId.systemDefault() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .hoverable(interaction)
            .clip(shape)
            .background(if (live) VeyraColors.red.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.08f), shape)
            .border(
                width = 1.5.dp,
                color = when {
                    hovered -> VeyraColors.cyan.copy(alpha = 0.7f)
                    live -> VeyraColors.red.copy(alpha = 0.55f)
                    else -> Color.White.copy(alpha = 0.14f)
                },
                shape = shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = match.cardCompetition.uppercase(),
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        when {
            live -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(VeyraColors.red))
                Text(
                    text = if (match.detail.isNotBlank()) "LIVE · ${match.detail}" else "LIVE",
                    color = VeyraColors.red,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            past -> Text(
                text = "AFGELOPEN",
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp,
            )
            else -> Text(
                text = SportsFormat.whenLabel(match.date, now, zone),
                color = VeyraColors.cyan,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(30.dp)) {
            StageTeamBadge(match.home, match.homeRank)
            if (score != null) {
                SpoilerScore(
                    text = score,
                    color = Color.White,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.widthIn(min = 100.dp),
                )
            } else {
                Text(
                    text = "vs",
                    color = Color.White.copy(alpha = 0.4f),
                    fontSize = 42.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = 100.dp),
                )
            }
            StageTeamBadge(match.away, match.awayRank)
        }
        val footer = match.tvBroadcast?.takeIf { it.isNotBlank() } ?: match.venue?.takeIf { it.isNotBlank() }
        if (footer != null) {
            Text(
                text = footer,
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StageTeamBadge(team: SportsTeam, rank: Int?) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(100.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.10f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (!team.logoUrl.isNullOrBlank()) {
                RemoteImage(
                    url = team.logoUrl,
                    contentDescription = null,
                    modifier = Modifier.size(100.dp).padding(6.dp),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Text(
                    text = teamInitials(team.name),
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        Row(
            modifier = Modifier.widthIn(max = 220.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        ) {
            if (rank != null) {
                Text(
                    text = "#$rank",
                    color = VeyraColors.cyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = team.name,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * "Vandaag": het sportschema van vandaag als tijdlijn met dunne verticale lijn (Apple:
 * `VeyraSportsTodayTimeline`). Cyaan stip = aankomend, rood = live, grijs = afgelopen; wedstrijden
 * van favoriete teams staan uitgelicht met een ster.
 */
@Composable
fun SportsTodayTimeline(
    events: List<SportsMatch>,
    now: Long,
    favorites: Set<String>,
    store: SportsStore,
    onOpen: (SportsMatch) -> Unit,
) {
    if (events.isEmpty()) return
    val zone = remember { ZoneId.systemDefault() }
    val hideScores = store.hideScores()
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SportsSectionLabel("Vandaag")
        Column {
            events.forEachIndexed { index, event ->
                val live = event.phase == SportsMatch.Phase.Live
                val past = event.phase == SportsMatch.Phase.Finished || (event.phase == SportsMatch.Phase.Scheduled && event.date < now)
                val markerColor = when {
                    live -> VeyraColors.red
                    past -> Color.White.copy(alpha = 0.25f)
                    else -> VeyraColors.cyan
                }
                val favorite = event.home.id in favorites || event.away.id in favorites
                val rowShape = RoundedCornerShape(12.dp)
                val rowModifier = if (favorite) {
                    Modifier
                        .fillMaxWidth()
                        .clip(rowShape)
                        .background(VeyraColors.cyan.copy(alpha = 0.14f), rowShape)
                        .border(1.dp, VeyraColors.cyan.copy(alpha = 0.55f), rowShape)
                        .padding(horizontal = 10.dp)
                } else {
                    Modifier.fillMaxWidth()
                }
                Row(
                    modifier = rowModifier
                        .clickable { onOpen(event) }
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = SportsFormat.time(event.date, zone),
                        color = if (past) Color.White.copy(alpha = 0.4f) else Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(52.dp),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(5.dp))
                        Box(Modifier.size(10.dp).clip(CircleShape).background(markerColor))
                        if (index != events.lastIndex) {
                            Box(
                                Modifier
                                    .width(1.5.dp)
                                    .height(46.dp)
                                    .background(Color.White.copy(alpha = 0.12f)),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f).padding(bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (favorite) {
                                Icon(
                                    imageVector = Icons.Filled.Star,
                                    contentDescription = "Favoriet team",
                                    tint = VeyraColors.cyan,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                            RankedName(
                                name = event.home.name,
                                rank = event.homeRank,
                                fontSize = 16,
                                fontWeight = if (favorite) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (past) Color.White.copy(alpha = 0.45f) else Color.White,
                            )
                            Text(
                                text = "–",
                                color = if (past) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.7f),
                                fontSize = 16.sp,
                            )
                            RankedName(
                                name = event.away.name,
                                rank = event.awayRank,
                                fontSize = 16,
                                fontWeight = if (favorite) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (past) Color.White.copy(alpha = 0.45f) else Color.White,
                            )
                        }
                        Text(
                            text = event.cardCompetition,
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (live) {
                            val score = matchScoreText(event, hideScores)
                            Row(
                                modifier = Modifier.padding(top = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(Modifier.size(5.dp).clip(CircleShape).background(VeyraColors.red))
                                if (score != null) {
                                    SpoilerScore(
                                        text = score,
                                        color = VeyraColors.red,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                } else {
                                    Text(
                                        text = "LIVE",
                                        color = VeyraColors.red,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        } else if (past) {
                            val score = matchScoreText(event, hideScores)
                            if (score != null) {
                                SpoilerScore(
                                    text = score,
                                    color = Color.White.copy(alpha = 0.55f),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "Binnenkort": toekomstige wedstrijden gegroepeerd per dag (Apple: `VeyraSportsUpcomingSection`). */
@Composable
fun SportsUpcomingSection(
    events: List<SportsMatch>,
    now: Long,
    store: SportsStore,
    onOpen: (SportsMatch) -> Unit,
) {
    if (events.isEmpty()) return
    val zone = remember { ZoneId.systemDefault() }
    val today: LocalDate = remember(now, zone) {
        java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    }
    fun bucket(event: SportsMatch): Int {
        val day = java.time.Instant.ofEpochMilli(event.date).atZone(zone).toLocalDate()
        val index = java.time.temporal.ChronoUnit.DAYS.between(today, day)
        return when (index) {
            1L -> 0
            in 2L..6L -> 1
            else -> 2
        }
    }
    val titles = listOf("Morgen", "Deze week", "Later")
    val groups = titles.indices.mapNotNull { index ->
        val list = events.filter { bucket(it) == index }.sortedBy { it.date }
        if (list.isEmpty()) null else index to list
    }
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        SportsSectionLabel("Binnenkort")
        for ((index, list) in groups) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = titles[index],
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    for (event in list) {
                        SportsMatchCard(match = event, now = now, store = store, onOpen = { onOpen(event) })
                    }
                }
            }
        }
    }
}

/** "Afgelopen": uitslagen van gekozen teams en competities, nieuwste eerst (Apple: `VeyraSportsResultsSection`). */
@Composable
fun SportsResultsSection(
    events: List<SportsMatch>,
    now: Long,
    store: SportsStore,
    onOpen: (SportsMatch) -> Unit,
) {
    if (events.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SportsSectionLabel("Afgelopen")
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            for (event in events) {
                SportsMatchCard(match = event, now = now, store = store, onOpen = { onOpen(event) })
            }
        }
    }
}

/** "Ontdek meer": wedstrijden buiten je favorieten als kaartenrij (Apple's `VeyraSportsHome`-ontdekrij). */
@Composable
fun SportsDiscoverSection(
    events: List<SportsMatch>,
    now: Long,
    store: SportsStore,
    onOpen: (SportsMatch) -> Unit,
) {
    if (events.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = "ONTDEK MEER",
            color = Color.White.copy(alpha = 0.5f),
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 2.sp,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            for (event in events) {
                SportsMatchCard(match = event, now = now, store = store, onOpen = { onOpen(event) })
            }
        }
    }
}
