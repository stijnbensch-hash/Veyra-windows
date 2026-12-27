package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.trakt.TraktListRanking
import com.veyra.windows.data.trakt.TraktListSubject
import com.veyra.windows.data.trakt.TraktPublicList
import com.veyra.windows.data.trakt.TraktTitle
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.VeyraTextField
import java.text.NumberFormat

private fun TraktTitle.toCatalogItemOrNull(): CatalogItem? {
    val content = catalogContentId?.split(':') ?: return null
    val id = content.lastOrNull()?.toIntOrNull()?.takeIf { it > 0 } ?: return null
    return CatalogItem(
        id = id,
        kind = if (isMovie) MediaKind.Movie else MediaKind.Series,
        title = title,
        overview = "",
        posterPath = null,
        backdropPath = null,
        year = year?.toString(),
        rating = null,
    )
}

private fun countText(count: Int): String = NumberFormat.getIntegerInstance().format(count)

private fun listCountText(count: Int): String = if (count == 1) "1 lijst" else "$count lijsten"

/**
 * "Op Trakt-lijsten" op de titelpagina (Apple: `TraktListsRow`): de openbare lijsten van andere
 * kijkers die deze titel bevatten, met de meest gelikete vooraan en "Alles bekijken" voor de rest.
 * Alleen zichtbaar als Trakt ingesteld en gekoppeld is; zonder resultaat blijft de sectie weg.
 */
@Composable
fun TraktListsSection(
    item: CatalogItem,
    trakt: TraktController?,
    onOpenItem: (CatalogItem) -> Unit,
) {
    if (trakt == null || !trakt.linked || !trakt.configured) return
    val subject = remember(item.key, item.kind, item.imdbId, item.id) {
        if (item.kind != MediaKind.Movie && item.kind != MediaKind.Series) return@remember null
        val tmdb = item.id.toLong().takeIf { it > 0 }
        val imdb = item.imdbId?.trim()?.takeIf { it.isNotEmpty() }
        if (tmdb == null && imdb == null) null else TraktListSubject(item.kind == MediaKind.Movie, imdb, tmdb)
    } ?: return

    var lists by remember(subject.key) { mutableStateOf<List<TraktPublicList>?>(null) }
    var loaded by remember(subject.key) { mutableStateOf(false) }
    var openList by remember(subject.key) { mutableStateOf<TraktPublicList?>(null) }
    var overview by remember(subject.key) { mutableStateOf(false) }

    LaunchedEffect(subject.key, trakt.linked) {
        lists = trakt.publicLists(subject)
        loaded = true
    }

    val all = lists.orEmpty()
    if (loaded && all.isEmpty()) return

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            VeyraSectionTitle("Op Trakt-lijsten")
            if (all.isNotEmpty()) {
                Text(
                    text = listCountText(all.size),
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
        }
        if (!loaded) {
            VeyraLoading("Lijsten zoeken…", Modifier.fillMaxWidth().height(110.dp))
        } else {
            val rail = all.take(TraktListRanking.LIMIT)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rail.forEachIndexed { index, list ->
                    TraktListCard(list = list, rank = index + 1, width = 236.dp) { openList = list }
                }
                if (all.size > TraktListRanking.LIMIT) {
                    TraktListOverviewCard(count = all.size, width = 236.dp) { overview = true }
                }
            }
        }
    }

    openList?.let { list ->
        TraktPublicListDialog(
            list = list,
            trakt = trakt,
            onOpenItem = onOpenItem,
            onDismiss = { openList = null },
        )
    }
    if (overview) {
        TraktPublicListsDialog(
            lists = all,
            title = item.title,
            onPick = { list ->
                overview = false
                openList = list
            },
            onDismiss = { overview = false },
        )
    }
}

@Composable
private fun TraktListCard(
    list: TraktPublicList,
    rank: Int?,
    width: Dp,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(
        modifier = Modifier
            .width(width)
            .height(178.dp)
            .clip(RoundedCornerShape(16.dp))
            .veyraCard(active = hovered, radius = 16.dp)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Lijst", color = VeyraColors.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (rank != null) {
                Text(
                    text = "#$rank",
                    color = VeyraColors.cyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(VeyraColors.cyan.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = list.name,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        list.summary?.let { summary ->
            Spacer(Modifier.height(5.dp))
            Text(
                text = summary,
                color = Color.White.copy(alpha = 0.66f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            list.itemCount?.takeIf { it > 0 }?.let { count ->
                Text("${countText(count)} titels", color = Color.White.copy(alpha = 0.78f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
            list.likes?.takeIf { it > 0 }?.let { likes ->
                Text("${countText(likes)} likes", color = Color.White.copy(alpha = 0.78f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.weight(1f))
            list.owner?.takeIf { it.isNotEmpty() }?.let { owner ->
                Text(
                    text = "@$owner",
                    color = VeyraColors.ice.copy(alpha = 0.62f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TraktListOverviewCard(count: Int, width: Dp, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(
        modifier = Modifier
            .width(width)
            .height(178.dp)
            .clip(RoundedCornerShape(16.dp))
            .veyraCard(active = hovered, radius = 16.dp)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Alle", color = VeyraColors.cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("Alles bekijken", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            text = listCountText(count),
            color = Color.White.copy(alpha = 0.62f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun TraktPublicListDialog(
    list: TraktPublicList,
    trakt: TraktController,
    onOpenItem: (CatalogItem) -> Unit,
    onDismiss: () -> Unit,
) {
    var items by remember(list.id) { mutableStateOf<List<TraktTitle>?>(null) }
    var filter by remember(list.id) { mutableStateOf("") }
    LaunchedEffect(list.id) { items = trakt.publicListItems(list) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(640.dp)
                .heightIn(max = 680.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF0B141D))
                .border(0.5.dp, VeyraColors.cyan.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(list.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    list.summary?.let { summary ->
                        Spacer(Modifier.height(4.dp))
                        Text(summary, color = Color.White.copy(alpha = 0.64f), fontSize = 13.sp, lineHeight = 18.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = listOfNotNull(
                            list.itemCount?.takeIf { it > 0 }?.let { "${countText(it)} titels" },
                            list.likes?.takeIf { it > 0 }?.let { "${countText(it)} likes" },
                            list.owner?.takeIf { it.isNotEmpty() }?.let { "@$it" },
                        ).joinToString(" · "),
                        color = VeyraColors.ice.copy(alpha = 0.62f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                VeyraButton("Sluiten", onDismiss)
            }
            Spacer(Modifier.height(12.dp))
            VeyraTextField(
                value = filter,
                onValueChange = { filter = it.take(80) },
                placeholder = "Zoek in deze lijst",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            val loaded = items
            when {
                loaded == null -> VeyraLoading("Lijst laden…", Modifier.fillMaxWidth().height(140.dp))
                loaded.isEmpty() -> Text(
                    text = "Deze lijst is leeg of niet meer beschikbaar.",
                    color = VeyraColors.secondary,
                    fontSize = 13.sp,
                )
                else -> {
                    val query = filter.trim().lowercase()
                    val visible = if (query.isEmpty()) loaded else loaded.filter {
                        it.title.lowercase().contains(query) || it.year?.toString()?.contains(query) == true
                    }
                    if (visible.isEmpty()) {
                        Text(
                            text = "Geen treffers voor \"$filter\" in deze lijst.",
                            color = VeyraColors.secondary,
                            fontSize = 13.sp,
                        )
                    } else {
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            visible.forEach { entry ->
                                TraktPublicListRow(entry) {
                                    entry.toCatalogItemOrNull()?.let { item ->
                                        onDismiss()
                                        onOpenItem(item)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TraktPublicListRow(entry: TraktTitle, onOpen: () -> Unit) {
    val openable = entry.toCatalogItemOrNull() != null
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .veyraCard(radius = 12.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(
                    when (entry.kind) {
                        "movie" -> "Film"
                        "show" -> "Serie"
                        else -> "Aflevering"
                    },
                    entry.code ?: entry.episodeTitle,
                    entry.year?.toString(),
                ).joinToString(" · "),
                color = VeyraColors.secondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (openable) VeyraButton("Openen", onOpen)
    }
}

@Composable
private fun TraktPublicListsDialog(
    lists: List<TraktPublicList>,
    title: String,
    onPick: (TraktPublicList) -> Unit,
    onDismiss: () -> Unit,
) {
    var filter by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(640.dp)
                .heightIn(max = 680.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF0B141D))
                .border(0.5.dp, VeyraColors.cyan.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Op Trakt-lijsten", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Lijsten met $title · ${listCountText(lists.size)}",
                        color = VeyraColors.secondary,
                        fontSize = 12.sp,
                    )
                }
                VeyraButton("Sluiten", onDismiss)
            }
            Spacer(Modifier.height(12.dp))
            VeyraTextField(
                value = filter,
                onValueChange = { filter = it.take(80) },
                placeholder = "Zoek op naam, maker of omschrijving",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            val query = filter.trim().lowercase()
            val visible = if (query.isEmpty()) lists else lists.filter { list ->
                list.name.lowercase().contains(query) ||
                    list.owner.orEmpty().lowercase().contains(query) ||
                    list.summary.orEmpty().lowercase().contains(query)
            }
            if (visible.isEmpty()) {
                Text(
                    text = "Geen lijsten gevonden voor \"$filter\".",
                    color = VeyraColors.secondary,
                    fontSize = 13.sp,
                )
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    visible.forEachIndexed { index, list ->
                        val interaction = remember(list.id) { MutableInteractionSource() }
                        val hovered by interaction.collectIsHoveredAsState()
                        val shape = RoundedCornerShape(12.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .veyraCard(active = hovered, radius = 12.dp)
                                .hoverable(interaction)
                                .clickable(interactionSource = interaction, indication = null) { onPick(list) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "#${index + 1}",
                                    color = VeyraColors.cyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = list.name,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            list.summary?.let { summary ->
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = summary,
                                    color = Color.White.copy(alpha = 0.64f),
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = listOfNotNull(
                                    list.itemCount?.takeIf { it > 0 }?.let { "${countText(it)} titels" },
                                    list.likes?.takeIf { it > 0 }?.let { "${countText(it)} likes" },
                                    list.owner?.takeIf { it.isNotEmpty() }?.let { "@$it" },
                                ).joinToString(" · "),
                                color = VeyraColors.ice.copy(alpha = 0.62f),
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
