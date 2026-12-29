package com.veyra.windows.ui.screens

import com.veyra.windows.data.servers.ShelfSourceIndex
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.home.HomeLogic
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.search.SearchHistoryStore
import com.veyra.windows.data.search.SearchKind
import com.veyra.windows.data.search.SearchLogic
import com.veyra.windows.data.search.SearchRanking
import com.veyra.windows.data.search.SearchTypo
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.watchedState
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraSearchField
import com.veyra.windows.ui.VeyraSectionTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed interface SearchLoad {
    object Idle : SearchLoad
    object Loading : SearchLoad
    data class Ready(
        val items: List<CatalogItem>,
        val page: Int,
        val totalPages: Int,
        val loadingMore: Boolean = false,
        /** De tekst waarmee gezocht is; kan afwijken van wat je typte bij een tikfout ("breaking bad"). */
        val query: String = "",
        /** De verbeterde schrijfwijze als de tikfout hersteld is (Apple's `correctedQuery`). */
        val correctedQuery: String? = null,
    ) : SearchLoad

    data class Failed(val message: String) : SearchLoad
}

/**
 * Zoeken zoals Apple's SearchView: een zoekbalk bovenaan, je recente zoekopdrachten zolang het
 * veld leeg is, en resultaten uit TMDB's `search/multi` met de knoppen "Films (n)"/"Series (n)"
 * waaruit je één raster tegelijk kiest. Het raster gebruikt Apple's postermaten (192, kolom 26,
 * rij 22) en vraagt de volgende pagina pas wanneer de voet in beeld komt, zoals Apple's
 * `loadMoreIfNeeded`.
 */
@Composable
fun SearchScreen(
    client: TmdbClient,
    onOpenSettings: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    privacy: PrivacyGate? = null,
    history: SearchHistoryStore? = null,
    watchedKeys: Set<String> = emptySet(),
) {
    var query by remember { mutableStateOf("") }
    var state by remember(client) { mutableStateOf<SearchLoad>(SearchLoad.Idle) }
    var kind by remember { mutableStateOf(SearchKind.Films) }
    var recent by remember { mutableStateOf(history?.load().orEmpty()) }
    val scope = rememberCoroutineScope()

    val trimmed = query.trim()

    LaunchedEffect(query, client) {
        if (!client.hasToken || trimmed.length < SearchLogic.MIN_QUERY_LENGTH) {
            state = SearchLoad.Idle
            return@LaunchedEffect
        }
        delay(350)
        state = SearchLoad.Loading
        state = try {
            val result = client.searchPage(trimmed, 1)
            var ready = SearchLoad.Ready(
                SearchRanking.ranked(result.items, trimmed, watchedKeys),
                result.page,
                result.totalPages,
                query = trimmed,
            )
            // Apple's `VeyraSearchService` + `VeyraSearchTypo`: een tikfout geeft bij TMDB niets of
            // een handvol titels waar je woorden niet in staan. Zoek dan de varianten en verbeter.
            if (SearchTypo.looksWrong(result.items.map { it.title }, trimmed)) {
                val variants = SearchTypo.variants(trimmed)
                if (variants.isNotEmpty()) {
                    val known = coroutineScope {
                        variants.map { variant ->
                            async { runCatching { client.searchPage(variant, 1).items }.getOrDefault(emptyList()) }
                        }.awaitAll()
                    }.flatten().flatMap { item -> listOf(item.title) }
                        .map { SearchTypo.Known(it) }
                    val better = SearchTypo.correction(trimmed, known)
                    if (better != null) {
                        val found = runCatching { client.searchPage(better, 1) }.getOrNull()
                        if (found != null && found.items.isNotEmpty()) {
                            ready = SearchLoad.Ready(
                                items = SearchRanking.ranked(found.items, better, watchedKeys),
                                page = found.page,
                                totalPages = found.totalPages,
                                query = better,
                                correctedQuery = better,
                            )
                        }
                    }
                }
            }
            ready
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            SearchLoad.Failed(error.message ?: "Zoeken lukte niet.")
        }
    }

    // Zoals Apple's VeyraSearchHistory: pas onthouden als de zoekopdracht even stilstaat en resultaten gaf.
    LaunchedEffect(state, trimmed) {
        val current = state as? SearchLoad.Ready ?: return@LaunchedEffect
        if (current.items.isNotEmpty() && trimmed.length >= SearchLogic.HISTORY_MIN_LENGTH && history != null) {
            delay(1500)
            recent = history.record(trimmed)
        }
    }

    val loadMore: () -> Unit = {
        val current = state as? SearchLoad.Ready
        if (current != null && !current.loadingMore && current.page < current.totalPages) {
            state = current.copy(loadingMore = true)
            scope.launch {
                try {
                    val next = client.searchPage(current.query.ifEmpty { trimmed }, current.page + 1)
                    val latest = state as? SearchLoad.Ready ?: current
                    state = latest.copy(
                        items = SearchRanking.ranked(
                            (latest.items + next.items).distinctBy { it.key },
                            current.query.ifEmpty { trimmed },
                            watchedKeys,
                        ),
                        page = next.page,
                        totalPages = next.totalPages,
                        loadingMore = false,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    // Stil negeren: de eerste pagina resultaten blijven gewoon zichtbaar.
                    val latest = state as? SearchLoad.Ready ?: current
                    state = latest.copy(loadingMore = false)
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(24.dp))
        VeyraSectionTitle(text = "Zoeken")
        Spacer(Modifier.height(24.dp))
        if (!client.hasToken) {
            VeyraEmptyState(
                title = "Verbind TMDB",
                message = "Zoeken in TMDB werkt zodra je je TMDB API Read Access Token in Instellingen hebt gezet.",
                modifier = Modifier.widthIn(max = 640.dp),
            ) {
                VeyraButton("Naar Instellingen", onOpenSettings)
            }
            return
        }
        VeyraSearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Zoek films, series en muziekvideo's",
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
        )
        Spacer(Modifier.height(24.dp))

        if (trimmed.isEmpty()) {
            if (recent.isNotEmpty()) {
                RecentSearches(
                    items = recent,
                    onPick = { query = it },
                    onClear = {
                        history?.clear()
                        recent = emptyList()
                    },
                )
            } else {
                Text(
                    text = "Typ minstens twee letters om te zoeken.",
                    color = VeyraColors.secondary,
                    fontSize = 14.sp,
                )
            }
            return
        }
        if (trimmed.length < SearchLogic.MIN_QUERY_LENGTH) {
            Text(
                text = "Typ minstens twee letters.",
                color = VeyraColors.secondary,
                fontSize = 14.sp,
            )
            return
        }

        when (val current = state) {
            SearchLoad.Idle, SearchLoad.Loading -> VeyraLoading("Zoeken…")
            is SearchLoad.Failed -> VeyraEmptyState(
                title = "Zoeken lukte niet",
                message = current.message,
                modifier = Modifier.widthIn(max = 640.dp),
            )
            is SearchLoad.Ready -> {
                val visible = PrivacyFilter.visibleCatalog(current.items, privacy)
                if (visible.isEmpty()) {
                    Text(
                        text = "Geen resultaten voor “$trimmed”.",
                        color = VeyraColors.secondary,
                        fontSize = 14.sp,
                    )
                } else {
                    // Apple's `correctedQuery`: laat zien waarop echt gezocht is.
                    if (current.correctedQuery != null) {
                        Text(
                            text = "Gezocht op “${current.correctedQuery}”.",
                            color = VeyraColors.secondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(bottom = 12.dp),
                        )
                    }
                    val movieCount = SearchLogic.movieCount(visible)
                    val seriesCount = SearchLogic.seriesCount(visible)
                    val selectedKind = SearchKind.resolved(kind, movieCount, seriesCount)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SearchKind.entries.forEach { entry ->
                            val count = if (entry == SearchKind.Films) movieCount else seriesCount
                            VeyraChip(
                                text = entry.title(count),
                                selected = selectedKind == entry,
                                enabled = count > 0,
                                onClick = { kind = entry },
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                    val shown = SearchLogic.forKind(visible, selectedKind)
                    LazyVerticalGrid(
                        // Apple's VeyraPosterMetrics (regulier: 192, kolomafstand 26, rijafstand 22).
                        columns = GridCells.Adaptive(minSize = 192.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(26.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        items(items = shown, key = { it.key }) { item ->
                            PosterCard(
                                item = item,
                                onClick = { onOpenItem(item) },
                                streamAvailable = ShelfSourceIndex.hasSource(item),
                                genre = HomeLogic.genreLabel(item.kind, item.genreIds),
                                watched = item.watchedState(watchedKeys),
                            )
                        }
                        if (current.page < current.totalPages) {
                            item(key = "load-more", span = { GridItemSpan(maxLineSpan) }) {
                                LaunchedEffect(current.page) { loadMore() }
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "RECENT" met de laatste zoekopdrachten, zoals Apple's `VeyraSearchRecentSection`. */
@Composable
private fun RecentSearches(
    items: List<String>,
    onPick: (String) -> Unit,
    onClear: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "RECENT",
                color = VeyraColors.cyan,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 2.sp,
                modifier = Modifier.weight(1f),
            )
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            Text(
                text = "Wis",
                color = if (hovered) VeyraColors.ice else VeyraColors.secondary,
                fontSize = 14.sp,
                modifier = Modifier
                    .hoverable(interaction)
                    .clickable(interactionSource = interaction, indication = null, onClick = onClear)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        items.take(SearchLogic.HISTORY_VISIBLE).forEach { entry ->
            val interaction = remember(entry) { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            val shape = RoundedCornerShape(14.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .clip(shape)
                    .background(Color.White.copy(alpha = if (hovered) 0.11f else 0.07f), shape)
                    .hoverable(interaction)
                    .clickable(interactionSource = interaction, indication = null) { onPick(entry) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.History,
                    contentDescription = null,
                    tint = VeyraColors.cyan,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = entry,
                    color = Color.White,
                    fontSize = 15.sp,
                    maxLines = 1,
                )
            }
        }
    }
}
