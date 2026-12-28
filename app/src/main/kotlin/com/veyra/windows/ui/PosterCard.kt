package com.veyra.windows.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.VeyraPosterShape
import kotlin.math.roundToInt

internal fun formatRating(value: Double): String {
    val rounded = (value * 10).roundToInt()
    return "${rounded / 10}.${rounded % 10}"
}

internal fun catalogMeta(item: CatalogItem): String =
    listOfNotNull(item.year, item.rating?.let { "★ ${formatRating(it)}" }).joinToString(" · ")

/**
 * Posterkaart zoals Apple's `VeyraPosterCard`: 2:3-beeld in de eigen ongelijke postervorm
 * (`VeyraPosterShape`: twee diagonale hoeken sterk rond), een donker verloop onderin met de
 * genre/cijfer-pil op het beeld, en daaronder de titel links en het jaar rechts. In rust een
 * dun kader, onder de muis het ijs→cyaan→rood kader met een zachte gloed.
 */
@Composable
fun PosterCard(
    item: CatalogItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    genre: String? = null,
    watched: WatchedState = WatchedState.None,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = VeyraPosterShape
    val placeholder = remember(item.title) {
        val hue = item.title.fold(7) { acc, c -> (acc * 31 + c.code) % 360 } / 360f
        Color(java.awt.Color.HSBtoRGB(hue, 0.30f, 0.24f))
    }
    val enrichment = listOfNotNull(
        genre?.takeIf { it.isNotBlank() },
        item.rating?.takeIf { it > 0 }?.let { "★ ${formatRating(it)}" },
    ).joinToString(" · ")
    // Poster-DNA (Apple: `.veyraPosterTint(for:)`): de hoofdkleur van de poster zelf.
    val tint = rememberPosterTint(item.posterUrl())
    Column(
        modifier = modifier
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .shadow(
                    elevation = if (hovered) 14.dp else 0.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = tint?.copy(alpha = 0.55f) ?: VeyraColors.cyan.copy(alpha = 0.35f),
                    spotColor = tint?.copy(alpha = 0.55f) ?: VeyraColors.red.copy(alpha = 0.22f),
                )
                .clip(shape)
                .background(placeholder),
        ) {
            RemoteImage(
                url = item.posterUrl(),
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            // Kijkstand rechtsboven (Apple: `traktWatchedCheckmark`, marge 7): ✓ cyaan als bekeken.
            PosterWatchedMark(
                state = watched,
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.TopEnd)
                    .padding(7.dp),
            )
            // Zachte donkere voet onder de poster, zodat de pil op lichte beelden leesbaar blijft.
            Box(
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f)),
                        ),
                    ),
            )
            if (enrichment.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(androidx.compose.ui.Alignment.BottomCenter)
                        .padding(start = 6.dp, end = 6.dp, bottom = 6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .border(1.dp, VeyraFrame.resting, RoundedCornerShape(50))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = enrichment,
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // Kader als aparte laag over het beeld (Apple: `VeyraFocusedPosterStroke` met
            // `veyraPosterTint`): in rust een dunne rand in de kleur van het beeld (42%), onder de
            // muis de gradient tint→wit→tint; zonder tint het ijs→cyaan→rood-kader.
            val strokeBrush: Brush? = when {
                hovered && tint != null -> Brush.horizontalGradient(
                    listOf(tint, Color.White.copy(alpha = 0.85f), tint),
                )
                hovered -> VeyraFrame.active
                tint != null -> SolidColor(tint.copy(alpha = 0.42f))
                else -> null
            }
            if (strokeBrush != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(
                            width = if (hovered) 2.5.dp else 1.2.dp,
                            brush = strokeBrush,
                            shape = shape,
                        ),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = androidx.compose.ui.Alignment.Top,
        ) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp,
                modifier = Modifier.weight(1f),
            )
            item.year?.takeIf { it.isNotBlank() }?.let { year ->
                Spacer(Modifier.width(6.dp))
                Text(
                    text = year,
                    color = VeyraColors.cyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}
