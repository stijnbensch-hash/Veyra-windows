package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.home.HomeLayout
import com.veyra.windows.data.home.HomeRow
import com.veyra.windows.data.home.RowSchedule
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.VeyraButton

/**
 * Het venster "Rij bewerken…" (Apple: `VeyraRowEditSheet` in `Shared/Bento/VeyraRowEditor.swift`),
 * dat opent vanuit het rechterklikmenu van een kaart op Home (`VeyraRowEditButton`). Je verplaatst
 * de rij omhoog of omlaag, verbergt hem, of zet alle verborgen rijen in één keer terug. Bewaren
 * doet de aanroeper (`HomeLayoutStore`); `HomeCardMenu` biedt de knop alleen op rijen aan die in
 * de Home-indeling staan (`HomeRow`, niet de vaste blokken van de Now-pagina zoals de gids en
 * "Mijn rij").
 */
@Composable
fun HomeRowEditDialog(
    row: HomeRow,
    layout: HomeLayout,
    onApply: (HomeLayout) -> Unit,
    onDismiss: () -> Unit,
) = HomeRowEditDialog(row.key, row.title, layout, onApply, onDismiss)

/** Hetzelfde venster voor een eigen plank (`shelf:<id>`), die geen [HomeRow] is maar dezelfde planning kent. */
@Composable
fun HomeRowEditDialog(
    key: String,
    title: String,
    layout: HomeLayout,
    onApply: (HomeLayout) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .width(380.dp)
                .clip(shape)
                .background(VeyraColors.surface)
                .border(1.dp, VeyraFrame.resting, shape)
                .padding(20.dp)
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            RowEditChoice(
                icon = Icons.Filled.KeyboardArrowUp,
                label = "Rij omhoog",
                onClick = { onApply(layout.moveEntry(key, -1)) },
            )
            RowEditChoice(
                icon = Icons.Filled.KeyboardArrowDown,
                label = "Rij omlaag",
                onClick = { onApply(layout.moveEntry(key, 1)) },
            )
            RowEditChoice(
                icon = Icons.Filled.VisibilityOff,
                label = "Rij verbergen",
                tint = VeyraColors.red,
                onClick = {
                    onApply(layout.setVisibleKey(key, false))
                    onDismiss()
                },
            )
            // Apple: `restore` alleen als er iets te herstellen valt (`store.hasHidden`); `showAll()`
            // zet alle verborgen rijen terug en sluit het venster.
            if (layout.hidden.isNotEmpty()) {
                RowEditChoice(
                    icon = Icons.AutoMirrored.Filled.Undo,
                    label = "Verborgen rijen terugzetten",
                    onClick = {
                        onApply(layout.showAll())
                        onDismiss()
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            // Apple's `scheduleChoices` (VeyraRowEditor.swift): niets aangevinkt betekent altijd.
            val schedule = layout.scheduleFor(key)
            Text(
                text = "Tonen op (niets = altijd)",
                color = VeyraColors.secondary,
                fontSize = 12.sp,
            )
            RowSchedule.dayparts.forEach { part ->
                val selected = part in schedule.dayparts
                RowEditChoice(
                    icon = if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    label = when (part) {
                        "nacht" -> "Nacht (0–6 uur)"
                        "ochtend" -> "Ochtend (6–12 uur)"
                        "middag" -> "Middag (12–18 uur)"
                        else -> "Avond (18–24 uur)"
                    },
                    tint = if (selected) VeyraColors.cyan else Color.White,
                    onClick = {
                        val next = if (selected) schedule.copy(dayparts = schedule.dayparts - part)
                        else schedule.copy(dayparts = schedule.dayparts + part)
                        onApply(layout.setSchedule(key, next))
                    },
                )
            }
            val weekdayNames = listOf("Zondag", "Maandag", "Dinsdag", "Woensdag", "Donderdag", "Vrijdag", "Zaterdag")
            (1..7).forEach { day ->
                val selected = day in schedule.weekdays
                RowEditChoice(
                    icon = if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    label = weekdayNames[day - 1],
                    tint = if (selected) VeyraColors.cyan else Color.White,
                    onClick = {
                        val next = if (selected) schedule.copy(weekdays = schedule.weekdays - day)
                        else schedule.copy(weekdays = schedule.weekdays + day)
                        onApply(layout.setSchedule(key, next))
                    },
                )
            }
            if (schedule.isActive) {
                RowEditChoice(
                    icon = Icons.AutoMirrored.Filled.Undo,
                    label = "Altijd tonen",
                    onClick = { onApply(layout.setSchedule(key, RowSchedule())) },
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                VeyraButton(text = "Klaar", onClick = onDismiss, prominent = false)
            }
        }
    }
}

/** Eén keuze in het venster "Rij bewerken…": icoon links, tekst ernaast, zoals Apple's Form-knop. */
@Composable
private fun RowEditChoice(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = Color.White,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (hovered) Modifier.background(VeyraFrame.fill) else Modifier)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            color = tint,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
