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
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.personal.HistoryMoment
import com.veyra.windows.data.personal.HistoryTimeline
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.playback.WatchProgressStore
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraScreenHeader

/**
 * "Geschiedenis" (Apple: `VeyraHistoryView`, Google TV: `HistoryScreen`): je eigen kijkbeurten per dag,
 * nieuwste dag eerst en binnen een dag de nieuwste beurt eerst. Een tik opent de film of serie; een
 * aflevering opent de serie. Werkt ook zonder Trakt, en alleen op dit apparaat.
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
) {
    val days = remember(version, history, privacy?.isLocked, privacy?.store?.state) {
        if (privacy == null) history.days()
        else history.days().mapNotNull { day ->
            val kept = day.entries.filterNot { moment ->
                privacy.isTitleHidden(moment.heading) || privacy.isTitleHidden(moment.title)
            }
            if (kept.isEmpty()) null else day.copy(entries = kept)
        }
    }
    val count = remember(days) { days.sumOf { it.entries.size } }
    var confirmClear by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(horizontal = ScreenPadding)) {
        Spacer(Modifier.height(ScreenPadding))
        val subtitle = when {
            count == 0 -> "Wat je keek, per dag"
            count == 1 -> "1 kijkbeurt"
            else -> "$count kijkbeurten"
        }
        VeyraScreenHeader("Geschiedenis", subtitle)
        Spacer(Modifier.height(18.dp))
        if (days.isEmpty()) {
            VeyraEmptyState(
                title = "Nog niets gekeken",
                message = "Wat je afspeelt komt hier per dag te staan — ook zonder Trakt, en alleen op dit apparaat.",
                modifier = Modifier.widthIn(max = 640.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = ScreenPadding),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                days.forEach { day ->
                    item(key = "day-${day.date}") {
                        Text(
                            text = HistoryTimeline.dayTitle(day.date).uppercase(),
                            color = Color.White.copy(alpha = 0.68f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.2.sp,
                            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                        )
                    }
                    items(day.entries, key = { it.id }) { moment ->
                        HistoryRow(moment = moment, onClick = {
                            HistoryTimeline.openableItem(moment)?.let(onOpenItem)
                        })
                    }
                }
                item(key = "clear-history") {
                    Spacer(Modifier.height(16.dp))
                    if (!confirmClear) {
                        VeyraChip(text = "Geschiedenis wissen", onClick = { confirmClear = true })
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Geschiedenis wissen? Dit wist de kijkbeurten, de hervatpunten en de \"bekeken\"-markering op dit apparaat en bij een gekoppelde Kronix-geschiedenis. Trakt en je mediaservers blijven ongewijzigd.",
                                color = VeyraColors.secondary,
                                fontSize = 12.sp,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                VeyraButton("Wis geschiedenis", {
                                    history.clear()
                                    progressStore.clear()
                                    onCleared()
                                    confirmClear = false
                                    onPersonalChange()
                                })
                                VeyraChip(text = "Annuleren", onClick = { confirmClear = false })
                            }
                        }
                    }
                }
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
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 760.dp)
            .clip(shape)
            .veyraCard(active = hovered && openable, radius = 12.dp)
            .hoverable(interaction, enabled = openable)
            .clickable(interactionSource = interaction, indication = null, enabled = openable, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        val glyph = when (moment.kind) {
            "movie" -> "▶"
            "episode", "series" -> "▭"
            else -> "▣"
        }
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(VeyraColors.cyan.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(glyph, color = VeyraColors.cyan, fontSize = 13.sp)
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = moment.heading,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = HistoryTimeline.detail(moment),
                color = VeyraColors.secondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (openable) {
            Text("›", color = VeyraColors.secondary, fontSize = 16.sp)
        }
    }
}
