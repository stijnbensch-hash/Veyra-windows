package com.veyra.windows.ui.screens

import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.artwork.ProgrammeArt
import com.veyra.windows.data.diagnostics.LiveMeasurementCenter
import com.veyra.windows.data.iptv.LiveChannelOrder
import com.veyra.windows.data.iptv.liveChannelRequest
import com.veyra.windows.data.iptv.IptvGuideTheme
import com.veyra.windows.data.iptv.IptvChannelOverrides
import com.veyra.windows.data.iptv.IptvPlayback
import com.veyra.windows.data.settings.VeyraClock
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.Image
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.iptv.ChannelHealthStatus
import com.veyra.windows.data.iptv.ChannelHealthStore
import com.veyra.windows.data.iptv.ChannelMatching
import com.veyra.windows.data.iptv.GuideLogic
import com.veyra.windows.data.iptv.IptvCatchUpSource
import com.veyra.windows.data.iptv.IptvAccounts
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvChannelIndex
import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.data.iptv.IptvRepository
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.iptv.LiveCatchUp
import com.veyra.windows.data.iptv.LiveEpisodeWatch
import com.veyra.windows.data.iptv.LiveFolders
import com.veyra.windows.data.iptv.LiveZapList
import com.veyra.windows.data.iptv.Multiview
import com.veyra.windows.data.iptv.ProviderLine
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.rememberRemoteBitmap
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraPill
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val channelColumnWidth: Dp = 252.dp
private val guideTimelineWidth: Dp = 960.dp
private val guideHeaderHeight: Dp = 30.dp
private val guideRowHeight: Dp = 66.dp
private const val MAX_GUIDE_ROWS = 220

private data class FilterOption(val key: String, val title: String)
private data class SelectedProgramme(val channel: IptvChannel, val programme: IptvProgramme)

private fun timeText(ms: Long): String =
    VeyraClock.formatEpoch(ms)

private fun dayText(ms: Long): String =
    DateTimeFormatter.ofPattern("EEE d MMM", Locale("nl", "NL")).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

private fun dayStartMs(now: Long): Long =
    LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

private fun channelTitle(channel: IptvChannel): String = channel.name

/** De verbergsleutel van een categorie: de Xtream-category-id of anders de groepnaam van de playlists. */
private fun categoryKey(channel: IptvChannel): String? = IptvChannelOverrides.categoryKey(channel)

/**
 * Live tv: zenders en tv-gids van eigen M3U- en Xtream-providers (Apple: `VeyraEPGStore` +
 * `LiveTVFavoritesOrderView`, Google TV: `LiveRepository` + gids). Toont per zender de uitzendingen
 * van een driedelig venster, met nu/straks, voortgang, categorieën, favorieten, recente zenders,
 * eigen mappen, zoeken, volgen, kijk vanaf begin/terugkijken en multiview.
 */
@Composable
fun LiveTvScreen(
    store: IptvStore,
    repository: IptvRepository,
    onPlayLive: (PlaybackRequest, zap: LiveZapList?, onFinished: (Long) -> Unit) -> Unit,
    onOpenMultiview: (all: List<IptvChannel>, selected: List<IptvChannel>, favorites: List<IptvChannel>) -> Unit,
    onOpenSettings: () -> Unit,
    privacy: PrivacyGate? = null,
    client: TmdbClient? = null,
    /** Met het kijkgeheugen uit blijven geziene uitzendingen alleen in het geheugen (Apple: `VeyraSeenBroadcasts`). */
    persistSeenBroadcasts: Boolean = true,
) {
    val persisted = store.state
    val privacyLocked = privacy?.isLocked
    val privacyState = privacy?.store?.state
    val providers = PrivacyFilter.visibleProviders(persisted.providers.filter { it.enabled }, privacy)
    // Alle velden die de lijst of de inloggegevens van een aanbieder bepalen: anders bleef een gewijzigde
    // reserve-playlist, gids-URL of wachtwoord op hetzelfde id staan en herlaadde Live tv de oude zenders.
    val providersKey = providers.joinToString("|") {
        "${it.id}:${it.kind}:${it.enabled}:${it.name}:${it.playlistUrl}:${it.backupPlaylistUrl}:" +
            "${it.serverUrl}:${it.backupServerUrl}:${it.guideUrl}:${it.username}:${it.password}"
    }

    var rawChannels by remember { mutableStateOf<List<IptvChannel>>(emptyList()) }
    val channels = remember(rawChannels, persisted.channelNames, persisted.channelLogos) {
        rawChannels.map { IptvChannelOverrides.apply(it, persisted) }
    }
    var guide by remember { mutableStateOf<Map<String, List<IptvProgramme>>>(emptyMap()) }
    var loadingChannels by remember { mutableStateOf(false) }
    var loadingGuide by remember { mutableStateOf(false) }
    var channelMessages by remember { mutableStateOf<List<String>>(emptyList()) }
    var guideMessages by remember { mutableStateOf<List<String>>(emptyList()) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var forceRefresh by remember { mutableStateOf(false) }
    var loadedOnce by remember { mutableStateOf(false) }

    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            now = System.currentTimeMillis()
        }
    }

    // Een gids of lijst die moest wijken voor een stroom komt aan de beurt zodra er niets meer speelt.
    val missed by ProviderLine.shared.missed.collectAsState()
    LaunchedEffect(missed) {
        if (missed == 0) return@LaunchedEffect
        delay(5_000)
        if (!ProviderLine.shared.isBusy) refreshTick += 1
    }

    LaunchedEffect(providersKey, refreshTick, privacyLocked, privacyState) {
        if (providers.isEmpty()) {
            rawChannels = emptyList()
            guide = emptyMap()
            channelMessages = emptyList()
            guideMessages = emptyList()
            loadingChannels = false
            loadingGuide = false
            loadedOnce = true
            return@LaunchedEffect
        }
        val force = forceRefresh
        forceRefresh = false
        // De klok van het paneel en het maximum aantal verbindingen, hooguit eens per uur.
        IptvAccounts.shared.refreshStale(providers)
        loadingChannels = true
        loadingGuide = false
        channelMessages = emptyList()
        guideMessages = emptyList()
        try {
            val load = withContext(Dispatchers.IO) { repository.allChannels(providers, force = force, now = System.currentTimeMillis()) }
            rawChannels = PrivacyFilter.visibleChannels(load.channels, privacy)
            channelMessages = load.messages
        } catch (failure: Exception) {
            rawChannels = emptyList()
            channelMessages = listOf(failure.message ?: "De zenderlijst kon niet worden opgehaald.")
        } finally {
            loadingChannels = false
            loadedOnce = true
        }
        if (rawChannels.isNotEmpty()) {
            loadingGuide = true
            try {
                val at = System.currentTimeMillis()
                val favoriteIds = store.state.favoriteChannelIds
                val recentIds = store.state.recentChannelIds
                val priority = channelPriorityKeys(rawChannels, favoriteIds, recentIds)
                LiveMeasurementCenter.guideRequested()
                val load = withContext(Dispatchers.IO) { repository.guide(providers, rawChannels, force = force, now = at, priority = priority) }
                guide = load.programmes
                LiveMeasurementCenter.guideShown(rawChannels.size, rawChannels.count { guide[it.id]?.isNotEmpty() == true })
                guideMessages = load.messages
            } catch (failure: Exception) {
                guide = emptyMap()
                guideMessages = listOf(failure.message ?: IptvRepository.GUIDE_UNREACHABLE)
            } finally {
                loadingGuide = false
            }
        } else {
            guide = emptyMap()
        }
    }

    // Er kwam op de achtergrond een nieuwe gids binnen: stil vervangen, zonder laadbeeld.
    val guideVersion by repository.guideVersion.collectAsState()
    LaunchedEffect(guideVersion) {
        if (guideVersion == 0 || rawChannels.isEmpty() || loadingGuide || loadingChannels) return@LaunchedEffect
        val load = withContext(Dispatchers.IO) { repository.guide(providers, rawChannels) }
        if (load.programmes.isNotEmpty()) {
            guide = load.programmes
            guideMessages = load.messages
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("all") }
    var selected by remember { mutableStateOf<SelectedProgramme?>(null) }
    LaunchedEffect(privacyLocked, privacyState) { selected = null }
    var windowOffset by remember { mutableIntStateOf(0) }
    var showCategoryManager by remember { mutableStateOf(false) }
    var showFavoriteOrder by remember { mutableStateOf(false) }
    var showChannelManager by remember { mutableStateOf(false) }
    // Apple's `displayMode`: "Kanalen" (platte lijst) of "Gids" (programmaraster), met de
    // wisselknop in de werkbalkrij (`modeToggleButton`).
    var channelListMode by remember { mutableStateOf(false) }
    // Apple's `showFolders`: de mappenbalk verschijnt alleen op verzoek via de mappenknop.
    var showFolders by remember { mutableStateOf(false) }

    val favorites = persisted.favoriteChannelIds
    val favoriteSet = remember(favorites) { favorites.toSet() }
    val hidden = persisted.hiddenCategories
    val hiddenSet = remember(hidden) { hidden.toSet() }
    val hiddenChannels = persisted.hiddenChannelIds
    val hiddenChannelSet = remember(hiddenChannels) { hiddenChannels.toSet() }
    // Een index op id en groep: met tienduizenden zenders liep Live tv anders voor elke groep en
    // elke recente zender de hele lijst af (Apple, `76062fd1` en `f00a02d3`).
    val channelIndex = remember(channels) { IptvChannelIndex(channels) }
    val selectedFolderChannelIds = remember(persisted.folders, selectedFilter) {
        persisted.folders.firstOrNull { LiveFolders.categoryId(it.id) == selectedFilter }
            ?.channelIds?.toSet()
            .orEmpty()
    }

    val visibleChannels = remember(channels, selectedFilter, searchQuery, persisted.favoriteChannelIds, persisted.recentChannelIds, persisted.folders, hiddenSet, hiddenChannelSet, selectedFolderChannelIds) {
        val query = searchQuery.trim().lowercase(Locale.ROOT)
        // Favorieten in de volgorde van de kijker, recente zenders met de laatste vooraan (Apple: `favoriteRows`).
        val pool = when (selectedFilter) {
            "fav" -> LiveChannelOrder.arranged(channels, persisted.favoriteChannelIds)
            "recent" -> LiveChannelOrder.arranged(channels, persisted.recentChannelIds)
            else -> channels
        }
        pool.filter { channel ->
            if (channel.id in hiddenChannelSet) return@filter false
            if (categoryKey(channel) in hiddenSet) return@filter false
            val matchesQuery = query.isEmpty() ||
                channel.name.lowercase(Locale.ROOT).contains(query) ||
                (channel.group?.lowercase(Locale.ROOT)?.contains(query) == true) ||
                (channel.tvgId?.lowercase(Locale.ROOT)?.contains(query) == true)
            if (!matchesQuery) return@filter false
            when {
                selectedFilter == "all" -> true
                selectedFilter == "fav" || selectedFilter == "recent" -> true
                selectedFilter.startsWith("group:") -> channel.group == selectedFilter.removePrefix("group:")
                selectedFilter.startsWith(LiveFolders.CATEGORY_PREFIX) -> channel.id in selectedFolderChannelIds
                else -> true
            }
        }
    }

    val groups = remember(channels) {
        channels.mapNotNull { it.group?.takeIf { group -> group.isNotBlank() } }.distinct().sorted()
    }
    val filterOptions = remember(channels, groups, persisted.favoriteChannelIds, persisted.recentChannelIds, persisted.folders, hidden, hiddenChannelSet) {
        val visibleChannelsForFilters = channels.filter { it.id !in hiddenChannelSet && categoryKey(it) !in hiddenSet }
        val visibleIds = visibleChannelsForFilters.mapTo(HashSet()) { it.id }
        val visibleGroups = visibleChannelsForFilters.mapNotNullTo(HashSet()) { it.group }
        buildList {
            add(FilterOption("all", "Alle zenders"))
            if (persisted.favoriteChannelIds.any { it in visibleIds }) {
                add(FilterOption("fav", "Favorieten"))
            }
            if (persisted.recentChannelIds.any { it in visibleIds }) {
                add(FilterOption("recent", "Recent"))
            }
            persisted.folders.forEach { folder ->
                if (folder.channelIds.any { it in visibleIds }) add(FilterOption(LiveFolders.categoryId(folder.id), folder.title))
            }
            groups.forEach { group ->
                if (group in visibleGroups) add(FilterOption("group:$group", group))
            }
        }
    }

    val windowStart = remember(now, windowOffset) {
        val base = GuideLogic.currentWindowStart(now)
        GuideLogic.moveWindow(base, windowOffset * 3, dayStartMs(now))
    }
    val windowEnd = windowStart + GuideLogic.WINDOW_MS
    val horizontalScroll = rememberScrollState()
    val contentScroll = rememberScrollState()
    val healthStore = remember { ChannelHealthStore.shared }
    val health by healthStore.snapshot.collectAsState()

    // Vanuit de speler gaat de kijker verder door de lijst waaruit de zender gestart is (Apple: `changeLiveChannel`).
    fun openLive(channel: IptvChannel, zapList: LiveZapList? = null) {
        val zap = zapList ?: LiveZapList(visibleChannels) { next, list -> openLive(next, list) }
        val at = System.currentTimeMillis()
        val joinedAt = at
        val current = GuideLogic.nowNext(guide[channel.id].orEmpty(), at).now
        val request = liveChannelRequest(channel.copy(name = channelTitle(channel)), guide[channel.id].orEmpty(), at)
        store.rememberChannel(channel.id)
        onPlayLive(request, zap) { watchedSeconds ->
            if (current != null) {
                store.recordSeenBroadcast(
                    current,
                    watchedSeconds,
                    persist = persistSeenBroadcasts,
                    privateTitle = privacy?.isTitleMarked(current.title) == true,
                )
                if (LiveEpisodeWatch.watchedEnoughLive(watchedSeconds, joinedAt, current)) {
                    store.markAiringWatched(LiveEpisodeWatch.airingKey(channel.id, current))
                }
            }
        }
    }

    fun openCatchUp(channel: IptvChannel, programme: IptvProgramme, source: IptvCatchUpSource) {
        val title = channelTitle(channel)
        val request = PlaybackRequest(
            source = PlayableSource(
                id = "live-catchup-${channel.id}-${programme.start}",
                serverId = "iptv-${channel.providerId}",
                serverName = channel.providerName,
                name = programme.title,
                description = listOfNotNull(title, "Terugkijken").joinToString(" · "),
                url = source.url,
                releaseName = programme.title,
                group = "IPTV",
            ),
            title = programme.title,
            subtitle = listOfNotNull(title, programme.subtitle.takeIf { it.isNotBlank() }).joinToString(" · "),
            queryTitle = programme.title,
            posterUrl = programme.iconUrl ?: channel.logoUrl,
            contentId = "live-catchup:${channel.id}:${programme.start}",
            isLive = true,
        )
        store.rememberChannel(channel.id)
        onPlayLive(request, null) { watchedSeconds ->
            store.recordSeenBroadcast(
                programme,
                watchedSeconds,
                persist = persistSeenBroadcasts,
                privateTitle = privacy?.isTitleMarked(programme.title) == true,
            )
            if (LiveCatchUp.countsAsWatched(programme, watchedSeconds)) {
                store.markAiringWatched(LiveEpisodeWatch.airingKey(channel.id, programme))
            }
        }
    }

    fun startMultiview() {
        val chosen = persisted.multiviewChannelIds.mapNotNull { id -> channelIndex.channel(id) }
            .ifEmpty { channels.filter { it.id in favoriteSet } }
        // Verborgen zenders en categorieën horen ook niet in de Multiview-kiezer; de gekozen vakken
        // volgen dezelfde verborgen regels als de lijst.
        val visible = channels.filter { it.id !in hiddenChannelSet && categoryKey(it) !in hiddenSet }
        val favoriteChannels = LiveChannelOrder.arranged(visible, persisted.favoriteChannelIds)
            .filter { it.id in favoriteSet }
        onOpenMultiview(
            visible,
            chosen.filter { it.id !in hiddenChannelSet && categoryKey(it) !in hiddenSet }.take(Multiview.MAX),
            favoriteChannels,
        )
    }

    val categoryTitle = when {
        selectedFilter == "all" -> "Alle zenders"
        selectedFilter == "fav" -> "Favorieten"
        selectedFilter == "recent" -> "Recent geopend"
        selectedFilter.startsWith("group:") -> selectedFilter.removePrefix("group:")
        else -> persisted.folders.firstOrNull { LiveFolders.categoryId(it.id) == selectedFilter }?.title ?: "Kanalen"
    }
    val providerLabel = when (providers.size) {
        0 -> "Geen provider"
        1 -> providers.first().name
        else -> "${providers.size} providers"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(contentScroll),
    ) {
        Column(Modifier.widthIn(max = 1500.dp).fillMaxWidth()) {
            // Apple's `toolbarHeader` (LiveTVView.swift): een cyaan streepje van 3 bij 26 naast
            // "LIVE TV" (licht, 20, getrackt 3) en "JOUW PROGRAMMAGIDS" (10, cyaan 75%), daaronder
            // een scrollende rij pillen met hetzelfde glas en dezelfde cyaan rand van 35%.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp, bottom = 10.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .height(26.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(VeyraColors.cyan),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "LIVE TV",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Light,
                            letterSpacing = 3.sp,
                        )
                        Text(
                            text = "JOUW PROGRAMMAGIDS",
                            color = VeyraColors.cyan.copy(alpha = 0.75f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 1.5.sp,
                        )
                    }
                    if (channels.isNotEmpty()) {
                        VeyraButton(text = "Multiview", enabled = channels.size >= Multiview.MIN, onClick = { startMultiview() })
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LivePillButton(
                        text = providerLabel,
                        icon = Icons.Filled.SettingsInputAntenna,
                        enabled = providers.isNotEmpty(),
                        onClick = onOpenSettings,
                    )
                    LivePillButton(
                        text = categoryTitle,
                        icon = Icons.Filled.FormatListBulleted,
                        selected = showCategoryManager,
                        onClick = { showCategoryManager = !showCategoryManager },
                    )
                    LivePillIconButton(
                        icon = if (channelListMode) Icons.Filled.GridView else Icons.Filled.ViewList,
                        contentDescription = if (channelListMode) "Wissel naar programmagids" else "Wissel naar kanalenlijst",
                        onClick = { channelListMode = !channelListMode },
                    )
                    LivePillButton(
                        text = "Nu",
                        icon = Icons.Filled.AccessTime,
                        onClick = {
                            windowOffset = 0
                            selected = null
                        },
                    )
                    LivePillIconButton(
                        icon = Icons.Filled.Refresh,
                        contentDescription = "Zenders en programmagids nu vernieuwen",
                        enabled = providers.isNotEmpty() && !loadingChannels && !loadingGuide,
                        onClick = {
                            forceRefresh = true
                            refreshTick += 1
                        },
                    )
                    LivePillIconButton(
                        icon = Icons.Filled.Folder,
                        contentDescription = "Mijn mappen",
                        selected = showFolders,
                        onClick = { showFolders = !showFolders },
                    )
                    LivePillIconButton(
                        icon = Icons.Filled.VisibilityOff,
                        contentDescription = "Zenders verbergen of tonen",
                        selected = showChannelManager,
                        onClick = { showChannelManager = !showChannelManager },
                    )
                }
            }
        }
        // Apple: de inhoud van Live TV loopt tot 16 van de rand (`channelGrid` 16 horizontaal,
        // 24 onderaan; de gids heeft dezelfde zijmarge).
        Column(Modifier.widthIn(max = 1500.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
            if (providers.isEmpty() && !loadingChannels) {
                VeyraEmptyState(
                    title = "Nog geen IPTV-provider",
                    message = "Voeg een M3U-playlist of Xtream-portal toe om live zenders en de tv-gids te zien. De inloggegevens blijven op deze pc.",
                ) {
                    VeyraButton("Providers beheren", onOpenSettings)
                }
                Spacer(Modifier.height(24.dp))
                return@Column
            }

            if (loadingChannels && channels.isEmpty()) {
                VeyraLoading("Zenders laden…", Modifier.fillMaxWidth().height(160.dp))
                Spacer(Modifier.height(24.dp))
                return@Column
            }

            if (loadedOnce && channels.isEmpty()) {
                VeyraEmptyState(
                    title = "Geen zenders geladen",
                    message = channelMessages.firstOrNull() ?: "De providers gaven geen live zenders terug. Controleer je provider in Instellingen.",
                ) {
                    VeyraButton("Opnieuw proberen", {
                        forceRefresh = true
                        refreshTick += 1
                    })
                    Spacer(Modifier.height(8.dp))
                    VeyraButton("Providers beheren", onOpenSettings)
                }
                Spacer(Modifier.height(24.dp))
                return@Column
            }

            channelMessages.forEach { message ->
                Text(message, color = VeyraColors.red, fontSize = 12.sp)
                Spacer(Modifier.height(3.dp))
            }
            guideMessages.forEach { message ->
                Text(message, color = VeyraColors.amber, fontSize = 12.sp)
                Spacer(Modifier.height(3.dp))
            }
            if (loadingGuide) {
                Text("Tv-gids laden…", color = VeyraColors.faint, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
            }

            VeyraTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Zoek een zender of groep",
                modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
            )
            Spacer(Modifier.height(10.dp))

            // Apple: de categoriekeuze zit achter de categorieknop in de werkbalkrij
            // (`categoryButton` → `showCategories`), niet als losse chipsrij boven de gids.
            if (showCategoryManager) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .veyraCard(radius = 14.dp)
                        .padding(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        filterOptions.forEach { option ->
                            VeyraChip(
                                text = option.title,
                                selected = selectedFilter == option.key,
                                onClick = {
                                    selectedFilter = option.key
                                    selected = null
                                },
                            )
                        }
                    }
                    if (persisted.favoriteChannelIds.size > 1) {
                        Spacer(Modifier.height(12.dp))
                        VeyraButton(text = "Volgorde favorieten aanpassen", prominent = false, onClick = { showFavoriteOrder = true })
                    }
                    if (groups.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text("Verberg categorieën die je niet wilt zien", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            groups.forEach { group ->
                                val entry = channelIndex.firstInGroup(group)
                                val key = entry?.let(::categoryKey)
                                val isHidden = key != null && key in hidden
                                VeyraChip(
                                    text = group,
                                    selected = isHidden,
                                    onClick = {
                                        if (entry != null) store.toggleHiddenCategory(entry.providerId, entry.categoryId ?: group)
                                        if (selectedFilter == "group:$group" && !isHidden) selectedFilter = "all"
                                    },
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("Aangevinkte categorieën zijn verborgen.", color = VeyraColors.faint, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            if (showFolders) {
                FolderBar(
                    store = store,
                    channels = channels,
                    selectedFilter = selectedFilter,
                    onShowFilter = { filter ->
                        selectedFilter = filter
                        selected = null
                    },
                )
                Spacer(Modifier.height(10.dp))
            }

            Spacer(Modifier.height(4.dp))

            selected?.let { selection ->
                ProgrammePanel(
                    selection = selection,
                    now = now,
                    store = store,
                    watched = guide[selection.channel.id].orEmpty(),
                    client = client,
                    onClose = { selected = null },
                    onPlayLive = {
                        selected = null
                        openLive(selection.channel)
                    },
                    onPlayCatchUp = { source ->
                        selected = null
                        openCatchUp(selection.channel, selection.programme, source)
                    },
                )
                Spacer(Modifier.height(12.dp))
            }

            if (channelListMode) {
                // Apple's `channelGrid` (`displayMode == .channels`): zenders als kaarten in
                // kolommen van minstens 320 breed, 14 uit elkaar, met logo, naam, "Favoriet" en
                // een cyaan afspeelpijl.
                if (visibleChannels.isEmpty()) {
                    VeyraEmptyState(
                        title = "Geen zenders in deze selectie",
                        message = when {
                            searchQuery.isNotBlank() -> "Er is geen zender die \"${searchQuery.trim()}\" bevat. Pas je zoekopdracht aan of kies Alle zenders."
                            else -> "Deze categorie of map heeft geen zenders. Kies een andere categorie of voeg zenders toe aan de map."
                        },
                    ) {
                        if (selectedFilter != "all" || searchQuery.isNotBlank()) {
                            VeyraButton("Toon alle zenders", onClick = {
                                selectedFilter = "all"
                                searchQuery = ""
                            })
                        }
                    }
                } else {
                    // Apple's `channelGrid`: `LazyVGrid(adaptive(minimum: 320), spacing: 14)`.
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val gap = 14.dp
                        val columns = ((maxWidth + gap) / (320.dp + gap)).toInt().coerceAtLeast(1)
                        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                            visibleChannels.chunked(columns).forEach { row ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                                    row.forEach { channel ->
                                        ChannelGridCard(
                                            channel = channel,
                                            favorite = channel.id in favoriteSet,
                                            onClick = { openLive(channel) },
                                            onHide = { store.setChannelHidden(channel.id, true) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat(columns - row.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraButton("← 3 uur terug", onClick = { windowOffset -= 1; selected = null })
                VeyraButton("Nu", onClick = { windowOffset = 0; selected = null })
                VeyraButton("3 uur verder →", onClick = { windowOffset += 1; selected = null })
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "${dayText(windowStart)} ${timeText(windowStart)} – ${dayText(windowEnd)} ${timeText(windowEnd)}",
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                )
            }
            Spacer(Modifier.height(10.dp))

            if (visibleChannels.isEmpty()) {
                VeyraEmptyState(
                    title = "Geen zenders in deze selectie",
                    message = when {
                        searchQuery.isNotBlank() -> "Er is geen zender die \"${searchQuery.trim()}\" bevat. Pas je zoekopdracht aan of kies Alle zenders."
                        else -> "Deze categorie of map heeft geen zenders. Kies een andere categorie of voeg zenders toe aan de map."
                    },
                ) {
                    if (selectedFilter != "all" || searchQuery.isNotBlank()) {
                        VeyraButton("Toon alle zenders", onClick = {
                            selectedFilter = "all"
                            searchQuery = ""
                        })
                    }
                }
            } else {
                val shown = visibleChannels.take(MAX_GUIDE_ROWS)
                if (visibleChannels.size > shown.size) {
                    Text(
                        text = "De eerste ${shown.size} van ${visibleChannels.size} zenders staan in de gids. Zoek of kies een categorie om de rest te zien.",
                        color = VeyraColors.faint,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.width(channelColumnWidth)) {
                        Box(Modifier.height(guideHeaderHeight), contentAlignment = Alignment.CenterStart) {
                            Text("ZENDER", color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                        }
                        // Apple's `IPTVChannelHealthStore`: het bolletje volgt of de zender de laatste
                        // keer speelde. Alleen de aanbieders in deze lijst worden gevraagd of ze
                        // antwoorden, hooguit eens per half uur; er gaat nooit een zender open.
                        LaunchedEffect(selectedFilter, shown) {
                            if (selectedFilter == "fav") {
                                shown.distinctBy { it.providerId }.forEach { healthStore.checkProvider(it) }
                            }
                        }
                        shown.forEach { channel ->
                            ChannelGuideCell(
                                channel = channel,
                                favorite = channel.id in favoriteSet,
                                showHealth = selectedFilter == "fav",
                                health = if (selectedFilter == "fav") {
                                    healthStore.status(channel.streamUrl, now = now, from = health)
                                } else {
                                    null
                                },
                                onToggleFavorite = { store.toggleFavoriteChannel(channel.id) },
                                onPlay = { openLive(channel) },
                                onHide = { store.setChannelHidden(channel.id, true) },
                                modifier = Modifier.height(guideRowHeight).fillMaxWidth(),
                            )
                        }
                    }
                    Box(Modifier.weight(1f).horizontalScroll(horizontalScroll)) {
                        Column(Modifier.width(guideTimelineWidth)) {
                            Row(Modifier.height(guideHeaderHeight).fillMaxWidth()) {
                                for (slotIndex in 0 until 6) {
                                    val at = windowStart + slotIndex * GuideLogic.HALF_HOUR_MS
                                    Box(
                                        modifier = Modifier
                                            .width(guideTimelineWidth / 6)
                                            .fillMaxHeight(),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        Text(timeText(at), color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            shown.forEach { channel ->
                                val programmes = guide[channel.id].orEmpty()
                                val slots = GuideLogic.slots(programmes, windowStart, windowEnd)
                                Row(Modifier.height(guideRowHeight).fillMaxWidth()) {
                                    if (programmes.isEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .fillMaxHeight()
                                                .padding(vertical = 3.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color.White.copy(alpha = 0.025f))
                                                .border(0.5.dp, VeyraFrame.quiet, RoundedCornerShape(8.dp)),
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            Text(
                                                text = "Geen gidsinformatie voor deze zender",
                                                color = VeyraColors.faint,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(horizontal = 10.dp),
                                            )
                                        }
                                    } else {
                                        slots.forEach { slot ->
                                            val fraction = (slot.end - slot.start).toFloat() / GuideLogic.WINDOW_MS.toFloat()
                                            val width = guideTimelineWidth * fraction
                                            val programme = slot.programme
                                            GuideSlotCell(
                                                programme = programme,
                                                now = now,
                                                selectedHere = programme != null &&
                                                    selected?.let { it.channel.id == channel.id && it.programme.start == programme.start } == true,
                                                onClick = { if (programme != null) selected = SelectedProgramme(channel, programme) },
                                                modifier = Modifier.width(width).fillMaxHeight(),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (showFavoriteOrder) {
        FavoriteOrderDialog(store = store, channels = channels, onDismiss = { showFavoriteOrder = false })
    }
    if (showChannelManager) {
        LiveChannelManagerDialog(
            store = store,
            channels = channels,
            onDismiss = { showChannelManager = false },
        )
    }
}

/** Eén zenderkaart in Apple's `channelGrid`: logo, naam, optioneel "Favoriet" en een afspeelpijl. */
@Composable
private fun ChannelGridCard(
    channel: IptvChannel,
    favorite: Boolean,
    onClick: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    ContextMenuArea(
        items = { listOf(ContextMenuItem("Zender verbergen", onHide)) },
        enabled = true,
    ) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (hovered) SolidColor(Color.White.copy(alpha = 0.08f)) else VeyraFrame.fill,
                RoundedCornerShape(14.dp),
            )
            .border(1.dp, VeyraColors.cyan.copy(alpha = 0.20f), RoundedCornerShape(14.dp))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        RemoteImage(
            url = channel.logoUrl,
            contentDescription = channel.name,
            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(7.dp)),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = channelTitle(channel),
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (favorite) {
                Text(
                    text = "★ Favoriet",
                    color = VeyraColors.cyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
        Text(text = "▶", color = VeyraColors.cyan, fontSize = 14.sp)
    }
    }
}

/**
 * Apple's `VeyraEPGPillButtonStyle` (LiveTVView.swift): dezelfde glasvulling (`VeyraFrame.fill`),
 * hoek 12, een cyaan kader van 1 op 35% en witte tekst van 14 semivetzwart.
 */
@Composable
private fun LivePillButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(VeyraFrame.fill, shape)
            .border(1.dp, VeyraColors.cyan.copy(alpha = if (selected) 1f else 0.35f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            Text(text = text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** Apple's `VeyraEPGIconButtonStyle`: een ronde knop van 44 met hetzelfde glas en dezelfde cyaan rand. */
@Composable
private fun LivePillIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .background(VeyraFrame.fill, CircleShape)
            .border(1.dp, VeyraColors.cyan.copy(alpha = if (selected) 1f else 0.35f), CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(17.dp))
    }
}

private fun channelPriorityKeys(
    channels: List<IptvChannel>,
    favorites: List<String>,
    recent: List<String>,
): Set<String> {
    val wanted = (recent + favorites).toSet()
    val keys = HashSet<String>()
    channels.filter { it.id in wanted }.forEach { channel ->
        channel.tvgId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }?.let(keys::add)
        keys += IptvRepository.channelGuideKeys(channel)
    }
    return keys
}

@Composable
private fun ChannelGuideCell(
    channel: IptvChannel,
    favorite: Boolean,
    showHealth: Boolean = false,
    health: ChannelHealthStatus? = null,
    onToggleFavorite: () -> Unit,
    onPlay: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    ContextMenuArea(
        items = { listOf(ContextMenuItem("Zender verbergen", onHide)) },
        enabled = true,
    ) {
    Row(
        modifier = modifier
            .padding(end = 8.dp, top = 2.dp, bottom = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (hovered) Color.White.copy(alpha = 0.06f) else Color.Transparent)
            .hoverable(interaction)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = onToggleFavorite),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (favorite) "★" else "☆",
                color = if (favorite) VeyraColors.amber else VeyraColors.faint,
                fontSize = 17.sp,
            )
        }
        RemoteImage(
            url = channel.logoUrl,
            contentDescription = channel.name,
            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(7.dp)),
        )
        Column(Modifier.weight(1f).clickable(onClick = onPlay)) {
            Text(
                text = channelTitle(channel),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = channel.group ?: channel.providerName,
                color = VeyraColors.faint,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showHealth) {
            val dotColor = when (health) {
                ChannelHealthStatus.Online -> VeyraColors.green
                ChannelHealthStatus.Offline -> VeyraColors.red
                ChannelHealthStatus.Unknown, null -> Color.Gray
            }
            val description = when (health) {
                ChannelHealthStatus.Online -> "Zender bereikbaar"
                ChannelHealthStatus.Offline -> "Zender niet bereikbaar"
                ChannelHealthStatus.Unknown, null -> "Zenderstatus onbekend"
            }
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
                    .semantics { contentDescription = description },
            )
        }
        Box(
            modifier = Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onPlay),
            contentAlignment = Alignment.Center,
        ) {
            Text("▶", color = VeyraColors.cyan, fontSize = 12.sp)
        }
    }
    }
}

@Composable
private fun GuideSlotCell(
    programme: IptvProgramme?,
    now: Long,
    selectedHere: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onAir = programme?.isOnAir(now) == true
    val past = programme != null && programme.end <= now
    // Gidsthema (Apple: `IPTVGuideTheme.programmeFill`): Kleurrijk houdt het cyaan, Grijstinten
    // en Zwart gebruiken grijstinten zonder kleur als accent.
    val theme = IptvPlayback.settings.guideTheme
    val background = when (theme) {
        IptvGuideTheme.Colourful -> when {
            selectedHere -> VeyraColors.cyan.copy(alpha = 0.28f)
            onAir -> VeyraColors.cyan.copy(alpha = 0.14f)
            past -> Color.White.copy(alpha = 0.03f)
            else -> Color.White.copy(alpha = 0.055f)
        }
        IptvGuideTheme.Grey -> when {
            selectedHere -> Color.White.copy(alpha = 0.28f)
            onAir -> Color.White.copy(alpha = 0.22f)
            past -> Color.White.copy(alpha = 0.08f)
            else -> Color.White.copy(alpha = 0.16f)
        }
        IptvGuideTheme.Black -> when {
            selectedHere -> Color.White.copy(alpha = 0.20f)
            onAir -> Color.White.copy(alpha = 0.14f)
            past -> Color.White.copy(alpha = 0.03f)
            else -> Color.White.copy(alpha = 0.06f)
        }
    }
    val accent = if (theme == IptvGuideTheme.Colourful) VeyraColors.cyan else Color.White.copy(alpha = 0.85f)
    val border = when {
        selectedHere -> accent
        onAir -> accent.copy(alpha = 0.40f)
        else -> Color.White.copy(alpha = 0.12f)
    }
    Box(
        modifier = modifier
            .padding(end = 1.dp, top = 3.dp, bottom = 3.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .border(if (selectedHere || onAir) 1.dp else 0.5.dp, border, RoundedCornerShape(8.dp))
            .clickable(enabled = programme != null, onClick = onClick),
    ) {
        if (programme == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                Text("—", color = VeyraColors.faint, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp))
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 5.dp)) {
                Text(
                    text = programme.title,
                    color = if (onAir) Color.White else Color.White.copy(alpha = if (past) 0.55f else 0.86f),
                    fontSize = 12.sp,
                    fontWeight = if (onAir) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = "${timeText(programme.start)}–${timeText(programme.end)}",
                        color = VeyraColors.faint,
                        fontSize = 10.sp,
                        maxLines = 1,
                    )
                    if (programme.isRepeat) {
                        Text("HERHALING", color = VeyraColors.amber, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    if (programme.hasEpisodeNumbers) {
                        Text("S%02dE%02d".format(programme.season, programme.episode), color = VeyraColors.secondary, fontSize = 9.sp)
                    }
                }
            }
            if (onAir) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .align(Alignment.BottomStart),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(GuideLogic.progress(programme, now))
                            .fillMaxHeight()
                            .background(accent),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgrammePanel(
    selection: SelectedProgramme,
    now: Long,
    store: IptvStore,
    watched: List<IptvProgramme>,
    client: TmdbClient?,
    onClose: () -> Unit,
    onPlayLive: () -> Unit,
    onPlayCatchUp: (IptvCatchUpSource) -> Unit,
) {
    val channel = selection.channel
    val programme = selection.programme
    val onAir = programme.isOnAir(now)
    val ended = programme.end <= now
    val catchUp = LiveCatchUp.source(channel, programme, now)
    val followed = store.isFollowed(programme.title)
    val seen = LiveEpisodeWatch.isWatched(store.state.watchedAirings.toSet(), channel.id, programme)
    val next = watched.filter { it.start >= programme.end }.minByOrNull { it.start }
    val title = channelTitle(channel)
    val folders = store.state.folders

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .veyraCard(radius = 16.dp)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onAir) VeyraPill("NU", VeyraColors.red) else if (ended) VeyraPill("AFGELOPEN", VeyraColors.faint) else VeyraPill("STRAKS", VeyraColors.cyan)
            if (programme.isRepeat) VeyraPill("HERHALING", VeyraColors.amber)
            if (seen) VeyraPill("GEZIEN", VeyraColors.green)
            Spacer(Modifier.weight(1f))
            VeyraButton("Sluiten", onClose)
        }
        Spacer(Modifier.height(8.dp))
        ProgrammeTitle(programme.title, client)
        if (programme.subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(programme.subtitle, color = VeyraColors.secondary, fontSize = 13.sp)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = listOfNotNull(
                title,
                "${timeText(programme.start)}–${timeText(programme.end)}",
                if (programme.hasEpisodeNumbers) "S%02dE%02d".format(programme.season, programme.episode) else null,
            ).joinToString(" · "),
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
        if (programme.summary.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(programme.summary, color = VeyraColors.secondary, fontSize = 13.sp, lineHeight = 19.sp)
        }
        if (onAir) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.08f))) {
                Box(Modifier.fillMaxWidth(GuideLogic.progress(programme, now)).fillMaxHeight().background(VeyraColors.cyan))
            }
        }
        next?.let {
            Spacer(Modifier.height(8.dp))
            Text("Straks: ${it.title} · ${timeText(it.start)}", color = VeyraColors.faint, fontSize = 12.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onAir) {
                VeyraButton("Kijk live", onPlayLive)
            }
            if (catchUp != null) {
                VeyraButton(if (ended) "Terugkijken" else "Kijk vanaf begin", onClick = { onPlayCatchUp(catchUp) })
            } else if (ended || (onAir && now - programme.start >= LiveCatchUp.WATCH_FROM_START_MINIMUM_MS)) {
                Text("Terugkijken is bij deze zender niet beschikbaar.", color = VeyraColors.faint, fontSize = 12.sp)
            }
            VeyraButton(
                text = if (followed) "Ontvolg ${programme.title}" else "Volg ${programme.title}",
                onClick = { store.toggleFollowedTitle(programme.title) },
            )
        }
        if (folders.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("Zet ${title} in een map", color = VeyraColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                folders.forEach { folder ->
                    VeyraChip(
                        text = folder.title,
                        selected = channel.id in folder.channelIds,
                        onClick = { store.toggleFolderChannel(folder.id, channel.id) },
                    )
                }
            }
        }
    }
}

/**
 * De titel van het gekozen programma: een clearlogo als TMDB er een heeft voor precies deze titel
 * (of de gebruiker er een koos), anders de gewone titeltekst. "Altijd tekst" en "Clearlogo
 * verbergen" houden de titel als tekst (Apple: `VeyraGuideProgrammeTitle`).
 */
@Composable
private fun ProgrammeTitle(title: String, client: TmdbClient?) {
    val showLogo = ArtworkOverrides.showsClearLogo
    var logoUrl by remember(title) { mutableStateOf<String?>(null) }
    LaunchedEffect(title, client, showLogo) {
        logoUrl = if (showLogo && client != null) ProgrammeArt.logoUrl(title, client) else null
    }
    val bitmap = rememberRemoteBitmap(logoUrl)
    if (showLogo && bitmap != null) {
        val titleSize = MaterialTheme.typography.h4.fontSize.value
        Image(
            bitmap = bitmap,
            contentDescription = title,
            modifier = Modifier
                .widthIn(max = (titleSize * 14f).dp)
                .heightIn(max = (titleSize * 1.35f).dp),
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
        )
    } else {
        Text(title, style = MaterialTheme.typography.h4, color = Color.White)
    }
}

/** Eigen mappen: aanmaken, tonen in de gids, verwijderen en de zenders erin ordenen. */
@Composable
private fun FolderBar(
    store: IptvStore,
    channels: List<IptvChannel>,
    selectedFilter: String,
    onShowFilter: (String) -> Unit,
) {
    val state = store.state
    var newTitle by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    val folders = state.folders
    val byId = remember(channels) { channels.associateBy { it.id } }

    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("EIGEN MAPPEN", color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            VeyraTextField(
                value = newTitle,
                onValueChange = { newTitle = it; message = null },
                placeholder = "Nieuwe map (bijvoorbeeld Sport)",
                modifier = Modifier.width(280.dp),
            )
            VeyraButton("Maak map", onClick = {
                val created = store.addFolder(newTitle)
                if (created == null) {
                    message = if (newTitle.isBlank()) {
                        "Vul een naam in voor de map."
                    } else {
                        "Die map bestaat al of je hebt het maximum van ${LiveFolders.MAX_FOLDERS} mappen bereikt."
                    }
                } else {
                    newTitle = ""
                    message = "Map aangemaakt. Open een uitzending van een zender en kies de map om hem toe te voegen."
                    openFolderId = created.id
                }
            })
            message?.let { Text(it, color = VeyraColors.secondary, fontSize = 12.sp) }
        }
        if (folders.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                folders.forEach { folder ->
                    val open = openFolderId == folder.id
                    val category = LiveFolders.categoryId(folder.id)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.035f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(folder.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("${folder.channelIds.count { it in byId }} zenders", color = VeyraColors.faint, fontSize = 11.sp)
                            Spacer(Modifier.weight(1f))
                            VeyraChip(
                                text = "Toon in gids",
                                selected = selectedFilter == category,
                                onClick = { onShowFilter(category) },
                            )
                            VeyraChip(
                                text = if (open) "Klaar" else "Ordenen",
                                selected = open,
                                onClick = { openFolderId = if (open) null else folder.id },
                            )
                            VeyraChip(
                                text = "Verwijderen",
                                selected = false,
                                onClick = {
                                    if (selectedFilter == category) onShowFilter("all")
                                    store.removeFolder(folder.id)
                                    if (open) openFolderId = null
                                },
                            )
                        }
                        if (open) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Zet zenders in deze map via een uitzending in de gids (kies daar de map). Met ‹ en › bepaal je de volgorde; × haalt de zender eruit.",
                                color = VeyraColors.faint,
                                fontSize = 11.sp,
                            )
                            Spacer(Modifier.height(6.dp))
                            if (folder.channelIds.isEmpty()) {
                                Text("Deze map is nog leeg.", color = VeyraColors.secondary, fontSize = 12.sp)
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    folder.channelIds.forEach { id ->
                                        val channel = byId[id] ?: return@forEach
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(Color.White.copy(alpha = 0.07f))
                                                .padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(channelTitle(channel), color = Color.White, fontSize = 12.sp)
                                            Box(Modifier.clickable { store.moveFolderChannel(folder.id, id, -1) }.padding(horizontal = 4.dp)) {
                                                Text("‹", color = VeyraColors.secondary, fontSize = 13.sp)
                                            }
                                            Box(Modifier.clickable { store.moveFolderChannel(folder.id, id, 1) }.padding(horizontal = 4.dp)) {
                                                Text("›", color = VeyraColors.secondary, fontSize = 13.sp)
                                            }
                                            Box(Modifier.clickable { store.toggleFolderChannel(folder.id, id) }.padding(horizontal = 4.dp)) {
                                                Text("×", color = VeyraColors.faint, fontSize = 13.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
