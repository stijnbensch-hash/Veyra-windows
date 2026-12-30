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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import java.awt.MouseInfo
import java.awt.Point

/**
 * De maten van de knoppenrij bovenaan het venster. De zijbalk- en terugknop houden Apple's ronde
 * vorm (36 punten, 10 tussenruimte); de vensterknoppen zijn de rechthoekige knoppen van Windows 11
 * (46 × 32, geen tussenruimte, tegen de rechterrand) in plaats van de macOS-verkeerslichten.
 */
private object VeyraChromeMetrics {
    val barHeight = 52.dp
    val buttonSize = 36.dp
    val gap = 10.dp
    val captionWidth = 46.dp
    val captionHeight = 32.dp
    val captionGlyph = 10.dp
}

/**
 * De knoppenrij bovenaan het venster. Links de menuknop die de zijbalk toont of verbergt en, zolang
 * een subscherm openstaat, de terugknop; in het midden het sleepvlak van het venster (dubbelklik:
 * vergroten of herstellen); rechts de vensterknoppen zoals Windows ze tekent: minimaliseren,
 * maximaliseren/herstellen en sluiten (sluitknop rood bij hover, 46 × 32, zonder ronde hoeken).
 *
 * Het venster heeft geen systeemwerkbalk (`undecorated = true` in `Main.kt`), zodat deze rij de
 * bovenrand van het venster is. Compose 1.12 geeft zo'n venster zelf de randgrepen om het vanaf de
 * randen te verslepen (`UndecoratedWindowResizer` in `ComposeWindow`).
 */
@Composable
fun VeyraChromeBar(
    sidebarVisible: Boolean,
    onToggleSidebar: () -> Unit,
    onBack: (() -> Unit)?,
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
            .height(VeyraChromeMetrics.barHeight)
            .background(VeyraColors.surface)
            .drawBehind {
                // Dunne scheidslijn onder de rij (wit, 8%), net als elders in het venster.
                drawRect(
                    color = Color.White.copy(alpha = 0.08f),
                    topLeft = Offset(0f, size.height - 1.dp.toPx()),
                    size = Size(size.width, 1.dp.toPx()),
                )
            }
            .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(VeyraChromeMetrics.gap),
    ) {
        SidebarToggleButton(visible = sidebarVisible, onClick = onToggleSidebar)
        if (onBack != null) {
            VeyraBackButton(onClick = onBack)
        }
        // De rest van de rij is titelbalk: slepen verplaatst het venster.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .movesWindow(onMoveWindow)
                .pointerInput(onToggleMaximize) {
                    detectTapGestures(onDoubleTap = { onToggleMaximize() })
                },
        )
        WindowsCaptionButtons(
            isMaximized = isMaximized,
            onMinimize = onMinimize,
            onToggleMaximize = onToggleMaximize,
            onClose = onClose,
        )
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
 * De vensterknoppen rechtsboven, zoals Windows 11 ze tekent: minimaliseren, maximaliseren of
 * herstellen, en sluiten als laatste tegen de rand. De sluitknop kleurt rood (#C42B1C) bij hover;
 * de andere twee krijgen een lichte witte waas. De symbolen zijn getekend (--, vierkant, kruis),
 * zodat ze er op elke DPI hetzelfde uitzien als de systeemknoppen van Windows.
 */
@Composable
private fun WindowsCaptionButtons(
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

/**
 * De menuknop van de knoppenrij: zijbalk tonen of verbergen. Apple's `MacChromeBar.menuButton`:
 * een 36-punts cirkel met `VeyraFrame.fill`, een rustend kader van 1,5 en het symbool `sidebar.left`
 * in wit (`Icons.Filled.ViewSidebar` is de dichtstbijzijnde vorm).
 */
@Composable
private fun SidebarToggleButton(visible: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val active = hovered || focused
    val shape = CircleShape
    val label = if (visible) "Zijbalk verbergen" else "Zijbalk tonen"
    Box(
        modifier = Modifier
            .size(VeyraChromeMetrics.buttonSize)
            .hoverable(interaction)
            .clip(shape)
            .background(VeyraFrame.fill, shape)
            .border(
                width = if (active) 2.dp else 1.5.dp,
                brush = if (active) VeyraFrame.active else VeyraFrame.resting,
                shape = shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.ViewSidebar,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}
