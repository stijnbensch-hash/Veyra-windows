package com.veyra.windows.ui.screens

import com.veyra.windows.data.servers.ShelfSourceIndex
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items as railItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.home.HomeLogic
import com.veyra.windows.data.personal.FavoritesSort
import com.veyra.windows.data.personal.SavedTitle
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.TitleKey
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.CardTitleMenu
import com.veyra.windows.ui.CardTitleMenuHost
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.watchedState
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraSearchField
import com.veyra.windows.ui.VeyraSectionTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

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

private fun favSortIcon(option: FavoritesSort): ImageVector = when (option) {
    FavoritesSort.Recent -> Icons.Filled.History
    FavoritesSort.Title -> Icons.Filled.SortByAlpha
    FavoritesSort.YearNewest -> Icons.Filled.CalendarMonth
    FavoritesSort.YearOldest -> Icons.Filled.CalendarToday
    FavoritesSort.Rating -> Icons.Filled.Star
}

/** Apple's `sortChip` in `VeyraFavoritesView`: 38 hoog, 14 horizontaal, icoon 12, tekst 14. */
@Composable
private fun FavoriteSortChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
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
                else Color.White.copy(alpha = if (hovered) 0.32f else 0.18f),
                shape = shape,
            )
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = if (selected) 0.95f else 0.62f),
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = label,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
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
    watchedKeys: Set<String> = emptySet(),
    /**
     * "Verwijder uit favorieten" in het rechtsklikmenu van een favorietkaart (Apple:
     * `VeyraFavoritesView`). Haalt de titel uit de favorieten en, als ze gekoppeld zijn, uit
     * Kronix en van Trakt. `null` laat de knop weg.
     */
    onRemoveFavorite: ((CatalogItem) -> Unit)? = null,
    /** De titelacties van Apple's `VeyraTitleMenuItems` op elke favorietkaart. */
    cardMenu: CardTitleMenu? = null,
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
                // Apple's `sortChip`: losse pillen met icoon en volledige naam, 10 uit elkaar.
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FavoritesSort.entries.forEach { option ->
                        FavoriteSortChip(
                            label = option.label,
                            icon = favSortIcon(option),
                            selected = option == sort,
                            onClick = { onSortChange(option) },
                        )
                    }
                }
            }
        } else null,
        onOpenItem = onOpenItem,
        keyPrefix = "fav",
        watchedKeys = watchedKeys,
        cardMenu = cardMenu,
        onCardRemove = onRemoveFavorite,
        cardRemoveLabel = "Verwijder uit favorieten",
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
    client: TmdbClient? = null,
    watchedKeys: Set<String> = emptySet(),
    /**
     * Apple's `WatchlistView`: het volledige titelmenu (`VeyraTitleMenuItems`) plus, uit
     * `traktMarkWatchedMenu`, "Voortgang resetten" en "Markeer als (niet) bekeken" op elke kaart.
     */
    cardMenu: CardTitleMenu? = null,
    /** "Verwijderen van kijklijst" in het kaartmenu (Apple: `WatchlistView`): lokaal en mee met Kronix/Trakt. */
    onRemoveWatchlist: ((CatalogItem) -> Unit)? = null,
    /**
     * Apple's `WatchlistView.kronixMoveButtons`: alleen met Kronix als bron is de kijklijst te
     * herordenen ("Naar het begin", "Een plek naar voren", "Een plek naar achteren", "Naar het einde").
     */
    reorderEnabled: Boolean = false,
    /** De titels die van tijdstip veranderden, zodat Kronix ze met een nieuw tijdstip krijgt. */
    onReordered: ((List<SavedTitle>) -> Unit)? = null,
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
        // Apple's `WatchlistView`: onder de keuze "Films"/"Series" staat "Hier past dit bij", een rij
        // voorstellen op basis van de titels op de kijklijst zelf (`VeyraListRecommendationsRow`).
        recommendations = if (entries.isNotEmpty() && client != null) {
            {
                ListRecommendationsRow(
                    items = items.filter { it.kind == resolvedKind },
                    allItems = items,
                    client = client,
                    onOpenItem = onOpenItem,
                )
            }
        } else null,
        onOpenItem = onOpenItem,
        keyPrefix = "watch",
        watchedKeys = watchedKeys,
        cardMenu = cardMenu,
        onCardRemove = onRemoveWatchlist,
        cardRemoveLabel = "Verwijderen van kijklijst",
        // Apple's `WatchlistView` zet `traktMarkWatchedMenu(item) { Verwijderen van kijklijst }`:
        // de verwijderknop staat vóór de titelacties, anders dan op Favorieten.
        cardRemoveFirst = true,
        cardMoves = if (reorderEnabled && onReordered != null) {
            val kindSaved = entries.filter { it.isMovie == (resolvedKind == MediaKind.Movie) }
            val ids = kindSaved.map { it.id }
            val move: (String, String, Boolean) -> Unit = { id, otherId, before ->
                val changed = watchlist.move(id, otherId, before)
                if (changed.isNotEmpty()) onReordered.invoke(changed)
            }
            val movesFor: (CatalogItem) -> CardMoves? = { item ->
                val id = TitleKey.of(item)
                val index = ids.indexOf(id)
                if (index < 0 || ids.size < 2) null
                else CardMoves(
                    toStart = if (index > 0) ({ move(id, ids[0], true) }) else null,
                    up = if (index > 0) ({ move(id, ids[index - 1], true) }) else null,
                    down = if (index < ids.lastIndex) ({ move(id, ids[index + 1], false) }) else null,
                    toEnd = if (index < ids.lastIndex) ({ move(id, ids[ids.lastIndex], false) }) else null,
                )
            }
            movesFor
        } else null,
    )
}

/**
 * "Hier past dit bij" (Apple: `VeyraListRecommendationsRow` + `VeyraRecommendationService.recommendations(forList:)`):
 * voorstellen op basis van de titels in de lijst zelf, niet je hele geschiedenis. De zaadjes zijn
 * de titels met de meest voorkomende genres (maximaal vier), de voorstellen komen uit TMDB's
 * `recommendations` van die zaadjes, zonder wat al op de lijst staat. De ondertitel noemt de twee
 * genres waar de lijst het meest op leunt ("Actie en Drama"), zoals Apple's `VeyraTasteRail.railReason`.
 */
@Composable
private fun ListRecommendationsRow(
    items: List<CatalogItem>,
    allItems: List<CatalogItem>,
    client: TmdbClient,
    onOpenItem: (CatalogItem) -> Unit,
) {
    val key = remember(items) { items.map { it.key }.sorted().joinToString(",") }
    var suggestions by remember(key) { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var reason by remember(key) { mutableStateOf<String?>(null) }

    LaunchedEffect(key, client.hasToken) {
        suggestions = emptyList()
        reason = null
        if (!client.hasToken) return@LaunchedEffect
        val seedsList = items.filter { it.id > 0 }
        if (seedsList.isEmpty()) return@LaunchedEffect
        val frequency = HashMap<Int, Int>()
        seedsList.forEach { item -> item.genreIds.forEach { genre -> frequency[genre] = (frequency[genre] ?: 0) + 1 } }
        val seeds = seedsList
            .sortedByDescending { item -> item.genreIds.sumOf { frequency[it] ?: 0 } }
            .take(4)
        val topGenres = frequency.entries
            .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
            .take(2)
            .mapNotNull { (genreId, _) ->
                val kind = seeds.firstOrNull { genreId in it.genreIds }?.kind ?: items.first().kind
                HomeLogic.genreName(kind, genreId)
            }
        reason = topGenres.takeIf { it.isNotEmpty() }?.joinToString(" en ")

        val pool = try {
            coroutineScope {
                seeds.map { seed ->
                    async {
                        runCatching { client.recommendations(seed.kind, seed.id) }.getOrDefault(emptyList())
                    }
                }.awaitAll().flatten()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
        val known = allItems.map { TitleKey.of(it) }.toSet()
        val maxFrequency = frequency.values.maxOrNull() ?: 1
        val scored = pool
            .filterNot { TitleKey.of(it) in known }
            .filter { it.title.isNotBlank() }
            .distinctBy { it.key }
            .map { item ->
                val overlap = item.genreIds.sumOf { genre -> frequency[genre] ?: 0 }.toDouble() / maxFrequency
                item to overlap + (item.rating ?: 0.0) / 10.0
            }
            .sortedWith(compareByDescending<Pair<CatalogItem, Double>> { it.second }.thenBy { it.first.id })
        // Spreiding per genre, zoals Apple's `perGenreLimit` van vier: één genre vult niet de hele rij.
        val perGenre = HashMap<Int, Int>()
        val head = ArrayList<CatalogItem>()
        val tail = ArrayList<CatalogItem>()
        scored.forEach { (item, _) ->
            val genre = item.genreIds.firstOrNull()
            val count = if (genre == null) 0 else perGenre[genre] ?: 0
            if (genre == null || count < 4) {
                if (genre != null) perGenre[genre] = count + 1
                head.add(item)
            } else {
                tail.add(item)
            }
        }
        suggestions = (head + tail).take(18)
    }

    if (suggestions.isEmpty()) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        VeyraSectionTitle("Hier past dit bij", subtitle = reason)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(26.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            railItems(
                items = suggestions,
                key = { item -> "rec:${item.key}" },
            ) { item ->
                PosterCard(
                    item = item,
                    onClick = { onOpenItem(item) },
                    streamAvailable = ShelfSourceIndex.hasSource(item),
                    genre = HomeLogic.genreLabel(item.kind, item.genreIds),
                    modifier = Modifier.width(150.dp),
                )
            }
        }
    }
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

/** De vier herordeningacties van een kijklijstkaart; aan de uiteinden valt een knop weg. */
private data class CardMoves(
    val toStart: (() -> Unit)? = null,
    val up: (() -> Unit)? = null,
    val down: (() -> Unit)? = null,
    val toEnd: (() -> Unit)? = null,
)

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
    recommendations: (@Composable () -> Unit)? = null,
    onOpenItem: (CatalogItem) -> Unit,
    keyPrefix: String,
    watchedKeys: Set<String> = emptySet(),
    /** De titelacties van Apple's `VeyraTitleMenuItems` / `traktMarkWatchedMenu` op elke kaart. */
    cardMenu: CardTitleMenu? = null,
    /** Rechtsklikmenu-actie op een kaart in het raster (bijv. "Verwijder uit favorieten"). */
    onCardRemove: ((CatalogItem) -> Unit)? = null,
    cardRemoveLabel: String = "",
    /** Zet [onCardRemove] vóór de titelacties, zoals Apple's kijklijstmenu; anders erachter. */
    cardRemoveFirst: Boolean = false,
    /** Kijklijst-herordening per kaart (Apple: `WatchlistView.kronixMoveButtons`). */
    cardMoves: ((CatalogItem) -> CardMoves?)? = null,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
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
        if (recommendations != null) {
            Spacer(Modifier.height(16.dp))
            recommendations()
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
                contentPadding = PaddingValues(bottom = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                items(
                    items = items,
                    key = { item -> "$keyPrefix:${item.key}:${item.title}" },
                ) { item ->
                    val moves = cardMoves?.invoke(item)
                    CardTitleMenuHost(
                        menu = cardMenu,
                        item = item,
                        // Op Favorieten achteraan, zoals Apple's "Verwijder uit favorieten" na
                        // `VeyraTitleMenuItems` staat; op de Kijklijst vooraan (Apple's `traktMarkWatchedMenu`).
                        onDelete = onCardRemove?.let { remove -> { remove(item) } },
                        deleteLabel = cardRemoveLabel,
                        deleteFirst = cardRemoveFirst,
                        onMoveToStart = moves?.toStart,
                        onMoveUp = moves?.up,
                        onMoveDown = moves?.down,
                        onMoveToEnd = moves?.toEnd,
                    ) {
                        PosterCard(
                            item = item,
                            onClick = { onOpenItem(item) },
                            streamAvailable = ShelfSourceIndex.hasSource(item),
                            genre = HomeLogic.genreLabel(item.kind, item.genreIds),
                            watched = item.watchedState(watchedKeys),
                        )
                    }
                }
            }
        }
    }
}
