package com.veyra.windows.ui.screens

import com.veyra.windows.data.iptv.IptvPlayback
import com.veyra.windows.data.settings.VeyraClock
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.History
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.home.HomeGuideLogic
import com.veyra.windows.data.home.HomeGuideRow
import com.veyra.windows.data.iptv.ChannelHealthStatus
import com.veyra.windows.data.iptv.ChannelHealthStore
import com.veyra.windows.data.iptv.ChannelMatching
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.VeyraPosterShape
import com.veyra.windows.ui.PosterTintGlow
import com.veyra.windows.ui.rememberPosterTint
import com.veyra.windows.ui.rememberRemoteBitmap
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** De hoogte van een gidsrij op de Mac (Apple: `VeyraHomeTVGuide.rowHeight`, niet-compact 72). */
private val GuideRowHeight = 72.dp

/** De zendertegel: Apple's ontwerpmaat 208 x 132, geschaald naar de rijhoogte (72/132 x 208 = 113,45). */
private val GuideLogoTileWidth = (72f / 132f * 208f).dp

/** De breedte van een programmakaart (Apple: min(max(136, minuten x 4), 520) op de Mac). */
private fun guideCardWidth(minutes: Long): androidx.compose.ui.unit.Dp =
    (minutes.coerceAtLeast(1L) * 4f).coerceIn(136f, 520f).dp

private val guideLocale = Locale.forLanguageTag("nl-NL")

private fun guideClock(ms: Long): String =
    VeyraClock.formatter(guideLocale).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

/** Het verloop van cyaan naar rood over de rij (Apple: `VeyraGuideTint.mix`). */
private fun guideTint(t: Float): Color {
    val clamped = t.coerceIn(0f, 1f)
    return Color(
        red = 0.08f + (1.00f - 0.08f) * clamped,
        green = 0.84f + (0.13f - 0.84f) * clamped,
        blue = 1.00f + (0.27f - 1.00f) * clamped,
    )
}

/**
 * De TV-gids op Home (Apple: `VeyraHomeTVGuide`): de laatst bekeken zenders, elk met de zendertegel
 * links en daarnaast de uitzendingen tot het einde van de uitzenddag (06:00 de volgende ochtend).
 * Wat nu loopt is gevuld tot hoe ver het is, met een streep eronder; de rij begint bij de uitzending
 * van nu. Klikken op een kaart start de zender (of speelt een afgelopen uitzending terug).
 */
@Composable
internal fun HomeTvGuideSection(
    rows: List<HomeGuideRow>,
    nowMillis: Long,
    onPlay: (IptvChannel, IptvProgramme?, List<IptvProgramme>) -> Unit,
    onPlayFromStart: (IptvChannel, IptvProgramme, List<IptvProgramme>) -> Unit,
    onOpenGuide: () -> Unit,
    favoriteChannelIds: Set<String> = emptySet(),
    onToggleFavorite: (IptvChannel) -> Unit = {},
    onHideChannel: (IptvChannel) -> Unit = {},
    isFollowing: (String) -> Boolean = { false },
    onToggleFollow: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (rows.isEmpty()) return
    val healthStore = remember { ChannelHealthStore.shared }
    val health by healthStore.snapshot.collectAsState()
    val healthKey = rows.joinToString("|") { it.channel.streamUrl }
    // Apple's `VeyraGuideHealthDot`: de zendertegel op Home toont of de zender de laatste keer
    // speelde. Alleen de aanbieder wordt gevraagd of hij antwoordt; er gaat geen zender open.
    LaunchedEffect(healthKey) {
        rows.forEach { healthStore.checkProvider(it.channel) }
    }
    Column(modifier) {
        GuideHeader(onOpenGuide = onOpenGuide)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { row ->
                GuideChannelRow(
                    row = row,
                    nowMillis = nowMillis,
                    onPlay = onPlay,
                    onPlayFromStart = onPlayFromStart,
                    favorite = row.channel.id in favoriteChannelIds,
                    health = healthStore.status(row.channel.streamUrl, now = nowMillis, from = health),
                    onToggleFavorite = onToggleFavorite,
                    onHideChannel = onHideChannel,
                    isFollowing = isFollowing,
                    onToggleFollow = onToggleFollow,
                )
            }
        }
    }
}

/** Rechtsklikmenu op een gidskaart (Apple: `channelMenu` / `programmeMenu` in `VeyraHomeTVGuide`). */
@Composable
private fun GuideMenu(
    items: List<Pair<String, () -> Unit>>,
    content: @Composable () -> Unit,
) {
    if (items.isEmpty()) {
        content()
        return
    }
    ContextMenuArea(
        items = { items.map { (label, action) -> ContextMenuItem(label, action) } },
        enabled = true,
    ) {
        content()
    }
}

@Composable
private fun GuideHeader(onOpenGuide: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenGuide)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "TV-gids",
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = VeyraColors.secondary,
                modifier = Modifier.size(14.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f).height(1.dp).background(VeyraFrame.resting))
    }
}

@Composable
private fun GuideChannelRow(
    row: HomeGuideRow,
    nowMillis: Long,
    onPlay: (IptvChannel, IptvProgramme?, List<IptvProgramme>) -> Unit,
    onPlayFromStart: (IptvChannel, IptvProgramme, List<IptvProgramme>) -> Unit,
    favorite: Boolean,
    health: ChannelHealthStatus?,
    onToggleFavorite: (IptvChannel) -> Unit,
    onHideChannel: (IptvChannel) -> Unit,
    isFollowing: (String) -> Boolean,
    onToggleFollow: (String) -> Unit,
) {
    val channel = row.channel
    val placement = remember(channel, row.programmes, nowMillis) {
        HomeGuideLogic.placement(channel, row.programmes, nowMillis)
    }
    val shown = placement.shown
    val name = channel.name
    val tint = rememberPosterTint(channel.logoUrl)
    val listState = rememberLazyListState()
    // De rij begint bij wat nu bezig is; alles afgelopen, dan de laatste kaart (Apple's `anchorID`).
    val anchor = when {
        placement.upcoming.isNotEmpty() -> placement.past.size
        placement.behind -> shown.size
        else -> 0
    }
    LaunchedEffect(channel.id, anchor, shown.size, placement.behind) {
        if (shown.isNotEmpty() || placement.behind) {
            runCatching { listState.scrollToItem(anchor) }
        }
    }
    // Apple's `channelMenu`: "Kijk live", de favoriet aan of uit en "Zender verbergen". De zender
    // verdwijnt daarna uit de Home-gids; terugzetten gaat via het zenderbeheer in Live tv.
    val channelMenu = buildList {
        add("Kijk live" to { onPlay(channel, null, row.programmes) })
        add(
            (if (favorite) "Uit favorieten verwijderen" else "Aan favorieten toevoegen") to
                { onToggleFavorite(channel) },
        )
        add("Zender verbergen" to { onHideChannel(channel) })
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GuideMenu(channelMenu) {
            GuideLogoTile(
                channel = channel,
                name = name,
                tint = tint,
                catchUp = placement.finishedCatchUp,
                health = health,
                onClick = { onPlay(channel, null, row.programmes) },
            )
        }
        if (shown.isEmpty()) {
            GuideMenu(channelMenu) {
                GuideEmptyCard(
                    label = "Geen gidsinformatie",
                    onClick = { onPlay(channel, null, row.programmes) },
                )
            }
        } else {
            LazyRow(
                state = listState,
                modifier = Modifier.height(GuideRowHeight),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(
                    items = shown,
                    key = { index, programme -> "${channel.id}|$index|${programme.start}|${programme.title}" },
                ) { index, programme ->
                    val live = programme.start <= nowMillis && programme.end > nowMillis
                    val ended = programme.end <= nowMillis
                    val (startT, endT) = HomeGuideLogic.tint(index, shown.size)
                    // Apple's `programmeMenu`: Terugkijken (afgelopen), Kijk live, Kijk van begin (als
                    // het archief het lopende programma al kan terugspelen), volgen en favoriet.
                    val programmeMenu = buildList {
                        if (ended) add("Terugkijken" to { onPlay(channel, programme, row.programmes) })
                        add("Kijk live" to { onPlay(channel, null, row.programmes) })
                        if (HomeGuideLogic.canWatchFromStart(channel, programme, nowMillis)) {
                            add("Kijk van begin" to { onPlayFromStart(channel, programme, row.programmes) })
                        }
                        val following = isFollowing(programme.title)
                        add(
                            (if (following) "Niet meer volgen" else "Volg dit programma") to
                                { onToggleFollow(programme.title) },
                        )
                        add(
                            (if (favorite) "Uit favorieten verwijderen" else "Aan favorieten toevoegen") to
                                { onToggleFavorite(channel) },
                        )
                    }
                    GuideMenu(programmeMenu) {
                        GuideProgrammeCard(
                            programme = programme,
                            channelName = name,
                            live = live,
                            ended = ended,
                            nowMillis = nowMillis,
                            tintStart = guideTint(startT),
                            tintEnd = guideTint(endT),
                            onClick = {
                                if (ended) onPlay(channel, programme, row.programmes)
                                else onPlay(channel, null, row.programmes)
                            },
                        )
                    }
                }
                if (placement.behind) {
                    item(key = "behind:${channel.id}") {
                        GuideMenu(channelMenu) {
                            GuideEmptyCard(
                                label = "Geen gidsinformatie",
                                onClick = { onPlay(channel, null, row.programmes) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** De zendertegel links van de rij (Apple: `VeyraHomeTVGuide.logoTile`). */
@Composable
private fun GuideLogoTile(
    channel: IptvChannel,
    name: String,
    tint: Color?,
    catchUp: Boolean,
    health: ChannelHealthStatus?,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = VeyraPosterShape
    val logo = channel.logoUrl?.takeIf { it.isNotBlank() }
    val bitmap = rememberRemoteBitmap(logo)
    Box(
        modifier = Modifier
            .width(GuideLogoTileWidth)
            .height(GuideRowHeight)
            .hoverable(interaction)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.07f))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        } else {
            // Zonder (geladen) logo staat de zendernaam in het tegelvlak (Apple: `logoMarkSize` 20 op 132).
            Text(
                text = name,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 6.dp),
            )
        }
        PosterTintGlow(tint = tint, modifier = Modifier.fillMaxSize())
        if (catchUp) {
            Icon(
                imageVector = Icons.Filled.History,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.TopStart).padding(4.dp).size(11.dp),
            )
        }
        val dotColor = when (health) {
            ChannelHealthStatus.Online -> VeyraColors.green
            ChannelHealthStatus.Offline -> VeyraColors.red
            ChannelHealthStatus.Unknown, null -> Color.Gray
        }
        val dotDescription = when (health) {
            ChannelHealthStatus.Online -> "Zender bereikbaar"
            ChannelHealthStatus.Offline -> "Zender niet bereikbaar"
            ChannelHealthStatus.Unknown, null -> "Zenderstatus onbekend"
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(9.dp)
                .clip(CircleShape)
                .background(dotColor)
                .semantics { contentDescription = dotDescription },
        )
        Box(
            Modifier
                .fillMaxSize()
                .border(
                    width = if (hovered) 3.dp else 1.2.dp,
                    color = if (hovered) VeyraColors.cyan.copy(alpha = 0.9f) else {
                        val base = tint ?: Color.White
                        base.copy(alpha = if (tint == null) 0.18f else 0.6f)
                    },
                    shape = shape,
                ),
        )
    }
}

/** Eén uitzending als kaart (Apple: `VeyraHomeTVGuide.programmeCard`). */
@Composable
private fun GuideProgrammeCard(
    programme: IptvProgramme,
    channelName: String,
    live: Boolean,
    ended: Boolean,
    nowMillis: Long,
    tintStart: Color,
    tintEnd: Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = VeyraPosterShape
    val minutes = ((programme.end - programme.start) / 60_000L).coerceAtLeast(1L)
    val width = guideCardWidth(minutes)
    val length = (programme.end - programme.start).coerceAtLeast(1L)
    val passed = if (live) ((nowMillis - programme.start).toFloat() / length).coerceIn(0f, 1f) else 0f
    val fillAlpha = if (live) 0.16f else 0.08f
    val fill = Brush.horizontalGradient(
        listOf(tintStart.copy(alpha = fillAlpha), tintEnd.copy(alpha = fillAlpha)),
    )
    val nowFill = Brush.horizontalGradient(
        listOf(tintStart.copy(alpha = 0.30f), tintEnd.copy(alpha = 0.30f)),
    )
    val barFill = Brush.horizontalGradient(listOf(tintStart, tintEnd))
    Box(
        modifier = Modifier
            .width(width)
            .height(GuideRowHeight)
            .hoverable(interaction)
            .clip(shape)
            .background(fill)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        if (live) {
            // Gevuld tot hoe ver de uitzending is, met een streep eronder (Apple: `VeyraGuideNowFill`).
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(passed)
                    .fillMaxHeight()
                    .background(nowFill),
            )
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(Color.White.copy(alpha = 0.22f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(passed)
                        .fillMaxHeight()
                        .background(barFill),
                )
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (live) {
                    Text(
                        text = "NU",
                        color = Color.Black,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(VeyraColors.cyan)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                    Text(
                        text = channelName.uppercase(Locale.forLanguageTag("nl-NL")),
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (ended) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(12.dp),
                    )
                }
                Text(
                    text = guideClock(programme.start),
                    color = Color.White.copy(alpha = if (live) 0.9f else 0.55f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
            Text(
                text = programme.title,
                color = Color.White.copy(alpha = if (live) 1f else 0.72f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .border(
                    width = if (hovered) 3.dp else if (live) 1.8.dp else 1.2.dp,
                    brush = if (hovered) VeyraFrame.active else Brush.horizontalGradient(
                        listOf(
                            tintStart.copy(alpha = if (live) 0.95f else 0.45f),
                            tintEnd.copy(alpha = if (live) 0.95f else 0.45f),
                        ),
                    ),
                    shape = shape,
                ),
        )
    }
}

/** De kaart zonder gidsinformatie, of rechts van de rij als de gids niet meer tot nu loopt. */
@Composable
private fun GuideEmptyCard(label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = VeyraPosterShape
    val start = guideTint(0f)
    val end = guideTint(1f)
    Row(
        modifier = Modifier
            .height(GuideRowHeight)
            .hoverable(interaction)
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    listOf(start.copy(alpha = 0.08f), end.copy(alpha = 0.08f)),
                ),
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .border(
                width = if (hovered) 3.dp else 1.2.dp,
                brush = if (hovered) VeyraFrame.active else Brush.horizontalGradient(
                    listOf(start.copy(alpha = 0.45f), end.copy(alpha = 0.45f)),
                ),
                shape = shape,
            )
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.AccessTime,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 15.sp,
            maxLines = 1,
        )
    }
}
