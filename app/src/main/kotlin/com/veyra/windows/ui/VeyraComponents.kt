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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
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
    val shape = RoundedCornerShape(8.dp)
    // Apple's macOS-zijbalk (`MacContentView`): een rustige lijst zonder kaders; de gekozen
    // bestemming licht cyaan op en de rest is gewoon wit, met een zachte zweefachtergrond.
    val fill: Brush = when {
        selected -> SolidColor(Color.White.copy(alpha = 0.08f))
        hovered || focused -> SolidColor(Color.White.copy(alpha = if (focused) 0.10f else 0.055f))
        else -> SolidColor(Color.Transparent)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill, shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) VeyraColors.cyan else Color.White.copy(alpha = 0.78f),
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) VeyraColors.cyan else Color.White.copy(alpha = 0.86f),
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

/**
 * De kop van een pagina zoals Apple's `VeyraSectionHeader`: een korte verticale streep in
 * ijs→cyaan→rood naast de titel. Optioneel een kleine, gespatieerde ondertitel rechts ernaast.
 */
@Composable
fun VeyraSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Row(
        modifier = modifier.padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 4.dp, height = 20.dp)
                .clip(RoundedCornerShape(50))
                .background(
                    Brush.verticalGradient(
                        listOf(VeyraColors.cyan, VeyraColors.red),
                    ),
                ),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.h3,
            color = Color.White,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle.uppercase(),
                color = VeyraColors.ice.copy(alpha = 0.72f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 2.sp,
            )
        }
    }
}

/** De dunne lijn in ijs→cyaan→rood die rechts van een rijtitel op Home doorloopt (Apple: `VeyraSectionTitleLine`). */
@Composable
fun VeyraSectionTitleLine(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(2.dp)
            .clip(RoundedCornerShape(50))
            .background(
                Brush.horizontalGradient(
                    listOf(VeyraColors.ice, VeyraColors.cyan, VeyraColors.red),
                ),
            ),
    )
}

/**
 * De kop van een rij op Home zoals Apple's `VeyraRailHeader`: de titel in cyaan (hoofdletters,
 * iets gespatieerd), een lijn die doorloopt naar rechts, en de actie als tekstknop met een
 * cyaan streepje onder de muis in plaats van een losse pil. Een ondertitel staat er klein onder.
 */
@Composable
fun VeyraRailHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title.uppercase(),
                color = VeyraColors.cyan.copy(alpha = 0.85f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                maxLines = 2,
            )
            VeyraSectionTitleLine(Modifier.weight(1f))
            if (!trailing.isNullOrBlank()) {
                Text(
                    text = trailing,
                    color = VeyraColors.cyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                val interaction = remember { MutableInteractionSource() }
                val hovered by interaction.collectIsHoveredAsState()
                val focused by interaction.collectIsFocusedAsState()
                Column(
                    modifier = Modifier
                        .hoverable(interaction)
                        .clickable(interactionSource = interaction, indication = null, onClick = onAction),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = actionLabel,
                        color = if (hovered || focused) VeyraColors.cyan else Color.White.copy(alpha = 0.92f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Box(
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .height(2.dp)
                            .fillMaxWidth(if (hovered || focused) 1f else 0f)
                            .clip(RoundedCornerShape(50))
                            .background(VeyraColors.cyan),
                    )
                }
            }
        }
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                color = VeyraColors.ice.copy(alpha = 0.62f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
            )
        }
    }
}

/**
 * De voortgangslijn met gloeiende punt zoals Apple's `VeyraHairline`: een rustige witte baan,
 * het gekeken deel in de accenttint en een stip op het eind. Apple gebruikt hem onder "Verder
 * kijken", "Binnenkort" en Live nu.
 */
@Composable
fun VeyraHairline(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp,
    tint: Color = VeyraColors.cyan,
    live: Boolean = false,
) {
    val p = progress.coerceIn(0f, 1f)
    val color = if (live) VeyraColors.red else tint
    BoxWithConstraints(modifier.fillMaxWidth().height(height)) {
        Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.16f)))
        Box(
            Modifier
                .fillMaxWidth(p)
                .fillMaxHeight()
                .background(color),
        )
        Box(
            Modifier
                .offset(x = maxWidth * p - height * 1.25f)
                .size(height * 2.5f)
                .shadow(8.dp, CircleShape, clip = false, ambientColor = color, spotColor = color)
                .clip(CircleShape)
                .background(color),
        )
    }
}

/** De ronde glazen terugknop uit Apple's `BackButtonCircle` (detail, instellingen, subschermen). */
@Composable
fun VeyraBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val shape = CircleShape
    Box(
        modifier = modifier
            .size(36.dp)
            .hoverable(interaction)
            .clip(shape)
            .background(VeyraFrame.fill, shape)
            .border(
                1.5.dp,
                if (hovered || focused) VeyraFrame.active else VeyraFrame.resting,
                shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.ChevronLeft,
            contentDescription = "Terug",
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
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

/** Kleine maat voor rond de inhoud van een pagina, zodat elk scherm dezelfde marge houdt (Apple: `VeyraSpacing.page` = 36). */
val ScreenPadding: Dp = 36.dp
