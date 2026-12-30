package com.veyra.windows.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.sources.SourceBadge
import com.veyra.windows.theme.VeyraColors

/** De maten van één badge-pil (Apple: `sourceBadgeChip`, Google TV: `BadgeSizes`). */
data class SourceBadgeSizes(
    val text: TextUnit,
    val horizontal: Dp,
    val vertical: Dp,
    val border: Dp,
    val gap: Dp,
    val imageHeight: Dp,
) {
    companion object {
        fun forSourceRow(wide: Boolean): SourceBadgeSizes = if (wide) {
            SourceBadgeSizes(text = 15.sp, horizontal = 11.dp, vertical = 5.dp, border = 1.3.dp, gap = 9.dp, imageHeight = 22.dp)
        } else {
            SourceBadgeSizes(text = 12.sp, horizontal = 8.dp, vertical = 4.dp, border = 1.3.dp, gap = 6.dp, imageHeight = 17.dp)
        }

        val preview = SourceBadgeSizes(text = 12.sp, horizontal = 8.dp, vertical = 4.dp, border = 1.dp, gap = 6.dp, imageHeight = 18.dp)
    }
}

/**
 * Eén badge-pil in de kleuren van de badge zelf; zonder leesbare kleur cyaan, geen rand en witte tekst,
 * net als op Apple. Een badge met een afbeelding toont die afbeelding, stilstaand (zie [rememberRemoteBitmap]).
 */
@Composable
fun SourceBadgeChip(badge: SourceBadge, sizes: SourceBadgeSizes = SourceBadgeSizes.preview) {
    val fill = SourceBadge.argb(badge.tagColor)?.let { Color(it) } ?: VeyraColors.cyan.copy(alpha = 0.6f)
    val border = SourceBadge.argb(badge.borderColor)?.let { Color(it) } ?: Color.Transparent
    val text = SourceBadge.argb(badge.textColor)?.let { Color(it) } ?: Color.White
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(fill, shape)
            .border(sizes.border, border, shape)
            .padding(horizontal = sizes.horizontal, vertical = sizes.vertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        val url = badge.imageUrl
        if (url != null) {
            SourceBadgePicture(
                url = url,
                name = badge.name,
                height = sizes.imageHeight,
                color = text,
                fontSize = sizes.text,
                fontWeight = FontWeight.Bold,
            )
        } else {
            Text(
                text = badge.name,
                color = text,
                fontSize = sizes.text,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

/** Alle badges van een set naast elkaar in de instellingen; LazyRow laadt alleen wat zichtbaar is. */
@Composable
fun SourceBadgePreview(badges: List<SourceBadge>, modifier: Modifier = Modifier) {
    val sizes = SourceBadgeSizes.preview
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(sizes.gap),
    ) {
        items(badges) { badge -> SourceBadgeChip(badge, sizes) }
    }
}

@Composable
private fun SourceBadgePicture(
    url: String,
    name: String,
    height: Dp,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight,
) {
    // Een pakket mag de tekst doorzichtig maken als die al in het beeld staat. Valt het beeld weg (laden of netwerk),
    // dan moet de naam leesbaar blijven.
    val fallbackText = if (color.alpha > 0f) color else Color.White
    val bitmap = rememberRemoteBitmap(url)
    if (bitmap != null) {
        val ratio = (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)).coerceIn(0.2f, 12f)
        Image(
            bitmap = bitmap,
            contentDescription = name,
            modifier = Modifier
                .height(height)
                .aspectRatio(ratio, matchHeightConstraintsFirst = true),
            contentScale = ContentScale.Fit,
        )
    } else {
        Text(text = name, color = fallbackText, fontSize = fontSize, fontWeight = fontWeight, maxLines = 1)
    }
}
