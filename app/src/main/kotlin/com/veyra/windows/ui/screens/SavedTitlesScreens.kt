package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.home.HomeLogic
import com.veyra.windows.data.personal.FavoritesSort
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraSearchField
import com.veyra.windows.ui.VeyraSectionTitle

/** De zoekregel binnen je eigen lijsten (Apple: `VeyraListSearch.fields` op titel, jaar en genre). */
internal fun filterSavedTitles(items: List<CatalogItem>, query: String): List<CatalogItem> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return items
    return items.filter { item ->
        listOf(
            item.title,
            item.year.orEmpty(),
            HomeLogic.genreLabel(item.kind, item.genreIds),
        ).any { it.lowercase().contains(q) }
    }
}

/**
 * Favorieten (Apple: `VeyraFavoritesView`, Google TV: `FavoritesScreen`): je eigen lijst uit Veyra zelf,
 * met zoeken, de gekozen volgorde (recent, A–Z, jaartal, score) en hetzelfde posterraster als Films en
 * Series. Sorteren werkt op wat al in de lijst staat, zonder netwerkronde.
 */
@Composable
fun FavoritesScreen(
    favorites: SavedTitlesStore,
    sort: FavoritesSort,
    onSortChange: (FavoritesSort) -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    version: Int,
    privacy: PrivacyGate? = null,
) {
    val entries = remember(version, favorites, privacy?.isLocked, privacy?.store?.state) {
        PrivacyFilter.visibleSaved(favorites.all(), privacy)
    }
    val items = remember(entries, sort) { sort.sorted(entries.map { it.toCatalogItem() }) }
    var query by remember { mutableStateOf("") }
    val visible = remember(items, query) { filterSavedTitles(items, query) }
    SavedTitlesContent(
        title = "Favorieten",
        subtitle = when (entries.size) {
            0 -> "Je eigen favorieten"
            1 -> "1 favoriet"
            else -> "${entries.size} favorieten"
        },
        total = entries.size,
        query = query,
        onQueryChange = { query = it },
        searchPlaceholder = "Zoek in je favorieten",
        items = visible,
        emptyTitle = if (entries.isEmpty()) "Nog geen favorieten" else "Niets gevonden",
        emptyMessage = if (entries.isEmpty()) {
            "Zet het hart op een film of serie op de titelpagina. Hij komt hier vanzelf, ook zonder koppeling."
        } else {
            "Geen favoriet past bij “${query.trim()}”."
        },
        controls = if (entries.size > 1) {
            {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FavoritesSort.entries.forEach { option ->
                        VeyraChip(
                            text = option.label,
                            selected = option == sort,
                            onClick = { onSortChange(option) },
                        )
                    }
                }
            }
        } else null,
        onOpenItem = onOpenItem,
        keyPrefix = "fav",
    )
}

/**
 * Kijklijst (Apple: `VeyraTitleWatchlist` + `WatchlistView`, Google TV: `WatchlistScreen`): films en
 * series die je bewaart om later te kijken, nieuwste bovenaan, altijd op dit apparaat. Met de knoppen
 * "Films"/"Series" wissel je tussen de twee soorten, zoals in Apple's WatchlistView.
 */
@Composable
fun WatchlistScreen(
    watchlist: SavedTitlesStore,
    onOpenItem: (CatalogItem) -> Unit,
    version: Int,
    privacy: PrivacyGate? = null,
) {
    val entries = remember(version, watchlist, privacy?.isLocked, privacy?.store?.state) {
        PrivacyFilter.visibleSaved(watchlist.all(), privacy)
    }
    val items = remember(entries) { entries.map { it.toCatalogItem() } }
    var query by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(MediaKind.Movie) }
    val movieCount = items.count { it.kind == MediaKind.Movie }
    val seriesCount = items.count { it.kind == MediaKind.Series }
    val resolvedKind = when {
        kind == MediaKind.Movie && movieCount == 0 && seriesCount > 0 -> MediaKind.Series
        kind == MediaKind.Series && seriesCount == 0 && movieCount > 0 -> MediaKind.Movie
        else -> kind
    }
    val visible = remember(items, query, resolvedKind) {
        filterSavedTitles(items, query).filter { it.kind == resolvedKind }
    }
    SavedTitlesContent(
        title = "Kijklijst",
        subtitle = when (entries.size) {
            0 -> "Bewaard om later te kijken"
            1 -> "1 titel"
            else -> "${entries.size} titels"
        },
        total = entries.size,
        query = query,
        onQueryChange = { query = it },
        searchPlaceholder = "Zoek in je kijklijst",
        items = visible,
        emptyTitle = if (entries.isEmpty()) "Je kijklijst is leeg" else "Niets gevonden",
        emptyMessage = if (entries.isEmpty()) {
            "Zet \"Kijklijst\" op een film of serie op de titelpagina. Hij staat dan hier, nieuwste bovenaan."
        } else {
            "Geen titel past bij “${query.trim()}”."
        },
        controls = if (entries.isNotEmpty()) {
            {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SavedKindButton("Films", movieCount, resolvedKind == MediaKind.Movie) { kind = MediaKind.Movie }
                    SavedKindButton("Series", seriesCount, resolvedKind == MediaKind.Series) { kind = MediaKind.Series }
                }
            }
        } else null,
        onOpenItem = onOpenItem,
        keyPrefix = "watch",
    )
}

/**
 * De "Films"/"Series"-knop van de Kijklijst zoals Apple's `WatchlistView.kindButton`: capsule met
 * het aantal ernaast, gekozen in het cyaan→rode verloop met een ijsblauw kader, anders een dun wit
 * kader. Een lege soort blijft zichtbaar maar is niet te kiezen.
 */
@Composable
private fun SavedKindButton(
    title: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val enabled = count > 0
    val shape = RoundedCornerShape(50)
    val fill: Brush = if (selected) {
        Brush.horizontalGradient(
            listOf(
                VeyraColors.cyan.copy(alpha = 0.28f),
                VeyraColors.cyan.copy(alpha = 0.10f),
                VeyraColors.red.copy(alpha = 0.12f),
            ),
        )
    } else {
        Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
    }
    Row(
        modifier = Modifier
            .height(38.dp)
            .clip(shape)
            .background(fill, shape)
            .border(
                width = 1.dp,
                color = if (selected) VeyraColors.ice.copy(alpha = 0.40f)
                else Color.White.copy(alpha = if (hovered && enabled) 0.32f else 0.18f),
                shape = shape,
            )
            .hoverable(interaction, enabled = enabled)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            color = Color.White.copy(alpha = if (enabled) 1f else 0.4f),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Text(
            text = count.toString(),
            color = Color.White.copy(alpha = if (enabled) 0.6f else 0.25f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun SavedTitlesContent(
    title: String,
    subtitle: String,
    total: Int,
    query: String,
    onQueryChange: (String) -> Unit,
    searchPlaceholder: String,
    items: List<CatalogItem>,
    emptyTitle: String,
    emptyMessage: String,
    controls: (@Composable () -> Unit)?,
    onOpenItem: (CatalogItem) -> Unit,
    keyPrefix: String,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = ScreenPadding)) {
        Spacer(Modifier.height(24.dp))
        VeyraSectionTitle(title, subtitle = subtitle)
        if (total > 0) {
            Spacer(Modifier.height(12.dp))
            VeyraSearchField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = searchPlaceholder,
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
            )
        }
        if (controls != null) {
            Spacer(Modifier.height(12.dp))
            controls()
        }
        Spacer(Modifier.height(18.dp))
        if (items.isEmpty()) {
            VeyraEmptyState(
                title = emptyTitle,
                message = emptyMessage,
                modifier = Modifier.widthIn(max = 640.dp),
            )
        } else {
            // Apple's `VeyraPosterMetrics` (Mac: regular): poster 192, kolomafstand 26, rijafstand 22.
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 192.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = ScreenPadding),
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                items(
                    items = items,
                    key = { item -> "$keyPrefix:${item.key}:${item.title}" },
                ) { item ->
                    PosterCard(
                        item = item,
                        onClick = { onOpenItem(item) },
                        genre = HomeLogic.genreLabel(item.kind, item.genreIds),
                    )
                }
            }
        }
    }
}
