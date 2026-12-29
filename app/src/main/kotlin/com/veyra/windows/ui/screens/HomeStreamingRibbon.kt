package com.veyra.windows.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.StreamingProvider
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.RemoteImage

/**
 * De streamingdienstenrij zoals Apple's `VeyraHomeStreamingRibbon` (Shared/Bento/VeyraHomeLiveStreaming.swift):
 * links de knoppen van Veyra ("Podcasts", "Veyra Now", "Verras me", "Vraag Veyra"), een dunne scheidslijn en
 * daarna de streaminglogo's. Zolang alles samen smaller is dan het scherm staat de rij gecentreerd; passen de
 * logo's niet, dan scrollt hij vanaf links. Zonder streamingdiensten blijven de Veyra-knoppen staan (Apple:
 * "Ook zonder streamingdiensten blijft de weg naar Veyra Now bestaan").
 */
@Composable
fun HomeStreamingRibbon(
    providers: List<StreamingProvider>,
    streamingLogosWhite: Boolean,
    onOpenNow: () -> Unit,
    onOpenPodcasts: () -> Unit,
    onOpenSurprise: () -> Unit,
    onOpenAsk: () -> Unit,
    onOpenStreaming: (StreamingProvider) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth().semantics { contentDescription = "Streamingdiensten" },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        // Reguliere maat (Mac): tegel 140x56, tussenruimte 12, rijhoogte 72.
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "podcasts") {
            RibbonChip(
                icon = Icons.Filled.Headphones,
                label = null,
                description = "Podcasts",
                onClick = onOpenPodcasts,
            )
        }
        item(key = "now") {
            RibbonChip(
                icon = Icons.Filled.Explore,
                label = "Veyra Now",
                onClick = onOpenNow,
            )
        }
        item(key = "surprise") {
            SurpriseChip(onClick = onOpenSurprise)
        }
        item(key = "ask") {
            RibbonChip(
                icon = Icons.Filled.Chat,
                label = "Vraag Veyra",
                onClick = onOpenAsk,
            )
        }
        if (providers.isNotEmpty()) {
            // Dunne scheidslijn tussen de knoppen van Veyra en de streamingdiensten (Apple: 2 punten breed,
            // 60% van de tegelhoogte, wit 28%).
            item(key = "divider") {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(RibbonTileHeight * 0.6f)
                        .background(Color.White.copy(alpha = 0.28f), RoundedCornerShape(1.dp)),
                )
            }
        }
        itemsIndexed(
            items = providers,
            key = { index, provider -> "stream:${provider.id}:$index" },
        ) { _, provider ->
            StreamingLogoTile(
                provider = provider,
                white = streamingLogosWhite,
                onClick = { onOpenStreaming(provider) },
            )
        }
    }
}

private val RibbonTileHeight = 56.dp
private val RibbonTileWidth = 140.dp
private val RibbonTileShape = RoundedCornerShape(14.dp)

/** Tekst-chip met icoon in het Veyra-kader (Apple: `ProviderChipLabel`, 14 punts vet). */
@Composable
private fun RibbonChip(
    icon: ImageVector,
    label: String?,
    onClick: () -> Unit,
    description: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier = Modifier
            .height(RibbonTileHeight)
            .hoverable(interaction)
            .clip(RibbonTileShape)
            .background(VeyraFrame.fill)
            .then(if (hovered) Modifier.border(BorderStroke(2.dp, VeyraColors.cyan), RibbonTileShape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp)
            .semantics { if (description != null) contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (hovered) VeyraColors.cyan else Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(18.dp),
        )
        if (!label.isNullOrEmpty()) {
            Text(
                text = label,
                color = if (hovered) VeyraColors.cyan else Color.White.copy(alpha = 0.85f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

/**
 * "Verras me": eigen capsule met cyaan-rood verloop en een dobbelsteen (Apple: `VeyraSurpriseChipLabel`),
 * zodat hij niet tussen de gewone chips van de diensten verdwijnt.
 */
@Composable
private fun SurpriseChip(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val border = Brush.horizontalGradient(listOf(VeyraColors.cyan, VeyraColors.ice, VeyraColors.red, VeyraColors.cyan))
    Row(
        modifier = Modifier
            .height(RibbonTileHeight)
            .hoverable(interaction)
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        VeyraColors.cyan.copy(alpha = if (hovered) 0.55f else 0.32f),
                        VeyraColors.red.copy(alpha = if (hovered) 0.45f else 0.26f),
                    ),
                ),
            )
            .border(BorderStroke(2.dp, border), RoundedCornerShape(28.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp)
            .semantics { contentDescription = "Verras me" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Casino,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = "Verras me",
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/** Een streaminglogo als liggende tegel (Apple: `VeyraLogoShelfTile(... ribbon: true)`), 140x56. */
@Composable
private fun StreamingLogoTile(
    provider: StreamingProvider,
    white: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = Modifier
            .width(RibbonTileWidth)
            .height(RibbonTileHeight)
            .hoverable(interaction)
            .clip(RibbonTileShape)
            .background(VeyraFrame.fill)
            .then(if (hovered) Modifier.border(BorderStroke(2.dp, VeyraColors.cyan), RibbonTileShape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = provider.name },
        contentAlignment = Alignment.Center,
    ) {
        val logo = provider.artUrl
        if (logo != null) {
            RemoteImage(
                url = logo,
                contentDescription = provider.name,
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
                contentScale = ContentScale.Fit,
                white = white,
            )
        } else {
            Text(
                text = provider.name,
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}
