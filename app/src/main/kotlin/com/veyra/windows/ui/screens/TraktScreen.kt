package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Tv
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.trakt.TraktContinue
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.trakt.TraktLinkState
import com.veyra.windows.data.trakt.TraktList
import com.veyra.windows.data.trakt.TraktTitle
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.launch

private enum class TraktTab(val title: String) {
    Watchlist("Kijklijst"),
    Continue("Verder kijken"),
    History("Geschiedenis"),
    Ratings("Beoordelingen"),
    Lists("Eigen lijsten"),
}

private fun TraktTitle.toCatalogItem(): CatalogItem? {
    val content = catalogContentId?.split(':') ?: return null
    val id = content.lastOrNull()?.toIntOrNull()?.takeIf { it > 0 } ?: return null
    return CatalogItem(
        id = id,
        kind = if (isMovie) MediaKind.Movie else MediaKind.Series,
        title = title,
        overview = "",
        posterPath = null,
        backdropPath = null,
        year = year?.toString(),
        rating = null,
    )
}

/**
 * Apple's `TraktEntryLabel`: één onderregel -- percent bij een afspeelpunt, anders het cijfer,
 * anders de datum ("Bekeken op ..."); bij een aflevering staat de code ervoor.
 */
private fun TraktTitle.subtitleLine(): String {
    val code = if (kind == "episode") TraktContinue.episodeLine(this) else null
    val detail = when {
        progress != null && progress.isFinite() -> "${progress.toInt()}% bekeken"
        rating != null -> "$rating/10"
        !at.isNullOrBlank() -> "Bekeken op ${at.take(10)}"
        else -> null
    }
    return listOfNotNull(code, detail).joinToString(" · ")
}

/**
 * Trakt (Apple: `Shared/Trakt/TraktLibraryView`, Google TV: `TraktScreens`): je eigen kijklijst,
 * verder kijken, geschiedenis, beoordelingen en eigen lijsten uit je Trakt-account, met knoppen om
 * iets als gezien te markeren, van de kijklijst te halen of een cijfer weg te halen. Koppelen en de
 * geschiedenis synchroniseren gebeuren in Instellingen > Trakt.
 */
@Composable
fun TraktScreen(
    controller: TraktController,
    historyStore: WatchHistoryStore,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenSettings: () -> Unit,
    onPersonalChange: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val linkState = controller.linkState
    val library = controller.library
    var tab by remember { mutableStateOf(TraktTab.Watchlist) }
    var newListName by remember { mutableStateOf("") }
    var openList by remember { mutableStateOf<TraktList?>(null) }
    var listTitles by remember { mutableStateOf<List<TraktTitle>>(emptyList()) }
    var listLoading by remember { mutableStateOf(false) }
    var listName by remember { mutableStateOf("") }
    var listFilter by remember { mutableStateOf("") }
    var listSaving by remember { mutableStateOf(false) }
    // Apple's `TraktLibraryView`: "Oudere kijkgeschiedenis laden" onder de geschiedenis.
    var extraHistory by remember { mutableStateOf<List<TraktTitle>>(emptyList()) }
    var historyPage by remember { mutableIntStateOf(1) }
    var historyHasMore by remember { mutableStateOf(true) }
    var historyLoading by remember { mutableStateOf(false) }
    // Apple's `searchable` in `TraktLibraryView`: een filter binnen de actieve bibliotheektab.
    var libraryFilter by remember { mutableStateOf("") }

    LaunchedEffect(controller.linked) {
        if (controller.linked && !controller.library.loaded && !controller.library.loading) controller.loadLibrary()
    }

    // Apple's lijstpagina's (`VeyraList`): 16 langs de randen, 16 boven en onder.
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(16.dp))
        VeyraSectionTitle(
            text = openList?.name ?: "Trakt",
            subtitle = when {
                !controller.configured -> "Vul eerst je eigen Trakt-app in bij Instellingen > Trakt"
                !controller.linked -> "Koppel je Trakt-account om je lijsten en geschiedenis te zien"
                openList != null -> "${listTitles.size} titels op deze lijst"
                else -> "Je kijklijst, verder kijken, geschiedenis en lijsten uit Trakt"
            },
        )
        Spacer(Modifier.height(14.dp))

        when {
            !controller.configured -> {
                VeyraEmptyState(
                    title = "Trakt is niet ingesteld",
                    message = "Trakt is een vrijwillige koppeling met je eigen account. Maak een gratis Trakt-app aan en vul de client-id en het geheim in bij Instellingen > Trakt.",
                    modifier = Modifier.widthIn(max = 640.dp),
                    action = { VeyraButton(text = "Naar Instellingen > Trakt", onClick = onOpenSettings) },
                )
            }
            !controller.linked && linkState !is TraktLinkState.Waiting -> {
                VeyraEmptyState(
                    title = "Trakt is niet gekoppeld",
                    message = "Koppel je account met een code op auth.trakt.tv. Je kiest zelf of je kijkgeschiedenis geupload en geimporteerd wordt.",
                    modifier = Modifier.widthIn(max = 640.dp),
                    action = {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            VeyraButton(
                                text = if (controller.busy) "Bezig…" else "Koppelen met Trakt",
                                enabled = !controller.busy,
                                onClick = {
                                    scope.launch {
                                        controller.link()
                                        if (controller.linked) controller.syncOnStart(historyStore)
                                    }
                                },
                            )
                            VeyraButton(text = "Naar Instellingen > Trakt", onClick = onOpenSettings)
                        }
                    },
                )
            }
            linkState is TraktLinkState.Waiting -> {
                val code = linkState.code
                Column(
                    modifier = Modifier.widthIn(max = 640.dp).clip(RoundedCornerShape(18.dp)).veyraCard(radius = 18.dp).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Koppelen met Trakt", style = androidx.compose.material.MaterialTheme.typography.h4, color = Color.White)
                    Text(
                        text = "Open ${code.activationUrl} en voer deze code in: ${code.userCode}",
                        color = VeyraColors.ice,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Veyra wacht tot je de code hebt goedgekeurd. De code verloopt over ${code.expiresIn / 60} minuten.",
                        color = VeyraColors.secondary,
                        fontSize = 12.sp,
                    )
                    VeyraChip(text = "Annuleren", onClick = { controller.cancelLink() })
                }
            }
            else -> {
                if (openList != null) {
                    val list = openList
                    // Apple's `TraktListView`: de lijst als kale regels, met daaronder "Lijst beheren"
                    // (naam opslaan, lijst verwijderen, vernieuwen) en een zoekveld binnen de lijst.
                    VeyraChip(text = "‹ Terug", onClick = { openList = null; listTitles = emptyList(); listFilter = "" })
                    Spacer(Modifier.height(10.dp))
                    val query = listFilter.trim()
                    val shownTitles = if (query.isEmpty()) {
                        listTitles
                    } else {
                        listTitles.filter {
                            it.title.contains(query, ignoreCase = true) || it.year?.toString() == query
                        }
                    }
                    VeyraTextField(
                        value = listFilter,
                        onValueChange = { listFilter = it.take(80) },
                        placeholder = "Zoek in deze lijst",
                        modifier = Modifier.widthIn(max = 360.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    if (listLoading) {
                        VeyraLoading("Lijst laden…")
                    } else if (listTitles.isEmpty()) {
                        VeyraEmptyState(title = "Deze lijst is leeg", message = "Voeg titels toe aan deze lijst in Trakt; ze verschijnen hier.")
                    } else if (shownTitles.isEmpty()) {
                        VeyraEmptyState(
                            title = "Geen treffers",
                            message = "Geen treffer voor “$query” in deze lijst.",
                            modifier = Modifier.widthIn(max = 640.dp),
                        )
                    } else {
                        TraktRowsList(
                            titles = shownTitles,
                            onOpen = { title -> title.toCatalogItem()?.let(onOpenItem) },
                            actions = { title ->
                                VeyraChip(
                                    text = "Verwijderen",
                                    onClick = {
                                        if (list != null) {
                                            scope.launch {
                                                if (controller.toggleListItem(list.id, title, false).isSuccess) {
                                                    listTitles = listTitles.filterNot { it.key() == title.key() }
                                                }
                                            }
                                        }
                                    },
                                )
                            },
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Column(
                        modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp)).veyraCard(radius = 18.dp).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Lijst beheren", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        VeyraTextField(
                            value = listName,
                            onValueChange = { listName = it.take(100) },
                            placeholder = "Naam",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            VeyraButton(
                                text = "Naam opslaan",
                                enabled = !listSaving && list != null &&
                                    listName.trim().isNotEmpty() && listName.trim() != list.name,
                                onClick = {
                                    val target = list ?: return@VeyraButton
                                    val cleaned = listName.trim()
                                    listSaving = true
                                    scope.launch {
                                        if (controller.renameList(target.id, cleaned).isSuccess) {
                                            openList = target.copy(name = cleaned)
                                            controller.loadLibrary()
                                        }
                                        listSaving = false
                                    }
                                },
                            )
                            VeyraButton(
                                text = "Vernieuwen",
                                prominent = false,
                                enabled = !listSaving && list != null,
                                onClick = {
                                    val target = list ?: return@VeyraButton
                                    listLoading = true
                                    scope.launch {
                                        listTitles = controller.listItems(target.id).getOrDefault(emptyList())
                                        listLoading = false
                                    }
                                },
                            )
                        }
                        VeyraButton(
                            text = "Lijst verwijderen",
                            prominent = false,
                            destructive = true,
                            enabled = !listSaving && list != null,
                            onClick = {
                                val target = list ?: return@VeyraButton
                                scope.launch {
                                    if (controller.deleteList(target.id).isSuccess) {
                                        openList = null
                                        listTitles = emptyList()
                                        listFilter = ""
                                        controller.loadLibrary()
                                    }
                                }
                            },
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    ) {
                        TraktTab.entries.forEach { entry ->
                            VeyraChip(
                                text = entry.title,
                                selected = tab == entry,
                                onClick = { tab = entry; libraryFilter = "" },
                            )
                        }
                        VeyraChip(text = if (library.loading) "Verversen…" else "Verversen", onClick = {
                            if (!library.loading) scope.launch { controller.loadLibrary() }
                        })
                        VeyraChip(
                            text = if (controller.busy) "Synchroniseren…" else "Geschiedenis synchroniseren",
                            onClick = {
                                scope.launch {
                                    controller.syncHistory(historyStore)
                                    controller.loadLibrary()
                                    onPersonalChange()
                                }
                            },
                        )
                    }
                    if (!controller.message.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(controller.message.orEmpty(), color = VeyraColors.secondary, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    if (library.loading && !library.loaded) {
                        VeyraLoading("Trakt-bibliotheek laden…")
                    } else {
                        library.error?.let { error ->
                            Spacer(Modifier.height(6.dp))
                            Text(error, color = VeyraColors.amber, fontSize = 12.sp)
                        }
                        val query = libraryFilter.trim()
                        if (tab != TraktTab.Lists) {
                            VeyraTextField(
                                value = libraryFilter,
                                onValueChange = { libraryFilter = it.take(80) },
                                placeholder = "Zoek in ${tab.title.lowercase()}",
                                modifier = Modifier.widthIn(max = 360.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        when (tab) {
                            TraktTab.Watchlist -> TraktRowsList(
                                titles = filterTraktTitles(library.watchlist, query),
                                emptyTitle = traktEmptyTitle(query, library.watchlist) ?: "Je Trakt-kijklijst is leeg",
                                emptyMessage = traktEmptyMessage(query, library.watchlist) ?: "Zet titels op je Trakt-kijklijst en ververs deze pagina.",
                                onOpen = { title -> title.toCatalogItem()?.let(onOpenItem) },
                                actions = { title ->
                                    VeyraChip(
                                        text = "Gezien",
                                        onClick = { scope.launch { controller.markWatched(title, true) } },
                                    )
                                    VeyraChip(
                                        text = "Van kijklijst",
                                        onClick = { scope.launch { controller.removeWatchlistItem(title) } },
                                    )
                                },
                            )
                            TraktTab.Continue -> TraktRowsList(
                                titles = filterTraktTitles(library.continueWatching, query),
                                emptyTitle = traktEmptyTitle(query, library.continueWatching) ?: "Niets om verder te kijken",
                                emptyMessage = traktEmptyMessage(query, library.continueWatching) ?: "Series en films waarmee je op Trakt bezig bent, staan hier.",
                                onOpen = { title -> title.toCatalogItem()?.let(onOpenItem) },
                                actions = { title ->
                                    if (title.playbackId != null) {
                                        VeyraChip(
                                            text = "Afspeelpunt wissen",
                                            onClick = { scope.launch { controller.removePlaybackItem(title.playbackId) } },
                                        )
                                    }
                                },
                            )
                            TraktTab.History -> TraktRowsList(
                                titles = filterTraktTitles(library.history + extraHistory, query),
                                emptyTitle = traktEmptyTitle(query, library.history + extraHistory) ?: "Nog geen geschiedenis op Trakt",
                                emptyMessage = traktEmptyMessage(query, library.history + extraHistory) ?: "Wat je op Trakt of in Veyra uitkeek en uploadt, komt hier te staan.",
                                onOpen = { title -> title.toCatalogItem()?.let(onOpenItem) },
                                actions = { title ->
                                    VeyraChip(
                                        text = "Ongezien",
                                        onClick = { scope.launch { controller.markWatched(title, false) } },
                                    )
                                },
                                footer = if (historyHasMore && library.history.size >= 100) {
                                    {
                                        VeyraChip(
                                            text = if (historyLoading) "Laden…" else "Oudere kijkgeschiedenis laden",
                                            enabled = !historyLoading,
                                            modifier = Modifier.padding(top = 8.dp),
                                            onClick = {
                                                historyLoading = true
                                                scope.launch {
                                                    controller.historyPage(historyPage + 1).onSuccess { (next, more) ->
                                                        val existing = (library.history + extraHistory).map { it.key() }.toSet()
                                                        extraHistory = extraHistory + next.filterNot { it.key() in existing }
                                                        historyPage += 1
                                                        historyHasMore = more
                                                    }
                                                    historyLoading = false
                                                }
                                            },
                                        )
                                    }
                                } else null,
                            )
                            TraktTab.Ratings -> TraktRowsList(
                                titles = filterTraktTitles(library.ratings, query),
                                emptyTitle = traktEmptyTitle(query, library.ratings) ?: "Nog geen beoordelingen",
                                emptyMessage = traktEmptyMessage(query, library.ratings) ?: "Geef titels een cijfer op de titelpagina of op Trakt; ze komen hier bij elkaar.",
                                onOpen = { title -> title.toCatalogItem()?.let(onOpenItem) },
                                actions = { title ->
                                    VeyraChip(
                                        text = "Cijfer weg",
                                        onClick = { scope.launch { controller.rate(title, null) } },
                                    )
                                },
                            )
                            TraktTab.Lists -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    VeyraTextField(
                                        value = newListName,
                                        onValueChange = { newListName = it.take(100) },
                                        placeholder = "Nieuwe lijstnaam",
                                        modifier = Modifier.weight(1f).widthIn(max = 360.dp),
                                    )
                                    VeyraButton(
                                        text = "Lijst maken",
                                        enabled = newListName.isNotBlank(),
                                        onClick = {
                                            val name = newListName.trim()
                                            scope.launch {
                                                if (controller.createList(name).isSuccess) newListName = ""
                                            }
                                        },
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                                if (library.lists.isEmpty()) {
                                    VeyraEmptyState(
                                        title = "Nog geen eigen lijsten",
                                        message = "Maak een lijst op Trakt of hierboven; je titels blijven in je Trakt-account.",
                                    )
                                } else {
                                    Column(
                                        modifier = Modifier.verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        library.lists.forEach { list ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)
                                                    .clip(RoundedCornerShape(14.dp)).veyraCard(radius = 14.dp).padding(14.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(list.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                                    Text(
                                                        "${list.itemCount} titels · ${if (list.privacy == "public") "openbaar" else "privé"}",
                                                        color = VeyraColors.faint,
                                                        fontSize = 12.sp,
                                                    )
                                                }
                                                VeyraChip(
                                                    text = "Openen",
                                                    onClick = {
                                                        openList = list
                                                        listName = list.name
                                                        listFilter = ""
                                                        listLoading = true
                                                        scope.launch {
                                                            listTitles = controller.listItems(list.id).getOrDefault(emptyList())
                                                            listLoading = false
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
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

private fun TraktTitle.key(): String = "$kind:${tmdbId ?: title}:${season ?: 0}:${number ?: 0}:${showTmdbId ?: 0}"

private fun filterTraktTitles(titles: List<TraktTitle>, query: String): List<TraktTitle> {
    if (query.isEmpty()) return titles
    return titles.filter {
        it.title.contains(query, ignoreCase = true) || it.year?.toString() == query
    }
}

private fun traktEmptyTitle(query: String, source: List<TraktTitle>): String? =
    if (query.isNotEmpty() && source.isNotEmpty()) "Geen treffers" else null

private fun traktEmptyMessage(query: String, source: List<TraktTitle>): String? =
    if (query.isNotEmpty() && source.isNotEmpty()) "Geen treffer voor “$query”." else null

@Composable
private fun TraktRowsList(
    titles: List<TraktTitle>,
    onOpen: (TraktTitle) -> Unit,
    emptyTitle: String = "Niets te zien",
    emptyMessage: String = "Deze lijst van Trakt is leeg.",
    actions: @Composable (TraktTitle) -> Unit,
    footer: (@Composable () -> Unit)? = null,
) {
    if (titles.isEmpty()) {
        VeyraEmptyState(title = emptyTitle, message = emptyMessage, modifier = Modifier.widthIn(max = 640.dp))
        return
    }
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        titles.forEach { title ->
            // Apple's `TraktEntryLabel` in een `VeyraList`: een kale lijstregel met 24 tussen
            // het icoon en de tekst en 10 boven/onder, zonder kaartvlak.
            Row(
                modifier = Modifier.fillMaxWidth().widthIn(max = 820.dp)
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                // Apple's `TraktEntryLabel`: film- of televisie-icoon links, daar de titel en de onderregel.
                Icon(
                    imageVector = when (title.kind) {
                        "movie" -> Icons.Filled.Movie
                        "show", "episode" -> Icons.Filled.Tv
                        else -> Icons.Filled.Movie
                    },
                    contentDescription = null,
                    tint = VeyraColors.secondary,
                    modifier = Modifier.size(20.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(title.title.ifBlank { "Zonder titel" }, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(title.subtitleLine(), color = VeyraColors.faint, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (title.toCatalogItem() != null) {
                        VeyraChip(text = "Openen", onClick = { onOpen(title) })
                    }
                    actions(title)
                }
            }
        }
        footer?.invoke()
    }
}
