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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.sports.SportsCardEvent
import com.veyra.windows.data.sports.SportsFormat
import com.veyra.windows.data.sports.SportsLeague
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.data.sports.SportsStore
import com.veyra.windows.data.sports.SportsTeam
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.SpoilerScore
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.RemoteImage

/** De tabbladen van een competitie- of teamdetail (Apple: `VeyraSportsDetailTab`), met hun icoon. */
enum class SportsTab(val title: String, val icon: ImageVector) {
    Schedule("Programma", Icons.Filled.CalendarMonth),
    Season("Seizoen", Icons.Filled.ViewList),
    Standings("Stand", Icons.Filled.FormatListNumbered),
    Rankings("Ranking", Icons.Filled.EmojiEvents),
    Roster("Selectie", Icons.Filled.Group),
    News("Nieuws", Icons.Filled.Newspaper),
}

/** Het teamlogo in een rustig glazen plaatje; zonder logo een neutrale sportbeker. */
@Composable
fun SportsLogo(url: String?, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (!url.isNullOrBlank()) {
            RemoteImage(
                url = url,
                contentDescription = null,
                modifier = Modifier.size(size).padding(size * 0.12f),
                contentScale = ContentScale.Fit,
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.28f),
                modifier = Modifier.size(size * 0.45f),
            )
        }
    }
}

/** "#4" in cyaan vóór de teamnaam (college-ranglijst). */
@Composable
fun SportsRankTag(rank: Int) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(VeyraColors.cyan.copy(alpha = 0.16f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = "#$rank",
            color = VeyraColors.cyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}

/**
 * De sectiekop van de Sport-pagina's, zoals Apple's `VeyraSportsTeamStrip`-kop: de titel in
 * hoofdletters (18 heavy, getrackt 2, cyaan 85%) met rechts de lijn in ijs→cyaan→rood. Bij
 * "Live voor jou" (`live = true`) staat er een rode stip van 7 voor en is de tekst rood, zonder lijn
 * (Apple: `VeyraSportsLiveStage`).
 */
@Composable
fun SportsSectionLabel(title: String, modifier: Modifier = Modifier, live: Boolean = false) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (live) 6.dp else 12.dp),
    ) {
        if (live) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(VeyraColors.red))
        }
        Text(
            text = title.uppercase(),
            color = if (live) VeyraColors.red.copy(alpha = 0.85f) else VeyraColors.cyan.copy(alpha = 0.85f),
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 2.sp,
        )
        if (!live) {
            com.veyra.windows.ui.VeyraSectionTitleLine(Modifier.weight(1f))
        }
    }
}

/**
 * De knoppenbalk van een detailscherm (Programma, Stand, Ranking, ...), zoals Apple's
 * `VeyraSportsTabBar`: een horizontaal scrollende rij capsules met icoon en naam (16 semivetzwart),
 * gekozen in vol cyaan met zwarte tekst, anders wit op 10% wit; 10 uit elkaar en 16×9 binnenmarge.
 */
@Composable
fun SportsTabBar(tabs: List<SportsTab>, selected: SportsTab, onSelect: (SportsTab) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { tab ->
            val isSelected = tab == selected
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            Row(
                modifier = Modifier
                    .hoverable(interaction)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (isSelected) VeyraColors.cyan
                        else if (hovered) Color.White.copy(alpha = 0.15f)
                        else Color.White.copy(alpha = 0.10f),
                    )
                    .clickable(interactionSource = interaction, indication = null) { onSelect(tab) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = null,
                    tint = if (isSelected) Color.Black else Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = tab.title,
                    color = if (isSelected) Color.Black else Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Een ster naast een team waarmee je het favoriet maakt of niet meer volgt. */
@Composable
fun SportsFavoriteStar(favorite: Boolean, onToggle: () -> Unit, size: Dp = 18.dp) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = Modifier
            .size(size + 14.dp)
            .clip(CircleShape)
            .hoverable(interaction)
            .background(if (hovered) Color.White.copy(alpha = 0.09f) else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
            contentDescription = if (favorite) "Verwijder uit favoriete teams" else "Maak favoriet team",
            tint = if (favorite) VeyraColors.red else Color.White.copy(alpha = 0.5f),
            modifier = Modifier.size(size),
        )
    }
}

/** Eén tegel uit "Jouw teams" (Apple: `VeyraSportsTeamStrip`'s `TeamTileContent`): 180×190, logo 48%, naam en wedstrijdregel. */
@Composable
fun SportsTeamTile(
    team: SportsTeam,
    live: Boolean,
    metaLine: String?,
    onOpen: () -> Unit,
    /** De regel is een wedstrijdstand (live): volgt "Uitslag verbergen tot tik". */
    metaSpoiler: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .width(180.dp)
            .height(190.dp)
            .hoverable(interaction)
            .clip(shape)
            .background(VeyraFrame.fill, shape)
            .border(if (hovered) 2.dp else 1.dp, if (hovered) VeyraColors.cyan.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.08f), shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .padding(horizontal = 10.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        ) {
            SportsTeamCrest(team.logoUrl, team.name, 86.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = team.name,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                if (!metaLine.isNullOrBlank()) {
                    if (metaSpoiler) {
                        SpoilerScore(
                            text = metaLine,
                            color = if (live) VeyraColors.red else VeyraColors.cyan,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    } else {
                        Text(
                            text = metaLine,
                            color = if (live) VeyraColors.red else VeyraColors.cyan,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        if (live) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(VeyraColors.red))
                Text(
                    text = "LIVE",
                    color = VeyraColors.red,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.5.sp,
                )
            }
        }
    }
}

/** Eén tegel uit "Jouw competities" (Apple: `VeyraSportsLeagueStrip`'s `LeagueTileContent`): 190×120, logo en naam. */
@Composable
fun SportsLeagueTile(league: SportsLeague, onOpen: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .width(190.dp)
            .height(120.dp)
            .hoverable(interaction)
            .clip(shape)
            .background(VeyraFrame.fill, shape)
            .border(if (hovered) 2.dp else 1.dp, if (hovered) VeyraColors.cyan.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.08f), shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .padding(horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Box(modifier = Modifier.width(102.dp).height(60.dp), contentAlignment = Alignment.Center) {
            if (!league.logoUrl.isNullOrBlank()) {
                RemoteImage(
                    url = league.logoUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.EmojiEvents,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.3f),
                    modifier = Modifier.size(34.dp),
                )
            }
        }
        Text(
            text = league.name,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** De kaartenrij van een live wedstrijd: geel of rood met minuut en speler. */
@Composable
private fun SportsCardsRow(cards: List<SportsCardEvent>) {
    if (cards.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        cards.take(6).forEach { card ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    Modifier
                        .width(8.dp)
                        .height(12.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (card.isRed) VeyraColors.red else Color(0xFFF2C230)),
                )
                Text(
                    text = listOf(card.minute, card.player).filter { it.isNotBlank() }.joinToString(" "),
                    color = VeyraColors.secondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Een wedstrijdrij met het thuisteam boven en het uitteam eronder (Apple: de dubbele rij uit
 * `VeyraSportsLeagueDetailView`), elk met logo, rang en naam, en rechts de tijd of de uitslag.
 */
@Composable
fun SportsMatchRow(
    match: SportsMatch,
    now: Long,
    store: SportsStore,
    onOpen: () -> Unit,
    onOpenTeam: (SportsTeam) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(14.dp)
    val hideScores = store.hideScores()
    val (homeScore, awayScore) = if (match.showsScore && !hideScores) {
        match.homeScore to match.awayScore
    } else {
        null to null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hoverable(interaction)
            .clip(shape)
            .background(if (hovered) Color.White.copy(alpha = 0.11f) else Color.White.copy(alpha = 0.06f), shape)
            .border(1.dp, if (hovered) VeyraColors.cyan.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.10f), shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SportsTeamRowLine(match.home, match.homeRank, homeScore, match, now, store, onOpenTeam)
            SportsTeamRowLine(match.away, match.awayRank, awayScore, match, now, store, onOpenTeam)
            val liveDetail = listOfNotNull(
                match.situation,
                match.timeouts?.let { "Time-outs $it" },
                match.lastPlay,
            ).filter { it.isNotBlank() }
            if (match.cards.isNotEmpty()) SportsCardsRow(match.cards)
            if (liveDetail.isNotEmpty() && match.phase == SportsMatch.Phase.Live) {
                Text(
                    text = liveDetail.joinToString(" · "),
                    color = VeyraColors.secondary,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.widthIn(min = 96.dp)) {
            if (match.phase == SportsMatch.Phase.Live) {
                SportsLivePill()
                Spacer(Modifier.height(4.dp))
            }
            Text(
                text = if (match.phase == SportsMatch.Phase.Scheduled) {
                    if (SportsFormat.dayNumber(match.date) == SportsFormat.dayNumber(now)) {
                        SportsFormat.time(match.date)
                    } else {
                        SportsFormat.whenLabel(match.date, now)
                    }
                } else {
                    match.statusLabel()
                },
                color = if (match.phase == SportsMatch.Phase.Live) VeyraColors.red else VeyraColors.secondary,
                fontSize = 12.sp,
                fontWeight = if (match.phase == SportsMatch.Phase.Live) FontWeight.Bold else FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!match.venue.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = match.venue,
                    color = VeyraColors.faint,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SportsTeamRowLine(
    team: SportsTeam,
    rank: Int?,
    score: String?,
    match: SportsMatch,
    now: Long,
    store: SportsStore,
    onOpenTeam: (SportsTeam) -> Unit,
) {
    val favorite = store.isFavoriteTeam(team.id)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SportsFavoriteStar(favorite = favorite, onToggle = { store.toggleFavorite(team, match.league) }, size = 15.dp)
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .clickable { onOpenTeam(team) },
        ) {
            SportsLogo(team.logoUrl, 26.dp)
        }
        if (rank != null) SportsRankTag(rank)
        Text(
            text = team.name,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .clickable { onOpenTeam(team) },
        )
        if (score != null) {
            SpoilerScore(
                text = score,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun SportsLivePill() {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(VeyraColors.red.copy(alpha = 0.22f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = "LIVE",
            color = VeyraColors.red,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp,
        )
    }
}
