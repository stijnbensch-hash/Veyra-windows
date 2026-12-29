package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.ProviderCountry
import com.veyra.windows.data.StreamingProvider
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.home.StreamingStore
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.CancellationException

/**
 * Instellingen > Home > Streamingdiensten (Apple: `VeyraStreamingSettingsView` in
 * `Shared/Bento/VeyraStreamingSettingsView.swift`): je lijst diensten voor de rij bovenaan Home,
 * op volgorde zetten, een dienst aanpassen (naam en eigen logo via https-adres) of verwijderen,
 * diensten uit een gekozen land toevoegen (`VeyraStreamingProviderPickerView`), en de
 * standaardlijst herstellen. Zonder eigen lijst toont de lijst de standaarddiensten van TMDB.
 */
@Composable
fun StreamingSettingsSection(
    store: StreamingStore,
    client: TmdbClient,
    onChanged: () -> Unit,
    /** "Logo's in wit tonen" (Apple: `VeyraStreamingLogoStyle.whiteKey`). */
    logosWhite: Boolean = false,
    onLogosWhiteChange: (Boolean) -> Unit = {},
) {
    var entries by remember { mutableStateOf<List<StreamingProvider>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var usingCustom by remember { mutableStateOf(store.entries != null) }
    var reload by remember { mutableIntStateOf(0) }

    // De editor van één dienst.
    var editingId by remember { mutableStateOf<Int?>(null) }
    var editName by remember { mutableStateOf("") }
    var editLogoUrl by remember { mutableStateOf("") }
    var editMessage by remember { mutableStateOf<String?>(null) }

    // De landkiezer ("Diensten in jouw regio").
    var adding by remember { mutableStateOf(false) }
    var countries by remember { mutableStateOf<List<ProviderCountry>>(emptyList()) }
    var loadingCountries by remember { mutableStateOf(false) }
    var selectedCountry by remember { mutableStateOf(client.watchRegion) }
    var options by remember { mutableStateOf<List<StreamingProvider>>(emptyList()) }
    var loadingOptions by remember { mutableStateOf(false) }
    var optionsError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(client, reload) {
        loading = true
        error = null
        try {
            entries = store.entries ?: client.streamingProviders()
            usingCustom = store.entries != null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "De streamingdiensten konden niet worden geladen."
            entries = store.entries.orEmpty()
        }
        loading = false
    }

    LaunchedEffect(adding, client) {
        if (!adding || countries.isNotEmpty()) return@LaunchedEffect
        loadingCountries = true
        try {
            countries = client.availableProviderCountries()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Zonder landenlijst blijft het huidige land werken; de lijst probeert het opnieuw bij heropenen.
        }
        loadingCountries = false
    }

    LaunchedEffect(adding, selectedCountry, client) {
        if (!adding) return@LaunchedEffect
        loadingOptions = true
        optionsError = null
        try {
            options = client.selectableProviders(selectedCountry)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            options = emptyList()
            optionsError = failure.message ?: "De diensten konden niet worden geladen."
        }
        loadingOptions = false
    }

    fun persist(list: List<StreamingProvider>) {
        store.save(list)
        entries = list
        usingCustom = true
        onChanged()
    }

    fun move(index: Int, by: Int) {
        val target = index + by
        if (index !in entries.indices || target !in entries.indices) return
        val list = entries.toMutableList()
        val item = list.removeAt(index)
        list.add(target, item)
        persist(list)
    }

    fun openEditor(entry: StreamingProvider) {
        editingId = entry.id
        editName = entry.name
        editLogoUrl = entry.customLogo.orEmpty()
        editMessage = null
    }

    val available = options.filter { option -> entries.none { it.id == option.id } }
    val selectedCountryName = countries.firstOrNull { it.code == selectedCountry }?.name ?: selectedCountry
    val editing = editingId?.let { id -> entries.firstOrNull { it.id == id } }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Kies een dienst om de naam of het logo aan te passen, of om hem te verwijderen. " +
                "De rij op Home past zich meteen aan. Beschikbaarheid van streamingdiensten: JustWatch via TMDB. " +
                "Namen en logo's zijn eigendom van de betreffende diensten.",
            color = VeyraColors.secondary,
            fontSize = 12.sp,
        )
        Text(
            text = if (usingCustom) "Op dit toestel: je eigen lijst" else "Op dit toestel: de standaardlijst van je kijkregio",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("Weergave", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "Logo's in wit tonen past de streaminglogo's aan op Home, in de dienstpagina en hier.",
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                )
            }
            VeyraChip(
                text = "Logo's in wit tonen",
                selected = logosWhite,
                onClick = { onLogosWhiteChange(!logosWhite) },
            )
        }

        when {
            loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(color = VeyraColors.cyan, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Text("Streamingdiensten laden…", color = VeyraColors.secondary, fontSize = 13.sp)
            }
            error != null && entries.isEmpty() -> Text(
                text = error ?: "De streamingdiensten konden niet worden geladen.",
                color = VeyraColors.red,
                fontSize = 13.sp,
            )
            else -> {
                if (entries.isEmpty()) {
                    Text(
                        text = "Geen streamingdiensten. Voeg een dienst toe via je regio.",
                        color = VeyraColors.secondary,
                        fontSize = 13.sp,
                    )
                }
                entries.forEachIndexed { index, entry ->
                    StreamingRow(
                        entry = entry,
                        index = index,
                        count = entries.size,
                        onMoveUp = { move(index, -1) },
                        onMoveDown = { move(index, 1) },
                        onEdit = { openEditor(entry) },
                        onRemove = { persist(entries.filterNot { it.id == entry.id }) },
                        whiteLogo = logosWhite,
                    )
                }
            }
        }

        if (editing != null) {
            // De editor opent als venster boven de lijst. Eerder stond hij onder de hele
            // dienstenlijst in de instellingenpagina, waardoor "Aanpassen" bij een lange lijst
            // buiten beeld opende en de knop niet leek te werken.
            Dialog(
                onDismissRequest = {
                    editingId = null
                    editMessage = null
                },
            ) {
                Column(
                    modifier = Modifier
                        .width(560.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(VeyraColors.surface)
                        .border(1.dp, VeyraColors.cyan.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Streamingdienst · ${editing.name}",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text("Naam", color = VeyraColors.secondary, fontSize = 12.sp)
                    VeyraTextField(
                        value = editName,
                        onValueChange = { editName = it.take(80); editMessage = null },
                        placeholder = "Naam",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("Logo", color = VeyraColors.secondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        VeyraTextField(
                            value = editLogoUrl,
                            onValueChange = { editLogoUrl = it.trim().take(500); editMessage = null },
                            placeholder = "Eigen logo (https-adres)",
                            modifier = Modifier.weight(1f),
                        )
                        VeyraButton(
                            text = "Dit adres gebruiken",
                            enabled = editLogoUrl.trim().startsWith("http", ignoreCase = true),
                            onClick = {
                                val url = editLogoUrl.trim()
                                if (!url.startsWith("http", ignoreCase = true)) return@VeyraButton
                                persist(entries.map { if (it.id == editing.id) it.copy(customLogo = url) else it })
                                editMessage = "Eigen logo ingesteld."
                            },
                        )
                    }
                    Text(
                        text = "Een https-adres wordt ook op je andere apparaten gebruikt. Zonder eigen logo toont de dienst het standaardlogo van TMDB.",
                        color = VeyraColors.faint,
                        fontSize = 11.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        VeyraButton(
                            text = "Naam bewaren",
                            enabled = editName.trim().isNotEmpty(),
                            onClick = {
                                val clean = editName.trim().take(80)
                                if (clean.isEmpty()) return@VeyraButton
                                persist(entries.map { if (it.id == editing.id) it.copy(name = clean) else it })
                                editMessage = "Naam bewaard."
                            },
                        )
                        VeyraButton(
                            text = "Standaardlogo herstellen",
                            enabled = editing.customLogo != null,
                            prominent = false,
                            onClick = {
                                persist(entries.map { if (it.id == editing.id) it.copy(customLogo = null) else it })
                                editLogoUrl = ""
                                editMessage = "Standaardlogo hersteld."
                            },
                        )
                        VeyraButton(
                            text = "Verwijderen",
                            prominent = false,
                            destructive = true,
                            onClick = {
                                persist(entries.filterNot { it.id == editing.id })
                                editingId = null
                                editMessage = null
                            },
                        )
                        VeyraButton(
                            text = "Sluiten",
                            prominent = false,
                            onClick = {
                                editingId = null
                                editMessage = null
                            },
                        )
                    }
                    if (editMessage != null) {
                        Text(editMessage.orEmpty(), color = VeyraColors.ice, fontSize = 12.sp)
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraButton(
                text = if (adding) "Land en diensten sluiten" else "Diensten in jouw regio toevoegen",
                prominent = !adding,
                onClick = { adding = !adding },
            )
            VeyraButton(
                text = "Standaardlijst herstellen",
                enabled = usingCustom,
                prominent = false,
                onClick = {
                    store.reset()
                    editingId = null
                    reload += 1
                    onChanged()
                },
            )
        }

        if (adding) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Land",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Je algemene kijkregio (bij Algemeen) blijft ongewijzigd — dit kiest alleen uit welk land je hier diensten toevoegt.",
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                )
                if (loadingCountries) {
                    Text("Landen laden…", color = VeyraColors.secondary, fontSize = 12.sp)
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 132.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Drie kolommen chips in de volgorde van de landenlijst; het huidige land staat vooraan.
                        val ordered = countries.sortedBy { if (it.code == selectedCountry) "" else it.name }
                        ordered.chunked(3).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { country ->
                                    VeyraChip(
                                        text = country.name,
                                        selected = country.code == selectedCountry,
                                        onClick = { selectedCountry = country.code },
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    text = "Diensten in $selectedCountryName",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Toevoegen vult je bestaande lijst op Home aan — niets wordt vervangen.",
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                )
                when {
                    loadingOptions -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = VeyraColors.cyan, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Text("Diensten laden…", color = VeyraColors.secondary, fontSize = 13.sp)
                    }
                    optionsError != null -> Text(
                        text = optionsError ?: "De diensten konden niet worden geladen.",
                        color = VeyraColors.red,
                        fontSize = 13.sp,
                    )
                    available.isEmpty() -> Text(
                        text = "Alle diensten in $selectedCountryName staan al op Home.",
                        color = VeyraColors.secondary,
                        fontSize = 13.sp,
                    )
                    else -> Column(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        available.forEach { option ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                ProviderLogo(provider = option, size = 40, white = logosWhite)
                                Text(
                                    text = option.name,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                VeyraButton(
                                    text = "Toevoegen",
                                    prominent = false,
                                    onClick = {
                                        // Het land meegeven, zodat de dienstpagina straks de juiste watch_region vraagt.
                                        persist(entries + option.copy(watchRegion = selectedCountry))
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
private fun StreamingRow(
    entry: StreamingProvider,
    index: Int,
    count: Int,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    whiteLogo: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hoverable(interaction)
            .clip(shape)
            .background(if (hovered) Color.White.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.03f))
            .border(1.dp, Color.White.copy(alpha = if (hovered) 0.22f else 0.10f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ProviderLogo(provider = entry, size = 48, white = whiteLogo)
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(interactionSource = interaction, indication = null, onClick = onEdit),
        ) {
            Text(
                text = entry.name,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (entry.customLogo != null) "Streamingdienst · eigen logo" else "Streamingdienst",
                color = VeyraColors.secondary,
                fontSize = 11.sp,
                maxLines = 1,
            )
        }
        VeyraChip(text = "Aanpassen", onClick = onEdit)
        VeyraButton(text = "↑", enabled = index > 0, prominent = false, onClick = onMoveUp)
        VeyraButton(text = "↓", enabled = index < count - 1, prominent = false, onClick = onMoveDown)
        VeyraButton(text = "Weg", prominent = false, destructive = true, onClick = onRemove)
    }
}

/** Het logo van een dienst (eigen logo of TMDB's vierkante logo) in een tegel. */
@Composable
private fun ProviderLogo(provider: StreamingProvider, size: Int, white: Boolean = false) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.05f)),
        contentAlignment = Alignment.Center,
    ) {
        RemoteImage(
            url = provider.artUrl,
            contentDescription = provider.name,
            modifier = Modifier.fillMaxSize().padding(5.dp),
            contentScale = ContentScale.Fit,
            white = white,
        )
    }
}
