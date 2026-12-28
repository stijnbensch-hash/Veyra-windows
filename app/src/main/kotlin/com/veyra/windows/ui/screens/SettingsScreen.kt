package com.veyra.windows.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.veyra.windows.data.shortcuts.VeyraShortcut
import com.veyra.windows.data.sports.SportsStore
import com.veyra.windows.data.sports.SportsTeamDirectory
import com.veyra.windows.data.sports.TheSportsDbClient
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.updater.UpdateController
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.UpdaterSection
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.MoreDestinations
import com.veyra.windows.ui.VeyraDestination
import com.veyra.windows.ui.VeyraNavItem
import com.veyra.windows.ui.VeyraScreenHeader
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
    var page by remember { mutableStateOf(SettingsPage.General) }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = ScreenPadding),
    ) {
        Spacer(Modifier.height(ScreenPadding))
        VeyraScreenHeader("Instellingen", "Algemeen, afspelen, bronnen, live tv, sport, privé, trakt, simkl, kronix, data en updates")
        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VeyraTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it.take(80) },
                placeholder = "Zoek in instellingen (bijv. pincode, ondertitels, tekstgrootte)",
                modifier = Modifier.weight(1f).widthIn(max = 520.dp),
            )
            if (searchQuery.isNotBlank()) {
                VeyraChip(text = "Wissen", onClick = { searchQuery = "" })
            }
        }
        if (searchQuery.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .veyraCard(radius = 14.dp)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (searchResults.isEmpty()) {
                    Text("Geen instellingen gevonden voor \"${searchQuery.trim()}\".", color = VeyraColors.secondary, fontSize = 13.sp)
                } else {
                    searchResults.take(12).forEach { entry ->
                        VeyraChip(
                            text = "${entry.title} · ${entry.page.title}",
                            onClick = {
                                page = entry.page
                                searchQuery = ""
                            },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingsPage.entries.forEach { entry ->
                VeyraChip(
                    text = entry.title,
                    selected = page == entry && searchQuery.isBlank(),
                    onClick = {
                        page = entry
                        searchQuery = ""
                    },
                )
            }
        }
        Spacer(Modifier.height(16.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            Column(Modifier.widthIn(max = 760.dp)) {
                when (page) {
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
