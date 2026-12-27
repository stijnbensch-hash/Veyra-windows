package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.personal.FavoritesSort
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraScreenHeader

/**
 * Favorieten (Apple: `VeyraFavoritesView`, Google TV: `FavoritesScreen`): je eigen lijst uit Veyra zelf,
 * met de gekozen volgorde (recent, A–Z, jaartal, score). Sorteren werkt op wat al in de lijst staat,
 * zonder netwerkronde. Trakt-favorieten als tweede bron volgen met de Trakt-koppeling.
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
    SavedTitlesContent(
        title = "Favorieten",
        subtitle = when (entries.size) {
            0 -> "Je eigen favorieten"
            1 -> "1 favoriet"
            else -> "${entries.size} favorieten"
        },
        items = items,
        emptyTitle = "Nog geen favorieten",
        emptyMessage = "Zet het hart op een film of serie op de titelpagina. Hij komt hier vanzelf, ook zonder koppeling.",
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
 * series die je bewaart om later te kijken, nieuwste bovenaan, altijd op dit apparaat.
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
    SavedTitlesContent(
        title = "Kijklijst",
        subtitle = when (entries.size) {
            0 -> "Bewaard om later te kijken"
            1 -> "1 titel"
            else -> "${entries.size} titels"
        },
        items = items,
        emptyTitle = "Je kijklijst is leeg",
        emptyMessage = "Zet \"Kijklijst\" op een film of serie op de titelpagina. Hij staat dan hier, nieuwste bovenaan.",
        controls = null,
        onOpenItem = onOpenItem,
        keyPrefix = "watch",
    )
}

@Composable
private fun SavedTitlesContent(
    title: String,
    subtitle: String,
    items: List<CatalogItem>,
    emptyTitle: String,
    emptyMessage: String,
    controls: (@Composable () -> Unit)?,
    onOpenItem: (CatalogItem) -> Unit,
    keyPrefix: String,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = ScreenPadding)) {
        Spacer(Modifier.height(ScreenPadding))
        VeyraScreenHeader(title, subtitle)
        if (controls != null) {
            Spacer(Modifier.height(14.dp))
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
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = ScreenPadding),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                items(
                    items = items,
                    key = { item -> "$keyPrefix:${item.key}:${item.title}" },
                ) { item ->
                    PosterCard(item = item, onClick = { onOpenItem(item) })
                }
            }
        }
    }
}
