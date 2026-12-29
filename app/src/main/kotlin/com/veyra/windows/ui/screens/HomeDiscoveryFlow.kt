package com.veyra.windows.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.home.HomeLogic
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.PosterTintGlow
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.rememberPosterTint
import androidx.compose.ui.draw.shadow

/**
 * De rij "Trending" zoals Apple's `VeyraDiscoveryFlow` (Shared/Bento/VeyraDiscoveryFlow.swift):
 * horizontale rij 16:9-kaarten waarvan er steeds een groot is (480x268) en de buren klein (128x268).
 * De eerste kaart is groot; een klik op een kleine kaart haalt hem naar voren en pas een klik op de
 * grote kaart opent de titel, zodat schuiven en openen nooit samenvallen. De grote kaart toont het
 * clearlogo (of de titel als er geen logo is) met een regel jaar, soort en genre; de kleine kaart
 * toont alleen een klein logo of de titel.
 */
@Composable
fun HomeDiscoveryFlow(
    items: List<CatalogItem>,
    logos: Map<String, String>,
    onOpenItem: (CatalogItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    var selectedKey by remember(items) { mutableStateOf<String?>(null) }
    val bigKey = selectedKey?.takeIf { key -> items.any { it.key == key } } ?: items.first().key
    val listState = rememberLazyListState()
    // Apple: bij een nieuwe grote kaart schuift de rij hem naar de linkerkant (0,35 s ease-out),
    // zodat de gekozen kaart altijd vanaf zijn begin te zien is. De eerste kaart hoeft niet te schuiven.
    var previousBigKey by remember(items) { mutableStateOf(bigKey) }
    LaunchedEffect(bigKey) {
        if (bigKey != previousBigKey) {
            val index = items.indexOfFirst { it.key == bigKey }
            if (index > 0) listState.animateScrollToItem(index)
            previousBigKey = bigKey
        }
    }
    LazyRow(
        modifier = modifier,
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(items = items, key = { it.key }) { item ->
            val big = item.key == bigKey
            val width: Dp by animateDpAsState(
                targetValue = if (big) BigCardWidth else SmallCardWidth,
                animationSpec = tween(300),
                label = "discovery-card",
            )
            DiscoveryCard(
                item = item,
                big = big,
                width = width,
                logo = logos[item.key],
                onClick = {
                    if (big || items.size < 2) onOpenItem(item) else selectedKey = item.key
                },
            )
        }
    }
}

private val BigCardWidth = 480.dp
private val SmallCardWidth = 128.dp
private val DiscoveryCardHeight = 268.dp
private val DiscoveryCardShape = RoundedCornerShape(18.dp)

@Composable
private fun DiscoveryCard(
    item: CatalogItem,
    big: Boolean,
    width: Dp,
    logo: String?,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val tinted = big || hovered
    val backdrop = item.backdropUrl(1280)
    // Apple's `.veyraPosterTint(for: item.backdropURL)` + `VeyraPosterTintGlow`: de gloed in de
    // hoofdkleur van het beeld, op de grote tegel en op de kleine buurtegels.
    val tint = rememberPosterTint(backdrop)
    Box(
        modifier = Modifier
            .width(width)
            .height(DiscoveryCardHeight)
            .hoverable(interaction)
            // Apple's `veyraFocusShadow(big, color: .black.opacity(0.35), radius: 16, y: 8)`.
            .shadow(
                elevation = if (big) 16.dp else 0.dp,
                shape = DiscoveryCardShape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.35f),
                spotColor = Color.Black.copy(alpha = 0.35f),
            )
            .clip(DiscoveryCardShape)
            .background(VeyraColors.surface)
            .then(
                when {
                    tinted -> Modifier.border(2.dp, VeyraFrame.active, DiscoveryCardShape)
                    // Rustend kader op de kleine tegels (Apple: `VeyraFrame.none` op kleine tegels,
                    // maar wel een rand van 1,5 om ze van de achtergrond te scheiden bij hover).
                    else -> Modifier
                },
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        if (backdrop != null) {
            RemoteImage(
                url = backdrop,
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        if (big) {
            // Donker verloop onderin zoals Apple: zwart 85% onderaan naar doorzichtig halverwege,
            // zodat het logo en de metadataregel leesbaar blijven op elk beeld.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.45f to Color.Black.copy(alpha = 0.20f),
                            1f to Color.Black.copy(alpha = 0.85f),
                        ),
                    ),
            )
            PosterTintGlow(tint = tint, modifier = Modifier.matchParentSize())
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (logo != null) {
                    RemoteImage(
                        url = logo,
                        contentDescription = null,
                        modifier = Modifier.widthIn(max = 240.dp).heightIn(max = 64.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = discoveryMeta(item),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        } else {
            // Kleine buurtegel: gedimd met alleen een klein clearlogo (of de titel) onderaan.
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.5f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.75f),
                        ),
                    ),
            )
            PosterTintGlow(tint = tint, modifier = Modifier.matchParentSize())
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp),
            ) {
                if (logo != null) {
                    RemoteImage(
                        url = logo,
                        contentDescription = item.title,
                        modifier = Modifier.widthIn(max = 108.dp).heightIn(max = 36.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** "2024 * Film * Drama", zoals Apple's `metaLine` in VeyraDiscoveryFlow. */
private fun discoveryMeta(item: CatalogItem): String {
    val parts = buildList {
        item.year?.takeIf { it.isNotBlank() }?.let { add(it) }
        add(if (item.kind == MediaKind.Movie) "Film" else "Serie")
        HomeLogic.genreLabel(item.kind, item.genreIds).takeIf { it.isNotBlank() }?.let { add(it) }
    }
    return parts.joinToString(" \u00B7 ")
}
