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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.Icon
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.artwork.ClearLogoStore
import com.veyra.windows.data.home.HomeUpcoming
import com.veyra.windows.data.home.SeasonMark
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.VeyraPosterShape
import com.veyra.windows.ui.PosterTintGlow
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.SeasonMarkBadge
import com.veyra.windows.ui.rememberPosterTint
import com.veyra.windows.ui.rememberRemoteBitmap

/**
 * De kaart van "Binnenkort" zoals Apple's `VeyraBentoUpcomingCardContent` (`Shared/Bento/VeyraBentoTiles.swift`)
 * op de Mac: een liggende kaart ([UpcomingCardWidth] breed, 16:9-beeld) met het seizoensteken
 * linksboven, de belknop rechtsboven (cyaan gevuld als de herinnering aanstaat), de
 * afleveringscode of "Film"/"Nieuw" linksonder op het beeld, en daaronder de titel met de datum in
 * cyaan. Het beeld heeft Apple's verloop (zwart 45% boven, 10% onder), de postertint-gloed, het
 * ijs→cyaan→rood kader in rust en een schaduw.
 */
@Composable
internal fun UpcomingBentoCard(
    card: HomeUpcoming,
    artUrl: String?,
    reminded: Boolean,
    onToggleReminder: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val reminder = card.reminder
    val tint = rememberPosterTint(artUrl)
    val episodeLine = reminder.episodeCode?.takeIf { it.isNotBlank() }
        ?: if (reminder.isMovie) "Film" else "Nieuw"
    val seasonMark = SeasonMark.resolved(
        explicit = reminder.seasonMark,
        episodeCode = reminder.episodeCode,
    )
    Column(
        modifier = modifier
            .width(UpcomingCardWidth)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(VeyraPosterShape)
                .background(VeyraFrame.fill),
        ) {
            if (artUrl != null) {
                RemoteImage(
                    url = artUrl,
                    contentDescription = reminder.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            // Apple's verloop: zwart 45% boven, naar transparant in het midden, zwart 10% onderaan.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.45f),
                            0.5f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.10f),
                        ),
                    ),
            )
            PosterTintGlow(tint = tint, modifier = Modifier.fillMaxSize())
            // Bovenste rij: seizoensteken links, belknop rechts (Apple's `VeyraSeasonMarkBadge` + bel).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                if (SeasonMark.title(seasonMark) != null) {
                    SeasonMarkBadge(mark = seasonMark, compact = true)
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.35f))
                        .clickable(onClick = onToggleReminder),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Notifications,
                        contentDescription = if (reminded) "Herinnering uit" else "Herinner me eraan",
                        tint = if (reminded) VeyraColors.cyan else Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
            // Afleveringscode of "Film"/"Nieuw" linksonder op het beeld.
            Text(
                text = episodeLine,
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp),
            )
            // Kader: ijs→cyaan→rood in rust, de actieve gradient onder de muis, 3 onder de muis.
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
        Spacer(Modifier.height(6.dp))
        // Apple's onderschrift: titel links en de datum in Veyra-cyaan rechts, hoog 26.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Apple's `VeyraTitleLogo` in `VeyraBentoUpcomingCardContent` (captionHeight 26): het
            // clearlogo van de titel als dat er is (uit de bron of `ClearLogoStore`), anders de
            // titel in kapitalen, 15 vet met 2,1 spatiëring.
            UpcomingTitleLogo(
                title = reminder.title,
                tmdbId = reminder.tmdbId,
                isMovie = reminder.isMovie,
                captionHeight = 26.dp,
                titleSize = 15.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = card.dateLabel,
                color = VeyraColors.cyan,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

private val UpcomingCardWidth = 380.dp


/**
 * De titel onder een Binnenkort-kaart zoals Apple's `VeyraTitleLogo` (`VeyraBentoStyle.swift`):
 * het clearlogo als de titel er een heeft en clearlogo's aan staan (hooguit vier keer de
 * bijschrifthoogte breed), anders de titel in kapitales, 15 vet met 2,1 spatiëring en
 * schaalbaar tot de helft zodat hij in het vak past.
 */
@Composable
private fun UpcomingTitleLogo(
    title: String,
    tmdbId: Long?,
    isMovie: Boolean,
    captionHeight: androidx.compose.ui.unit.Dp,
    titleSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
) {
    val kind = if (isMovie) MediaKind.Movie else MediaKind.Series
    val id = tmdbId?.toInt()?.takeIf { it > 0 } ?: 0
    val showsLogo = ArtworkOverrides.showsClearLogo && id > 0
    if (showsLogo) {
        LaunchedEffect(kind, id, title) { ClearLogoStore.load(kind, id, title) }
    }
    val logoUrl = if (showsLogo) ClearLogoStore.cached(kind, id) else null
    val bitmap = rememberRemoteBitmap(logoUrl)
    if (bitmap != null) {
        androidx.compose.foundation.Image(
            bitmap = bitmap,
            contentDescription = title,
            modifier = modifier.heightIn(max = captionHeight).widthIn(max = captionHeight * 4),
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
        )
    } else {
        Text(
            text = title.uppercase(),
            color = Color.White,
            fontSize = titleSize,
            fontWeight = FontWeight.Bold,
            letterSpacing = (titleSize.value * 0.14f).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    }
}
