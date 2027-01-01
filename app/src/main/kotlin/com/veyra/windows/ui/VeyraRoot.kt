package com.veyra.windows.ui

import com.veyra.windows.data.iptv.IptvAccounts
import com.veyra.windows.data.iptv.IptvVodSourceProvider
import com.veyra.windows.data.iptv.IptvPlayback
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.AppSettings
import com.veyra.windows.data.home.UserActivity
import com.veyra.windows.data.diagnostics.AppHealth
import com.veyra.windows.data.diagnostics.AppHealthLog
import com.veyra.windows.data.diagnostics.AppHealthWatcher
import com.veyra.windows.data.diagnostics.LiveFallbackKind
import com.veyra.windows.data.AppInfo
import com.veyra.windows.data.diagnostics.LiveMeasurementCenter
import com.veyra.windows.data.diagnostics.SportMeasurementCenter
import com.veyra.windows.data.diagnostics.TechnicalEventCenter
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.ask.SurpriseShownStore
import com.veyra.windows.data.ask.SurpriseTasteStore
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.SettingsStore
import com.veyra.windows.data.StreamingProvider
import com.veyra.windows.data.TmdbBuildConfig
import com.veyra.windows.data.TitleArtworkOptions
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.poster.PosterEnrichmentStore
import com.veyra.windows.data.personal.AgeSuitability
import com.veyra.windows.ui.screens.KidsProfileBlocked
import com.veyra.windows.data.settings.GeneralDisplaySettings
import com.veyra.windows.data.settings.MetadataRatingIconCatalog
import com.veyra.windows.data.settings.RatingVisibility
import com.veyra.windows.data.settings.VeyraClock
import com.veyra.windows.data.home.StreamingStore
import com.veyra.windows.data.home.HomeGuideRow
import com.veyra.windows.data.home.HomeLayoutStore
import com.veyra.windows.data.home.ProgrammeAlertCenter
import com.veyra.windows.data.home.ProgrammeAlertOverlay
import com.veyra.windows.data.home.ProgrammeGuideSnapshot
import com.veyra.windows.data.home.loadProgrammeGuide
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvRepository
import com.veyra.windows.data.iptv.GuideLogic
import com.veyra.windows.data.iptv.LiveArchiveFallback
import com.veyra.windows.data.iptv.LiveEpisodeWatch
import com.veyra.windows.data.iptv.LiveChannelFallback
import com.veyra.windows.data.iptv.LiveZapList
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.data.iptv.SeenBroadcastRule
import com.veyra.windows.data.iptv.favoriteGuideRows
import com.veyra.windows.data.iptv.liveChannelRequest
import com.veyra.windows.data.kronix.KronixController
import com.veyra.windows.data.kronix.KronixHomeRails
import com.veyra.windows.data.kronix.KronixHomeRule
import com.veyra.windows.data.kronix.KronixStore
import com.veyra.windows.data.kronix.MusicVideoQueueSync
import com.veyra.windows.data.mdblist.MdbListController
import com.veyra.windows.data.musicvideo.MusicVideoPlayer
import com.veyra.windows.data.musicvideo.MusicVideoStore
import com.veyra.windows.data.mdblist.MdbListStore
import com.veyra.windows.data.shelves.ShelvesController
import com.veyra.windows.data.shelves.UserShelfStore
import com.veyra.windows.data.simkl.SimklController
import com.veyra.windows.data.simkl.SimklStore
import com.veyra.windows.data.notify.DesktopNotifier
import com.veyra.windows.data.notify.NotificationLogStore
import com.veyra.windows.data.notify.NotificationPlanner
import com.veyra.windows.data.notify.NotificationRunner
import com.veyra.windows.data.lighting.HueLightSession
import com.veyra.windows.data.lighting.HueLightStore
import com.veyra.windows.data.lighting.VeyraLights
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.artwork.ArtworkOverrideStore
import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.artwork.ClearLogoStore
import com.veyra.windows.data.artwork.TextlessArtworkStore
import com.veyra.windows.data.artwork.TitledPosterStore
import com.veyra.windows.data.kronix.KronixConfiguration
import com.veyra.windows.data.personal.HiddenTitlesStore
import com.veyra.windows.data.personal.WatchMemoryStore
import com.veyra.windows.data.personal.NowDismissals
import com.veyra.windows.data.personal.NowQueueStore
import com.veyra.windows.data.personal.NowRemindersStore
import com.veyra.windows.data.personal.PersonalBackupManager
import com.veyra.windows.data.personal.PersonalPreferencesStore
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.TasteChoices
import com.veyra.windows.data.personal.TitleRatingsStore
import com.veyra.windows.data.personal.TitleKey
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.personal.WatchedEdit
import com.veyra.windows.data.personal.buildWatchedStatus
import com.veyra.windows.data.personal.JournalStore
import com.veyra.windows.data.playback.AfterWatchRule
import com.veyra.windows.data.playback.AfterWatchStore
import com.veyra.windows.data.playback.IntroDbClient
import com.veyra.windows.data.playback.NextEpisode
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.playback.PlaybackSettings
import com.veyra.windows.data.playback.PlaybackSettingsStore
import com.veyra.windows.data.playback.SubtitleService
import com.veyra.windows.data.playback.TrackMemoryStore
import com.veyra.windows.data.playback.WatchProgressEntry
import com.veyra.windows.data.playback.WatchProgressStore
import com.veyra.windows.data.podcast.PodcastPlayer
import com.veyra.windows.data.podcast.PodcastSearchClient
import com.veyra.windows.data.podcast.PodcastStore
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.servers.SourceReliability
import com.veyra.windows.data.servers.SourceReliabilityStore
import com.veyra.windows.data.servers.FormatFilters
import com.veyra.windows.data.servers.FormatFiltersStore
import com.veyra.windows.data.servers.FormatFilterRules
import com.veyra.windows.data.servers.LibraryItem
import com.veyra.windows.data.servers.LibraryService
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.ShelfSourceIndex
import com.veyra.windows.data.servers.ServerStore
import com.veyra.windows.data.servers.SourceOrderStore
import com.veyra.windows.data.servers.StreamBitrateCap
import com.veyra.windows.data.servers.SourceResolver
import com.veyra.windows.data.search.SearchHistoryStore
import com.veyra.windows.data.sports.EspnSportsClient
import com.veyra.windows.data.sports.GoalAlertCenter
import com.veyra.windows.data.sports.GoalAlertOverlay
import com.veyra.windows.data.sports.SportsBadgeStore
import com.veyra.windows.data.sports.SportsHighlight
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.data.sports.SportsStore
import com.veyra.windows.data.sports.SportsTeamDirectory
import com.veyra.windows.data.sports.TheSportsDbClient
import com.veyra.windows.data.trakt.TraktCalendarEntry
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.trakt.TraktStore
import com.veyra.windows.data.updater.UpdateController
import com.veyra.windows.data.updater.UpdateUiState
import com.veyra.windows.theme.VeyraBackground
import com.veyra.windows.theme.VeyraTheme
import com.veyra.windows.ui.screens.AskScreen
import com.veyra.windows.ui.screens.CatalogScreen
import com.veyra.windows.ui.screens.CollectionDetailScreen
import com.veyra.windows.ui.screens.CollectionsScreen
import com.veyra.windows.ui.screens.DetailScreen
import com.veyra.windows.ui.screens.StreamingCatalogScreen
import com.veyra.windows.ui.screens.FavoritesScreen
import com.veyra.windows.ui.screens.HistoryScreen
import com.veyra.windows.ui.screens.HomeScreen
import com.veyra.windows.ui.screens.LibraryScreen
import com.veyra.windows.ui.screens.LiveTvScreen
import com.veyra.windows.ui.screens.MultiviewScreen
import com.veyra.windows.ui.screens.AfterWatchSuggestion
import com.veyra.windows.ui.screens.ArtworkPickerDialog
import com.veyra.windows.ui.screens.SimilarTitlesDialog
import com.veyra.windows.ui.screens.SimilarAfterWatchOverlay
import com.veyra.windows.ui.screens.MusicVideoPlayerOverlay
import com.veyra.windows.ui.screens.MusicVideosScreen
import com.veyra.windows.ui.screens.OfficialCollectionScreen
import com.veyra.windows.ui.screens.PlaceholderScreen
import com.veyra.windows.ui.screens.SociaalScreen
import com.veyra.windows.ui.screens.PersonDetailScreen
import com.veyra.windows.ui.screens.PlayerScreen
import com.veyra.windows.ui.screens.PodcastMiniBar
import com.veyra.windows.ui.screens.PodcastsScreen
import com.veyra.windows.ui.screens.SearchScreen
import com.veyra.windows.ui.screens.SeriesEpisodesScreen
import com.veyra.windows.ui.screens.SettingsScreen
import com.veyra.windows.ui.screens.SimklScreen
import com.veyra.windows.ui.screens.SourceSelectionScreen
import com.veyra.windows.data.sports.SportChannelMatcher
import com.veyra.windows.data.sports.SportChannelsClient
import com.veyra.windows.data.sports.SportChannelsRequest
import com.veyra.windows.ui.screens.SportsScreen
import com.veyra.windows.ui.screens.SurpriseScreen
import com.veyra.windows.ui.screens.TraktScreen
import com.veyra.windows.ui.screens.VeyraNowScreen
import com.veyra.windows.ui.screens.WatchlistScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay

/** Zoveel beelden per meetbeurt: op 60 Hz één seconde. */
private const val FRAMES_PER_RUN = 60

/** Eén regel per afspeelbeurt in het logboek, zonder titel of bron. */
private fun logPlayback(measurement: com.veyra.windows.data.diagnostics.PlaybackMeasurement) {
    val picture = measurement.firstFrameMs?.let { "beeld na $it ms" } ?: "geen beeld"
    val waits = if (measurement.rebufferCount > 0) ", ${measurement.rebufferCount} keer wachten, samen ${measurement.rebufferMs} ms" else ""
    val text = "${measurement.kindLabel}: $picture, ${measurement.watchedSeconds.toInt()} s gekeken$waits, einde ${measurement.endReason}"
    if (measurement.firstFrameMs == null || measurement.rebufferCount > 0 || measurement.endReason == "error") {
        AppHealthLog.warn(text, "player")
    } else {
        AppHealthLog.info(text, "player")
    }
}

/** Wat Multiview opent: de hele zenderlijst om in te wisselen, de vakken die al gevuld zijn en je favorieten. */
private data class MultiviewLaunch(
    val all: List<IptvChannel>,
    val initial: List<IptvChannel>,
    val favorites: List<IptvChannel> = emptyList(),
)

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
        originalLanguage = target.originalLanguage,
        posterUrl = target.posterUrl,
        backdropUrl = target.backdropUrl,
        imageHeaders = target.imageHeaders,
        contentId = contentId,
        genres = target.genres,
        overview = target.overview,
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

@Composable
fun VeyraRoot(
    onActivateWindow: () -> Unit = {},
    isFullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    /** Het kleine speelvenster dat altijd bovenop staat (Apple's Mac-speler: "Beeld in beeld"). */
    isFloating: Boolean = false,
    onFloatingChange: (Boolean) -> Unit = {},
    onMoveWindow: (Float, Float) -> Unit = { _, _ -> },
    onMinimizeWindow: () -> Unit = {},
    onToggleMaximizeWindow: () -> Unit = {},
    windowMaximized: Boolean = false,
    /** Of het venster te zien is; een geminimaliseerd venster tekent niet en telt dus niet mee in de metingen. */
    windowVisible: Boolean = true,
    onQuitApplication: () -> Unit = {},
    onHomeReady: () -> Unit = {},
) {
    val settingsStore = remember { SettingsStore() }
    val updateController = remember { UpdateController() }
    val serverStore = remember { ServerStore() }
    val filterStore = remember { FormatFiltersStore() }
    val sourceOrderStore = remember { SourceOrderStore() }
    val sourceResolver = remember { SourceResolver() }
    val iptvStore = remember { IptvStore() }
    val sportsStore = remember { SportsStore() }
    val espnClient = remember { EspnSportsClient() }
    val goalAlertCenter = remember { GoalAlertCenter(espnClient) }
    val sportsDbClient = remember { TheSportsDbClient() }
    val sportsBadgeStore = remember { SportsBadgeStore() }
    val sportsTeamDirectory = remember { SportsTeamDirectory(espnClient) }
    val iptvRepository = remember { IptvRepository() }
    val playbackSettingsStore = remember { PlaybackSettingsStore() }
    val afterWatchStore = remember { AfterWatchStore() }
    val dataDir = remember { AppPaths.dataDir() }
    // Kijkprofielen (Apple: `VeyraWatchProfiles`), lokaal in `profiles.json`.
    val profilesStore = remember { com.veyra.windows.data.personal.WatchProfilesStore(dataDir.resolve("profiles.json")) }
    val progressStore = remember { WatchProgressStore(profile = { profilesStore.active }) }
    // Live tv-voorkeuren (Apple: `IPTVPlaybackSettingsDefaults`): gidsthema, buffering,
    // catch-up-correctie en verversintervallen, bewaard in `iptv-settings.json`.
    remember { IptvPlayback.configure(dataDir.resolve("iptv-settings.json")) }
    remember(dataDir) {
        SourceReliabilityStore(dataDir.resolve("source-reliability.json")).also { SourceReliability.store = it }
    }
    val favoritesStore = remember { SavedTitlesStore(dataDir.resolve("favorites.json")) }
    val watchlistStore = remember {
        SavedTitlesStore(dataDir.resolve("watchlist.json"), limit = SavedTitlesStore.MAX_WATCHLIST)
    }
    val ratingsStore = remember { TitleRatingsStore(dataDir.resolve("ratings.json")) }
    val collectionsStore = remember { CollectionsStore(dataDir.resolve("collections.json")) }
    val streamingStore = remember { StreamingStore(dataDir.resolve("streaming.json")) }
    val historyStore = remember { WatchHistoryStore(dataDir.resolve("history.json"), profile = { profilesStore.active }) }
    remember(profilesStore, historyStore, progressStore) {
        profilesStore.onRemoved = { name ->
            historyStore.removeProfile(name)
            progressStore.removeProfile(name)
        }
    }
    // Onthouden audiotaal en ondertitel per titel/serie en de ondertitelgewoonte per audiotaal
    // (Apple: `VeyraPlaybackChoiceMemory`, `VeyraAudioMemory` en `VeyraSubtitleMind`).
    val trackMemoryStore = remember { TrackMemoryStore(dataDir.resolve("track-memory.json")) }
    val subtitleSyncStore = remember {
        com.veyra.windows.data.playback.SubtitleSyncStore(dataDir.resolve("subtitle-sync.json"))
    }
    val journalStore = remember {
        JournalStore(dataDir.resolve("journal.json"), profile = { profilesStore.active })
    }
    val personalPrefs = remember { PersonalPreferencesStore(dataDir.resolve("personal.json")) }
    val searchHistoryStore = remember {
        SearchHistoryStore(dataDir.resolve("search-history.json"), profile = { profilesStore.active })
    }
    val traktStore = remember { TraktStore(dataDir.resolve("trakt.json")) }
    val traktController = remember { TraktController(traktStore) }
    val simklStore = remember { SimklStore(dataDir.resolve("simkl.json")) }
    val simklController = remember { SimklController(simklStore) }
    val mdbListStore = remember { MdbListStore(dataDir.resolve("mdblist.json")) }
    val mdbListController = remember { MdbListController(mdbListStore) }
    // Eigen planken en mappen (Apple: `UserShelfStore`, Google TV: `UserShelfStore`), in `shelves.json`.
    val shelvesController = remember { ShelvesController(UserShelfStore(dataDir.resolve("shelves.json"))) }
    val artworkStore = remember {
        ArtworkOverrideStore(dataDir.resolve("artwork-overrides.json")).also { ArtworkOverrides.store = it }
    }
    // Verborgen titels in Verder kijken/Binnenkort (`VeyraHiddenTitles`): lokaal en via Kronix.
    val hiddenTitlesStore = remember { HiddenTitlesStore(dataDir.resolve("hidden-titles.json")) }
    val episodeOrderingStore = remember { com.veyra.windows.data.EpisodeOrderingStore(dataDir.resolve("episode-orderings.json")) }
    val podcastStore = remember { PodcastStore() }
    val musicVideoStore = remember { MusicVideoStore(dataDir.resolve("musicvideos.json")) }
    val kronixController = remember {
        KronixController(
            store = KronixStore(dataDir.resolve("kronix.json")),
            historyStore = historyStore,
            progressStore = progressStore,
            favorites = favoritesStore,
            watchlist = watchlistStore,
            ratings = ratingsStore,
            artwork = artworkStore,
            hiddenTitles = hiddenTitlesStore,
            journal = journalStore,
            collections = collectionsStore,
            podcasts = podcastStore,
            musicVideos = musicVideoStore,
        )
    }
    // Een eigen beeldkeuze gaat (met een korte wachttijd) naar Kronix; wat van Kronix binnenkomt
    // schrijft de store zelf en telt niet als een nieuwe keuze (Apple: `.artworkOverridesChanged`).
    // En verbergen/weer tonen gaat dezelfde weg op (Apple: `VeyraHiddenTitles.pushToKronix`/`unhideInKronix`).
    DisposableEffect(kronixController, artworkStore, hiddenTitlesStore, collectionsStore, podcastStore, musicVideoStore) {
        artworkStore.onChanged = { kronixController.onArtworkChanged() }
        collectionsStore.onLocalChange = { kronixController.onCollectionsChanged() }
        podcastStore.onLocalChange = { kronixController.onPodcastsChanged() }
        musicVideoStore.onListsChanged = { kronixController.onMusicVideoListsChanged() }
        hiddenTitlesStore.onLocalChange = { key, title, hidden ->
            if (hidden) kronixController.onHidden(key, title) else kronixController.onUnhidden(key)
        }
        journalStore.onChanged = { key, title, _ -> kronixController.onJournalChanged(key, title) }
        onDispose {
            artworkStore.onChanged = null
            collectionsStore.onLocalChange = null
            podcastStore.onLocalChange = null
            musicVideoStore.onListsChanged = null
            hiddenTitlesStore.onLocalChange = null
            journalStore.onChanged = null
            kronixController.close()
        }
    }
    // Philips Hue-verlichting: instellingen en sleutel laden, en de lichtsessie als luisteraar van de speler zetten.
    remember {
        runCatching {
            HueLightStore.init(dataDir)
            VeyraLights.coordinator = HueLightSession
        }
        true
    }
    val podcastPlayer = remember { PodcastPlayer(podcastStore) }
    val podcastSearch = remember {
        PodcastSearchClient(
            keyProvider = { podcastStore.podcastIndexKey() },
            secretProvider = { podcastStore.podcastIndexSecret() },
        )
    }
    val remindersStore = remember { NowRemindersStore(dataDir.resolve("reminders.json")) }
    // "Leer Veyra kennen met zes keuzes" (Apple: `VeyraPairwiseTasteStore`): de keuzes en het model.
    val pairwiseTasteStore = remember {
        com.veyra.windows.data.personal.PairwiseTasteStore(
            dataDir.resolve("pairwise-taste.json"),
            profile = { profilesStore.active },
        )
    }
    // "Mijn rij" (Apple: `VeyraNowQueue`): titels die je straks wilt kijken, in je eigen volgorde.
    val nowQueueStore = remember { NowQueueStore(dataDir.resolve("now-queue.json")) }
    val homeLayoutStore = remember { HomeLayoutStore(dataDir.resolve("home-layout.json")) }
    val watchMemoryStore = remember { WatchMemoryStore(dataDir.resolve("watch-memory.json")) }
    // Hoe vaak een titel al voorbij kwam zonder opening (Apple: `VeyraExposureStore`).
    val exposureStore = remember { com.veyra.windows.data.personal.ExposureStore(dataDir.resolve("exposure.json")) }
    // Welke manier van zaadjes kiezen werkt (Apple: `VeyraRailLedger`, W1528).
    val railLedger = remember { com.veyra.windows.data.home.RailLedger(dataDir.resolve("rail-bandit.json")) }
    // Kijkpatronen (Apple: `VeyraCoWatchStore`), bewaard in `veyra-cowatch.json` en gedeeld met
    // "Wat Veyra onthoudt" zodat de teller en de wis-knop dezelfde stand zien (W1540).
    val coWatchStore = remember { com.veyra.windows.data.home.CoWatchStore() }
    // Technische afspeelmetingen (Apple: `VeyraTechnicalEventBuffer`): alleen getallen, alleen lokaal.
    val technicalMeasurementStore = remember { com.veyra.windows.data.diagnostics.TechnicalMeasurementStore(dataDir.resolve("measurements.json")) }
    // Appgezondheid (Apple: `VeyraAppHealthWatcher`, F23-T07): per minuut starttijd, hangs, frames,
    // geheugen en het logboek naar Cortex, zolang `settings.measurementSharing` aan staat.
    val appHealthWatcher = remember {
        AppHealthWatcher(
            isLinked = { kronixController.linked },
            pushAuthenticated = { body, platform -> kronixController.pushMetrics(AppHealth.path, body, platform) },
        )
    }
    val surpriseShownStore = remember {
        SurpriseShownStore(dataDir.resolve("surprise-shown.json"), profile = { profilesStore.active })
    }
    val surpriseTasteStore = remember {
        SurpriseTasteStore(dataDir.resolve("surprise-taste.json"), profile = { profilesStore.active })
    }
    // Oordelen uit het kaartmenu ("Meer zoals dit", "Niet interessant"), per kijkprofiel.
    val titleFeedbackStore = remember {
        com.veyra.windows.data.personal.TitleFeedbackStore(
            dataDir.resolve("title-feedback.json"),
            profile = { profilesStore.active },
        )
    }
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
    val privacyGate = remember { PrivacyGate() }
    val notificationLog = remember { NotificationLogStore(dataDir.resolve("notifications.json")) }
    val desktopNotifier = remember { DesktopNotifier(onActivate = onActivateWindow) }
    val notificationRunner = remember {
        NotificationRunner(
            reminders = { remindersStore.all() },
            log = notificationLog,
            notifier = { desktopNotifier },
            hidden = { title -> privacyGate.isTitleHidden(title) },
        )
    }
    DisposableEffect(desktopNotifier) {
        onDispose { desktopNotifier.dispose() }
    }
    // Een nieuwe aanbeveling van een vriend gaat als systeemmelding de deur uit; een privé gemarkeerde
    // titel blijft daarin ongenoemd (Apple: `KronixSocialAlerts` met `VeyraPrivacyGate`).
    kronixController.social?.let { social ->
        social.onNotify = { item -> desktopNotifier.notify(item) }
        social.hidden = { title -> privacyGate.isTitleHidden(title) }
    }
    DisposableEffect(podcastPlayer) {
        onDispose { podcastPlayer.close() }
    }
    val focusRequester = remember { FocusRequester() }
    var showUnlock by remember { mutableStateOf(false) }
    var settingsPrivacyRequest by remember { mutableIntStateOf(0) }
    var settingsAboutRequest by remember { mutableIntStateOf(0) }
    var personalVersion by remember { mutableIntStateOf(0) }
    val personalChanged: () -> Unit = { personalVersion++ }
    var settings by remember { mutableStateOf(settingsStore.load()) }
    // De Trakt-kalender voor "Binnenkort" (Apple: `TraktHome.upcoming`): komende afleveringen met
    // exacte uitzendtijd en filmreleases van wat je volgt. Wordt geladen zodra Trakt gekoppeld is
    // en daarna elke dertig minuten opnieuw; zonder koppeling blijft hij leeg. "Exacte
    // uitzendtijden via TVmaze" is een sleutel, zodat de kalender direct opnieuw ophaalt.
    var traktCalendar by remember { mutableStateOf<List<TraktCalendarEntry>>(emptyList()) }
    LaunchedEffect(traktController.linked, settings.exactAirTimes) {
        if (!traktController.linked) {
            traktCalendar = emptyList()
            return@LaunchedEffect
        }
        while (true) {
            traktCalendar = traktController.calendarUpcoming(14, exactTimes = settings.exactAirTimes)
            delay(30 * 60_000L)
        }
    }
    kronixController.onDataChanged = personalChanged
    // De kijkstand voor alle posters en titelpagina's: eigen geschiedenis, Trakt en Kronix samen
    // (Apple: `VeyraWatchedCheckmark` leest `TraktStore`, dat door Kronix' spiegel wordt gevuld).
    val watchedStatusKeys = remember(
        personalVersion,
        historyStore,
        traktController.library,
        kronixController.watchedKeys,
    ) {
        buildWatchedStatus(
            events = historyStore.all(),
            traktMovies = traktController.library.watchedMovies,
            traktShows = traktController.library.watchedDetails,
            kronix = kronixController.watchedKeys,
        )
    }
    var favoriteSort by remember { mutableStateOf(personalPrefs.loadFavoriteSort()) }
    var openCollectionId by remember { mutableStateOf<String?>(null) }
    // De officiële TMDB-filmreeks die op dat moment open staat ("Alles" in de Filmreeks-rij).
    var openOfficialCollection by remember { mutableStateOf<Pair<Int, String>?>(null) }
    // De persoonspagina die op dat moment open staat (castrij → Apple's `PersonDetailView`).
    var openPerson by remember { mutableStateOf<Pair<Int, String>?>(null) }
    // De pagina van een streamingdienst (vanaf de dienstenrij op Home). Blijft open onder een
    // titelpagina, zodat Terug vanaf die titel terugkeert naar de dienst, zoals Apple's stapel.
    var openStreamingProvider by remember { mutableStateOf<StreamingProvider?>(null) }
    var accounts by remember { mutableStateOf(serverStore.load()) }
    // Bronindex (Apple: `VeyraShelfSourceIndex`): welke titels op een gekoppelde mediaserver staan,
    // zodat posters en kaarten het streamsymbool tonen. Eén ronde per paar uur, op de achtergrond.
    LaunchedEffect(accounts) {
        IptvAccounts.shared.linkServers(accounts.map { it.url })
        runCatching { ShelfSourceIndex.refresh(accounts) }
    }
    var formatFilters by remember { mutableStateOf(filterStore.load()) }
    var playbackSettings by remember { mutableStateOf(playbackSettingsStore.load()) }
    val rootScope = rememberCoroutineScope()
    val nextEpisodeHandoff = remember { NextEpisodeHandoff(rootScope) }
    var afterWatch by remember { mutableStateOf<AfterWatchSuggestion?>(null) }
    // "Vergelijkbaar" en "Ander beeld" vanuit het kaartmenu op Home (Apple: `VeyraTitleMenuItems`):
    // dezelfde vensters als op het detailscherm, nu ook rechtstreeks vanaf een kaart.
    var cardSimilarLoading by remember { mutableStateOf<CatalogItem?>(null) }
    var cardSimilar by remember { mutableStateOf<Pair<CatalogItem, List<CatalogItem>>?>(null) }
    var cardArtwork by remember { mutableStateOf<CatalogItem?>(null) }
    var cardArtworkOptions by remember { mutableStateOf<TitleArtworkOptions?>(null) }
    // De aftrapmelding van Sport volgt "Melding vóór het begin" en de meldingsschakelaars
    // (Apple: `reminderLead`, `matchStartAlerts`, `matchEndAlerts`, `bannerAlerts`).
    LaunchedEffect(
        goalAlertCenter,
        settings.reminderLeadMinutes,
        settings.matchStartAlerts,
        settings.matchEndAlerts,
        settings.nowBannerAlerts,
    ) {
        goalAlertCenter.run(
            sportsStore,
            leadMinutes = { settings.reminderLeadMinutes },
            startAlerts = { settings.matchStartAlerts },
            endAlerts = { settings.matchEndAlerts },
            bannerAlerts = { settings.nowBannerAlerts },
        )
    }
    // De melding "dit programma begint zo" (Apple: `VeyraProgrammeAlerts` + `VeyraNowAlertBar`):
    // begintijden uit de volledige gids van wat je volgt (Home-gids en Live tv), met het zenderlogo
    // en alleen de programmatitel in de tekst.
    val programmeAlertCenter = remember { ProgrammeAlertCenter() }
    var programmeGuideSnapshot by remember { mutableStateOf<ProgrammeGuideSnapshot?>(null) }
    LaunchedEffect(
        settings.programmeAlerts,
        settings.useWatchMemory,
        personalVersion,
        iptvStore.state.providers.map { it.id to it.enabled },
        iptvStore.state.followedTitles,
        iptvStore.state.hiddenChannelIds,
    ) {
        while (true) {
            if (settings.programmeAlerts) {
                val memory = if (settings.useWatchMemory) watchMemoryStore else null
                val snapshot = runCatching {
                    loadProgrammeGuide(iptvStore, iptvRepository, memory, privacyGate)
                }.getOrNull()
                if (snapshot != null) {
                    programmeGuideSnapshot = snapshot
                    programmeAlertCenter.update(snapshot.starts)
                }
            } else {
                programmeGuideSnapshot = null
                programmeAlertCenter.update(emptyList())
            }
            // Zodra er een nieuwe gids binnenkomt opnieuw kijken; anders elke vijf minuten.
            val seenGuide = iptvRepository.guideVersion.value
            withTimeoutOrNull(5 * 60_000L) { iptvRepository.guideVersion.first { it != seenGuide } }
        }
    }
    LaunchedEffect(programmeAlertCenter, settings.reminderLeadMinutes, settings.programmeAlerts) {
        programmeAlertCenter.watch(
            leadMinutes = { settings.reminderLeadMinutes },
            enabled = { settings.programmeAlerts },
            suppress = { start ->
                privacyGate.isTitleMarked(start.title) ||
                    SeenBroadcastRule.isSeen(
                        entries = iptvStore.state.seenBroadcasts,
                        title = start.title,
                        start = start.start,
                        season = start.season,
                        episode = start.episode,
                        subtitle = start.subtitle,
                    )
            },
        )
    }
    LaunchedEffect(playbackSettings.maxStreamingBitrate) {
        StreamBitrateCap.configure(playbackSettings.maxStreamingBitrate.kbps)
    }
    LaunchedEffect(playbackSettings.volume) {
        podcastPlayer.setVolume(playbackSettings.volume)
    }
    var destination by remember { mutableStateOf(VeyraDestination.Home) }
    // De wedstrijd van een aangeklikt livebalkje op Home (W1389): de Sport-pagina start hem.
    // `pendingSportChoose` maakt van de tik "Kies zender…" in het balkmenu (Apple's
    // `VeyraSportWatchMenu`): dan altijd de zenderkeuze, ook zonder "Zender kiezen bij tik".
    var pendingSportPlay by remember { mutableStateOf<SportsMatch?>(null) }
    var pendingSportChoose by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<CatalogItem?>(null) }
    var selection by remember { mutableStateOf<PlaybackTarget?>(null) }
    var librarySeries by remember { mutableStateOf<Pair<LibraryItem, MediaServerAccount>?>(null) }
    var seriesContext by remember { mutableStateOf<SeriesContext?>(null) }
    var playing by remember { mutableStateOf<PlaybackRequest?>(null) }
    // De laatst getoonde bronlijst en de titels waarvoor deze app-sessie al zelf naar een lichtere
    // bron overschakelde na herhaald haperen (Apple: `VeyraSourceMind.lastList` en
    // `VeyraPlaybackSessionServices.autoSwitched`).
    var lastShownSources by remember { mutableStateOf<List<PlayableSource>>(emptyList()) }
    val stallSwitchedTitles = remember { mutableSetOf<String>() }
    var multiview by remember { mutableStateOf<MultiviewLaunch?>(null) }
    var liveOnFinished by remember { mutableStateOf<((Long) -> Unit)?>(null) }
    var liveStartedAt by remember { mutableStateOf<Long?>(null) }
    // De lijst waaruit de zender gestart is, voor "Vorige zender" en "Volgende zender" in de speler.
    var liveZap by remember { mutableStateOf<LiveZapList?>(null) }

    // Sluit de vorige zender af (telt de uitzending als gezien als er lang genoeg gekeken is) en begint de volgende.
    fun finishLive() {
        val finished = liveOnFinished
        val started = liveStartedAt
        liveOnFinished = null
        liveStartedAt = null
        liveZap = null
        if (finished != null && started != null) {
            val watched = ((System.currentTimeMillis() - started) / 1000).coerceAtLeast(0)
            runCatching { finished(watched) }
        }
    }
    // Een favoriete zender uit de speler van een film of aflevering; vorige en volgende lopen door dezelfde lijst.
    fun openFavorite(row: HomeGuideRow, rows: List<HomeGuideRow>, zapList: LiveZapList? = null) {
        finishLive()
        val current = GuideLogic.nowNext(row.programmes, System.currentTimeMillis()).now
        val joinedAt = System.currentTimeMillis()
        liveOnFinished = { watched ->
            if (current != null) {
                iptvStore.recordSeenBroadcast(
                    current,
                    watched,
                    persist = settings.useWatchMemory,
                    privateTitle = privacyGate.isTitleMarked(current.title),
                )
                if (LiveEpisodeWatch.watchedEnoughLive(watched, joinedAt, current)) {
                    iptvStore.markAiringWatched(LiveEpisodeWatch.airingKey(row.channel.id, current))
                }
            }
        }
        liveStartedAt = joinedAt
        liveZap = zapList ?: LiveZapList(rows.map { it.channel }) { next, list ->
            rows.firstOrNull { it.channel.id == next.id }?.let { openFavorite(it, rows, list) }
        }
        iptvStore.rememberChannel(row.channel.id)
        playing = liveChannelRequest(row.channel, row.programmes, joinedAt)
    }
    val musicVideoPlayer = remember {
        MusicVideoPlayer(
            store = musicVideoStore,
            accountsProvider = { accounts },
            onTakeOver = { playing = null },
        )
    }
    val musicVideoQueueSync = remember(musicVideoPlayer, kronixController) {
        MusicVideoQueueSync(
            player = musicVideoPlayer,
            deviceID = { kronixController.deviceID },
            deviceName = { kronixController.deviceName },
            fetch = { kronixController.musicVideoQueue() },
            save = { body -> kronixController.saveMusicVideoQueue(body) },
            scope = rootScope,
            active = { kronixController.linked },
        )
    }
    LaunchedEffect(kronixController.linked) {
        if (kronixController.linked) musicVideoQueueSync.start() else musicVideoQueueSync.stop()
    }
    DisposableEffect(musicVideoPlayer, musicVideoQueueSync) {
        onDispose {
            musicVideoQueueSync.stop()
            musicVideoPlayer.dispose()
        }
    }
    val subtitleService = remember { SubtitleService { playbackSettings } }
    val introDb = remember { IntroDbClient(apiKey = { playbackSettings.introDbApiKey }) }
    // Een eigen sleutel in de Windows Credential Manager gaat vóór; zonder eigen sleutel gebruikt
    // de app de ingebakken TMDB-sleutel, net als Apple (`AppConfiguration.tmdbReadAccessToken`).
    val tmdbToken = settings.tmdbReadAccessToken.trim().ifBlank { TmdbBuildConfig.TOKEN }
    val client = remember(tmdbToken, settings.language, settings.region, settings.catalogLanguageFilter) {
        TmdbClient(
            token = tmdbToken,
            language = settings.language,
            region = settings.region,
            catalogLanguages = settings.catalogLanguageFilter,
        )
    }
    // Posterverrijking (trendinglinten, bioscoop, "keert terug" en het digitale-release-teken)
    // hangt aan dezelfde TMDB-client en bewaart de digitale releasedata naast de overige gegevens.
    LaunchedEffect(client, settings.region, dataDir) {
        PosterEnrichmentStore.configure(client, settings.region, dataDir.resolve("poster-enrichment.json"))
    }
    // Clearlogo's onder posters en op Home-kaarten (Apple: `VeyraPosterLogoLoader`): dezelfde
    // TMDB-client, één adres per titel voor de hele sessie.
    LaunchedEffect(client) {
        ClearLogoStore.configure { kind, id, title -> client.logoUrl(kind, id, title) }
    }
    LaunchedEffect(cardSimilarLoading) {
        val item = cardSimilarLoading ?: return@LaunchedEffect
        val list = runCatching {
            withContext(Dispatchers.IO) { client.similar(item.kind, item.id) }
        }.getOrDefault(emptyList())
        if (list.isNotEmpty()) cardSimilar = item to list
        cardSimilarLoading = null
    }
    LaunchedEffect(cardArtwork) {
        val item = cardArtwork ?: return@LaunchedEffect
        if (cardArtworkOptions == null) {
            cardArtworkOptions = runCatching {
                withContext(Dispatchers.IO) { client.titleArtwork(item.kind, item.id) }
            }.getOrNull()
        }
    }
    // Tekstloze posters en achtergronden (Apple: `VeyraTextlessPoster` + `bestTextlessBackdrop`):
    // dezelfde TMDB-vragen, zodat een poster of kaart de titel niet twee keer toont.
    LaunchedEffect(client) {
        TextlessArtworkStore.configure(
            poster = { kind, id -> client.textlessPosterPath(kind, id) },
            backdrop = { kind, id -> client.textlessBackdropPath(kind, id) },
        )
    }
    // Posters met titellogo (Apple: `VeyraTitledPoster`): alleen als Kronix gekoppeld is; de kaarten
    // lezen `TitledPosterStore.active` in de compositie en wisselen mee met de koppeling.
    LaunchedEffect(kronixController.linked) {
        TitledPosterStore.configure(active = kronixController.linked, baseURL = KronixConfiguration.baseURL)
    }
    // Instellingen > Algemeen > Weergave: releasejaar, titels onder posters en resterende
    // afleveringen (Apple: `GeneralSettingsDefaults`).
    LaunchedEffect(
        settings.showReleaseYear,
        settings.hideTitlesUnderPosters,
        settings.hideEpisodesRemaining,
        settings.hideEpisodeSpoilers,
        settings.showReviews,
        settings.hideScoreSpoilers,
        settings.showPulseBadges,
    ) {
        GeneralDisplaySettings.configure(
            showReleaseYear = settings.showReleaseYear,
            hideTitlesUnderPosters = settings.hideTitlesUnderPosters,
            hideEpisodesRemaining = settings.hideEpisodesRemaining,
            hideEpisodeSpoilers = settings.hideEpisodeSpoilers,
            showReviews = settings.showReviews,
            hideScoreSpoilers = settings.hideScoreSpoilers,
            showPulseBadges = settings.showPulseBadges,
        )
    }
    // Instellingen > Algemeen > Tijdnotatie (Apple: `VeyraTimeFormat`): 24-uurs, 12-uurs of het apparaat.
    LaunchedEffect(settings.timeFormat) {
        VeyraClock.configure(settings.timeFormat)
    }
    LaunchedEffect(settings.shownRatings) {
        RatingVisibility.configure(settings.shownRatings)
    }
    // Instellingen > Metadata > Ratings: eigen ratingsymbolen uit een JSON-lijst of https-link.
    LaunchedEffect(settings.ratingIconsSource) {
        if (settings.ratingIconsSource.trim().startsWith("http", ignoreCase = true)) delay(450)
        MetadataRatingIconCatalog.reload(settings.ratingIconsSource)
    }
    // Instellingen > Home > Veyra Now > "Leer Veyra kennen" (Apple: `VeyraTasteChoices`).
    LaunchedEffect(settings.tasteGenres) {
        TasteChoices.configure(settings.tasteGenres)
    }
    // Instellingen > Metadata > Artwork: clearlogo's verbergen voor de gewone titeltekst.
    LaunchedEffect(settings.hideClearLogo) {
        ArtworkOverrides.hideClearLogo = settings.hideClearLogo
    }
    LaunchedEffect(
        settings.artworkTitleDisplay,
        settings.artworkLanguage,
        settings.artworkFallbackLanguage,
    ) {
        ArtworkOverrides.titleDisplay = settings.artworkTitleDisplay
        ArtworkOverrides.logoLanguage = settings.artworkLanguage
        ArtworkOverrides.logoFallbackLanguage = settings.artworkFallbackLanguage
    }
    // Instellingen > Metadata > Posterverrijking: bron en schakelaars voor de posterbadges.
    LaunchedEffect(
        settings.posterEnrichmentMode,
        settings.posterShowGenre,
        settings.posterShowRating,
        settings.posterShowTrending,
        settings.posterShowDigitalRelease,
        settings.posterShowAgeRating,
        settings.posterRatingSource,
    ) {
        PosterEnrichmentStore.configureDisplay(
            mode = settings.posterEnrichmentMode,
            showGenre = settings.posterShowGenre,
            showRating = settings.posterShowRating,
            showTrending = settings.posterShowTrending,
            showDigitalRelease = settings.posterShowDigitalRelease,
            showAgeRating = settings.posterShowAgeRating,
            ratingSource = settings.posterRatingSource,
        )
    }
    LaunchedEffect(mdbListController) {
        PosterEnrichmentStore.configureMdbList { mdbListController.apiKey() }
    }
    // Instellingen > Bronverschijning > Bronformatter (Apple: `SourceFormatterStore.shared`).
    LaunchedEffect(Unit) {
        com.veyra.windows.data.sources.SourceFormatterStore.configure()
        com.veyra.windows.data.sources.SourceBadgeStore.configure()
    }
    val openItem: (CatalogItem) -> Unit = {
        librarySeries = null
        selection = null
        openOfficialCollection = null
        openPerson = null
        detail = it
    }
    val openSettings: () -> Unit = {
        detail = null
        selection = null
        librarySeries = null
        openCollectionId = null
        openOfficialCollection = null
        destination = VeyraDestination.Settings
    }
    val openSettingsAbout: () -> Unit = {
        detail = null
        selection = null
        librarySeries = null
        openCollectionId = null
        destination = VeyraDestination.Settings
        settingsAboutRequest += 1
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

    val privacyLocked = privacyGate.isLocked
    // Appgezondheid volgt de schakelaar "Metingen delen met Veyra": aan betekent meten en per minuut één
    // rij naar Cortex (via Kronix als dit toestel gekoppeld is, anders via de openbare cijfersroute).
    LaunchedEffect(settings.measurementSharing) {
        if (!settings.measurementSharing) {
            appHealthWatcher.stop()
            return@LaunchedEffect
        }
        appHealthWatcher.start()
        while (true) {
            delay(5_000)
            if (!appHealthWatcher.active) continue
            val stamps = ArrayList<Long>(FRAMES_PER_RUN)
            withTimeoutOrNull(2_000) { repeat(FRAMES_PER_RUN) { withFrameNanos { stamps += it } } }
            appHealthWatcher.noteFrames(stamps)
        }
    }
    LaunchedEffect(windowVisible) { appHealthWatcher.active = windowVisible }
    // Hoe zenders openen, hoe sportmeldingen aankomen en hoe afspelen en zoeken gaan, onder dezelfde schakelaar; versturen kan alleen met een Kronix-koppeling.
    LaunchedEffect(settings.measurementSharing) {
        LiveMeasurementCenter.configure(dataDir.resolve("live-metingen.json"), settings.measurementSharing)
        SportMeasurementCenter.configure(dataDir.resolve("sport-metingen.json"), settings.measurementSharing)
        while (settings.measurementSharing) {
            if (kronixController.linked) {
                LiveMeasurementCenter.submitIfDue { path, body, platform -> kronixController.pushMetrics(path, body, platform) }
                SportMeasurementCenter.submitIfDue { path, body, platform -> kronixController.pushMetrics(path, body, platform) }
            }
            delay(5 * 60_000L)
        }
    }
    // Ook met de schakelaar uit blijft deze ronde lopen: het afmelden bij Kronix wordt herhaald tot het aankomt.
    LaunchedEffect(settings.measurementSharing) {
        TechnicalEventCenter.configure(dataDir.resolve("technische-gebeurtenissen.json"), settings.measurementSharing, AppInfo.VERSION)
        while (true) {
            if (kronixController.linked) {
                TechnicalEventCenter.submitIfDue { path, body, platform, method -> kronixController.pushMetrics(path, body, platform, method) }
            }
            delay(5 * 60_000L)
        }
    }
    LaunchedEffect(settings.measurementLogLines) { appHealthWatcher.sharesLogLines = settings.measurementLogLines }
    DisposableEffect(appHealthWatcher) {
        AppHealthLog.sink = { level, area, text -> appHealthWatcher.write(level, area, text) }
        onDispose {
            AppHealthLog.sink = null
            appHealthWatcher.stop()
        }
    }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    LaunchedEffect(Unit) {
        if (updateController.autoCheck) runCatching { updateController.check(manual = false) }
    }
    // Lampen aan bij openen, als de gebruiker dat koos (Apple: `lightUpAtLaunch`).
    LaunchedEffect(Unit) { HueLightStore.lightUpAtLaunchAsync() }
    LaunchedEffect(Unit) {
        if (traktController.linked) runCatching { traktController.syncOnStart(historyStore) }
    }
    // Wat er in de Trakt-wachtrij staat (kijkgebeurtenissen die Trakt niet bereikten) gaat vanzelf
    // mee zodra het netwerk het weer toestaat; de wachttijd per mislukte poging zit in de wachtrij.
    LaunchedEffect(traktController.linked) {
        if (!traktController.linked) return@LaunchedEffect
        while (true) {
            runCatching { traktController.flushOutbox() }
            delay(5 * 60_000L)
        }
    }
    // Kronix: bij het opstarten één volledige ronde (ook om de cursor van de live feed te zetten),
    // daarna elke vijf minuten een ronde en de wachtrij leegmaken. De live feed hieronder volgt
    // wijzigingen van andere toestellen tussen de rondes door.
    LaunchedEffect(Unit) {
        if (kronixController.linked) runCatching { kronixController.sync(full = true, silent = true) }
    }
    LaunchedEffect(kronixController.linked) {
        if (!kronixController.linked) return@LaunchedEffect
        while (true) {
            runCatching { kronixController.flushPending() }
            delay(5 * 60_000L)
            runCatching {
                kronixController.sync(full = kronixController.store.cursor() == null, silent = true)
            }
        }
    }
    LaunchedEffect(kronixController.linked) {
        if (!kronixController.linked) return@LaunchedEffect
        kronixController.runFeed()
    }
    LaunchedEffect(settings.notificationsEnabled, settings.notifyReminders) {
        val notificationsAllowed = settings.notificationsEnabled && settings.notifyReminders
        if (!notificationsAllowed) return@LaunchedEffect
        while (true) {
            runCatching { notificationRunner.tick() }
            delay(60_000L)
        }
    }
    LaunchedEffect(privacyLocked, privacyGate.store.state) {
        if (privacyLocked) {
            detail?.let { if (privacyGate.hidesItem(it)) detail = null }
            if (detail == null) {
                openOfficialCollection = null
                openPerson = null
            }
            openCollectionId?.let { if (privacyGate.isCollectionHidden(it)) openCollectionId = null }
            selection?.let { target ->
                if (privacyGate.isTitleHidden(target.title) || privacyGate.isTitleHidden(target.query.title)) {
                    selection = null
                }
            }
            librarySeries?.let { (item, account) ->
                if (privacyGate.isServerHidden(account.id) || privacyGate.isTitleHidden(item.name)) {
                    librarySeries = null
                }
            }
            // Een clip die op een privéverborgen titel of verborgen server draait stopt mee met vergrendelen.
            musicVideoPlayer.state.current?.let { clip ->
                val hiddenServer = clip.libraryAccountId?.let { privacyGate.isServerHidden(it) } == true
                if (hiddenServer || privacyGate.isTitleHidden(clip.title)) musicVideoPlayer.close()
            }
        }
    }

    fun clearOverlays() {
        detail = null
        selection = null
        librarySeries = null
        openCollectionId = null
        openOfficialCollection = null
        openPerson = null
        openStreamingProvider = null
    }

    fun goTo(target: VeyraDestination): Boolean {
        clearOverlays()
        destination = target
        return true
    }

    fun goBack(): Boolean {
        return when {
            selection != null -> { selection = null; true }
            librarySeries != null -> { librarySeries = null; true }
            // De reekspagina die vanaf een titelpagina is geopend sluit eerst; de titelpagina
            // eronder blijft staan (zoals Apple's navigatiestapel).
            openOfficialCollection != null -> { openOfficialCollection = null; true }
            openPerson != null -> { openPerson = null; true }
            detail != null -> { detail = null; true }
            openStreamingProvider != null -> { openStreamingProvider = null; true }
            openCollectionId != null -> { openCollectionId = null; true }
            destination != VeyraDestination.Home -> { destination = VeyraDestination.Home; true }
            else -> false
        }
    }

    fun openPrivacySettings() {
        showUnlock = false
        clearOverlays()
        destination = VeyraDestination.Settings
        settingsPrivacyRequest += 1
    }

    // De zijbalk staat standaard open en is met de menuknop in de knoppenrij te verbergen, net als
    // Apple's `showSidebar` in MacContentView.swift (standaard aan, onthouden in de instellingen).
    var sidebarVisible by remember { mutableStateOf(true) }
    // De terugknop in de knoppenrij verschijnt zodra er iets te sluiten valt: een subscherm, een
    // collectie, een detail of een andere bestemming dan Home (Apple: `MacChromeBar.backButton`).
    val canGoBackFromPage = selection != null || librarySeries != null || detail != null ||
        openOfficialCollection != null || openPerson != null || openStreamingProvider != null || openCollectionId != null
    val canGoBack = canGoBackFromPage || destination != VeyraDestination.Home

    VeyraTheme(fontScale = settings.textSize.scale) {
        Box(
            Modifier
                .fillMaxSize()
                // Apple's `VeyraUserActivity.noteInput`: elke toets en elke muisbeweging telt als
                // bediening (voor de hero-curtain: na 8 seconden rust alleen het logo).
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            UserActivity.note()
                        }
                    }
                }
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown || event.type == KeyEventType.KeyUp) UserActivity.note()
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val ctrl = event.isCtrlPressed
                    val shift = event.isShiftPressed
                    if (musicVideoPlayer.state.open && event.key == Key.Escape) {
                        musicVideoPlayer.close()
                        true
                    } else if (showUnlock && event.key == Key.Escape) {
                        showUnlock = false
                        true
                    } else if (event.key == Key.F11 || (event.isAltPressed && event.key == Key.Enter)) {
                        onToggleFullscreen()
                        true
                    } else if (event.isAltPressed && event.key == Key.DirectionLeft) {
                        goBack()
                    } else if (event.key == Key.Escape) {
                        if (playing != null || multiview != null) false else goBack()
                    } else if (ctrl && shift && event.key == Key.L) {
                        if (privacyGate.hasPIN) privacyGate.lockNow()
                        true
                    } else if (ctrl && shift && event.key == Key.S) {
                        goTo(VeyraDestination.Sports)
                    } else if (ctrl && !shift) {
                        when (event.key) {
                            Key.One -> goTo(VeyraDestination.Home)
                            Key.Two -> goTo(VeyraDestination.Now)
                            Key.Three -> goTo(VeyraDestination.Movies)
                            Key.Four -> goTo(VeyraDestination.Series)
                            Key.Five -> goTo(VeyraDestination.Library)
                            Key.Six -> goTo(VeyraDestination.Collections)
                            Key.Seven -> goTo(VeyraDestination.Favorites)
                            Key.Eight -> goTo(VeyraDestination.Watchlist)
                            Key.Nine -> goTo(VeyraDestination.History)
                            Key.L -> goTo(VeyraDestination.Live)
                            Key.F -> goTo(VeyraDestination.Search)
                            Key.Comma -> goTo(VeyraDestination.Settings)
                            else -> return@onPreviewKeyEvent false
                        }
                    } else {
                        return@onPreviewKeyEvent false
                    }
                },
        ) {
            val activeRequest = playing
            // Een kinderprofiel speelt geen live tv en geen titel boven de leeftijdsgrens
            // (Apple: `VeyraPlaybackModel` weigert de beurt met een melding).
            val kidsBlocked = activeRequest?.let { request ->
                val suitability = AgeSuitability.current(profilesStore) ?: return@let null
                when {
                    request.isLive -> "Live tv en terugkijken zijn niet beschikbaar in een kinderprofiel."
                    else -> {
                        val kind = if (request.isEpisode) MediaKind.Series else MediaKind.Movie
                        val certification = request.tmdbId?.toInt()?.takeIf { it > 0 }
                            ?.let { PosterEnrichmentStore.certification(kind, it) }
                        if (!suitability.allowsPlayback(request.genres, certification)) {
                            "Deze titel past niet bij de leeftijdsgrens van dit kijkprofiel."
                        } else {
                            null
                        }
                    }
                }
            }
            if (activeRequest != null && kidsBlocked != null) {
                Box(Modifier.fillMaxSize()) {
                    VeyraBackground(
                        backgroundGlow = settings.backgroundGlow,
                        eveningLight = settings.eveningLight,
                    )
                    KidsProfileBlocked(
                        title = "Niet beschikbaar",
                        detail = kidsBlocked,
                        onClose = {
                            liveOnFinished = null
                            liveStartedAt = null
                            liveZap = null
                            playing = null
                            if (selection != null) selection = null
                            personalChanged()
                        },
                    )
                    if (!isFullscreen && !isFloating) {
                        WindowedCaptionOverlay(
                            isMaximized = windowMaximized,
                            onMinimize = onMinimizeWindow,
                            onToggleMaximize = onToggleMaximizeWindow,
                            onClose = onQuitApplication,
                            onMoveWindow = onMoveWindow,
                        )
                    }
                }
            } else if (activeRequest != null) {
                var nextEpisode by remember(activeRequest.contentId) { mutableStateOf<PlaybackTarget?>(null) }
                LaunchedEffect(activeRequest.contentId, client) {
                    nextEpisode = followingEpisode(activeRequest, seriesContext, client)
                }
                // De volgende aflevering met dezelfde bron als nu (Apple: `NextEpisodeSourceResolver`); `null` als die er niet is.
                val findNextEpisode: suspend () -> PlaybackRequest? = {
                    nextEpisode?.let { target ->
                        val all = if (activeRequest.source.isFromIptv) {
                            IptvVodSourceProvider.lookup(
                                PrivacyFilter.visibleProviders(iptvStore.state.providers, privacyGate),
                                target.query,
                            )
                        } else {
                            val visible = PrivacyFilter.visibleAccounts(accounts, privacyGate)
                            val own = target.libraryItem?.let { item ->
                                visible.firstOrNull { it.id == item.serverId && it.enabled }
                                    ?.let { account -> LibraryService.sources(account, item) }
                            }.orEmpty()
                            // Alle servers tegelijk, zoals de bronkeuze: komt die er toch, dan ligt haar antwoord al klaar.
                            own.ifEmpty { sourceResolver.lookup(visible, target.query, keepingAnswer = true).sources }
                        }
                        val found = all.filterNot { FormatFilterRules.hiddenBy(it, formatFilters) }
                        NextEpisode.pickSource(activeRequest.source, found, target.query, playbackSettings.sourceTitleCheck)
                            ?.let { source -> buildPlaybackRequest(target, source).copy(alternatives = found) }
                    }
                }
                PlayerScreen(
                    request = activeRequest,
                    settings = playbackSettings,
                    onSettingsChange = updatePlaybackSettings,
                    progressStore = progressStore,
                    historyStore = historyStore,
                    subtitleService = subtitleService,
                    introDb = introDb,
                    trackMemory = if (settings.useWatchMemory) trackMemoryStore else null,
                    subtitleSync = if (settings.useWatchMemory) subtitleSyncStore else null,
                    nextEpisodeLabel = nextEpisode?.let { target ->
                        val query = target.query
                        if (query.season != null && query.episode != null) "S%02dE%02d · %s".format(query.season, query.episode, target.title)
                        else target.title
                    },
                    infoClient = client,
                    mdbList = mdbListController,
                    loadFavoriteGuide = { favoriteGuideRows(iptvStore, iptvRepository, privacyGate) },
                    onPickFavorite = { row, rows ->
                        nextEpisodeHandoff.cancel()
                        openFavorite(row, rows)
                    },
                    onPrepareNextEpisode = { nextEpisodeHandoff.prepare(activeRequest, findNextEpisode) },
                    findingNextEpisode = nextEpisodeHandoff.finding,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    isFloating = isFloating,
                    onFloatingChange = onFloatingChange,
                    onMoveWindow = onMoveWindow,
                    windowMaximized = windowMaximized,
                    onMinimizeWindow = onMinimizeWindow,
                    onToggleMaximizeWindow = onToggleMaximizeWindow,
                    onQuitApplication = onQuitApplication,
                    trakt = traktController,
                    simkl = simklController,
                    kronix = kronixController,
                    onMeasurement = { measurement ->
                        if (settings.technicalMeasurements) technicalMeasurementStore.record(measurement)
                        logPlayback(measurement)
                    },
                    onSwitchSource = { alternative, position ->
                        val current = playing
                        if (current == null || current.isLive || alternative.id == current.source.id ||
                            !stallSwitchedTitles.add(current.contentId)
                        ) {
                            false
                        } else {
                            playing = current.copy(source = alternative, startAt = position)
                            true
                        }
                    },
                    onReturnToSource = { previous, position ->
                        playing?.let { playing = it.copy(source = previous, startAt = position) }
                    },
                    findLiveFallback = { failed, tried ->
                        val next = if (failed.source.id.startsWith("live-catchup-")) {
                            LiveArchiveFallback.resolve(failed, tried)
                        } else {
                            val providers = PrivacyFilter.visibleProviders(
                                iptvStore.state.providers.filter { it.enabled },
                                privacyGate,
                            )
                            LiveChannelFallback.resolveWithMissing(
                                failed = failed,
                                triedUrls = tried,
                                providers = providers,
                                cachedChannels = { providerId -> iptvRepository.cachedChannels(providerId) },
                                loadChannels = { provider ->
                                    runCatching { iptvRepository.channels(provider) }.getOrNull()
                                },
                                privacy = privacyGate,
                                persisted = iptvStore.state,
                            )
                        }
                        // Intussen doorgezapt: dan is er niets meer te vervangen.
                        next?.takeIf { playing?.contentId == failed.contentId }?.also {
                            LiveMeasurementCenter.fallback(
                                if (it.source.serverId == failed.source.serverId) LiveFallbackKind.BackupHost else LiveFallbackKind.OtherProvider,
                                nextContentId = it.contentId,
                            )
                            playing = it
                        }
                    },
                    onFinishedWatching = { completed ->
                        // "Vergelijkbaar tonen na het kijken" (Apple: `VeyraSimilarAfterWatch`): na een
                        // uitgekeken film of laatste aflevering, nooit als er nog een volgende is.
                        val key = AfterWatchRule.titleKey(activeRequest)
                        val kind = AfterWatchRule.kindOf(activeRequest)
                        val decision = AfterWatchRule.decide(
                            enabled = playbackSettings.similarAfterWatch,
                            completed = completed,
                            isLive = activeRequest.isLive,
                            isPrivate = privacyGate.isTitleMarked(AfterWatchRule.displayTitle(activeRequest)),
                            isAdult = false,
                            kind = kind,
                        )
                        val skip = when (decision) {
                            AfterWatchRule.Decision.Skip -> true
                            AfterWatchRule.Decision.SuggestIfNoNextEpisode -> nextEpisode != null
                            AfterWatchRule.Decision.Suggest -> false
                        }
                        if (!skip && key != null &&
                            AfterWatchRule.mayShow(key, afterWatchStore.load(), System.currentTimeMillis())
                        ) {
                            rootScope.launch {
                                val similarKind = if (activeRequest.isEpisode) MediaKind.Series else MediaKind.Movie
                                val tmdb = activeRequest.tmdbId?.toInt()?.takeIf { it > 0 } ?: return@launch
                                val picks = runCatching { client.similar(similarKind, tmdb) }
                                    .getOrDefault(emptyList())
                                    .filter { it.watchedState(watchedStatusKeys) != WatchedState.Watched }
                                    .distinctBy { it.key }
                                    .take(AfterWatchRule.LIMIT)
                                if (picks.isNotEmpty()) {
                                    afterWatchStore.markShown(key)
                                    afterWatch = AfterWatchSuggestion(
                                        title = AfterWatchRule.displayTitle(activeRequest),
                                        picks = picks,
                                    )
                                }
                            }
                        }
                    },
                    onNextEpisode = nextEpisode?.let { target ->
                        {
                            nextEpisodeHandoff.advance(activeRequest, findNextEpisode) { next ->
                                // Intussen gesloten of iets anders gestart: dan valt er niets meer te openen.
                                if (playing?.contentId == activeRequest.contentId) {
                                    personalChanged()
                                    playing = next
                                    // Zonder dezelfde bron kiest de kijker zelf.
                                    if (next == null) selection = target
                                }
                            }
                        }
                    },
                    onChangeChannel = liveZap?.let { zap ->
                        LiveZapList.channelId(activeRequest.contentId)?.let { channelId ->
                            { offset: Int -> zap.step(channelId, offset) }
                        }
                    },
                    onClose = {
                        nextEpisodeHandoff.cancel()
                        playing = null
                        // Terug uit de speler sluit ook "Selecteer bron", zodat de titel- of
                        // afleveringspagina eronder direct in beeld komt (Apple: `returnToOrigin`).
                        if (selection != null) selection = null
                        finishLive()
                        personalChanged()
                    },
                )
            } else if (multiview != null) {
                val launch = multiview
                if (launch != null) {
                    Box(Modifier.fillMaxSize()) {
                        VeyraBackground(
                            backgroundGlow = settings.backgroundGlow,
                            eveningLight = settings.eveningLight,
                        )
                        val windowedChrome = !isFullscreen && !isFloating
                        MultiviewScreen(
                            allChannels = launch.all,
                            initial = launch.initial,
                            favorites = launch.favorites,
                            volume = playbackSettings.volume,
                            onClose = { multiview = null },
                            windowedChrome = windowedChrome,
                        )
                        if (windowedChrome) {
                            WindowedCaptionOverlay(
                                isMaximized = windowMaximized,
                                onMinimize = onMinimizeWindow,
                                onToggleMaximize = onToggleMaximizeWindow,
                                onClose = onQuitApplication,
                                onMoveWindow = onMoveWindow,
                            )
                        }
                    }
                }
            } else {
                VeyraBackground(
                    backgroundGlow = settings.backgroundGlow,
                    eveningLight = settings.eveningLight,
                )
                val header = remember { VeyraHeaderState() }
                val pageTitle = when {
                    selection != null -> ""
                    librarySeries != null -> librarySeries?.first?.name.orEmpty()
                    openStreamingProvider != null -> openStreamingProvider?.name.orEmpty()
                    openOfficialCollection != null -> openOfficialCollection?.second.orEmpty()
                    openPerson != null -> openPerson?.second.orEmpty()
                    detail != null -> detail?.title.orEmpty()
                    openCollectionId != null -> VeyraDestination.Collections.title
                    else -> destination.title
                }
                CompositionLocalProvider(LocalVeyraHeader provides header) {
                Box(Modifier.fillMaxSize()) {
                    // De kop ligt over de pagina heen; een beeld bovenaan loopt eronder door (Apple: `panelLayout`).
                    VeyraChromeBar(
                        modifier = Modifier.align(Alignment.TopStart).zIndex(1f),
                        title = pageTitle,
                        onSearch = if (destination == VeyraDestination.Search && !canGoBackFromPage) null
                        else ({ goTo(VeyraDestination.Search) }),
                        sidebarVisible = sidebarVisible,
                        onToggleSidebar = { sidebarVisible = !sidebarVisible },
                        onBack = if (canGoBack) ({ goBack() }) else null,
                        onClose = onQuitApplication,
                        onMinimize = onMinimizeWindow,
                        onMoveWindow = onMoveWindow,
                        onToggleMaximize = onToggleMaximizeWindow,
                        isMaximized = windowMaximized,
                    )
                    Row(Modifier.fillMaxSize()) {
                    if (sidebarVisible) {
                    VeyraSidebar(
                        modifier = Modifier.padding(top = VeyraHeaderState.Height),
                        destination = destination,
                        onSelect = { selected -> goTo(selected) },
                        privacyLocked = privacyLocked,
                        hasPrivacyPin = privacyGate.hasPIN,
                        onPrivacyAction = {
                            when {
                                privacyLocked && privacyGate.hasPIN -> showUnlock = true
                                privacyLocked -> openPrivacySettings()
                                privacyGate.hasPIN -> privacyGate.lockNow()
                                else -> openPrivacySettings()
                            }
                        },
                    )
                    }
                    val pendingUpdate = updateController.state
                    val bannerVisible = privacyGate.isLocked ||
                        (pendingUpdate is UpdateUiState.Available && !pendingUpdate.skipped)
                    SideEffect { header.bannerVisible = bannerVisible }
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .padding(top = if (header.pictureOnTop) 0.dp else VeyraHeaderState.Height),
                    ) {
                        PrivacyBanner(
                            gate = privacyGate,
                            onUnlock = {
                                if (privacyGate.hasPIN) showUnlock = true else openPrivacySettings()
                            },
                        )
                        val updateState = updateController.state
                        if (updateState is UpdateUiState.Available && !updateState.skipped) {
                            UpdateBanner(
                                version = updateState.release.version,
                                onOpen = openSettingsAbout,
                                onDismiss = { updateController.skip(updateState.release) },
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                        val selectedSource = selection
                        val selectedSeries = librarySeries
                        val selectedItem = detail
                        // Apple: `skipContinueWatchingDetails` bepaalt of een tik op "Verder kijken"
                        // meteen speelt of eerst de titelpagina opent; zonder TMDB-id speelt hij altijd.
                        // Home en Veyra Now gebruiken dezelfde tik (Apple: `onPlay` / `onOpenContinue`).
                        val onContinueEntry: (WatchProgressEntry) -> Unit = { entry ->
                            val tmdb = entry.tmdbId?.toInt()?.takeIf { it > 0 }
                            if (playbackSettings.skipContinueWatchingDetails || tmdb == null) {
                                selection = PlaybackTarget.fromProgress(entry)
                            } else {
                                openItem(
                                    CatalogItem(
                                        id = tmdb,
                                        kind = if (entry.kind == "episode") MediaKind.Series else MediaKind.Movie,
                                        title = entry.seriesTitle ?: entry.title,
                                        overview = "",
                                        posterPath = null,
                                        backdropPath = null,
                                        posterUrlOverride = entry.posterUrl,
                                        backdropUrlOverride = entry.backdropUrl,
                                        year = entry.year?.toString(),
                                        rating = null,
                                        imdbId = entry.imdbId,
                                    ),
                                )
                            }
                        }
                        // "Niet interessant" / "Vandaag niet" (Apple: `VeyraNowSettingsStore.dismiss` /
                        // `snoozeForToday`) en "Interessant" (`restore`), gedeeld door Home en Veyra Now.
                        val dismissNowSetting: (String, Boolean) -> Unit = { id, snooze ->
                            val now = System.currentTimeMillis()
                            val updated = if (snooze) {
                                settings.copy(
                                    nowSnoozedUntil = NowDismissals.snoozeForToday(settings.nowSnoozedUntil, id, now),
                                )
                            } else {
                                val (dismissed, snoozed) = NowDismissals.dismiss(
                                    settings.nowDismissedIds, settings.nowSnoozedUntil, id,
                                )
                                settings.copy(nowDismissedIds = dismissed, nowSnoozedUntil = snoozed)
                            }
                            if (runCatching { settingsStore.save(updated) }.isSuccess) settings = updated
                        }
                        val restoreNowSetting: (String) -> Unit = { id ->
                            val (dismissed, snoozed) = NowDismissals.restore(
                                settings.nowDismissedIds, settings.nowSnoozedUntil, id,
                            )
                            val updated = settings.copy(nowDismissedIds = dismissed, nowSnoozedUntil = snoozed)
                            if (runCatching { settingsStore.save(updated) }.isSuccess) settings = updated
                        }
                        val judgeTitle: (CatalogItem, com.veyra.windows.data.personal.TitleJudgement) -> Unit = { item, judgement ->
                            val next = titleFeedbackStore.record(item, judgement)
                            // Vaker "Minder zoals dit" op dezelfde titel telt als weggetikt (Apple: `isTitleDismissed`).
                            if (judgement == com.veyra.windows.data.personal.TitleJudgement.Less &&
                                next.isRejected(com.veyra.windows.data.personal.TitleFeedback.key(item))
                            ) {
                                dismissNowSetting(NowDismissals.id(item), false)
                            }
                        }
                        // De titelacties van Apple's `VeyraTitleMenuItems` en `traktMarkWatchedMenu` op
                        // kaarten in rasters (Favorieten, Kijklijst): dezelfde acties als Home en Veyra Now,
                        // zodat het kaartmenu op elke lijst hetzelfde doet.
                        val cardMenuToggleQueue: (CatalogItem) -> Unit = { item ->
                            nowQueueStore.toggle(
                                title = item.title,
                                detail = null,
                                tmdbId = item.id.toLong().takeIf { it > 0 },
                                isMovie = item.kind == MediaKind.Movie,
                                backdropUrl = item.cardUrl(780),
                                logoUrl = ClearLogoStore.cached(item.kind, item.id),
                            )
                            personalChanged()
                        }
                        val cardMenuQueueLabel: (CatalogItem) -> String = { item ->
                            val id = NowQueueStore.key(
                                item.id.toLong().takeIf { it > 0 },
                                item.kind == MediaKind.Movie,
                                item.title,
                            )
                            if (nowQueueStore.contains(id)) "Haal uit mijn rij" else "Zet in mijn rij"
                        }
                        val cardMenuToggleFollow: ((CatalogItem) -> Unit)? = if (settings.useWatchMemory) {
                            { item ->
                                if (watchMemoryStore.isFollowing(item.title)) {
                                    watchMemoryStore.unfollow(item.title)
                                } else {
                                    watchMemoryStore.follow(
                                        item.title,
                                        if (item.kind == MediaKind.Movie) "movie" else "series",
                                        item.id.toLong().takeIf { it > 0 },
                                    )
                                }
                                personalChanged()
                            }
                        } else {
                            null
                        }
                        val cardMenuFollowLabel: (CatalogItem) -> String = { item ->
                            when {
                                watchMemoryStore.isFollowing(item.title) -> "Niet meer volgen"
                                item.kind == MediaKind.Movie -> "Volg deze film"
                                else -> "Volg deze serie"
                            }
                        }
                        val cardMenuPrivacyLabel: (CatalogItem) -> String = { item ->
                            if (privacyGate.isTitleMarked(item.title)) "Niet meer priv\u00E9" else "Maak priv\u00E9"
                        }
                        val cardMenuTogglePrivacy: ((CatalogItem) -> Unit)? = privacyGate.takeIf { it.hasPIN }?.let { gate ->
                            { item ->
                                if (item.title.isNotBlank()) {
                                    val marked = gate.isTitleMarked(item.title)
                                    gate.setTitle(item.title, !marked, TitleKey.contentId(TitleKey.of(item)))
                                    personalChanged()
                                }
                            }
                        }
                        val cardMenuWatchedLabel: (CatalogItem) -> String = { item ->
                            if (WatchedEdit.isWatched(item, historyStore, progressStore)) "Markeer als niet bekeken"
                            else "Markeer als bekeken"
                        }
                        val cardMenuToggleWatched: (CatalogItem) -> Unit = { item ->
                            val mark = !WatchedEdit.isWatched(item, historyStore, progressStore)
                            rootScope.launch {
                                // Een serie markeren kost de uitgezonden afleveringen, net als de oogknop op
                                // de titelpagina; zonder seizoenen kan dat niet en blijft de knop zonder gevolg.
                                val seasons = if (item.kind == MediaKind.Series) {
                                    runCatching { client.seriesSeasons(item.id) }.getOrDefault(emptyList())
                                } else {
                                    emptyList()
                                }
                                if (item.kind != MediaKind.Series || seasons.any { it.number > 0 && it.episodeCount > 0 }) {
                                    WatchedEdit.setWatched(
                                        item = item,
                                        mark = mark,
                                        seasons = seasons,
                                        history = historyStore,
                                        progressStore = progressStore,
                                        trakt = traktController,
                                        kronix = kronixController,
                                    )
                                    personalChanged()
                                }
                            }
                        }
                        val cardMenuResetProgress: (CatalogItem) -> Unit = { item ->
                            rootScope.launch {
                                WatchedEdit.resetProgress(item, progressStore, traktController)
                                personalChanged()
                            }
                        }
                        val cardMenuForLists = CardTitleMenu(
                            onInterested = { item ->
                                judgeTitle(item, com.veyra.windows.data.personal.TitleJudgement.Interested)
                                restoreNowSetting(NowDismissals.id(item))
                            },
                            onNotInterested = { item ->
                                judgeTitle(item, com.veyra.windows.data.personal.TitleJudgement.NotInterested)
                                dismissNowSetting(NowDismissals.id(item), false)
                            },
                            onToggleQueue = cardMenuToggleQueue,
                            queueLabel = cardMenuQueueLabel,
                            onToggleFollow = cardMenuToggleFollow,
                            followLabel = cardMenuFollowLabel,
                            onOpenSimilar = { item -> cardSimilarLoading = item },
                            onOpenArtwork = { item -> cardArtworkOptions = null; cardArtwork = item },
                            // Apple's `VeyraTitleMenuItems`: een titel die in Verder kijken of Binnenkort
                            // verborgen is, komt hier terug (op dit toestel).
                            onUnhide = { item ->
                                val key = HiddenTitlesStore.key(
                                    item.id.toLong().takeIf { it > 0 },
                                    item.kind == MediaKind.Movie,
                                )
                                if (key != null) hiddenTitlesStore.unhide(key)
                                personalChanged()
                            },
                            canUnhide = { item ->
                                hiddenTitlesStore.contains(
                                    HiddenTitlesStore.key(
                                        item.id.toLong().takeIf { it > 0 },
                                        item.kind == MediaKind.Movie,
                                    ),
                                )
                            },
                            onTogglePrivacy = cardMenuTogglePrivacy,
                            privacyLabel = cardMenuPrivacyLabel,
                            onToggleWatched = cardMenuToggleWatched,
                            watchedLabel = cardMenuWatchedLabel,
                            canToggleWatched = { item ->
                                item.id > 0 && (item.kind == MediaKind.Movie || item.kind == MediaKind.Series)
                            },
                            onResetProgress = cardMenuResetProgress,
                            canResetProgress = { item ->
                                WatchedEdit.canResetProgress(item, progressStore, traktController)
                            },
                        )
                        when {
                            selectedSource != null -> SourceSelectionScreen(
                                target = selectedSource,
                                accounts = PrivacyFilter.visibleAccounts(accounts, privacyGate),
                                formatFilters = formatFilters,
                                sourceOrderStore = sourceOrderStore,
                                resolver = sourceResolver,
                                iptvProviders = PrivacyFilter.visibleProviders(iptvStore.state.providers, privacyGate),
                                client = client,
                                autoSelectFirstSource = playbackSettings.autoSelectFirstSource,
                                sourceReliability = playbackSettings.sourceReliability,
                                sourceTitleCheck = playbackSettings.sourceTitleCheck,
                                onOpenSettings = openSettings,
                                onSourcesShown = { lastShownSources = it },
                                onPlay = { source ->
                                    playing = buildPlaybackRequest(selectedSource, source)
                                        .copy(alternatives = lastShownSources)
                                },
                            )
                            selectedSeries != null -> SeriesEpisodesScreen(
                                series = selectedSeries.first,
                                account = selectedSeries.second,
                                onBack = { librarySeries = null },
                                onEpisode = { series, episode ->
                                    // De afleveringen die al geladen zijn blijven; daaruit komt "Volgende aflevering".
                                    seriesContext = seriesContext
                                        ?.takeIf { it.series.id == series.id && it.series.serverId == series.serverId }
                                        ?: SeriesContext(series, emptyList())
                                    selection = PlaybackTarget.libraryEpisode(series, episode)
                                },
                                onEpisodes = { episodes ->
                                    seriesContext = SeriesContext(selectedSeries.first, episodes)
                                },
                            )
                            openStreamingProvider != null -> StreamingCatalogScreen(
                                provider = openStreamingProvider!!,
                                client = client,
                                onBack = { openStreamingProvider = null },
                                onOpenItem = openItem,
                                privacy = privacyGate,
                                watchedKeys = watchedStatusKeys,
                                logosWhite = settings.streamingLogosWhite,
                                // Apple's `VeyraBentoCatalog`: dezelfde `VeyraPosterCard` met titelmenu.
                                cardMenu = cardMenuForLists,
                            )
                            openOfficialCollection != null -> OfficialCollectionScreen(
                                collectionId = openOfficialCollection!!.first,
                                name = openOfficialCollection!!.second,
                                client = client,
                                collections = collectionsStore,
                                watchedKeys = watchedStatusKeys,
                                version = personalVersion,
                                onBack = { openOfficialCollection = null },
                                onOpenItem = openItem,
                                onPersonalChange = personalChanged,
                                privacy = privacyGate,
                            )
                            openPerson != null -> PersonDetailScreen(
                                personId = openPerson!!.first,
                                name = openPerson!!.second,
                                client = client,
                                onBack = { openPerson = null },
                                onOpenItem = openItem,
                                privacy = privacyGate,
                                watchedKeys = watchedStatusKeys,
                            )
                            selectedItem != null -> DetailScreen(
                                item = selectedItem,
                                accounts = PrivacyFilter.visibleAccounts(accounts, privacyGate),
                                client = client,
                                resolver = sourceResolver,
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
                                trakt = traktController,
                                kronix = kronixController,
                                mdbList = mdbListController,
                                journal = journalStore,
                                queue = nowQueueStore,
                                taste = surpriseTasteStore,
                                // Apple: `VeyraTasteProfile.recordInterest` voedt dezelfde weggetik-lijst die
                                // Home gebruikt (`VeyraNowSettings.dismissedIDs`), dus "Niet interessant" in
                                // het titelmenu haalt de titel ook van Home en "Interessant" zet hem terug.
                                onTasteJudgement = { item, interested ->
                                    titleFeedbackStore.record(
                                        item,
                                        if (interested) {
                                            com.veyra.windows.data.personal.TitleJudgement.Interested
                                        } else {
                                            com.veyra.windows.data.personal.TitleJudgement.NotInterested
                                        },
                                    )
                                    val id = NowDismissals.id(item)
                                    val updated = if (interested) {
                                        val (dismissed, snoozed) = NowDismissals.restore(
                                            settings.nowDismissedIds, settings.nowSnoozedUntil, id,
                                        )
                                        settings.copy(nowDismissedIds = dismissed, nowSnoozedUntil = snoozed)
                                    } else {
                                        val (dismissed, snoozed) = NowDismissals.dismiss(
                                            settings.nowDismissedIds, settings.nowSnoozedUntil, id,
                                        )
                                        settings.copy(nowDismissedIds = dismissed, nowSnoozedUntil = snoozed)
                                    }
                                    if (runCatching { settingsStore.save(updated) }.isSuccess) settings = updated
                                },
                                hiddenTitles = hiddenTitlesStore,
                                watchMemory = watchMemoryStore,
                                artwork = artworkStore,
                                progressStore = progressStore,
                                episodeOrdering = episodeOrderingStore,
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
                                onOpenOfficialCollection = { id, name -> openOfficialCollection = id to name },
                                onOpenPerson = { person -> openPerson = person.id to person.name },
                                privacy = privacyGate,
                                watchedStatusKeys = watchedStatusKeys,
                            )
                            openCollectionId != null -> CollectionDetailScreen(
                                collectionId = openCollectionId!!,
                                collections = collectionsStore,
                                watchedKeys = watchedStatusKeys,
                                version = personalVersion,
                                onBack = { openCollectionId = null },
                                onOpenItem = openItem,
                                onPersonalChange = personalChanged,
                                privacy = privacyGate,
                            )
                            else -> when (destination) {
                                VeyraDestination.Home -> HomeScreen(
                                    client = client,
                                    onOpenSettings = openSettings,
                                    onOpenItem = openItem,
                                    onNavigate = { destination = it },
                                    onOpenCollection = { id -> openCollectionId = id },
                                    onOpenStreaming = { provider ->
                                        openStreamingProvider = provider
                                        destination = VeyraDestination.Home
                                    },
                                    continueWatching = PrivacyFilter.visibleProgress(progressStore.continueWatching(), privacyGate),
                                    onContinueWatching = onContinueEntry,
                                    showHeroOnHome = settings.showHeroOnHome,
                                    heroUsesTaste = settings.heroUsesTaste,
                                    heroUnwatchedOnly = settings.heroUnwatchedOnly,
                                    heroStyle = settings.heroStyle,
                                    playerOpen = playing != null,
                                    traktRatings = traktController.library.ratings,
                                    heroPrimarySource = settings.heroPrimarySource,
                                    heroSecondarySource = settings.heroSecondarySource,
                                    homeCardSize = settings.homeCardSize,
                                    showNowReleases = settings.showNowReleases,
                                    showNowTaste = settings.showNowTaste,
                                    showNowSport = settings.showNowSport,
                                    showNowNewOnChannels = settings.showNowNewOnChannels,
                                    showNowQueue = settings.showNowQueue,
                                    bedtimeMinutes = settings.bedtimeMinutes,
                                    regional = settings.regional,
                                    regionCountry = settings.regionCountry,
                                    nowDismissedIds = settings.nowDismissedIds,
                                    nowSnoozedUntil = settings.nowSnoozedUntil,
                                    // "Niet interessant" / "Vandaag niet" en "Interessant" (zie hierboven).
                                    onDismissNow = dismissNowSetting,
                                    onRestoreNow = restoreNowSetting,
                                    onJudge = judgeTitle,
                                    titleFeedback = titleFeedbackStore,
                                    onOpenSimilar = { item -> cardSimilarLoading = item },
                                    onOpenArtwork = { item -> cardArtworkOptions = null; cardArtwork = item },
                                    onPersonalChange = personalChanged,
                                    // "Verwijderen van kijklijst" in het kaartmenu van de rij Kijklijst
                                    // (Apple: `VeyraHomeWatchlistSection`): lokaal weg, en mee met Kronix en Trakt.
                                    onRemoveFromWatchlist = { item ->
                                        watchlistStore.remove(item)
                                        if (kronixController.linked) kronixController.onWatchlist(item, false)
                                        rootScope.launch { traktController.mirrorWatchlist(item, false) }
                                        personalChanged()
                                    },
                                    chosenIptvSeriesCategories = settings.chosenIptvSeriesCategories,
                                    showContinueWatching = settings.showContinueWatching,
                                    continueWatchingLimit = settings.continueWatchingLimit,
                                    showUpcoming = settings.showUpcoming,
                                    liveFavoritesOnly = settings.liveFavoritesOnly,
                                    homeLayout = remember(personalVersion) { homeLayoutStore.load() },
                                    // "Rij bewerken…" in het kaartmenu van Home (Apple: `VeyraRowEditSheet`).
                                    onHomeLayoutChange = { next ->
                                        homeLayoutStore.save(next)
                                        personalChanged()
                                    },
                                    favorites = favoritesStore,
                                    watchlist = watchlistStore,
                                    ratings = ratingsStore,
                                    history = historyStore,
                                    reminders = remindersStore,
                                    collections = collectionsStore,
                                    queue = nowQueueStore,
                                    hiddenTitles = hiddenTitlesStore,
                                    watchMemory = if (settings.useWatchMemory) watchMemoryStore else null,
                                    version = personalVersion,
                                    privacy = privacyGate,
                                    streamingStore = streamingStore,
                                    streamingLogosWhite = settings.streamingLogosWhite,
                                    mdbList = mdbListController,
                                    shelvesController = shelvesController,
                                    traktController = traktController,
                                    traktConnected = traktController.linked,
                                    musicVideos = musicVideoStore,
                                    onOpenMusic = { destination = VeyraDestination.Music },
                                    watchedKeys = watchedStatusKeys,
                                    exposure = exposureStore,
                                    railLedger = railLedger,
                                    coWatch = coWatchStore,
                                    profiles = profilesStore,
                                    watchedStatus = watchedStatusKeys,
                                    social = kronixController.social,
                                    kronixActive = kronixController.linked,
                                    kronixSeasonMarks = if (kronixController.linked) {
                                        kronixController.homeRails.seasonMarks()
                                    } else {
                                        emptyMap()
                                    },
                                    kronixHomeRails = if (kronixController.linked) kronixController.homeRails else KronixHomeRails(),
                                    kronixCalendar = if (kronixController.linked) kronixController.calendar else emptyList(),
                                    traktCalendar = traktCalendar,
                                    iptvStore = iptvStore,
                                    iptvRepository = iptvRepository,
                                    sportsStore = sportsStore,
                                    sportsClient = espnClient,
                                    onOpenSports = { destination = VeyraDestination.Sports },
                                    onPlaySportMatch = { match ->
                                        pendingSportPlay = match
                                        pendingSportChoose = false
                                        destination = VeyraDestination.Sports
                                    },
                                    onChooseSportChannel = { match ->
                                        pendingSportPlay = match
                                        pendingSportChoose = true
                                        destination = VeyraDestination.Sports
                                    },
                                    podcasts = podcastStore,
                                    onPlayPodcast = { podcast, progress -> podcastPlayer.play(progress.episode, podcast) },
                                    onOpenIptvFilm = { film -> selection = PlaybackTarget.iptvFilm(film) },
                                    onOpenIptvSeries = { show -> selection = PlaybackTarget.iptvSeries(show) },
                                    onPlayLive = { request, zap, onFinished ->
                                        finishLive()
                                        liveOnFinished = onFinished
                                        liveStartedAt = System.currentTimeMillis()
                                        liveZap = zap
                                        playing = request
                                    },
                                    onReady = onHomeReady,
                                )
                                VeyraDestination.Now -> VeyraNowScreen(
                                    client = client,
                                    favorites = favoritesStore,
                                    watchlist = watchlistStore,
                                    ratings = ratingsStore,
                                    history = historyStore,
                                    reminders = remindersStore,
                                    pairwiseStore = pairwiseTasteStore,
                                    queue = nowQueueStore,
                                    // "Verder kijken" op de Now-pagina (Apple: `kronixOrLocalContinue` +
                                    // `continueWatchingLimit`): Kronix' rails eerst, aangevuld met wat alleen
                                    // deze pc als onderbroken kent; privé- en verborgen titels blijven weg.
                                    continueWatching = if (kronixController.linked) {
                                        KronixHomeRule.continueEntries(
                                            kronixController.homeRails,
                                            PrivacyFilter.visibleProgress(progressStore.continueWatching(), privacyGate),
                                        )
                                    } else {
                                        PrivacyFilter.visibleProgress(progressStore.continueWatching(), privacyGate)
                                    },
                                    onContinueWatching = onContinueEntry,
                                    hiddenTitles = hiddenTitlesStore,
                                    kronixSeasonMarks = if (kronixController.linked) {
                                        kronixController.homeRails.seasonMarks()
                                    } else {
                                        emptyMap()
                                    },
                                    traktCalendar = traktCalendar,
                                    // "Niet interessant" / "Vandaag niet" / "Interessant" op de kaarten
                                    // van "Voor jou" (Apple: `VeyraRibbonDismissMenu`), dezelfde instellingen als op Home.
                                    nowDismissedIds = settings.nowDismissedIds,
                                    nowSnoozedUntil = settings.nowSnoozedUntil,
                                    onDismissNow = dismissNowSetting,
                                    onRestoreNow = restoreNowSetting,
                                    onJudge = judgeTitle,
                                    // Dezelfde kaartmenu-acties als op Home (Apple: `VeyraTitleMenuItems`):
                                    // volgen (als de instelling aan staat), "Vergelijkbaar" en "Ander beeld".
                                    watchMemory = if (settings.useWatchMemory) watchMemoryStore else null,
                                    onOpenSimilar = { item -> cardSimilarLoading = item },
                                    onOpenArtwork = { item -> cardArtworkOptions = null; cardArtwork = item },
                                    version = personalVersion,
                                    onPersonalChange = personalChanged,
                                    onOpenItem = openItem,
                                    onOpenSettings = openSettings,
                                    privacy = privacyGate,
                                    watchedStatusKeys = watchedStatusKeys,
                                )
                                VeyraDestination.Movies -> CatalogScreen(
                                    kind = MediaKind.Movie,
                                    client = client,
                                    onOpenSettings = openSettings,
                                    onOpenItem = openItem,
                                    onNavigate = { destination = it },
                                    privacy = privacyGate,
                                    mdbList = mdbListController,
                                    watchedKeys = watchedStatusKeys,
                                    kronix = kronixController,
                                    // Apple's `MoviesView`: het titelmenu plus bekeken/voortgang op elke kaart.
                                    cardMenu = cardMenuForLists,
                                )
                                VeyraDestination.Series -> CatalogScreen(
                                    kind = MediaKind.Series,
                                    client = client,
                                    onOpenSettings = openSettings,
                                    onOpenItem = openItem,
                                    onNavigate = { destination = it },
                                    privacy = privacyGate,
                                    mdbList = mdbListController,
                                    watchedKeys = watchedStatusKeys,
                                    kronix = kronixController,
                                    // Apple's `SeriesView`: het titelmenu plus bekeken/voortgang op elke kaart.
                                    cardMenu = cardMenuForLists,
                                )
                                VeyraDestination.Library -> LibraryScreen(
                                    accounts = PrivacyFilter.visibleAccounts(accounts, privacyGate),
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
                                    privacy = privacyGate,
                                    watchedKeys = watchedStatusKeys,
                                    // "Verwijder uit favorieten" in het kaartmenu (Apple: `VeyraFavoritesView`):
                                    // lokaal weg, en mee met Kronix en Trakt.
                                    onRemoveFavorite = { item ->
                                        favoritesStore.remove(item)
                                        if (kronixController.linked) kronixController.onFavorite(item, false)
                                        rootScope.launch { traktController.mirrorFavorite(item, false) }
                                        personalChanged()
                                    },
                                    // Apple's `VeyraTitleMenuItems` op een favorietkaart: dezelfde acties
                                    // als Home, Veyra Now en de Kijklijst (`cardMenuForLists`).
                                    cardMenu = cardMenuForLists,
                                )
                                VeyraDestination.Watchlist -> WatchlistScreen(
                                    watchlist = watchlistStore,
                                    onOpenItem = openItem,
                                    version = personalVersion,
                                    privacy = privacyGate,
                                    client = client,
                                    watchedKeys = watchedStatusKeys,
                                    // Apple's `WatchlistView`: het titelmenu plus "Verwijderen van kijklijst"
                                    // (lokaal weg, en mee met Kronix en Trakt), net als "Verwijder uit
                                    // favorieten" hierboven.
                                    cardMenu = cardMenuForLists,
                                    onRemoveWatchlist = { item ->
                                        watchlistStore.remove(item)
                                        if (kronixController.linked) kronixController.onWatchlist(item, false)
                                        rootScope.launch { traktController.mirrorWatchlist(item, false) }
                                        personalChanged()
                                    },
                                    // Apple's `WatchlistView.kronixMoveButtons`: met Kronix als bron is
                                    // de kijklijst te herordenen en gaan de verschoven tijdstippen mee.
                                    reorderEnabled = kronixController.linked,
                                    onReordered = { changed ->
                                        kronixController.onWatchlistMoved(changed)
                                        personalChanged()
                                    },
                                )
                                VeyraDestination.History -> HistoryScreen(
                                    history = historyStore,
                                    progressStore = progressStore,
                                    version = personalVersion,
                                    onOpenItem = openItem,
                                    onPersonalChange = personalChanged,
                                    onCleared = { kronixController.onHistoryCleared() },
                                    privacy = privacyGate,
                                    journal = journalStore,
                                    journalSynced = kronixController.linked,
                                )
                                VeyraDestination.Collections -> CollectionsScreen(
                                    client = client,
                                    collections = collectionsStore,
                                    version = personalVersion,
                                    onOpen = { id -> openCollectionId = id },
                                    onPersonalChange = personalChanged,
                                    privacy = privacyGate,
                                    watchedKeys = watchedStatusKeys,
                                )
                                VeyraDestination.Search -> SearchScreen(
                                    client = client,
                                    onOpenSettings = openSettings,
                                    onOpenItem = openItem,
                                    privacy = privacyGate,
                                    history = searchHistoryStore,
                                    watchedKeys = watchedStatusKeys,
                                    onOpenPerson = { id, name -> openPerson = id to name },
                                )
                                VeyraDestination.Live -> if (profilesStore.blocksLiveTv()) {
                                    KidsProfileBlocked(
                                        title = "Live tv niet beschikbaar",
                                        detail = "Een kinderprofiel speelt geen live tv of terugkijken. Kies een ander kijkprofiel of zet het kinderprofiel uit.",
                                        onClose = { goTo(VeyraDestination.Home) },
                                    )
                                } else {
                                    LiveTvScreen(
                                        store = iptvStore,
                                        repository = iptvRepository,
                                        onPlayLive = { request, zap, onFinished ->
                                            finishLive()
                                            liveOnFinished = onFinished
                                            liveStartedAt = System.currentTimeMillis()
                                            liveZap = zap
                                            playing = request
                                        },
                                        onOpenMultiview = { all, chosen, favorites ->
                                            multiview = MultiviewLaunch(all, chosen, favorites)
                                        },
                                        onOpenSettings = openSettings,
                                        privacy = privacyGate,
                                        client = client,
                                        persistSeenBroadcasts = settings.useWatchMemory,
                                    )
                                }
                                VeyraDestination.Podcasts -> PodcastsScreen(
                                    store = podcastStore,
                                    player = podcastPlayer,
                                    search = podcastSearch,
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
                                    chooseChannelOnTap = settings.chooseChannelOnTap,
                                    autoPlayMatch = pendingSportPlay,
                                    autoPlayChooseChannel = pendingSportChoose,
                                    onAutoPlayConsumed = {
                                        pendingSportPlay = null
                                        pendingSportChoose = false
                                    },
                                    searchChannels = { match ->
                                        val providers = PrivacyFilter.visibleProviders(iptvStore.state.providers, privacyGate)
                                            .filter { it.enabled }
                                        val channels = iptvRepository.allChannels(providers).channels
                                        // Eerst de zenderserver van de aanbieder (`/sports/channels`): die kent
                                        // de volledige gids, meet de starttijd van elke stream en rangschikt op
                                        // zekerheid, beeldkwaliteit en snelheid. Kent de server de route niet,
                                        // dan matcht de app zelf op de bewaarde gids zoals voorheen (W524627).
                                        val request = SportChannelsRequest(
                                            teams = listOf(match.home.name, match.away.name),
                                            start = match.date,
                                            end = match.endDate,
                                            title = match.rankedTitle,
                                            competition = match.league.name,
                                            broadcast = match.tvBroadcast,
                                            abbreviations = listOf(match.home.abbreviation, match.away.abbreviation),
                                        )
                                        SportChannelsClient.search(providers, channels, request) ?: run {
                                            val guide = iptvRepository.guide(providers, channels).programmes
                                            SportChannelMatcher.search(match, channels, guide)
                                        }
                                    },
                                    onPlayChannel = { channel, programme ->
                                        val channelTitle = channel.name
                                        val title = programme?.title?.takeIf { it.isNotBlank() } ?: channelTitle
                                        val source = PlayableSource(
                                            id = "live-${channel.id}",
                                            serverId = "iptv-${channel.providerId}",
                                            serverName = channel.providerName,
                                            name = channelTitle,
                                            description = listOfNotNull(channel.group, "Live").joinToString(" · "),
                                            url = channel.streamUrl,
                                            releaseName = title,
                                            group = "IPTV",
                                        )
                                        iptvStore.rememberChannel(channel.id)
                                        playing = PlaybackRequest(
                                            source = source,
                                            title = title,
                                            subtitle = listOfNotNull(channelTitle, "Live").joinToString(" · "),
                                            queryTitle = title,
                                            posterUrl = programme?.iconUrl ?: channel.logoUrl,
                                            contentId = "live:${channel.id}",
                                            isLive = true,
                                        )
                                    },
                                )
                                VeyraDestination.Trakt -> TraktScreen(
                                    controller = traktController,
                                    historyStore = historyStore,
                                    onOpenItem = openItem,
                                    onOpenSettings = openSettings,
                                    onPersonalChange = personalChanged,
                                )
                                VeyraDestination.Simkl -> SimklScreen(
                                    controller = simklController,
                                    onOpenItem = openItem,
                                    onOpenSettings = openSettings,
                                    privacy = privacyGate,
                                )
                                VeyraDestination.Social -> {
                                    val social = kronixController.social
                                    if (social != null) {
                                        SociaalScreen(
                                            controller = social,
                                            kronixLinked = kronixController.linked,
                                            onOpenItem = openItem,
                                            onOpenSettings = openSettings,
                                            privacy = privacyGate,
                                        )
                                    } else {
                                        PlaceholderScreen(destination)
                                    }
                                }
                                VeyraDestination.Ask -> AskScreen(
                                    client = client,
                                    favorites = favoritesStore,
                                    watchlist = watchlistStore,
                                    history = historyStore,
                                    iptvStore = iptvStore,
                                    iptvRepository = iptvRepository,
                                    version = personalVersion,
                                    onOpenItem = openItem,
                                    onOpenLive = { destination = VeyraDestination.Live },
                                    onOpenSettings = openSettings,
                                    privacy = privacyGate,
                                    profiles = profilesStore,
                                )
                                VeyraDestination.Surprise -> SurpriseScreen(
                                    client = client,
                                    favorites = favoritesStore,
                                    watchlist = watchlistStore,
                                    history = historyStore,
                                    shownStore = surpriseShownStore,
                                    tasteStore = surpriseTasteStore,
                                    version = personalVersion,
                                    onOpenItem = openItem,
                                    onOpenSettings = openSettings,
                                    onClose = { goBack() },
                                    privacy = privacyGate,
                                    explorationLevel = settings.exploration,
                                    profiles = profilesStore,
                                )
                                VeyraDestination.Settings -> SettingsScreen(
                                    settings = settings,
                                    onTestNotification = {
                                        rootScope.launch {
                                            delay(5_000)
                                            desktopNotifier.notify(NotificationPlanner.testNotification())
                                        }
                                    },
                                    client = client,
                                    watchMemory = watchMemoryStore,
                                    nowQueue = nowQueueStore,
                                    favoritesStore = favoritesStore,
                                    watchlistStore = watchlistStore,
                                    ratingsStore = ratingsStore,
                                    remindersStore = remindersStore,
                                    pairwiseStore = pairwiseTasteStore,
                                    exposureStore = exposureStore,
                                    railLedger = railLedger,
                                    coWatchStore = coWatchStore,
                                    profilesStore = profilesStore,
                                    measurementStore = technicalMeasurementStore,
                                    trackMemory = trackMemoryStore,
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
                                    espnClient = espnClient,
                                    backupManager = backupManager,
                                    personalVersion = personalVersion,
                                    onPersonalChange = personalChanged,
                                    playbackSettings = playbackSettings,
                                    onPlaybackSettingsChange = updatePlaybackSettings,
                                    privacyGate = privacyGate,
                                    collectionsStore = collectionsStore,
                                    streamingStore = streamingStore,
                                    openPrivacyRequest = settingsPrivacyRequest,
                                    openAboutRequest = settingsAboutRequest,
                                    updater = updateController,
                                    trakt = traktController,
                                    simkl = simklController,
                                    kronix = kronixController,
                                    mdbList = mdbListController,
                                    podcastStore = podcastStore,
                                    historyStore = historyStore,
                                    progressStore = progressStore,
                                    hiddenTitles = hiddenTitlesStore,
                                    homeLayoutStore = homeLayoutStore,
                                    shelvesController = shelvesController,
                                    onQuitApplication = onQuitApplication,
                                    onSave = { updated: AppSettings ->
                                        // "Weggetikte items terugzetten" wist ook de oordelen erachter (Apple: `clearDismissedTitles`).
                                        if (settings.nowDismissedIds.isNotEmpty() && updated.nowDismissedIds.isEmpty()) {
                                            titleFeedbackStore.clear()
                                        }
                                        val ok = runCatching { settingsStore.save(updated) }.isSuccess
                                        if (ok) settings = updated
                                        ok
                                    },
                                    onBack = { destination = VeyraDestination.Home },
                                    onNavigate = { target -> destination = target },
                                )
                                VeyraDestination.Music -> MusicVideosScreen(
                                    store = musicVideoStore,
                                    player = musicVideoPlayer,
                                    accounts = PrivacyFilter.visibleAccounts(accounts, privacyGate),
                                    privacy = privacyGate,
                                )
                                else -> PlaceholderScreen(destination)
                            }
                        }
                        if (destination != VeyraDestination.Podcasts && podcastPlayer.now != null) {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                PodcastMiniBar(
                                    player = podcastPlayer,
                                    onOpen = {
                                        clearOverlays()
                                        destination = VeyraDestination.Podcasts
                                    },
                                )
                            }
                        }
                        }
                    }
                    }
                }
                }
            }
            if (musicVideoPlayer.state.open) {
                val windowedChrome = !isFullscreen && !isFloating
                MusicVideoPlayerOverlay(player = musicVideoPlayer, windowedChrome = windowedChrome)
                if (windowedChrome) {
                    WindowedCaptionOverlay(
                        isMaximized = windowMaximized,
                        onMinimize = onMinimizeWindow,
                        onToggleMaximize = onToggleMaximizeWindow,
                        onClose = onQuitApplication,
                        onMoveWindow = onMoveWindow,
                    )
                }
            }
            afterWatch?.let { suggestion ->
                if (playing == null) {
                    SimilarAfterWatchOverlay(
                        suggestion = suggestion,
                        onOpen = { item ->
                            afterWatch = null
                            openItem(item)
                        },
                        onClose = { afterWatch = null },
                    )
                    if (!isFullscreen && !isFloating) {
                        WindowedCaptionOverlay(
                            isMaximized = windowMaximized,
                            onMinimize = onMinimizeWindow,
                            onToggleMaximize = onToggleMaximizeWindow,
                            onClose = onQuitApplication,
                            onMoveWindow = onMoveWindow,
                        )
                    }
                }
            }
            cardSimilar?.let { (item, list) ->
                SimilarTitlesDialog(
                    item = item,
                    similarTitles = list,
                    watchedKeys = watchedStatusKeys,
                    onDismiss = { cardSimilar = null },
                    onOpenItem = openItem,
                )
            }
            cardArtwork?.let { item ->
                ArtworkPickerDialog(
                    item = item,
                    options = cardArtworkOptions,
                    artwork = artworkStore,
                    onPersonalChange = personalChanged,
                    onDismiss = { cardArtwork = null; cardArtworkOptions = null },
                )
            }
            if (showUnlock) {
                PrivacyUnlockDialog(
                    gate = privacyGate,
                    onClose = {
                        showUnlock = false
                        runCatching { focusRequester.requestFocus() }
                    },
                    onOpenSettings = ::openPrivacySettings,
                )
            }
            ProviderBusyDialog()
            GoalAlertOverlay(center = goalAlertCenter)
            ProgrammeAlertOverlay(center = programmeAlertCenter) { start ->
                val snapshot = programmeGuideSnapshot
                val channel = snapshot?.channels?.get(start.channelId)
                if (snapshot != null && channel != null) {
                    val row = HomeGuideRow(channel, snapshot.programmes[start.channelId].orEmpty())
                    openFavorite(row, listOf(row))
                }
            }
        }
    }
}
