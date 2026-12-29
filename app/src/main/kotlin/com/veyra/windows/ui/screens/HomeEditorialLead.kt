package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.rememberBackdropUrl
import com.veyra.windows.ui.rememberPosterUrl

/**
 * De maten van Apple's openingsblok op Home (`VeyraEditorialLead`, gedeeld in
 * `Shared/Bento/VeyraEditorialLead.swift`): één grote 16:9-tegel links en twee kleine 16:9-tegels
 * rechts, samen precies even hoog en even breed als de beschikbare ruimte.
 *
 * De vorm is bewust hetzelfde bij twee of drie titels: bij twee vult de ene kleine tegel de volle
 * hoogte van de grote, bij drie stapelen de twee kleine tegels met dezelfde tussenruimte als naast
 * de grote. Zo blijft de rechterkant altijd dicht, ook als er maar twee titels zijn.
 */
internal object HomeEditorialLeadLayout {
    const val GAP_DP = 16f
    private const val RATIO = 9f / 16f

    data class Metrics(
        val largeWidth: Float,
        val smallWidth: Float,
        val largeHeight: Float,
        val smallHeight: Float,
    )

    fun metrics(availableWidth: Float, itemCount: Int, gap: Float = GAP_DP): Metrics {
        val usable = availableWidth.coerceAtLeast(1f)
        if (itemCount < 3) {
            val largeWidth = maxOf(120f, (usable - gap) * 0.66f)
            val smallWidth = maxOf(72f, usable - gap - largeWidth)
            val largeHeight = largeWidth * RATIO
            return Metrics(
                largeWidth = largeWidth,
                smallWidth = smallWidth,
                largeHeight = largeHeight,
                smallHeight = largeHeight,
            )
        }
        val smallWidth = maxOf(72f, ((usable - gap) * RATIO - gap) / (3f * RATIO))
        val largeWidth = maxOf(120f, usable - gap - smallWidth)
        val smallHeight = smallWidth * RATIO
        val largeHeight = smallHeight * 2f + gap
        return Metrics(
            largeWidth = largeWidth,
            smallWidth = smallWidth,
            largeHeight = largeHeight,
            smallHeight = smallHeight,
        )
    }

    /**
     * Apple's `UnevenRoundedRectangle`: linksboven en rechtsonder groot, rechtsboven en linksonder
     * klein. Geeft (groot, klein) in punten voor een tegel van [height] punten hoog.
     */
    fun cornerRadii(height: Float): Pair<Float, Float> {
        val large = minOf(18f, height.coerceAtLeast(0f) * 0.14f)
        val small = minOf(6f, large * 0.35f)
        return large to small
    }
}

/**
 * Het openingsblok van Home (Apple: `VeyraEditorialLead`): de eerste drie titels van Trending, of
 * anders Voor jou. De grote tegel draagt de titel in kapitalen onderin, met een doorzichtige
 * verloop eronder; de kleine tegels tonen alleen beeld.
 */
@Composable
internal fun HomeEditorialLead(
    items: List<CatalogItem>,
    onOpenItem: (CatalogItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val visible = items.take(3)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val metrics = HomeEditorialLeadLayout.metrics(maxWidth.value, visible.size)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(metrics.largeHeight.dp),
            horizontalArrangement = Arrangement.spacedBy(HomeEditorialLeadLayout.GAP_DP.dp),
        ) {
            HomeEditorialLeadTile(
                item = visible[0],
                width = metrics.largeWidth.dp,
                height = metrics.largeHeight.dp,
                showsTitle = true,
                onOpen = { onOpenItem(visible[0]) },
            )
            if (visible.size > 1) {
                Column(
                    modifier = Modifier
                        .width(metrics.smallWidth.dp)
                        .height(metrics.largeHeight.dp),
                    verticalArrangement = Arrangement.spacedBy(HomeEditorialLeadLayout.GAP_DP.dp),
                ) {
                    for (item in visible.drop(1)) {
                        HomeEditorialLeadTile(
                            item = item,
                            width = metrics.smallWidth.dp,
                            height = if (visible.size < 3) metrics.largeHeight.dp else metrics.smallHeight.dp,
                            showsTitle = false,
                            onOpen = { onOpenItem(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeEditorialLeadTile(
    item: CatalogItem,
    width: Dp,
    height: Dp,
    showsTitle: Boolean,
    onOpen: () -> Unit,
) {
    val (large, small) = HomeEditorialLeadLayout.cornerRadii(height.value)
    val shape = RoundedCornerShape(
        topStart = large.dp,
        topEnd = small.dp,
        bottomEnd = large.dp,
        bottomStart = small.dp,
    )
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val url = rememberBackdropUrl(item, 1280) ?: rememberPosterUrl(item, 500)
    Box(
        modifier = Modifier
            .size(width, height)
            .clip(shape)
            .background(VeyraColors.surface)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .then(if (hovered) Modifier.border(2.dp, VeyraFrame.active, shape) else Modifier),
    ) {
        RemoteImage(
            url = url,
            contentDescription = item.title,
            modifier = Modifier.fillMaxSize(),
        )
        if (showsTitle) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to Color.Transparent,
                                0.5f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.72f),
                            ),
                        ),
                    ),
            )
            Text(
                text = item.title.uppercase(),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                textAlign = TextAlign.Start,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp),
            )
        }
    }
}
