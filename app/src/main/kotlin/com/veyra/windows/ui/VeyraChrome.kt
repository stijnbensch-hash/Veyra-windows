package com.veyra.windows.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import java.awt.MouseInfo
import java.awt.Point

/**
 * De maten van de kop. De glazen knoppen zijn die van Apple's `MacChromeMetrics`; de vensterknoppen zijn de
 * rechthoekige knoppen van Windows 11 (46 × 32, geen tussenruimte, tegen de rechterrand).
 */
private object VeyraChromeMetrics {
    val buttonSize = 36.dp
    val gap = 12.dp
    val searchWidth = 260.dp
    val captionWidth = 46.dp
    val captionHeight = 32.dp
    val captionGlyph = 10.dp
}

/**
 * Hoe het open scherm onder de kop ligt (Apple: `VeyraMacPageKind` en `MacChromeState.pageKind`). Een gewone pagina begint
 * onder de kop; een pagina die met een beeld begint meldt zich met [PictureUnderHeader] en loopt door tot de bovenrand.
 */
@Stable
class VeyraHeaderState {
    private var pictures by mutableIntStateOf(0)

    /** Staat er een balk met een melding boven de pagina, dan begint alles daaronder. */
    var bannerVisible by mutableStateOf(false)

    val pictureOnTop: Boolean get() = pictures > 0 && !bannerVisible

    /** Zoveel ruimte heeft tekst nodig op een beeld dat onder de kop doorloopt. */
    val inset: Dp get() = if (pictureOnTop) Height else 0.dp

    internal fun enter() { pictures += 1 }
    internal fun leave() { pictures -= 1 }

    companion object {
        val Height = 52.dp
    }
}

val LocalVeyraHeader = staticCompositionLocalOf { VeyraHeaderState() }

/** Laat het beeld van dit scherm doorlopen onder de kop, zolang het scherm er staat. */
@Composable
fun PictureUnderHeader(active: Boolean = true) {
    val header = LocalVeyraHeader.current
    DisposableEffect(header, active) {
        if (active) header.enter()
        onDispose { if (active) header.leave() }
    }
}

/**
 * De kop van het venster, zonder balk of lijn: het beeld van de pagina loopt eronder door. Links één glazen knop met terug
 * en menu, de naam van de pagina, het sleepvlak van het venster (dubbelklik: vergroten of herstellen), rechts het glazen
 * zoekveld (Apple: `MacChromeBar`) en helemaal rechts de vensterknoppen zoals Windows ze tekent.
 *
 * Het venster heeft geen systeemwerkbalk (`undecorated = true` in `Main.kt`), zodat deze rij de
 * bovenrand van het venster is. Compose 1.12 geeft zo'n venster zelf de randgrepen om het vanaf de
 * randen te verslepen (`UndecoratedWindowResizer` in `ComposeWindow`).
 */
@Composable
fun VeyraChromeBar(
    title: String,
    sidebarVisible: Boolean,
    onToggleSidebar: () -> Unit,
    onBack: (() -> Unit)?,
    /** Opent Zoeken; `null` op het zoekscherm zelf. */
    onSearch: (() -> Unit)?,
    onClose: () -> Unit,
    onMinimize: () -> Unit,
    onMoveWindow: (Float, Float) -> Unit,
    onToggleMaximize: () -> Unit = {},
    isMaximized: Boolean = false,
    modifier: Modifier = Modifier,
) {
    // Compose geeft sleepbewegingen in fysieke beeldpunten; AWT (`window.setLocation`) rekent in
    // schermeenheden die met de systeemschaal zijn vermenigvuldigd. Delen door de dichtheid houdt
    // het venster onder de cursor op een HiDPI-scherm (125/150/200%), ook als het naar de tv gaat.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(VeyraHeaderState.Height)
            .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(VeyraChromeMetrics.gap),
    ) {
        Row(Modifier.headerGlass(CircleShape)) {
            if (onBack != null) {
                GlassSegment(Icons.Filled.ChevronLeft, "Terug", onBack)
            }
            GlassSegment(
                Icons.Filled.ViewSidebar,
                if (sidebarVisible) "Zijbalk verbergen" else "Zijbalk tonen",
                onToggleSidebar,
            )
        }
        // De naam hoort bij het sleepvlak: ook daar pak je het venster vast.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .movesWindow(onMoveWindow)
                .pointerInput(onToggleMaximize) {
                    detectTapGestures(onDoubleTap = { onToggleMaximize() })
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            if (title.isNotBlank()) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 1f), 6f)),
                )
            }
        }
        if (onSearch != null) HeaderSearchField(onSearch)
        WindowsCaptionButtons(
            isMaximized = isMaximized,
            onMinimize = onMinimize,
            onToggleMaximize = onToggleMaximize,
            onClose = onClose,
        )
    }
}

/**
 * Het glas van de knoppen in de kop. Compose kan niet door een ander vlak heen vervagen zoals Apple's glas; een donkere,
 * doorzichtige vulling met een lichte rand die bovenaan het sterkst is, komt er het dichtst bij.
 */
@Composable
internal fun Modifier.headerGlass(shape: Shape): Modifier = this
    .clip(shape)
    .background(Color.Black.copy(alpha = 0.30f), shape)
    .background(Color.White.copy(alpha = 0.10f), shape)
    .border(
        1.dp,
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.08f))),
        shape,
    )

/** Eén knop binnen de glazen knop van de kop. */
@Composable
private fun GlassSegment(icon: ImageVector, label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = Modifier
            .size(VeyraChromeMetrics.buttonSize)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(3.dp)
            .background(Color.White.copy(alpha = if (hovered || focused) 0.14f else 0f), CircleShape)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White.copy(alpha = 0.92f), modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun HeaderSearchField(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .size(VeyraChromeMetrics.searchWidth, VeyraChromeMetrics.buttonSize)
            .headerGlass(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(17.dp))
        Text("Zoeken", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * Slepen verplaatst het venster. De muis wordt op het scherm gemeten en niet in het venster: daarbinnen schuift het nulpunt
 * mee met elke verplaatsing, en dan volgde het venster de muis maar half.
 */
@Composable
internal fun Modifier.movesWindow(onMoveWindow: (Float, Float) -> Unit): Modifier {
    val move = rememberUpdatedState(onMoveWindow)
    return pointerInput(Unit) {
        var last: Point? = null
        detectDragGestures(
            onDragStart = { last = MouseInfo.getPointerInfo()?.location },
            onDragEnd = { last = null },
            onDragCancel = { last = null },
        ) { change, _ ->
            change.consume()
            val now = MouseInfo.getPointerInfo()?.location ?: return@detectDragGestures
            last?.let { move.value((now.x - it.x).toFloat(), (now.y - it.y).toFloat()) }
            last = now
        }
    }
}

private enum class CaptionGlyph { Minimize, Maximize, Restore, Close }

/**
 * De vensterknoppen rechtsboven, zoals Windows 11 ze tekent: minimaliseren, maximaliseren of herstellen, en sluiten als
 * laatste tegen de rand. De sluitknop kleurt rood (#C42B1C) bij hover; de andere twee krijgen een lichte witte waas.
 * De symbolen zijn getekend (streep, vierkant, kruis), zodat ze er op elke DPI hetzelfde uitzien als de systeemknoppen.
 */
@Composable
internal fun WindowsCaptionButtons(
    isMaximized: Boolean,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onClose: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CaptionButton(CaptionGlyph.Minimize, "Minimaliseren", onClick = onMinimize)
        CaptionButton(
            glyph = if (isMaximized) CaptionGlyph.Restore else CaptionGlyph.Maximize,
            label = if (isMaximized) "Herstellen" else "Maximaliseren",
            onClick = onToggleMaximize,
        )
        CaptionButton(CaptionGlyph.Close, "Sluiten", isClose = true, onClick = onClose)
    }
}

/**
 * De vensterknoppen, de donkere waas eronder en de sleepstrook over een scherm dat het hele venster vult
 * (de speler, Multiview, de muziekvideospeler en de melding van een kinderprofiel). Een gewone pagina draagt ze
 * in [VeyraChromeBar]; deze schermen tekenen geen kop, dus leggen ze dezelfde strook boven hun eigen beeld.
 * Alleen in een gewoon venster: in volledig scherm en in "Beeld in beeld" horen ze er niet.
 */
@Composable
internal fun BoxScope.WindowedCaptionOverlay(
    isMaximized: Boolean,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onClose: () -> Unit,
    onMoveWindow: (Float, Float) -> Unit,
) {
    // Een dunne donkere waas boven het beeld: de vensterknoppen zijn witte symbolen op een
    // doorzichtige achtergrond en zouden op een fel beeld anders wegvallen.
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .height(48.dp)
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.62f), Color.Transparent))),
    )
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .height(36.dp)
            .movesWindow(onMoveWindow)
            .pointerInput(onToggleMaximize) {
                detectTapGestures(onDoubleTap = { onToggleMaximize() })
            },
    )
    Box(modifier = Modifier.align(Alignment.TopEnd).zIndex(1f)) {
        WindowsCaptionButtons(
            isMaximized = isMaximized,
            onMinimize = onMinimize,
            onToggleMaximize = onToggleMaximize,
            onClose = onClose,
        )
    }
}

@Composable
private fun CaptionButton(
    glyph: CaptionGlyph,
    label: String,
    isClose: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val background = when {
        isClose && pressed -> Color(0xFF9E2216)
        isClose && hovered -> Color(0xFFC42B1C)
        pressed -> Color.White.copy(alpha = 0.08f)
        hovered -> Color.White.copy(alpha = 0.10f)
        else -> Color.Transparent
    }
    val tint = if (isClose && (hovered || pressed)) Color.White else Color.White.copy(alpha = 0.90f)
    Box(
        modifier = Modifier
            .size(VeyraChromeMetrics.captionWidth, VeyraChromeMetrics.captionHeight)
            .hoverable(interaction)
            .background(background)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = label }
            .drawBehind { drawCaptionGlyph(glyph, tint) },
    )
}

private fun DrawScope.drawCaptionGlyph(glyph: CaptionGlyph, color: Color) {
    val g = VeyraChromeMetrics.captionGlyph.toPx()
    val left = (size.width - g) / 2f
    val top = (size.height - g) / 2f
    val stroke = 1.dp.toPx()
    when (glyph) {
        CaptionGlyph.Minimize -> drawLine(
            color = color,
            start = Offset(left, top + g / 2f),
            end = Offset(left + g, top + g / 2f),
            strokeWidth = stroke,
            cap = StrokeCap.Butt,
        )
        CaptionGlyph.Maximize -> drawRect(
            color = color,
            topLeft = Offset(left + stroke / 2f, top + stroke / 2f),
            size = Size(g - stroke, g - stroke),
            style = Stroke(width = stroke),
        )
        CaptionGlyph.Restore -> {
            // Twee overlappende vierkantjes, zoals het herstel-icoon van Windows.
            val small = g * 0.72f
            drawRect(
                color = color,
                topLeft = Offset(left + g - small + stroke / 2f, top + stroke / 2f),
                size = Size(small - stroke, small - stroke),
                style = Stroke(width = stroke),
            )
            drawRect(
                color = color,
                topLeft = Offset(left + stroke / 2f, top + g - small + stroke / 2f),
                size = Size(small - stroke, small - stroke),
                style = Stroke(width = stroke),
            )
        }
        CaptionGlyph.Close -> {
            drawLine(
                color = color,
                start = Offset(left, top),
                end = Offset(left + g, top + g),
                strokeWidth = stroke,
                cap = StrokeCap.Butt,
            )
            drawLine(
                color = color,
                start = Offset(left + g, top),
                end = Offset(left, top + g),
                strokeWidth = stroke,
                cap = StrokeCap.Butt,
            )
        }
    }
}
