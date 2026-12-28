package com.veyra.windows.ui.screens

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.servers.LibraryItem
import com.veyra.windows.data.servers.LibraryPage
import com.veyra.windows.data.servers.LibrarySection
import com.veyra.windows.data.servers.LibraryService
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.VeyraPosterShape
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraPill
import com.veyra.windows.ui.VeyraSectionTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ServerLibrary(val account: MediaServerAccount, val section: LibrarySection) {
    val key: String get() = "${account.id}:${section.id}"
    val label: String get() = "${account.name} · ${section.browseLabel}"
}

private sealed interface LibrariesLoad {
    object Loading : LibrariesLoad
    data class Ready(val libraries: List<ServerLibrary>, val failures: List<String>) : LibrariesLoad
}

private sealed interface PageLoad {
    object Loading : PageLoad
    data class Ready(val items: List<LibraryItem>, val nextStart: Int?) : PageLoad
    data class Failed(val message: String) : PageLoad
}

/**
 * Bibliotheek: films, series en afleveringen uit je eigen mediaservers (Jellyfin, Emby, Trellis en Plex).
 * Linksboven kies je de bibliotheek van een server; daaronder staan de titels in een raster. Een serie
 * opent zijn afleveringen, een film of aflevering gaat naar "Selecteer bron".
 */
@Composable
fun LibraryScreen(
    accounts: List<MediaServerAccount>,
    onOpenSettings: () -> Unit,
    onOpenMovie: (LibraryItem) -> Unit,
    onOpenSeries: (LibraryItem, MediaServerAccount) -> Unit,
) {
    val enabled = accounts.filter { it.enabled && it.kind.supportsLibraries }
    val libraryAccountsKey = enabled.joinToString("|") { "${it.id}:${it.kind}:${it.url}:${it.userId}" }

    var state by remember { mutableStateOf<LibrariesLoad>(LibrariesLoad.Loading) }
    LaunchedEffect(libraryAccountsKey) {
        if (enabled.isEmpty()) {
            state = LibrariesLoad.Ready(emptyList(), emptyList())
            return@LaunchedEffect
        }
        state = LibrariesLoad.Loading
        state = try {
            val outcomes = coroutineScope {
                enabled.map { account ->
                    async(Dispatchers.IO) {
                        try {
                            Triple(account, LibraryService.libraries(account), null as String?)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Triple(account, emptyList<LibrarySection>(), error.message ?: "niet bereikbaar")
                        }
                    }
                }.awaitAll()
            }
            val libraries = ArrayList<ServerLibrary>()
            val failures = ArrayList<String>()
            outcomes.forEach { (account, sections, error) ->
                if (error != null) {
                    failures += "${account.name}: $error"
                } else {
                    sections.forEach { section -> libraries += ServerLibrary(account, section) }
                }
            }
            LibrariesLoad.Ready(libraries, failures)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            LibrariesLoad.Ready(emptyList(), listOf(error.message ?: "De bibliotheek kon niet worden geladen."))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = ScreenPadding),
    ) {
        VeyraSectionTitle(
            text = "Bibliotheek",
            subtitle = "Films, series en afleveringen van je eigen mediaservers",
        )
        Spacer(Modifier.height(16.dp))

        if (enabled.isEmpty()) {
            val hasWebDavOnly = accounts.any { it.enabled && it.kind == com.veyra.windows.data.servers.ServerKind.WebDav }
            VeyraEmptyState(
                title = if (hasWebDavOnly) "WebDAV heeft geen catalogus" else "Nog geen bibliotheek",
                message = if (hasWebDavOnly) {
                    "WebDAV is een map met bestanden en geen catalogus met bibliotheken. Open een film of serie bij Films of Series en zoek daar naar bronnen; Veyra herkent de bestandsnamen in je WebDAV-map."
                } else {
                    "Koppel een Jellyfin-, Emby-, Trellis- of Plex-server in Instellingen. Daarna blader je hier door je eigen films en series, of open je een titel uit de catalogus en kies je bronnen."
                },
            ) {
                VeyraButton("Mediaservers beheren", onOpenSettings)
            }
        } else when (val current = state) {
            LibrariesLoad.Loading -> VeyraEmptyState(
                title = "Bibliotheken laden",
                message = "Veyra vraagt je mediaservers welke bibliotheken ze hebben…",
            )
            is LibrariesLoad.Ready -> {
                if (current.libraries.isEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        VeyraEmptyState(
                            title = "Geen bibliotheken gevonden",
                            message = if (current.failures.isNotEmpty()) {
                                current.failures.joinToString(" ")
                            } else {
                                "Je servers gaven geen film- of seriebibliotheek terug. Controleer in Instellingen of de server online is en of dit account toegang heeft."
                            },
                        ) {
                            VeyraButton("Naar Instellingen", onOpenSettings)
                        }
                    }
                } else {
                    LibraryBrowser(
                        libraries = current.libraries,
                        failures = current.failures,
                        onOpenMovie = onOpenMovie,
                        onOpenSeries = onOpenSeries,
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.LibraryBrowser(
    libraries: List<ServerLibrary>,
    failures: List<String>,
    onOpenMovie: (LibraryItem) -> Unit,
    onOpenSeries: (LibraryItem, MediaServerAccount) -> Unit,
) {
    var selectedKey by remember(libraries.map { it.key }) { mutableStateOf(libraries.first().key) }
    val selected = libraries.firstOrNull { it.key == selectedKey } ?: libraries.first()

    if (failures.isNotEmpty()) {
        Text(
            text = failures.joinToString(" "),
            color = VeyraColors.amber,
            fontSize = 12.sp,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        libraries.forEach { library ->
            val active = library.key == selected.key
            val interaction = remember(library.key) { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            val shape = RoundedCornerShape(50)
            Row(
                modifier = Modifier
                    .clip(shape)
                    .background(
                        if (active) VeyraColors.cyan.copy(alpha = 0.22f)
                        else if (hovered) Color.White.copy(alpha = 0.09f)
                        else Color.White.copy(alpha = 0.045f),
                        shape,
                    )
                    .border(
                        width = if (active) 1.dp else 0.5.dp,
                        color = if (active) VeyraColors.cyan else Color.White.copy(alpha = 0.12f),
                        shape = shape,
                    )
                    .hoverable(interaction)
                    .clickable(interactionSource = interaction, indication = null) { selectedKey = library.key }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = library.label,
                    color = if (active) Color.White else VeyraColors.secondary,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
    Spacer(Modifier.height(14.dp))

    LibraryItemsPane(
        library = selected,
        onOpenMovie = onOpenMovie,
        onOpenSeries = onOpenSeries,
        modifier = Modifier.weight(1f).fillMaxWidth(),
    )
}

@Composable
private fun LibraryItemsPane(
    library: ServerLibrary,
    onOpenMovie: (LibraryItem) -> Unit,
    onOpenSeries: (LibraryItem, MediaServerAccount) -> Unit,
    modifier: Modifier = Modifier,
) {
    val key = library.key
    var attempt by remember(key) { mutableIntStateOf(0) }
    var state by remember(key) { mutableStateOf<PageLoad>(PageLoad.Loading) }
    var loadingMore by remember(key) { mutableStateOf(false) }
    var moreError by remember(key) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(key, attempt) {
        state = PageLoad.Loading
        state = try {
            val page = withContext(Dispatchers.IO) { LibraryService.items(library.account, library.section, 0, 100) }
            PageLoad.Ready(page.items, page.nextStart)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            PageLoad.Failed(error.message ?: "De bibliotheek kon niet worden geladen.")
        }
    }

    when (val current = state) {
        PageLoad.Loading -> VeyraEmptyState(
            title = "Bibliotheek laden",
            message = "${library.account.name} · ${library.section.name} wordt opgehaald…",
            modifier = modifier,
        )
        is PageLoad.Failed -> VeyraEmptyState(
            title = "Niet geladen",
            message = current.message,
            modifier = modifier,
        ) {
            VeyraButton("Opnieuw proberen", { attempt += 1 })
        }
        is PageLoad.Ready -> {
            if (current.items.isEmpty()) {
                VeyraEmptyState(
                    title = "Lege bibliotheek",
                    message = "Deze bibliotheek bevat geen films of series die Veyra kan tonen.",
                    modifier = modifier,
                )
            } else {
                // Apple's `JellyfinItemsView`: `GridItem(.adaptive(minimum: 200), spacing: 20)`
                // met 28 tussen de rijen.
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 200.dp),
                    modifier = modifier,
                    contentPadding = PaddingValues(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    items(current.items, key = { it.id }) { item ->
                        LibraryCard(
                            item = item,
                            serverName = library.account.name,
                            onClick = {
                                when {
                                    item.isSeries -> onOpenSeries(item, library.account)
                                    item.isEpisode -> Unit
                                    else -> onOpenMovie(item)
                                }
                            },
                        )
                    }
                    if (current.nextStart != null) {
                        item(key = "load-more", span = { GridItemSpan(maxLineSpan) }) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                moreError?.let {
                                    Text(it, color = VeyraColors.amber, fontSize = 12.sp)
                                    Spacer(Modifier.height(6.dp))
                                }
                                VeyraButton(
                                    text = if (loadingMore) "Laden…" else "Meer laden",
                                    enabled = !loadingMore,
                                    onClick = {
                                        loadingMore = true
                                        moreError = null
                                        scope.launch {
                                            try {
                                                val page = withContext(Dispatchers.IO) {
                                                    LibraryService.items(library.account, library.section, current.nextStart, 100)
                                                }
                                                val old = (state as? PageLoad.Ready)?.items.orEmpty()
                                                val combined = (old + page.items).distinctBy { it.id }
                                                state = PageLoad.Ready(combined, page.nextStart)
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (error: Exception) {
                                                moreError = error.message ?: "Meer laden mislukte."
                                            } finally {
                                                loadingMore = false
                                            }
                                        }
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

@Composable
private fun LibraryCard(
    item: LibraryItem,
    serverName: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = VeyraPosterShape
    Column(
        modifier = Modifier
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(shape)
                .background(
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(
                            VeyraColors.cyan.copy(alpha = 0.14f),
                            VeyraColors.surface,
                            VeyraColors.red.copy(alpha = 0.10f),
                        ),
                    ),
                )
                .border(
                    width = if (hovered) 1.5.dp else 0.5.dp,
                    brush = if (hovered) VeyraFrame.active else VeyraFrame.resting,
                    shape = shape,
                ),
        ) {
            RemoteImage(
                url = item.imageUrl,
                headers = item.imageHeaders,
                contentDescription = item.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            val tag = when {
                item.isSeries -> "SERIE"
                item.isEpisode -> "AFLEVERING"
                else -> "FILM"
            }
            Box(Modifier.align(Alignment.TopStart).padding(8.dp)) {
                VeyraPill(text = tag, color = Color.White, background = Color(0xAA070B11))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.name,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = listOfNotNull(
                item.year?.toString(),
                if (item.season != null && item.episode != null) "S%02dE%02d".format(item.season, item.episode) else null,
            ).joinToString(" · ").ifEmpty { serverName },
            color = VeyraColors.secondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
