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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.home.HomeLogic
import com.veyra.windows.data.settings.GeneralDisplaySettings
import com.veyra.windows.data.home.SeasonMark
import com.veyra.windows.data.playback.WatchProgressEntry
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.VeyraPosterShape
import com.veyra.windows.ui.PosterTintGlow
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.SeasonMarkBadge
import com.veyra.windows.ui.StartedMark
import com.veyra.windows.ui.VeyraHairline
import com.veyra.windows.ui.rememberPosterTint
import com.veyra.windows.ui.rememberRemoteBitmap

/**
 * De uitgelichte eerste kaart van "Verder kijken" zoals Apple's `VeyraBentoContinueHeroContent`
 * (`Shared/Bento/VeyraBentoTiles.swift`): anderhalf keer de breedte van de gewone kaart
 * ([ContinueHeroWidth]), met het beeld van rand tot rand, Apple's verloop (zwart 40% boven, 92%
 * onder), de postertint-gloed, linksboven het seizoensteken, linksonder het clearlogo (of de titel)
 * met daaronder de afleveringsregel en de resterende afleveringen in cyaan, rechtsonder de ronde
 * afspeelknop en onderaan de ijsblauwe kijkbalk. Er is geen tekstbalk onder het beeld.
 */
@Composable
internal fun ContinueHeroCard(
    entry: WatchProgressEntry,
    seasonMark: String?,
    title: String,
    subtitle: String?,
    episodesLeft: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Apple's `continueProgress`: afleveringsvoortgang bij een serie, anders de positie in de aflevering. */
    progress: Float? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val tint = rememberPosterTint(entry.backdropUrl)
    val showsLogo = ArtworkOverrides.showsClearLogo && entry.logoUrl != null
    val logoBitmap = rememberRemoteBitmap(if (showsLogo) entry.logoUrl else null)
    val fraction = (progress ?: entry.fraction).coerceIn(0f, 1f)
    val showEpisodesLeft = (episodesLeft ?: 0) > 0 && !GeneralDisplaySettings.hideEpisodesRemaining
    Box(
        modifier = modifier
            .width(ContinueHeroWidth)
            .height(ContinueCardHeight)
            .hoverable(interaction)
            .clip(VeyraPosterShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        if (entry.backdropUrl != null) {
            RemoteImage(
                url = entry.backdropUrl,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.40f),
                        0.5f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.92f),
                    ),
                ),
        )
        PosterTintGlow(tint = tint, modifier = Modifier.fillMaxSize())
        if (SeasonMark.title(seasonMark) != null) {
            SeasonMarkBadge(
                mark = seasonMark,
                compact = true,
                modifier = Modifier.align(Alignment.TopStart).padding(14.dp),
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 14.dp, end = 44.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (logoBitmap != null) {
                androidx.compose.foundation.Image(
                    bitmap = logoBitmap,
                    contentDescription = title,
                    modifier = Modifier.widthIn(max = 170.dp).heightIn(max = 32.dp),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart,
                )
            } else {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showEpisodesLeft && episodesLeft != null) {
                Text(
                    text = "$episodesLeft te gaan",
                    color = VeyraColors.cyan.copy(alpha = 0.9f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 14.dp)
                .size(34.dp)
                .clip(CircleShape)
                .background(VeyraColors.surface.copy(alpha = 0.92f))
                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = "Verder kijken",
                tint = Color.White,
                modifier = Modifier.size(17.dp),
            )
        }
        if (fraction > 0f) {
            VeyraHairline(progress = fraction, modifier = Modifier.align(Alignment.BottomStart))
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(
                    width = if (hovered) 3.dp else 1.5.dp,
                    brush = if (hovered) VeyraFrame.active else VeyraFrame.resting,
                    shape = VeyraPosterShape,
                ),
        )
    }
}

/** Apple's `VeyraHomeCardMetrics`: 380 breed met het beeld 16:9 (213,75 hoog), daaronder 6 en een bijschriftregel van 26. */
internal val ContinueMiniCardWidth = 380.dp
internal val ContinueCardHeight = 246.dp

/** De uitgelichte kaart is 1,5× zo breed als de gewone kaart en houdt dezelfde hoogte (Apple: `cardLayout.width * 1.5`, `cardLayout.height`). */
private val ContinueHeroWidth = ContinueMiniCardWidth * 1.5f

/**
 * De gewone kaart van "Verder kijken" zoals Apple's `VeyraBentoContinueMiniContent`
 * (`Shared/Bento/VeyraBentoTiles.swift`), op de Mac-maat: 380 breed, 16:9-beeld met Apple's verloop
 * (zwart 45% boven, 10% onder), postertint-gloed, linksboven het seizoensteken, rechtsboven de amberen
 * "X te gaan"-pil, onderaan de ijsblauwe kijkbalk, en daaronder op één regel het clearlogo (of de titel)
 * links en de cyaan meta rechts. De kaart is even hoog als de uitgelichte kaart ernaast.
 */
@Composable
internal fun ContinueMiniCard(
    entry: WatchProgressEntry,
    seasonMark: String?,
    title: String,
    episodesLeft: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Apple's `continueProgress`: afleveringsvoortgang bij een serie, anders de positie in de aflevering. */
    progress: Float? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val artUrl = entry.backdropUrl ?: entry.posterUrl
    val tint = rememberPosterTint(artUrl)
    val showsLogo = ArtworkOverrides.showsClearLogo && !entry.logoUrl.isNullOrBlank()
    val logoUrl = if (showsLogo) entry.logoUrl else null
    val left = episodesLeft?.takeIf { it > 0 }
    val fraction = (progress ?: entry.fraction).coerceIn(0f, 1f)
    Column(
        modifier = modifier
            .width(ContinueMiniCardWidth)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .shadow(
                    elevation = if (hovered) 16.dp else 0.dp,
                    shape = VeyraPosterShape,
                    clip = false,
                    ambientColor = tint?.copy(alpha = 0.55f) ?: VeyraColors.cyan.copy(alpha = 0.32f),
                    spotColor = tint?.copy(alpha = 0.55f) ?: VeyraColors.red.copy(alpha = 0.20f),
                )
                .clip(VeyraPosterShape)
                .background(VeyraFrame.fill),
        ) {
            if (artUrl != null) {
                RemoteImage(
                    url = artUrl,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.45f),
                            0.22f to Color.Transparent,
                            0.78f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.10f),
                        ),
                    ),
            )
            PosterTintGlow(tint = tint, modifier = Modifier.align(Alignment.BottomCenter))
            if (SeasonMark.title(seasonMark) != null) {
                SeasonMarkBadge(
                    mark = seasonMark,
                    compact = true,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                )
            }
            if (left != null) {
                if (GeneralDisplaySettings.hideEpisodesRemaining) {
                    StartedMark(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
                } else {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(VeyraColors.surface)
                            .border(1.dp, VeyraColors.amber.copy(alpha = 0.9f), CircleShape)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Contrast,
                            contentDescription = null,
                            tint = VeyraColors.amber,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "$left te gaan",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (fraction > 0f) {
                VeyraHairline(
                    progress = fraction,
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = if (hovered) 3.dp else 1.5.dp,
                        brush = if (hovered) {
                            tint?.let { Brush.horizontalGradient(listOf(it, Color.White.copy(alpha = 0.85f), it)) }
                                ?: VeyraFrame.active
                        } else {
                            VeyraFrame.resting
                        },
                        shape = VeyraPosterShape,
                    ),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().height(26.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (logoUrl != null) {
                RemoteImage(
                    url = logoUrl,
                    contentDescription = title,
                    modifier = Modifier.height(26.dp).widthIn(max = 180.dp),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                )
            } else {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = continueMiniMeta(entry),
                color = VeyraColors.cyan,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Apple's compacte `captionMetaText`: één kernfeit; "X te gaan" staat al in de pil rechtsboven. */
private fun continueMiniMeta(entry: WatchProgressEntry): String {
    val left = entry.episodesLeft?.takeIf { it > 0 }
    val code = entry.episodeCode
    if (entry.isEpisode && left != null && !code.isNullOrBlank()) return code
    return continueMetaText(entry)
}

@Suppress("unused")
private fun continueHeroSubtitle(entry: WatchProgressEntry): String = HomeLogic.continueSubtitle(entry)
