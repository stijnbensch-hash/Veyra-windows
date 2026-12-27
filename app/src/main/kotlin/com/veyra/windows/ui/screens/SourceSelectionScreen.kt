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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.iptv.IptvProvider
import com.veyra.windows.data.iptv.IptvSourceType
import com.veyra.windows.data.iptv.IptvVodSourceProvider
import com.veyra.windows.data.servers.DiagnosticState
import com.veyra.windows.data.servers.FormatFilterRules
import com.veyra.windows.data.servers.FormatFilters
import com.veyra.windows.data.servers.LibraryService
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.ServerAddress
import com.veyra.windows.data.servers.SourceDiagnostic
import com.veyra.windows.data.servers.SourceLookupResult
import com.veyra.windows.data.servers.SourceOrderStore
import com.veyra.windows.data.servers.SourceResolver
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.PlaybackTarget
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraPill
import com.veyra.windows.ui.VeyraScreenHeader
import kotlinx.coroutines.CancellationException

private val resolutionOrder = listOf("2160p", "1080p", "720p", "576p", "480p", "360p")

private fun resolutionOf(source: PlayableSource): String? {
    val text = listOfNotNull(source.name, source.description, source.releaseName).joinToString(" ").lowercase()
    return when {
        Regex("\\b(2160p|4k|uhd)\\b").containsMatchIn(text) -> "2160p"
        Regex("\\b1080p\\b").containsMatchIn(text) -> "1080p"
        Regex("\\b720p\\b").containsMatchIn(text) -> "720p"
        Regex("\\b576p\\b").containsMatchIn(text) -> "576p"
        Regex("\\b480p\\b").containsMatchIn(text) -> "480p"
        Regex("\\b360p\\b").containsMatchIn(text) -> "360p"
        else -> null
    }
}

/**
 * "Selecteer bron" (Apple: `SourceSelectionView`, zonder autostart): zoekt bij alle ingeschakelde
 * mediaservers tegelijk naar directe bronnen, groepeert ze per herkomst, verbergt wat de formaatfilters
 * uitsluiten en toont onderaan "Waarom geen bron van mijn server?" met per server wat er gebeurde.
 */
@Composable
fun SourceSelectionScreen(
    target: PlaybackTarget,
    accounts: List<MediaServerAccount>,
    formatFilters: FormatFilters,
    sourceOrderStore: SourceOrderStore,
    resolver: SourceResolver,
    iptvProviders: List<IptvProvider> = emptyList(),
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlay: (PlayableSource) -> Unit,
) {
    val enabled = accounts.filter { it.enabled }
    val iptvXtream = iptvProviders.filter { it.enabled && it.kind == IptvSourceType.Xtream }
    val hasSearch = enabled.isNotEmpty() || iptvXtream.isNotEmpty()
    val accountsKey = enabled.joinToString("|") { "${it.id}:${it.kind}:${it.url}:${it.userId}" } +
        "|" + iptvXtream.joinToString("|") { "${it.id}:${it.serverUrl}:${it.username}" }
    var attempt by remember(target) { mutableIntStateOf(0) }
    var retryForce by remember(target) { mutableStateOf(false) }
    var loading by remember(target) { mutableStateOf(true) }
    var result by remember(target) { mutableStateOf<SourceLookupResult?>(null) }
    var directSources by remember(target) { mutableStateOf<List<PlayableSource>>(emptyList()) }
    var iptvSources by remember(target) { mutableStateOf<List<PlayableSource>>(emptyList()) }
    var error by remember(target) { mutableStateOf<String?>(null) }

    LaunchedEffect(target, accountsKey, attempt) {
        if (!hasSearch) {
            loading = false
            result = SourceLookupResult(emptyList(), emptyList())
            directSources = emptyList()
            iptvSources = emptyList()
            error = null
            return@LaunchedEffect
        }
        val force = retryForce
        retryForce = false
        loading = true
        error = null
        try {
            val direct = target.libraryItem?.let { item ->
                val account = accounts.firstOrNull { it.id == item.serverId && it.enabled }
                if (account != null) {
                    try {
                        LibraryService.sources(account, item)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emptyList()
                    }
                } else {
                    emptyList()
                }
            }.orEmpty()
            directSources = direct
            iptvSources = if (iptvXtream.isEmpty()) emptyList() else try {
                IptvVodSourceProvider.lookup(iptvXtream, target.query, force = force)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            result = resolver.lookup(accounts, target.query, force = force)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "Zoeken naar bronnen lukte niet."
        } finally {
            loading = false
        }
    }

    val allSources = (directSources + result?.sources.orEmpty() + iptvSources).distinctBy { it.id }
    val visibleSources = allSources.filterNot { FormatFilterRules.hiddenBy(it, formatFilters) }
    val hiddenCount = allSources.size - visibleSources.size
    val originNames = visibleSources.map { it.originLabel }.distinct()
    val origins = remember(originNames) { sourceOrderStore.sortOrigins(originNames) }
    LaunchedEffect(allSources.map { it.originLabel }.distinct()) {
        sourceOrderStore.register(allSources.map { it.originLabel })
    }
    var selectedOrigin by remember(target) { mutableStateOf<String?>(null) }
    val activeOrigin = selectedOrigin?.takeIf { it in origins }
    val base = if (activeOrigin == null) visibleSources else visibleSources.filter { it.originLabel == activeOrigin }
    val resolutions = resolutionOrder.filter { label -> base.any { resolutionOf(it) == label } }
    var selectedResolution by remember(target) { mutableStateOf<String?>(null) }
    val activeResolution = selectedResolution?.takeIf { it in resolutions }
    val rawShown = if (activeResolution == null) base else base.filter { resolutionOf(it) == activeResolution }
    val shownSources = remember(rawShown) { sourceOrderStore.sortSources(rawShown) }
    var selectedId by remember(target) { mutableStateOf<String?>(null) }
    val selectedSource = shownSources.firstOrNull { it.id == selectedId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding),
    ) {
        Column(Modifier.widthIn(max = 980.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VeyraBackButton(onBack)
            }
            Spacer(Modifier.height(14.dp))
            SourceHero(target)

            Spacer(Modifier.height(18.dp))
            if (!hasSearch) {
                VeyraEmptyState(
                    title = "Nog geen mediaservers",
                    message = "Koppel je eigen mediaserver, zoals Jellyfin, Emby, Plex of een WebDAV-map. Daarna zoekt Veyra bij elke titel naar direct afspeelbare bronnen en laat het zien waarom een server niets gaf. Een IPTV-film of -serie vindt Veyra ook via je Xtream-portal in Live tv.",
                ) {
                    VeyraButton("Mediaservers beheren", onOpenSettings)
                }
            }

            if (hasSearch && loading && result == null) {
                val searchLabel = when {
                    enabled.isNotEmpty() && iptvXtream.isNotEmpty() ->
                        "Bronnen zoeken bij ${enabled.size} ${if (enabled.size == 1) "server" else "servers"} en IPTV…"
                    enabled.isNotEmpty() ->
                        "Bronnen zoeken bij ${enabled.size} ${if (enabled.size == 1) "server" else "servers"}…"
                    else -> "Bronnen zoeken bij je IPTV-portals…"
                }
                VeyraLoading(searchLabel, Modifier.fillMaxWidth().height(180.dp))
            } else if (hasSearch && error != null && result == null) {
                VeyraEmptyState(
                    title = "Zoeken mislukte",
                    message = error ?: "Onbekende fout.",
                ) {
                    VeyraButton("Opnieuw zoeken", { attempt += 1 })
                }
            } else if (hasSearch) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = when {
                            loading -> "Bronnen zoeken…"
                            shownSources.isEmpty() -> "Geen bronnen om te tonen"
                            shownSources.size == 1 -> "1 bron"
                            else -> "${shownSources.size} bronnen"
                        },
                        style = MaterialTheme.typography.h4,
                        color = Color.White,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (hiddenCount > 0) {
                            Text(
                                text = if (hiddenCount == 1) "1 verborgen door formaatfilters" else "$hiddenCount verborgen door formaatfilters",
                                color = VeyraColors.faint,
                                fontSize = 12.sp,
                            )
                        }
                        VeyraButton(
                            text = if (loading) "Bezig…" else "Opnieuw zoeken",
                            enabled = !loading,
                            onClick = {
                                retryForce = true
                                attempt += 1
                            },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))

                if (origins.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SelectionChip(text = "Alle", active = activeOrigin == null) {
                            selectedOrigin = null
                            selectedResolution = null
                            selectedId = null
                        }
                        origins.forEach { origin ->
                            SelectionChip(text = origin, active = activeOrigin == origin) {
                                selectedOrigin = if (activeOrigin == origin) null else origin
                                selectedResolution = null
                                selectedId = null
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                if (resolutions.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Beeldkwaliteit", color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        SelectionChip(text = "Alles", active = activeResolution == null) {
                            selectedResolution = null
                            selectedId = null
                        }
                        resolutions.forEach { label ->
                            SelectionChip(text = label, active = activeResolution == label) {
                                selectedResolution = if (activeResolution == label) null else label
                                selectedId = null
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                if (allSources.isNotEmpty() && visibleSources.isEmpty() && hiddenCount > 0) {
                    VeyraEmptyState(
                        title = "Alle bronnen verborgen door formaatfilters",
                        message = "Er ${if (allSources.size == 1) "is" else "zijn"} ${allSources.size} ${if (allSources.size == 1) "bron" else "bronnen"} gevonden, maar je formaatfilters verbergen ${if (allSources.size == 1) "hem" else "ze"}. Zet het filter uit om de bron weer te zien; Veyra hoeft niet opnieuw te zoeken.",
                    ) {
                        VeyraButton("Formaatfilters aanpassen", onOpenSettings)
                    }
                } else if (shownSources.isEmpty()) {
                    VeyraEmptyState(
                        title = if (loading) "Bronnen zoeken…" else "Geen bron gevonden",
                        message = "Geen van je mediaservers of IPTV-portals heeft een direct afspeelbare bron voor deze titel. Bekijk hieronder per server wat er gebeurde.",
                    ) {
                        VeyraButton("Opnieuw zoeken", {
                            retryForce = true
                            attempt += 1
                        })
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        shownSources.forEach { source ->
                            SourceCard(
                                source = source,
                                selected = source.id == selectedId,
                                onClick = { selectedId = if (selectedId == source.id) null else source.id },
                            )
                        }
                    }
                    if (hiddenCount > 0) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (hiddenCount == 1) {
                                "1 bron is verborgen door je formaatfilters. Pas ze aan in Instellingen om die ook te zien."
                            } else {
                                "$hiddenCount bronnen zijn verborgen door je formaatfilters. Pas ze aan in Instellingen om ze ook te zien."
                            },
                            color = VeyraColors.faint,
                            fontSize = 12.sp,
                        )
                    }
                    selectedSource?.let { source ->
                        Spacer(Modifier.height(14.dp))
                        ChosenSourcePanel(
                            source = source,
                            onClear = { selectedId = null },
                            onPlay = { onPlay(source) },
                        )
                    }
                }

                val diagnostics = result?.diagnostics.orEmpty()
                if (diagnostics.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    DiagnosticsPanel(diagnostics = diagnostics, startOpen = allSources.isEmpty())
                }
                Spacer(Modifier.height(ScreenPadding))
            } else {
                Spacer(Modifier.height(ScreenPadding))
            }
        }
    }
}

@Composable
private fun SourceHero(target: PlaybackTarget) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(shape)
            .border(0.5.dp, androidx.compose.ui.graphics.SolidColor(VeyraColors.cyan.copy(alpha = 0.30f)), shape),
    ) {
        RemoteImage(
            url = target.backdropUrl,
            headers = target.imageHeaders,
            contentDescription = target.title,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    listOf(Color(0xFF070B11).copy(alpha = 0.92f), Color(0xFF070B11).copy(alpha = 0.35f)),
                ),
            ),
        )
        Column(
            modifier = Modifier.align(Alignment.CenterStart).padding(22.dp).widthIn(max = 620.dp),
        ) {
            Text("SELECTEER BRON", color = VeyraColors.cyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.6.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                text = target.title,
                style = MaterialTheme.typography.h1,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            target.subtitle?.let { subtitle ->
                Spacer(Modifier.height(4.dp))
                Text(subtitle, color = VeyraColors.secondary, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun SelectionChip(text: String, active: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(50)
    Box(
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
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            color = if (active) Color.White else VeyraColors.secondary,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun SourceCard(source: PlayableSource, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(16.dp)
    val tags = FormatFilterRules.keysFor(source).map { FormatFilters.short(it) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .veyraCard(active = selected || hovered, radius = 16.dp)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VeyraPill(text = source.originLabel.uppercase(), color = VeyraColors.cyan)
            if (tags.isNotEmpty()) {
                tags.forEach { tag -> VeyraPill(text = tag, color = VeyraColors.amber) }
            }
            Spacer(Modifier.weight(1f))
            if (selected) {
                VeyraPill(text = "GEKOZEN", color = VeyraColors.green)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = source.name,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (source.description.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = source.description,
                color = VeyraColors.secondary,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val release = source.releaseName?.takeIf { it.isNotBlank() && it != source.name }
        if (release != null) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = release,
                color = VeyraColors.faint,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ChosenSourcePanel(source: PlayableSource, onClear: () -> Unit, onPlay: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .veyraCard(radius = 16.dp)
            .padding(18.dp),
    ) {
        Text("Bron gekozen", style = MaterialTheme.typography.h4, color = Color.White)
        Spacer(Modifier.height(6.dp))
        Text(source.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        if (source.description.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(source.description, color = VeyraColors.secondary, fontSize = 13.sp)
        }
        Spacer(Modifier.height(6.dp))
        val host = ServerAddress.hostOf(source.url) ?: source.serverName
        Text(
            text = "Herkomst: ${source.originLabel} · ${source.serverName} · adres: $host",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Deze bron is opgehaald en klaar om af te spelen in de speler op libmpv.",
            color = VeyraColors.secondary,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraButton("Afspelen", onPlay)
            VeyraButton("Keuze wissen", onClear)
        }
    }
}

@Composable
private fun DiagnosticsPanel(diagnostics: List<SourceDiagnostic>, startOpen: Boolean) {
    var userExpanded by remember { mutableStateOf<Boolean?>(null) }
    val open = userExpanded ?: startOpen
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.045f), shape)
            .border(0.5.dp, androidx.compose.ui.graphics.SolidColor(Color.White.copy(alpha = 0.10f)), shape)
            .padding(16.dp),
    ) {
        Text(
            text = (if (open) "▾  " else "▸  ") + "Waarom geen bron van mijn server?",
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.fillMaxWidth().clickable { userExpanded = !open }.padding(vertical = 4.dp),
        )
        if (open) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                diagnostics.forEach { diagnostic ->
                    val color = when (diagnostic.state) {
                        DiagnosticState.Found -> VeyraColors.green
                        DiagnosticState.MatchedNoSources -> VeyraColors.amber
                        DiagnosticState.NotFound -> VeyraColors.secondary
                        DiagnosticState.Failed -> VeyraColors.red
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier
                                .padding(top = 5.dp)
                                .size(8.dp)
                                .background(color, androidx.compose.foundation.shape.CircleShape),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${diagnostic.serverName} · ${diagnostic.kind.label}",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = diagnostic.message,
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
