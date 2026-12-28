package com.veyra.windows.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.settings.GeneralDisplaySettings

/**
 * Vervaagt een wedstrijdstand zolang "Uitslag verbergen tot tik" aan staat (Apple:
 * `VeyraSpoilerScore`): "••" met een blur, en een tik onthult de stand. Zonder die instelling is
 * dit gewone tekst. De stand zelf blijft in de pagina; alleen het beeld wacht op een tik.
 */
@Composable
fun SpoilerScore(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    fontSize: TextUnit = 15.sp,
    fontWeight: FontWeight = FontWeight.Bold,
) {
    var revealed by remember(text) { mutableStateOf(false) }
    val hidden = GeneralDisplaySettings.hideScoreSpoilers && !revealed
    val tap = if (hidden) {
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable { revealed = true }
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .then(tap)
            .semantics { contentDescription = if (hidden) "Uitslag verborgen" else text },
    ) {
        Text(
            text = if (hidden) "••" else text,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            modifier = Modifier.blur(if (hidden) 6.dp else 0.dp),
        )
    }
}
