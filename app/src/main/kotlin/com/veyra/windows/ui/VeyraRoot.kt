package com.veyra.windows.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.AppSettings
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.SettingsStore
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvRepository
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.personal.NowRemindersStore
import com.veyra.windows.data.personal.PersonalBackupManager
import com.veyra.windows.data.personal.PersonalPreferencesStore
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.TitleRatingsStore
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.playback.IntroDbClient
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.playback.PlaybackSettings
import com.veyra.windows.data.playback.PlaybackSettingsStore
import com.veyra.windows.data.playback.SubtitleService
import com.veyra.windows.data.playback.WatchProgressStore
import com.veyra.windows.data.servers.FormatFilters
import com.veyra.windows.data.servers.FormatFiltersStore
import com.veyra.windows.data.servers.LibraryItem
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.ServerStore
import com.veyra.windows.data.servers.SourceOrderStore
import com.veyra.windows.data.servers.SourceResolver
import com.veyra.windows.data.sports.EspnSportsClient
import com.veyra.windows.data.sports.SportsBadgeStore
import com.veyra.windows.data.sports.SportsHighlight
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.data.sports.SportsStore
import com.veyra.windows.data.sports.SportsTeamDirectory
import com.veyra.windows.data.sports.TheSportsDbClient
import com.veyra.windows.theme.VeyraBackground
import com.veyra.windows.theme.VeyraTheme
import com.veyra.windows.ui.screens.CatalogScreen
import com.veyra.windows.ui.screens.CollectionDetailScreen
import com.veyra.windows.ui.screens.CollectionsScreen
import com.veyra.windows.ui.screens.DetailScreen
import com.veyra.windows.ui.screens.FavoritesScreen
import com.veyra.windows.ui.screens.HistoryScreen
import com.veyra.windows.ui.screens.HomeScreen
import com.veyra.windows.ui.screens.LibraryScreen
import com.veyra.windows.ui.screens.LiveTvScreen
import com.veyra.windows.ui.screens.MultiviewScreen
import com.veyra.windows.ui.screens.PlaceholderScreen
import com.veyra.windows.ui.screens.PlayerScreen
import com.veyra.windows.ui.screens.SearchScreen
import com.veyra.windows.ui.screens.SeriesEpisodesScreen
import com.veyra.windows.ui.screens.SettingsScreen
import com.veyra.windows.ui.screens.SourceSelectionScreen
import com.veyra.windows.ui.screens.SportsScreen
import com.veyra.windows.ui.screens.VeyraNowScreen
import com.veyra.windows.ui.screens.WatchlistScreen

/** De afleveringen van de serie waar de kijker nu in zit, voor "volgende aflevering" na het einde. */
private data class SeriesContext(val series: LibraryItem, val episodes: List<LibraryItem>)

/** Wat Multiview opent: de hele zenderlijst om in te wisselen en de vakken die al gevuld zijn. */
private data class MultiviewLaunch(val all: List<IptvChannel>, val initial: List<IptvChannel>)

private fun buildPlaybackRequest(target: PlaybackTarget, source: PlayableSource): PlaybackRequest {
    val query = target.query
    val isEpisode = query.isEpisode && query.season != null && query.episode != null
    val contentId = PlaybackRequest.contentId(
        tmdbId = query.tmdbId,
        isEpisode = isEpisode,
        season = query.season,
        episode = query.episode,
        fallbackKey = target.libraryItem?.id ?: query.title,
    )
    return PlaybackRequest(
        source = source,
        title = target.title,
        subtitle = target.subtitle,
        seriesTitle = if (isEpisode) query.title else null,
        queryTitle = query.title,
        year = query.year,
        season = if (isEpisode) query.season else null,
        episode = if (isEpisode) query.episode else null,
        tmdbId = query.tmdbId,
        imdbId = query.imdbId,
        posterUrl = target.posterUrl,
        backdropUrl = target.backdropUrl,
        imageHeaders = target.imageHeaders,
        contentId = contentId,
    )
}

/**
 * Een ESPN-highlight als speelbare bron: rechtstreeks het mp4-adres van ESPN, zonder voortgang of
 * kijkgeschiedenis in `progress.json` te schrijven (Apple speelt highlights op dezelfde manier af).
 */
private fun buildSportsHighlightRequest(highlight: SportsHighlight, match: SportsMatch): PlaybackRequest {
    val source = PlayableSource(
        id = "sports:${highlight.id}",
        serverId = "sports",
        serverName = "ESPN",
        name = highlight.headline,
        description = "${match.home.name} – ${match.away.name}",
        url = highlight.videoUrl,
        group = "Sport",
    )
    return PlaybackRequest(
        source = source,
        title = highlight.headline,
        subtitle = "${match.league.name} · ${match.home.name} – ${match.away.name}",
        queryTitle = highlight.headline,
        posterUrl = highlight.thumbnailUrl,
        backdropUrl = highlight.thumbnailUrl,
        contentId = "local:sports:${highlight.id}",
    )
}

/** De eerstvolgende aflevering na [current] in de lijst van de serie, gesorteerd op seizoen en aflevering. */
private fun nextEpisodeAfter(context: SeriesContext?, current: PlaybackRequest): LibraryItem? {
    if (context == null || !current.isEpisode) return null
    val sorted = context.episodes
        .filter { it.season != null && it.episode != null }
        .sortedWith(compareBy<LibraryItem>({ it.season }, { it.episode }))
    val index = sorted.indexOfFirst { it.season == current.season && it.episode == current.episode }
    if (index < 0) return null
    return sorted.getOrNull(index + 1)
}

@Composable
fun VeyraRoot() {
    val settingsStore = remember { SettingsStore() }
    val serverStore = remember { ServerStore() }
    val filterStore = remember { FormatFiltersStore() }
    val sourceOrderStore = remember { SourceOrderStore() }
    val sourceResolver = remember { SourceResolver() }
    val iptvStore = remember { IptvStore() }
    val sportsStore = remember { SportsStore() }
    val espnClient = remember { EspnSportsClient() }
    val sportsDbClient = remember { TheSportsDbClient() }
    val sportsBadgeStore = remember { SportsBadgeStore() }
    val sportsTeamDirectory = remember { SportsTeamDirectory(espnClient) }
    val iptvRepository = remember { IptvRepository() }
    val playbackSettingsStore = remember { PlaybackSettingsStore() }
    val progressStore = remember { WatchProgressStore() }
    val dataDir = remember { AppPaths.dataDir() }
    val favoritesStore = remember { SavedTitlesStore(dataDir.resolve("favorites.json")) }
    val watchlistStore = remember {
        SavedTitlesStore(dataDir.resolve("watchlist.json"), limit = SavedTitlesStore.MAX_WATCHLIST)
    }
    val ratingsStore = remember { TitleRatingsStore(dataDir.resolve("ratings.json")) }
    val collectionsStore = remember { CollectionsStore(dataDir.resolve("collections.json")) }
    val historyStore = remember { WatchHistoryStore(dataDir.resolve("history.json")) }
    val personalPrefs = remember { PersonalPreferencesStore(dataDir.resolve("personal.json")) }
    val remindersStore = remember { NowRemindersStore(dataDir.resolve("reminders.json")) }
    val backupManager = remember {
        PersonalBackupManager(
            favorites = favoritesStore,
            watchlist = watchlistStore,
            ratings = ratingsStore,
            collections = collectionsStore,
            history = historyStore,
            reminders = remindersStore,
            preferences = personalPrefs,
            backupDir = dataDir.resolve("backups"),
        )
    }
    var personalVersion by remember { mutableIntStateOf(0) }
    val personalChanged: () -> Unit = { personalVersion++ }
    var favoriteSort by remember { mutableStateOf(personalPrefs.loadFavoriteSort()) }
    var openCollectionId by remember { mutableStateOf<String?>(null) }
    var settings by remember { mutableStateOf(settingsStore.load()) }
    var accounts by remember { mutableStateOf(serverStore.load()) }
    var formatFilters by remember { mutableStateOf(filterStore.load()) }
    var playbackSettings by remember { mutableStateOf(playbackSettingsStore.load()) }
    var destination by remember { mutableStateOf(VeyraDestination.Home) }
    var detail by remember { mutableStateOf<CatalogItem?>(null) }
    var selection by remember { mutableStateOf<PlaybackTarget?>(null) }
    var librarySeries by remember { mutableStateOf<Pair<LibraryItem, MediaServerAccount>?>(null) }
    var seriesContext by remember { mutableStateOf<SeriesContext?>(null) }
    var playing by remember { mutableStateOf<PlaybackRequest?>(null) }
    var multiview by remember { mutableStateOf<MultiviewLaunch?>(null) }
    var liveOnFinished by remember { mutableStateOf<((Long) -> Unit)?>(null) }
    var liveStartedAt by remember { mutableStateOf<Long?>(null) }
    val subtitleService = remember { SubtitleService { playbackSettings } }
    val introDb = remember { IntroDbClient(apiKey = { playbackSettings.introDbApiKey }) }
    val client = remember(settings.tmdbReadAccessToken, settings.language, settings.region) {
        TmdbClient(
            token = settings.tmdbReadAccessToken,
            language = settings.language,
            region = settings.region,
        )
    }
    val openItem: (CatalogItem) -> Unit = {
        librarySeries = null
        selection = null
        detail = it
    }
    val openSettings: () -> Unit = {
        detail = null
        selection = null
        librarySeries = null
        destination = VeyraDestination.Settings
    }
    val updateAccounts: (List<MediaServerAccount>) -> Unit = { updated ->
        if (runCatching { serverStore.save(updated) }.isSuccess) {
            accounts = updated
            sourceResolver.forgetAll()
        }
    }
    val updateFormatFilters: (FormatFilters) -> Unit = { updated ->
        runCatching { filterStore.save(updated) }
        formatFilters = updated
    }
    val updatePlaybackSettings: (PlaybackSettings) -> Unit = { updated ->
        runCatching { playbackSettingsStore.save(updated) }
        playbackSettings = updated
    }

    VeyraTheme {
        Box(Modifier.fillMaxSize()) {
            val activeRequest = playing
            if (activeRequest != null) {
                val nextEpisode = nextEpisodeAfter(seriesContext, activeRequest)
                val nextLabel = nextEpisode?.displayTitle
                PlayerScreen(
                    request = activeRequest,
                    settings = playbackSettings,
                    onSettingsChange = updatePlaybackSettings,
                    progressStore = progressStore,
                    historyStore = historyStore,
                    subtitleService = subtitleService,
                    introDb = introDb,
                    nextEpisodeLabel = nextLabel,
                    onNextEpisode = if (nextEpisode != null && seriesContext != null) {
                        {
                            val context = seriesContext
                            if (context != null) {
                                personalChanged()
                                playing = null
                                selection = PlaybackTarget.libraryEpisode(context.series, nextEpisode)
                            }
                        }
                    } else {
                        null
                    },
                    onClose = {
                        val finished = liveOnFinished
                        val started = liveStartedAt
                        liveOnFinished = null
                        liveStartedAt = null
                        playing = null
                        if (finished != null && started != null) {
                            val watched = ((System.currentTimeMillis() - started) / 1000).coerceAtLeast(0)
                            runCatching { finished(watched) }
                        }
                        personalChanged()
                    },
                )
            } else if (multiview != null) {
                val launch = multiview
                if (launch != null) {
                    Box(Modifier.fillMaxSize()) {
                        VeyraBackground()
                        MultiviewScreen(
                            allChannels = launch.all,
                            initial = launch.initial,
                            volume = playbackSettings.volume,
                            onClose = { multiview = null },
                        )
                    }
                }
            } else {
                VeyraBackground()
                Row(Modifier.fillMaxSize()) {
                    VeyraSidebar(
                        destination = destination,
                        onSelect = { selected ->
                            destination = selected
                            detail = null
                            selection = null
                            librarySeries = null
                            openCollectionId = null
                        },
                    )
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        val selectedSource = selection
                        val selectedSeries = librarySeries
                        val selectedItem = detail
                        when {
                            selectedSource != null -> SourceSelectionScreen(
                                target = selectedSource,
                                accounts = accounts,
                                formatFilters = formatFilters,
                                sourceOrderStore = sourceOrderStore,
                                resolver = sourceResolver,
                                iptvProviders = iptvStore.state.providers,
                                onBack = { selection = null },
                                onOpenSettings = openSettings,
                                onPlay = { source -> playing = buildPlaybackRequest(selectedSource, source) },
                            )
                            selectedSeries != null -> SeriesEpisodesScreen(
                                series = selectedSeries.first,
                                account = selectedSeries.second,
                                onBack = { librarySeries = null },
                                onEpisode = { series, episode ->
                                    seriesContext = SeriesContext(series, emptyList())
                                    selection = PlaybackTarget.libraryEpisode(series, episode)
                                },
                                onEpisodes = { episodes ->
                                    seriesContext = SeriesContext(selectedSeries.first, episodes)
                                },
                            )
                            selectedItem != null -> DetailScreen(
                                item = selectedItem,
                                accounts = accounts,
                                resolver = sourceResolver,
                                client = client,
                                favorites = favoritesStore,
                                watchlist = watchlistStore,
                                ratings = ratingsStore,
                                collections = collectionsStore,
                                history = historyStore,
                                personalVersion = personalVersion,
                                onPersonalChange = personalChanged,
                                onOpenItem = openItem,
                                onBack = { detail = null },
                                onOpenSettings = openSettings,
                                onSelectSources = { item -> selection = PlaybackTarget.catalog(item) },
                                onSelectEpisode = { catalog, episode ->
                                    selection = PlaybackTarget.catalogEpisode(catalog, episode)
                                },
                                onEpisodes = { catalog, episodes ->
                                    val seriesItem = LibraryItem(
                                        id = "tmdb:${catalog.id}",
                                        serverId = "",
                                        type = "Series",
                                        name = catalog.title,
                                        year = catalog.year?.toIntOrNull(),
                                        tmdbId = catalog.id.toLong().takeIf { it > 0 },
                                        imageUrl = catalog.posterUrl(),
                                        backdropUrl = catalog.backdropUrl(),
                                    )
                                    seriesContext = SeriesContext(seriesItem, episodes)
                                },
                            )
                            openCollectionId != null -> CollectionDetailScreen(
                                collectionId = openCollectionId!!,
                                collections = collectionsStore,
                                watchedKeys = remember(personalVersion, historyStore) { historyStore.watchedKeys() },
                                version = personalVersion,
                                onBack = { openCollectionId = null },
                                onOpenItem = openItem,
                                onPersonalChange = personalChanged,
                            )
                            else -> when (destination) {
                                VeyraDestination.Home -> HomeScreen(
                                    client = client,
                                    onOpenSettings = openSettings,
                                    onOpenItem = openItem,
                                    continueWatching = progressStore.continueWatching(),
                                    onContinueWatching = { entry -> selection = PlaybackTarget.fromProgress(entry) },
                                )
                                VeyraDestination.Now -> VeyraNowScreen(
                                    client = client,
                                    favorites = favoritesStore,
                                    watchlist = watchlistStore,
                                    ratings = ratingsStore,
                                    history = historyStore,
                                    reminders = remindersStore,
                                    version = personalVersion,
                                    onPersonalChange = personalChanged,
                                    onOpenItem = openItem,
                                    onOpenSettings = openSettings,
                                )
                                VeyraDestination.Movies -> CatalogScreen(
                                    kind = MediaKind.Movie,
                                    client = client,
                                    onOpenSettings = openSettings,
                                    onOpenItem = openItem,
                                )
                                VeyraDestination.Series -> CatalogScreen(
                                    kind = MediaKind.Series,
                                    client = client,
                                    onOpenSettings = openSettings,
                                    onOpenItem = openItem,
                                )
                                VeyraDestination.Library -> LibraryScreen(
                                    accounts = accounts,
                                    onOpenSettings = openSettings,
                                    onOpenMovie = { movie -> selection = PlaybackTarget.libraryMovie(movie) },
                                    onOpenSeries = { series, account -> librarySeries = series to account },
                                )
                                VeyraDestination.Favorites -> FavoritesScreen(
                                    favorites = favoritesStore,
                                    sort = favoriteSort,
                                    onSortChange = { option ->
                                        favoriteSort = option
                                        personalPrefs.saveFavoriteSort(option)
                                    },
                                    onOpenItem = openItem,
                                    version = personalVersion,
                                )
                                VeyraDestination.Watchlist -> WatchlistScreen(
                                    watchlist = watchlistStore,
                                    onOpenItem = openItem,
                                    version = personalVersion,
                                )
                                VeyraDestination.History -> HistoryScreen(
                                    history = historyStore,
                                    progressStore = progressStore,
                                    version = personalVersion,
                                    onOpenItem = openItem,
                                    onPersonalChange = personalChanged,
                                )
                                VeyraDestination.Collections -> CollectionsScreen(
                                    client = client,
                                    collections = collectionsStore,
                                    version = personalVersion,
                                    onOpen = { id -> openCollectionId = id },
                                    onPersonalChange = personalChanged,
                                )
                                VeyraDestination.Search -> SearchScreen(
                                    client = client,
                                    onOpenSettings = openSettings,
                                    onOpenItem = openItem,
                                )
                                VeyraDestination.Live -> LiveTvScreen(
                                    store = iptvStore,
                                    repository = iptvRepository,
                                    onPlayLive = { request, onFinished ->
                                        liveOnFinished = onFinished
                                        liveStartedAt = System.currentTimeMillis()
                                        playing = request
                                    },
                                    onOpenMultiview = { all, chosen ->
                                        multiview = MultiviewLaunch(all, chosen)
                                    },
                                    onOpenSettings = openSettings,
                                )
                                VeyraDestination.Sports -> SportsScreen(
                                    store = sportsStore,
                                    client = espnClient,
                                    sportsDb = sportsDbClient,
                                    badgeStore = sportsBadgeStore,
                                    onPlayHighlight = { highlight, match ->
                                        playing = buildSportsHighlightRequest(highlight, match)
                                    },
                                    onOpenSettings = openSettings,
                                )
                                VeyraDestination.Settings -> SettingsScreen(
                                    settings = settings,
                                    settingsPath = settingsStore.path.toString(),
                                    serverStorePath = serverStore.path.toString(),
                                    accounts = accounts,
                                    onAccountsChange = updateAccounts,
                                    formatFilters = formatFilters,
                                    onFormatFiltersChange = updateFormatFilters,
                                    sourceOrderStore = sourceOrderStore,
                                    iptvStore = iptvStore,
                                    iptvRepository = iptvRepository,
                                    sportsStore = sportsStore,
                                    sportsTeamDirectory = sportsTeamDirectory,
                                    sportsDb = sportsDbClient,
                                    backupManager = backupManager,
                                    personalVersion = personalVersion,
                                    onPersonalChange = personalChanged,
                                    onSave = { updated: AppSettings ->
                                        val ok = runCatching { settingsStore.save(updated) }.isSuccess
                                        if (ok) settings = updated
                                        ok
                                    },
                                    onBack = { destination = VeyraDestination.Home },
                                )
                                else -> PlaceholderScreen(destination)
                            }
                        }
                    }
                }
            }
        }
    }
}
