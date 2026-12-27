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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame

/**
 * De maten van Apple's vaste knoppenrij bovenaan het macOS-venster (`MacChromeMetrics` in
 * Shared/Components/VeyraNavigationChrome.swift): een rij van 52 punten met 36-punts ronde
 * knoppen en een tussenruimte van 10.
 */
private object VeyraChromeMetrics {
    val barHeight = 52.dp
    val buttonSize = 36.dp
    val gap = 10.dp
}

/**
 * De knoppenrij bovenaan het venster, net als Apple's `MacChromeBar` (Veyra-macOS/MacChromeBar.swift).
 * Van links naar rechts: de drie vensterknoppen (sluiten, minimaliseren, beeldschermvullend), de
 * menuknop die de zijbalk toont of verbergt en, zolang een subscherm openstaat, de terugknop. De
 * rest van de rij is het sleepvlak van het venster (dubbelklik: vergroten of herstellen).
 *
 * Het venster heeft geen systeemwerkbalk meer (`undecorated = true` in `Main.kt`), zodat deze rij
 * de bovenrand van het venster is zoals op de Mac. Compose 1.12 geeft zo'n venster zelf de
 * randgrepen om het vanaf de randen te verslepen (`UndecoratedWindowResizer` in `ComposeWindow`).
 */
@Composable
fun VeyraChromeBar(
    sidebarVisible: Boolean,
    onToggleSidebar: () -> Unit,
    onBack: (() -> Unit)?,
    onClose: () -> Unit,
    onMinimize: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onMoveWindow: (Float, Float) -> Unit,
    onToggleMaximize: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(VeyraChromeMetrics.barHeight)
            .background(VeyraColors.surface)
            .drawBehind {
                // Dezelfde dunne scheidslijn onder de rij als Apple's `MacChromeBar` (wit, 8%).
                drawRect(
                    color = Color.White.copy(alpha = 0.08f),
                    topLeft = Offset(0f, size.height - 1.dp.toPx()),
                    size = Size(size.width, 1.dp.toPx()),
                )
            }
            .padding(start = 8.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(VeyraChromeMetrics.gap),
    ) {
        VeyraWindowButtons(
            onClose = onClose,
            onMinimize = onMinimize,
            onToggleFullscreen = onToggleFullscreen,
        )
        SidebarToggleButton(visible = sidebarVisible, onClick = onToggleSidebar)
        if (onBack != null) {
            VeyraBackButton(onClick = onBack)
        }
        // De rest van de rij is titelbalk: slepen verplaatst het venster (Apple: `WindowDragArea`).
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .pointerInput(onMoveWindow) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        onMoveWindow(drag.x, drag.y)
                    }
                }
                .pointerInput(onToggleMaximize) {
                    detectTapGestures(onDoubleTap = { onToggleMaximize() })
                },
        )
    }
}

private enum class WindowGlyph { Close, Minimize, Fullscreen }

/**
 * De drie eigen vensterknoppen linksboven (Apple: `MacWindowButtons` in Veyra-macOS/MacWindowButtons.swift):
 * rode sluitknop, gele minimaliseerknop en groene knop voor beeldschermvullend, elk 13 punten in een
 * cirkel, 8 punten uit elkaar. De symbolen (x, -, +) verschijnen zodra de muis boven de groep hangt.
 */
@Composable
private fun VeyraWindowButtons(
    onClose: () -> Unit,
    onMinimize: () -> Unit,
    onToggleFullscreen: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovering by interaction.collectIsHoveredAsState()
    Row(
        modifier = Modifier
            .hoverable(interaction)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WindowButton(Color(red = 1.0f, green = 0.37f, blue = 0.34f), "Sluiten", hovering, WindowGlyph.Close, onClose)
        WindowButton(Color(red = 1.0f, green = 0.74f, blue = 0.18f), "Minimaliseren", hovering, WindowGlyph.Minimize, onMinimize)
        WindowButton(Color(red = 0.16f, green = 0.78f, blue = 0.25f), "Beeldschermvullend", hovering, WindowGlyph.Fullscreen, onToggleFullscreen)
    }
}

/** Eén gekleurde vensterknop met een getekend symbool (x, -, +) dat verschijnt bij hover. */
@Composable
private fun WindowButton(
    color: Color,
    label: String,
    showGlyph: Boolean,
    glyph: WindowGlyph,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(13.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = label }
            .drawBehind {
                if (!showGlyph) return@drawBehind
                val g = 7.dp.toPx()
                val left = (size.width - g) / 2f
                val top = (size.height - g) / 2f
                val stroke = 1.4.dp.toPx()
                val ink = Color.Black.copy(alpha = 0.55f)
                if (glyph == WindowGlyph.Close || glyph == WindowGlyph.Fullscreen) {
                    drawLine(ink, Offset(left + g * 0.12f, top + g * 0.12f), Offset(left + g * 0.88f, top + g * 0.88f), stroke, StrokeCap.Round)
                    drawLine(ink, Offset(left + g * 0.88f, top + g * 0.12f), Offset(left + g * 0.12f, top + g * 0.88f), stroke, StrokeCap.Round)
                }
                if (glyph == WindowGlyph.Minimize || glyph == WindowGlyph.Fullscreen) {
                    drawLine(ink, Offset(left + g * 0.06f, top + g * 0.5f), Offset(left + g * 0.94f, top + g * 0.5f), stroke, StrokeCap.Round)
                }
                if (glyph == WindowGlyph.Fullscreen) {
                    drawLine(ink, Offset(left + g * 0.5f, top + g * 0.06f), Offset(left + g * 0.5f, top + g * 0.94f), stroke, StrokeCap.Round)
                }
            },
    )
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
