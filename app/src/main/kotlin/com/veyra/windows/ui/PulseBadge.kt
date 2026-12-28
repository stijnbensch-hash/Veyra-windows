package com.veyra.windows.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.settings.GeneralDisplaySettings
import com.veyra.windows.theme.VeyraColors

/**
 * "Veyra Pulse" (Apple: `VeyraPulseBadge` + `VeyraPulseInfo`): icoon + korte tekst in een cyaan
 * glazen pil. Eén instelling overal dezelfde ("Veyra Pulse-badges tonen", standaard aan,Apple's
 * `VeyraPulseDefaults.enabledKey`); uitgeschakeld valt hij terug op een kale cyaan tekst.
 */
enum class PulseKind(val icon: ImageVector) {
    Movie(Icons.Filled.Movie),
    Series(Icons.Filled.Tv),
    Live(Icons.Filled.Radio),
    Sport(Icons.Filled.EmojiEvents),
}

@Composable
fun PulseBadge(
    kind: PulseKind,
    text: String,
    modifier: Modifier = Modifier,
    fontSize: Int = 12,
    iconSize: Int = 12,
) {
    if (text.isBlank()) return
    if (!GeneralDisplaySettings.showPulseBadges) {
        Text(
            text = text,
            color = VeyraColors.cyan,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
        return
    }
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .clip(shape)
            .background(VeyraColors.cyan.copy(alpha = 0.16f), shape)
            .border(1.25.dp, VeyraColors.cyan.copy(alpha = 0.55f), shape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = kind.icon,
            contentDescription = null,
            tint = VeyraColors.cyan,
            modifier = Modifier.size(iconSize.dp),
        )
        Text(
            text = text,
            color = Color.White.copy(alpha = 0.95f),
            fontSize = fontSize.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}
