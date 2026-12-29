package com.veyra.windows.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.veyra.windows.data.personal.JournalEntry
import com.veyra.windows.data.personal.JournalLogic
import com.veyra.windows.data.personal.JournalNote
import com.veyra.windows.data.personal.JournalStore
import com.veyra.windows.data.personal.Replay
import com.veyra.windows.data.personal.ReplaySummary
import com.veyra.windows.data.personal.WatchEvent
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.VeyraTextField

/**
 * "Terugblik" (Apple: `VeyraReplayView`, Shared/Core/History/VeyraReplayView.swift): wat je in een
 * jaar keek, in dezelfde gegroepeerde vorm als Apple's `VeyraForm`: eerst het Kijkdagboek, dan de
 * jaarkiezer (bij meer dan één jaar), de cijfers, de maanden en de meest gekeken series.
 */
@Composable
fun ReplayScreen(
    events: List<WatchEvent>,
    journal: JournalStore?,
    onOpenJournal: () -> Unit,
    onBack: () -> Unit,
) {
    val years = remember(events) { Replay.years(events) }
    var pickedYear by remember(events) { mutableStateOf<Int?>(null) }
    val shown = pickedYear ?: years.firstOrNull()
    val summary = remember(events, shown) {
        shown?.let { Replay.summary(events, it) } ?: ReplaySummary()
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(16.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            VeyraBackButton(onBack)
            VeyraSectionTitle("Terugblik")
        }
        Spacer(Modifier.height(18.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 760.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            FormSection {
                LinkRow(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    title = "Kijkdagboek",
                    onClick = onOpenJournal,
                )
            }
            if (years.size > 1) {
                FormSection {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        years.forEach { year ->
                            VeyraChip(
                                text = year.toString(),
                                selected = year == shown,
                                onClick = { pickedYear = year },
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    InfoRow("Jaar", shown?.toString().orEmpty())
                }
            }
            if (summary.isEmpty) {
                FormSection(header = shown?.toString().orEmpty()) {
                    Text(
                        text = "Nog niets gekeken in dit jaar.",
                        color = VeyraColors.secondary,
                        fontSize = 14.sp,
                    )
                }
            } else {
                FormSection(
                    header = shown?.toString().orEmpty(),
                    footer = "Alleen op dit toestel uitgerekend uit je eigen kijkgeschiedenis.",
                ) {
                    InfoRow("Gekeken tijd", "${summary.hours} uur")
                    InfoRow("Films gezien", summary.movies.toString())
                    InfoRow("Afleveringen gezien", summary.episodes.toString())
                    if (summary.watchedDays > 0) InfoRow("Dagen gekeken", summary.watchedDays.toString())
                    if (summary.longestStreak > 1) InfoRow("Langste reeks", "${summary.longestStreak} dagen")
                    summary.busiestWeekday?.let { InfoRow("Drukste dag van de week", Replay.weekdayName(it)) }
                    summary.longestDay?.let { InfoRow("Langste kijkdag", Replay.longestDayTitle(it)) }
                }
                if (summary.months.isNotEmpty()) {
                    FormSection(header = "Per maand") {
                        summary.months.toSortedMap().forEach { (month, seconds) ->
                            InfoRow(Replay.monthName(month), "${Replay.hoursOf(seconds)} uur")
                        }
                    }
                }
                if (summary.topShows.isNotEmpty()) {
                    FormSection(header = "Meest gekeken series") {
                        summary.topShows.forEach { show ->
                            InfoRow(show.title, "${show.episodes} afleveringen")
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * "Kijkdagboek" (Apple: `VeyraJournalView`): je recente titels met je eigen notitie eronder. Een
 * tik opent de notitie-editor; bewaren schrijft naar `journal.json`.
 */
@Composable
fun JournalScreen(
    events: List<WatchEvent>,
    journal: JournalStore?,
    syncedWithKronix: Boolean = false,
    onBack: () -> Unit,
) {
    var version by remember { mutableIntStateOf(0) }
    val revision = journal?.revision ?: 0
    val notes = remember(version, revision, journal) { journal?.notes().orEmpty() }
    val entries = remember(events, notes) { JournalLogic.entries(events, notes) }
    var editing by remember { mutableStateOf<JournalEntry?>(null) }
    val target = editing
    if (target != null && journal != null) {
        JournalEditorPage(
            entry = target,
            journal = journal,
            onSaved = {
                version++
                editing = null
            },
            onBack = { editing = null },
        )
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(16.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            VeyraBackButton(onBack)
            VeyraSectionTitle("Kijkdagboek")
        }
        Spacer(Modifier.height(18.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 760.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            FormSection(
                footer = if (syncedWithKronix) {
                    "Je notities gaan via Kronix mee naar je andere apparaten."
                } else {
                    "Je notities blijven op dit toestel."
                },
            ) {
                if (entries.isEmpty()) {
                    Text(
                        text = "Nog niets gekeken.",
                        color = VeyraColors.secondary,
                        fontSize = 14.sp,
                    )
                } else {
                    entries.forEach { entry ->
                        JournalRow(
                            entry = entry,
                            note = notes[entry.id],
                            onClick = { editing = entry },
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun JournalRow(
    entry: JournalEntry,
    note: JournalNote?,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = entry.title,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = if (hovered) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (note != null) {
            Text(
                text = note.text,
                color = VeyraColors.secondary,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun JournalEditorPage(
    entry: JournalEntry,
    journal: JournalStore,
    onSaved: () -> Unit,
    onBack: () -> Unit,
) {
    var text by remember(entry.id) { mutableStateOf(journal.note(entry.id)?.text.orEmpty()) }
    var failed by remember(entry.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(16.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            VeyraBackButton(onBack)
            VeyraSectionTitle(entry.title)
        }
        Spacer(Modifier.height(18.dp))
        Column(
            modifier = Modifier.widthIn(max = 760.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VeyraTextField(
                value = text,
                onValueChange = {
                    text = it.take(JournalStore.MAX_LENGTH)
                    failed = false
                },
                placeholder = "Je notitie",
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                minLines = 4,
            )
            if (failed) {
                Text(
                    text = "De notitie kon niet worden opgeslagen.",
                    color = VeyraColors.red,
                    fontSize = 13.sp,
                )
            }
            VeyraButton(
                text = "Bewaar",
                onClick = {
                    if (journal.set(entry.id, text, entry.title)) onSaved() else failed = true
                },
            )
        }
    }
}

/**
 * De notitieknop op de titelpagina (Apple: `VeyraJournalButton`): een klein venster met de notitie
 * bij deze film of serie. "Bewaar" schrijft en sluit; "Sluiten" sluit zonder te schrijven.
 */
@Composable
fun JournalEditorDialog(
    journal: JournalStore,
    key: String,
    title: String,
    onSaved: () -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(key) { mutableStateOf(journal.note(key)?.text.orEmpty()) }
    var failed by remember(key) { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(480.dp)
                .clip(RoundedCornerShape(20.dp))
                .veyraCard(radius = 20.dp)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            VeyraTextField(
                value = text,
                onValueChange = {
                    text = it.take(JournalStore.MAX_LENGTH)
                    failed = false
                },
                placeholder = "Je notitie",
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                minLines = 4,
            )
            if (failed) {
                Text(
                    text = "De notitie kon niet worden opgeslagen.",
                    color = VeyraColors.red,
                    fontSize = 13.sp,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VeyraButton(
                    text = "Bewaar",
                    onClick = {
                        if (journal.set(key, text, title)) {
                            onSaved()
                            onDismiss()
                        } else {
                            failed = true
                        }
                    },
                )
                VeyraButton(text = "Sluiten", onClick = onDismiss, prominent = false)
            }
        }
    }
}

/** Eén gegroepeerd onderdeel zoals Apple's `Section` in `VeyraForm`: kop erboven, voet eronder. */
@Composable
private fun FormSection(
    header: String = "",
    footer: String = "",
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (header.isNotBlank()) {
            Text(
                text = header,
                color = VeyraColors.secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .veyraCard(radius = 16.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            content()
        }
        if (footer.isNotBlank()) {
            Text(
                text = footer,
                color = VeyraColors.faint,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }
}

/** Een regel met links de naam en rechts de waarde in het secundaire grijs. */
@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            color = VeyraColors.secondary,
            fontSize = 14.sp,
            maxLines = 1,
        )
    }
}

/** Een sprongregel met icoon, titel en chevron, zoals Apple's `NavigationLink` in een `Form`. */
@Composable
private fun LinkRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (hovered) VeyraColors.cyan else Color.White,
            modifier = Modifier.width(20.dp).height(20.dp),
        )
        Text(
            text = title,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = VeyraColors.secondary,
            modifier = Modifier.width(18.dp).height(18.dp),
        )
    }
}
