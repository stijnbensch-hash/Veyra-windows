package com.veyra.windows.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.home.SeasonMark
import com.veyra.windows.theme.VeyraColors

/**
 * De pil "SEIZOENSPREMIÈRE" of "SEIZOENSFINALE" op een kaart (Apple: `VeyraSeasonMarkBadge`):
 * witte vette tekst in een gedempt donkere capsule, met een rand in cyaan voor de première en
 * rood voor de finale. Op de Mac 12 punten (compact 9), met 0,8 tussen de letters.
 */
@Composable
fun SeasonMarkBadge(mark: String?, modifier: Modifier = Modifier, compact: Boolean = false) {
    val text = SeasonMark.title(mark) ?: return
    val shape = RoundedCornerShape(50)
    val accent = if (mark == SeasonMark.FINALE) VeyraColors.red else VeyraColors.cyan
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.62f))
            .border(1.dp, accent, shape)
            .padding(horizontal = if (compact) 7.dp else 11.dp, vertical = if (compact) 3.dp else 5.dp),
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = if (compact) 9.sp else 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
