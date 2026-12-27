package com.veyra.windows.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame

/**
 * Een kleine glazen keuzechip, zoals de filter- en sorteerknoppen in Apple's lijsten
 * (Favorieten-volgorde, collectie-sortering, keuzes op de titelpagina).
 */
@Composable
fun VeyraChip(
    text: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    // Apple's VeyraChip: gekozen is vol cyaan met zwarte tekst, anders een rustig wit vlak met
    // een dun ijsblauw kader. Dat leest op elke ondergrond hetzelfde als op de Mac.
    val background = when {
        selected -> VeyraColors.cyan.copy(alpha = if (enabled) 1f else 0.5f)
        hovered || focused -> Color.White.copy(alpha = 0.16f)
        else -> Color.White.copy(alpha = 0.10f)
    }
    val borderBrush = if (selected) {
        Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
    } else {
        Brush.horizontalGradient(listOf(VeyraColors.ice.copy(alpha = 0.22f), VeyraColors.ice.copy(alpha = 0.22f)))
    }
    Box(
        modifier = modifier
            .hoverable(interaction, enabled = enabled)
            .clip(shape)
            .background(background, shape)
            .border(1.dp, borderBrush, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = when {
                selected -> Color.Black.copy(alpha = if (enabled) 1f else 0.7f)
                enabled -> Color.White
                else -> Color.White.copy(alpha = 0.35f)
            },
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** De rij met je cijfers 1 tot 10. Nog eens op hetzelfde cijfer klikken haalt het weg. */
@Composable
fun RatingPickerRow(
    current: Int?,
    onPick: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        (1..10).forEach { value ->
            VeyraChip(
                text = value.toString(),
                selected = current == value,
                onClick = { onPick(if (current == value) null else value) },
                modifier = Modifier.padding(end = 5.dp),
            )
        }
    }
}
