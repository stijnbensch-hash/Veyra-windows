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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.PosterTintGlow
import com.veyra.windows.ui.RemainingBadge
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.WatchedCheckMark
import com.veyra.windows.ui.rememberPosterTint

/** Apple's `VeyraCollectionCard`: 230×140-beeld met hoek 16, naam en telling eronder (Mac, `regular`). */
private val CollectionCardWidth = 230.dp
private val CollectionCardArtHeight = 140.dp
private val CollectionCardShape = RoundedCornerShape(16.dp)

/**
 * De collectiekaart van "Jouw collecties", zoals Apple's `VeyraCollectionCard`
 * (`Shared/Collections/VeyraCollectionCard.swift`) op de Mac: 230×140-beeld (hoek 16) op een
 * effen ondergrond, het beeld erin, de postertint-gloed en een dun kader `VeyraFrame.quiet`;
 * linksboven het bekeken-symbool (✓ cyaan als alles bekeken is, amber met het aantal open titels
 * als je ermee bezig bent). Onder het beeld één regel: de naam (19 bold) links en de telling
 * (15 medium, cyaan) rechts. Onder de muis een kader van 3 in de tint van het beeld.
 */
@Composable
internal fun CollectionPosterCard(
    name: String,
    subtitle: String?,
    artUrl: String?,
    watchedCount: Int,
    itemCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val tint = rememberPosterTint(artUrl)
    Column(
        modifier = modifier
            .width(CollectionCardWidth)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .width(CollectionCardWidth)
                .height(CollectionCardArtHeight)
                .shadow(
                    elevation = if (hovered) 16.dp else 0.dp,
                    shape = CollectionCardShape,
                    clip = false,
                    ambientColor = (tint ?: VeyraColors.cyan).copy(alpha = 0.40f),
                    spotColor = (tint ?: VeyraColors.cyan).copy(alpha = 0.40f),
                )
                .clip(CollectionCardShape)
                .background(VeyraColors.surface),
        ) {
            if (artUrl != null) {
                RemoteImage(
                    url = artUrl,
                    contentDescription = name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                PosterTintGlow(tint = tint, modifier = Modifier.fillMaxSize())
            }
            if (itemCount > 0) {
                if (watchedCount >= itemCount) {
                    WatchedCheckMark(
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                    )
                } else if (watchedCount > 0) {
                    RemainingBadge(
                        remaining = itemCount - watchedCount,
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = if (hovered) 3.dp else 1.dp,
                        brush = if (hovered) {
                            tint?.let { androidx.compose.ui.graphics.SolidColor(it) } ?: VeyraFrame.active
                        } else {
                            VeyraFrame.quiet
                        },
                        shape = CollectionCardShape,
                    ),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.width(CollectionCardWidth),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = name,
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.weight(1f))
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = VeyraColors.cyan,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}
