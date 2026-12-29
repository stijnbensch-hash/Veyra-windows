package com.veyra.windows.ui.screens

import androidx.compose.foundation.ContextMenuArea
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.TmdbCollectionSummary
import com.veyra.windows.data.personal.CollectionItem
import com.veyra.windows.data.personal.CollectionSortMode
import com.veyra.windows.data.personal.CollectionsExport
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.personal.VeyraCollection
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.PosterTintGlow
import com.veyra.windows.ui.PosterWatchedMark
import com.veyra.windows.ui.WatchedState
import com.veyra.windows.ui.watchedState
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.rememberPosterTint
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraPill
import com.veyra.windows.ui.VeyraRailHeader
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.VeyraTextField
import com.veyra.windows.ui.rememberPosterUrl
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay

/** Telt de bekeken films van een collectie op `watchedKeys` (gelijk aan `CollectionsStore.watchedCount`). */
private fun collectionsWatchedCount(collection: VeyraCollection, watchedKeys: Set<String>): Int =
    collection.items.count { item ->
        item.kind == MediaKind.Movie && item.tmdbId != null && "tmdb:movie:${item.tmdbId}" in watchedKeys
    }

private sealed interface CollectionSearchState {
    object Idle : CollectionSearchState
    object Loading : CollectionSearchState
    data class Ready(val results: List<TmdbCollectionSummary>) : CollectionSearchState
    data class Failed(val message: String) : CollectionSearchState
}

/**
 * "Collecties" (Apple: `VeyraCollectionsBrowserView` + `VeyraCreateCollectionSheet`, Google TV:
 * `CollectionsScreens`): de kop met de knoppen "Filmreeks zoeken" en "Nieuwe collectie" rechts, de
 * rij "Verder met je collecties" (Apple: `VeyraContinueCollectionsSection`) voor collecties waar je
 * mee bezig bent, en het raster met de collectiekaarten op Apple's maten (adaptive 210-260, 20 uit
 * elkaar en 16 langs de randen). Het maken van een collectie en het zoeken van een officiële
 * TMDB-filmreeks staan in een venster, zoals Apple's `VeyraCreateCollectionSheet`.
 */
@Composable
fun CollectionsScreen(
    client: TmdbClient,
    collections: CollectionsStore,
    version: Int,
    onOpen: (String) -> Unit,
    onPersonalChange: () -> Unit,
    privacy: PrivacyGate? = null,
    watchedKeys: Set<String> = emptySet(),
) {
    val all = remember(version, collections, privacy?.isLocked, privacy?.store?.state) {
        val list = collections.all()
        if (privacy == null) list else list.filterNot { privacy.isCollectionHidden(it.id) }
    }
    var showCreate by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    var editingCollection by remember { mutableStateOf<VeyraCollection?>(null) }
    var exportSelection by remember { mutableStateOf<List<VeyraCollection>?>(null) }
    var showImport by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    // Apple's `VeyraContinueCollectionsSection.candidates`: minstens één titel bekeken en
    // minstens één nog niet, en niet leeg.
    val continuing = remember(all, watchedKeys) {
        all.mapNotNull { collection ->
            val total = collection.items.size
            val watched = collectionsWatchedCount(collection, watchedKeys)
            if (total > 0 && watched > 0 && watched < total) Triple(collection, watched, total) else null
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 210.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Apple's `collectionsSubtitle`: geen ondertitel zolang er niets is, anders "1 collectie"/"n collecties".
                    VeyraSectionTitle(
                        text = "Collecties",
                        subtitle = if (all.isEmpty()) null
                        else if (all.size == 1) "1 collectie" else "${all.size} collecties",
                        modifier = Modifier.weight(1f),
                    )
                    VeyraButton(text = "Filmreeks zoeken", onClick = { showSearch = true }, prominent = false)
                    // Apple's `exportCollectionsButton` en `importCollectionsButton` staan in de kop,
                    // vóór "Nieuwe collectie"; Exporteren kan niet zonder collecties.
                    VeyraButton(
                        text = "Exporteren",
                        enabled = all.isNotEmpty(),
                        onClick = { message = null; exportSelection = all },
                        prominent = false,
                    )
                    VeyraButton(text = "Importeren", onClick = { message = null; showImport = true }, prominent = false)
                    VeyraButton(text = "+ Nieuwe collectie", onClick = { showCreate = true })
                }
                message?.let { (text, ok) ->
                    Text(
                        text = text,
                        color = if (ok) VeyraColors.cyan else VeyraColors.red,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        if (continuing.isNotEmpty()) {
            item(key = "continue", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    VeyraRailHeader(title = "Verder met je collecties")
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        continuing.forEach { (collection, watched, total) ->
                            val nextTitle = remember(collection, watchedKeys) {
                                collection.items.firstOrNull { item ->
                                    !(item.kind == MediaKind.Movie && item.tmdbId != null &&
                                        "tmdb:movie:${item.tmdbId}" in watchedKeys)
                                }?.title
                            }
                            ContinueCollectionCard(
                                collection = collection,
                                watched = watched,
                                total = total,
                                nextTitle = nextTitle,
                                onOpen = { onOpen(collection.id) },
                            )
                        }
                    }
                }
            }
        }
        if (all.isEmpty()) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    VeyraEmptyState(
                        title = "Geen collecties",
                        message = "Bundel films zoals jij ze wilt bekijken.",
                    )
                    VeyraButton(text = "+ Nieuwe collectie", onClick = { showCreate = true }, prominent = false)
                }
            }
        } else {
            itemsIndexed(all, key = { _, collection -> collection.id }) { index, collection ->
                CollectionCard(
                    collection = collection,
                    watchedKeys = watchedKeys,
                    index = index,
                    canMoveLeft = index > 0,
                    canMoveRight = index < all.lastIndex,
                    onOpen = { onOpen(collection.id) },
                    onEdit = { editingCollection = collection },
                    onManage = { onOpen(collection.id) },
                    onMoveTo = { to ->
                        collections.moveCollection(collection.id, to)
                        onPersonalChange()
                    },
                    onExport = { message = null; exportSelection = listOf(collection) },
                    onAskDelete = { pendingDelete = collection.id },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (showCreate) {
        CollectionCreateDialog(
            collections = collections,
            onDismiss = { showCreate = false },
            onCreated = { created ->
                showCreate = false
                onPersonalChange()
                onOpen(created.id)
            },
        )
    }
    editingCollection?.let { editing ->
        CollectionCreateDialog(
            collections = collections,
            onDismiss = { editingCollection = null },
            onCreated = {},
            editing = editing,
            onEdited = {
                editingCollection = null
                onPersonalChange()
            },
        )
    }
    pendingDelete?.let { id ->
        CollectionDeleteDialog(
            name = all.firstOrNull { it.id == id }?.name.orEmpty(),
            onConfirm = {
                collections.delete(id)
                pendingDelete = null
                onPersonalChange()
            },
            onCancel = { pendingDelete = null },
        )
    }
    exportSelection?.let { selection ->
        val defaultPath = collections.path.parent
            .resolve(CollectionsExport.fileName(selection) + ".json")
            .toString()
        CollectionPathDialog(
            title = if (selection.size == 1) "Exporteer collectie" else "Exporteer collecties",
            description = "Bewaar de collectie als JSON-bestand. Kies een pad en druk op Bewaren.",
            fieldLabel = "BESTAND",
            placeholder = "Pad naar het bestand",
            initialPath = defaultPath,
            confirmText = "Bewaren",
            onDismiss = { exportSelection = null },
            onConfirm = { path ->
                exportSelection = null
                val result = CollectionsExport.write(Path.of(path.trim()), selection)
                message = result.fold(
                    onSuccess = { "Geëxporteerd." to true },
                    onFailure = { "Exporteren is niet gelukt." to false },
                )
            },
        )
    }
    if (showImport) {
        val defaultPath = collections.path.parent
            .resolve("Veyra-collecties.json")
            .toString()
        CollectionPathDialog(
            title = "Collecties importeren",
            description = "Zet collecties uit een eerder bewaard JSON-bestand terug. Bestaande collecties blijven staan.",
            fieldLabel = "BESTAND",
            placeholder = "Pad naar het JSON-bestand",
            initialPath = defaultPath,
            confirmText = "Importeren",
            onDismiss = { showImport = false },
            onConfirm = { path ->
                showImport = false
                val text = runCatching { Files.readString(Path.of(path.trim())) }.getOrNull()
                val added = text?.let { collections.importBackup(it) }
                if (added == null) {
                    message = "Dit bestand bevat geen collecties." to false
                } else {
                    message = (if (added == 1) "1 collectie toegevoegd." else "$added collecties toegevoegd.") to true
                    if (added > 0) onPersonalChange()
                }
            },
        )
    }
    if (showSearch) {
        CollectionSearchDialog(
            client = client,
            collections = collections,
            onDismiss = { showSearch = false },
            onSaved = { onPersonalChange() },
        )
    }
}

/**
 * Eén collectie in "Verder met je collecties" (Apple: `VeyraContinueCollectionsSection.card`):
 * 280 breed (Mac), hoek 16, artwork met zwart verloop van onderen, de naam in 19 vet, "x / y
 * bekeken" in cyaan 15, de voortgangsbalk van 6 en "Volgende: ..." in 15 secundair, met een kader
 * van 1,5 (`VeyraFrame.resting`).
 */
@Composable
private fun ContinueCollectionCard(
    collection: VeyraCollection,
    watched: Int,
    total: Int,
    nextTitle: String?,
    onOpen: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(16.dp)
    val artUrl = collection.coverUrl
    val fraction = if (total <= 0) 0f else watched.toFloat() / total.toFloat()
    Box(
        modifier = Modifier
            .width(280.dp)
            .height(140.dp)
            .clip(shape)
            .background(VeyraColors.surface)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .border(width = 1.5.dp, brush = if (hovered) VeyraFrame.active else VeyraFrame.resting, shape = shape),
    ) {
        RemoteImage(
            url = artUrl,
            contentDescription = collection.name,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.15f),
                            Color.Black.copy(alpha = 0.55f),
                            Color.Black.copy(alpha = 0.90f),
                        ),
                    ),
                ),
        )
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = collection.name.uppercase(),
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$watched / $total bekeken",
                color = VeyraColors.cyan,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.15f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction.coerceIn(0f, 1f))
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(VeyraColors.cyan),
                )
            }
            if (!nextTitle.isNullOrBlank()) {
                Text(
                    text = "Volgende: $nextTitle",
                    color = VeyraColors.secondary,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * "Nieuwe collectie" / "Bewerk collectie" (Apple: `VeyraCreateCollectionSheet`, ook met
 * `editing:`): naam, beschrijving en de sortering kiezen; bij aanmaken wordt de collectie meteen
 * geopend, bij bewerken blijven naam, beschrijving en sortering meteen bewaard.
 */
@Composable
private fun CollectionCreateDialog(
    collections: CollectionsStore,
    onDismiss: () -> Unit,
    onCreated: (VeyraCollection) -> Unit,
    editing: VeyraCollection? = null,
    onEdited: () -> Unit = {},
) {
    var name by remember(editing?.id) { mutableStateOf(editing?.name.orEmpty()) }
    var description by remember(editing?.id) { mutableStateOf(editing?.description.orEmpty()) }
    var sortMode by remember(editing?.id) { mutableStateOf(editing?.sortMode ?: CollectionSortMode.ReleaseDate) }
    val fieldLabel = VeyraColors.ice.copy(alpha = 0.72f)
    val changed = editing == null || name.trim() != editing.name ||
        description.trim().takeIf { it.isNotEmpty() } != editing.description ||
        sortMode != editing.sortMode
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(VeyraFrame.panelFill)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                .padding(22.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (editing == null) "Nieuwe collectie" else "Bewerk collectie",
                style = MaterialTheme.typography.h4,
                color = Color.White,
            )
            Text("NAAM", color = fieldLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.6.sp)
            VeyraTextField(
                value = name,
                onValueChange = { name = it.take(120) },
                placeholder = "Naam",
                modifier = Modifier.fillMaxWidth(),
            )
            Text("BESCHRIJVING", color = fieldLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.6.sp)
            VeyraTextField(
                value = description,
                onValueChange = { description = it.take(600) },
                placeholder = "Beschrijving (optioneel)",
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                minLines = 2,
            )
            Text("SORTERING", color = fieldLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.6.sp)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CollectionSortMode.entries.forEach { mode ->
                    VeyraChip(
                        text = mode.label,
                        selected = sortMode == mode,
                        onClick = { sortMode = mode },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VeyraButton(text = "Annuleren", onClick = onDismiss, prominent = false)
                VeyraButton(
                    text = if (editing == null) "Maken" else "Bewaren",
                    enabled = name.trim().isNotEmpty() && changed,
                    onClick = {
                        if (editing == null) {
                            val created = collections.create(
                                name = name,
                                description = description.trim().takeIf { it.isNotEmpty() },
                                sortMode = sortMode,
                            )
                            onCreated(created)
                        } else {
                            collections.rename(editing.id, name)
                            collections.setDescription(editing.id, description)
                            collections.setSortMode(editing.id, sortMode)
                            onEdited()
                        }
                    },
                )
            }
        }
    }
}

/**
 * "Officiële filmreeks zoeken" (Windows' toegang tot TMDB's filmreeksen; Apple biedt dit in de
 * catalogus en op de filmreekspagina aan): zoek een reeks en bewaar hem als eigen collectie.
 */
@Composable
private fun CollectionSearchDialog(
    client: TmdbClient,
    collections: CollectionsStore,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var searchState by remember { mutableStateOf<CollectionSearchState>(CollectionSearchState.Idle) }
    var savingId by remember { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(560.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(VeyraFrame.panelFill)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                .padding(22.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Officiële filmreeks zoeken", style = MaterialTheme.typography.h4, color = Color.White)
            Text(
                text = "Zoek een TMDB-filmreeks zoals \"Alien\" of \"James Bond\" en bewaar hem als eigen collectie.",
                style = MaterialTheme.typography.body2,
                color = VeyraColors.secondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                VeyraTextField(
                    value = query,
                    onValueChange = { query = it.take(120) },
                    placeholder = "Naam van de reeks",
                    modifier = Modifier.weight(1f),
                    enabled = client.hasToken,
                )
                VeyraButton(
                    text = "Zoeken",
                    enabled = client.hasToken && query.trim().length >= 2 && searchState != CollectionSearchState.Loading,
                    onClick = {
                        searchState = CollectionSearchState.Loading
                        message = null
                        scope.launch {
                            searchState = try {
                                val results = withContext(Dispatchers.IO) { client.searchCollections(query) }
                                CollectionSearchState.Ready(results)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                CollectionSearchState.Failed(error.message ?: "Zoeken lukte niet.")
                            }
                        }
                    },
                )
            }
            if (!client.hasToken) {
                Text(
                    text = "Stel eerst TMDB in bij Instellingen om officiële filmreeksen te zoeken.",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
            }
            when (val current = searchState) {
                CollectionSearchState.Idle -> Unit
                CollectionSearchState.Loading -> Spacer(Modifier.height(12.dp))
                is CollectionSearchState.Failed -> {
                    Text(current.message, color = VeyraColors.amber, fontSize = 13.sp)
                }
                is CollectionSearchState.Ready -> {
                    if (current.results.isEmpty()) {
                        Text("Geen filmreeks gevonden met die naam.", color = VeyraColors.secondary, fontSize = 13.sp)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            current.results.take(8).forEach { summary ->
                                CollectionSearchRow(
                                    summary = summary,
                                    saving = savingId == summary.id,
                                    onSave = {
                                        savingId = summary.id
                                        message = null
                                        scope.launch {
                                            val result = runCatching {
                                                withContext(Dispatchers.IO) { client.collection(summary.id) }
                                            }.getOrNull()
                                            if (result != null && result.items.isNotEmpty()) {
                                                collections.saveAsOwn(result.name, result.id, result.items)
                                                onSaved()
                                                message = "\"${result.name}\" bewaard als collectie (${result.items.size} films)."
                                            } else {
                                                message = "De filmreeks kon niet worden opgehaald."
                                            }
                                            savingId = null
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
            message?.let { text ->
                Text(text, color = VeyraColors.green, fontSize = 13.sp)
            }
            VeyraButton(text = "Gereed", onClick = onDismiss, prominent = false)
        }
    }
}

@Composable
private fun CollectionSearchRow(
    summary: TmdbCollectionSummary,
    saving: Boolean,
    onSave: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .veyraCard(radius = 12.dp)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .height(80.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .border(0.5.dp, VeyraFrame.resting, RoundedCornerShape(8.dp)),
        ) {
            RemoteImage(url = summary.posterUrl, contentDescription = summary.name, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Text(
            text = summary.name,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        VeyraChip(
            text = if (saving) "Bewaren…" else "Bewaar als collectie",
            selected = true,
            enabled = !saving,
            onClick = onSave,
        )
    }
}

/**
 * Eén collectiekaart zoals Apple's `VeyraCollectionCard`: een kaart van 140 hoog (230 op iPad/Mac,
 * hoek 16) met het artwork, de postertintgloed onderin en een dun kader, en daaronder de titel
 * (19 vet, wit) met rechts de telling in cyaan (15 medium). Het rechtsklikmenu volgt Apple's
 * `cardContextMenu` (`VeyraCollectionsBrowserView`): "Bewerk collectie", "Beheer films", de vier
 * herschikstanden en "Verwijder collectie". Compose's contextmenu kent geen submenu, dus de vier
 * knoppen van Apple's "Herschikken"-menu staan los in het menu en vallen aan de uiteinden weg.
 */
@Composable
private fun CollectionCard(
    collection: VeyraCollection,
    watchedKeys: Set<String>,
    index: Int,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onManage: () -> Unit,
    onMoveTo: (Int) -> Unit,
    onExport: () -> Unit,
    onAskDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(16.dp)
    val artUrl = collection.coverUrl
    val tint = rememberPosterTint(artUrl)
    val contextItems = {
        buildList {
            add(ContextMenuItem("Bewerk collectie", onEdit))
            add(ContextMenuItem("Beheer films", onManage))
            if (canMoveLeft) {
                add(ContextMenuItem("Naar begin", { onMoveTo(0) }))
                add(ContextMenuItem("Naar links", { onMoveTo((index - 1).coerceAtLeast(0)) }))
            }
            if (canMoveRight) {
                add(ContextMenuItem("Naar rechts", { onMoveTo(index + 1) }))
                add(ContextMenuItem("Naar einde", { onMoveTo(Int.MAX_VALUE) }))
            }
            add(ContextMenuItem("Exporteer collectie", onExport))
            add(ContextMenuItem("Verwijder collectie", onAskDelete))
        }
    }
    ContextMenuArea(items = contextItems, enabled = true) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(shape)
                .background(VeyraColors.surface)
                .border(1.dp, VeyraFrame.quiet, shape)
                .hoverable(interaction)
                .clickable(interactionSource = interaction, indication = null, onClick = onOpen),
        ) {
            RemoteImage(
                url = artUrl,
                contentDescription = collection.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            PosterTintGlow(tint = tint, modifier = Modifier.align(Alignment.BottomCenter))
            // Kijkstand linksboven (Apple: `VeyraCollectionCard.watchedMark`, `.topLeading`, marge 8,
            // met `VeyraWatchedCheckmark.Mark` en `VeyraRemainingBadge`): ✓ als alles bekeken is,
            // anders "N te gaan" in amber.
            val totalItems = collection.items.size
            val watchedItems = collectionsWatchedCount(collection, watchedKeys)
            val markState = when {
                totalItems == 0 || watchedItems == 0 -> WatchedState.None
                watchedItems >= totalItems -> WatchedState.Watched
                else -> WatchedState.Partial(totalItems - watchedItems)
            }
            PosterWatchedMark(
                state = markState,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = collection.name,
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val count = collection.items.size
            Text(
                text = if (count == 1) "1 film" else "$count films",
                color = VeyraColors.cyan,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
    }
}

/**
 * Padvenster voor het exporteren en importeren van collecties (Apple: `fileExporter` /
 * `fileImporter` in `VeyraCollectionsBrowserView`). Windows kiest het bestand met een tekstveld
 * voor het pad, zoals de back-upweergave in de instellingen.
 */
@Composable
private fun CollectionPathDialog(
    title: String,
    description: String,
    fieldLabel: String,
    placeholder: String,
    initialPath: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var path by remember(initialPath) { mutableStateOf(initialPath) }
    val fieldLabelColor = VeyraColors.ice.copy(alpha = 0.72f)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(VeyraFrame.panelFill)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.h4, color = Color.White)
            Text(description, color = VeyraColors.secondary, fontSize = 13.sp, lineHeight = 18.sp)
            Text(fieldLabel, color = fieldLabelColor, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.6.sp)
            VeyraTextField(
                value = path,
                onValueChange = { path = it },
                placeholder = placeholder,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VeyraButton(text = "Annuleren", onClick = onDismiss, prominent = false)
                VeyraButton(
                    text = confirmText,
                    enabled = path.trim().isNotEmpty(),
                    onClick = { onConfirm(path) },
                )
            }
        }
    }
}

/**
 * Apple's bevestiging bij "Verwijder collectie" (`VeyraCollectionsBrowserView`):
 * "Collectie verwijderen?" met de naam en "De films zelf blijven beschikbaar in Veyra."
 */
@Composable
private fun CollectionDeleteDialog(
    name: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(VeyraFrame.panelFill)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Collectie verwijderen?",
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "\"$name\" wordt verwijderd. De films zelf blijven beschikbaar in Veyra.",
                color = VeyraColors.secondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraButton(
                    text = "Verwijderen",
                    onClick = onConfirm,
                    destructive = true,
                )
                VeyraButton(
                    text = "Annuleren",
                    onClick = onCancel,
                )
            }
        }
    }
}

/**
 * Eén collectie (Apple: `VeyraCollectionDetailView`, Google TV: `ui/CollectionsScreens`): de films in
 * de gekozen volgorde, met verplaatsen, verwijderen, de voortgang ("2 van 5 bekeken"), hernoemen,
 * sorteren en een aparte chronologie die je zelf instelt (nooit geraden).
 */
@Composable
fun CollectionDetailScreen(
    collectionId: String,
    collections: CollectionsStore,
    watchedKeys: Set<String>,
    version: Int,
    onBack: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onPersonalChange: () -> Unit,
    privacy: PrivacyGate? = null,
) {
    val collection = remember(version, collections, collectionId) { collections.collection(collectionId) }
    if (collection == null || privacy?.isCollectionHidden(collectionId) == true) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            VeyraBackButton(onBack)
            Spacer(Modifier.height(16.dp))
            VeyraEmptyState(
                title = if (collection == null) "Collectie niet gevonden" else "Deze collectie is privé",
                message = if (collection == null) "Deze collectie bestaat niet meer of is verwijderd."
                else "Ontgrendel Veyra om deze privé-collectie te zien.",
            )
        }
        return
    }

    var name by remember(collectionId) { mutableStateOf(collection.name) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    val ordered = remember(collection, version, privacy?.isLocked, privacy?.store?.state) {
        val items = collection.orderedItems
        if (privacy == null) items else items.filterNot { privacy.isTitleHidden(it.title) }
    }
    val movieItems = remember(collection) { collection.items.count { it.kind == MediaKind.Movie } }
    val watched = remember(collection, watchedKeys) { collections.watchedCount(collection, watchedKeys) }
    val canMove = collection.sortMode == CollectionSortMode.Manual ||
        (collection.sortMode == CollectionSortMode.Chronological && collection.hasChronology)

    // Apple's `VeyraCollectionDetailView` buiten tvOS: 16 langs de randen, 16 boven en onder.
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            VeyraBackButton(onBack)
        }
        Spacer(Modifier.height(14.dp))
        VeyraSectionTitle(
            text = collection.name,
            subtitle = when {
                collection.items.isEmpty() -> "Lege collectie"
                else -> "$movieItems films · $watched bekeken"
            },
        )
        collection.description?.let { description ->
            Spacer(Modifier.height(8.dp))
            Text(description, style = MaterialTheme.typography.body1, color = VeyraColors.secondary)
        }
        // Apple's `stage()`: de telling in cyaan, daaronder de voortgangsbalk (6 hoog, max 260 breed)
        // en dan "OPNIEUW BEKIJKEN" (alles gezien) of "GA VERDER" (naar de eerstvolgende open film).
        val fullyWatched = movieItems > 0 && watched == movieItems
        val nextMovie = ordered.firstOrNull {
            it.kind == MediaKind.Movie && it.tmdbId != null && "tmdb:movie:${it.tmdbId}" !in watchedKeys
        }
        if (movieItems > 0) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (fullyWatched) "COLLECTIE VOLTOOID · $watched/$movieItems bekeken"
                else "$movieItems films · $watched bekeken",
                color = VeyraColors.cyan,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.4.sp,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .widthIn(max = 260.dp)
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.15f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(watched.toFloat() / movieItems)
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(VeyraColors.cyan),
                )
            }
            val actionItem = when {
                fullyWatched -> ordered.firstOrNull { it.kind == MediaKind.Movie }
                else -> nextMovie
            }
            if (actionItem != null) {
                Spacer(Modifier.height(10.dp))
                VeyraButton(
                    text = if (fullyWatched) "OPNIEUW BEKIJKEN" else "GA VERDER",
                    onClick = { onOpenItem(actionItem.toCatalogItem()) },
                    icon = if (fullyWatched) Icons.Filled.Replay else Icons.Filled.PlayArrow,
                    modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraTextField(
                value = name,
                onValueChange = { name = it.take(120) },
                placeholder = "Naam van de collectie",
                modifier = Modifier.weight(1f),
            )
            VeyraButton(
                text = "Hernoemen",
                enabled = name.trim().isNotEmpty() && name.trim() != collection.name,
                onClick = {
                    collections.rename(collectionId, name)
                    onPersonalChange()
                },
            )
        }
        Spacer(Modifier.height(12.dp))

        // Apple's `journey()`: "VOLGORDE" in cyaan boven de volgorde en de titels.
        Text(
            text = "VOLGORDE",
            color = VeyraColors.cyan.copy(alpha = 0.85f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            CollectionSortMode.entries.forEach { mode ->
                VeyraChip(
                    text = mode.label,
                    selected = collection.sortMode == mode,
                    onClick = {
                        collections.setSortMode(collectionId, mode)
                        onPersonalChange()
                    },
                )
            }
        }
        if (collection.sortMode == CollectionSortMode.Chronological && !collection.hasChronology) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Geen chronologische volgorde beschikbaar. Stel hem zelf in, beginnend bij de huidige volgorde.",
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                VeyraChip(text = "Chronologie instellen", selected = true, onClick = {
                    collections.seedChronology(collectionId)
                    onPersonalChange()
                })
            }
        }
        Spacer(Modifier.height(16.dp))

        // Verplaatsen en verwijderen per titel blijven bereikbaar in de kop van het raster/de lijst
        // (Apple zet ze in het contextmenu; Windows heeft die menuvorm niet).
        val moveLeft: (CollectionItem) -> Unit = { entry ->
            if (collection.sortMode == CollectionSortMode.Chronological) {
                collections.moveChronology(entry.id, collectionId, -1)
            } else {
                collections.moveItem(entry.id, collectionId, -1)
            }
            onPersonalChange()
        }
        val moveRight: (CollectionItem) -> Unit = { entry ->
            if (collection.sortMode == CollectionSortMode.Chronological) {
                collections.moveChronology(entry.id, collectionId, 1)
            } else {
                collections.moveItem(entry.id, collectionId, 1)
            }
            onPersonalChange()
        }
        val nextEntry = ordered.firstOrNull { entry ->
            val item = entry.toCatalogItem()
            val state = item.watchedState(watchedKeys)
            !(item.kind == MediaKind.Movie && state == WatchedState.Watched)
        }

        if (ordered.isEmpty()) {
            // Apple's `emptyState`: "Geen films. Voeg films toe via “Toevoegen aan collectie” op een filmpagina."
            VeyraEmptyState(
                title = "Geen films",
                message = "Voeg films toe via “Toevoegen aan collectie” op een filmpagina.",
                modifier = Modifier.widthIn(max = 640.dp),
            )
        } else if (collection.sortMode == CollectionSortMode.ReleaseDate || collection.sortMode == CollectionSortMode.Chronological) {
            // Apple's `timeline`: de tijdlijn op releasedatum (of volgorde) met kaarten van 100 breed,
            // 14 uit elkaar en 6 langs de randen; chronologisch toont een volgnummer i.p.v. het jaar.
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    ordered.forEachIndexed { index, entry ->
                        val item = entry.toCatalogItem()
                        val watchedItem = item.watchedState(watchedKeys) == WatchedState.Watched
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            JourneyCard(
                                film = item,
                                watched = watchedItem,
                                isNext = entry.id == nextEntry?.id,
                                onClick = { onOpenItem(item) },
                                label = if (collection.sortMode == CollectionSortMode.Chronological) {
                                    "%02d".format(index + 1)
                                } else {
                                    item.year.orEmpty()
                                },
                            )
                            Spacer(Modifier.height(6.dp))
                            CollectionItemControls(
                                entry = entry,
                                canMove = canMove,
                                pendingDelete = pendingDelete == entry.id,
                                onMoveLeft = { moveLeft(entry) },
                                onMoveRight = { moveRight(entry) },
                                onAskDelete = { pendingDelete = entry.id },
                                onCancelDelete = { pendingDelete = null },
                                onConfirmDelete = {
                                    collections.removeItem(entry.id, collectionId)
                                    pendingDelete = null
                                    onPersonalChange()
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        } else {
            // Apple's `numberedList` (handmatig, titel, toevoegvolgorde): nummer, kleine poster
            // (44 × 64), titel met statusregel en een vinkje als hij bekeken is.
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ordered.forEachIndexed { index, entry ->
                    val item = entry.toCatalogItem()
                    val watchedItem = item.watchedState(watchedKeys) == WatchedState.Watched
                    val isNext = entry.id == nextEntry?.id
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = "%02d".format(index + 1),
                            color = if (isNext) VeyraColors.cyan else VeyraColors.secondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(36.dp),
                        )
                        Box(
                            modifier = Modifier
                                .size(width = 44.dp, height = 64.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(VeyraColors.surface)
                                .clickable { onOpenItem(item) },
                        ) {
                            RemoteImage(
                                url = rememberPosterUrl(item),
                                contentDescription = item.title,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                            if (watchedItem) {
                                PosterWatchedMark(
                                    state = WatchedState.Watched,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f).clickable { onOpenItem(item) },
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = item.title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (watchedItem) "BEKEKEN" else if (isNext) "VOLGENDE" else "ONBEKEKEN",
                                color = if (isNext && !watchedItem) VeyraColors.cyan else VeyraColors.secondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                            )
                        }
                        if (watchedItem) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Bekeken",
                                tint = VeyraColors.cyan,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        CollectionItemControls(
                            entry = entry,
                            canMove = canMove,
                            pendingDelete = pendingDelete == entry.id,
                            onMoveLeft = { moveLeft(entry) },
                            onMoveRight = { moveRight(entry) },
                            onAskDelete = { pendingDelete = entry.id },
                            onCancelDelete = { pendingDelete = null },
                            onConfirmDelete = {
                                collections.removeItem(entry.id, collectionId)
                                pendingDelete = null
                                onPersonalChange()
                            },
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun CollectionItemControls(
    entry: CollectionItem,
    canMove: Boolean,
    pendingDelete: Boolean,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onAskDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
) {
    if (pendingDelete) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Weg?", color = VeyraColors.secondary, fontSize = 11.sp)
            VeyraChip(text = "Ja", selected = true, onClick = onConfirmDelete)
            VeyraChip(text = "Nee", onClick = onCancelDelete)
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (canMove) {
                VeyraChip(text = "‹", onClick = onMoveLeft)
                VeyraChip(text = "›", onClick = onMoveRight)
            }
            VeyraChip(text = "✕", onClick = onAskDelete)
        }
    }
}
