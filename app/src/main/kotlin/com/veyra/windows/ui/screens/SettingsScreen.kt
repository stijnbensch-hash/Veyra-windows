package com.veyra.windows.ui.screens

import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.artwork.ArtworkLanguage
import com.veyra.windows.data.artwork.ArtworkTitleDisplay
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.HeroList
import com.veyra.windows.data.HeroSource
import com.veyra.windows.data.HeroSourceDefaults
import com.veyra.windows.data.TimeFormatStyle
import com.veyra.windows.data.settings.VeyraClock
import com.veyra.windows.data.shelves.ShelvesController
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StarHalf
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import com.veyra.windows.data.AppInfo
import com.veyra.windows.data.AppSettings
import com.veyra.windows.data.personal.NowDismissals
import com.veyra.windows.data.personal.NowExploration
import com.veyra.windows.data.personal.NowRegion
import com.veyra.windows.data.personal.TasteChoices
import com.veyra.windows.data.AppTextSize
import com.veyra.windows.data.CatalogLanguageFilter
import com.veyra.windows.data.PosterEnrichmentMode
import com.veyra.windows.data.PosterRatingSource
import com.veyra.windows.data.poster.PosterEnrichmentStore
import com.veyra.windows.data.ImageStore
import com.veyra.windows.data.TmdbBuildConfig
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.home.StreamingStore
import com.veyra.windows.data.HomeCardSize
import com.veyra.windows.data.home.HomeLayout
import com.veyra.windows.data.home.HomeLayoutStore
import com.veyra.windows.data.home.HomePresets
import com.veyra.windows.data.home.HomeRow
import com.veyra.windows.data.iptv.IptvRepository
import com.veyra.windows.data.kronix.KronixController
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.data.lighting.HueLightStore
import com.veyra.windows.data.mdblist.MdbListController
import com.veyra.windows.data.podcast.PodcastStore
import com.veyra.windows.data.simkl.SimklController
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.personal.HiddenTitlesStore
import com.veyra.windows.data.personal.PersonalBackupManager
import com.veyra.windows.data.playback.PlaybackSettings
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.servers.FormatFilters
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.data.servers.SourceOrderStore
import com.veyra.windows.data.settings.SettingsPage
import com.veyra.windows.data.settings.MetadataRatingIconCatalog
import com.veyra.windows.data.settings.RatingSource
import com.veyra.windows.data.settings.SettingsSearch
import com.veyra.windows.data.settings.SettingsSearchEntry
import com.veyra.windows.data.shortcuts.VeyraShortcut
import com.veyra.windows.data.sports.EspnSportsClient
import com.veyra.windows.data.sports.SportsStore
import com.veyra.windows.data.sports.SportsTeamDirectory
import com.veyra.windows.data.sports.TheSportsDbClient
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.updater.UpdateController
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.VeyraRadius
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.theme.veyraGlass
import com.veyra.windows.ui.FileDialogs
import com.veyra.windows.ui.UpdaterSection
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.MoreDestinations
import com.veyra.windows.ui.VeyraDestination
import com.veyra.windows.ui.VeyraNavItem
import com.veyra.windows.ui.VeyraTextField
import java.nio.file.Path

/**
 * Instellingen met dezelfde indeling als Apple, nu ook met zoeken: een treffer opent de pagina waar
 * de instelling staat (Algemeen, Afspelen, Bronnen, Live tv, Sport, Privé, Data, Sneltoetsen en Over).
 */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    client: TmdbClient,
    settingsPath: String,
    serverStorePath: String,
    accounts: List<MediaServerAccount>,
    onAccountsChange: (List<MediaServerAccount>) -> Unit,
    formatFilters: FormatFilters,
    onFormatFiltersChange: (FormatFilters) -> Unit,
    sourceOrderStore: SourceOrderStore,
    iptvStore: IptvStore,
    iptvRepository: IptvRepository,
    sportsStore: SportsStore,
    sportsTeamDirectory: SportsTeamDirectory,
    sportsDb: TheSportsDbClient,
    /** ESPN-client met standen, ranglijsten en nieuws in het geheugen, voor "Cache legen". */
    espnClient: EspnSportsClient? = null,
    backupManager: PersonalBackupManager,
    personalVersion: Int,
    onPersonalChange: () -> Unit,
    playbackSettings: PlaybackSettings,
    onPlaybackSettingsChange: (PlaybackSettings) -> Unit,
    privacyGate: PrivacyGate,
    collectionsStore: CollectionsStore,
    streamingStore: StreamingStore,
    openPrivacyRequest: Int = 0,
    openAboutRequest: Int = 0,
    /** Kijkgeheugen, voor "Kijkgeheugen wissen" onder Home > Veyra Now (Apple: `VeyraNowSettingsView` > Kijkgeheugen). */
    watchMemory: com.veyra.windows.data.personal.WatchMemoryStore? = null,
    /** Winkels voor "Wat Veyra onthoudt" onder Data (Apple: `VeyraWhatVeyraRemembersView`). */
    favoritesStore: com.veyra.windows.data.personal.SavedTitlesStore? = null,
    watchlistStore: com.veyra.windows.data.personal.SavedTitlesStore? = null,
    ratingsStore: com.veyra.windows.data.personal.TitleRatingsStore? = null,
    remindersStore: com.veyra.windows.data.personal.NowRemindersStore? = null,
    /** De keuzes uit "Leer Veyra kennen met zes keuzes" (Apple: `VeyraPairwiseTasteStore`). */
    pairwiseStore: com.veyra.windows.data.personal.PairwiseTasteStore? = null,
    /** Blootstelling, railmeting en kijkpatronen, voor "Wat Veyra onthoudt" (W1540). */
    exposureStore: com.veyra.windows.data.personal.ExposureStore? = null,
    railLedger: com.veyra.windows.data.home.RailLedger? = null,
    coWatchStore: com.veyra.windows.data.home.CoWatchStore? = null,
    /** Kijkprofielen (Apple: `VeyraWatchProfiles`), W1542. */
    profilesStore: com.veyra.windows.data.personal.WatchProfilesStore? = null,
    /** Technische afspeelmetingen (Apple: `VeyraTechnicalEventBuffer`). */
    measurementStore: com.veyra.windows.data.diagnostics.TechnicalMeasurementStore? = null,
    /** Onthouden audiotaal, ondertitel en gewoonte, voor "Wat Veyra onthoudt". */
    trackMemory: com.veyra.windows.data.playback.TrackMemoryStore? = null,
    /** "Mijn rij", voor het aantal titels en "Rij leegmaken" (Apple: `VeyraNowSettingsView` > Mijn rij). */
    nowQueue: com.veyra.windows.data.personal.NowQueueStore? = null,
    updater: UpdateController,
    trakt: TraktController,
    simkl: SimklController,
    kronix: KronixController,
    mdbList: MdbListController,
    podcastStore: PodcastStore,
    historyStore: WatchHistoryStore,
    progressStore: com.veyra.windows.data.playback.WatchProgressStore? = null,
    /** Verborgen titels, met "Weer tonen" onder Home > Verder kijken & Binnenkort (Apple: `VeyraHiddenTitlesSection`). */
    hiddenTitles: HiddenTitlesStore? = null,
    /** De Home-indeling (Apple: `VeyraHomeLayoutStore`), aangepast onder Home > Indeling. */
    homeLayoutStore: HomeLayoutStore? = null,
    /** Eigen planken en mappen (`shelves.json`), beheerd onder "Eigen planken". */
    shelvesController: ShelvesController? = null,
    onQuitApplication: () -> Unit = {},
    /** "Testmelding sturen" onder Meldingen (Apple: `VeyraNowReminders.sendTestNotification`). */
    onTestNotification: (() -> Unit)? = null,
    onSave: (AppSettings) -> Boolean,
    onBack: () -> Unit,
    onNavigate: (VeyraDestination) -> Unit = {},
) {
    // Apple's SettingsView is een lijst met kaarten per onderwerp die naar een eigen pagina leidt
    // (`NavigationStack`). `null` is het overzicht; een pagina is de detailweergave.
    var page by remember { mutableStateOf<SettingsPage?>(null) }
    var memoryRevision by remember { mutableIntStateOf(0) }
    val memoryEntries = remember(watchMemory, personalVersion, memoryRevision) { watchMemory?.all().orEmpty() }
    var queueRevision by remember { mutableIntStateOf(0) }
    val queueEntries = remember(nowQueue, personalVersion, queueRevision) { nowQueue?.all().orEmpty() }
    var searchQuery by remember { mutableStateOf("") }
    LaunchedEffect(openPrivacyRequest) {
        if (openPrivacyRequest > 0) {
            page = SettingsPage.Privacy
            searchQuery = ""
        }
    }
    LaunchedEffect(openAboutRequest) {
        if (openAboutRequest > 0) {
            page = SettingsPage.About
            searchQuery = ""
        }
    }
    val searchResults = remember(searchQuery) { SettingsSearch.results(searchQuery) }

    var token by remember(settings) { mutableStateOf(settings.tmdbReadAccessToken) }
    var language by remember(settings) { mutableStateOf(settings.language) }
    var region by remember(settings) { mutableStateOf(settings.region) }
    var textSize by remember(settings) { mutableStateOf(settings.textSize) }
    var notificationsEnabled by remember(settings) { mutableStateOf(settings.notificationsEnabled) }
    var notifyReminders by remember(settings) { mutableStateOf(settings.notifyReminders) }
    var startupAnimation by remember(settings) { mutableStateOf(settings.startupAnimation) }
    var saved by remember { mutableStateOf<Boolean?>(null) }

    var backupMessage by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var restorePath by remember { mutableStateOf("") }
    var confirmRestore by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var historyMessage by remember { mutableStateOf<String?>(null) }
    var historyRevision by remember { mutableStateOf(0) }
    var showMeasurements by remember { mutableStateOf(false) }
    var measurementRevision by remember { mutableIntStateOf(0) }
    val measurements = remember(measurementRevision, measurementStore) { measurementStore?.all().orEmpty() }
    var confirmClearTrakt by remember { mutableStateOf(false) }
    var backupTick by remember { mutableIntStateOf(0) }
    var cacheMessage by remember { mutableStateOf<String?>(null) }
    val backups = remember(backupTick, personalVersion, backupManager) { backupManager.backups() }
    val personalSummary = remember(backupTick, personalVersion, backupManager) { backupManager.snapshot().summary }

    val saveSettings: () -> Unit = {
        val cleaned = settings.copy(
            tmdbReadAccessToken = token.trim(),
            language = language.trim().ifEmpty { "nl-NL" },
            region = region.trim().uppercase().ifEmpty { "NL" },
            textSize = textSize,
            notificationsEnabled = notificationsEnabled,
            notifyReminders = notifyReminders,
            startupAnimation = startupAnimation,
        )
        saved = onSave(cleaned)
        if (saved == true) {
            token = cleaned.tmdbReadAccessToken
            language = cleaned.language
            region = cleaned.region
        }
    }

    val openPage: (SettingsPage) -> Unit = { target ->
        page = target
        searchQuery = ""
    }

    val hiddenServers = accounts.count { privacyGate.isServerHidden(it.id) }
    val visibleServers = accounts.size - hiddenServers
    val serverStatus = when {
        visibleServers == 0 -> if (hiddenServers > 0) "$hiddenServers verborgen (Privé)" else "Niet gekoppeld"
        else -> "$visibleServers gekoppeld"
    }
    val hiddenProviders = iptvStore.state.providers.count { privacyGate.isProviderHidden(it.id) }
    val visibleProviders = iptvStore.state.providers.size - hiddenProviders
    val iptvStatus = when {
        visibleProviders == 0 -> if (hiddenProviders > 0) "$hiddenProviders verborgen (Privé)" else "Niet ingesteld"
        else -> "$visibleProviders provider(s)"
    }
    val iptvStatusColor = if (visibleProviders == 0) VeyraColors.secondary else VeyraColors.cyan
    val hueCredentials by HueLightStore.credentials.collectAsState()
    val hueSettings by HueLightStore.settings.collectAsState()
    val hueConfigurations by HueLightStore.configurations.collectAsState()
    val huePaired = hueCredentials != null
    val lightsStatus = when {
        !huePaired -> "Niet gekoppeld"
        !hueSettings.isEnabled -> "Gekoppeld, staat uit"
        else -> hueConfigurations.firstOrNull { it.id == hueSettings.configurationId }?.name
            ?: hueConfigurations.firstOrNull()?.name
            ?: "Gekoppeld"
    }
    val lightsStatusColor = if (huePaired) VeyraColors.cyan else VeyraColors.secondary
    val latestBackup = remember(backups) {
        backups.maxByOrNull { runCatching { java.nio.file.Files.getLastModifiedTime(it).toMillis() }.getOrDefault(0L) }
    }
    val backupStatus = if (latestBackup == null) {
        "Aan, nog niets opgestuurd"
    } else {
        "Bijgewerkt " + formatBackupDate(latestBackup)
    }
    val backupStatusColor = VeyraColors.cyan

    val currentPage = page
    if (currentPage == null) {
        SettingsRoot(
            searchQuery = searchQuery,
            onSearchChange = { searchQuery = it.take(80) },
            searchResults = searchResults,
            serverStatus = serverStatus,
            serverStatusColor = VeyraColors.cyan,
            iptvStatus = iptvStatus,
            iptvStatusColor = iptvStatusColor,
            backupStatus = backupStatus,
            backupStatusColor = backupStatusColor,
            traktLinked = trakt.linked,
            kronixLinked = kronix.linked,
            lightsStatus = lightsStatus,
            lightsStatusColor = lightsStatusColor,
            onOpen = openPage,
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // Apple's SettingsView-pagina: 20 langs de randen, 12 boven en 40 onder.
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        SettingsDetailHeader(
            page = currentPage,
            onBack = {
                page = null
                searchQuery = ""
            },
        )
        Spacer(Modifier.height(16.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            Column(Modifier.widthIn(max = 760.dp)) {
                when (currentPage) {
                    SettingsPage.General -> {
                        Card("Taal en regio") {
                            Text(
                                text = "Taal waarin TMDB titels en omschrijvingen geeft (bijv. nl-NL) en regio voor films (bijv. NL).",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Taal", color = VeyraColors.secondary, fontSize = 12.sp)
                                    Spacer(Modifier.height(6.dp))
                                    VeyraTextField(
                                        value = language,
                                        onValueChange = { language = it; saved = null },
                                        placeholder = "nl-NL",
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    Text("Regio", color = VeyraColors.secondary, fontSize = 12.sp)
                                    Spacer(Modifier.height(6.dp))
                                    VeyraTextField(
                                        value = region,
                                        onValueChange = { region = it; saved = null },
                                        placeholder = "NL",
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Card("Weergave") {
                            Text(
                                text = "Tijdnotatie: geldt voor alle tijden in de app (Apple: Algemeen → Tijdnotatie): Home, tv-gids, sport, geschiedenis en afspelen.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                TimeFormatStyle.entries.forEach { option ->
                                    VeyraChip(
                                        text = option.label,
                                        selected = settings.timeFormat == option,
                                        onClick = { onSave(settings.copy(timeFormat = option)) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Oorspronkelijke taal filtert automatisch samengestelde lijsten, ook op Home: Nederlands en Engels, of alle talen. Zoeken en eigen lijsten blijven volledig beschikbaar (Apple: Algemeen → Oorspronkelijke taal).",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                CatalogLanguageFilter.entries.forEach { option ->
                                    VeyraChip(
                                        text = option.label,
                                        selected = settings.catalogLanguageFilter == option,
                                        onClick = { onSave(settings.copy(catalogLanguageFilter = option)) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Tekstgrootte voor de hele app. Standaard volgt de schaal van Windows (DPI); kies hier een grotere of kleinere maat.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                AppTextSize.entries.forEach { size ->
                                    VeyraChip(
                                        text = size.label,
                                        selected = textSize == size,
                                        onClick = { textSize = size; saved = null },
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Eenvoudige weergave aanzetten zet de tekstgrootte meteen op Groot voor wie minder op het scherm wil (Apple: Algemeen → Eenvoudige weergave aanzetten).",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            VeyraChip(
                                text = "Eenvoudige weergave aanzetten",
                                selected = textSize == AppTextSize.Large,
                                onClick = {
                                    textSize = AppTextSize.Large
                                    saved = onSave(settings.copy(textSize = AppTextSize.Large))
                                },
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Openingsanimatie: het merk, VEYRA en de slogan bij een koude start (Apple: Algemeen → Openingsanimatie). Uit toont meteen Home.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            VeyraChip(
                                text = if (startupAnimation) "Openingsanimatie aan" else "Openingsanimatie uit",
                                selected = startupAnimation,
                                onClick = { startupAnimation = !startupAnimation; saved = null },
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Posters: het jaartal naast de titel en de titels onder de posters (Apple: Algemeen → Releasejaar tonen en Titel onder poster verbergen). Zonder titel blijft het jaartal rechts staan.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                VeyraChip(
                                    text = "Releasejaar tonen",
                                    selected = settings.showReleaseYear,
                                    onClick = { onSave(settings.copy(showReleaseYear = !settings.showReleaseYear)) },
                                )
                                VeyraChip(
                                    text = "Titel onder poster verbergen",
                                    selected = settings.hideTitlesUnderPosters,
                                    onClick = { onSave(settings.copy(hideTitlesUnderPosters = !settings.hideTitlesUnderPosters)) },
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Resterende afleveringen verbergen laat het aantal \"N te gaan\" weg op posters en Verder kijken; het halve merkteken blijft staan (Apple: Algemeen → Resterende afleveringen verbergen).",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            VeyraChip(
                                text = "Resterende afleveringen verbergen",
                                selected = settings.hideEpisodesRemaining,
                                onClick = { onSave(settings.copy(hideEpisodesRemaining = !settings.hideEpisodesRemaining)) },
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Afleveringsspoilers verbergen vervaagt beeld en beschrijving van afleveringen die je nog niet zag; de titel blijft leesbaar (Apple: Algemeen → Afleveringsspoilers verbergen).",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            VeyraChip(
                                text = "Afleveringsspoilers verbergen",
                                selected = settings.hideEpisodeSpoilers,
                                onClick = { onSave(settings.copy(hideEpisodeSpoilers = !settings.hideEpisodeSpoilers)) },
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Recensies tonen zet de TMDB-recensies onderaan het detailscherm aan of uit (Apple: Algemeen → Recensies tonen).",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            VeyraChip(
                                text = "Recensies tonen",
                                selected = settings.showReviews,
                                onClick = { onSave(settings.copy(showReviews = !settings.showReviews)) },
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Card("Meldingen") {
                            Text(
                                text = "Lokale meldingen via het systeemvak. Veyra meldt je dat een herinnering uit Veyra Now vandaag uitkomt; privé-titels blijven ongenoemd.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                VeyraChip(
                                    text = "Meldingen aan",
                                    selected = notificationsEnabled,
                                    onClick = { notificationsEnabled = !notificationsEnabled; saved = null },
                                )
                                VeyraChip(
                                    text = "Herinneringen melden",
                                    selected = notifyReminders,
                                    enabled = notificationsEnabled,
                                    onClick = { notifyReminders = !notifyReminders; saved = null },
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Melden als een gevolgd programma begint toont de balk bovenin met de titel en het zenderlogo, hoe lang vooraf stel je hieronder in (Apple: Veyra Now → meldingen).",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            VeyraChip(
                                text = "Melden als een gevolgd programma begint",
                                selected = settings.programmeAlerts,
                                onClick = { onSave(settings.copy(programmeAlerts = !settings.programmeAlerts)) },
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Melding vóór het begin: hoe lang vooraf Veyra een melding toont (Apple: Veyra Now → Melding vóór het begin).",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                listOf(5, 10, 15, 30).forEach { minutes ->
                                    VeyraChip(
                                        text = "$minutes minuten",
                                        selected = settings.reminderLeadMinutes == minutes,
                                        onClick = { onSave(settings.copy(reminderLeadMinutes = minutes)) },
                                    )
                                }
                            }
                            if (onTestNotification != null) {
                                Spacer(Modifier.height(10.dp))
                                VeyraButton(
                                    text = "Testmelding sturen",
                                    prominent = false,
                                    onClick = { onTestNotification.invoke() },
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Je krijgt over vijf seconden een melding. Komt die niet aan, kijk dan of meldingen voor Veyra in de Windows-instellingen aan staan en niet op stil bezorgen.",
                                    style = MaterialTheme.typography.body2,
                                    color = VeyraColors.secondary,
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        SportsSettingsSection(
                            store = sportsStore,
                            directory = sportsTeamDirectory,
                            sportsDb = sportsDb,
                            hideScoreSpoilers = settings.hideScoreSpoilers,
                            onToggleHideScoreSpoilers = {
                                onSave(settings.copy(hideScoreSpoilers = !settings.hideScoreSpoilers))
                            },
                            chooseChannelOnTap = settings.chooseChannelOnTap,
                            onToggleChooseChannelOnTap = {
                                onSave(settings.copy(chooseChannelOnTap = !settings.chooseChannelOnTap))
                            },
                        )
                        Spacer(Modifier.height(18.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            VeyraButton(
                                text = "Bewaren",
                                onClick = saveSettings,
                            )
                            VeyraButton(text = "Terug", onClick = onBack)
                            when (saved) {
                                true -> Text("Bewaard in $settingsPath", color = VeyraColors.green, fontSize = 12.sp)
                                false -> Text("Bewaren lukte niet. Controleer of de schijf schrijfbaar is.", color = VeyraColors.red, fontSize = 12.sp)
                                null -> Unit
                            }
                        }
                    }

                    SettingsPage.Metadata -> {
                        // Apple's `PosterEnrichmentSettingsView` (Instellingen > Metadata >
                        // Posterverrijking): de bron (Uit / Better Posters) en de badges op de
                        // postervoet en bovenaan. Leeftijdsclassificatie en een aparte
                        // beoordelingsbron bestaan op Windows nog niet.
                        Card("Posterverrijking") {
                            Text(
                                text = "Bron",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PosterEnrichmentMode.entries.forEach { option ->
                                    VeyraChip(
                                        text = option.label,
                                        selected = settings.posterEnrichmentMode == option,
                                        onClick = { onSave(settings.copy(posterEnrichmentMode = option)) },
                                    )
                                }
                            }
                            if (settings.posterEnrichmentMode == PosterEnrichmentMode.BetterPosters) {
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    VeyraChip(
                                        text = "Genre",
                                        selected = settings.posterShowGenre,
                                        onClick = { onSave(settings.copy(posterShowGenre = !settings.posterShowGenre)) },
                                    )
                                    VeyraChip(
                                        text = "Beoordeling",
                                        selected = settings.posterShowRating,
                                        onClick = { onSave(settings.copy(posterShowRating = !settings.posterShowRating)) },
                                    )
                                    VeyraChip(
                                        text = "Leeftijdsclassificatie",
                                        selected = settings.posterShowAgeRating,
                                        onClick = { onSave(settings.copy(posterShowAgeRating = !settings.posterShowAgeRating)) },
                                    )
                                    VeyraChip(
                                        text = "Trendlabels",
                                        selected = settings.posterShowTrending,
                                        onClick = { onSave(settings.copy(posterShowTrending = !settings.posterShowTrending)) },
                                    )
                                    VeyraChip(
                                        text = "Digitaal verschenen",
                                        selected = settings.posterShowDigitalRelease,
                                        onClick = { onSave(settings.copy(posterShowDigitalRelease = !settings.posterShowDigitalRelease)) },
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Beoordelingsbron",
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(6.dp))
                                // Apple's `PosterRatingSource`: één bron voor de posterbadge. IMDb,
                                // Rotten Tomatoes, Metacritic, Popcornmeter en Letterboxd komen uit
                                // MDBList; zonder waarde valt de badge terug op de TMDB-score.
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PosterRatingSource.entries.forEach { source ->
                                        VeyraChip(
                                            text = source.label,
                                            selected = settings.posterRatingSource == source,
                                            onClick = { onSave(settings.copy(posterRatingSource = source)) },
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = if (settings.posterRatingSource == PosterRatingSource.TMDB) {
                                        "De poster toont de TMDB-score."
                                    } else {
                                        "De poster toont de ${settings.posterRatingSource.label}-score uit MDBList; zonder waarde of MDBList-sleutel blijft de TMDB-score staan."
                                    },
                                    style = MaterialTheme.typography.body2,
                                    color = VeyraColors.secondary,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Veyra Mind kent er nu ${PosterEnrichmentStore.knownDigitalCount}",
                                    style = MaterialTheme.typography.body2,
                                    color = VeyraColors.secondary,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Toont een badge op de posters in Films, Series en op Home: Nieuwe films, Nieuwe series en planken.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        // Apple's `ArtworkSettingsSettingsView` (Instellingen > Metadata > Artwork):
                        // "Clearlogo verbergen" toont overal de gewone titeltekst. De
                        // titelweergave- en taalvoorkeurkeuzes bestaan op Windows nog niet.
                        Card("Artwork") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraChip(
                                    text = "Clearlogo verbergen",
                                    selected = settings.hideClearLogo,
                                    onClick = { onSave(settings.copy(hideClearLogo = !settings.hideClearLogo)) },
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Toont de gewone titeltekst",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Clearlogo verbergen toont overal de gewone titeltekst: detail, hero, Home, Veyra Now en collecties.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Titelweergave",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtworkTitleDisplay.entries.forEach { option ->
                                    VeyraChip(
                                        text = option.label,
                                        selected = settings.artworkTitleDisplay == option,
                                        onClick = { onSave(settings.copy(artworkTitleDisplay = option)) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Taalvoorkeur",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtworkLanguage.entries.forEach { option ->
                                    VeyraChip(
                                        text = option.label,
                                        selected = settings.artworkLanguage == option,
                                        onClick = { onSave(settings.copy(artworkLanguage = option)) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Fallbacktaal",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ArtworkLanguage.entries.forEach { option ->
                                    VeyraChip(
                                        text = option.label,
                                        selected = settings.artworkFallbackLanguage == option,
                                        onClick = { onSave(settings.copy(artworkFallbackLanguage = option)) },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Card("Ratings") {
                            Text(
                                text = "Zichtbare beoordelingen",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                RatingSource.entries.forEach { source ->
                                    VeyraChip(
                                        text = source.label,
                                        selected = source.key in settings.shownRatings,
                                        onClick = {
                                            val next = settings.shownRatings.toMutableSet()
                                            if (!next.add(source.key)) next.remove(source.key)
                                            onSave(settings.copy(shownRatings = next))
                                        },
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Cijfers van uitgezette bronnen verdwijnen uit de rij onder de clearlogo en van de titelpagina (Apple: Instellingen > Metadata > Ratings).",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(12.dp))
                            MdbListSettingsSection(controller = mdbList)
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Ratingsymbolen",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = MetadataRatingIconCatalog.explanation,
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            var ratingIconsSource by remember(settings.ratingIconsSource) {
                                mutableStateOf(settings.ratingIconsSource)
                            }
                            VeyraTextField(
                                value = ratingIconsSource,
                                onValueChange = { ratingIconsSource = it },
                                placeholder = "JSON-lijst of https-link",
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = false,
                                minLines = 2,
                                onSubmit = {
                                    onSave(settings.copy(ratingIconsSource = ratingIconsSource.trim()))
                                },
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraButton(
                                    text = "Toepassen",
                                    prominent = false,
                                    onClick = {
                                        onSave(settings.copy(ratingIconsSource = ratingIconsSource.trim()))
                                    },
                                )
                                VeyraButton(
                                    text = "Wissen",
                                    enabled = ratingIconsSource.isNotEmpty(),
                                    prominent = false,
                                    onClick = {
                                        ratingIconsSource = ""
                                        onSave(settings.copy(ratingIconsSource = ""))
                                    },
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Namen: IMDb, TMDB, Rotten Tomatoes, Metacritic, Trakt, Popcornmeter, Letterboxd, MyAnimeList.",
                                color = VeyraColors.faint,
                                fontSize = 11.sp,
                            )
                            val iconStatus = MetadataRatingIconCatalog.status
                            if (iconStatus != null) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = iconStatus,
                                    color = if (MetadataRatingIconCatalog.urls.isNotEmpty()) VeyraColors.ice else VeyraColors.secondary,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }

                    SettingsPage.Playback -> {
                        PlaybackSettingsSection(
                            settings = playbackSettings,
                            onSettingsChange = onPlaybackSettingsChange,
                        )
                    }

                    SettingsPage.Subtitles -> {
                        SubtitlesSettingsSection(
                            settings = playbackSettings,
                            onSettingsChange = onPlaybackSettingsChange,
                        )
                    }

                    SettingsPage.SourceAppearance -> {
                        SourceAppearanceSettingsSection(
                            formatFilters = formatFilters,
                            onFormatFiltersChange = onFormatFiltersChange,
                            sourceOrderStore = sourceOrderStore,
                        )
                    }

                    SettingsPage.Shelves -> {
                        val controller = shelvesController
                        if (controller == null) {
                            Card("Eigen planken") {
                                Text(
                                    "De plankenbibliotheek is niet beschikbaar in deze weergave.",
                                    style = MaterialTheme.typography.body2,
                                    color = VeyraColors.secondary,
                                )
                            }
                        } else {
                            ShelvesSettingsSection(
                                controller = controller,
                                trakt = trakt,
                                mdbList = mdbList,
                                collectionsStore = collectionsStore,
                                client = client,
                                onPersonalChange = onPersonalChange,
                            )
                        }
                    }

                    SettingsPage.Home -> {
                        // Apple's `VeyraHomeLayoutSettingsView` (Instellingen > Home > Indeling):
                        // presets, de rijen in volgorde met Aan/Uit en pijlen, ongedaan maken en
                        // de standaardindeling terugzetten.
                        var layout by remember(homeLayoutStore) { mutableStateOf(homeLayoutStore?.load() ?: HomeLayout.standard) }
                        var layoutUndo by remember { mutableStateOf<HomeLayout?>(null) }
                        fun saveLayout(next: HomeLayout) {
                            if (next == layout) return
                            layoutUndo = layout
                            layout = next
                            homeLayoutStore?.save(next)
                            onPersonalChange()
                        }
                        // Eigen planken (MDBList) hebben net als in Apple's indeling elk hun eigen rij
                        // (`shelf:<id>`), zodat je één plank verplaatst of uitzet zonder de andere te
                        // raken. Een plank die nog geen plek had, krijgt die direct onder "Eigen planken";
                        // een plank die niet meer bestaat verdwijnt uit de volgorde (`adoptRows`/`pruneShelves`).
                        val shelfLists = mdbList.lists
                        val userLeaves = shelvesController?.shelves.orEmpty().flatMap { it.leaves }
                        val shelfKeys = remember(shelfLists, userLeaves) {
                            shelfLists.map { HomeLayout.shelfEntry(it.id) } + userLeaves.map { HomeLayout.shelfEntry(it.id) }
                        }
                        val shelfNames = remember(shelfLists, userLeaves) {
                            shelfLists.associate { HomeLayout.shelfEntry(it.id) to it.name } +
                                userLeaves.associate { HomeLayout.shelfEntry(it.id) to it.title }
                        }
                        LaunchedEffect(shelfKeys, homeLayoutStore) {
                            val migrated = layout.adoptShelves(shelfKeys).pruneShelves(shelfKeys)
                            if (migrated != layout) {
                                layout = migrated
                                homeLayoutStore?.save(migrated)
                            }
                        }
                        // Apple's `VeyraHomeSettingsView`: de eerste keuze op Home is "Kaartgrootte"
                        // (`VeyraNowCardSize`: Klein 100%, Normaal 115%, Groot 135%).
                        Card("Kaartgrootte") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                HomeCardSize.entries.forEach { size ->
                                    VeyraChip(
                                        text = size.label,
                                        selected = settings.homeCardSize == size,
                                        onClick = { onSave(settings.copy(homeCardSize = size)) },
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Grootte van de brede kaarten van Veyra Now op Home.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        // Apple's `VeyraNowSettingsView` > Kaarten: de schakelaars die de rijen
                        // van Home aan- en uitzetten (nieuw uitgebracht, smaak, sport, nieuwe zenders).
                        Card("Veyra Now") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraChip(
                                    text = "Nieuw uitgebracht tonen",
                                    selected = settings.showNowReleases,
                                    onClick = { onSave(settings.copy(showNowReleases = !settings.showNowReleases)) },
                                )
                                Spacer(Modifier.width(8.dp))
                                VeyraChip(
                                    text = "Aanbevelingen op basis van je kijkgeschiedenis",
                                    selected = settings.showNowTaste,
                                    onClick = { onSave(settings.copy(showNowTaste = !settings.showNowTaste)) },
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraChip(
                                    text = "Sport en jouw teams",
                                    selected = settings.showNowSport,
                                    onClick = { onSave(settings.copy(showNowSport = !settings.showNowSport)) },
                                )
                                Spacer(Modifier.width(8.dp))
                                VeyraChip(
                                    text = "Nieuw op je zenders",
                                    selected = settings.showNowNewOnChannels,
                                    onClick = { onSave(settings.copy(showNowNewOnChannels = !settings.showNowNewOnChannels)) },
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraChip(
                                    text = "Volgende uit je rij als kaart tonen",
                                    selected = settings.showNowQueue,
                                    onClick = { onSave(settings.copy(showNowQueue = !settings.showNowQueue)) },
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            // "Meer uit mijn regio" + "Mijn regio" (Apple: `VeyraNowSettingsView.cardsSections`):
                            // nieuwe series en films uit je eigen land tussen de aanbevelingen.
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraChip(
                                    text = "Meer uit mijn regio",
                                    selected = settings.regional,
                                    onClick = { onSave(settings.copy(regional = !settings.regional)) },
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Mijn regio",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(6.dp))
                            val regionSelection = settings.regionCountry
                                ?.trim()
                                ?.uppercase()
                                ?.takeIf { it in NowRegion.choices }
                            Column(
                                modifier = Modifier.fillMaxWidth().heightIn(max = 116.dp).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val regionOptions: List<Pair<String?, String>> =
                                    listOf(regionSelection to NowRegion.automaticTitle()) +
                                        NowRegion.choices.map { code -> code to NowRegion.countryName(code) }
                                regionOptions.chunked(3).forEach { row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        row.forEach { (code, label) ->
                                            VeyraChip(
                                                text = label,
                                                selected = regionSelection == code,
                                                onClick = { onSave(settings.copy(regionCountry = code)) },
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Nieuwe series en films uit je eigen land tussen de aanbevelingen. Alleen een landcode gaat over de lijn; geen locatie of account.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(12.dp))
                            // "Mijn avond stopt rond" (Apple: `VeyraNowSettingsView.behaviourSections` > `bedtimeRow`):
                            // een bovengrens op de kijktijd waarop de aanbevelingen worden geordend.
                            Text(
                                text = "Mijn avond stopt rond",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(6.dp))
                            val bedtimeSelection: Int? = settings.bedtimeMinutes?.let { value ->
                                if (value <= 0) 0 else value.coerceIn(1320, 1500)
                            }
                            val bedtimeOptions: List<Pair<String, Int?>> = listOf(
                                "Automatisch (leer van mijn kijkgedrag)" to null,
                                "Geen grens" to 0,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                bedtimeOptions.forEachIndexed { index, (label, value) ->
                                    if (index > 0) Spacer(Modifier.width(8.dp))
                                    VeyraChip(
                                        text = label,
                                        selected = bedtimeSelection == value,
                                        onClick = { onSave(settings.copy(bedtimeMinutes = value)) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                listOf(1320 to "22:00", 1380 to "23:00", 1440 to "00:00", 1500 to "01:00")
                                    .forEachIndexed { index, (value, label) ->
                                        if (index > 0) Spacer(Modifier.width(8.dp))
                                        VeyraChip(
                                            text = label,
                                            selected = bedtimeSelection == value,
                                            onClick = { onSave(settings.copy(bedtimeMinutes = value)) },
                                        )
                                    }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Hoeveel kijktijd je nog hebt voor de aanbevelingen van Veyra Now: een korte aflevering past nog, een lange film niet meer. Automatisch leert het uit je kijkgedrag; op Windows rekent Veyra dan met de standaardavond tot 23:00.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(12.dp))
                            // "Verkennen" (Apple: `VeyraNowSettingsView.behaviourSections` > `explorationRow`):
                            // scherpt de genres van "Verras me" aan (vertrouwd) of vlakt ze af (verrassend).
                            Text(
                                text = "Verkennen",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                NowExploration.options.forEachIndexed { index, (level, label) ->
                                    if (index > 0) Spacer(Modifier.width(8.dp))
                                    VeyraChip(
                                        text = label,
                                        selected = NowExploration.level(settings.exploration) == level,
                                        onClick = { onSave(settings.copy(exploration = level)) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Hoeveel nieuws Verras me tussendoor probeert: vertrouwd scherpt je voorkeuren aan, verrassend vlakt ze af.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            // Apple's `VeyraNowSettingsView.behaviourSections`: "Exacte uitzendtijden via TVmaze".
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraChip(
                                    text = "Exacte uitzendtijden via TVmaze",
                                    selected = settings.exactAirTimes,
                                    onClick = { onSave(settings.copy(exactAirTimes = !settings.exactAirTimes)) },
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Waar Trakt voor een aflevering alleen een dag geeft (middernacht UTC), vraagt Veyra het echte uur aan TVmaze. Alleen een IMDb-id en seizoen/aflevering gaan mee.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraChip(
                                    text = "Melding in de app bij belangrijke momenten",
                                    selected = settings.nowBannerAlerts,
                                    onClick = { onSave(settings.copy(nowBannerAlerts = !settings.nowBannerAlerts)) },
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraChip(
                                    text = "Melden bij de aftrap van een wedstrijd van jouw team",
                                    selected = settings.matchStartAlerts,
                                    onClick = { onSave(settings.copy(matchStartAlerts = !settings.matchStartAlerts)) },
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraChip(
                                    text = "Melden bij de uitslag van een wedstrijd van jouw team",
                                    selected = settings.matchEndAlerts,
                                    onClick = { onSave(settings.copy(matchEndAlerts = !settings.matchEndAlerts)) },
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Mijn rij",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (queueEntries.isEmpty()) "Je rij is leeg." else "${queueEntries.size} titel(s) in je rij.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            if (queueEntries.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                VeyraButton(
                                    text = "Rij leegmaken",
                                    prominent = false,
                                    onClick = {
                                        nowQueue?.clear()
                                        queueRevision += 1
                                        onPersonalChange()
                                    },
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Kijkgeheugen",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(6.dp))
                            VeyraChip(
                                text = "Kijkgeheugen gebruiken",
                                selected = settings.useWatchMemory,
                                onClick = { onSave(settings.copy(useWatchMemory = !settings.useWatchMemory)) },
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = if (memoryEntries.isEmpty()) {
                                    "Nog niets onthouden."
                                } else {
                                    "${memoryEntries.size} titel(s) onthouden, waarvan ${memoryEntries.count { it.pinned }} die je volgt."
                                },
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            if (memoryEntries.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                VeyraButton(
                                    text = "Kijkgeheugen wissen",
                                    prominent = false,
                                    onClick = {
                                        watchMemory?.clear()
                                        iptvStore.clearSeenBroadcasts()
                                        memoryRevision += 1
                                        onPersonalChange()
                                    },
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Welke soorten rijen Veyra Now op Home toont. Wissen verwijdert wat Veyra onthoudt van titels die je volgt; je kijkgeschiedenis blijft bestaan.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            IptvSeriesCategorySettings(
                                store = iptvStore,
                                chosen = settings.chosenIptvSeriesCategories,
                                onChosenChange = { onSave(settings.copy(chosenIptvSeriesCategories = it)) },
                            )
                            // Apple's `VeyraNowSettingsView.menuSections`: "Weggetikte items terugzetten",
                            // alleen zichtbaar als er iets weggetikt of uitgesteld is.
                            val hiddenNowCount = NowDismissals.activeCount(
                                settings.nowDismissedIds,
                                settings.nowSnoozedUntil,
                                System.currentTimeMillis(),
                            )
                            if (hiddenNowCount > 0) {
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = "Weggetikt",
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(6.dp))
                                VeyraButton(
                                    text = "Weggetikte items terugzetten",
                                    prominent = false,
                                    onClick = {
                                        onSave(settings.copy(nowDismissedIds = emptyList(), nowSnoozedUntil = emptyMap()))
                                    },
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "$hiddenNowCount item(s) weggetikt met \"Niet interessant\" of \"Vandaag niet tonen\". Wissen zet ze terug in de aanbevelingen op dit apparaat.",
                                    style = MaterialTheme.typography.body2,
                                    color = VeyraColors.secondary,
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        // Apple's "Wat Veyra onthoudt" > "Leer Veyra kennen": zelf gekozen genres
                        // (`VeyraTasteChoices`, maximaal vijf). Zonder kijkgeschiedenis trekt die keuze
                        // het smaakprofiel van Veyra Now op gang; later telt hij licht mee.
                        Card("Leer Veyra kennen") {
                            var tasteLimit by remember { mutableStateOf(false) }
                            var showPairwise by remember { mutableStateOf(false) }
                            var pairwiseRevision by remember { mutableIntStateOf(0) }
                            val pairwiseGenres = remember(pairwiseRevision, personalVersion, pairwiseStore) {
                                pairwiseStore?.preferredGenres().orEmpty()
                            }
                            val pairwiseCount = remember(pairwiseRevision, personalVersion, pairwiseStore) {
                                pairwiseStore?.count() ?: 0
                            }
                            Text(
                                text = "Kies maximaal ${TasteChoices.maxChoices} genres die je graag kijkt, of leer Veyra kennen met zes keuzes. Veyra Now gebruikt ze in je smaakprofiel, ook voordat je iets hebt bekeken.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            if (pairwiseStore != null) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    VeyraButton(
                                        text = "Leer Veyra kennen met zes keuzes",
                                        prominent = false,
                                        onClick = { showPairwise = true },
                                    )
                                    if (pairwiseCount > 0 || pairwiseGenres.isNotEmpty()) {
                                        VeyraButton(
                                            text = "Keuzes wissen",
                                            prominent = false,
                                            onClick = {
                                                pairwiseStore.reset()
                                                pairwiseRevision += 1
                                                onPersonalChange()
                                            },
                                        )
                                    }
                                }
                                if (pairwiseGenres.isNotEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "Uit je keuzes: " + pairwiseGenres.joinToString(", ") { TasteChoices.label(it) },
                                        style = MaterialTheme.typography.body2,
                                        color = VeyraColors.secondary,
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            TasteChoices.available.chunked(4).forEachIndexed { rowIndex, row ->
                                if (rowIndex > 0) Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    row.forEach { (slug, label) ->
                                        VeyraChip(
                                            text = label,
                                            selected = slug in settings.tasteGenres,
                                            onClick = {
                                                val next = TasteChoices.toggling(slug, settings.tasteGenres)
                                                if (next == null) {
                                                    tasteLimit = true
                                                } else {
                                                    tasteLimit = false
                                                    onSave(settings.copy(tasteGenres = next))
                                                }
                                            },
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                }
                            }
                            if (tasteLimit) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Je kunt maximaal ${TasteChoices.maxChoices} genres kiezen. Zet er eerst een uit.",
                                    color = VeyraColors.amber,
                                    fontSize = 12.sp,
                                )
                            } else if (settings.tasteGenres.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Gekozen: " + settings.tasteGenres.joinToString(", ") { TasteChoices.label(it) },
                                        style = MaterialTheme.typography.body2,
                                        color = VeyraColors.secondary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    VeyraButton(
                                        text = "Wissen",
                                        prominent = false,
                                        onClick = {
                                            tasteLimit = false
                                            onSave(settings.copy(tasteGenres = emptyList()))
                                        },
                                    )
                                }
                            }
                            if (showPairwise && pairwiseStore != null) {
                                PairwisePanel(
                                    client = client,
                                    store = pairwiseStore,
                                    onRecorded = {
                                        pairwiseRevision += 1
                                        onPersonalChange()
                                    },
                                    onClose = { showPairwise = false },
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Card("Indeling") {
                            Text(
                                text = "Start met",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                HomePresets.all.forEach { preset ->
                                    VeyraChip(
                                        text = preset.title,
                                        selected = layout.preset == preset.id,
                                        onClick = { saveLayout(preset.layout) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            HomePresets.all.firstOrNull { it.id == layout.preset }?.let { preset ->
                                Text(
                                    text = preset.detail,
                                    style = MaterialTheme.typography.body2,
                                    color = VeyraColors.secondary,
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Blokken op Home (in volgorde)",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(6.dp))
                            val entries = layout.orderedKeys.filter { key ->
                                HomeRow.entries.any { it.key == key } ||
                                    (HomeLayout.isShelfEntry(key) && key in shelfNames)
                            }
                            entries.forEachIndexed { index, key ->
                                val row = HomeRow.entries.firstOrNull { it.key == key }
                                val title = row?.title ?: shelfNames[key] ?: return@forEachIndexed
                                val detail = row?.detail ?: "MDBList-plank"
                                val visible = if (row != null) layout.isVisible(row) else layout.isShelfVisible(key)
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = title,
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = detail,
                                            style = MaterialTheme.typography.body2,
                                            color = VeyraColors.secondary,
                                        )
                                    }
                                    VeyraChip(
                                        text = if (visible) "Aan" else "Uit",
                                        selected = visible,
                                        onClick = {
                                            saveLayout(
                                                if (row != null) layout.setVisible(row, !visible)
                                                else layout.setShelfVisible(key, !visible),
                                            )
                                        },
                                    )
                                    VeyraButton(
                                        text = "↑",
                                        enabled = index > 0,
                                        prominent = false,
                                        onClick = { saveLayout(layout.moveEntry(key, -1, shelfKeys)) },
                                    )
                                    VeyraButton(
                                        text = "↓",
                                        enabled = index < entries.lastIndex,
                                        prominent = false,
                                        onClick = { saveLayout(layout.moveEntry(key, 1, shelfKeys)) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Kies een startpunt of verplaats de rijen met de pijlen. Een preset verzet alleen de volgorde: alle blokken blijven aan. Een rij die je uitzet blijft bestaan en komt terug zodra je hem weer aanzet.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            // Apple's aparte sectie "Live TV" in `VeyraHomeLayoutSettingsView`.
                            Text(
                                text = "Live-tv",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(6.dp))
                            VeyraChip(
                                text = "Enkel favoriete zenders tonen",
                                selected = settings.liveFavoritesOnly,
                                onClick = { onSave(settings.copy(liveFavoritesOnly = !settings.liveFavoritesOnly)) },
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Geldt voor de TV-gids op Home en Veyra Now. Zonder favoriete zenders blijft dit blok leeg.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraButton(
                                    text = "Laatste wijziging ongedaan maken",
                                    enabled = layoutUndo != null,
                                    prominent = false,
                                    onClick = {
                                        val previous = layoutUndo ?: return@VeyraButton
                                        layoutUndo = null
                                        layout = previous
                                        homeLayoutStore?.save(previous)
                                        onPersonalChange()
                                    },
                                )
                                VeyraButton(
                                    text = "Standaardindeling herstellen",
                                    prominent = false,
                                    onClick = { saveLayout(HomeLayout.standard) },
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        // Apple's "Hero tonen op Home" (`VeyraHomeHeroMetrics.showHeroKey`,
                        // Instellingen > Home > Hero): de grote carrousel bovenaan Home, met stijl en
                        // de eerste/tweede bron (TMDB-lijsten voor films of series).
                        Card("Hero") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraChip(
                                    text = "Hero tonen op Home",
                                    selected = settings.showHeroOnHome,
                                    onClick = { onSave(settings.copy(showHeroOnHome = !settings.showHeroOnHome)) },
                                )
                                Spacer(Modifier.width(8.dp))
                                VeyraChip(
                                    text = "Op je smaak",
                                    selected = settings.heroUsesTaste,
                                    onClick = { onSave(settings.copy(heroUsesTaste = !settings.heroUsesTaste)) },
                                )
                                Spacer(Modifier.width(8.dp))
                                VeyraChip(
                                    text = "Alleen onbekeken",
                                    selected = settings.heroUnwatchedOnly,
                                    onClick = { onSave(settings.copy(heroUnwatchedOnly = !settings.heroUnwatchedOnly)) },
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                com.veyra.windows.data.HeroStyle.entries.forEach { option ->
                                    VeyraChip(
                                        text = option.label,
                                        selected = settings.heroStyle == option,
                                        onClick = { onSave(settings.copy(heroStyle = option)) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            // Apple's Hero > Bronnen: eerste bron staat altijd in de hero, de tweede
                            // wordt er om en om tussen gemengd (of "Uit").
                            val heroChoices = MediaKind.entries.flatMap { kind ->
                                HeroList.available(kind).map { list -> HeroSource(kind, list) }
                            }
                            Text(
                                text = "Eerste bron: ${HeroSource.parse(settings.heroPrimarySource)?.title ?: HeroSourceDefaults.primary.title}",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(4.dp))
                            androidx.compose.foundation.layout.FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                heroChoices.forEach { source ->
                                    VeyraChip(
                                        text = (if (source.kind == MediaKind.Movie) "Films · " else "Series · ") + source.list.label(source.kind),
                                        selected = HeroSource.parse(settings.heroPrimarySource) == source,
                                        onClick = { onSave(settings.copy(heroPrimarySource = source.storageKey)) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Tweede bron: ${HeroSource.parse(settings.heroSecondarySource)?.title ?: "Uit"}",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(4.dp))
                            androidx.compose.foundation.layout.FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                VeyraChip(
                                    text = "Uit",
                                    selected = HeroSource.parse(settings.heroSecondarySource) == null,
                                    onClick = { onSave(settings.copy(heroSecondarySource = "")) },
                                )
                                heroChoices.forEach { source ->
                                    VeyraChip(
                                        text = (if (source.kind == MediaKind.Movie) "Films · " else "Series · ") + source.list.label(source.kind),
                                        selected = HeroSource.parse(settings.heroSecondarySource) == source,
                                        onClick = { onSave(settings.copy(heroSecondarySource = source.storageKey)) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "De hero is het grote beeld bovenaan Home. Staat hij uit, dan begint Home meteen bij de rijen. Op je smaak mengt elke derde titel uit je eigen smaak; alleen onbekeken verbergt titels die je al bekeek.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        // Apple's `VeyraAppearanceSettingsView` (Instellingen > Home > Menu & effecten):
                        // de twee achtergrondschakelaars. De kaart- en menueffecten ervan zijn op
                        // Windows niet van toepassing of staan al vast aan.
                        Card("Menu & effecten") {
                            Text(
                                text = "Achtergrond",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraChip(
                                    text = "Achtergrondgloed",
                                    selected = settings.backgroundGlow,
                                    onClick = { onSave(settings.copy(backgroundGlow = !settings.backgroundGlow)) },
                                )
                                VeyraChip(
                                    text = "Avondlicht (gloed volgt het uur)",
                                    selected = settings.eveningLight,
                                    onClick = { onSave(settings.copy(eveningLight = !settings.eveningLight)) },
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Achtergrondgloed uit geeft een egaal donkere achtergrond. Avondlicht uit houdt de gloed altijd op de avondtint.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        // Apple's `VeyraHomeContinueWatchingSettingsView` (Instellingen > Home > Verder
                        // kijken & Binnenkort): schakelaars, het aantal tegels en de verborgen titels met
                        // "Weer tonen". Op Windows staat het direct als kaart op de Home-pagina.
                        var hiddenTick by remember { mutableIntStateOf(0) }
                        val homeContinueEnabled = settings.showContinueWatching
                        val homeLimit = settings.continueWatchingLimit.coerceIn(1, 100)
                        Card("Verder kijken & Binnenkort") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraChip(
                                    text = "Verder kijken tonen",
                                    selected = homeContinueEnabled,
                                    onClick = {
                                        onSave(settings.copy(showContinueWatching = !homeContinueEnabled))
                                    },
                                )
                                VeyraChip(
                                    text = "Binnenkort tonen",
                                    selected = settings.showUpcoming,
                                    onClick = {
                                        onSave(settings.copy(showUpcoming = !settings.showUpcoming))
                                    },
                                )
                                VeyraChip(
                                    text = "Veyra Pulse-badges tonen",
                                    selected = settings.showPulseBadges,
                                    onClick = {
                                        onSave(settings.copy(showPulseBadges = !settings.showPulseBadges))
                                    },
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Aantal tegels: $homeLimit",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                VeyraButton(
                                    text = "−",
                                    enabled = homeContinueEnabled && homeLimit > 1,
                                    prominent = false,
                                    onClick = { onSave(settings.copy(continueWatchingLimit = homeLimit - 1)) },
                                )
                                VeyraButton(
                                    text = "+",
                                    enabled = homeContinueEnabled && homeLimit < 100,
                                    prominent = false,
                                    onClick = { onSave(settings.copy(continueWatchingLimit = homeLimit + 1)) },
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Verder kijken toont titels die je begonnen bent; Aantal tegels begrenst hoeveel er verschijnen (meest recente behouden). Binnenkort toont de volgende aflevering — en de uitzenddatum — voor series waar je bij bent. Veyra Pulse-badges tonen zet de metagegevens op de kaarten en de speelduur op de detailpagina als icoon en tekst in een glazen pil; uit is een kale cyaan tekst.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            val hidden = remember(hiddenTick, personalVersion, hiddenTitles) {
                                hiddenTitles?.hiddenTitles().orEmpty()
                            }
                            if (hidden.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = "Verborgen titels",
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(6.dp))
                                hidden.forEach { entry ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Text(
                                            text = entry.title,
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        VeyraButton(
                                            text = "Weer tonen",
                                            prominent = false,
                                            onClick = {
                                                hiddenTitles?.unhide(entry.key)
                                                hiddenTick++
                                                onPersonalChange()
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Card("Streamingdiensten") {
                            StreamingSettingsSection(
                                store = streamingStore,
                                client = client,
                                onChanged = onPersonalChange,
                                logosWhite = settings.streamingLogosWhite,
                                onLogosWhiteChange = { onSave(settings.copy(streamingLogosWhite = it)) },
                            )
                        }
                    }

                    SettingsPage.MediaServers -> {
                        ServerSettingsSection(
                            accounts = accounts,
                            serverStorePath = serverStorePath,
                            onAccountsChange = onAccountsChange,
                        )
                    }

                    SettingsPage.Iptv -> {
                        IptvSettingsSection(store = iptvStore, repository = iptvRepository)
                    }

                    SettingsPage.LiveTvSettings -> {
                        LiveTvSettingsSection(store = iptvStore, repository = iptvRepository)
                    }

                    SettingsPage.Privacy -> {
                        PrivacySettingsSection(
                            gate = privacyGate,
                            accounts = accounts,
                            iptvProviders = iptvStore.state.providers,
                            iptvRepository = iptvRepository,
                            collectionsStore = collectionsStore,
                            personalVersion = personalVersion,
                        )
                    }

                    SettingsPage.Kronix -> {
                        Card("Kronix-koppeling") {
                            KronixSettingsSection(controller = kronix, measurementSharing = settings.measurementSharing)
                        }
                    }

                    SettingsPage.Account -> {
                        Card("TMDB") {
                            Text(
                                text = if (TmdbBuildConfig.TOKEN.isNotBlank()) {
                                    "Veyra haalt posters, achtergronden, titels en omschrijvingen uit TMDB. De leessleutel zit al ingebakken in de app, net als op Apple. Vul hier alleen een eigen sleutel in om die te overschrijven; hij gaat dan naar de Windows Credential Manager en komt niet in settings.json."
                                } else {
                                    "Veyra haalt posters, achtergronden, titels en omschrijvingen uit TMDB. Een API Read Access Token (v4) maak je aan in een gratis TMDB-account. De sleutel staat op Windows in de Windows Credential Manager en komt niet in settings.json."
                                },
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(14.dp))
                            VeyraTextField(
                                value = token,
                                onValueChange = { token = it; saved = null },
                                placeholder = "TMDB API Read Access Token (v4)",
                                modifier = Modifier.fillMaxWidth(),
                                isSecret = true,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (TmdbBuildConfig.TOKEN.isNotBlank()) {
                                    "Leeg laten gebruikt de ingebakken sleutel."
                                } else {
                                    "Leeg laten betekent: geen catalogus."
                                },
                                color = VeyraColors.faint,
                                fontSize = 12.sp,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                VeyraButton(text = "Bewaren", onClick = saveSettings)
                                when (saved) {
                                    true -> Text("Bewaard in $settingsPath", color = VeyraColors.green, fontSize = 12.sp)
                                    false -> Text("Bewaren lukte niet. Controleer of de schijf schrijfbaar is.", color = VeyraColors.red, fontSize = 12.sp)
                                    null -> Unit
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Card("Trakt-koppeling") {
                            TraktSettingsSection(
                                controller = trakt,
                                historyStore = historyStore,
                                onSyncDone = onPersonalChange,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Card("Simkl-koppeling") {
                            SimklSettingsSection(controller = simkl)
                        }
                    }

                    SettingsPage.Podcasts -> {
                        Card("Podcasts") {
                            PodcastSettingsSection(store = podcastStore)
                        }
                    }

                    SettingsPage.Lighting -> {
                        Card("Verlichting") {
                            LightingSettingsSection()
                        }
                    }

                    SettingsPage.Data -> {
                        Card("Cache") {
                            Text(
                                text = "Wist de beelden in het geheugen, de zenderlijst en de gids, en de onthouden sport- en metadatacaches. Ze worden opnieuw geladen zodra ze weer nodig zijn.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(12.dp))
                            VeyraButton(
                                text = "Cache legen",
                                onClick = {
                                    ImageStore.clearMemory()
                                    iptvRepository.clear()
                                    client.clearCaches()
                                    espnClient?.clearCaches()
                                    cacheMessage = "Cache gewist. Afbeeldingen, zenderlijst en gids worden opnieuw geladen."
                                },
                            )
                            cacheMessage?.let { text ->
                                Spacer(Modifier.height(8.dp))
                                Text(text, color = VeyraColors.green, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        // Apple's DataSettingsView: "Wis kijkgeschiedenis op dit apparaat" (met
                        // bevestiging), na de cache. Verder kijken en de geschiedenis op Home
                        // verversen meteen via onPersonalChange.
                        Card("Kijkgeschiedenis") {
                            val count = historyRevision.let { historyStore.count() }
                            Text(
                                text = "Op dit apparaat staan $count kijkbeurten. Wissen haalt ze hier weg; wat al naar Trakt of Kronix ging blijft daar staan.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                VeyraButton(
                                    text = "Exporteer kijkgeschiedenis",
                                    prominent = false,
                                    onClick = {
                                        val file = FileDialogs.chooseSaveFile(
                                            title = "Exporteer kijkgeschiedenis",
                                            defaultName = "Veyra-kijkgeschiedenis.jsonl",
                                            extension = "jsonl",
                                            startDir = AppPaths.dataDir(),
                                        ) ?: return@VeyraButton
                                        runCatching {
                                            file.parent?.let { java.nio.file.Files.createDirectories(it) }
                                            java.nio.file.Files.writeString(file, historyStore.exportJsonLines())
                                        }.fold(
                                            onSuccess = { historyMessage = "Bewaard als ${file.fileName}" },
                                            onFailure = { historyMessage = "Bewaren lukte niet. Controleer of de schijf schrijfbaar is." },
                                        )
                                    },
                                )
                                VeyraButton(
                                    text = "Importeer kijkgeschiedenis…",
                                    prominent = false,
                                    onClick = {
                                        val chosen = FileDialogs.chooseOpenFile(
                                            title = "Kies een kijkgeschiedenisbestand (.jsonl)",
                                            extension = "jsonl",
                                            startDir = AppPaths.dataDir(),
                                        ) ?: return@VeyraButton
                                        val text = runCatching { java.nio.file.Files.readString(chosen) }.getOrNull()
                                        if (text.isNullOrEmpty()) {
                                            historyMessage = "Dit bestand kon niet worden gelezen."
                                        } else {
                                            val added = historyStore.importJsonLines(text)
                                            historyMessage = if (added > 0) {
                                                "$added kijkbeurten geïmporteerd."
                                            } else {
                                                "Niets nieuws gevonden in dit bestand."
                                            }
                                            historyRevision += 1
                                            if (added > 0) onPersonalChange()
                                        }
                                    },
                                )
                                VeyraButton(
                                    text = "Wis kijkgeschiedenis op dit apparaat",
                                    prominent = false,
                                    onClick = { confirmClearHistory = true },
                                )
                            }
                            historyMessage?.let { message ->
                                Spacer(Modifier.height(8.dp))
                                Text(message, color = VeyraColors.green, fontSize = 12.sp)
                            }
                            if (confirmClearHistory) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Alle kijkbeurten op dit apparaat wissen? Dit kan niet ongedaan worden gemaakt.",
                                    color = VeyraColors.secondary,
                                    fontSize = 12.sp,
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    VeyraButton(
                                        text = "Ja, wissen",
                                        onClick = {
                                            historyStore.clear()
                                            // Apple wist hier ook de bekeken-status en de hervatpunten
                                            // (`VeyraWatchStateStore.reset()`); Windows bewaart die in
                                            // `progress.json`.
                                            progressStore?.clear()
                                            confirmClearHistory = false
                                            historyRevision += 1
                                            onPersonalChange()
                                        },
                                    )
                                    VeyraButton(
                                        text = "Annuleren",
                                        prominent = false,
                                        onClick = { confirmClearHistory = false },
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            VeyraButton(
                                text = "Wis geïmporteerde Trakt-gegevens",
                                prominent = false,
                                onClick = { confirmClearTrakt = true },
                            )
                            if (confirmClearTrakt) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Wat uit Trakt is binnengehaald wissen? Wat op dit apparaat is gekeken blijft staan.",
                                    color = VeyraColors.secondary,
                                    fontSize = 12.sp,
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    VeyraButton(
                                        text = "Ja, wissen",
                                        onClick = {
                                            historyStore.removeTraktImported()
                                            confirmClearTrakt = false
                                            historyRevision += 1
                                            onPersonalChange()
                                        },
                                    )
                                    VeyraButton(
                                        text = "Annuleren",
                                        prominent = false,
                                        onClick = { confirmClearTrakt = false },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        // Apple's `DataSettingsView` > "Technische metingen": een opt-in die per
                        // afspeelbeurt alleen getallen vastlegt, en een venster "Metingen bekijken".
                        Card("Technische metingen") {
                            Text(
                                text = "Legt per afspeelbeurt getallen vast: tijd tot het eerste beeld, hoeveel seconden je keek, hoe vaak er gebufferd werd en hoe de beurt eindigde. Alleen getallen en vaste woorden, nooit een titel of bronnaam; deze lijst blijft op deze pc.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                VeyraChip(
                                    text = "Technische afspeelmetingen bijhouden",
                                    selected = settings.technicalMeasurements,
                                    onClick = {
                                        val next = !settings.technicalMeasurements
                                        onSave(settings.copy(technicalMeasurements = next))
                                        if (!next) {
                                            measurementStore?.clear()
                                            measurementRevision += 1
                                        }
                                    },
                                )
                                VeyraButton(
                                    text = if (showMeasurements) "Metingen verbergen" else "Metingen bekijken",
                                    prominent = false,
                                    onClick = { showMeasurements = !showMeasurements; measurementRevision += 1 },
                                )
                                VeyraButton(
                                    text = "Wis bewaarde metingen",
                                    prominent = false,
                                    enabled = measurements.isNotEmpty(),
                                    onClick = {
                                        measurementStore?.clear()
                                        measurementRevision += 1
                                    },
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = measurementStore?.summary(measurements) ?: "Nog geen metingen.",
                                color = VeyraColors.faint,
                                fontSize = 12.sp,
                            )
                            if (showMeasurements) {
                                Spacer(Modifier.height(8.dp))
                                if (measurements.isEmpty()) {
                                    Text(
                                        text = "Nog geen bewaarde metingen. Zet de schakelaar aan en kijk iets; na het sluiten van de speler verschijnt hier één regel.",
                                        style = MaterialTheme.typography.body2,
                                        color = VeyraColors.secondary,
                                    )
                                } else {
                                    measurements.sortedByDescending { it.startedAt }.forEach { entry ->
                                        val time = java.time.format.DateTimeFormatter.ofPattern("d MMM HH:mm", java.util.Locale.forLanguageTag("nl-NL"))
                                            .format(java.time.Instant.ofEpochMilli(entry.startedAt).atZone(java.time.ZoneId.systemDefault()))
                                        val frame = entry.firstFrameMs?.let { String.format(java.util.Locale.forLanguageTag("nl-NL"), "%.1f s tot beeld", it / 1000.0) } ?: "geen beeld"
                                        val buffer = if (entry.rebufferCount > 0) " · ${entry.rebufferCount}x bufferen (${entry.rebufferMs / 1000.0} s)" else ""
                                        Text(
                                            text = "$time · ${entry.kindLabel} · $frame · ${String.format(java.util.Locale.forLanguageTag("nl-NL"), "%.0f s gekeken", entry.watchedSeconds)}$buffer · ${entry.endLabel}",
                                            style = MaterialTheme.typography.body2,
                                            color = VeyraColors.secondary,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Card("Metingen delen met Veyra") {
                            Text(
                                text = "Stuurt elke minuut hoe de app zelf loopt: starttijd, haperingen, weggevallen beelden en geheugen. Daarmee is te zien wat er beter moet. Nooit een titel, bron of adres. Met Kronix gekoppeld gaan ook mee hoe snel zoeken, afspelen en zenders openen gaan, wat voor soort bron het was en wat er misging, of sportmeldingen op tijd kwamen en, tenzij je dat uitzet, de regels uit het foutenlogboek; zonder Kronix alleen de cijfers, zonder account. Je kunt dit altijd weer uitzetten; wat nog wachtte wordt dan gewist.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                VeyraChip(
                                    text = "Metingen delen",
                                    selected = settings.measurementSharing,
                                    onClick = { onSave(settings.copy(measurementSharing = !settings.measurementSharing)) },
                                )
                                if (settings.measurementSharing) {
                                    VeyraChip(
                                        text = "Logregels meesturen",
                                        selected = settings.measurementLogLines,
                                        onClick = { onSave(settings.copy(measurementLogLines = !settings.measurementLogLines)) },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        // Crashrapporten (Apple: `VeyraCrashCapture`, W872): wat de app bewaarde toen
                        // hij onverwacht stopte, te lezen, te kopiëren en te wissen.
                        Card("Crashrapporten") {
                            CrashReportsContent(optedIn = settings.technicalMeasurements)
                        }
                        Spacer(Modifier.height(14.dp))
                        WhatVeyraRemembersSection(
                            favorites = favoritesStore,
                            watchlist = watchlistStore,
                            ratings = ratingsStore,
                            collections = collectionsStore,
                            history = historyStore,
                            reminders = remindersStore,
                            watchMemory = watchMemory,
                            iptvStore = iptvStore,
                            nowQueue = nowQueue,
                            pairwise = pairwiseStore,
                            exposure = exposureStore,
                            railLedger = railLedger,
                            coWatch = coWatchStore,
                            profiles = profilesStore,
                            trackMemory = trackMemory,
                            chosenGenres = settings.tasteGenres,
                            onChosenGenresChange = { onSave(settings.copy(tasteGenres = it)) },
                            personalVersion = personalVersion,
                            onPersonalChange = onPersonalChange,
                        )
                        Spacer(Modifier.height(14.dp))
                        Card("Persoonlijk") {
                            Text(
                                text = "Favorieten, kijklijst, cijfers, collecties, geschiedenis en herinneringen staan alleen op deze pc. Een back-up bewaar je bij Backup.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Op dit apparaat: $personalSummary",
                                color = VeyraColors.faint,
                                fontSize = 12.sp,
                            )
                        }
                    }

                    SettingsPage.Backup -> {
                        Card("Back-up") {
                            Text(
                                text = "Favorieten, kijklijst, cijfers, collecties, geschiedenis en herinneringen staan alleen op deze pc. Een back-up bewaart ze in één leesbaar JSON-bestand; je kiest zelf waar het komt te staan. Instellingen, mediaservers, wachtwoorden en tokens zitten er bewust niet in.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                VeyraButton(
                                    text = "Maak back-up",
                                    onClick = {
                                        val chosen = FileDialogs.chooseSaveFile(
                                            title = "Back-up bewaren",
                                            defaultName = backupManager.suggestedBackupName(),
                                            extension = "json",
                                            startDir = backupManager.backupDir,
                                        )
                                        if (chosen != null) {
                                            backupManager.createBackupAt(chosen).fold(
                                                onSuccess = {
                                                    backupMessage = "Bewaard als ${it.fileName}" to true
                                                    backupTick += 1
                                                },
                                                onFailure = {
                                                    backupMessage = (it.message ?: "Bewaren lukte niet.") to false
                                                },
                                            )
                                        }
                                        confirmRestore = false
                                    },
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Back-upmap: ${backupManager.backupDir}",
                                color = VeyraColors.faint,
                                fontSize = 12.sp,
                            )
                            Spacer(Modifier.height(14.dp))
                            if (backups.isEmpty()) {
                                Text(
                                    text = "Er is nog geen back-up gemaakt.",
                                    color = VeyraColors.faint,
                                    fontSize = 12.sp,
                                )
                            } else {
                                Text("Laatste back-ups", color = VeyraColors.secondary, fontSize = 12.sp)
                                Spacer(Modifier.height(6.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    backups.take(4).forEach { path ->
                                        VeyraChip(
                                            text = path.fileName.toString(),
                                            selected = restorePath == path.toString(),
                                            onClick = {
                                                restorePath = path.toString()
                                                confirmRestore = false
                                                backupMessage = null
                                            },
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            // Kiezen in het venster van Windows (Apple: `fileImporter`), geen padveld.
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VeyraButton(
                                    text = "Kies een back-up…",
                                    prominent = false,
                                    onClick = {
                                        val chosen = FileDialogs.chooseOpenFile(
                                            title = "Kies een back-upbestand (.json)",
                                            extension = "json",
                                            startDir = backupManager.backupDir,
                                        )
                                        if (chosen != null) {
                                            restorePath = chosen.toString()
                                            confirmRestore = false
                                            backupMessage = null
                                            // Ook een gekozen back-up buiten de vaste map blijft in
                                            // "Laatste back-ups" staan (Apple: recente back-ups).
                                            backupManager.rememberBackup(chosen)
                                            backupTick += 1
                                        }
                                    },
                                )
                                if (restorePath.isNotBlank()) {
                                    Text(
                                        text = "Gekozen: " + Path.of(restorePath).fileName,
                                        color = VeyraColors.secondary,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            if (!confirmRestore) {
                                VeyraButton(
                                    text = "Herstel uit back-up",
                                    enabled = restorePath.isNotBlank(),
                                    onClick = { confirmRestore = true },
                                )
                            } else {
                                Text(
                                    text = "Dit vervangt je huidige favorieten, kijklijst, cijfers, collecties, geschiedenis en herinneringen op deze pc.",
                                    color = VeyraColors.amber,
                                    fontSize = 12.sp,
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    VeyraButton(
                                        text = "Ja, herstel",
                                        onClick = {
                                            val result = runCatching {
                                                backupManager.restoreFromFile(Path.of(restorePath.trim())).getOrThrow()
                                            }
                                            result.fold(
                                                onSuccess = { restored ->
                                                    backupMessage = "Hersteld: ${restored.text}" to true
                                                    confirmRestore = false
                                                    backupTick += 1
                                                    onPersonalChange()
                                                },
                                                onFailure = { error ->
                                                    backupMessage = (error.message ?: "Herstellen lukte niet.") to false
                                                },
                                            )
                                        },
                                    )
                                    VeyraButton(
                                        text = "Annuleren",
                                        onClick = {
                                            confirmRestore = false
                                            backupMessage = null
                                        },
                                    )
                                }
                            }
                            backupMessage?.let { (text, ok) ->
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = text,
                                    color = if (ok) VeyraColors.green else VeyraColors.red,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }

                    SettingsPage.Shortcuts -> {
                        Card("Sneltoetsen") {
                            Text(
                                text = "Sneltoetsen werken overal in Veyra, behalve in het spelerpaneel waar de speler zijn eigen toetsen heeft.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(12.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                VeyraShortcut.entries.forEach { shortcut ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Text(
                                            text = shortcut.keys,
                                            color = VeyraColors.cyan,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.widthIn(min = 140.dp),
                                        )
                                        Text(shortcut.label, color = Color.White, fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    }

                    SettingsPage.About -> {
                        Card("Over Veyra") {
                            Text(
                                text = "Veyra voor Windows ${AppInfo.VERSION} (reeks ${AppInfo.SERIES}). Na de eerdere reeksen (catalogus, mediaservers, speler, persoonlijke lijsten en back-up, Live tv, Sport, Privé, verpakking en uitgifte, Trakt, Vraag Veyra en Verras me, Simkl en MDBList, podcasts, muziekvideo's, Philips Hue, Kronix, sociaal, uitstraling en geschiedenis) bracht reeks 20 de app gelijk aan Apple's Mac-app op de titelpagina, de spelerbalk, de bronkeuze en Home als Now-pagina: streamingdiensten, Verder kijken, Binnenkort, Aanbevolen voor jou, Meer zoals, Nieuw op je zenders, Nieuw afgelopen 2 weken en Collecties, met poster-tint uit het beeld. Reeks 21 maakt het instellingenmenu gelijk aan Apple's SettingsView.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Instellingenbestand: $settingsPath (zonder TMDB-sleutel). Sleutels staan in de Windows Credential Manager.",
                                color = VeyraColors.faint,
                                fontSize = 12.sp,
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Card("Updates") {
                            UpdaterSection(controller = updater, onQuit = onQuitApplication)
                        }
                    }

                    SettingsPage.More -> {
                        Card("Meer pagina's") {
                            Text(
                                text = "Deze pagina's staan niet in de zijbalk (Apple houdt ze hier): ze zijn er wel, via deze lijst en de Ctrl-sneltoetsen.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(12.dp))
                            MoreDestinations.forEach { item ->
                                VeyraNavItem(
                                    icon = item.icon,
                                    label = item.title,
                                    selected = false,
                                    onClick = { onNavigate(item) },
                                )
                            }
                        }
                    }

                    SettingsPage.Licenses -> LicensesContent()
                    SettingsPage.PrivacyPolicy -> PrivacyPolicyContent()
                }
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

@Composable
private fun Card(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
    ) {
        Text(title, style = MaterialTheme.typography.h4, color = Color.White)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

// MARK: - Overzicht (Apple: SettingsView.settingsList)

/**
 * Het overzicht van Instellingen zoals Apple's `SettingsView` op iPhone, iPad en Mac: een kop met
 * de ijs→cyaan→rode streep en "Instellingen" met de ondertitel, het glazen zoekveld, en daaronder
 * de onderwerpen als glazen kaarten gegroepeerd per sectie (Kronix, Weergave, Afspelen, Bronnen,
 * Account). Elke kaart opent een eigen pagina met een terugknop; bovenaan staat de versie.
 * Op de Mac is hetzelfde overzicht 640 breed in het midden van het venster.
 */
@Composable
private fun SettingsRoot(
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    searchResults: List<SettingsSearchEntry>,
    serverStatus: String,
    serverStatusColor: Color,
    iptvStatus: String,
    iptvStatusColor: Color,
    backupStatus: String,
    backupStatusColor: Color,
    traktLinked: Boolean,
    kronixLinked: Boolean,
    lightsStatus: String,
    lightsStatusColor: Color,
    onOpen: (SettingsPage) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            SettingsHeader()
            SettingsSearchField(value = searchQuery, onValueChange = onSearchChange)
            if (searchQuery.isNotBlank()) {
                if (searchResults.isEmpty()) {
                    Text(
                        text = "Geen instelling gevonden",
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 15.sp,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        searchResults.forEach { entry ->
                            SettingsSearchCard(entry = entry, onClick = { onOpen(entry.page) })
                        }
                    }
                }
            } else {
                SettingsSection("Kronix") {
                    SettingsPageCard(
                        page = SettingsPage.Kronix,
                        status = if (kronixLinked) "Verbonden" else "Niet gekoppeld",
                        statusColor = if (kronixLinked) VeyraColors.cyan else VeyraColors.secondary,
                        onClick = { onOpen(SettingsPage.Kronix) },
                    )
                }
                SettingsSection("Weergave") {
                    SettingsPageCard(SettingsPage.Home, onClick = { onOpen(SettingsPage.Home) })
                    SettingsPageCard(SettingsPage.Shelves, onClick = { onOpen(SettingsPage.Shelves) })
                    SettingsPageCard(SettingsPage.General, onClick = { onOpen(SettingsPage.General) })
                    SettingsPageCard(SettingsPage.Metadata, onClick = { onOpen(SettingsPage.Metadata) })
                }
                SettingsSection("Afspelen") {
                    SettingsPageCard(SettingsPage.Playback, onClick = { onOpen(SettingsPage.Playback) })
                    SettingsPageCard(SettingsPage.Subtitles, onClick = { onOpen(SettingsPage.Subtitles) })
                    SettingsPageCard(SettingsPage.SourceAppearance, onClick = { onOpen(SettingsPage.SourceAppearance) })
                    SettingsPageCard(
                        page = SettingsPage.Lighting,
                        status = lightsStatus,
                        statusColor = lightsStatusColor,
                        onClick = { onOpen(SettingsPage.Lighting) },
                    )
                }
                SettingsSection("Bronnen") {
                    SettingsPageCard(
                        page = SettingsPage.MediaServers,
                        status = serverStatus,
                        statusColor = serverStatusColor,
                        onClick = { onOpen(SettingsPage.MediaServers) },
                    )
                    SettingsPageCard(
                        page = SettingsPage.Iptv,
                        status = iptvStatus,
                        statusColor = iptvStatusColor,
                        onClick = { onOpen(SettingsPage.Iptv) },
                    )
                    SettingsPageCard(SettingsPage.LiveTvSettings, onClick = { onOpen(SettingsPage.LiveTvSettings) })
                }
                SettingsSection("Account") {
                    SettingsPageCard(
                        page = SettingsPage.Account,
                        status = if (traktLinked) "Trakt verbonden" else "Trakt niet gekoppeld",
                        statusColor = if (traktLinked) VeyraColors.cyan else VeyraColors.secondary,
                        onClick = { onOpen(SettingsPage.Account) },
                    )
                    SettingsPageCard(SettingsPage.Privacy, onClick = { onOpen(SettingsPage.Privacy) })
                    SettingsPageCard(SettingsPage.Data, onClick = { onOpen(SettingsPage.Data) })
                    SettingsPageCard(
                        page = SettingsPage.Backup,
                        status = backupStatus,
                        statusColor = backupStatusColor,
                        onClick = { onOpen(SettingsPage.Backup) },
                    )
                }
            }
            SettingsVersionInformation(onClick = { onOpen(SettingsPage.About) })
            SettingsFooterLink(
                icon = Icons.Filled.Description,
                label = "Licenties",
                onClick = { onOpen(SettingsPage.Licenses) },
            )
            SettingsFooterLink(
                icon = Icons.Filled.PrivacyTip,
                label = "Privacybeleid",
                onClick = { onOpen(SettingsPage.PrivacyPolicy) },
            )
        }
    }
}

/** De versieregel onderaan, zoals Apple's `versionInformation`: `Veyra 0.21.0 (21)`. */
@Composable
private fun SettingsVersionInformation(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Info,
            contentDescription = null,
            tint = VeyraColors.cyan.copy(alpha = 0.65f),
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = "Veyra ${AppInfo.VERSION} (${AppInfo.SERIES})",
            color = Color.White.copy(alpha = 0.50f),
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun SettingsHeader() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 4.dp, height = 44.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Brush.verticalGradient(listOf(VeyraColors.cyan, VeyraColors.red))),
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Instellingen",
                color = Color.White,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
            )
            Text(
                text = "Beheer je bronnen, kijkprofiel en appgegevens.",
                color = Color.White.copy(alpha = 0.62f),
                fontSize = 15.sp,
            )
        }
    }
}

/** Het glazen zoekveld van Apple's `SettingsView.searchField`: loep, tekst en een kruis om te wissen. */
@Composable
private fun SettingsSearchField(value: String, onValueChange: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(VeyraRadius.card))
            .veyraGlass(radius = VeyraRadius.card)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = VeyraColors.cyan,
            modifier = Modifier.size(18.dp),
        )
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = "Zoek in instellingen",
                    color = Color.White.copy(alpha = 0.44f),
                    fontSize = 15.sp,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp, fontFamily = FontFamily.SansSerif),
                cursorBrush = SolidColor(VeyraColors.cyan),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                imageVector = Icons.Filled.Cancel,
                contentDescription = "Wissen",
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier
                    .size(18.dp)
                    .clickable { onValueChange("") },
            )
        }
    }
}

/** Eén sectie in het overzicht: een gespatieerde kop in hoofdletters en de kaarten eronder (Apple: 14 punten ertussen). */
@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = title.uppercase(Locale.forLanguageTag("nl-NL")),
            color = VeyraColors.secondary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp,
        )
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

/** De glazen kaart van één onderwerp, met icoonvlak, titel, ondertitel, status en pijl (Apple: `settingsCard`). */
@Composable
private fun SettingsPageCard(
    page: SettingsPage,
    status: String = "",
    statusColor: Color = VeyraColors.secondary,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(VeyraRadius.card)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .veyraGlass(radius = VeyraRadius.card)
            .then(
                if (hovered || focused) {
                    Modifier.border(1.5.dp, VeyraFrame.active, shape)
                } else {
                    Modifier
                },
            )
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(VeyraColors.cyan.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = settingsIcon(page),
                contentDescription = null,
                tint = VeyraColors.cyan,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = page.title,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = settingsSubtitle(page),
                color = Color.White.copy(alpha = 0.60f),
                fontSize = 14.sp,
            )
            if (status.isNotEmpty()) {
                Text(
                    text = status,
                    color = statusColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = VeyraColors.cyan.copy(alpha = 0.55f),
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * De twee kleine regels onder de versie op het overzicht (Apple: `SettingsView`'s footer):
 * "Licenties" en "Privacybeleid", met icoon, grijze tekst en een pijltje naar rechts.
 */
@Composable
private fun SettingsFooterLink(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 640.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = VeyraColors.cyan.copy(alpha = 0.65f),
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.50f),
            fontSize = 14.sp,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.30f),
            modifier = Modifier.size(14.dp),
        )
    }
}

/** Een zoekresultaat als kaart: de gevonden instelling en de pagina waar hij staat (Apple: `searchResults`). */
@Composable
private fun SettingsSearchCard(entry: SettingsSearchEntry, onClick: () -> Unit) {
    val shape = RoundedCornerShape(VeyraRadius.card)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .veyraGlass(radius = VeyraRadius.card)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(modifier = Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = settingsIcon(entry.page),
                contentDescription = null,
                tint = VeyraColors.cyan,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = entry.title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = entry.page.title,
                color = Color.White.copy(alpha = 0.60f),
                fontSize = 13.sp,
            )
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = VeyraColors.cyan.copy(alpha = 0.55f),
            modifier = Modifier.size(18.dp),
        )
    }
}

/** De kop van een detailpagina: ronde terugknop, titel en ondertitel. */
@Composable
private fun SettingsDetailHeader(page: SettingsPage, onBack: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        VeyraBackButton(onClick = onBack)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = page.title,
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
            )
            Text(
                text = settingsSubtitle(page),
                color = VeyraColors.secondary,
                fontSize = 14.sp,
            )
        }
    }
}

private fun settingsSubtitle(page: SettingsPage): String = when (page) {
    SettingsPage.Kronix -> "Kijkgeschiedenis, verder kijken, kijklijst en vrienden"
    SettingsPage.Home -> "Planken op het hoofdmenu"
    SettingsPage.Shelves -> "Eigen planken en mappen, en de Veyra-bibliotheek"
    SettingsPage.General -> "Startscherm, sport en kaartweergave"
    SettingsPage.Metadata -> "Ratings op film- en seriepagina's"
    SettingsPage.Playback -> "Bronkeuze, taal en oversla-segmenten"
    SettingsPage.Subtitles -> "Taal en OpenSubtitles"
    SettingsPage.SourceAppearance -> "Tekstopmaak en badges bij bronkeuze"
    SettingsPage.Lighting -> "Hue-lampen mee laten gaan met het beeld"
    SettingsPage.MediaServers -> "Jellyfin en andere eigen servers"
    SettingsPage.Iptv -> "Live TV en VOD via Xtream of M3U"
    SettingsPage.LiveTvSettings -> "Gids, player, buffer en kanaalcache"
    SettingsPage.Account -> "Trakt, TMDB en API-sleutels"
    SettingsPage.Privacy -> "Pincode en privé-bronnen"
    SettingsPage.Data -> "Cache, kijkgeschiedenis en metingen"
    SettingsPage.Backup -> "Instellingen en geschiedenis op je mediaserver"
    SettingsPage.Podcasts -> "Podcast Index en afleveringen"
    SettingsPage.Shortcuts -> "Sneltoetsen in de app"
    SettingsPage.About -> "Versie en updates"
    SettingsPage.More -> "Pagina's buiten de zijbalk"
    SettingsPage.Licenses -> "Open-sourcecomponenten en hun teksten"
    SettingsPage.PrivacyPolicy -> "Wat Veyra met gegevens doet"
}

private fun settingsIcon(page: SettingsPage): ImageVector = when (page) {
    SettingsPage.Kronix -> Icons.Filled.Sync
    SettingsPage.Home -> Icons.Filled.Home
    SettingsPage.Shelves -> Icons.Filled.Category
    SettingsPage.General -> Icons.Filled.Tune
    SettingsPage.Metadata -> Icons.AutoMirrored.Filled.StarHalf
    SettingsPage.Playback -> Icons.Filled.PlayCircleOutline
    SettingsPage.Subtitles -> Icons.Filled.Subtitles
    SettingsPage.SourceAppearance -> Icons.Filled.LocalOffer
    SettingsPage.Lighting -> Icons.Filled.Lightbulb
    SettingsPage.MediaServers -> Icons.Filled.Dns
    SettingsPage.Iptv -> Icons.Filled.SettingsInputAntenna
    SettingsPage.LiveTvSettings -> Icons.Filled.Tune
    SettingsPage.Account -> Icons.Filled.AccountCircle
    SettingsPage.Privacy -> Icons.Filled.Lock
    SettingsPage.Data -> Icons.Filled.Storage
    SettingsPage.Backup -> Icons.Filled.Backup
    SettingsPage.Podcasts -> Icons.Filled.Headphones
    SettingsPage.Shortcuts -> Icons.Filled.Category
    SettingsPage.About -> Icons.Filled.Info
    SettingsPage.More -> Icons.Filled.MoreHoriz
    SettingsPage.Licenses -> Icons.Filled.Description
    SettingsPage.PrivacyPolicy -> Icons.Filled.PrivacyTip
}

/** De datum na "Bijgewerkt" onder Backup, in de korte vorm van Apple (`datum .abbreviated, tijd .shortened`). */
private fun formatBackupDate(path: Path): String {
    val millis = runCatching { java.nio.file.Files.getLastModifiedTime(path).toMillis() }.getOrDefault(0L)
    val dateTime = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault())
    val nl = Locale.forLanguageTag("nl-NL")
    return java.time.format.DateTimeFormatter.ofPattern("d MMM ${VeyraClock.pattern(nl)}", nl).format(dateTime)
}
