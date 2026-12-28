package com.veyra.windows.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VideoLibrary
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import com.veyra.windows.data.AppInfo
import com.veyra.windows.data.AppSettings
import com.veyra.windows.data.AppTextSize
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.home.StreamingStore
import com.veyra.windows.data.iptv.IptvRepository
import com.veyra.windows.data.kronix.KronixController
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.data.mdblist.MdbListController
import com.veyra.windows.data.podcast.PodcastStore
import com.veyra.windows.data.simkl.SimklController
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.personal.PersonalBackupManager
import com.veyra.windows.data.playback.PlaybackSettings
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.servers.FormatFilters
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.data.servers.SourceOrderStore
import com.veyra.windows.data.settings.SettingsPage
import com.veyra.windows.data.settings.SettingsSearch
import com.veyra.windows.data.settings.SettingsSearchEntry
import com.veyra.windows.data.shortcuts.VeyraShortcut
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
import com.veyra.windows.ui.ScreenPadding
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
    updater: UpdateController,
    trakt: TraktController,
    simkl: SimklController,
    kronix: KronixController,
    mdbList: MdbListController,
    podcastStore: PodcastStore,
    historyStore: WatchHistoryStore,
    onQuitApplication: () -> Unit = {},
    onSave: (AppSettings) -> Boolean,
    onBack: () -> Unit,
    onNavigate: (VeyraDestination) -> Unit = {},
) {
    // Apple's SettingsView is een lijst met kaarten per onderwerp die naar een eigen pagina leidt
    // (`NavigationStack`). `null` is het overzicht; een pagina is de detailweergave.
    var page by remember { mutableStateOf<SettingsPage?>(null) }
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
    var backupTick by remember { mutableIntStateOf(0) }
    val backups = remember(backupTick, personalVersion, backupManager) { backupManager.backups() }
    val personalSummary = remember(backupTick, personalVersion, backupManager) { backupManager.snapshot().summary }

    val openPage: (SettingsPage) -> Unit = { target ->
        page = target
        searchQuery = ""
    }

    val currentPage = page
    if (currentPage == null) {
        SettingsRoot(
            searchQuery = searchQuery,
            onSearchChange = { searchQuery = it.take(80) },
            searchResults = searchResults,
            accountsCount = accounts.size,
            iptvCount = iptvStore.state.providers.size,
            backupCount = backups.size,
            traktLinked = trakt.linked,
            simklConnected = simkl.connected,
            kronixLinked = kronix.linked,
            kronixConfigured = kronix.configured,
            mdbListHasKey = mdbList.hasKey,
            onOpen = openPage,
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = ScreenPadding),
    ) {
        Spacer(Modifier.height(ScreenPadding))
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
                        Card("TMDB") {
                            Text(
                                text = "Veyra haalt posters, achtergronden, titels en omschrijvingen uit TMDB. Een API Read Access Token (v4) maak je aan in een gratis TMDB-account. De sleutel staat op Windows in de Windows Credential Manager en komt niet in settings.json.",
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
                                text = "Leeg laten betekent: geen catalogus.",
                                color = VeyraColors.faint,
                                fontSize = 12.sp,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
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
                        }
                        Spacer(Modifier.height(18.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            VeyraButton(
                                text = "Bewaren",
                                onClick = {
                                    val cleaned = AppSettings(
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
                                },
                            )
                            VeyraButton(text = "Terug", onClick = onBack)
                            when (saved) {
                                true -> Text("Bewaard in $settingsPath", color = VeyraColors.green, fontSize = 12.sp)
                                false -> Text("Bewaren lukte niet. Controleer of de schijf schrijfbaar is.", color = VeyraColors.red, fontSize = 12.sp)
                                null -> Unit
                            }
                        }
                    }

                    SettingsPage.Playback -> {
                        PlaybackSettingsSection(
                            settings = playbackSettings,
                            onSettingsChange = onPlaybackSettingsChange,
                        )
                    }

                    SettingsPage.Home -> {
                        Card("Streamingdiensten") {
                            StreamingSettingsSection(
                                store = streamingStore,
                                client = client,
                                onChanged = onPersonalChange,
                            )
                        }
                    }

                    SettingsPage.Sources -> {
                        ServerSettingsSection(
                            accounts = accounts,
                            serverStorePath = serverStorePath,
                            onAccountsChange = onAccountsChange,
                            formatFilters = formatFilters,
                            onFormatFiltersChange = onFormatFiltersChange,
                            sourceOrderStore = sourceOrderStore,
                        )
                    }

                    SettingsPage.LiveTv -> {
                        IptvSettingsSection(store = iptvStore, repository = iptvRepository)
                    }

                    SettingsPage.Sports -> {
                        SportsSettingsSection(
                            store = sportsStore,
                            directory = sportsTeamDirectory,
                            sportsDb = sportsDb,
                        )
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

                    SettingsPage.Trakt -> {
                        Card("Trakt-koppeling") {
                            TraktSettingsSection(
                                controller = trakt,
                                historyStore = historyStore,
                                onSyncDone = onPersonalChange,
                            )
                        }
                    }

                    SettingsPage.Simkl -> {
                        Card("Simkl-koppeling") {
                            SimklSettingsSection(controller = simkl)
                        }
                    }

                    SettingsPage.Kronix -> {
                        Card("Kronix-koppeling") {
                            KronixSettingsSection(controller = kronix)
                        }
                    }

                    SettingsPage.MdbList -> {
                        Card("MDBList") {
                            MdbListSettingsSection(controller = mdbList)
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
                        Card("Persoonlijk en back-up") {
                            Text(
                                text = "Favorieten, kijklijst, cijfers, collecties, geschiedenis en herinneringen staan alleen op deze pc. Een back-up bewaart ze in één leesbaar JSON-bestand in de back-upmap. Instellingen, mediaservers, wachtwoorden en tokens zitten er bewust niet in.",
                                style = MaterialTheme.typography.body2,
                                color = VeyraColors.secondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Op dit apparaat: $personalSummary",
                                color = VeyraColors.faint,
                                fontSize = 12.sp,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                VeyraButton(
                                    text = "Maak back-up",
                                    onClick = {
                                        backupManager.createBackup().fold(
                                            onSuccess = {
                                                backupMessage = "Bewaard als ${it.fileName}" to true
                                                backupTick += 1
                                            },
                                            onFailure = {
                                                backupMessage = (it.message ?: "Bewaren lukte niet.") to false
                                            },
                                        )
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
                            VeyraTextField(
                                value = restorePath,
                                onValueChange = {
                                    restorePath = it
                                    confirmRestore = false
                                    backupMessage = null
                                },
                                placeholder = "Of vul het pad naar een back-upbestand (.json) in",
                                modifier = Modifier.fillMaxWidth(),
                            )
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
                                text = "Veyra voor Windows ${AppInfo.VERSION} (reeks ${AppInfo.SERIES}). Na de eerdere reeksen (catalogus, mediaservers, speler, persoonlijke lijsten en back-up, Live tv, Sport, Privé, verpakking en uitgifte, Trakt, Vraag Veyra en Verras me, Simkl en MDBList, podcasts, muziekvideo's, Philips Hue, Kronix, sociaal, uitstraling en geschiedenis) brengt reeks 20 de app gelijk aan Apple's Mac-app op de titelpagina, de spelerbalk, de bronkeuze en Home als Now-pagina: streamingdiensten, Verder kijken, Binnenkort, Aanbevolen voor jou, Meer zoals, Nieuw op je zenders, Nieuw afgelopen 2 weken en Collecties, met poster-tint uit het beeld.",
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
                Spacer(Modifier.height(ScreenPadding))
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
    accountsCount: Int,
    iptvCount: Int,
    backupCount: Int,
    traktLinked: Boolean,
    simklConnected: Boolean,
    kronixLinked: Boolean,
    kronixConfigured: Boolean,
    mdbListHasKey: Boolean,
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
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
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
                        searchResults.take(40).forEach { entry ->
                            SettingsSearchCard(entry = entry, onClick = { onOpen(entry.page) })
                        }
                    }
                }
            } else {
                SettingsSection("Kronix") {
                    SettingsPageCard(
                        page = SettingsPage.Kronix,
                        status = when {
                            !kronixConfigured -> "Niet ingesteld"
                            kronixLinked -> "Verbonden"
                            else -> "Niet gekoppeld"
                        },
                        statusColor = if (kronixLinked) VeyraColors.cyan else VeyraColors.secondary,
                        onClick = { onOpen(SettingsPage.Kronix) },
                    )
                }
                SettingsSection("Weergave") {
                    SettingsPageCard(SettingsPage.Home, onClick = { onOpen(SettingsPage.Home) })
                    SettingsPageCard(SettingsPage.General, onClick = { onOpen(SettingsPage.General) })
                    SettingsPageCard(SettingsPage.Sports, onClick = { onOpen(SettingsPage.Sports) })
                }
                SettingsSection("Afspelen") {
                    SettingsPageCard(SettingsPage.Playback, onClick = { onOpen(SettingsPage.Playback) })
                    SettingsPageCard(SettingsPage.Podcasts, onClick = { onOpen(SettingsPage.Podcasts) })
                    SettingsPageCard(SettingsPage.Lighting, onClick = { onOpen(SettingsPage.Lighting) })
                }
                SettingsSection("Bronnen") {
                    SettingsPageCard(
                        page = SettingsPage.Sources,
                        status = if (accountsCount == 0) "Niet gekoppeld" else "$accountsCount gekoppeld",
                        statusColor = if (accountsCount == 0) VeyraColors.secondary else VeyraColors.cyan,
                        onClick = { onOpen(SettingsPage.Sources) },
                    )
                    SettingsPageCard(
                        page = SettingsPage.LiveTv,
                        status = if (iptvCount == 0) "Niet ingesteld" else "$iptvCount provider(s)",
                        statusColor = if (iptvCount == 0) VeyraColors.secondary else VeyraColors.cyan,
                        onClick = { onOpen(SettingsPage.LiveTv) },
                    )
                }
                SettingsSection("Account") {
                    SettingsPageCard(
                        page = SettingsPage.Trakt,
                        status = if (traktLinked) "Trakt verbonden" else "Trakt niet gekoppeld",
                        statusColor = if (traktLinked) VeyraColors.cyan else VeyraColors.secondary,
                        onClick = { onOpen(SettingsPage.Trakt) },
                    )
                    SettingsPageCard(
                        page = SettingsPage.Simkl,
                        status = if (simklConnected) "Simkl verbonden" else "Simkl niet gekoppeld",
                        statusColor = if (simklConnected) VeyraColors.cyan else VeyraColors.secondary,
                        onClick = { onOpen(SettingsPage.Simkl) },
                    )
                    SettingsPageCard(
                        page = SettingsPage.MdbList,
                        status = if (mdbListHasKey) "Gekoppeld" else "Niet gekoppeld",
                        statusColor = if (mdbListHasKey) VeyraColors.cyan else VeyraColors.secondary,
                        onClick = { onOpen(SettingsPage.MdbList) },
                    )
                    SettingsPageCard(SettingsPage.Privacy, onClick = { onOpen(SettingsPage.Privacy) })
                    SettingsPageCard(
                        page = SettingsPage.Data,
                        status = if (backupCount == 0) "" else "$backupCount back-up(s)",
                        statusColor = VeyraColors.cyan,
                        onClick = { onOpen(SettingsPage.Data) },
                    )
                    SettingsPageCard(SettingsPage.Shortcuts, onClick = { onOpen(SettingsPage.Shortcuts) })
                    SettingsPageCard(SettingsPage.About, onClick = { onOpen(SettingsPage.About) })
                    SettingsPageCard(SettingsPage.More, onClick = { onOpen(SettingsPage.More) })
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = VeyraColors.cyan.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Veyra ${AppInfo.VERSION} (reeks ${AppInfo.SERIES})",
                    color = Color.White.copy(alpha = 0.50f),
                    fontSize = 14.sp,
                )
            }
            Spacer(Modifier.height(6.dp))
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
            Spacer(Modifier.height(28.dp))
        }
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
                imageVector = Icons.Filled.Close,
                contentDescription = "Wissen",
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier
                    .size(18.dp)
                    .clickable { onValueChange("") },
            )
        }
    }
}

/** Eén sectie in het overzicht: een gespatieerde kop in hoofdletters en de kaarten eronder. */
@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title.uppercase(Locale.forLanguageTag("nl-NL")),
            color = VeyraColors.secondary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.sp,
            modifier = Modifier.padding(start = 4.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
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
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 640.dp)
            .clip(RoundedCornerShape(10.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = VeyraColors.cyan.copy(alpha = if (hovered) 0.95f else 0.65f),
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            color = Color.White.copy(alpha = if (hovered) 0.80f else 0.50f),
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
    SettingsPage.Home -> "Planken en streamingdiensten op het hoofdmenu"
    SettingsPage.General -> "Startscherm, tekstgrootte en meldingen"
    SettingsPage.Sports -> "Teams, competities en weergave"
    SettingsPage.Playback -> "Bronkeuze, ondertitels en overslaan-segmenten"
    SettingsPage.Podcasts -> "Podcast Index en afleveringen"
    SettingsPage.Lighting -> "Hue-lampen mee laten gaan met het beeld"
    SettingsPage.Sources -> "Jellyfin en andere eigen servers"
    SettingsPage.LiveTv -> "Gids, providers en zenders"
    SettingsPage.Trakt -> "Kijklijst, geschiedenis en beoordelingen"
    SettingsPage.Simkl -> "Kijklijst en kijkvoortgang"
    SettingsPage.MdbList -> "Cijfers en lijsten op Home"
    SettingsPage.Privacy -> "Pincode en privé-bronnen"
    SettingsPage.Data -> "Cache, kijkgeschiedenis en back-up"
    SettingsPage.Shortcuts -> "Sneltoetsen in de app"
    SettingsPage.About -> "Versie en updates"
    SettingsPage.More -> "Pagina's buiten de zijbalk"
    SettingsPage.Licenses -> "Open-sourcecomponenten en hun teksten"
    SettingsPage.PrivacyPolicy -> "Wat Veyra met gegevens doet"
}

private fun settingsIcon(page: SettingsPage): ImageVector = when (page) {
    SettingsPage.Kronix -> Icons.Filled.Sync
    SettingsPage.Home -> Icons.Filled.Home
    SettingsPage.General -> Icons.Filled.Settings
    SettingsPage.Sports -> Icons.Filled.EmojiEvents
    SettingsPage.Playback -> Icons.Filled.PlayCircleOutline
    SettingsPage.Podcasts -> Icons.Filled.Headphones
    SettingsPage.Lighting -> Icons.Filled.Lightbulb
    SettingsPage.Sources -> Icons.Filled.VideoLibrary
    SettingsPage.LiveTv -> Icons.Filled.LiveTv
    SettingsPage.Trakt -> Icons.Filled.Refresh
    SettingsPage.Simkl -> Icons.Filled.Bookmark
    SettingsPage.MdbList -> Icons.Filled.BarChart
    SettingsPage.Privacy -> Icons.Filled.Lock
    SettingsPage.Data -> Icons.Filled.Collections
    SettingsPage.Shortcuts -> Icons.Filled.Category
    SettingsPage.About -> Icons.Filled.Info
    SettingsPage.More -> Icons.Filled.MoreHoriz
    SettingsPage.Licenses -> Icons.Filled.Description
    SettingsPage.PrivacyPolicy -> Icons.Filled.PrivacyTip
}
