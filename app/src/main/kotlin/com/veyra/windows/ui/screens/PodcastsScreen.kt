package com.veyra.windows.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Slider
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.podcast.Podcast
import com.veyra.windows.data.podcast.PodcastEpisode
import com.veyra.windows.data.podcast.PodcastLibrary
import com.veyra.windows.data.podcast.PodcastOrder
import com.veyra.windows.data.podcast.PodcastPlayer
import com.veyra.windows.data.podcast.PodcastProviderItem
import com.veyra.windows.data.podcast.PodcastRules
import com.veyra.windows.data.podcast.PodcastSearchClient
import com.veyra.windows.data.podcast.PodcastSearchResult
import com.veyra.windows.data.podcast.PodcastStore
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraPill
import com.veyra.windows.ui.VeyraScreenHeader
import com.veyra.windows.ui.VeyraTextField
import com.veyra.windows.ui.rememberRemoteBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PodcastSection(val title: String) {
    Home("Home"),
    Library("Mijn podcasts"),
    Add("Toevoegen"),
    Playing("Nu bezig"),
}

private fun nextOrder(order: PodcastOrder): PodcastOrder = when (order) {
    PodcastOrder.Newest -> PodcastOrder.Oldest
    PodcastOrder.Oldest -> PodcastOrder.Unheard
    PodcastOrder.Unheard -> PodcastOrder.Newest
}

private fun rateLabel(rate: Float): String {
    val text = if (rate % 1f == 0f) rate.toInt().toString()
    else rate.toString().trimEnd('0').trimEnd('.').replace('.', ',')
    return "$text×"
}

@Composable
private fun PodcastArtwork(
    url: String?,
    modifier: Modifier = Modifier,
    iconSize: Dp = 28.dp,
) {
    val bitmap = rememberRemoteBitmap(url)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(VeyraColors.surface),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Headphones,
                contentDescription = null,
                tint = VeyraColors.cyan.copy(alpha = 0.7f),
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * Podcasts (Apple: `VeyraPodcastsHubView` en `VeyraPodcastPages.swift`, Google TV: `PodcastScreens`):
 * verder luisteren, nieuw van jouw podcasts, video- en aanbevolen podcasts, toevoegen met een
 * feedadres of (met de eigen Podcast Index-sleutel) zoeken op naam, en de speler met slaaptimer en
 * wachtrij. Een podcast openen toont alle afleveringen met volgorde, vernieuwen en opzeggen.
 */
@Composable
fun PodcastsScreen(
    store: PodcastStore,
    player: PodcastPlayer,
    search: PodcastSearchClient,
    onOpenSettings: () -> Unit = {},
) {
    val library by store.state.collectAsState()
    var section by remember { mutableStateOf(PodcastSection.Home) }
    var openPodcast by remember { mutableStateOf<Podcast?>(null) }

    Column(Modifier.fillMaxSize().padding(horizontal = ScreenPadding)) {
        Spacer(Modifier.height(ScreenPadding))
        VeyraScreenHeader(
            title = "Podcasts",
            subtitle = "Verder luisteren, nieuw van jouw podcasts, toevoegen en afspelen",
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PodcastSection.entries.forEach { entry ->
                VeyraChip(
                    text = entry.title,
                    selected = section == entry && openPodcast == null,
                    onClick = {
                        openPodcast = null
                        section = entry
                    },
                )
            }
            VeyraChip(
                text = if (search.isAvailable) "Zoeken aan" else "Zoeken niet ingesteld",
                onClick = onOpenSettings,
            )
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val chosen = openPodcast
            if (chosen != null) {
                PodcastDetailView(
                    podcast = chosen,
                    library = library,
                    store = store,
                    player = player,
                    search = search,
                    onBack = { openPodcast = null },
                    onPlay = { episode ->
                        player.play(episode, library.podcast(chosen.id) ?: chosen)
                        openPodcast = null
                        section = PodcastSection.Playing
                    },
                )
            } else {
                when (section) {
                    PodcastSection.Home -> PodcastHome(
                        store = store,
                        player = player,
                        search = search,
                        library = library,
                        onOpenAdd = { section = PodcastSection.Add },
                        onOpenLibrary = { section = PodcastSection.Library },
                        onOpenPodcast = { openPodcast = it },
                        onOpenPlaying = { section = PodcastSection.Playing },
                        onOpenSettings = onOpenSettings,
                    )
                    PodcastSection.Library -> PodcastLibraryView(
                        store = store,
                        player = player,
                        library = library,
                        onOpenPodcast = { openPodcast = it },
                        onOpenAdd = { section = PodcastSection.Add },
                        onOpenPlaying = { section = PodcastSection.Playing },
                    )
                    PodcastSection.Add -> PodcastAddView(
                        store = store,
                        search = search,
                        library = library,
                        onOpenSettings = onOpenSettings,
                    )
                    PodcastSection.Playing -> PodcastPlayingView(
                        store = store,
                        player = player,
                        library = library,
                        onOpenLibrary = { section = PodcastSection.Library },
                    )
                }
            }
            val current = player.now
            if (current != null && section != PodcastSection.Playing && openPodcast == null) {
                PodcastMiniBar(
                    player = player,
                    onOpen = {
                        openPodcast = null
                        section = PodcastSection.Playing
                    },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                )
            }
        }
    }
}

/** De balk onderaan zolang er iets geladen is (Apple: `VeyraPodcastMiniBar`). */
@Composable
fun PodcastMiniBar(
    player: PodcastPlayer,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = player.now ?: return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 820.dp)
            .clip(RoundedCornerShape(14.dp))
            .veyraCard(radius = 14.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f).clickable(onClick = onOpen),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PodcastArtwork(current.episode.artworkUrl ?: current.podcast.artworkUrl, Modifier.size(48.dp), 18.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    current.episode.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    current.podcast.title,
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        VeyraChip(
            text = if (current.playing) "Pauzeer" else "Speel af",
            onClick = { player.togglePlayPause() },
        )
        VeyraChip(text = "Stop", onClick = { player.stop() })
    }
}

@Composable
private fun PodcastEpisodeRow(
    podcast: Podcast,
    episode: PodcastEpisode,
    library: PodcastLibrary,
    store: PodcastStore,
    onPlay: () -> Unit,
    showsPodcastTitle: Boolean = false,
) {
    val heard = library.isHeard(episode, podcast.id)
    val saved = library.progress(podcast.id, episode.id)
    // Een aflevering onder "tot hier beluisterd" toont geen oude voortgang meer.
    val progress = if (heard && saved?.completed != true) null else saved
    val queued = library.queue.any { it.feedId == podcast.id && it.episode.id == episode.id }
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.045f))
            .clickable(onClick = onPlay)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PodcastArtwork(episode.artworkUrl ?: podcast.artworkUrl, Modifier.size(64.dp), 22.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (showsPodcastTitle) {
                Text(
                    podcast.title,
                    color = VeyraColors.cyan,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                episode.title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (episode.isVideo) VeyraPill(text = "Video", color = VeyraColors.cyan)
                val details = PodcastRules.details(episode, progress)
                if (details.isNotEmpty()) {
                    Text(
                        details,
                        color = VeyraColors.secondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (progress != null && !progress.completed && progress.position >= PodcastRules.STARTED_AFTER && progress.fraction > 0f) {
                Box(
                    Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.12f)),
                ) {
                    Box(
                        Modifier.fillMaxWidth(progress.fraction).height(3.dp).background(VeyraColors.cyan),
                    )
                }
            }
        }
        if (heard) {
            Text("Beluisterd", color = VeyraColors.cyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Box {
            VeyraChip(text = "Meer", onClick = { menu = true })
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(onClick = {
                    if (queued) store.dequeue(podcast.id, episode.id) else store.enqueue(episode, podcast.id)
                    menu = false
                }) {
                    Text(if (queued) "Uit de wachtrij" else "Aan de wachtrij toevoegen")
                }
                DropdownMenuItem(onClick = {
                    store.setCompleted(!heard, episode, podcast.id)
                    menu = false
                }) {
                    Text(if (heard) "Markeer als niet beluisterd" else "Markeer als beluisterd")
                }
                if (!heard && (progress?.position ?: 0L) > 0L) {
                    DropdownMenuItem(onClick = {
                        store.resetProgress(episode, podcast.id)
                        menu = false
                    }) {
                        Text("Voortgang wissen")
                    }
                }
                if (episode.published != null) {
                    DropdownMenuItem(onClick = {
                        store.markHeard(episode, podcast.id)
                        menu = false
                    }) {
                        Text("Tot hier als beluisterd markeren")
                    }
                }
            }
        }
    }
}

@Composable
private fun PodcastHome(
    store: PodcastStore,
    player: PodcastPlayer,
    search: PodcastSearchClient,
    library: PodcastLibrary,
    onOpenAdd: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenPodcast: (Podcast) -> Unit,
    onOpenPlaying: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var everythingHeard by remember { mutableStateOf(false) }
    var quickBusy by remember { mutableStateOf(false) }
    var showsAllNew by remember { mutableStateOf(false) }
    var recommended by remember { mutableStateOf<List<PodcastSearchResult>>(emptyList()) }
    var released by remember { mutableStateOf<List<PodcastSearchResult>>(emptyList()) }
    var fromProviders by remember { mutableStateOf<List<PodcastProviderItem>>(emptyList()) }
    var videoFound by remember { mutableStateOf<List<PodcastSearchResult>>(emptyList()) }
    var videoIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var videoChecked by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<PodcastSearchResult?>(null) }
    var chosenItem by remember { mutableStateOf<PodcastProviderItem?>(null) }
    var subscribeBusy by remember { mutableStateOf(false) }

    fun subscribeResult(result: PodcastSearchResult, playing: PodcastEpisode? = null) {
        if (subscribeBusy) return
        subscribeBusy = true
        message = null
        scope.launch {
            try {
                val podcast = store.subscribe(result.feedUrl)
                message = "${podcast.title} staat bij Mijn podcasts."
                chosen = null
                chosenItem = null
                if (playing != null) {
                    player.play(playing, podcast)
                    onOpenPlaying()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "De podcast kon niet worden toegevoegd."
            } finally {
                subscribeBusy = false
            }
        }
    }

    fun quickPlay() {
        if (quickBusy) return
        quickBusy = true
        scope.launch {
            try {
                val found = store.quickPlay()
                if (found == null) {
                    everythingHeard = true
                } else {
                    everythingHeard = false
                    player.play(found.second, found.first)
                    onOpenPlaying()
                }
            } finally {
                quickBusy = false
            }
        }
    }

    LaunchedEffect(library.podcasts.map { it.id }, search.isAvailable) {
        store.refreshNew(false)
        if (search.isAvailable) {
            val categories = PodcastRules.topCategories(library.podcasts)
            recommended = runCatching { search.recommended(categories) }.getOrDefault(emptyList())
            released = runCatching { search.released() }.getOrDefault(emptyList())
            videoFound = runCatching { search.videoPodcasts() }.getOrDefault(emptyList())
            videoIds = runCatching { search.videoIds(recommended + released) }.getOrDefault(emptySet())
            videoChecked = true
        } else {
            recommended = emptyList()
            released = emptyList()
            videoFound = emptyList()
            videoIds = emptySet()
            videoChecked = false
        }
    }

    LaunchedEffect(library.providers, search.isAvailable) {
        fromProviders = if (search.isAvailable && library.providers.isNotEmpty()) {
            runCatching { search.newFromProviders(library.providers) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
    }

    if (library.podcasts.isEmpty() && !search.isAvailable) {
        Column(Modifier.fillMaxWidth()) {
            VeyraEmptyState(
                title = "Nog geen podcasts",
                message = "Voeg een podcast toe met het adres van de feed.",
                modifier = Modifier.widthIn(max = 640.dp),
                action = { VeyraButton(text = "Podcast toevoegen", onClick = onOpenAdd) },
            )
        }
        return
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 86.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!message.isNullOrBlank()) {
                Text(message.orEmpty(), color = VeyraColors.ice, fontSize = 13.sp)
            }
            if (library.podcasts.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    VeyraButton(
                        text = if (everythingHeard) "Alles beluisterd" else "Verder spelen",
                        enabled = !quickBusy,
                        onClick = { quickPlay() },
                    )
                }
            }
            val continueEntries = library.continueListening.take(5)
            if (continueEntries.isNotEmpty()) {
                PodcastHeading("Verder luisteren")
                continueEntries.forEach { entry ->
                    val podcast = library.podcast(entry.feedId)
                    if (podcast != null) {
                        PodcastEpisodeRow(
                            podcast = podcast,
                            episode = entry.episode,
                            library = library,
                            store = store,
                            onPlay = {
                                player.play(entry.episode, podcast)
                                onOpenPlaying()
                            },
                            showsPodcastTitle = true,
                        )
                    }
                }
            }
            if (library.podcasts.isNotEmpty()) {
                PodcastHeading("Nieuw van jouw podcasts")
                if (library.refreshingNew && library.fresh.isEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator(color = VeyraColors.cyan, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                    }
                } else if (library.fresh.isEmpty()) {
                    Text("Niets nieuws in de laatste twee weken.", color = VeyraColors.secondary, fontSize = 13.sp)
                }
                val freshShown = if (showsAllNew) library.fresh else library.fresh.take(8)
                freshShown.forEach { entry ->
                    val podcast = library.podcast(entry.feedId)
                    if (podcast != null) {
                        PodcastEpisodeRow(
                            podcast = podcast,
                            episode = entry.episode,
                            library = library,
                            store = store,
                            onPlay = {
                                player.play(entry.episode, podcast)
                                onOpenPlaying()
                            },
                            showsPodcastTitle = true,
                        )
                    }
                }
                if (library.fresh.size > 8) {
                    VeyraChip(
                        text = if (showsAllNew) "Minder tonen" else "Alles tonen",
                        onClick = { showsAllNew = !showsAllNew },
                    )
                }
            }
            val providerItems = fromProviders.filter { library.podcast(it.show.id) == null }
            if (library.providers.isNotEmpty() && providerItems.isNotEmpty()) {
                PodcastHeading("Nieuw van je aanbieders")
                val shown = if (showsAllNew) providerItems.take(30) else providerItems.take(8)
                shown.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.045f))
                            .clickable { chosenItem = item }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        PodcastArtwork(item.episode.artworkUrl ?: item.show.artworkUrl, Modifier.size(64.dp), 22.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.show.title, color = VeyraColors.cyan, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.episode.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (item.episode.isVideo) VeyraPill(text = "Video", color = VeyraColors.cyan)
                                val details = PodcastRules.details(item.episode, null)
                                if (details.isNotEmpty()) Text(details, color = VeyraColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            val mine = library.podcasts.filter { it.hasVideo }
            val found = search.mixed(videoFound, (recommended + released).filter { it.id in videoIds }, limit = 30)
                .filter { library.podcast(it.id) == null }
            if (mine.isNotEmpty() || found.isNotEmpty() || videoChecked) {
                PodcastHeading("Videopodcasts")
                if (mine.isEmpty() && found.isEmpty()) {
                    Text("Geen videopodcasts gevonden.", color = VeyraColors.secondary, fontSize = 13.sp)
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        mine.forEach { podcast ->
                            PodcastCard(
                                title = podcast.title,
                                artworkUrl = podcast.artworkUrl,
                                isVideo = true,
                                onClick = { onOpenPodcast(podcast) },
                            )
                        }
                        found.forEach { result ->
                            PodcastCard(
                                title = result.title,
                                artworkUrl = result.artworkUrl,
                                isVideo = true,
                                onClick = { chosen = result },
                            )
                        }
                    }
                }
            }
            PodcastDiscoverSection(
                title = "Aanbevolen voor jou",
                results = recommended,
                library = library,
                videoIds = videoIds,
                onPick = { chosen = it },
            )
            PodcastDiscoverSection(
                title = "Net uitgebracht",
                results = released,
                library = library,
                videoIds = videoIds,
                onPick = { chosen = it },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                VeyraChip(
                    text = if (library.refreshingNew) "Vernieuwen…" else "Vernieuwen",
                    enabled = !library.refreshingNew,
                    onClick = { scope.launch { store.refreshNew(true) } },
                )
                if (!search.isAvailable) {
                    Text(
                        "Zoeken op naam kan met je eigen Podcast Index-sleutel (Instellingen > Podcasts).",
                        color = VeyraColors.faint,
                        fontSize = 12.sp,
                    )
                    VeyraChip(text = "Instellingen", onClick = onOpenSettings)
                }
            }
        }
        val pendingResult = chosen
        if (pendingResult != null) {
            PodcastConfirmCard(
                title = pendingResult.title,
                message = "Abonneren op deze podcast?",
                busy = subscribeBusy,
                onPrimary = { subscribeResult(pendingResult) },
                onCancel = { chosen = null },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 86.dp),
            )
        }
        val pendingItem = chosenItem
        if (pendingItem != null) {
            PodcastConfirmCard(
                title = pendingItem.episode.title,
                message = pendingItem.show.title,
                busy = subscribeBusy,
                primaryLabel = "Abonneren en afspelen",
                secondaryLabel = "Abonneren",
                onPrimary = { subscribeResult(pendingItem.show, pendingItem.episode) },
                onSecondary = { subscribeResult(pendingItem.show) },
                onCancel = { chosenItem = null },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 86.dp),
            )
        }
    }
}

@Composable
private fun PodcastHeading(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.h3,
        color = Color.White,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun PodcastCard(
    title: String,
    artworkUrl: String?,
    isVideo: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.width(140.dp).clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box {
            PodcastArtwork(artworkUrl, Modifier.fillMaxWidth().aspectRatio(1f), 44.dp)
            if (isVideo) {
                VeyraPill(text = "Video", color = VeyraColors.cyan, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
            }
        }
        Text(
            title,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PodcastDiscoverSection(
    title: String,
    results: List<PodcastSearchResult>,
    library: PodcastLibrary,
    videoIds: Set<String>,
    onPick: (PodcastSearchResult) -> Unit,
) {
    // Waar je al op geabonneerd bent hoeft niet nog eens voorgesteld te worden.
    val shown = results.filter { library.podcast(it.id) == null }
    if (shown.isEmpty()) return
    PodcastHeading(title)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        shown.forEach { result ->
            PodcastCard(
                title = result.title,
                artworkUrl = result.artworkUrl,
                isVideo = result.id in videoIds,
                onClick = { onPick(result) },
            )
        }
    }
}

@Composable
private fun PodcastConfirmCard(
    title: String,
    message: String,
    busy: Boolean,
    onPrimary: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    primaryLabel: String = "Abonneren",
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 620.dp)
            .clip(RoundedCornerShape(16.dp))
            .veyraCard(radius = 16.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(message, color = VeyraColors.secondary, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraButton(text = primaryLabel, enabled = !busy, onClick = onPrimary)
            if (secondaryLabel != null && onSecondary != null) {
                VeyraChip(text = secondaryLabel, enabled = !busy, onClick = onSecondary)
            }
            VeyraChip(text = "Annuleer", onClick = onCancel)
        }
    }
}

@Composable
private fun PodcastLibraryView(
    store: PodcastStore,
    player: PodcastPlayer,
    library: PodcastLibrary,
    onOpenPodcast: (Podcast) -> Unit,
    onOpenAdd: () -> Unit,
    onOpenPlaying: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var quickBusy by remember { mutableStateOf(false) }
    var quickMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(library.podcasts.map { it.id }) {
        for (podcast in library.podcasts) {
            runCatching { store.episodes(podcast) }
            version++
        }
    }

    if (library.podcasts.isEmpty()) {
        VeyraEmptyState(
            title = "Nog geen podcasts",
            message = "Voeg een podcast toe met het adres van de feed.",
            modifier = Modifier.widthIn(max = 640.dp),
            action = { VeyraButton(text = "Podcast toevoegen", onClick = onOpenAdd) },
        )
        return
    }

    val episodes = remember(library.podcasts, version) { library.podcasts.associate { it.id to store.knownEpisodes(it.id) } }
    val ordered = remember(library, episodes, version) { library.ordered(episodes) }

    Column(Modifier.fillMaxSize()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 12.dp),
        ) {
            VeyraButton(
                text = "Verder spelen",
                enabled = !quickBusy,
                onClick = {
                    if (quickBusy) return@VeyraButton
                    quickBusy = true
                    quickMessage = null
                    scope.launch {
                        try {
                            val found = store.quickPlay()
                            if (found == null) quickMessage = "Alles beluisterd" else {
                                player.play(found.second, found.first)
                                onOpenPlaying()
                            }
                        } finally {
                            quickBusy = false
                        }
                    }
                },
            )
            val message = quickMessage
            if (message != null) Text(message, color = VeyraColors.ice, fontSize = 13.sp)
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
            modifier = Modifier.fillMaxSize().padding(bottom = 86.dp),
        ) {
            gridItems(ordered, key = { it.id }) { podcast ->
                val list = episodes[podcast.id].orEmpty()
                Column(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenPodcast(podcast) },
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box {
                        PodcastArtwork(podcast.artworkUrl, Modifier.fillMaxWidth().aspectRatio(1f), 48.dp)
                        if (podcast.hasVideo) {
                            VeyraPill(text = "Video", color = VeyraColors.cyan, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
                        }
                    }
                    Text(
                        podcast.title,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (list.isNotEmpty()) {
                        val heard = list.count { library.isHeard(it, podcast.id) }
                        val fraction = heard.toFloat() / list.size
                        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f))) {
                            if (fraction > 0f) Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(VeyraColors.cyan))
                        }
                        Text("$heard van ${list.size} beluisterd", color = VeyraColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun PodcastAddView(
    store: PodcastStore,
    search: PodcastSearchClient,
    library: PodcastLibrary,
    onOpenSettings: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var term by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<PodcastSearchResult>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }
    var searchedTerm by remember { mutableStateOf("") }
    var videoIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    fun subscribeInput(input: String) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                val podcast = store.subscribe(input)
                if (input == address.trim()) address = ""
                message = "${podcast.title} staat bij Mijn podcasts."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "De podcast kon niet worden toegevoegd."
            } finally {
                busy = false
            }
        }
    }

    fun find() {
        val wanted = term.trim()
        if (busy || wanted.isEmpty() || !search.isAvailable) return
        busy = true
        message = null
        scope.launch {
            try {
                results = search.search(wanted)
                searched = true
                searchedTerm = wanted
                val found = results
                launch(Dispatchers.IO) {
                    val ids = runCatching { search.videoIds(found) }.getOrDefault(emptySet())
                    withContext(Dispatchers.Main) { videoIds = ids }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                results = emptyList()
                searched = false
                message = "Zoeken lukt nu niet."
            } finally {
                busy = false
            }
        }
    }

    val fixed = search.providers()
    val own = library.providers.filter { name -> fixed.none { it.equals(name, ignoreCase = true) } }
    val providerChoices = own + fixed.filter { library.follows(it) } + fixed.filter { !library.follows(it) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (message != null) {
            Text(message.orEmpty(), color = VeyraColors.ice, fontSize = 13.sp)
        }
        if (search.isAvailable) {
            Text("Zoeken", style = MaterialTheme.typography.h2, color = Color.White)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VeyraTextField(
                    value = term,
                    onValueChange = { term = it.take(80) },
                    placeholder = "Naam of onderwerp",
                    modifier = Modifier.weight(1f).widthIn(max = 420.dp),
                    onSubmit = { find() },
                )
                VeyraButton(text = "Zoek", enabled = !busy && term.isNotBlank(), onClick = { find() })
            }
            Text("Aanbieders", style = MaterialTheme.typography.h4, color = Color.White)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                providerChoices.forEach { name ->
                    VeyraChip(
                        text = if (library.follows(name)) "$name volg je" else name,
                        selected = term == name,
                        enabled = !busy,
                        onClick = {
                            term = name
                            find()
                        },
                    )
                }
            }
            if (searched && results.isNotEmpty() && searchedTerm.isNotEmpty()) {
                val following = library.follows(searchedTerm)
                VeyraChip(
                    text = if (following) "$searchedTerm niet meer volgen" else "$searchedTerm volgen",
                    selected = following,
                    onClick = { store.toggleProvider(searchedTerm) },
                )
            }
            if (searched && results.isEmpty()) {
                Text("Niets gevonden.", color = VeyraColors.ice, fontSize = 13.sp)
            }
            results.forEach { result ->
                val subscribed = library.podcast(result.id) != null
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 820.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.045f))
                        .clickable(enabled = !busy && !subscribed) { subscribeInput(result.feedUrl) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    PodcastArtwork(result.artworkUrl, Modifier.size(64.dp), 22.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(result.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (result.id in videoIds) VeyraPill(text = "Video", color = VeyraColors.cyan)
                        result.author?.takeIf { it.isNotBlank() }?.let { author ->
                            Text(author, color = VeyraColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    VeyraChip(text = if (subscribed) "Geabonneerd" else "Abonneren", selected = subscribed, enabled = !busy && !subscribed, onClick = { subscribeInput(result.feedUrl) })
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Zoeken op naam kan met je eigen Podcast Index-sleutel; zonder sleutel voeg je een feedadres toe.",
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                )
                VeyraChip(text = "Instellingen > Podcasts", onClick = onOpenSettings)
            }
        }
        Text("Podcast toevoegen", style = MaterialTheme.typography.h2, color = Color.White)
        Text(
            "Plak of typ het adres van de RSS-feed. Dat staat meestal op de website van de podcast.",
            color = VeyraColors.secondary,
            fontSize = 13.sp,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            VeyraTextField(
                value = address,
                onValueChange = { address = it.take(1_000) },
                placeholder = "https://…",
                modifier = Modifier.weight(1f).widthIn(max = 520.dp),
                onSubmit = { if (address.isNotBlank()) subscribeInput(address) },
            )
            VeyraButton(
                text = if (busy) "Bezig…" else "Abonneren",
                enabled = !busy && address.isNotBlank(),
                onClick = { subscribeInput(address) },
            )
        }
    }
}

@Composable
private fun PodcastDetailView(
    podcast: Podcast,
    library: PodcastLibrary,
    store: PodcastStore,
    player: PodcastPlayer,
    search: PodcastSearchClient,
    onBack: () -> Unit,
    onPlay: (PodcastEpisode) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val current = library.podcast(podcast.id) ?: podcast
    var episodes by remember { mutableStateOf<List<PodcastEpisode>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var forceTick by remember { mutableIntStateOf(0) }
    var confirmRemove by remember { mutableStateOf(false) }
    var quickBusy by remember { mutableStateOf(false) }
    var quickMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(current.id, forceTick) {
        loading = true
        errorMessage = null
        try {
            episodes = store.episodes(current, force = forceTick > 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorMessage = e.message ?: "De feed is niet bereikbaar."
            if (episodes.isEmpty()) episodes = store.knownEpisodes(current.id)
        } finally {
            loading = false
        }
    }

    val order = library.order(current.id)
    val sortedEpisodes = PodcastRules.sorted(episodes, order) { library.isHeard(it, current.id) }
    val heard = episodes.count { library.isHeard(it, current.id) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VeyraChip(text = "Terug", onClick = onBack)
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PodcastArtwork(current.artworkUrl, Modifier.size(120.dp), 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(current.title, style = MaterialTheme.typography.h2, color = Color.White)
                current.author?.takeIf { it.isNotBlank() }?.let { author ->
                    Text(author, color = VeyraColors.cyan, fontSize = 14.sp)
                }
                if (episodes.any { it.isVideo }) VeyraPill(text = "Video", color = VeyraColors.cyan)
                current.summary?.takeIf { it.isNotBlank() }?.let { summary ->
                    Text(summary, color = VeyraColors.secondary, fontSize = 13.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
                if (episodes.isNotEmpty()) {
                    Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f))) {
                        val fraction = heard.toFloat() / episodes.size
                        if (fraction > 0f) Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(VeyraColors.cyan))
                    }
                    Text("$heard van ${episodes.size} beluisterd", color = VeyraColors.secondary, fontSize = 12.sp)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VeyraButton(
                text = "Verder spelen",
                enabled = !quickBusy,
                onClick = {
                    if (quickBusy) return@VeyraButton
                    quickBusy = true
                    quickMessage = null
                    scope.launch {
                        try {
                            val found = store.quickPlay(current.id)
                            if (found == null) quickMessage = "Alles beluisterd" else onPlay(found.second)
                        } finally {
                            quickBusy = false
                        }
                    }
                },
            )
            VeyraChip(text = order.title, onClick = { store.setOrder(nextOrder(order), current.id) })
            if (search.isAvailable) {
                current.author?.takeIf { it.isNotBlank() }?.let { author ->
                    val following = library.follows(author)
                    VeyraChip(
                        text = if (following) "$author niet meer volgen" else "$author volgen",
                        selected = following,
                        onClick = { store.toggleProvider(author) },
                    )
                }
            }
            VeyraChip(text = "Vernieuwen", onClick = { forceTick += 1 })
            VeyraChip(text = "Opzeggen", onClick = { confirmRemove = true })
        }
        if (quickMessage != null) {
            Text(quickMessage.orEmpty(), color = VeyraColors.ice, fontSize = 13.sp)
        }
        if (confirmRemove) {
            Column(
                modifier = Modifier.widthIn(max = 620.dp).clip(RoundedCornerShape(14.dp)).veyraCard(radius = 14.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Abonnement opzeggen?", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("Je luistervoortgang van deze podcast wordt ook gewist.", color = VeyraColors.secondary, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    VeyraButton(
                        text = "Opzeggen",
                        onClick = {
                            if (player.now?.podcast?.id == current.id) player.stop()
                            store.unsubscribe(current)
                            onBack()
                        },
                    )
                    VeyraChip(text = "Annuleer", onClick = { confirmRemove = false })
                }
            }
        }
        if (loading && episodes.isEmpty()) {
            Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(color = VeyraColors.cyan, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
            }
        }
        if (!errorMessage.isNullOrBlank()) {
            Text(errorMessage.orEmpty(), color = VeyraColors.ice, fontSize = 13.sp)
        }
        sortedEpisodes.forEach { episode ->
            PodcastEpisodeRow(
                podcast = current,
                episode = episode,
                library = library,
                store = store,
                onPlay = { onPlay(episode) },
            )
        }
    }
}

@Composable
private fun PodcastPlayingView(
    store: PodcastStore,
    player: PodcastPlayer,
    library: PodcastLibrary,
    onOpenLibrary: () -> Unit,
) {
    val current = player.now
    if (current == null) {
        Column(Modifier.fillMaxWidth()) {
            VeyraEmptyState(
                title = "Er speelt niets",
                message = "Kies een aflevering bij Mijn podcasts.",
                modifier = Modifier.widthIn(max = 640.dp),
                action = { VeyraButton(text = "Naar Mijn podcasts", onClick = onOpenLibrary) },
            )
        }
        return
    }
    var dragged by remember(current.episode.id) { mutableStateOf<Float?>(null) }
    val duration = maxOf(current.duration, 1L)

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .widthIn(max = 820.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val frame = player.frame
                if (frame != null) {
                    Image(
                        bitmap = frame,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(16.dp)).background(Color.Black),
                    )
                } else {
                    PodcastArtwork(current.episode.artworkUrl ?: current.podcast.artworkUrl, Modifier.size(220.dp), 64.dp)
                }
                Text(
                    current.episode.title,
                    style = MaterialTheme.typography.h2,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Text(current.podcast.title, color = VeyraColors.cyan, fontSize = 14.sp)
                if (!current.error.isNullOrBlank()) {
                    Text(current.error.orEmpty(), color = VeyraColors.ice, fontSize = 13.sp, textAlign = TextAlign.Center)
                }
                Slider(
                    value = (dragged ?: current.position.toFloat()).coerceIn(0f, duration.toFloat()),
                    onValueChange = { dragged = it },
                    onValueChangeFinished = {
                        dragged?.let { player.seekTo(it.toLong()) }
                        dragged = null
                    },
                    valueRange = 0f..duration.toFloat(),
                    modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(PodcastRules.clock(current.position), color = VeyraColors.secondary, fontSize = 12.sp)
                    Text(PodcastRules.clock(current.duration), color = VeyraColors.secondary, fontSize = 12.sp)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    VeyraChip(text = rateLabel(player.rate), onClick = { player.cycleRate() })
                    VeyraChip(text = "15 seconden terug", onClick = { player.skip(-PodcastPlayer.SKIP_BACK.toLong()) })
                    if (current.loading) {
                        Row(Modifier.size(width = 96.dp, height = 40.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = VeyraColors.cyan, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                        }
                    } else {
                        VeyraButton(text = if (current.playing) "Pauzeer" else "Speel af", onClick = { player.togglePlayPause() })
                    }
                    VeyraChip(text = "30 seconden vooruit", onClick = { player.skip(PodcastPlayer.SKIP_FORWARD.toLong()) })
                    VeyraChip(text = "Stop", onClick = { player.stop() })
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VeyraChip(text = "Volgende", onClick = { player.playNext() })
                    VeyraChip(text = player.sleep.title, selected = player.sleep != com.veyra.windows.data.podcast.PodcastSleep.OFF, onClick = { player.cycleSleep() })
                    VeyraChip(
                        text = if (library.autoplay) "Automatisch doorspelen: aan" else "Automatisch doorspelen: uit",
                        selected = library.autoplay,
                        onClick = { store.setAutoplay(!library.autoplay) },
                    )
                }
            }
            val started = library.continueListening.filterNot {
                it.feedId == current.podcast.id && it.episode.id == current.episode.id
            }.take(10)
            if (started.isNotEmpty()) {
                PodcastHeading("Verder luisteren")
                started.forEach { entry ->
                    val podcast = library.podcast(entry.feedId)
                    if (podcast != null) {
                        PodcastEpisodeRow(
                            podcast = podcast,
                            episode = entry.episode,
                            library = library,
                            store = store,
                            onPlay = { player.play(entry.episode, podcast) },
                            showsPodcastTitle = true,
                        )
                    }
                }
            }
            if (library.queue.isNotEmpty()) {
                PodcastHeading("Wachtrij")
                library.queue.forEach { entry ->
                    val podcast = library.podcast(entry.feedId)
                    if (podcast != null) {
                        PodcastEpisodeRow(
                            podcast = podcast,
                            episode = entry.episode,
                            library = library,
                            store = store,
                            onPlay = { player.play(entry.episode, podcast) },
                            showsPodcastTitle = true,
                        )
                    }
                }
            }
        }
    }
}
