package com.veyra.windows.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.catalog.CatalogDecade
import com.veyra.windows.data.catalog.CatalogFeed
import com.veyra.windows.data.catalog.CatalogFilter
import com.veyra.windows.data.catalog.CatalogRating
import com.veyra.windows.data.catalog.CatalogSort
import com.veyra.windows.data.home.HomeLogic
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.VeyraDestination
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed interface CatalogLoad {
    object Loading : CatalogLoad
    data class Ready(
        val items: List<CatalogItem>,
        val page: Int,
        val totalPages: Int,
        val loadingMore: Boolean = false,
        val moreFailed: String? = null,
    ) : CatalogLoad

    data class Failed(val message: String) : CatalogLoad
}

/**
 * Films of Series, zoals Apple's MoviesView/SeriesView: bovenaan de wisselende hero ("UITGELICHT",
 * clearlogo, jaar, omschrijving en "Meer informatie"), daaronder de kop met filtersamenvatting en
 * de filterrij (Favorieten, Collecties, Genre, Decennium, Beoordeling en Sorteren) en het
 * posterraster uit TMDB's `discover`, met "Meer laden" onderaan.
 */
@Composable
fun CatalogScreen(
    kind: MediaKind,
    client: TmdbClient,
    onOpenSettings: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onNavigate: (VeyraDestination) -> Unit = {},
    privacy: PrivacyGate? = null,
) {
    val title = if (kind == MediaKind.Movie) "Films" else "Series"

    if (!client.hasToken) {
        Box(Modifier.fillMaxSize().padding(ScreenPadding)) {
            Column(Modifier.widthIn(max = 640.dp)) {
                VeyraSectionTitle(title)
                Spacer(Modifier.height(12.dp))
                VeyraEmptyState(
                    title = "Verbind TMDB",
                    message = "Deze catalogus leest uit TMDB. Stel eerst je TMDB API Read Access Token in.",
                ) {
                    VeyraButton("Naar Instellingen", onOpenSettings)
                }
            }
        }
        return
    }

    val scope = rememberCoroutineScope()
    var filter by remember(kind, client) { mutableStateOf(CatalogFilter(sort = CatalogSort.Newest)) }
    var attempt by remember(kind, client) { mutableIntStateOf(0) }
    var state by remember(kind, client) { mutableStateOf<CatalogLoad>(CatalogLoad.Loading) }
    // De hero-wissel: de eerste tien titels met een achtergrondbeeld, zoals Apple's `heroPool`.
    var heroPool by remember(kind, client) { mutableStateOf<List<CatalogItem>>(emptyList()) }

    LaunchedEffect(kind, client, filter, attempt) {
        state = CatalogLoad.Loading
        state = try {
            val query = CatalogFeed.query(kind, filter, client.region)
            val page = client.catalogPage(kind, query.path, query.params, 1)
            CatalogLoad.Ready(page.items, page.page, page.totalPages)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            CatalogLoad.Failed(error.message ?: "De catalogus kon niet worden geladen.")
        }
    }

    LaunchedEffect(state) {
        val current = state as? CatalogLoad.Ready ?: return@LaunchedEffect
        val visible = PrivacyFilter.visibleCatalog(current.items, privacy)
        val pool = HomeLogic.spotlight(visible, limit = 10)
        if (pool.isNotEmpty()) heroPool = pool
    }

    val loadMore: () -> Unit = {
        val current = state as? CatalogLoad.Ready
        if (current != null && !current.loadingMore && current.page < current.totalPages) {
            state = current.copy(loadingMore = true, moreFailed = null)
            scope.launch {
                try {
                    val query = CatalogFeed.query(kind, filter, client.region)
                    val next = client.catalogPage(kind, query.path, query.params, current.page + 1)
                    val latest = state as? CatalogLoad.Ready ?: current
                    state = latest.copy(
                        items = (latest.items + next.items).distinctBy { it.key },
                        page = next.page,
                        totalPages = next.totalPages,
                        loadingMore = false,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    val latest = state as? CatalogLoad.Ready ?: current
                    state = latest.copy(
                        loadingMore = false,
                        moreFailed = error.message ?: "Meer laden mislukte.",
                    )
                }
            }
        }
    }

    val visibleHero = PrivacyFilter.visibleCatalog(heroPool, privacy)

    when (val current = state) {
        CatalogLoad.Loading -> Column(Modifier.fillMaxSize().padding(horizontal = ScreenPadding)) {
            Spacer(Modifier.height(24.dp))
            CatalogHeader(kind = kind, filter = filter, region = client.region, onFilterChange = { filter = it }, onNavigate = onNavigate)
            Spacer(Modifier.height(24.dp))
            VeyraLoading(if (kind == MediaKind.Movie) "Films laden…" else "Series laden…")
        }

        is CatalogLoad.Failed -> Column(Modifier.fillMaxSize().padding(horizontal = ScreenPadding)) {
            Spacer(Modifier.height(24.dp))
            CatalogHeader(kind = kind, filter = filter, region = client.region, onFilterChange = { filter = it }, onNavigate = onNavigate)
            Spacer(Modifier.height(24.dp))
            VeyraEmptyState(
                title = "Geen verbinding",
                message = current.message,
                modifier = Modifier.widthIn(max = 640.dp),
            ) {
                VeyraButton("Opnieuw proberen", { attempt += 1 })
            }
        }

        is CatalogLoad.Ready -> {
            val visible = PrivacyFilter.visibleCatalog(current.items, privacy)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, bottom = ScreenPadding),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (visibleHero.isNotEmpty()) {
                    item(key = "hero", span = { GridItemSpan(maxLineSpan) }) {
                        CatalogHero(
                            pool = visibleHero,
                            kind = kind,
                            client = client,
                            onOpenItem = onOpenItem,
                        )
                    }
                }
                item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                    CatalogHeader(
                        kind = kind,
                        filter = filter,
                        region = client.region,
                        onFilterChange = { filter = it },
                        onNavigate = onNavigate,
                    )
                }
                if (visible.isEmpty()) {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        VeyraEmptyState(
                            title = "Geen titels gevonden",
                            message = "Pas je filters aan of kies een andere sortering.",
                            modifier = Modifier.widthIn(max = 640.dp),
                        )
                    }
                } else {
                    items(items = visible, key = { it.key }) { item ->
                        PosterCard(
                            item = item,
                            onClick = { onOpenItem(item) },
                            genre = HomeLogic.genreLabel(item.kind, item.genreIds),
                        )
                    }
                }
                if (current.page < current.totalPages) {
                    item(key = "load-more", span = { GridItemSpan(maxLineSpan) }) {
                        LoadMoreFooter(
                            page = current.page,
                            loading = current.loadingMore,
                            error = current.moreFailed,
                            onLoadMore = loadMore,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogHeader(
    kind: MediaKind,
    filter: CatalogFilter,
    region: String,
    onFilterChange: (CatalogFilter) -> Unit,
    onNavigate: (VeyraDestination) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        VeyraSectionTitle(
            text = if (kind == MediaKind.Movie) "Films" else "Series",
            subtitle = CatalogFeed.filterSummary(kind, filter, region),
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CatalogLinkPill(
                icon = Icons.Filled.Favorite,
                title = "Favorieten",
                onClick = { onNavigate(VeyraDestination.Favorites) },
            )
            if (kind == MediaKind.Movie) {
                CatalogLinkPill(
                    icon = Icons.Filled.Collections,
                    title = "Collecties",
                    onClick = { onNavigate(VeyraDestination.Collections) },
                )
            }
            FilterMenuChip(
                icon = Icons.Filled.Category,
                title = filter.genreId?.let { HomeLogic.genreName(kind, it) } ?: "Genre",
                active = filter.genreId != null,
            ) { dismiss ->
                FilterOption("Alle genres", selected = filter.genreId == null) {
                    onFilterChange(filter.copy(genreId = null))
                    dismiss()
                }
                CatalogFeed.genreOptions(kind).forEach { (id, name) ->
                    FilterOption(name, selected = filter.genreId == id) {
                        onFilterChange(filter.copy(genreId = id))
                        dismiss()
                    }
                }
            }
            FilterMenuChip(
                icon = Icons.Filled.CalendarMonth,
                title = filter.decade?.title ?: "Decennium",
                active = filter.decade != null,
            ) { dismiss ->
                FilterOption("Alle jaren", selected = filter.decade == null) {
                    onFilterChange(filter.copy(decade = null))
                    dismiss()
                }
                CatalogDecade.all().forEach { decade ->
                    FilterOption(decade.title, selected = filter.decade?.id == decade.id) {
                        onFilterChange(filter.copy(decade = decade))
                        dismiss()
                    }
                }
            }
            FilterMenuChip(
                icon = Icons.Filled.Star,
                title = filter.rating?.label ?: "Beoordeling",
                active = filter.rating != null,
            ) { dismiss ->
                FilterOption("Alle beoordelingen", selected = filter.rating == null) {
                    onFilterChange(filter.copy(rating = null))
                    dismiss()
                }
                CatalogRating.entries.forEach { rating ->
                    FilterOption(rating.label, selected = filter.rating == rating) {
                        onFilterChange(filter.copy(rating = rating))
                        dismiss()
                    }
                }
            }
            FilterMenuChip(
                icon = Icons.AutoMirrored.Filled.Sort,
                title = filter.sort.label,
                active = filter.sort != CatalogSort.Newest,
            ) { dismiss ->
                CatalogSort.options(kind).forEach { option ->
                    FilterOption(option.label, selected = filter.sort == option) {
                        onFilterChange(filter.copy(sort = option))
                        dismiss()
                    }
                }
            }
        }
    }
}

/** De ronde glasachtige koppil zoals Apple's "Favorieten"- en "Collecties"-link (MediaFiltersRowIOS). */
@Composable
private fun CatalogLinkPill(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .height(40.dp)
            .clip(shape)
            .background(VeyraFrame.fill, shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = if (hovered) 0.95f else 0.7f),
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = title,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.size(14.dp),
        )
    }
}

/** De filterpil met keuzelijst zoals Apple's `filterPillLabel` in MediaFiltersRowIOS. */
@Composable
private fun FilterMenuChip(
    icon: ImageVector,
    title: String,
    active: Boolean,
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(50)
    Box {
        Row(
            modifier = Modifier
                .height(40.dp)
                .clip(shape)
                .background(
                    when {
                        active -> SolidColor(VeyraColors.cyan.copy(alpha = 0.18f))
                        hovered -> SolidColor(VeyraColors.cyan.copy(alpha = 0.10f))
                        else -> VeyraFrame.fill
                    },
                    shape,
                )
                .border(
                    width = 1.2.dp,
                    brush = Brush.horizontalGradient(
                        listOf(
                            if (active) VeyraColors.cyan.copy(alpha = 0.6f) else Color.Transparent,
                            if (active) VeyraColors.cyan.copy(alpha = 0.6f) else Color.Transparent,
                        ),
                    ),
                    shape = shape,
                )
                .hoverable(interaction)
                .clickable(interactionSource = interaction, indication = null) { open = true }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) VeyraColors.cyan else Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Icon(
                imageVector = Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(16.dp),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            content { open = false }
        }
    }
}

@Composable
private fun FilterOption(label: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = VeyraColors.cyan,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                color = if (selected) VeyraColors.cyan else Color.White,
                fontSize = 14.sp,
            )
        }
    }
}

/**
 * De wisselende hero bovenaan Films/Series, zoals Apple's `VeyraCatalogHero` + `VeyraHero`:
 * "UITGELICHT" met een rode streep, het clearlogo (of de titel), het jaar in cyaan, de
 * omschrijving en de knop "Meer informatie". Elke zes seconden een andere titel.
 */
@Composable
private fun CatalogHero(
    pool: List<CatalogItem>,
    kind: MediaKind,
    client: TmdbClient,
    onOpenItem: (CatalogItem) -> Unit,
) {
    var index by remember(pool.map { it.key }) { mutableStateOf(0) }
    val safeIndex = if (pool.isEmpty()) 0 else index.coerceIn(0, pool.lastIndex)
    val featured = pool.getOrNull(safeIndex) ?: return
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var logos by remember(pool.map { it.key }) { mutableStateOf<Map<String, String?>>(emptyMap()) }

    LaunchedEffect(featured.key) {
        if (!logos.containsKey(featured.key)) {
            val fetched = runCatching { client.logoUrl(kind, featured.id, featured.title) }.getOrNull()
            logos = logos + (featured.key to fetched)
        }
    }
    LaunchedEffect(pool.size, hovered) {
        if (pool.size <= 1 || hovered) return@LaunchedEffect
        while (true) {
            delay(HomeLogic.ROTATION_SECONDS * 1000L)
            index = HomeLogic.nextIndex(safeIndexOf(index, pool.size), pool.size)
        }
    }

    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
            .clip(shape)
            .background(VeyraColors.surface)
            .border(
                width = if (hovered) 2.dp else 1.dp,
                brush = if (hovered) VeyraFrame.active else Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.10f))),
                shape = shape,
            )
            .hoverable(interaction),
    ) {
        Crossfade(targetState = safeIndex, animationSpec = tween(650)) { shown ->
            val spot = pool[shown.coerceIn(0, pool.lastIndex)]
            HeroBackdrop(
                item = spot,
                logoUrl = logos[spot.key],
                kind = kind,
                onOpen = { onOpenItem(spot) },
            )
        }
        if (pool.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 22.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                pool.indices.forEach { dot ->
                    val selected = dot == safeIndex
                    Box(
                        modifier = Modifier
                            .size(width = if (selected) 22.dp else 7.dp, height = 7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (selected) VeyraColors.cyan else Color.White.copy(alpha = 0.38f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { index = dot },
                            ),
                    )
                }
            }
        }
    }
}

private fun safeIndexOf(index: Int, size: Int): Int =
    if (size <= 0) 0 else ((index % size) + size) % size

@Composable
private fun HeroBackdrop(
    item: CatalogItem,
    logoUrl: String?,
    kind: MediaKind,
    onOpen: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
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
                        Color(0xFF070B11).copy(alpha = 0.93f),
                        Color(0xFF070B11).copy(alpha = 0.55f),
                        Color.Transparent,
                    ),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color(0xFF070B11).copy(alpha = 0.90f)),
                ),
            ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 28.dp, end = 28.dp, bottom = 24.dp)
                .widthIn(max = 640.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(width = 28.dp, height = 5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(VeyraColors.red),
                )
                Text(
                    text = "UITGELICHT",
                    color = VeyraColors.ice,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 4.sp,
                )
            }
            Spacer(Modifier.height(10.dp))
            if (logoUrl != null) {
                RemoteImage(
                    url = logoUrl,
                    contentDescription = item.title,
                    modifier = Modifier.widthIn(max = 340.dp).height(76.dp),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart,
                )
            } else {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.h1,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            val meta = listOfNotNull(
                item.year,
                HomeLogic.genreLabel(kind, item.genreIds).takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    color = VeyraColors.cyan.copy(alpha = 0.85f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.overview.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = item.overview,
                    color = VeyraColors.secondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(14.dp))
            VeyraButton(text = "Meer informatie", onClick = onOpen)
        }
    }
}

/** De voet onder het raster zoals Apple's `VeyraCatalogLoadMore`: vraagt de volgende pagina zodra hij in beeld komt. */
@Composable
private fun LoadMoreFooter(
    page: Int,
    loading: Boolean,
    error: String?,
    onLoadMore: () -> Unit,
) {
    LaunchedEffect(page) { if (!loading) onLoadMore() }
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (error != null) {
            Text(text = error, color = VeyraColors.amber, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VeyraButton(
                text = "Meer laden",
                prominent = false,
                enabled = !loading,
                onClick = onLoadMore,
            )
            if (loading) {
                CircularProgressIndicator(
                    color = VeyraColors.cyan,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
