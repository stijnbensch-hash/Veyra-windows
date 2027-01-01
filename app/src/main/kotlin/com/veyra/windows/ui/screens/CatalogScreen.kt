package com.veyra.windows.ui.screens

import com.veyra.windows.data.ImageStore
import com.veyra.windows.data.servers.ShelfSourceIndex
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
import androidx.compose.foundation.layout.requiredHeight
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.SmartDisplay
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.mdblist.MdbListController
import com.veyra.windows.data.mdblist.MdbScores
import com.veyra.windows.data.catalog.CatalogDecade
import com.veyra.windows.data.catalog.CatalogFeed
import com.veyra.windows.data.catalog.CatalogFilter
import com.veyra.windows.data.catalog.CatalogRating
import com.veyra.windows.data.catalog.CatalogSort
import com.veyra.windows.data.home.HomeLogic
import com.veyra.windows.data.kronix.KronixController
import com.veyra.windows.data.kronix.KronixList
import com.veyra.windows.data.kronix.KronixSocialRule
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.CardTitleMenu
import com.veyra.windows.ui.CardTitleMenuHost
import com.veyra.windows.ui.MetadataRatingsRow
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.watchedState
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.LocalVeyraHeader
import com.veyra.windows.ui.PictureUnderHeader
import com.veyra.windows.ui.veyraHeroBackdropBlend
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.rememberBackdropUrl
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

/** Zoveel titels staan er op Films en Series zonder te scrollen. */
private const val CATALOG_FIRST_LOAD = 120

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
    mdbList: MdbListController? = null,
    watchedKeys: Set<String> = emptySet(),
    /** Eigen Kronix-lijsten (Apple: het "Lijsten"-menu bij Films en Series). */
    kronix: KronixController? = null,
    /**
     * Apple's `MoviesView`/`SeriesView`: `traktMarkWatchedMenu` op elke kaart in het raster — het
     * titelmenu (`VeyraTitleMenuItems`), "Voortgang resetten" en "Markeer als (niet) bekeken".
     */
    cardMenu: CardTitleMenu? = null,
) {
    val title = if (kind == MediaKind.Movie) "Films" else "Series"

    if (!client.hasToken) {
        Box(Modifier.fillMaxSize().padding(16.dp)) {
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
    // De lijst die open staat (uit het "Lijsten"-menu); `null` = het gewone Films- of Series-raster.
    var openListId by remember(kind) { mutableStateOf<String?>(null) }
    val titleLists = kronix?.takeIf { it.linked }?.titleLists().orEmpty()
    val openList = openListId?.let { id -> titleLists.firstOrNull { it.id == id } }
    var filter by remember(kind, client) { mutableStateOf(CatalogFilter(sort = CatalogSort.Newest)) }
    var attempt by remember(kind, client) { mutableIntStateOf(0) }
    var state by remember(kind, client) { mutableStateOf<CatalogLoad>(CatalogLoad.Loading) }
    // De hero-wissel: de eerste tien titels met een achtergrondbeeld, zoals Apple's `heroPool`.
    var heroPool by remember(kind, client) { mutableStateOf<List<CatalogItem>>(emptyList()) }

    LaunchedEffect(kind, client, filter, attempt) {
        // Een andere sortering of een nieuwe poging hoort geen hero van de vorige lijst te tonen.
        heroPool = emptyList()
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
        heroPool = pool
    }

    val loadMore: () -> Unit = {
        val current = state as? CatalogLoad.Ready
        if (current != null && !current.loadingMore && current.page < current.totalPages) {
            state = current.copy(loadingMore = true, moreFailed = null)
            val askedFilter = filter
            val askedAttempt = attempt
            // Koos je intussen een ander filter, dan hoort dit antwoord niet meer bij de lijst.
            fun stillAsked() = filter == askedFilter && attempt == askedAttempt && state is CatalogLoad.Ready
            scope.launch {
                try {
                    val query = CatalogFeed.query(kind, askedFilter, client.region)
                    val next = client.catalogPage(kind, query.path, query.params, current.page + 1)
                    if (!stillAsked()) return@launch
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
                    if (!stillAsked()) return@launch
                    val latest = state as? CatalogLoad.Ready ?: current
                    state = latest.copy(
                        loadingMore = false,
                        moreFailed = error.message ?: "Meer laden mislukte.",
                    )
                }
            }
        }
    }

    // De eerste twintig titels staan er meteen; de rest komt er vanzelf onder tot het er 120 zijn (Apple:
    // `VeyraCatalogFeed.firstLoad`). Lukt een pagina niet, dan blijft "Meer laden" staan.
    LaunchedEffect(state) {
        val current = state as? CatalogLoad.Ready ?: return@LaunchedEffect
        if (current.items.size < CATALOG_FIRST_LOAD && current.moreFailed == null) loadMore()
    }

    val visibleHero = PrivacyFilter.visibleCatalog(heroPool, privacy)

    if (openList != null) {
        KronixListScreen(
            list = openList,
            onBack = { openListId = null },
            onOpenItem = onOpenItem,
            watchedKeys = watchedKeys,
        )
        return
    }

    when (val current = state) {
        CatalogLoad.Loading -> Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(24.dp))
            CatalogHeader(
                kind = kind,
                filter = filter,
                region = client.region,
                onFilterChange = { filter = it },
                onNavigate = onNavigate,
                lists = titleLists,
                onOpenList = { openListId = it },
            )
            Spacer(Modifier.height(24.dp))
            VeyraLoading(if (kind == MediaKind.Movie) "Films laden…" else "Series laden…")
        }

        is CatalogLoad.Failed -> Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(24.dp))
            CatalogHeader(
                kind = kind,
                filter = filter,
                region = client.region,
                onFilterChange = { filter = it },
                onNavigate = onNavigate,
                lists = titleLists,
                onOpenList = { openListId = it },
            )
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
            // Het hero-beeld loopt door onder de kop van het venster.
            PictureUnderHeader(visibleHero.isNotEmpty())
            // Rastermaat van Apple's `VeyraPosterMetrics` (regulier: poster 192, kolomafstand 26,
            // rijafstand 22) en dezelfde 16 langs de randen als Apple's catalogus.
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 192.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                if (visibleHero.isNotEmpty()) {
                    item(key = "hero", span = { GridItemSpan(maxLineSpan) }) {
                        CatalogHero(
                            pool = visibleHero,
                            kind = kind,
                            client = client,
                            mdbList = mdbList,
                            onOpenItem = onOpenItem,
                            modifier = Modifier.fullBleed(16.dp),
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
                        lists = titleLists,
                        onOpenList = { openListId = it },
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
                        CardTitleMenuHost(menu = cardMenu, item = item) {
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
    lists: List<KronixList> = emptyList(),
    onOpenList: (String) -> Unit = {},
) {
    // Apple: VStack(spacing: 6) om kop en filterrij; Collecties staat vóór Favorieten.
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        VeyraSectionTitle(
            text = if (kind == MediaKind.Movie) "Films" else "Series",
            subtitle = CatalogFeed.filterSummary(kind, filter, region),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (kind == MediaKind.Movie) {
                CatalogLinkPill(
                    icon = Icons.Filled.Collections,
                    title = "Collecties",
                    onClick = { onNavigate(VeyraDestination.Collections) },
                )
            }
            CatalogLinkPill(
                icon = Icons.Filled.Favorite,
                title = "Favorieten",
                onClick = { onNavigate(VeyraDestination.Favorites) },
            )
            if (lists.isNotEmpty()) {
                FilterMenuChip(
                    icon = Icons.Filled.PlaylistAdd,
                    title = "Lijsten",
                    active = false,
                ) { dismiss ->
                    lists.forEach { list ->
                        FilterOption(list.name, selected = false) {
                            onOpenList(list.id)
                            dismiss()
                        }
                    }
                }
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
 * het artwork loopt van schermrand tot schermrand en dooft onderaan weg in de pagina. Daarop
 * "UITGELICHT" (of "SERIE UITGELICHT") met een rode streep, het clearlogo (of de titel), de
 * cijferrij, het jaar in cyaan, de omschrijving (max. 3 regels) en de knop "Meer informatie"
 * (bij een serie "Afleveringen bekijken"). Elke zes seconden een andere titel.
 *
 * Maten uit Apple's `VeyraCatalogHeroLayout`: band 340 hoog, met 44 punten zakking voor de
 * menubalk (samen 384), inhoud 16 langs de randen en een kolom van hooguit 860 breed.
 */
@Composable
private fun CatalogHero(
    pool: List<CatalogItem>,
    kind: MediaKind,
    client: TmdbClient,
    mdbList: MdbListController?,
    onOpenItem: (CatalogItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var index by remember(pool.map { it.key }) { mutableStateOf(0) }
    val safeIndex = if (pool.isEmpty()) 0 else index.coerceIn(0, pool.lastIndex)
    val featured = pool.getOrNull(safeIndex) ?: return
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var logos by remember(pool.map { it.key }) { mutableStateOf<Map<String, String?>>(emptyMap()) }
    var scoresByKey by remember(pool.map { it.key }) { mutableStateOf<Map<String, MdbScores?>>(emptyMap()) }

    LaunchedEffect(featured.key) {
        if (!logos.containsKey(featured.key)) {
            val fetched = runCatching { client.logoUrl(kind, featured.id, featured.title) }.getOrNull()
            // Alleen een gevonden logo onthouden: een hapering mag niet vastleggen dat deze titel
            // er geen heeft. Het beeld meteen laden zodat de hero het op het eerste beeld toont.
            if (fetched != null) {
                logos = logos + (featured.key to fetched)
                runCatching { ImageStore.load(fetched) }
            }
        }
    }
    // De volgende titel in de wissel vast voorladen, zodat ook die zijn clearlogo meteen heeft.
    LaunchedEffect(featured.key, pool.size) {
        if (pool.size <= 1) return@LaunchedEffect
        val next = pool[(safeIndex + 1) % pool.size]
        if (!logos.containsKey(next.key)) {
            val fetched = runCatching { client.logoUrl(kind, next.id, next.title) }.getOrNull()
            if (fetched != null) {
                logos = logos + (next.key to fetched)
                runCatching { ImageStore.load(fetched) }
            }
        }
    }
    LaunchedEffect(featured.key) {
        val controller = mdbList ?: return@LaunchedEffect
        if (scoresByKey.containsKey(featured.key)) return@LaunchedEffect
        val fetched = runCatching { controller.scores(featured.id.toLong(), kind == MediaKind.Movie) }.getOrNull()
        scoresByKey = scoresByKey + (featured.key to fetched)
    }
    LaunchedEffect(pool.size, hovered) {
        if (pool.size <= 1 || hovered) return@LaunchedEffect
        while (true) {
            delay(HomeLogic.CATALOG_ROTATION_SECONDS * 1000L)
            index = HomeLogic.nextIndex(safeIndexOf(index, pool.size), pool.size)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(CATALOG_HERO_HEIGHT + LocalVeyraHeader.current.inset)
            .background(VeyraColors.background)
            .hoverable(interaction),
    ) {
        Crossfade(targetState = safeIndex, animationSpec = tween(650)) { shown ->
            val spot = pool[shown.coerceIn(0, pool.lastIndex)]
            HeroBackdrop(
                item = spot,
                logoUrl = ArtworkOverrides.clearLogoUrl(spot.kind, spot.id) ?: logos[spot.key],
                kind = kind,
                scores = scoresByKey[spot.key],
                onOpen = { onOpenItem(spot) },
            )
        }
    }
}

/** Apple's `VeyraCatalogHeroLayout.height` (340) plus de 44 punten `contentDrop`. */
private val CATALOG_HERO_HEIGHT = 384.dp

/** Hoe ver het hero-beeld onder zijn vak doorloopt en in de pagina vervaagt. */
private val CATALOG_HERO_BLEED = 120.dp

private fun safeIndexOf(index: Int, size: Int): Int =
    if (size <= 0) 0 else ((index % size) + size) % size

/** Laat een onderdeel van het raster tot over de randen lopen (de catalogushero tot de schermrand). */
private fun Modifier.fullBleed(horizontal: Dp): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth) {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    } else {
        val bleed = horizontal.roundToPx()
        val width = constraints.maxWidth + bleed * 2
        val placeable = measurable.measure(Constraints(minWidth = width, maxWidth = width))
        layout(constraints.maxWidth, placeable.height) {
            placeable.place(-bleed, 0)
        }
    }
}

@Composable
private fun HeroBackdrop(
    item: CatalogItem,
    logoUrl: String?,
    kind: MediaKind,
    scores: MdbScores?,
    onOpen: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        // Apple's `VeyraHeroArtworkBackground` + `veyraHeroBackdropBlend`: het artwork loopt onder
        // de hero door en dooft daar weg in de pagina. De scrim vanaf links ligt in hetzelfde vak,
        // zodat de blend ook de scrim meeneemt en er onderaan geen harde rand achterblijft.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .requiredHeight(CATALOG_HERO_HEIGHT + LocalVeyraHeader.current.inset + CATALOG_HERO_BLEED)
                .align(Alignment.TopCenter)
                .veyraHeroBackdropBlend(),
        ) {
            RemoteImage(
                url = rememberBackdropUrl(item),
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.45f),
                            Color.Black.copy(alpha = 0.18f),
                            Color.Transparent,
                        ),
                    ),
                ),
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, end = 16.dp, bottom = 20.dp)
                .widthIn(max = 860.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                    text = (if (kind == MediaKind.Movie) "Uitgelicht" else "Serie uitgelicht").uppercase(),
                    color = VeyraColors.ice,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 4.sp,
                )
            }
            Box(modifier = Modifier.height(84.dp), contentAlignment = Alignment.BottomStart) {
                if (logoUrl != null) {
                    RemoteImage(
                        url = logoUrl,
                        contentDescription = item.title,
                        modifier = Modifier.widthIn(max = 320.dp).height(80.dp),
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.BottomStart,
                    )
                } else {
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // Apple's `MetadataRatingsView` in de hero (hooguit vijf bronnen).
            if (scores != null || item.rating != null) {
                MetadataRatingsRow(scores = scores, fallbackTmdbRating = item.rating, maxItems = 5)
            }
            item.year?.let { year ->
                Box(modifier = Modifier.height(40.dp), contentAlignment = Alignment.CenterStart) {
                    Text(
                        text = year,
                        color = VeyraColors.cyan.copy(alpha = 0.85f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            if (item.overview.isNotBlank()) {
                Text(
                    text = item.overview,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier.padding(top = 8.dp).height(48.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                VeyraButton(
                    text = if (kind == MediaKind.Movie) "Meer informatie" else "Afleveringen bekijken",
                    onClick = onOpen,
                    icon = if (kind == MediaKind.Movie) Icons.Filled.Info else Icons.Filled.SmartDisplay,
                )
            }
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

/** Eén eigen Kronix-lijst als scherm (Apple: de lijstpagina achter het "Lijsten"-menu). */
@Composable
private fun KronixListScreen(
    list: KronixList,
    onBack: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    watchedKeys: Set<String>,
) {
    val items = remember(list.id, list.entries) {
        list.entries.mapNotNull { entry ->
            KronixSocialRule.mediaItem(entry.contentId, entry.title, entry.poster)
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 192.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(26.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VeyraBackButton(onClick = onBack)
                VeyraSectionTitle(
                    text = list.name,
                    subtitle = if (items.size == 1) "1 titel" else "${items.size} titels",
                )
            }
        }
        if (items.isEmpty()) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                VeyraEmptyState(
                    title = "Deze lijst is nog leeg",
                    message = "Zet een titel op de lijst via het titelmenu of het venster Toevoegen aan lijst.",
                    modifier = Modifier.widthIn(max = 640.dp),
                )
            }
        } else {
            items(items = items, key = { it.key }) { item ->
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
