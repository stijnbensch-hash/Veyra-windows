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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.awt.MouseInfo
import java.awt.Point

/** De maten van de kop: die van Apple's `MacChromeMetrics`. */
private object VeyraChromeMetrics {
    val buttonSize = 36.dp
    val gap = 12.dp
    val dotsLeading = 19.dp
    val dot = 14.dp
    val dotGap = 9.dp
    val searchWidth = 260.dp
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
 * De kop van het venster, zonder balk of lijn: het beeld van de pagina loopt eronder door. Links de drie bolletjes, dan één
 * glazen knop met terug en menu, de naam van de pagina, het sleepvlak van het venster (dubbelklik: vergroten of herstellen)
 * en rechts het glazen zoekveld (Apple: `MacChromeBar`).
 *
 * De bolletjes staan links in plaats van de knoppen van Windows 11 rechts; dat heeft de gebruiker zo gevraagd (31 december 2026).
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
            .padding(start = VeyraChromeMetrics.dotsLeading, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(VeyraChromeMetrics.gap),
    ) {
        WindowDots(
            isMaximized = isMaximized,
            onClose = onClose,
            onMinimize = onMinimize,
            onToggleMaximize = onToggleMaximize,
        )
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

private enum class DotGlyph { Close, Minimize, Maximize, Restore }

/**
 * De drie bolletjes linksboven: sluiten, minimaliseren, vergroten of herstellen. Gekleurd in het voorste venster, grijs
 * erachter, en met hun teken zodra de muis boven een van de drie komt (Apple: `MacWindowButtons`).
 */
@Composable
private fun WindowDots(
    isMaximized: Boolean,
    onClose: () -> Unit,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val coloured = hovered || LocalWindowInfo.current.isWindowFocused
    Row(
        modifier = Modifier.fillMaxHeight().hoverable(interaction),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(VeyraChromeMetrics.dotGap),
    ) {
        WindowDot(DotGlyph.Close, "Sluiten", Color(0xFFFF5F57), coloured, hovered, onClose)
        WindowDot(DotGlyph.Minimize, "Minimaliseren", Color(0xFFFEBC2E), coloured, hovered, onMinimize)
        WindowDot(
            glyph = if (isMaximized) DotGlyph.Restore else DotGlyph.Maximize,
            label = if (isMaximized) "Herstellen" else "Maximaliseren",
            color = Color(0xFF28C840),
            coloured = coloured,
            showGlyph = hovered,
            onClick = onToggleMaximize,
        )
    }
}

@Composable
private fun WindowDot(
    glyph: DotGlyph,
    label: String,
    color: Color,
    coloured: Boolean,
    showGlyph: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val fill = when {
        !coloured -> Color.White.copy(alpha = 0.24f)
        pressed -> lerp(color, Color.Black, 0.22f)
        else -> color
    }
    Box(
        modifier = Modifier
            .size(VeyraChromeMetrics.dot)
            .clip(CircleShape)
            .background(fill)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = label }
            .drawBehind { if (showGlyph) drawDotGlyph(glyph) },
    )
}

private fun DrawScope.drawDotGlyph(glyph: DotGlyph) {
    val color = Color.Black.copy(alpha = 0.55f)
    val stroke = 1.5.dp.toPx()
    val low = size.width * 0.30f
    val high = size.width * 0.70f
    val middle = size.width / 2f
    fun line(fromX: Float, fromY: Float, toX: Float, toY: Float) = drawLine(
        color = color, start = Offset(fromX, fromY), end = Offset(toX, toY), strokeWidth = stroke, cap = StrokeCap.Round,
    )
    when (glyph) {
        DotGlyph.Close -> {
            line(low, low, high, high)
            line(high, low, low, high)
        }
        DotGlyph.Minimize, DotGlyph.Restore -> line(low, middle, high, middle)
        DotGlyph.Maximize -> {
            line(low, middle, high, middle)
            line(middle, low, middle, high)
        }
    }
}
