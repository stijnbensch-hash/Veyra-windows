@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.mdblist.MdbListController
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.shelves.ShelfSource
import com.veyra.windows.data.shelves.ShelvesController
import com.veyra.windows.data.shelves.TmdbDiscoverQuery
import com.veyra.windows.data.shelves.TmdbPreset
import com.veyra.windows.data.shelves.UserShelf
import com.veyra.windows.data.shelves.UserShelfLogic
import com.veyra.windows.data.shelves.VeyraCuratedCatalog
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.trakt.TraktList
import com.veyra.windows.data.trakt.TraktPublicShelf
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Instellingen > Eigen planken (Apple: `VeyraShelvesSettingsView`, Google TV:
 * `ShelvesSettingsScreen`): de boom van eigen planken en mappen beheren en kant-en-klare
 * planken toevoegen uit de Veyra-bibliotheek, TMDB, MDBList, Trakt en eigen collecties.
 * Elke wijziging gaat meteen naar `shelves.json` en naar Home.
 */
@Composable
fun ShelvesSettingsSection(
    controller: ShelvesController,
    trakt: TraktController,
    mdbList: MdbListController,
    collectionsStore: CollectionsStore,
    client: TmdbClient,
    onPersonalChange: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var newFolder by remember { mutableStateOf("") }
    var showLibrary by remember { mutableStateOf(false) }
    var openCategory by remember { mutableStateOf<String?>(null) }
    var showTmdbDiscover by remember { mutableStateOf(false) }
    var showTmdbCollection by remember { mutableStateOf(false) }
    var showTrakt by remember { mutableStateOf(false) }
    var showCollecties by remember { mutableStateOf(false) }
    var traktLists by remember { mutableStateOf<List<TraktList>>(emptyList()) }
    var traktListsLoaded by remember { mutableStateOf(false) }
    var publicLink by remember { mutableStateOf("") }
    var publicBusy by remember { mutableStateOf(false) }
    var collectionId by remember { mutableStateOf("") }
    var collectionName by remember { mutableStateOf("") }
    var discoverTitle by remember { mutableStateOf("") }
    var discoverKind by remember { mutableStateOf("Movie") }
    var discoverSort by remember { mutableStateOf("popularity.desc") }
    var discoverMinVotes by remember { mutableStateOf("100") }
    var discoverMinRating by remember { mutableStateOf("") }
    var discoverLanguage by remember { mutableStateOf("") }
    var discoverYearFrom by remember { mutableStateOf("") }
    var discoverYearTo by remember { mutableStateOf("") }
    var localMessage by remember { mutableStateOf<String?>(null) }

    fun changed() = onPersonalChange()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ShelfSettingsCard("Eigen planken en mappen") {
            Text(
                text = "Planken staan op Home als eigen rij. Een map groepeert planken en kan zelf weer " +
                    "in een map staan (maximaal ${UserShelfLogic.MAX_DEPTH} niveaus). Elke plank haalt de " +
                    "titels uit TMDB, MDBList, Trakt, een eigen collectie of de Veyra-plankenbibliotheek.",
                color = VeyraColors.secondary,
                fontSize = 12.sp,
                modifier = Modifier.widthIn(max = 640.dp),
            )
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VeyraTextField(
                    value = newFolder,
                    onValueChange = { newFolder = it.take(UserShelfLogic.MAX_TITLE) },
                    placeholder = "Naam van een nieuwe map",
                    modifier = Modifier.widthIn(max = 420.dp).weight(1f),
                )
                VeyraButton(
                    text = "Map toevoegen",
                    enabled = newFolder.isNotBlank(),
                    onClick = {
                        if (controller.addFolder(newFolder)) {
                            newFolder = ""
                            changed()
                        }
                    },
                )
            }
            (localMessage ?: controller.message)?.takeIf { it.isNotBlank() }?.let { note ->
                Spacer(Modifier.height(8.dp))
                Text(note, color = VeyraColors.amber, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                VeyraChip(text = "Melding sluiten", onClick = {
                    localMessage = null
                    controller.clearMessage()
                })
            }
            Spacer(Modifier.height(14.dp))
            if (controller.shelves.isEmpty()) {
                Text("Nog geen planken of mappen. Voeg er hieronder een toe.", color = VeyraColors.faint, fontSize = 12.sp)
            } else {
                controller.shelves.forEachIndexed { index, item ->
                    ShelfTreeRow(
                        item = item,
                        depth = 0,
                        index = index,
                        count = controller.shelves.size,
                        controller = controller,
                        onChanged = { changed() },
                    )
                }
            }
        }

        ShelfSettingsCard("Nieuwe plank") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VeyraChip(
                    text = "Uit de Veyra-bibliotheek",
                    selected = showLibrary,
                    onClick = { showLibrary = !showLibrary },
                )
                VeyraChip(
                    text = "TMDB-lijsten",
                    selected = openCategory == "__tmdb",
                    onClick = { openCategory = if (openCategory == "__tmdb") null else "__tmdb" },
                )
                VeyraChip(
                    text = "TMDB-ontdekking",
                    selected = showTmdbDiscover,
                    onClick = {
                        showTmdbDiscover = !showTmdbDiscover
                        showTmdbCollection = false
                        showTrakt = false
                        showCollecties = false
                    },
                )
                VeyraChip(
                    text = "TMDB-filmreeks",
                    selected = showTmdbCollection,
                    onClick = {
                        showTmdbCollection = !showTmdbCollection
                        showTmdbDiscover = false
                        showTrakt = false
                        showCollecties = false
                    },
                )
                VeyraChip(
                    text = "Trakt",
                    selected = showTrakt,
                    onClick = {
                        showTrakt = !showTrakt
                        showTmdbDiscover = false
                        showTmdbCollection = false
                        showCollecties = false
                    },
                )
                VeyraChip(
                    text = "MDBList",
                    selected = openCategory == "__mdb",
                    onClick = { openCategory = if (openCategory == "__mdb") null else "__mdb" },
                )
                VeyraChip(
                    text = "Collecties",
                    selected = showCollecties,
                    onClick = {
                        showCollecties = !showCollecties
                        showTmdbDiscover = false
                        showTmdbCollection = false
                        showTrakt = false
                    },
                )
            }
            Spacer(Modifier.height(12.dp))

            if (showLibrary) {
                val categories = remember { VeyraCuratedCatalog.categories() }
                Text("Veyra-bibliotheek", color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Kant-en-klare planken en mappen: genres, filmreeksen, decennia, streamingdiensten, " +
                        "studio's, regisseurs, thema's en wereldcinema.",
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                categories.forEach { category ->
                    val open = openCategory == category.id
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .veyraCard(radius = 12.dp)
                            .padding(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(category.title, color = Color.White, fontSize = 13.sp)
                                Text(category.subtitle, color = VeyraColors.faint, fontSize = 11.sp)
                            }
                            Spacer(Modifier.width(8.dp))
                            VeyraChip(
                                text = "Map toevoegen",
                                onClick = {
                                    if (controller.addCuratedCategory(category.id)) changed()
                                },
                            )
                            Spacer(Modifier.width(6.dp))
                            VeyraChip(
                                text = if (open) "Verbergen" else "${category.shelves.size} planken",
                                selected = open,
                                onClick = { openCategory = if (open) null else category.id },
                            )
                        }
                        if (open) {
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                category.shelves.forEach { shelf ->
                                    VeyraChip(
                                        text = "+ ${shelf.title}",
                                        onClick = {
                                            if (controller.addCuratedShelf(shelf.id)) changed()
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (openCategory == "__tmdb") {
                Text("Vaste TMDB-lijsten", color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TmdbPreset.entries.forEach { preset ->
                        VeyraChip(text = "+ ${preset.title}", onClick = {
                            if (controller.addShelf(preset.title, ShelfSource.Tmdb(preset))) changed()
                        })
                    }
                }
            }

            if (openCategory == "__mdb") {
                Text("MDBList-lijsten", color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                if (!mdbList.hasKey) {
                    Text(
                        "Stel eerst je MDBList-sleutel in bij Instellingen > Metadata (MDBList).",
                        color = VeyraColors.secondary,
                        fontSize = 12.sp,
                    )
                } else if (mdbList.lists.isEmpty()) {
                    Text(
                        "Kies eerst een paar MDBList-lijsten bij Instellingen > Metadata (MDBList).",
                        color = VeyraColors.secondary,
                        fontSize = 12.sp,
                    )
                } else {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        mdbList.lists.forEach { list ->
                            VeyraChip(text = "+ ${list.name}", onClick = {
                                if (controller.addShelf(list.name, ShelfSource.Mdb(list.id, list.name))) changed()
                            })
                        }
                    }
                }
            }

            if (showTmdbDiscover) {
                Text("Eigen TMDB-ontdekking", color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VeyraChip(text = "Films", selected = discoverKind == "Movie", onClick = { discoverKind = "Movie" })
                    VeyraChip(text = "Series", selected = discoverKind == "Series", onClick = { discoverKind = "Series" })
                    VeyraChip(
                        text = "Populair",
                        selected = discoverSort == "popularity.desc",
                        onClick = { discoverSort = "popularity.desc" },
                    )
                    VeyraChip(
                        text = "Best beoordeeld",
                        selected = discoverSort == "vote_average.desc",
                        onClick = { discoverSort = "vote_average.desc" },
                    )
                }
                Spacer(Modifier.height(8.dp))
                VeyraTextField(
                    value = discoverTitle,
                    onValueChange = { discoverTitle = it.take(UserShelfLogic.MAX_TITLE) },
                    placeholder = "Titel van de plank",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VeyraTextField(
                        value = discoverMinVotes,
                        onValueChange = { discoverMinVotes = it.filter(Char::isDigit).take(7) },
                        placeholder = "Min. stemmen",
                        modifier = Modifier.weight(1f),
                    )
                    VeyraTextField(
                        value = discoverMinRating,
                        onValueChange = { discoverMinRating = it.filter { ch -> ch.isDigit() || ch == '.' }.take(3) },
                        placeholder = "Min. cijfer",
                        modifier = Modifier.weight(1f),
                    )
                    VeyraTextField(
                        value = discoverLanguage,
                        onValueChange = { discoverLanguage = it.filter(Char::isLetter).take(2).lowercase() },
                        placeholder = "Taal (nl, ja…)",
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VeyraTextField(
                        value = discoverYearFrom,
                        onValueChange = { discoverYearFrom = it.filter(Char::isDigit).take(4) },
                        placeholder = "Jaar van",
                        modifier = Modifier.weight(1f),
                    )
                    VeyraTextField(
                        value = discoverYearTo,
                        onValueChange = { discoverYearTo = it.filter(Char::isDigit).take(4) },
                        placeholder = "Jaar tot",
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                VeyraButton(text = "Plank toevoegen", onClick = {
                    val query = TmdbDiscoverQuery(
                        sortBy = discoverSort,
                        voteCountGte = discoverMinVotes.toIntOrNull(),
                        voteAverageGte = discoverMinRating.toDoubleOrNull(),
                        originalLanguage = discoverLanguage.takeIf { it.isNotBlank() },
                        yearFrom = discoverYearFrom.toIntOrNull(),
                        yearTo = discoverYearTo.toIntOrNull(),
                        pages = 2,
                    )
                    val title = discoverTitle.trim().ifBlank {
                        buildString {
                            append(if (discoverKind == "Series") "Series" else "Films")
                            if (discoverLanguage.isNotBlank()) append(" · ${discoverLanguage.uppercase()}")
                            append(" · ontdekking")
                        }
                    }
                    if (controller.addShelf(title, ShelfSource.TmdbDiscover(query, discoverKind))) {
                        discoverTitle = ""
                        changed()
                    }
                })
            }

            if (showTmdbCollection) {
                Text("TMDB-filmreeks", color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Vul het TMDB-nummer van de filmreeks in (bijv. 10 voor Star Wars). De naam komt uit TMDB.",
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    VeyraTextField(
                        value = collectionId,
                        onValueChange = { collectionId = it.filter(Char::isDigit).take(9) },
                        placeholder = "TMDB-filmreeksnummer",
                        modifier = Modifier.weight(1f),
                    )
                    VeyraTextField(
                        value = collectionName,
                        onValueChange = { collectionName = it.take(UserShelfLogic.MAX_TITLE) },
                        placeholder = "Naam (optioneel)",
                        modifier = Modifier.weight(1f),
                    )
                    VeyraButton(
                        text = "Toevoegen",
                        enabled = collectionId.toIntOrNull() != null,
                        onClick = {
                            val id = collectionId.toIntOrNull() ?: return@VeyraButton
                            val typed = collectionName.trim()
                            scope.launch {
                                val name = typed.ifBlank {
                                    try {
                                        client.collection(id)?.name.orEmpty()
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        ""
                                    }
                                }
                                if (name.isBlank()) {
                                    localMessage = "Die TMDB-filmreeks is niet gevonden. Controleer het nummer of je netwerk."
                                    return@launch
                                }
                                if (controller.addShelf(name, ShelfSource.TmdbCollection(id, name))) {
                                    collectionId = ""
                                    collectionName = ""
                                    localMessage = null
                                    changed()
                                }
                            }
                        },
                    )
                }
            }

            if (showTrakt) {
                Text("Trakt", color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                if (trakt.linked) {
                    LaunchedEffect(showTrakt) {
                        if (!traktListsLoaded) {
                            traktLists = trakt.personalListsNow()
                            traktListsLoaded = true
                        }
                    }
                    Text(
                        "Je eigen Trakt-lijsten" + (if (traktLists.isEmpty()) "" else " (${traktLists.size})"),
                        color = VeyraColors.secondary,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    if (traktLists.isEmpty()) {
                        Text("Geen eigen lijsten gevonden (of Trakt gaf geen antwoord).", color = VeyraColors.faint, fontSize = 12.sp)
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            traktLists.forEach { list ->
                                VeyraChip(text = "+ ${list.name}", onClick = {
                                    if (controller.addShelf(list.name, ShelfSource.Trakt(list.id, list.name))) changed()
                                })
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    VeyraChip(text = "Lijsten opnieuw laden", onClick = { traktListsLoaded = false })
                } else {
                    Text("Koppel eerst Trakt bij Instellingen > Account (Trakt).", color = VeyraColors.secondary, fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                Text("Openbare Trakt-lijst", color = Color.White, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Plak een trakt.tv-link naar een openbare lijst (…/lists/12345) of het lijstnummer.",
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    VeyraTextField(
                        value = publicLink,
                        onValueChange = { publicLink = it.take(200) },
                        placeholder = "https://trakt.tv/users/…/lists/…",
                        modifier = Modifier.weight(1f),
                    )
                    VeyraButton(
                        text = if (publicBusy) "Ophalen…" else "Toevoegen",
                        enabled = !publicBusy && publicLink.isNotBlank(),
                        onClick = {
                            val id = TraktPublicShelf.listId(publicLink)
                            if (id == null) {
                                localMessage = "Geen lijstnummer gevonden in die link."
                                return@VeyraButton
                            }
                            localMessage = null
                            publicBusy = true
                            scope.launch {
                                val info = trakt.publicListInfoNow(id)
                                publicBusy = false
                                when {
                                    info == null -> localMessage =
                                        "Die openbare lijst is niet gevonden (of Trakt is niet ingesteld in Instellingen > Account)."
                                    !info.isPublic -> localMessage = "Die Trakt-lijst is niet openbaar."
                                    controller.addShelf(info.name, ShelfSource.TraktPublic(id, info.name)) -> {
                                        publicLink = ""
                                        changed()
                                    }
                                    else -> Unit
                                }
                            }
                        },
                    )
                }
            }

            if (showCollecties) {
                Text("Eigen collecties", color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                val collections = collectionsStore.all()
                if (collections.isEmpty()) {
                    Text("Je hebt nog geen collecties. Maak er een bij Collecties.", color = VeyraColors.secondary, fontSize = 12.sp)
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        collections.forEach { collection ->
                            VeyraChip(text = "+ ${collection.name}", onClick = {
                                if (controller.addShelf(collection.name, ShelfSource.Collection(collection.id, collection.name))) changed()
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfTreeRow(
    item: UserShelf,
    depth: Int,
    index: Int,
    count: Int,
    controller: ShelvesController,
    onChanged: () -> Unit,
) {
    var editing by remember(item.id) { mutableStateOf(false) }
    var moving by remember(item.id) { mutableStateOf(false) }
    var title by remember(item.id, item.title) { mutableStateOf(item.title) }
    var image by remember(item.id, item.image) { mutableStateOf(item.image.orEmpty()) }
    val folders = remember(controller.shelves, item.id) { UserShelfLogic.targets(controller.shelves, item.id) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 18).dp, bottom = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .veyraCard(radius = 12.dp)
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = (if (item.isFolder) "Map · " else "") + item.title,
                    color = if (item.enabled) Color.White else VeyraColors.faint,
                    fontSize = 13.sp,
                )
                Text(
                    text = if (item.enabled) item.folderDetail else "Uit · ${item.folderDetail}",
                    color = VeyraColors.faint,
                    fontSize = 11.sp,
                )
            }
            Spacer(Modifier.width(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                VeyraChip(
                    text = if (item.enabled) "Aan" else "Uit",
                    selected = item.enabled,
                    onClick = {
                        if (controller.setEnabled(item.id, !item.enabled)) onChanged()
                    },
                )
                VeyraChip(text = "↑", enabled = index > 0, onClick = {
                    if (controller.move(item.id, -1)) onChanged()
                })
                VeyraChip(text = "↓", enabled = index < count - 1, onClick = {
                    if (controller.move(item.id, 1)) onChanged()
                })
                VeyraChip(text = "Bewerken", selected = editing, onClick = { editing = !editing })
                VeyraChip(text = "Naar map", selected = moving, onClick = { moving = !moving })
                VeyraChip(text = "Wissen", onClick = {
                    if (controller.remove(item.id)) onChanged()
                })
            }
        }
        if (editing) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                VeyraTextField(
                    value = title,
                    onValueChange = { title = it.take(UserShelfLogic.MAX_TITLE) },
                    placeholder = "Naam",
                    modifier = Modifier.weight(1f),
                )
                VeyraTextField(
                    value = image,
                    onValueChange = { image = it.take(UserShelfLogic.MAX_IMAGE) },
                    placeholder = "Eigen afbeelding (https-adres)",
                    modifier = Modifier.weight(1f),
                )
                VeyraButton(text = "Opslaan", enabled = title.isNotBlank(), onClick = {
                    val okTitle = controller.rename(item.id, title)
                    val okImage = controller.setImage(item.id, image.trim().ifBlank { null })
                    if (okTitle || okImage) {
                        editing = false
                        onChanged()
                    }
                })
            }
        }
        if (moving) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (folders.isEmpty()) "Nog geen mappen om naar te verplaatsen. Maak er eerst een aan." else "Verplaats naar:",
                color = VeyraColors.secondary,
                fontSize = 11.sp,
            )
            Spacer(Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                VeyraChip(text = "Hoofdniveau", onClick = {
                    if (controller.moveInto(item.id, null)) {
                        moving = false
                        onChanged()
                    }
                })
                folders.forEach { (folder, folderDepth) ->
                    VeyraChip(
                        text = "Map · " + "› ".repeat(folderDepth) + folder.title,
                        onClick = {
                            if (controller.moveInto(item.id, folder.id)) {
                                moving = false
                                onChanged()
                            }
                        },
                    )
                }
            }
        }
    }
    if (item.isFolder) {
        item.children.forEachIndexed { childIndex, child ->
            ShelfTreeRow(
                item = child,
                depth = depth + 1,
                index = childIndex,
                count = item.children.size,
                controller = controller,
                onChanged = onChanged,
            )
        }
    }
}

@Composable
private fun ShelfSettingsCard(title: String, content: @Composable () -> Unit) {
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