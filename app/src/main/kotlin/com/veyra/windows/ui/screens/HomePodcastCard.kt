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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.VeyraPosterShape
import com.veyra.windows.ui.PosterTintGlow
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.rememberPosterTint

/** Apple's `VeyraPodcastsHomeRow.side` op de Mac: 150 punten vierkant beeld. */
private val PodcastCardSide = 150.dp

/**
 * De podcastkaart van "Verder luisteren" en "Nieuwe afleveringen", zoals Apple's
 * `VeyraPodcastsHomeRow.card` (`Shared/Podcasts/VeyraPodcastsHomeRow.swift`) op de Mac: een
 * vierkant artwork van 150 in de postervorm, met linksboven (alleen bij video) het "Video"-label,
 * daaronder een dunne cyaan voortgangsbalk (alleen als je begonnen bent), de afleveringstitel
 * (14 semibold, twee regels) en de podcastnaam (12, secundair, één regel), alles in de tint van
 * het artwork.
 */
@Composable
internal fun PodcastHomeCard(
    episodeTitle: String,
    podcastTitle: String,
    artworkUrl: String?,
    progress: Float,
    isVideo: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val tint = rememberPosterTint(artworkUrl)
    val fraction = progress.coerceIn(0f, 1f)
    Column(
        modifier = modifier
            .width(PodcastCardSide)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(PodcastCardSide)
                .clip(VeyraPosterShape)
                .background(VeyraColors.surface),
        ) {
            if (artworkUrl != null) {
                RemoteImage(
                    url = artworkUrl,
                    contentDescription = episodeTitle,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = VeyraColors.cyan.copy(alpha = 0.7f),
                        modifier = Modifier.size(PodcastCardSide * 0.35f),
                    )
                }
            }
            PosterTintGlow(tint = tint, modifier = Modifier.fillMaxSize())
            if (isVideo) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(VeyraColors.surface.copy(alpha = 0.94f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = VeyraColors.cyan,
                        modifier = Modifier.size(11.dp),
                    )
                    Text(
                        text = "Video",
                        color = VeyraColors.cyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = if (hovered) 3.dp else 1.5.dp,
                        brush = if (hovered) {
                            tint?.let { androidx.compose.ui.graphics.SolidColor(it) } ?: VeyraFrame.active
                        } else {
                            VeyraFrame.resting
                        },
                        shape = VeyraPosterShape,
                    ),
            )
        }
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(VeyraColors.cyan),
                )
            }
        }
        Text(
            text = episodeTitle,
            color = Color.White,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = podcastTitle,
            color = VeyraColors.secondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Het kaartmenu van Apple's `VeyraPodcastsHomeRow.card` (`VeyraPodcastsHomeRow.swift`):
 * "Markeer als beluisterd" (altijd) en "Voortgang wissen" (alleen als je begonnen bent).
 */
@Composable
internal fun PodcastCardMenu(
    podcasts: com.veyra.windows.data.podcast.PodcastStore?,
    podcast: com.veyra.windows.data.podcast.Podcast,
    progress: com.veyra.windows.data.podcast.PodcastProgress,
    content: @Composable () -> Unit,
) {
    val store = podcasts
    if (store == null) {
        content()
        return
    }
    androidx.compose.foundation.ContextMenuArea(
        items = {
            buildList {
                add(
                    androidx.compose.foundation.ContextMenuItem("Markeer als beluisterd") {
                        store.setCompleted(true, progress.episode, progress.feedId)
                    },
                )
                if (progress.position > 0) {
                    add(
                        androidx.compose.foundation.ContextMenuItem("Voortgang wissen") {
                            store.resetProgress(progress.episode, progress.feedId)
                        },
                    )
                }
            }
        },
        enabled = true,
    ) {
        content()
    }
}
