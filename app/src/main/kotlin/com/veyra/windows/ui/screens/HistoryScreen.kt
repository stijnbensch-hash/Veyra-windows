package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.personal.HistoryDay
import com.veyra.windows.data.personal.HistoryMoment
import com.veyra.windows.data.personal.HistoryTimeline
import com.veyra.windows.data.personal.JournalStore
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.playback.WatchProgressStore
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraSectionTitle

private enum class HistorySubpage { Timeline, Replay, Journal }

/**
 * "Geschiedenis" (Apple: `VeyraHistoryView`, Shared/Core/History/VeyraHistoryView.swift): je eigen
 * kijkbeurten per dag, nieuwste dag eerst en binnen een dag de nieuwste beurt eerst. Een tik opent
 * de film of serie; een aflevering opent de serie. Werkt ook zonder Trakt, en alleen op dit
 * apparaat. Boven de tijdlijn staan Apple's knoppen "Terugblik" en "Wis geschiedenis"; "Terugblik"
 * opent het jaaroverzicht met daarin het Kijkdagboek.
 */
@Composable
fun HistoryScreen(
    history: WatchHistoryStore,
    progressStore: WatchProgressStore,
    version: Int,
    onOpenItem: (CatalogItem) -> Unit,
    onPersonalChange: () -> Unit,
    onCleared: () -> Unit = {},
    privacy: PrivacyGate? = null,
    journal: JournalStore? = null,
    journalSynced: Boolean = false,
) {
    val allEvents = remember(version, history) { history.all().sortedByDescending { it.startedAt } }
    val hiddenEvents = remember(allEvents, privacy?.isLocked, privacy?.store?.state) {
        if (privacy == null) emptyList() else allEvents.filter { privacy.hidesEvent(it) }
    }
    val hiddenKeys = remember(hiddenEvents) { hiddenEvents.map { it.id }.toSet() }
    val visibleEvents = remember(allEvents, hiddenKeys) { allEvents.filter { it.id !in hiddenKeys } }
    // Apple telt de verschillende privé-titels die uit de lijst zijn weggelaten.
    val hiddenCount = remember(hiddenEvents) { hiddenEvents.map { it.contentId }.distinct().size }
    val days = remember(visibleEvents) { HistoryTimeline.days(visibleEvents) }
    val count = remember(days) { days.sumOf { it.entries.size } }
    var subpage by remember { mutableStateOf(HistorySubpage.Timeline) }
    var confirmClear by remember { mutableStateOf(false) }

    when (subpage) {
        HistorySubpage.Replay -> ReplayScreen(
            events = visibleEvents,
            journal = journal,
            onOpenJournal = { subpage = HistorySubpage.Journal },
            onBack = { subpage = HistorySubpage.Timeline },
        )
        HistorySubpage.Journal -> JournalScreen(
            events = visibleEvents,
            journal = journal,
            syncedWithKronix = journalSynced,
            onBack = { subpage = HistorySubpage.Replay },
        )
        HistorySubpage.Timeline -> HistoryTimelinePage(
            days = days,
            count = count,
            hiddenCount = hiddenCount,
            confirmClear = confirmClear,
            onConfirmClearChange = { confirmClear = it },
            onOpenReplay = { subpage = HistorySubpage.Replay },
            onOpenItem = onOpenItem,
            onClear = {
                history.clear()
                progressStore.clear()
                onCleared()
                confirmClear = false
                onPersonalChange()
            },
        )
    }
}

@Composable
private fun HistoryTimelinePage(
    days: List<HistoryDay>,
    count: Int,
    hiddenCount: Int,
    confirmClear: Boolean,
    onConfirmClearChange: (Boolean) -> Unit,
    onOpenReplay: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onClear: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                VeyraSectionTitle(
                    text = "Geschiedenis",
                    subtitle = if (count == 1) "1 kijkbeurt" else "$count kijkbeurten",
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VeyraButton(
                    text = "Terugblik",
                    onClick = onOpenReplay,
                    prominent = false,
                    icon = Icons.Filled.BarChart,
                )
                if (days.isNotEmpty()) {
                    VeyraButton(
                        text = "Wis geschiedenis",
                        onClick = { onConfirmClearChange(true) },
                        prominent = false,
                        icon = Icons.Filled.Delete,
                        destructive = true,
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        if (days.isEmpty()) {
            VeyraEmptyState(
                title = "Nog niets gekeken",
                message = "Wat je afspeelt komt hier per dag te staan -- ook zonder Trakt, en alleen op je eigen apparaten.",
                modifier = Modifier.widthIn(max = 640.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                days.forEach { day ->
                    item(key = "day-${day.date}") {
                        Text(
                            text = HistoryTimeline.dayTitle(day.date).uppercase(),
                            color = VeyraColors.secondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.2.sp,
                            modifier = Modifier.padding(top = 8.dp, bottom = 0.dp),
                        )
                    }
                    items(day.entries, key = { it.id }) { moment ->
                        HistoryRow(moment = moment, onClick = {
                            HistoryTimeline.openableItem(moment)?.let(onOpenItem)
                        })
                    }
                }
                if (hiddenCount > 0) {
                    item(key = "hidden-count") {
                        Text(
                            text = if (hiddenCount == 1) "1 privé-titel staat niet in deze lijst."
                            else "$hiddenCount privé-titels staan niet in deze lijst.",
                            color = VeyraColors.secondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
    if (confirmClear) {
        HistoryClearDialog(
            onConfirm = onClear,
            onCancel = { onConfirmClearChange(false) },
        )
    }
}

/**
 * Apple's bevestigingsvraag bij "Wis geschiedenis" (`confirmationDialog`): titel, dezelfde uitleg
 * en twee knoppen, met "Wis geschiedenis" als rode (destructieve) keuze.
 */
@Composable
private fun HistoryClearDialog(
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(20.dp))
                .veyraCard(radius = 20.dp)
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Geschiedenis wissen?",
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Dit wist de kijkbeurten, de hervatpunten en de “bekeken”-markering op dit apparaat. Trakt blijft ongewijzigd.",
                color = VeyraColors.secondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraButton(
                    text = "Wis geschiedenis",
                    onClick = onConfirm,
                    modifier = Modifier.fillMaxWidth(),
                    prominent = false,
                    destructive = true,
                )
                VeyraButton(
                    text = "Annuleer",
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth(),
                    prominent = false,
                )
            }
        }
    }
}

@Composable
private fun HistoryRow(
    moment: HistoryMoment,
    onClick: () -> Unit,
) {
    val openable = remember(moment.contentId, moment.kind) { HistoryTimeline.openableItem(moment) != null }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 760.dp)
            .clip(shape)
            .veyraCard(active = hovered && openable, radius = 16.dp)
            .hoverable(interaction, enabled = openable)
            .clickable(interactionSource = interaction, indication = null, enabled = openable, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HistoryRowMark(kind = moment.kind)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = moment.heading,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = HistoryTimeline.detail(moment),
                color = VeyraColors.secondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (openable) {
            Text("›", color = VeyraColors.secondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/**
 * Het vlak links in een geschiedenisrij (Apple: `VeyraHistoryRowMark`): even breed als hoog
 * verschillend, 82 bij 38, met het film-, tv- of uitzendicoon in een cyaan vlak van 38 bij 38 en
 * hoek 38 × 0,28. Zonder TMDB-id is er geen logo op te halen; dan staat hier altijd het icoon.
 */
@Composable
private fun HistoryRowMark(kind: String) {
    val icon: ImageVector = when (kind) {
        "movie" -> Icons.Filled.Movie
        "episode", "series" -> Icons.Filled.Tv
        "programme" -> Icons.Filled.Radio
        else -> Icons.Filled.PlayCircleOutline
    }
    Box(
        modifier = Modifier.size(width = 82.dp, height = 38.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape((38 * 0.28f).dp))
                .background(VeyraColors.cyan.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = VeyraColors.cyan,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
