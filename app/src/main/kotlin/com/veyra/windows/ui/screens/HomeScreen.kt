package com.veyra.windows.ui.screens

import com.veyra.windows.data.musicvideo.MusicVideoStore

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.mdblist.MdbListController
import com.veyra.windows.data.playback.WatchProgressEntry
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.PosterCardWidth
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraPill
import com.veyra.windows.ui.VeyraScreenHeader
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.formatRating
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Een gekozen MDBList-lijst als plank op Home, met de titels al aangevuld via TMDB. */
private data class HomeShelf(val id: Int, val name: String, val items: List<CatalogItem>)

private sealed interface HomeLoad {
    object Loading : HomeLoad
    data class Ready(
        val trending: List<CatalogItem>,
        val movies: List<CatalogItem>,
        val series: List<CatalogItem>,
    ) : HomeLoad
    data class Failed(val message: String) : HomeLoad
}

@Composable
fun HomeScreen(
    client: TmdbClient,
    onOpenSettings: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    continueWatching: List<WatchProgressEntry> = emptyList(),
    onContinueWatching: (WatchProgressEntry) -> Unit = {},
    privacy: PrivacyGate? = null,
    mdbList: MdbListController? = null,
    musicVideos: MusicVideoStore? = null,
    onOpenMusic: () -> Unit = {},
    onReady: () -> Unit = {},
) {
    LaunchedEffect(client.hasToken) { if (!client.hasToken) onReady() }
    if (!client.hasToken) {
        Box(Modifier.fillMaxSize().padding(ScreenPadding)) {
            Column(Modifier.widthIn(max = 640.dp)) {
                VeyraScreenHeader("Home", "Veyra voor Windows · reeks 1")
                Spacer(Modifier.height(18.dp))
                VeyraEmptyState(
                    title = "Verbind TMDB",
                    message = "De catalogus (films, series en zoeken) leest uit TMDB. Stel in Instellingen je TMDB API Read Access Token in; daarna vult Home zich met wat er nu populair is.",
                ) {
                    VeyraButton("Naar Instellingen", onOpenSettings)
                }
            }
        }
        return
    }

    var attempt by remember(client) { mutableIntStateOf(0) }
    var state by remember(client) { mutableStateOf<HomeLoad>(HomeLoad.Loading) }
    // Gekozen MDBList-lijsten als planken (Apple: `MDBListShelfSection`). Alleen met een sleutel;
    // de titels krijgen poster en omschrijving uit TMDB, want MDBList levert zelf geen posters.
    val mdbReady = mdbList?.takeIf { it.hasKey }
    val mdbLists = mdbList?.lists.orEmpty()
    var shelves by remember(client, mdbList) { mutableStateOf<List<HomeShelf>>(emptyList()) }
    LaunchedEffect(client, mdbReady, mdbLists) {
        val controller = mdbReady
        if (controller == null) {
            shelves = emptyList()
            return@LaunchedEffect
        }
        shelves = try {
            coroutineScope {
                controller.lists.map { list ->
                    async {
                        val entries = runCatching { controller.items(list.id) }.getOrDefault(emptyList())
                        val items = entries.take(12).mapNotNull { entry ->
                            val base = entry.toCatalogItem() ?: return@mapNotNull null
                            client.details(base.kind, base.id) ?: base
                        }
                        HomeShelf(list.id, list.name, items)
                    }
                }.awaitAll().filter { it.items.isNotEmpty() }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
    }
    LaunchedEffect(client, attempt) {
        state = HomeLoad.Loading
        state = try {
            val (trending, movies, series) = coroutineScope {
                val trendingTask = async { client.trending() }
                val moviesTask = async { client.popularMovies() }
                val seriesTask = async { client.popularSeries() }
                Triple(trendingTask.await(), moviesTask.await(), seriesTask.await())
            }
            HomeLoad.Ready(trending, movies, series)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            HomeLoad.Failed(error.message ?: "De catalogus kon niet worden geladen.")
        }
    }
    LaunchedEffect(state) { if (state !is HomeLoad.Loading) onReady() }

    when (val current = state) {
        HomeLoad.Loading -> VeyraLoading("Catalogus laden…")
        is HomeLoad.Failed -> Box(Modifier.fillMaxSize().padding(ScreenPadding)) {
            Column(Modifier.widthIn(max = 640.dp)) {
                VeyraScreenHeader("Home", "Veyra voor Windows · reeks 1")
                Spacer(Modifier.height(18.dp))
                VeyraEmptyState(title = "Geen verbinding", message = current.message) {
                    VeyraButton("Opnieuw proberen", { attempt += 1 })
                }
            }
        }
        is HomeLoad.Ready -> HomeContent(
            current,
            onOpenItem,
            PrivacyFilter.visibleProgress(continueWatching, privacy),
            onContinueWatching,
            privacy,
            shelves,
            musicVideos,
            onOpenMusic,
        )
    }
}

@Composable
private fun HomeContent(
    state: HomeLoad.Ready,
    onOpenItem: (CatalogItem) -> Unit,
    continueWatching: List<WatchProgressEntry>,
    onContinueWatching: (WatchProgressEntry) -> Unit,
    privacy: PrivacyGate?,
    shelves: List<HomeShelf>,
    musicVideos: MusicVideoStore? = null,
    onOpenMusic: () -> Unit = {},
) {
    val trending = PrivacyFilter.visibleCatalog(state.trending, privacy)
    val movies = PrivacyFilter.visibleCatalog(state.movies, privacy)
    val series = PrivacyFilter.visibleCatalog(state.series, privacy)
    val hero = trending.firstOrNull { it.backdropPath != null }
        ?: trending.firstOrNull()
        ?: movies.firstOrNull()
    val rows = listOf(
        "Trending" to trending,
        "Films" to movies,
        "Series" to series,
    ).filter { it.second.isNotEmpty() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item(key = "header") {
            VeyraScreenHeader("Home", "Wat er nu speelt, en wat eraan komt.")
        }
        if (continueWatching.isNotEmpty()) {
            item(key = "continue") {
                ContinueWatchingRow(entries = continueWatching, onClick = onContinueWatching)
            }
        }
        if (hero != null) {
            item(key = "hero") {
                HeroCard(hero, onClick = { onOpenItem(hero) })
            }
        }
        items(items = rows, key = { it.first }) { (title, list) ->
            PosterRow(title = title, entries = list, onOpenItem = onOpenItem)
        }
        items(items = shelves, key = { "mdb:${it.id}" }) { shelf ->
            val visible = PrivacyFilter.visibleCatalog(shelf.items, privacy)
            if (visible.isNotEmpty()) {
                PosterRow(title = shelf.name, entries = visible, onOpenItem = onOpenItem)
            }
        }
        if (musicVideos != null) {
            item(key = "musicvideos") {
                MusicVideoHomeShelf(store = musicVideos, onOpen = onOpenMusic)
            }
        }
    }
}

@Composable
private fun ContinueWatchingRow(
    entries: List<WatchProgressEntry>,
    onClick: (WatchProgressEntry) -> Unit,
) {
    Column {
        VeyraSectionTitle("Verder kijken")
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 4.dp),
        ) {
            items(items = entries, key = { it.contentId }) { entry ->
                ContinueCard(entry = entry, onClick = { onClick(entry) })
            }
        }
    }
}

@Composable
private fun ContinueCard(entry: WatchProgressEntry, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(14.dp)
    Column(modifier = Modifier.width(PosterCardWidth)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(PosterCardWidth * 1.42f)
                .clip(shape)
                .hoverable(interaction)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                .background(VeyraColors.surface)
                .border(
                    width = if (hovered) 1.5.dp else 0.5.dp,
                    brush = if (hovered) VeyraFrame.active else VeyraFrame.resting,
                    shape = shape,
                ),
        ) {
            RemoteImage(
                url = entry.posterUrl,
                contentDescription = entry.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(Color.White.copy(alpha = 0.2f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(entry.fraction.coerceIn(0f, 1f))
                        .height(4.dp)
                        .background(VeyraColors.cyan),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = entry.title,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val detail = listOfNotNull(
            entry.seriesTitle.takeIf { entry.isEpisode },
            entry.episodeCode,
        ).joinToString(" · ")
        if (detail.isNotEmpty()) {
            Text(
                text = detail,
                color = VeyraColors.secondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HeroCard(item: CatalogItem, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
            .clip(shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .border(
                width = if (hovered) 1.5.dp else 0.5.dp,
                brush = if (hovered) VeyraFrame.active else VeyraFrame.resting,
                shape = shape,
            ),
    ) {
        RemoteImage(
            url = item.backdropUrl(),
            contentDescription = item.title,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    listOf(
                        Color(0xFF070B11).copy(alpha = 0.92f),
                        Color(0xFF070B11).copy(alpha = 0.52f),
                        Color.Transparent,
                    ),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color(0xFF070B11).copy(alpha = 0.86f)),
                ),
            ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(26.dp)
                .widthIn(max = 640.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VeyraPill(
                    text = if (item.kind == MediaKind.Movie) "FILM" else "SERIE",
                    color = VeyraColors.cyan,
                )
                item.rating?.let { rating ->
                    VeyraPill(text = "★ ${formatRating(rating)}", color = VeyraColors.amber)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = item.title,
                style = MaterialTheme.typography.h1,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            item.year?.let { year ->
                Spacer(Modifier.height(4.dp))
                Text(text = year, color = VeyraColors.secondary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            if (item.overview.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = item.overview,
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PosterRow(title: String, entries: List<CatalogItem>, onOpenItem: (CatalogItem) -> Unit) {
    Column {
        VeyraSectionTitle(title)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 4.dp),
        ) {
            items(items = entries, key = { it.key }) { item ->
                PosterCard(
                    item = item,
                    onClick = { onOpenItem(item) },
                    modifier = Modifier.width(PosterCardWidth),
                )
            }
        }
    }
}
