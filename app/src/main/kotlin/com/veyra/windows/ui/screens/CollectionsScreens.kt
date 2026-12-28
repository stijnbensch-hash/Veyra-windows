package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.TmdbCollectionSummary
import com.veyra.windows.data.personal.CollectionItem
import com.veyra.windows.data.personal.CollectionSortMode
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
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraPill
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
 * `CollectionsScreens`): je eigen collecties maken en openen, en een officiële TMDB-filmreeks opzoeken
 * en als eigen collectie bewaren. De officiële reeks zelf blijft ongemoeid.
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
    var newName by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var searchState by remember { mutableStateOf<CollectionSearchState>(CollectionSearchState.Idle) }
    var savingId by remember { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding),
    ) {
        Column(Modifier.widthIn(max = 860.dp)) {
            // Apple's `collectionsSubtitle`: geen ondertitel zolang er niets is, anders "1 collectie"/"n collecties".
            VeyraSectionTitle(
                "Collecties",
                subtitle = if (all.isEmpty()) null
                else if (all.size == 1) "1 collectie" else "${all.size} collecties",
            )
            Spacer(Modifier.height(18.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .veyraCard(radius = 18.dp)
                    .padding(20.dp),
            ) {
                Text("Nieuwe collectie", style = MaterialTheme.typography.h4, color = Color.White)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Bundel films en series rond een thema of reeks. Voeg titels toe vanaf hun titelpagina.",
                    style = MaterialTheme.typography.body2,
                    color = VeyraColors.secondary,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    VeyraTextField(
                        value = newName,
                        onValueChange = { newName = it.take(120) },
                        placeholder = "Naam van de collectie, bijv. Kerstfilms",
                        modifier = Modifier.weight(1f),
                    )
                    VeyraButton(
                        text = "Collectie maken",
                        enabled = newName.trim().isNotEmpty(),
                        onClick = {
                            val created = collections.create(newName)
                            newName = ""
                            onPersonalChange()
                            onOpen(created.id)
                        },
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .veyraCard(radius = 18.dp)
                    .padding(20.dp),
            ) {
                Text("Officiële filmreeks zoeken", style = MaterialTheme.typography.h4, color = Color.White)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Zoek een TMDB-filmreeks zoals \"Alien\" of \"James Bond\" en bewaar hem als eigen collectie.",
                    style = MaterialTheme.typography.body2,
                    color = VeyraColors.secondary,
                )
                Spacer(Modifier.height(12.dp))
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
                    Spacer(Modifier.height(8.dp))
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
                        Spacer(Modifier.height(10.dp))
                        Text(current.message, color = VeyraColors.amber, fontSize = 13.sp)
                    }
                    is CollectionSearchState.Ready -> {
                        Spacer(Modifier.height(12.dp))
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
                                                    onPersonalChange()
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
                    Spacer(Modifier.height(10.dp))
                    Text(text, color = VeyraColors.green, fontSize = 13.sp)
                }
            }

            Spacer(Modifier.height(18.dp))
            if (all.isEmpty()) {
                VeyraEmptyState(
                    title = "Nog geen collecties",
                    message = "Maak hierboven een eigen collectie of bewaar een officiële filmreeks. Op de titelpagina kies je in welke collecties een film of serie hoort.",
                )
            } else {
                // Apple's rasterscherm (`VeyraCollectionsBrowserView`): `adaptive(minimum: 210,
                // maximum: 260)`, 20 uit elkaar en 16 tussen de rijen.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val gap = 20.dp
                    val columns = ((maxWidth + gap) / (210.dp + gap)).toInt().coerceAtLeast(1)
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        all.chunked(columns).forEach { rowItems ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                                rowItems.forEach { collection ->
                                    CollectionCard(
                                        collection = collection,
                                        watchedKeys = watchedKeys,
                                        pendingDelete = pendingDelete == collection.id,
                                        onOpen = { onOpen(collection.id) },
                                        onAskDelete = { pendingDelete = collection.id },
                                        onCancelDelete = { pendingDelete = null },
                                        onConfirmDelete = {
                                            collections.delete(collection.id)
                                            pendingDelete = null
                                            onPersonalChange()
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(columns - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(ScreenPadding))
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
 * (19 vet, wit) met rechts de telling in cyaan (15 medium). De verwijderactie staat op Apple in het
 * contextmenu; op Windows verschijnt hij als chip in de hoek van het beeld onder de muis.
 */
@Composable
private fun CollectionCard(
    collection: VeyraCollection,
    watchedKeys: Set<String>,
    pendingDelete: Boolean,
    onOpen: () -> Unit,
    onAskDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(16.dp)
    val artUrl = collection.items.firstOrNull()?.posterUrl ?: collection.artworkUrl
    val tint = rememberPosterTint(artUrl)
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
            if (pendingDelete) {
                Row(
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Verwijderen?", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    VeyraChip(text = "Ja", selected = true, onClick = onConfirmDelete)
                    VeyraChip(text = "Nee", onClick = onCancelDelete)
                }
            } else if (hovered) {
                VeyraChip(
                    text = "Verwijderen",
                    onClick = onAskDelete,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                )
            }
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
        Column(Modifier.fillMaxSize().padding(ScreenPadding)) {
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

    Column(Modifier.fillMaxSize().padding(horizontal = ScreenPadding)) {
        Spacer(Modifier.height(ScreenPadding))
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
        if (collection.items.isNotEmpty() && movieItems > 0 && watched == movieItems) {
            Spacer(Modifier.height(10.dp))
            VeyraPill(
                text = "COLLECTIE VOLTOOID · $watched/$movieItems bekeken",
                color = VeyraColors.cyan,
                background = VeyraColors.cyan.copy(alpha = 0.14f),
            )
        }
        collection.description?.let { description ->
            Spacer(Modifier.height(8.dp))
            Text(description, style = MaterialTheme.typography.body1, color = VeyraColors.secondary)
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

        if (ordered.isEmpty()) {
            VeyraEmptyState(
                title = "Nog geen titels",
                message = "Open een film of serie en kies deze collectie op de titelpagina om hem hier toe te voegen.",
                modifier = Modifier.widthIn(max = 640.dp),
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = ScreenPadding),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                items(ordered, key = { it.id }) { entry ->
                    CollectionEntryCell(
                        entry = entry,
                        watched = entry.toCatalogItem().watchedState(watchedKeys),
                        canMove = canMove,
                        pendingDelete = pendingDelete == entry.id,
                        onOpen = { onOpenItem(entry.toCatalogItem()) },
                        onMoveLeft = {
                            if (collection.sortMode == CollectionSortMode.Chronological) {
                                collections.moveChronology(entry.id, collectionId, -1)
                            } else {
                                collections.moveItem(entry.id, collectionId, -1)
                            }
                            onPersonalChange()
                        },
                        onMoveRight = {
                            if (collection.sortMode == CollectionSortMode.Chronological) {
                                collections.moveChronology(entry.id, collectionId, 1)
                            } else {
                                collections.moveItem(entry.id, collectionId, 1)
                            }
                            onPersonalChange()
                        },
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
    }
}

@Composable
private fun CollectionEntryCell(
    entry: CollectionItem,
    watched: WatchedState,
    canMove: Boolean,
    pendingDelete: Boolean,
    onOpen: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onAskDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
) {
    Column {
        PosterCard(item = entry.toCatalogItem(), onClick = onOpen, watched = watched)
        Spacer(Modifier.height(6.dp))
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
}
