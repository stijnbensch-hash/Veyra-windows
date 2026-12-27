package com.veyra.windows.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard

@Composable
fun VeyraButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .hoverable(interaction, enabled = enabled)
            .clip(RoundedCornerShape(12.dp))
            .veyraCard(active = (hovered || focused) && enabled, radius = 12.dp, primary = true)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = MaterialTheme.typography.button, color = Color.White)
    }
}

/** Een invoerveld in Veyra-glas, met een rustig kader en cyaan cursor (Material 2 TextField heeft een witte onderlijn). */
@Composable
fun VeyraTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isSecret: Boolean = false,
    /** Enter in het veld (bijv. een vraag versturen); zonder opgave doet Enter niets bijzonders. */
    onSubmit: (() -> Unit)? = null,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = if (onSubmit != null) ImeAction.Search else ImeAction.Default),
        keyboardActions = KeyboardActions(onSearch = { onSubmit?.invoke() }),
        visualTransformation = if (isSecret) PasswordVisualTransformation() else VisualTransformation.None,
        textStyle = TextStyle(
            color = Color.White,
            fontSize = 15.sp,
            fontFamily = FontFamily.SansSerif,
        ),
        cursorBrush = SolidColor(VeyraColors.cyan),
        modifier = modifier,
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.055f))
                    .border(1.dp, VeyraFrame.resting, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = VeyraColors.faint,
                        fontSize = 15.sp,
                        fontFamily = FontFamily.SansSerif,
                    )
                }
                innerTextField()
            }
        },
    )
}

@Composable
fun VeyraNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(11.dp)
    val fill: Brush = when {
        selected -> Brush.linearGradient(
            listOf(
                VeyraColors.cyan.copy(alpha = 0.24f),
                VeyraColors.cyan.copy(alpha = 0.08f),
                VeyraColors.red.copy(alpha = 0.12f),
            ),
        )
        hovered || focused -> SolidColor(Color.White.copy(alpha = if (focused) 0.14f else 0.065f))
        else -> SolidColor(Color.Transparent)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill, shape)
            .then(if (selected || focused) Modifier.border(1.dp, VeyraFrame.active, shape) else Modifier)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) VeyraColors.cyan else Color.White.copy(alpha = 0.70f),
            modifier = Modifier.size(19.dp),
        )
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.76f),
            maxLines = 1,
        )
    }
}

@Composable
fun VeyraScreenHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.h1,
            color = Color.White,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.body1,
                color = VeyraColors.secondary,
            )
        }
    }
}

@Composable
fun VeyraSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.h3,
        color = Color.White,
        modifier = modifier.padding(bottom = 10.dp),
    )
}

@Composable
fun VeyraPill(text: String, color: Color, modifier: Modifier = Modifier, background: Color = Color.White.copy(alpha = 0.07f)) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp,
        )
    }
}

@Composable
fun VeyraEmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(22.dp),
    ) {
        Text(title, style = MaterialTheme.typography.h4, color = Color.White)
        Spacer(Modifier.height(6.dp))
        Text(message, style = MaterialTheme.typography.body1, color = VeyraColors.secondary)
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}

@Composable
fun VeyraLoading(text: String = "Laden…", modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(
                color = VeyraColors.cyan,
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = text,
                color = VeyraColors.secondary,
                fontSize = 14.sp,
            )
        }
    }
}

/** Kleine maat voor rond de inhoud van een pagina, zodat elk scherm dezelfde marge houdt. */
val ScreenPadding: Dp = 28.dp
