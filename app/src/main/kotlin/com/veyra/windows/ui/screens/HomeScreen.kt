package com.veyra.windows.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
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
import androidx.compose.ui.draw.shadow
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
import com.veyra.windows.data.home.HomeLogic
import com.veyra.windows.data.home.HomeUpcoming
import com.veyra.windows.data.kronix.KronixSocialController
import com.veyra.windows.data.kronix.KronixSocialRule
import com.veyra.windows.data.mdblist.MdbListController
import com.veyra.windows.data.musicvideo.MusicVideoStore
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.personal.NowLogic
import com.veyra.windows.data.personal.NowRemindersStore
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.TitleRatingsStore
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.playback.WatchProgressEntry
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.VeyraPosterShape
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.PosterCardWidth
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraDestination
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraHairline
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraPill
import com.veyra.windows.ui.VeyraRailHeader
import com.veyra.windows.ui.VeyraScreenHeader
import com.veyra.windows.ui.formatRating
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime

/** De knoppen in de kop van Home, in de volgorde van de Apple-kop (Apple: `VeyraHomeQuickActions`). */
private val headerDestinations = listOf(
    VeyraDestination.Movies,
    VeyraDestination.Series,
    VeyraDestination.Live,
    VeyraDestination.Sports,
    VeyraDestination.Collections,
    VeyraDestination.Music,
    VeyraDestination.Podcasts,
    VeyraDestination.Watchlist,
    VeyraDestination.History,
    VeyraDestination.Ask,
    VeyraDestination.Surprise,
    VeyraDestination.Settings,
)

/** Eén titel in de hero-wissel, met het opgezochte clearlogo en de genrenamen. */
private data class HomeSpotlight(val item: CatalogItem, val logoUrl: String?, val genre: String)

/** Een kaart in "Binnenkort": de herinnering met het achtergrondbeeld van TMDB waar dat er is. */
private data class HomeUpcomingCard(val entry: HomeUpcoming, val artUrl: String?)

/** Een kaart in "Collecties": de eigen of bewaarde filmreeks met zijn beeld. */
private data class HomeCollectionCard(val id: String, val name: String, val count: Int, val artUrl: String?)

/** Een "Omdat je ... keek"-rij uit je smaak (Apple: `VeyraNowRail`). */
private data class HomeTasteRail(val label: String, val items: List<CatalogItem>)

/** Een gekozen MDBList-lijst als plank op Home, met de titels al aangevuld via TMDB. */
private data class HomeShelf(val id: Int, val name: String, val items: List<CatalogItem>)

private sealed interface HomeLoad {
    object Loading : HomeLoad
    data class Ready(
        val spotlight: List<HomeSpotlight>,
        val upcoming: List<HomeUpcomingCard>,
        val collections: List<HomeCollectionCard>,
        val tasteRails: List<HomeTasteRail>,
        val trending: List<CatalogItem>,
        val movies: List<CatalogItem>,
        val series: List<CatalogItem>,
    ) : HomeLoad
    data class Failed(val message: String) : HomeLoad
}

private val WideCardWidth = 272.dp

@Composable
fun HomeScreen(
    client: TmdbClient,
    onOpenSettings: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onNavigate: (VeyraDestination) -> Unit = {},
    onOpenCollection: (String) -> Unit = {},
    continueWatching: List<WatchProgressEntry> = emptyList(),
    onContinueWatching: (WatchProgressEntry) -> Unit = {},
    favorites: SavedTitlesStore? = null,
    watchlist: SavedTitlesStore? = null,
    ratings: TitleRatingsStore? = null,
    history: WatchHistoryStore? = null,
    reminders: NowRemindersStore? = null,
    collections: CollectionsStore? = null,
    version: Int = 0,
    privacy: PrivacyGate? = null,
    mdbList: MdbListController? = null,
    musicVideos: MusicVideoStore? = null,
    onOpenMusic: () -> Unit = {},
    social: KronixSocialController? = null,
    kronixActive: Boolean = false,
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

    val privacyLocked = privacy?.isLocked
    val privacyState = privacy?.store?.state
    LaunchedEffect(client, attempt, version, privacyLocked, privacyState) {
        state = HomeLoad.Loading
        state = try {
            val favoriteList = PrivacyFilter.visibleSaved(favorites?.all().orEmpty(), privacy)
            val watchList = PrivacyFilter.visibleSaved(watchlist?.all().orEmpty(), privacy)
            val events = PrivacyFilter.visibleEvents(history?.all().orEmpty(), privacy)
            val ratingMap = ratings?.all().orEmpty()
            val seeds = NowLogic.seeds(favoriteList, watchList, events, limit = HomeLogic.RAIL_SEEDS)
            val seen = NowLogic.seenIds(favoriteList, watchList, events)
            val watchSeries = watchList.filter { !it.isMovie && (it.tmdbId ?: 0) > 0 }.take(12)
            val stamp = System.currentTimeMillis()

            coroutineScope {
                val trendingTask = async { client.trending() }
                val moviesTask = async { client.popularMovies() }
                val seriesTask = async { client.popularSeries() }
                val tasteTasks = seeds.map { seed ->
                    async {
                        val items = runCatching {
                            client.recommendations(seed.kind, seed.tmdbId.toInt())
                        }.getOrDefault(emptyList())
                        val visible = PrivacyFilter.visibleCatalog(items, privacy)
                        HomeTasteRail(
                            label = NowLogic.becauseLabel(seed.title),
                            items = NowLogic.filterUnseen(visible, seen).take(HomeLogic.RAIL_LIMIT),
                        )
                    }
                }
                val airingTasks = watchSeries.map { saved ->
                    async {
                        val airing = runCatching { client.seriesAiring(saved.tmdbId!!.toInt()) }.getOrNull()
                        NowLogic.reminderFromAiring(saved, airing, stamp)
                    }
                }

                val trending = PrivacyFilter.visibleCatalog(trendingTask.await(), privacy)
                val movies = PrivacyFilter.visibleCatalog(moviesTask.await(), privacy)
                val series = PrivacyFilter.visibleCatalog(seriesTask.await(), privacy)
                val tasteRails = tasteTasks.awaitAll().filter { it.items.isNotEmpty() }
                val derived = airingTasks.awaitAll().filterNotNull()

                val storedReminders = PrivacyFilter.visibleReminders(reminders?.all().orEmpty(), privacy)
                val merged = HomeLogic.mergeReminders(storedReminders, derived)
                val upcomingEntries = HomeLogic.upcoming(merged, LocalDate.now())
                val upcomingCards = upcomingEntries.map { entry ->
                    async {
                        val reminder = entry.reminder
                        val kind = if (reminder.isMovie) MediaKind.Movie else MediaKind.Series
                        val tmdbId = reminder.tmdbId?.toInt()?.takeIf { it > 0 }
                        val backdrop = tmdbId?.let { id ->
                            runCatching { client.details(kind, id) }.getOrNull()?.backdropUrl(780)
                        }
                        HomeUpcomingCard(entry, backdrop ?: reminder.posterUrl)
                    }
                }.awaitAll()

                val visibleCollections = collections?.all().orEmpty()
                    .filterNot { privacy?.isCollectionHidden(it.id) == true }
                    .sortedByDescending { it.updatedAt }
                    .take(HomeLogic.COLLECTION_LIMIT)
                val collectionCards = visibleCollections.map { collection ->
                    async {
                        val first = collection.orderedItems.firstOrNull { (it.tmdbId ?: 0) > 0 }
                        val baseKind = first?.let { item -> if (item.kind == MediaKind.Movie) MediaKind.Movie else MediaKind.Series }
                        val derivedArt = if (first != null && baseKind != null) {
                            runCatching { client.details(baseKind, first.tmdbId!!.toInt()) }
                                .getOrNull()
                                ?.backdropUrl(780)
                        } else {
                            null
                        }
                        HomeCollectionCard(
                            id = collection.id,
                            name = collection.name,
                            count = collection.orderedItems.size,
                            artUrl = collection.artworkUrl ?: derivedArt
                                ?: collection.orderedItems.firstOrNull()?.posterUrl,
                        )
                    }
                }.awaitAll()

                val spotlightItems = HomeLogic.spotlight(trending)
                val spotlight = spotlightItems.map { item ->
                    async {
                        val logo = runCatching { client.logoUrl(item.kind, item.id, item.title) }.getOrNull()
                        HomeSpotlight(
                            item = item,
                            logoUrl = logo,
                            genre = HomeLogic.genreLabel(item.kind, item.genreIds),
                        )
                    }
                }.awaitAll()

                HomeLoad.Ready(
                    spotlight = spotlight,
                    upcoming = upcomingCards,
                    collections = collectionCards,
                    tasteRails = tasteRails,
                    trending = trending,
                    movies = movies,
                    series = series,
                )
            }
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
            state = current,
            onOpenItem = onOpenItem,
            onNavigate = onNavigate,
            onOpenCollection = onOpenCollection,
            onRefresh = { attempt += 1 },
            continueWatching = PrivacyFilter.visibleProgress(continueWatching, privacy),
            onContinueWatching = onContinueWatching,
            privacy = privacy,
            shelves = shelves,
            musicVideos = musicVideos,
            onOpenMusic = onOpenMusic,
            social = social,
            kronixActive = kronixActive,
        )
    }
}

@Composable
private fun HomeContent(
    state: HomeLoad.Ready,
    onOpenItem: (CatalogItem) -> Unit,
    onNavigate: (VeyraDestination) -> Unit,
    onOpenCollection: (String) -> Unit,
    onRefresh: () -> Unit,
    continueWatching: List<WatchProgressEntry>,
    onContinueWatching: (WatchProgressEntry) -> Unit,
    privacy: PrivacyGate?,
    shelves: List<HomeShelf>,
    musicVideos: MusicVideoStore? = null,
    onOpenMusic: () -> Unit = {},
    social: KronixSocialController? = null,
    kronixActive: Boolean = false,
) {
    val now = rememberCurrentTime()
    val scope = rememberCoroutineScope()
    val trending = PrivacyFilter.visibleCatalog(state.trending, privacy)
    val movies = PrivacyFilter.visibleCatalog(state.movies, privacy)
    val series = PrivacyFilter.visibleCatalog(state.series, privacy)

    // De planken "Gedeeld met jou" en "Wat vrienden kijken" (Apple: `VeyraSharedItemsSection` en
    // `VeyraFriendsActivitySection`): alleen met Kronix als bron en zodra er iets is.
    LaunchedEffect(social, kronixActive) {
        if (social != null && kronixActive) {
            social.refresh()
            social.refreshActivity()
        }
    }
    val sharedItems = social?.sharedItems.orEmpty()
        .filterNot { it -> privacy != null && privacy.isTitleMarked(it.title) }
    val friendsCards = if (social == null || !kronixActive) {
        emptyList()
    } else {
        val seen = social.activity.filter { it.type != "share" && (privacy == null || !privacy.isTitleMarked(it.title)) }
        KronixSocialRule.groupByFriend(seen).flatMap { group ->
            group.rows.mapNotNull { row ->
                KronixSocialRule.mediaItem(row.activity.contentID, row.activity.title, row.activity.poster)
                    ?.let { item -> Triple(group.friend, row, item) }
            }.take(KronixSocialRule.FRIENDS_CARDS_PER_FRIEND)
        }.take(KronixSocialRule.FRIENDS_CARDS_LIMIT)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        item(key = "header") {
            HomeHeader(now = now, onNavigate = onNavigate)
        }
        if (state.spotlight.isNotEmpty()) {
            item(key = "hero") {
                HomeHero(items = state.spotlight, onOpenItem = onOpenItem)
            }
        }
        if (continueWatching.isNotEmpty()) {
            item(key = "continue") {
                HomeSection(title = "Verder kijken") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(items = continueWatching, key = { it.contentId }) { entry ->
                            WideCard(
                                artUrl = entry.backdropUrl ?: entry.posterUrl,
                                title = entry.seriesTitle?.takeIf { entry.isEpisode } ?: entry.title,
                                subtitle = HomeLogic.continueSubtitle(entry),
                                progress = entry.fraction.coerceIn(0f, 1f),
                                onClick = { onContinueWatching(entry) },
                            )
                        }
                    }
                }
            }
        }
        if (state.upcoming.isNotEmpty()) {
            item(key = "upcoming") {
                HomeSection(title = "Binnenkort", count = state.upcoming.size) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(
                            items = state.upcoming,
                            key = { "upcoming:${it.entry.reminder.titleKey}" },
                        ) { card ->
                            WideCard(
                                artUrl = card.artUrl,
                                title = card.entry.reminder.title,
                                subtitle = card.entry.detail,
                                tag = card.entry.dateLabel,
                                onClick = { onOpenItem(card.entry.reminder.toCatalogItem()) },
                            )
                        }
                    }
                }
            }
        }
        if (state.collections.isNotEmpty()) {
            item(key = "collections") {
                HomeSection(
                    title = "Collecties",
                    count = state.collections.size,
                    actionLabel = "Alles bekijken",
                    onAction = { onNavigate(VeyraDestination.Collections) },
                ) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(items = state.collections, key = { "collection:${it.id}" }) { card ->
                            WideCard(
                                artUrl = card.artUrl,
                                title = card.name,
                                subtitle = HomeLogic.collectionCount(card.count),
                                onClick = { onOpenCollection(card.id) },
                            )
                        }
                    }
                }
            }
        }
        items(items = state.tasteRails, key = { "taste:${it.label}" }) { rail ->
            HomeSection(title = rail.label) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(items = rail.items, key = { "${rail.label}:${it.key}:${it.title}" }) { item ->
                        PosterCard(
                            item = item,
                            onClick = { onOpenItem(item) },
                            modifier = Modifier.width(PosterCardWidth),
                            genre = HomeLogic.genreLabel(item.kind, item.genreIds),
                        )
                    }
                }
            }
        }
        if (kronixActive && sharedItems.isNotEmpty()) {
            item(key = "shared") {
                val unread = social?.unreadCount ?: 0
                HomeSection(
                    title = "Gedeeld met jou",
                    subtitle = if (unread > 0) "$unread nieuw van vrienden" else null,
                ) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(items = sharedItems, key = { "shared:${it.contentID}" }) { shared ->
                            val item = KronixSocialRule.mediaItem(shared.contentID, shared.title, shared.poster)
                            if (item != null) {
                                SocialPosterCard(
                                    item = item,
                                    label = shared.from,
                                    isNew = shared.isNew,
                                    onClick = {
                                        val controller = social
                                        if (controller != null) {
                                            val rec = controller.inbox.firstOrNull { it.contentID == shared.contentID }
                                            if (rec != null) scope.launch { controller.markRead(rec) }
                                        }
                                        onOpenItem(item)
                                    },
                                    onRemove = { scope.launch { social?.hideSharedItem(shared) } },
                                    modifier = Modifier.width(PosterCardWidth),
                                )
                            }
                        }
                    }
                }
            }
        }
        if (kronixActive && friendsCards.isNotEmpty()) {
            item(key = "friends") {
                HomeSection(title = "Wat vrienden kijken") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(
                            items = friendsCards,
                            key = { "friend:${it.first.handle}:${it.third.key}:${it.second.activity.type}:${it.second.activity.at}" },
                        ) { entry ->
                            val (friend, row, item) = entry
                            val episodes = row.episodes.size
                            SocialPosterCard(
                                item = item,
                                label = if (episodes > 1) "${friend.displayName} · $episodes afleveringen" else friend.displayName,
                                isNew = false,
                                onClick = { onOpenItem(item) },
                                onRemove = null,
                                modifier = Modifier.width(PosterCardWidth),
                            )
                        }
                    }
                }
            }
        }
        if (trending.isNotEmpty()) {
            item(key = "trending") {
                HomeSection(title = "Trending nu") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(items = trending, key = { "trending:${it.key}" }) { item ->
                            WideCard(
                                artUrl = item.backdropUrl(780),
                                title = item.title,
                                subtitle = listOfNotNull(
                                    item.year,
                                    HomeLogic.genreLabel(item.kind, item.genreIds).takeIf { it.isNotBlank() },
                                ).joinToString(" · "),
                                onClick = { onOpenItem(item) },
                            )
                        }
                    }
                }
            }
        }
        if (movies.isNotEmpty()) {
            item(key = "movies") {
                HomeSection(
                    title = "Populaire films",
                    actionLabel = "Alles bekijken",
                    onAction = { onNavigate(VeyraDestination.Movies) },
                ) {
                    PosterRow(entries = movies, keyPrefix = "movies", onOpenItem = onOpenItem)
                }
            }
        }
        if (series.isNotEmpty()) {
            item(key = "series") {
                HomeSection(
                    title = "Populaire series",
                    actionLabel = "Alles bekijken",
                    onAction = { onNavigate(VeyraDestination.Series) },
                ) {
                    PosterRow(entries = series, keyPrefix = "series", onOpenItem = onOpenItem)
                }
            }
        }
        items(items = shelves, key = { "mdb:${it.id}" }) { shelf ->
            val visible = PrivacyFilter.visibleCatalog(shelf.items, privacy)
            if (visible.isNotEmpty()) {
                HomeSection(title = shelf.name) {
                    PosterRow(entries = visible, keyPrefix = "mdb:${shelf.id}", onOpenItem = onOpenItem)
                }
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
private fun rememberCurrentTime(): LocalDateTime {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            val wait = 60_000L - (System.currentTimeMillis() % 60_000L)
            delay(wait.coerceAtLeast(1_000L))
        }
    }
    return now
}

@Composable
private fun HomeHeader(now: LocalDateTime, onNavigate: (VeyraDestination) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(items = headerDestinations, key = { it.name }) { dest ->
                QuickAction(dest = dest, onClick = { onNavigate(dest) })
            }
        }
        ClockPill(now = now)
    }
}

@Composable
private fun QuickAction(dest: VeyraDestination, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(13.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(Color.White.copy(alpha = if (hovered) 0.13f else 0.055f))
            .border(0.5.dp, Color.White.copy(alpha = if (hovered) 0.34f else 0.10f), shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = dest.icon,
            contentDescription = null,
            tint = if (hovered) VeyraColors.ice else VeyraColors.cyan,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = dest.title,
            color = Color.White.copy(alpha = if (hovered) 0.98f else 0.86f),
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun ClockPill(now: LocalDateTime) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(Color(0xFF070B11).copy(alpha = 0.74f))
            .border(0.5.dp, Color.White.copy(alpha = 0.12f), shape)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.AccessTime,
            contentDescription = null,
            tint = VeyraColors.ice,
            modifier = Modifier.size(16.dp),
        )
        Column {
            Text(
                text = HomeLogic.clockText(now),
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = HomeLogic.dateText(now),
                color = VeyraColors.cyan,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

/** De hero-wissel: elke titel staat zes seconden (Apple: `VeyraHeroRotation`), hover pauzeert. */
@Composable
private fun HomeHero(items: List<HomeSpotlight>, onOpenItem: (CatalogItem) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var index by remember(items) { mutableStateOf(0) }
    val safeIndex = if (items.isEmpty()) 0 else index.coerceIn(0, items.lastIndex)

    LaunchedEffect(items.size, items, hovered) {
        if (items.size <= 1 || hovered) return@LaunchedEffect
        while (true) {
            delay(HomeLogic.ROTATION_SECONDS * 1000L)
            index = HomeLogic.nextIndex(safeIndexOf(index, items.size), items.size)
        }
    }

    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(420.dp)
            .shadow(
                elevation = if (hovered) 16.dp else 0.dp,
                shape = shape,
                clip = false,
                ambientColor = VeyraColors.cyan.copy(alpha = 0.35f),
                spotColor = VeyraColors.red.copy(alpha = 0.22f),
            )
            .clip(shape)
            .background(VeyraColors.surface)
            .border(
                width = if (hovered) 2.dp else 1.dp,
                brush = if (hovered) VeyraFrame.active else Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.10f))),
                shape = shape,
            )
            .hoverable(interaction),
    ) {
        if (items.isNotEmpty()) {
            Crossfade(targetState = safeIndex, animationSpec = tween(650)) { shown ->
                val spot = items[shown.coerceIn(0, items.lastIndex)]
                HeroSlide(spot = spot, onOpen = { onOpenItem(spot.item) })
            }
            if (items.size > 1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 22.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.indices.forEach { dot ->
                        val selected = dot == safeIndex
                        val dotShape = RoundedCornerShape(4.dp)
                        Box(
                            modifier = Modifier
                                .size(width = if (selected) 22.dp else 7.dp, height = 7.dp)
                                .clip(dotShape)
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
}

private fun safeIndexOf(index: Int, size: Int): Int =
    if (size <= 0) 0 else ((index % size) + size) % size

@Composable
private fun HeroSlide(spot: HomeSpotlight, onOpen: () -> Unit) {
    val item = spot.item
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onOpen,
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
                    listOf(Color.Transparent, Color(0xFF070B11).copy(alpha = 0.88f)),
                ),
            ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 28.dp, end = 120.dp, bottom = 24.dp)
                .widthIn(max = 680.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VeyraButton("Bekijken", onClick = onOpen)
                val meta = listOfNotNull(
                    item.year,
                    spot.genre.takeIf { it.isNotBlank() },
                    if (item.kind == MediaKind.Movie) "Film" else "Serie",
                ).joinToString(" · ")
                Text(
                    text = meta,
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                item.rating?.let { rating ->
                    VeyraPill(text = "★ ${formatRating(rating)}", color = VeyraColors.amber)
                }
            }
            if (item.overview.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = item.overview,
                    color = Color.White.copy(alpha = 0.80f),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(12.dp))
            val logo = spot.logoUrl
            if (logo != null) {
                RemoteImage(
                    url = logo,
                    contentDescription = item.title,
                    modifier = Modifier.width(280.dp).height(84.dp),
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
        }
    }
}

@Composable
private fun HomeSection(
    title: String,
    count: Int? = null,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    // Apple: `VeyraRailHeader` -- cyaan kop, lijn die doorloopt, tekstactie "Alles bekijken"
    // en de telling als klein cijfer achter de lijn in plaats van een pil.
    Column {
        VeyraRailHeader(
            title = title,
            subtitle = subtitle,
            trailing = count?.toString(),
            actionLabel = actionLabel,
            onAction = onAction,
        )
        Spacer(Modifier.height(16.dp))
        content()
    }
}

@Composable
private fun PosterRow(entries: List<CatalogItem>, keyPrefix: String, onOpenItem: (CatalogItem) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(items = entries, key = { "$keyPrefix:${it.key}" }) { item ->
            PosterCard(
                item = item,
                onClick = { onOpenItem(item) },
                modifier = Modifier.width(PosterCardWidth),
                genre = HomeLogic.genreLabel(item.kind, item.genreIds),
            )
        }
    }
}

/**
 * De brede kaart van Home (Apple: `VeyraWideCard` en `VeyraContinueWatchingCard`): 16:9-beeld met
 * daaronder een tekstbalk en optioneel een voortgangslijn met het rode deel dat al gekeken is.
 */
@Composable
private fun WideCard(
    artUrl: String?,
    title: String,
    subtitle: String?,
    tag: String? = null,
    progress: Float? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = VeyraPosterShape
    Box(
        modifier = modifier
            .width(WideCardWidth)
            .aspectRatio(16f / 9f)
            .shadow(
                elevation = if (hovered) 16.dp else 8.dp,
                shape = shape,
                clip = false,
                ambientColor = VeyraColors.cyan.copy(alpha = 0.30f),
                spotColor = VeyraColors.red.copy(alpha = 0.20f),
            )
            .clip(shape)
            .background(VeyraColors.surface)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        RemoteImage(
            url = artUrl,
            contentDescription = title,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        // Donker verloop onderin zodat de clearlogo/titel en de ondertitel op elk beeld leesbaar zijn.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.10f),
                            0.45f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.88f),
                        ),
                    ),
                ),
        )
        if (!tag.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .border(1.dp, VeyraFrame.resting, RoundedCornerShape(50))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = tag.uppercase(),
                    color = Color.White.copy(alpha = 0.90f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                )
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, bottom = if (progress != null) 16.dp else 12.dp),
        ) {
            Text(
                text = title.uppercase(),
                color = Color.White,
                fontSize = 18.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.80f),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (progress != null) {
            VeyraHairline(
                progress = progress.coerceIn(0f, 1f),
                modifier = Modifier.align(Alignment.BottomCenter),
                height = 4.dp,
                tint = VeyraColors.red,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(
                    width = if (hovered) 2.5.dp else 1.dp,
                    brush = if (hovered) VeyraFrame.active else Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.10f))),
                    shape = shape,
                ),
        )
    }
}

/**
 * Een kaart in de planken "Gedeeld met jou" en "Wat vrienden kijken": een gewone poster met de naam
 * van de vriend eronder (Apple: `VeyraFriendsActivitySection.card` en `VeyraSharedItemsSection.card`).
 * Bij "Gedeeld met jou" staat een klein kruisje om een titel weg te zetten; het haalt een
 * aanbeveling bij Kronix weg en verbergt een titel uit een gedeelde lijst alleen op dit toestel.
 */
@Composable
private fun SocialPosterCard(
    item: CatalogItem,
    label: String,
    isNew: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = VeyraPosterShape
    Column(
        modifier = modifier
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .shadow(
                    elevation = if (hovered) 14.dp else 0.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = VeyraColors.cyan.copy(alpha = 0.35f),
                    spotColor = VeyraColors.red.copy(alpha = 0.22f),
                )
                .clip(shape)
                .background(VeyraColors.surface)
                .border(
                    width = if (hovered) 2.5.dp else 1.dp,
                    brush = if (hovered) VeyraFrame.active else Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.10f))),
                    shape = shape,
                ),
        ) {
            RemoteImage(
                url = item.posterUrl(),
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            if (isNew) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .size(9.dp)
                        .clip(RoundedCornerShape(50))
                        .background(VeyraColors.cyan),
                )
            }
            if (onRemove != null && hovered) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xD9070B11))
                        .border(1.dp, VeyraFrame.resting, RoundedCornerShape(50))
                        .clickable(onClick = onRemove),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("×", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp,
        )
        if (label.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                color = VeyraColors.secondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
