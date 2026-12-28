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

/** Eén tegel uit "Jouw teams". */
@Composable
fun SportsTeamTile(
    team: SportsTeam,
    nextLabel: String?,
    favorite: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .width(238.dp)
            .hoverable(interaction)
            .clip(shape)
            .veyraCard(active = hovered, radius = 16.dp)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SportsLogo(team.logoUrl, 40.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = team.name,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!nextLabel.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = nextLabel,
                    color = VeyraColors.secondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SportsFavoriteStar(favorite = favorite, onToggle = onToggleFavorite, size = 16.dp)
    }
}

/** Eén tegel uit "Jouw competities". */
@Composable
fun SportsLeagueTile(league: SportsLeague, liveCount: Int, onOpen: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .widthIn(min = 190.dp)
            .hoverable(interaction)
            .clip(shape)
            .veyraCard(active = hovered, radius = 16.dp)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SportsLogo(league.logoUrl, 30.dp)
        Column {
            Text(
                text = league.name,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (liveCount > 0) "$liveCount live" else league.sport.displayName,
                color = if (liveCount > 0) VeyraColors.red else VeyraColors.secondary,
                fontSize = 11.sp,
                fontWeight = if (liveCount > 0) FontWeight.Bold else FontWeight.Normal,
            )
        }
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
            Text(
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

/** Een wedstrijdkaart voor de rij bovenaan ("Highlights"), gelijk aan Apple's `VeyraSportMatchCard`. */
@Composable
fun SportsMatchCard(
    match: SportsMatch,
    now: Long,
    store: SportsStore,
    onOpen: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(18.dp)
    val hideScores = store.hideScores()
    Column(
        modifier = Modifier
            .width(262.dp)
            .hoverable(interaction)
            .clip(shape)
            .veyraCard(active = hovered, radius = 18.dp)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = match.league.name.uppercase(),
                color = VeyraColors.cyan.copy(alpha = 0.9f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.1.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (match.phase == SportsMatch.Phase.Live) SportsLivePill()
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SportsCardTeamLine(match.home, match.homeRank, if (match.showsScore && !hideScores) match.homeScore else null)
                SportsCardTeamLine(match.away, match.awayRank, if (match.showsScore && !hideScores) match.awayScore else null)
            }
        }
        Text(
            text = when (match.phase) {
                SportsMatch.Phase.Scheduled -> SportsFormat.whenLabel(match.date, now)
                else -> match.statusLabel()
            },
            color = if (match.phase == SportsMatch.Phase.Live) VeyraColors.red else VeyraColors.secondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SportsCardTeamLine(team: SportsTeam, rank: Int?, score: String?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SportsLogo(team.logoUrl, 28.dp)
        if (rank != null) SportsRankTag(rank)
        Text(
            text = team.name,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (score != null) {
            Text(text = score, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}
