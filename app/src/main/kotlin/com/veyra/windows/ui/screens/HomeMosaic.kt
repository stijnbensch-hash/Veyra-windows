package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.veyra.windows.ui.PosterTintGlow
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.rememberPosterTint

/**
 * De rij "Voor jou" zoals Apple's `VeyraMosaicSection` (`Shared/Bento/VeyraMosaicSection.swift`):
 * collages van vier tegels naast elkaar in een horizontale rij. In elke collage staat links een
 * grote tegel (196×268) die het clearlogo draagt (of de titel als terugval), rechts daarvan twee
 * kleine tegels naast elkaar (156×129) en daaronder een brede tegel over twee kolommen; de kleine
 * tegels dragen alleen een kleiner clearlogo. De kaarten hebben een donker verloop onderin
 * (zwart 82% op de grote, 70% op de kleine), de postertint-gloed, hoeken 14 en tussenruimte 10.
 * De kop erboven (titel + lijn) komt van `HomeSection`, met dezelfde 16 punten eronder als Apple's
 * `VeyraHomeTitleMetrics.gap`.
 */
@Composable
fun HomeMosaicSection(
    items: List<CatalogItem>,
    logos: Map<String, String>,
    onOpenItem: (CatalogItem) -> Unit,
    modifier: Modifier = Modifier,
    tileMenu: (@Composable (CatalogItem, @Composable () -> Unit) -> Unit)? = null,
) {
    if (items.isEmpty()) return
    val groups = items.chunked(4)
    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(MosaicGroupGap),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        itemsIndexed(
            items = groups,
            key = { index, group -> "mosaic:$index:${group.firstOrNull()?.key.orEmpty()}" },
        ) { _, group ->
            MosaicGroup(group, logos, onOpenItem, tileMenu)
        }
    }
}

@Composable
private fun MosaicGroup(
    group: List<CatalogItem>,
    logos: Map<String, String>,
    onOpenItem: (CatalogItem) -> Unit,
    tileMenu: (@Composable (CatalogItem, @Composable () -> Unit) -> Unit)?,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(MosaicTileGap), verticalAlignment = Alignment.Top) {
        MosaicTile(
            item = group[0],
            width = MosaicLargeWidth,
            height = MosaicLargeHeight,
            big = true,
            logo = logos[group[0].key],
            onOpenItem = onOpenItem,
            tileMenu = tileMenu,
        )
        if (group.size > 1) {
            Column(verticalArrangement = Arrangement.spacedBy(MosaicTileGap)) {
                if (group.size > 2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(MosaicTileGap)) {
                        MosaicTile(
                            item = group[1],
                            width = MosaicSmallWidth,
                            height = MosaicSmallHeight,
                            big = false,
                            logo = logos[group[1].key],
                            onOpenItem = onOpenItem,
                            tileMenu = tileMenu,
                        )
                        MosaicTile(
                            item = group[2],
                            width = MosaicSmallWidth,
                            height = MosaicSmallHeight,
                            big = false,
                            logo = logos[group[2].key],
                            onOpenItem = onOpenItem,
                            tileMenu = tileMenu,
                        )
                    }
                } else {
                    MosaicTile(
                        item = group[1],
                        width = MosaicSmallWidth,
                        height = MosaicSmallHeight,
                        big = false,
                        logo = logos[group[1].key],
                        onOpenItem = onOpenItem,
                        tileMenu = tileMenu,
                    )
                }
                if (group.size > 3) {
                    MosaicTile(
                        item = group[3],
                        width = MosaicSmallWidth * 2 + MosaicTileGap,
                        height = MosaicSmallHeight,
                        big = false,
                        logo = logos[group[3].key],
                        onOpenItem = onOpenItem,
                        tileMenu = tileMenu,
                    )
                }
            }
        }
    }
}

@Composable
private fun MosaicTile(
    item: CatalogItem,
    width: Dp,
    height: Dp,
    big: Boolean,
    logo: String?,
    onOpenItem: (CatalogItem) -> Unit,
    tileMenu: (@Composable (CatalogItem, @Composable () -> Unit) -> Unit)?,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val art = item.backdropUrl(780)?.takeIf { it.isNotBlank() } ?: item.posterUrl()
    val tint = rememberPosterTint(art)
    val content: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .hoverable(interaction)
                .clip(MosaicShape)
                .clickable(interactionSource = interaction, indication = null) { onOpenItem(item) },
        ) {
            RemoteImage(
                url = art,
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            // Apple's verloop: zwart 82% onderaan (grote kaart) of 70% (kleine kaart) naar
            // doorzichtig halverwege.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.5f to Color.Transparent,
                            1f to Color.Black.copy(alpha = if (big) 0.82f else 0.70f),
                        ),
                    ),
            )
            PosterTintGlow(tint = tint, modifier = Modifier.matchParentSize())
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(if (big) 10.dp else 8.dp),
            ) {
                if (logo != null) {
                    RemoteImage(
                        url = logo,
                        contentDescription = item.title,
                        modifier = Modifier
                            .widthIn(max = if (big) 156.dp else 124.dp)
                            .heightIn(max = if (big) 50.dp else 34.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = if (big) 16.sp else 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // Hoverglans zoals de andere Home-kaarten (Apple's focus-ring op tvOS).
            if (hovered) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = 0.06f)),
                )
            }
        }
    }
    if (tileMenu != null) tileMenu(item) { content() } else content()
}

private val MosaicShape = RoundedCornerShape(14.dp)
private val MosaicGroupGap = 24.dp
private val MosaicTileGap = 10.dp
private val MosaicLargeWidth = 196.dp
private val MosaicLargeHeight = 268.dp
private val MosaicSmallWidth = 156.dp
private val MosaicSmallHeight = 129.dp
