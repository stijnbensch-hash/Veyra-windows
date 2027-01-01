package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyItems
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MusicVideo
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.musicvideo.MusicVideo
import com.veyra.windows.data.musicvideo.MusicVideoAddRule
import com.veyra.windows.data.musicvideo.MusicVideoArtist
import com.veyra.windows.data.musicvideo.MusicVideoArtistRoute
import com.veyra.windows.data.musicvideo.MusicVideoBadgeRule
import com.veyra.windows.data.musicvideo.MusicVideoFavorites
import com.veyra.windows.data.musicvideo.MusicVideoFilterRule
import com.veyra.windows.data.musicvideo.MusicVideoList
import com.veyra.windows.data.musicvideo.MusicVideoListRule
import com.veyra.windows.data.musicvideo.MusicVideoPlayer
import com.veyra.windows.data.musicvideo.MusicVideoSearchRule
import com.veyra.windows.data.musicvideo.MusicVideoSearchSectionRule
import com.veyra.windows.data.musicvideo.MusicVideoSort
import com.veyra.windows.data.musicvideo.MusicVideoSortRule
import com.veyra.windows.data.musicvideo.MusicVideoState
import com.veyra.windows.data.musicvideo.MusicVideoStore
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraPill
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private enum class MusicVideoTab(val label: String, val icon: ImageVector) {
    Discover("Ontdek", Icons.Filled.Explore),
    Lists("Lijsten", Icons.Filled.FormatListBulleted),
    Search("Zoeken", Icons.Filled.Search),
}

private fun MusicVideoList.isSystemList(): Boolean =
    id == MusicVideoListRule.LIBRARY_KEY || id == MusicVideoListRule.FAVORITES_KEY

/**
 * Een clip uit een privéverborgen mediaserver of met een privéverborgen titel hoort niet in beeld,
 * ook niet als hij in een gedeelde Kronix-lijst of -wachtrij staat.
 */
private fun musicVideoVisible(video: MusicVideo, privacy: PrivacyGate?): Boolean {
    if (privacy == null) return true
    if (privacy.isTitleHidden(video.title)) return false
    val server = video.libraryAccountId
    return server.isNullOrEmpty() || !privacy.isServerHidden(server)
}

/**
 * Muziekvideo's (Reeks 13): de spiegel van Apple's `MusicVideoView` en Google TV's `MusicVideoScreens`.
 *
 * Drie gezichten: Ontdek (wat er nu populair is, eigen clips, artiesten, lijsten), Lijsten (een lijst met
 * sorteren, decennium- en letterfilter, afspelen en shuffelen) en Zoeken. Elke kaart heeft hetzelfde
 * contextmenu: afspelen, in de wachtrij, favoriet, in de bibliotheek, aan een lijst toevoegen, artiest openen
 * en -- binnen een lijst -- uit de lijst halen.
 */
@Composable
fun MusicVideosScreen(
    store: MusicVideoStore,
    player: MusicVideoPlayer,
    accounts: List<MediaServerAccount>,
    privacy: PrivacyGate? = null,
) {
    val state by store.state.collectAsState()
    val serverAccounts: List<MediaServerAccount> = accounts
    val scope = rememberCoroutineScope()

    var tab by remember { mutableStateOf(MusicVideoTab.Discover) }
    var openListId by remember { mutableStateOf<String?>(null) }
    var artistRoute by remember { mutableStateOf<MusicVideoArtistRoute?>(null) }
    var addTarget by remember { mutableStateOf<MusicVideo?>(null) }

    LaunchedEffect(serverAccounts) { store.refresh(serverAccounts) }

    fun visible(video: MusicVideo): Boolean = musicVideoVisible(video, privacy)

    val popular = state.popular.filter(::visible)
    val own = state.own.filter(::visible)
    val results = state.results?.filter(::visible)

    val held: List<MusicVideoSearchSectionRule.Held> = remember(state.lists) {
        state.lists.flatMap { list ->
            val isLibrary = list.id == MusicVideoListRule.LIBRARY_KEY
            list.contentIds.map { id ->
                MusicVideoSearchSectionRule.Held(
                    contentId = id,
                    listName = if (isLibrary) "In je bibliotheek" else list.name,
                    isLibrary = isLibrary,
                )
            }
        }
    }

    val privacyLocked = privacy?.isLocked
    val privacyState = privacy?.store?.state
    val artistChips: List<Pair<String, MusicVideo>> = remember(own, state.lists, privacyLocked, privacyState) {
        val seen = LinkedHashMap<String, MusicVideo>()
        fun add(video: MusicVideo) {
            val key = MusicVideoSearchRule.normalize(video.artist)
            if (key.isEmpty() || key in seen) return
            seen[key] = video
        }
        own.forEach(::add)
        state.lists.filterNot { it.isSystemList() }.forEach { list ->
            list.videos().filter(::visible).forEach(::add)
        }
        seen.entries.map { it.key to it.value }.sortedBy { it.first }
    }

    val currentArtist = artistRoute
    val currentListId = openListId

    Box(Modifier.fillMaxSize()) {
        when {
            currentArtist != null -> ArtistDetail(
                route = currentArtist,
                store = store,
                player = player,
                accounts = serverAccounts,
                privacy = privacy,
                onBack = { artistRoute = null },
                onAddToList = { addTarget = it },
            )

            currentListId != null -> {
                val list = state.list(currentListId)
                if (list == null) {
                    LaunchedEffect(currentListId) { openListId = null }
                } else {
                    ListDetail(
                        list = list,
                        state = state,
                        store = store,
                        player = player,
                        privacy = privacy,
                        onBack = { openListId = null },
                        onAddToList = { addTarget = it },
                        onOpenArtist = { video ->
                            MusicVideoSearchSectionRule.artistRoute(video)?.let { artistRoute = it }
                        },
                    )
                }
            }

            else -> Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 18.dp)) {
                // Apple's `VeyraMusicLibraryPage`: muzieknoot-icoon en "Muziekvideo's" 38 bold
                // rond, daaronder de tabs als pillen van 15 semivetzwart (gekozen: cyaan met
                // donker label, anders cyaan 16% met cyaan kader).
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.MusicVideo,
                        contentDescription = null,
                        tint = VeyraColors.cyan,
                        modifier = Modifier.size(34.dp),
                    )
                    Text(
                        text = "Muziekvideo's",
                        color = Color.White,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MusicVideoTab.entries.forEach { entry ->
                        val selected = tab == entry
                        val shape = RoundedCornerShape(50)
                        Row(
                            modifier = Modifier
                                .clip(shape)
                                .background(
                                    if (selected) VeyraColors.cyan else VeyraColors.cyan.copy(alpha = 0.16f),
                                    shape,
                                )
                                .border(1.dp, VeyraColors.cyan.copy(alpha = 0.5f), shape)
                                .clickable {
                                    tab = entry
                                    if (entry != MusicVideoTab.Search) store.clearSearch()
                                }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            val tint = if (selected) VeyraColors.background else Color.White
                            Icon(
                                imageVector = entry.icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = entry.label,
                                color = tint,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                when (tab) {
                    MusicVideoTab.Discover -> DiscoverTab(
                        state = state,
                        popular = popular,
                        own = own,
                        lists = state.lists,
                        artistChips = artistChips,
                        held = held,
                        store = store,
                        player = player,
                        scope = scope,
                        serverAccounts = serverAccounts,
                        onOpenList = { openListId = it },
                        onOpenArtist = { video ->
                            MusicVideoSearchSectionRule.artistRoute(video)?.let { artistRoute = it }
                        },
                        onAddToList = { addTarget = it },
                    )

                    MusicVideoTab.Lists -> ListsTab(
                        lists = state.lists,
                        store = store,
                        onOpenList = { openListId = it },
                    )

                    MusicVideoTab.Search -> SearchTab(
                        state = state,
                        results = results,
                        held = held,
                        store = store,
                        player = player,
                        scope = scope,
                        accounts = serverAccounts,
                        onAddToList = { addTarget = it },
                        onOpenArtist = { artistRoute = it },
                    )
                }
            }
        }

        val target = addTarget
        if (target != null) {
            AddToListDialog(
                video = target,
                sources = store.listSources(),
                onDismiss = { addTarget = null },
                onAdd = { list ->
                    store.addToList(target, list)
                    addTarget = null
                },
                onCreate = { name ->
                    if (store.createAndAdd(name, target)) addTarget = null
                },
            )
        }
    }
}

@Composable
private fun DiscoverTab(
    state: MusicVideoState,
    popular: List<MusicVideo>,
    own: List<MusicVideo>,
    lists: List<MusicVideoList>,
    artistChips: List<Pair<String, MusicVideo>>,
    held: List<MusicVideoSearchSectionRule.Held>,
    serverAccounts: List<MediaServerAccount>,
    store: MusicVideoStore,
    player: MusicVideoPlayer,
    scope: CoroutineScope,
    onOpenList: (String) -> Unit,
    onOpenArtist: (MusicVideo) -> Unit,
    onAddToList: (MusicVideo) -> Unit,
) {
    val userLists = lists.filterNot { it.isSystemList() }
    if (state.loading && popular.isEmpty() && own.isEmpty()) {
        VeyraLoading("Muziekvideo's laden…")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(180.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        if (state.error != null && popular.isEmpty() && own.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                VeyraEmptyState(
                    title = "Geen muziekvideo's geladen",
                    message = state.error ?: "De catalogus is nu niet bereikbaar.",
                    action = {
                        VeyraButton("Opnieuw", onClick = {
                            // Opnieuw na een fout moet ook de eigen bibliotheek (Jellyfin/Emby/Trellis) meenemen,
                            // anders bleef die leeg tot een herstart.
                            scope.launch { store.refresh(serverAccounts, force = true) }
                        })
                    },
                )
            }
        }

        if (popular.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    VeyraSectionTitle("Populair")
                    Text(
                        "Top muziekvideo's van Apple Music.",
                        color = VeyraColors.secondary,
                        fontSize = 13.sp,
                    )
                }
            }
            items(popular, key = { "pop-${it.id}" }) { video ->
                VideoCard(
                    video = video,
                    held = held,
                    plays = state.plays[video.contentId] ?: 0,
                    onClick = { player.play(popular, popular.indexOf(video)) },
                    actions = actionsFor(
                        video = video,
                        store = store,
                        player = player,
                        onAddToList = onAddToList,
                        onOpenArtist = { onOpenArtist(video) },
                        onRemove = null,
                    ),
                )
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            VeyraSectionTitle("Uit je eigen bibliotheek")
        }
        if (own.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Geen muziekvideo's gevonden op je mediaservers. Voeg een Jellyfin-, Emby- of Trellis-server toe om je eigen clips hier te zien.",
                    color = VeyraColors.secondary,
                    fontSize = 14.sp,
                )
            }
        } else {
            items(own, key = { "own-${it.id}" }) { video ->
                VideoCard(
                    video = video,
                    held = held,
                    plays = state.plays[video.contentId] ?: 0,
                    onClick = { player.play(own, own.indexOf(video)) },
                    actions = actionsFor(
                        video = video,
                        store = store,
                        player = player,
                        onAddToList = onAddToList,
                        onOpenArtist = { onOpenArtist(video) },
                        onRemove = null,
                    ),
                )
            }
        }

        if (artistChips.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    VeyraSectionTitle("Artiesten")
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        artistChips.forEach { (_, sample) ->
                            ArtistChip(name = sample.artist, onClick = { onOpenArtist(sample) })
                        }
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            VeyraSectionTitle("Jouw lijsten")
        }
        if (userLists.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Nog geen eigen lijsten. Maak er een aan onder Lijsten, of voeg een clip toe uit Zoeken.",
                    color = VeyraColors.secondary,
                    fontSize = 14.sp,
                )
            }
        } else {
            items(userLists, key = { "list-${it.id}" }) { list ->
                ListCard(list = list, onClick = { onOpenList(list.id) })
            }
        }
    }
}

private fun actionsFor(
    video: MusicVideo,
    store: MusicVideoStore,
    player: MusicVideoPlayer,
    onAddToList: (MusicVideo) -> Unit,
    onOpenArtist: (() -> Unit)?,
    onRemove: (() -> Unit)?,
): List<Pair<String, () -> Unit>> = buildList {
    add("Speel nu" to { player.playOne(video) })
    add("In de wachtrij" to { player.append(video) })
    if (video.isCatalog) {
        add("Toevoegen aan lijst…" to { onAddToList(video) })
    }
    if (video.artist.isNotBlank() && onOpenArtist != null) add("Artiest openen" to onOpenArtist)
    if (onRemove != null) add("Uit deze lijst" to onRemove)
}

@Composable
private fun VideoCard(
    video: MusicVideo,
    held: List<MusicVideoSearchSectionRule.Held>,
    plays: Int,
    onClick: () -> Unit,
    actions: List<Pair<String, () -> Unit>>,
) {
    var menuOpen by remember(video.id) { mutableStateOf(false) }
    val mark = MusicVideoFavorites.mark(false, plays)
    val place = MusicVideoSearchSectionRule.membership(video.contentId, held)
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .veyraCard(radius = 14.dp)
                .clickable(onClick = onClick),
        ) {
            // De hoes is vierkant; 16:9 toont hem in zijn geheel, gecentreerd op de donkere kaart
            // (Apple: `VeyraMusicVideoTile`, W1589).
            RemoteImage(
                url = video.artworkUrl,
                contentDescription = video.title,
                headers = video.artworkHeaders,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                        ),
                    ),
            )
            Row(
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                MusicVideoBadgeRule.badges(video).take(2).forEach { badge ->
                    VeyraPill(text = badge, color = VeyraColors.cyan)
                }
                if (mark != null) {
                    VeyraPill(text = mark, color = Color.White)
                }
            }
            Box(modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable { menuOpen = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("⋯", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    actions.forEach { (label, action) ->
                        DropdownMenuItem(onClick = {
                            menuOpen = false
                            action()
                        }) {
                            Text(label, color = Color.White, fontSize = 13.sp)
                        }
                    }
                }
            }
            Column(modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                Text(
                    text = video.title,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = video.subtitle
                if (!sub.isNullOrBlank()) {
                    Text(
                        text = sub,
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        if (!place.isNullOrBlank()) {
            Text(
                text = "In: $place",
                color = VeyraColors.secondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ArtistChip(name: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .veyraCard(radius = 50.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Filled.MusicNote, contentDescription = null, tint = VeyraColors.cyan, modifier = Modifier.size(16.dp))
        Text(name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ListCard(list: MusicVideoList, onClick: () -> Unit) {
    val count = list.contentIds.size
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .veyraCard(radius = 14.dp)
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Text("LIJST", color = VeyraColors.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            text = list.name,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (count == 1) "1 clip" else "$count clips",
            color = VeyraColors.secondary,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun ListsTab(
    lists: List<MusicVideoList>,
    store: MusicVideoStore,
    onOpenList: (String) -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    val userLists = lists.filterNot { it.isSystemList() }
    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraSectionTitle("Jouw lijsten")
            Spacer(Modifier.width(8.dp))
            VeyraButton("Nieuwe lijst", onClick = { creating = true })
        }
        if (userLists.isEmpty()) {
            VeyraEmptyState(
                title = "Nog geen lijsten",
                message = "Een lijst bundelt clips die je samen wilt kijken, zoals 'Roadtrip' of 'Top 1990s'.",
                action = { VeyraButton("Nieuwe lijst", onClick = { creating = true }) },
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(220.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
            ) {
                items(userLists, key = { it.id }) { list ->
                    ListCard(list = list, onClick = { onOpenList(list.id) })
                }
            }
        }
    }
    if (creating) {
        NameListDialog(
            title = "Nieuwe lijst",
            confirm = "Aanmaken",
            onDismiss = { creating = false },
            onConfirm = { name ->
                creating = false
                onOpenList(store.createList(name).id)
            },
        )
    }
}

@Composable
private fun NameListDialog(
    title: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(420.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(VeyraFrame.panelFill)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                .padding(22.dp),
        ) {
            Text(title, style = MaterialTheme.typography.h4, color = Color.White)
            Spacer(Modifier.height(14.dp))
            VeyraTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "Naam van de lijst",
                modifier = Modifier.fillMaxWidth(),
                onSubmit = { if (name.isNotBlank()) onConfirm(name) },
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VeyraButton("Annuleren", onClick = onDismiss)
                VeyraButton(
                    text = confirm,
                    onClick = { onConfirm(name) },
                    enabled = name.isNotBlank(),
                )
            }
        }
    }
}

@Composable
private fun ListDetail(
    list: MusicVideoList,
    state: MusicVideoState,
    store: MusicVideoStore,
    player: MusicVideoPlayer,
    privacy: PrivacyGate?,
    onBack: () -> Unit,
    onAddToList: (MusicVideo) -> Unit,
    onOpenArtist: (MusicVideo) -> Unit,
) {
    var sort by remember(list.id) { mutableStateOf(MusicVideoSort.TitleAsc) }
    var field by remember(list.id) { mutableStateOf(MusicVideoListRule.SectionField.TITLE) }
    var decade by remember(list.id) { mutableStateOf<Int?>(null) }
    var letter by remember(list.id) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(list.id) { mutableStateOf(false) }

    fun visible(video: MusicVideo): Boolean = musicVideoVisible(video, privacy)

    val all = list.videos().filter(::visible)
    val filtered = MusicVideoFilterRule.filtered(all, decade, letter, field)
    val addedAt = remember(list) { list.entries.associate { it.contentId to it.addedAt } }
    val sorted = MusicVideoSortRule.sorted(filtered, sort, state.plays, addedAt)
    val decades = remember(all) { MusicVideoFilterRule.decades(all) }
    val letters = remember(all, field, decade) {
        val inDecade = MusicVideoFilterRule.filtered(all, decade, null, field)
        MusicVideoListRule.sections(inDecade, field).map { it.first }
    }
    val held: List<MusicVideoSearchSectionRule.Held> = remember(state.lists) {
        state.lists.flatMap { other ->
            val isLibrary = other.id == MusicVideoListRule.LIBRARY_KEY
            other.contentIds.map { id ->
                MusicVideoSearchSectionRule.Held(id, if (isLibrary) "In je bibliotheek" else other.name, isLibrary)
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 26.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VeyraBackButton(onClick = onBack)
            Column(Modifier.weight(1f)) {
                Text(list.name, style = MaterialTheme.typography.h2, color = Color.White)
                Text(
                    if (all.size == 1) "1 clip" else "${all.size} clips",
                    color = VeyraColors.secondary,
                    fontSize = 13.sp,
                )
            }
            VeyraButton(
                text = "Speel alles",
                onClick = { if (sorted.isNotEmpty()) player.play(sorted, 0) },
                enabled = sorted.isNotEmpty(),
            )
            VeyraButton(
                text = "Shuffle",
                onClick = { if (sorted.isNotEmpty()) player.play(sorted, 0, shuffle = true) },
                enabled = sorted.isNotEmpty(),
            )
            if (!list.isSystemList()) {
                VeyraButton("Verwijderen", onClick = { confirmDelete = true })
            }
        }

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MusicVideoSort.entries.forEach { option ->
                FilterChip(
                    label = option.title,
                    selected = sort == option,
                    onClick = { sort = option },
                )
            }
            Spacer(Modifier.width(8.dp))
            MusicVideoListRule.SectionField.entries.forEach { option ->
                FilterChip(
                    label = if (option == MusicVideoListRule.SectionField.ARTIST) "Op artiest" else "Op titel",
                    selected = field == option,
                    onClick = {
                        field = option
                        letter = null
                    },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (decades.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(label = "Alle jaren", selected = decade == null, onClick = {
                    decade = null
                    letter = null
                })
                decades.forEach { year ->
                    FilterChip(
                        label = if (year == 0) "Zonder jaar" else year.toString(),
                        selected = decade == year,
                        onClick = {
                            decade = if (decade == year) null else year
                            letter = null
                        },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (letters.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(label = "Alle letters", selected = letter == null, onClick = { letter = null })
                letters.forEach { key ->
                    FilterChip(label = key, selected = letter == key, onClick = {
                        letter = if (letter == key) null else key
                    })
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        if (all.isEmpty()) {
            VeyraEmptyState(
                title = "Deze lijst is leeg",
                message = "Open een clip in Zoeken of Ontdek en kies 'Toevoegen aan lijst…' in het menu.",
            )
        } else if (sorted.isEmpty()) {
            VeyraEmptyState(
                title = "Geen clips met deze filter",
                message = "Kies een ander jaar of een andere letter.",
                action = {
                    VeyraButton("Filters wissen", onClick = {
                        decade = null
                        letter = null
                    })
                },
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(180.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
            ) {
                items(sorted, key = { it.id }) { video ->
                    val index = sorted.indexOf(video)
                    VideoCard(
                        video = video,
                            held = held,
                        plays = state.plays[video.contentId] ?: 0,
                        onClick = { player.play(sorted, index) },
                        actions = actionsFor(
                            video = video,
                            store = store,
                            player = player,
                            onAddToList = onAddToList,
                            onOpenArtist = { onOpenArtist(video) },
                            onRemove = {
                                if (!list.isSystemList()) store.removeFromList(video.contentId, list.id)
                            },
                        ),
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        Dialog(onDismissRequest = { confirmDelete = false }) {
            Column(
                modifier = Modifier
                    .width(420.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(VeyraFrame.panelFill)
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                    .padding(22.dp),
            ) {
                Text("Lijst verwijderen?", style = MaterialTheme.typography.h4, color = Color.White)
                Spacer(Modifier.height(8.dp))
                Text(
                    "'${list.name}' wordt verwijderd. De clips zelf blijven bestaan.",
                    color = VeyraColors.secondary,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    VeyraButton("Annuleren", onClick = { confirmDelete = false })
                    VeyraButton("Verwijderen", onClick = {
                        confirmDelete = false
                        store.deleteList(list.id)
                        onBack()
                    })
                }
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val background = if (selected) VeyraColors.cyan.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.06f)
    val color = if (selected) VeyraColors.cyan else Color.White.copy(alpha = 0.82f)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .border(1.dp, if (selected) VeyraColors.cyan.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(label, color = color, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun SearchTab(
    state: MusicVideoState,
    results: List<MusicVideo>?,
    held: List<MusicVideoSearchSectionRule.Held>,
    store: MusicVideoStore,
    player: MusicVideoPlayer,
    scope: CoroutineScope,
    accounts: List<MediaServerAccount>,
    onAddToList: (MusicVideo) -> Unit,
    onOpenArtist: (MusicVideoArtistRoute) -> Unit,
) {
    var query by remember { mutableStateOf(state.searchTerm) }
    var lastTerm by remember { mutableStateOf(state.searchTerm) }
    fun runSearch(term: String) {
        val clean = term.trim()
        if (!MusicVideoSearchSectionRule.canSearch(clean)) return
        lastTerm = clean
        scope.launch { store.search(clean, accounts) }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VeyraTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Zoek een clip of artiest",
                modifier = Modifier.weight(1f),
                onSubmit = { runSearch(query) },
            )
            VeyraButton(
                text = if (state.searching) "Zoeken…" else "Zoeken",
                onClick = { runSearch(query) },
                enabled = query.isNotBlank() && !state.searching,
            )
        }
        Spacer(Modifier.height(16.dp))
        when {
            state.searching -> VeyraLoading("Zoeken…")
            state.error != null && results == null -> VeyraEmptyState(
                title = "Zoeken mislukt",
                message = state.error,
                action = {
                    VeyraButton("Opnieuw", onClick = { runSearch(lastTerm.ifBlank { query }) })
                },
            )
            results == null -> VeyraEmptyState(
                title = "Zoek een muziekvideo",
                message = "Typ een titel of artiest. Resultaten komen uit de Apple-catalogus en je eigen bibliotheek.",
            )
            results.isEmpty() -> VeyraEmptyState(
                title = "Niets gevonden",
                message = "Geen muziekvideo's voor '${state.searchTerm}'. Probeer een andere titel of artiest.",
            )
            else -> {
                val sections = MusicVideoListRule.sections(results, MusicVideoListRule.SectionField.TITLE)
                if (sections.isEmpty()) {
                    VeyraEmptyState(title = "Niets gevonden", message = "Probeer een andere zoekterm.")
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(180.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        contentPadding = PaddingValues(bottom = 28.dp),
                    ) {
                        sections.forEach { (key, videos) ->
                            item(span = { GridItemSpan(maxLineSpan) }, key = "sec-$key") {
                                VeyraSectionTitle(key)
                            }
                            items(videos, key = { "sec-$key-${it.id}" }) { video ->
                                VideoCard(
                                    video = video,
                                                    held = held,
                                    plays = state.plays[video.contentId] ?: 0,
                                    onClick = { player.play(results, results.indexOf(video)) },
                                    actions = actionsFor(
                                        video = video,
                                        store = store,
                                        player = player,
                                        onAddToList = onAddToList,
                                        onOpenArtist = MusicVideoSearchSectionRule.artistRoute(video)?.let { route ->
                                            { onOpenArtist(route) }
                                        },
                                        onRemove = null,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistDetail(
    route: MusicVideoArtistRoute,
    store: MusicVideoStore,
    player: MusicVideoPlayer,
    accounts: List<MediaServerAccount>,
    privacy: PrivacyGate?,
    onBack: () -> Unit,
    onAddToList: (MusicVideo) -> Unit,
) {
    val state by store.state.collectAsState()
    var artist by remember(route) { mutableStateOf<MusicVideoArtist?>(null) }
    var loading by remember(route) { mutableStateOf(true) }

    LaunchedEffect(route, accounts) {
        loading = true
        artist = store.artist(route.artistId, route.name, accounts)
        loading = false
    }

    fun visible(video: MusicVideo): Boolean = musicVideoVisible(video, privacy)

    val localOwn = state.own.filter {
        MusicVideoSearchRule.normalize(it.artist) == MusicVideoSearchRule.normalize(route.name) && visible(it)
    }
    val videos = (localOwn + artist?.videos.orEmpty())
        .filter(::visible)
        .distinctBy { it.id }
    val held: List<MusicVideoSearchSectionRule.Held> = remember(state.lists) {
        state.lists.flatMap { other ->
            val isLibrary = other.id == MusicVideoListRule.LIBRARY_KEY
            other.contentIds.map { id ->
                MusicVideoSearchSectionRule.Held(id, if (isLibrary) "In je bibliotheek" else other.name, isLibrary)
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 26.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VeyraBackButton(onClick = onBack)
            Column(Modifier.weight(1f)) {
                Text(artist?.name?.takeIf { it.isNotBlank() } ?: route.name, style = MaterialTheme.typography.h2, color = Color.White)
                val genre = artist?.genre
                if (!genre.isNullOrBlank()) {
                    Text(genre, color = VeyraColors.secondary, fontSize = 13.sp)
                }
            }
            VeyraButton(
                text = "Speel alles",
                onClick = { if (videos.isNotEmpty()) player.play(videos, 0) },
                enabled = videos.isNotEmpty(),
            )
            VeyraButton(
                text = "Shuffle",
                onClick = { if (videos.isNotEmpty()) player.play(videos, 0, shuffle = true) },
                enabled = videos.isNotEmpty(),
            )
        }
        Spacer(Modifier.height(18.dp))
        if (loading && videos.isEmpty()) {
            VeyraLoading("Artiest laden…")
        } else if (videos.isEmpty()) {
            VeyraEmptyState(
                title = "Geen clips gevonden",
                message = "Deze artiest heeft geen muziekvideo's in de catalogus of je eigen bibliotheek.",
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(180.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
            ) {
                items(videos, key = { it.id }) { video ->
                    VideoCard(
                        video = video,
                            held = held,
                        plays = state.plays[video.contentId] ?: 0,
                        onClick = { player.play(videos, videos.indexOf(video)) },
                        actions = actionsFor(
                            video = video,
                            store = store,
                            player = player,
                            onAddToList = onAddToList,
                            onOpenArtist = null,
                            onRemove = null,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun AddToListDialog(
    video: MusicVideo,
    sources: List<MusicVideoAddRule.Source>,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
    onCreate: (String) -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    val targets = MusicVideoAddRule.targets(sources, video.contentId)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(440.dp)
                .heightIn(max = 620.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(VeyraFrame.panelFill)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                .padding(22.dp),
        ) {
            Text("Toevoegen aan lijst", style = MaterialTheme.typography.h4, color = Color.White)
            Spacer(Modifier.height(4.dp))
            Text(
                "${video.title} · ${video.artist}",
                color = VeyraColors.secondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                targets.forEach { target ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (target.included) Color.White.copy(alpha = 0.02f) else Color.White.copy(alpha = 0.05f))
                            .clickable(enabled = !target.included) { onAdd(target.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            target.name,
                            color = if (target.included) VeyraColors.faint else Color.White,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (target.included) "Staat er al in" else "${target.count} clips",
                            color = if (target.included) VeyraColors.faint else VeyraColors.secondary,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Of een nieuwe lijst", color = VeyraColors.secondary, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = "Naam van de lijst",
                    modifier = Modifier.weight(1f),
                    onSubmit = { if (newName.isNotBlank()) onCreate(newName) },
                )
                VeyraButton(
                    text = "Maak aan",
                    onClick = { onCreate(newName) },
                    enabled = newName.isNotBlank(),
                )
            }
            Spacer(Modifier.height(14.dp))
            VeyraButton("Sluiten", onClick = onDismiss)
        }
    }
}


/**
 * De plank "Muziekvideo's" op Home: wat er nu populair is en de eerste eigen clips, als horizontale rij.
 * Een tik opent het scherm Muziekvideo's; de speler zelf blijft daar, zoals de rest van de app het kent.
 */
@Composable
fun MusicVideoHomeShelf(
    store: MusicVideoStore,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    privacy: PrivacyGate? = null,
) {
    val state by store.state.collectAsState()
    val privacyLocked = privacy?.isLocked
    val privacyState = privacy?.store?.state
    val clips = remember(state.popular, state.own, privacyLocked, privacyState) {
        val seen = HashSet<String>()
        (state.popular + state.own)
            .filter { musicVideoVisible(it, privacy) && seen.add(it.id) }
            .take(14)
    }
    if (clips.isEmpty()) return
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            VeyraSectionTitle("Muziekvideo's")
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onOpen)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text("Bekijk alles", color = VeyraColors.cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 4.dp),
        ) {
            lazyItems(clips, key = { it.id }) { video ->
                Box(
                    modifier = Modifier
                        .width(240.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(14.dp))
                        .veyraCard(radius = 14.dp)
                        .clickable(onClick = onOpen),
                ) {
                    RemoteImage(
                        url = video.artworkUrl,
                        contentDescription = video.title,
                        headers = video.artworkHeaders,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))),
                    )
                    Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                        Text(
                            text = video.title,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = video.artist,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
