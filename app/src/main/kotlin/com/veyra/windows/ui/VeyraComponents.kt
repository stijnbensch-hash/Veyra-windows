package com.veyra.windows.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.settings.SecretRevealRule
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard

/**
 * De brede balkknop zoals Apple's `VeyraBarButtonStyle` (Shared/Components/VeyraIconButtonStyle.swift):
 * op de Mac een afronding van 18, de gelaagde vulling (`VeyraFrame.fill`), een rustend ijs→rood
 * kader van 1,25 dat bij hover/focus of bij een `prominent` knop het felle ijs→cyaan→rood kader
 * van 2 wordt, en een lichte drukschaal. De knoppen op de Mac hebben `.headline` (17 punten
 * semivetzwart) en 16×11 binnenmarge.
 */
@Composable
fun VeyraButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    prominent: Boolean = true,
    icon: ImageVector? = null,
    destructive: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val active = (prominent || hovered || focused) && enabled
    val shape = RoundedCornerShape(18.dp)
    val tint = if (destructive) VeyraColors.red else Color.White
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .scale(if (pressed && enabled) 0.98f else 1f)
            .hoverable(interaction, enabled = enabled)
            .clip(shape)
            .background(VeyraFrame.fill, shape)
            .border(
                width = if (active) 2.dp else 1.25.dp,
                brush = if (active) VeyraFrame.active else VeyraFrame.resting,
                shape = shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint.copy(alpha = if (pressed && enabled) 0.72f else 1f),
                    modifier = Modifier.size(17.dp),
                )
                Text(
                    text = text,
                    color = tint.copy(alpha = if (pressed && enabled) 0.72f else 1f),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        } else {
            Text(
                text = text,
                color = tint.copy(alpha = if (pressed && enabled) 0.72f else 1f),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/**
 * De ronde actieknop zoals Apple's `VeyraIconButtonStyle`: 38 punten, cirkel met `VeyraFrame.fill`,
 * een rustend kader van 1,5 (focus, hover of `prominent`: 2,5 en het felle ijs→cyaan→rood kader),
 * en schaalt onder de muis naar 1,04 (ingedrukt 0,94). Gebruikt voor de secundaire knoppen naast
 * "Afspelen" op de titelpagina en in de spelerbalk.
 */
@Composable
fun VeyraIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val active = (prominent || hovered || focused || pressed) && enabled
    val scale = when {
        !enabled -> 1f
        focused -> 1.06f
        pressed -> 0.94f
        hovered -> 1.04f
        else -> 1f
    }
    Box(
        modifier = modifier
            .size(38.dp)
            .alpha(if (enabled) (if (pressed) 0.72f else 1f) else 0.45f)
            .scale(scale)
            .hoverable(interaction, enabled = enabled)
            .clip(CircleShape)
            .background(VeyraFrame.fill, CircleShape)
            .border(
                width = if (active) 2.5.dp else 1.5.dp,
                brush = if (active) VeyraFrame.active else VeyraFrame.resting,
                shape = CircleShape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(15.dp),
        )
    }
}

/**
 * Het zoekveld zoals het systeem-zoekveld op de Mac: een ronde glasbalk met het vergrootglas links
 * en, zodra je typt, een wis-knop rechts. Gebruikt door Zoeken en de lijstschermen.
 */
@Composable
fun VeyraSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSubmit: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit?.invoke() }),
        textStyle = TextStyle(
            color = Color.White,
            fontSize = 15.sp,
            fontFamily = FontFamily.SansSerif,
        ),
        cursorBrush = SolidColor(VeyraColors.cyan),
        modifier = modifier,
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(VeyraFrame.fill, shape)
                    .border(
                        width = if (focused) 2.dp else 1.dp,
                        brush = if (focused) VeyraFrame.active else VeyraFrame.resting,
                        shape = shape,
                    )
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = if (focused) VeyraColors.cyan else Color.White.copy(alpha = 0.66f),
                    modifier = Modifier.size(18.dp),
                )
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = VeyraColors.faint,
                            fontSize = 15.sp,
                            fontFamily = FontFamily.SansSerif,
                            maxLines = 1,
                        )
                    }
                    innerTextField()
                }
                if (value.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onValueChange("") },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Wissen",
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
        },
    )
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
    /** Een pincode (ontgrendelen / instellen) krijgt geen oog, zoals Apple's `VeyraSecretField`. */
    revealable: Boolean = true,
    /** Op één regel (zoals de Mac-zoekvelden); `false` voor een meerregelig veld zoals een notitie. */
    singleLine: Boolean = true,
    /** Aantal zichtbare regels als `singleLine` uit staat. */
    minLines: Int = 3,
    /** Enter in het veld (bijv. een vraag versturen); zonder opgave doet Enter niets bijzonders. */
    onSubmit: (() -> Unit)? = null,
) {
    // "Een oogje om je wachtwoord of sleutel te zien terwijl je hem invult" (Apple's
    // `VeyraSecretField`, 28 december 2026): een bewaard geheim blijft verborgen tot het veld
    // leeg is gemaakt of opnieuw ingevuld; een pincode krijgt geen oog.
    var saved by remember(isSecret) { mutableStateOf(value) }
    var lastSeen by remember(isSecret) { mutableStateOf(value) }
    var revealed by remember(isSecret) { mutableStateOf(false) }
    var typedAnew by remember(isSecret) { mutableStateOf(false) }
    // Een bewaard geheim dat pas na het eerste beeld binnenkomt (asynchrone instellingen of
    // inloggegevens) geldt als bewaard: het veld begint leeg en vult zich later. Alleen een
    // wijziging die niet via dit veld kwam telt daarvoor; wat je zelf typt niet.
    val external = value != lastSeen
    val effectiveSaved = if (external) value else saved
    val effectiveTypedAnew = if (external) false else typedAnew
    SideEffect {
        if (external) {
            saved = value
            lastSeen = value
            typedAnew = false
            revealed = false
        }
    }
    val canReveal = revealable && SecretRevealRule.canReveal(effectiveSaved, effectiveTypedAnew)
    BasicTextField(
        value = value,
        onValueChange = { next ->
            if (isSecret) {
                typedAnew = SecretRevealRule.afterChange(value, next, effectiveTypedAnew)
                lastSeen = next
            }
            onValueChange(next)
        },
        enabled = enabled,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        maxLines = if (singleLine) 1 else Int.MAX_VALUE,
        keyboardOptions = KeyboardOptions(imeAction = if (onSubmit != null) ImeAction.Search else ImeAction.Default),
        keyboardActions = KeyboardActions(onSearch = { onSubmit?.invoke() }),
        visualTransformation = if (isSecret && !(revealed && canReveal)) PasswordVisualTransformation() else VisualTransformation.None,
        textStyle = TextStyle(
            color = Color.White,
            fontSize = 15.sp,
            fontFamily = FontFamily.SansSerif,
        ),
        cursorBrush = SolidColor(VeyraColors.cyan),
        modifier = modifier,
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.055f))
                    .border(1.dp, VeyraFrame.resting, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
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
                if (isSecret && canReveal) {
                    Box(
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable { revealed = !revealed }
                            .padding(2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (revealed) "Verberg" else "Toon",
                            tint = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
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
private fun RailHeaderAction(actionLabel: String?, onAction: (() -> Unit)?) {
    if (actionLabel.isNullOrBlank() || onAction == null) return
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
            // Apple's `VeyraSeeAllButtonStyle`: 17 punten semivetter op de Mac.
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .padding(top = 4.dp)
                .height(4.dp)
                .fillMaxWidth(if (hovered || focused) 1f else 0f)
                .clip(RoundedCornerShape(50))
                .background(VeyraColors.cyan),
        )
    }
}

@Composable
fun VeyraRailHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    /** Apple's `continueRailRow`: "Alles" staat direct naast de titel (8 punten), vóór de lijn. */
    actionBesideTitle: Boolean = false,
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (actionBesideTitle) 8.dp else 12.dp),
        ) {
            Text(
                text = title.uppercase(),
                color = VeyraColors.cyan.copy(alpha = 0.85f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                maxLines = 2,
            )
            if (actionBesideTitle) {
                RailHeaderAction(actionLabel, onAction)
            }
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
            if (!actionBesideTitle) {
                RailHeaderAction(actionLabel, onAction)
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
 * De vorm van Apple's `VeyraMenuPill` (Shared/Bento/VeyraMenuButtonStyle.swift): twee tegenover
 * elkaar liggende hoeken sterk afgerond (topStart en bottomEnd, 38% van de hoogte), de andere
 * twee licht (12%). De klok in de kop van Home gebruikt dezelfde vorm, dus de maat hier is
 * 50 punten hoog op de Mac, met hoeken van 19 en 6.
 */
val VeyraMenuPillShape = RoundedCornerShape(
    topStart = 19.dp,
    topEnd = 6.dp,
    bottomEnd = 19.dp,
    bottomStart = 6.dp,
)

/**
 * De kop van een rij op de Veyra Now-pagina (Apple: `VeyraNowScreen.header(_:count:all:cards:)`,
 * sinds 6 december 2026 ook de Home-pagina op de Mac en iPad): de titel in wit, vet, 15 punten
 * met 2 punten spatiëring, het aantal in een cyaan capsule, de knop "Alles" als cyaan capsule
 * met rasterpictogram, en daarna een dunne rustende lijn over de rest van de breedte. Geen
 * cyaan titel en geen gekleurde lijn zoals [VeyraRailHeader] op de oude Home.
 */
@Composable
fun VeyraNowRailHeader(
    title: String,
    count: Int? = null,
    actionLabel: String = "Alles",
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title.uppercase(),
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            maxLines = 2,
        )
        if (count != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(VeyraColors.cyan.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = count.toString(),
                    color = VeyraColors.cyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
        if (onAction != null) {
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            val focused by interaction.collectIsFocusedAsState()
            val active = hovered || focused
            val capsule = RoundedCornerShape(50)
            Row(
                modifier = Modifier
                    .hoverable(interaction)
                    .clip(capsule)
                    .background(VeyraColors.cyan.copy(alpha = if (active) 0.26f else 0.16f), capsule)
                    .border(1.dp, VeyraColors.cyan.copy(alpha = if (active) 0.9f else 0.5f), capsule)
                    .clickable(interactionSource = interaction, indication = null, onClick = onAction)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.GridView,
                    contentDescription = null,
                    tint = if (active) VeyraColors.ice else Color.White,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = actionLabel,
                    color = if (active) VeyraColors.ice else Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(VeyraFrame.resting),
        )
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
