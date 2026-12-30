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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.diagnostics.TechnicalEventCenter
import com.veyra.windows.data.iptv.IptvProvider
import com.veyra.windows.data.iptv.IptvSourceType
import com.veyra.windows.data.iptv.IptvVodSourceProvider
import com.veyra.windows.data.servers.SourceRanking
import com.veyra.windows.data.servers.DiagnosticState
import com.veyra.windows.data.servers.FormatFilterRules
import com.veyra.windows.data.servers.FormatFilters
import com.veyra.windows.data.servers.LibraryService
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.SourceDiagnostic
import com.veyra.windows.data.servers.SourceLookupResult
import com.veyra.windows.data.servers.SourceBadges
import com.veyra.windows.data.servers.SourceOrderStore
import com.veyra.windows.data.servers.SourceReliability
import com.veyra.windows.data.servers.SourceTitleMatch
import com.veyra.windows.data.servers.SourceResolver
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.VeyraPosterShape
import com.veyra.windows.ui.PlaybackTarget
import com.veyra.windows.data.sources.SourceBadgeRules
import com.veyra.windows.data.sources.SourceBadgeStore
import com.veyra.windows.data.sources.SourceFormatterStore
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.SourceBadgeChip
import com.veyra.windows.ui.SourceBadgeSizes
import com.veyra.windows.ui.VeyraButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * De klassen uit Apple's `VeyraResolutionClass` (ReleaseNameParser.swift): de tweede rij knoppen in
 * "Selecteer bron" (4K, FHD of HD binnen de gekozen groep). Lager of onbekend staat alleen onder "Alle".
 */
private enum class ResolutionClass(val label: String) {
    FourK("4K"),
    Fhd("FHD"),
    Hd("HD"),
}

private fun resolutionClass(source: PlayableSource): ResolutionClass? {
    val text = listOfNotNull(source.name, source.releaseName).joinToString(" ")
    val words = text.uppercase().split(Regex("[^A-Z0-9]+")).filter { it.isNotEmpty() }.toSet()
    val iptv = source.group.equals("IPTV", ignoreCase = true)
    return when {
        words.any { it == "4K" || it == "UHD" || it == "2160P" } -> ResolutionClass.FourK
        words.any { it == "FHD" || it == "1080P" || it == "1080I" } -> ResolutionClass.Fhd
        "720P" in words || (iptv && "HD" in words) -> ResolutionClass.Hd
        else -> null
    }
}

private fun isIptvSource(source: PlayableSource): Boolean =
    source.group.equals("IPTV", ignoreCase = true) || source.serverId.startsWith("iptv-")

/** De filterknoppen boven de bronlijst (Apple: `SourceSelectionView.SourceFilter`). */
private sealed interface SourceFilter {
    data object All : SourceFilter
    data object Iptv : SourceFilter
    data class Group(val name: String) : SourceFilter
}

/**
 * "Selecteer bron" gelijk aan Apple's `SourceSelectionView` (iOS/iPadOS/macOS): het brede beeld van de
 * titel rechts als achtergrond (`VeyraSourceHeroBackdrop`), de kop "Selecteer bron" met de
 * mediobeschrijving en het clearlogo rechtsboven, de filterknoppen (Alle, herkomsten, IPTV) en de
 * kwaliteitsrij (4K/FHD/HD) binnen een groep, en de bronnen als kaarten in `VeyraRadius.posterShape`.
 * Een klik op een bron start meteen het afspelen; met "Eerste bron automatisch selecteren" telt een
 * korte klok af met de knop "Zelf kiezen".
 */
@Composable
fun SourceSelectionScreen(
    target: PlaybackTarget,
    accounts: List<MediaServerAccount>,
    formatFilters: FormatFilters,
    sourceOrderStore: SourceOrderStore,
    resolver: SourceResolver,
    iptvProviders: List<IptvProvider> = emptyList(),
    client: TmdbClient? = null,
    autoSelectFirstSource: Boolean = false,
    sourceReliability: Boolean = true,
    sourceTitleCheck: Boolean = true,
    onOpenSettings: () -> Unit,
    /** De volledige, geordende lijst die nu in de bronkeuze staat (voor bronwissel tijdens haperen). */
    onSourcesShown: (List<PlayableSource>) -> Unit = {},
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
    var hasLoaded by remember(target) { mutableStateOf(false) }
    var result by remember(target) { mutableStateOf<SourceLookupResult?>(null) }
    var directSources by remember(target) { mutableStateOf<List<PlayableSource>>(emptyList()) }
    var iptvSources by remember(target) { mutableStateOf<List<PlayableSource>>(emptyList()) }
    var error by remember(target) { mutableStateOf<String?>(null) }
    var logoUrl by remember(target) { mutableStateOf<String?>(null) }
    val targetTmdbId = target.query.tmdbId?.toInt()?.takeIf { it > 0 }
    val targetKind = if (target.query.isEpisode || target.query.isSeries) MediaKind.Series else MediaKind.Movie
    // Een eigen gekozen logo ("Artwork aanpassen") gaat vóór en tekent bij zodra het wijzigt.
    val chosenLogo = targetTmdbId?.let { ArtworkOverrides.clearLogoUrl(targetKind, it) }

    LaunchedEffect(target) {
        val tmdb = targetTmdbId ?: return@LaunchedEffect
        logoUrl = runCatching { client?.logoUrl(targetKind, tmdb, target.title) }.getOrNull()
    }

    LaunchedEffect(target, accountsKey, attempt) {
        if (!hasSearch) {
            loading = false
            hasLoaded = true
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
        val measured = TechnicalEventCenter.beginSearch()
        val arrived = {
            val found = (directSources + result?.sources.orEmpty() + iptvSources).distinctBy { it.id }
            measured?.arrived(found.size, found.count { !FormatFilterRules.hiddenBy(it, formatFilters) })
        }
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
            arrived()
            iptvSources = if (iptvXtream.isEmpty()) emptyList() else try {
                IptvVodSourceProvider.lookup(iptvXtream, target.query, force = force)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            arrived()
            result = resolver.lookup(accounts, target.query, force = force)
            arrived()
        } catch (cancelled: CancellationException) {
            measured?.finish(cancelled = true)
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "Zoeken naar bronnen lukte niet."
        } finally {
            loading = false
            hasLoaded = true
            measured?.finish()
        }
    }

    val allSources = (directSources + result?.sources.orEmpty() + iptvSources).distinctBy { it.id }
    val visibleSources = allSources.filterNot { FormatFilterRules.hiddenBy(it, formatFilters) }
    val hiddenSources = allSources.filter { FormatFilterRules.hiddenBy(it, formatFilters) }
    val originNames = visibleSources.filterNot(::isIptvSource).map { it.originLabel }.distinct()
    val origins = remember(originNames) { sourceOrderStore.sortOrigins(originNames) }
    val originBadges = remember(originNames, sourceReliability) {
        if (!sourceReliability) emptyMap()
        else originNames.associateWith { origin -> SourceReliability.badge(origin) }
    }
    LaunchedEffect(allSources.map { it.originLabel }.distinct()) {
        sourceOrderStore.register(allSources.map { it.originLabel })
    }

    var selectedFilter by remember(target) { mutableStateOf<SourceFilter>(SourceFilter.All) }
    val activeFilter: SourceFilter = when (val current = selectedFilter) {
        SourceFilter.All -> SourceFilter.All
        SourceFilter.Iptv -> SourceFilter.Iptv
        is SourceFilter.Group -> if (current.name in origins) current else SourceFilter.All
    }
    val base = when (activeFilter) {
        SourceFilter.All -> visibleSources
        SourceFilter.Iptv -> visibleSources.filter(::isIptvSource)
        is SourceFilter.Group -> {
            val name = (activeFilter as SourceFilter.Group).name
            visibleSources.filter { !isIptvSource(it) && it.originLabel == name }
        }
    }
    val foundResolutions = base.mapNotNull(::resolutionClass).distinct()
    val presentedResolutions = if (activeFilter != SourceFilter.All && foundResolutions.size > 1) {
        ResolutionClass.entries.filter { it in foundResolutions }
    } else {
        emptyList()
    }
    var selectedResolution by remember(target) { mutableStateOf<ResolutionClass?>(null) }
    val activeResolution = selectedResolution?.takeIf { it in presentedResolutions }
    val rawShown = if (activeResolution == null) base else base.filter { resolutionClass(it) == activeResolution }
    val shownSources = remember(rawShown, sourceReliability, sourceTitleCheck) {
        val ordered = sourceOrderStore.sortSources(rawShown)
        SourceRanking.rankSources(ordered, target.query, sourceReliability, sourceTitleCheck)
    }
    LaunchedEffect(shownSources) { onSourcesShown(shownSources) }

    // "Eerste bron automatisch selecteren": kort aftellen met de knop "Zelf kiezen" (Apple: `VeyraAutoSourceCountdown`).
    var autoCountdown by remember(target) { mutableStateOf<Int?>(null) }
    var autoCancelled by remember(target) { mutableStateOf(false) }
    var autoStarted by remember(target) { mutableStateOf(false) }
    val choose: (PlayableSource) -> Unit = { source ->
        autoCancelled = true
        autoCountdown = null
        onPlay(source)
    }
    LaunchedEffect(loading, hasLoaded, autoSelectFirstSource) {
        if (loading || !hasLoaded || autoStarted || autoCancelled || !autoSelectFirstSource || shownSources.isEmpty()) {
            return@LaunchedEffect
        }
        autoStarted = true
        val first = shownSources.first()
        var left = 3
        autoCountdown = left
        while (left > 0 && !autoCancelled) {
            delay(1000)
            if (autoCancelled) break
            left -= 1
            autoCountdown = if (left > 0) left else null
        }
        if (!autoCancelled && left == 0) onPlay(first)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        // Het brede beeld van de titel als kolom tegen de rechterrand (Apple: `VeyraSourceHeroBackdrop`).
        SourceHeroBackdrop(url = target.backdropUrl, headers = target.imageHeaders, wide = wide)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1280.dp)
                .align(Alignment.TopCenter)
                .padding(
                    start = if (wide) 32.dp else 16.dp,
                    end = if (wide) 32.dp else 16.dp,
                    top = if (wide) 26.dp else 14.dp,
                    bottom = 12.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(if (wide) 22.dp else 16.dp),
        ) {
            SourceHeader(
                title = target.title,
                description = target.mediaDescription,
                logoUrl = chosenLogo ?: logoUrl,
                wide = wide,
            )

            autoCountdown?.let { remaining ->
                AutoSourceBanner(remaining = remaining) {
                    autoCancelled = true
                    autoCountdown = null
                }
            }

            FilterBar(
                filters = listOf(SourceFilter.All) + origins.map { SourceFilter.Group(it) } + SourceFilter.Iptv,
                selected = activeFilter,
                wide = wide,
                loading = loading,
                labelFor = { name -> sourceOrderStore.displayName(name) },
                onSelect = { filter ->
                    selectedFilter = filter
                    selectedResolution = null
                },
                onRefresh = {
                    retryForce = true
                    attempt += 1
                },
            )

            if (presentedResolutions.isNotEmpty()) {
                ResolutionBar(
                    resolutions = presentedResolutions,
                    selected = activeResolution,
                    wide = wide,
                    onSelect = { selectedResolution = it },
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (wide) 16.dp else 12.dp),
            ) {
                when {
                    !hasSearch -> {
                        SourceStatusMessage(
                            text = "Nog geen mediaservers",
                            actionText = "Mediaservers beheren",
                            onAction = onOpenSettings,
                        ) {
                            Text(
                                text = "Koppel je eigen mediaserver, zoals Jellyfin, Emby, Plex of een WebDAV-map. Daarna zoekt Veyra bij elke titel naar direct afspeelbare bronnen en laat het zien waarom een server niets gaf. Een IPTV-film of -serie vindt Veyra ook via je Xtream-portal in Live tv.",
                                color = VeyraColors.secondary,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                            )
                        }
                    }

                    loading && result == null && directSources.isEmpty() && iptvSources.isEmpty() -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(top = 12.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(if (wide) 20.dp else 16.dp),
                                color = VeyraColors.cyan,
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = "Beschikbare bronnen zoeken…",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = if (wide) 18.sp else 15.sp,
                            )
                        }
                    }

                    error != null && result == null -> {
                        SourceStatusMessage(
                            text = error ?: "Onbekende fout.",
                            actionText = "Opnieuw proberen",
                            onAction = { attempt += 1 },
                        )
                    }

                    shownSources.isEmpty() -> {
                        SourceStatusMessage(
                            text = when (activeFilter) {
                                SourceFilter.All -> "Geen afspeelbronnen gevonden."
                                SourceFilter.Iptv -> "Geen IPTV-bronnen gevonden."
                                is SourceFilter.Group -> "Geen bronnen gevonden voor ${(activeFilter as SourceFilter.Group).name}."
                            },
                            actionText = if (hasLoaded) "Opnieuw proberen" else null,
                            onAction = if (hasLoaded) {
                                {
                                    retryForce = true
                                    attempt += 1
                                }
                            } else {
                                null
                            },
                        )
                        FormatFilterNotice(hiddenSources = hiddenSources, formatFilters = formatFilters)
                        DiagnosticsFooter(diagnostics = result?.diagnostics.orEmpty())
                    }

                    else -> {
                        shownSources.forEach { source ->
                            SourceRow(
                                source = source,
                                wide = wide,
                                itemTitle = target.title,
                                itemYear = target.query.year,
                                itemSeason = target.query.season,
                                itemEpisode = target.query.episode,
                                footerLabel = sourceOrderStore.displayName(source.originLabel),
                                badge = originBadges[source.originLabel],
                                titleMismatch = sourceTitleCheck && SourceTitleMatch.isLikelyMismatch(source, target.query),
                                onClick = { choose(source) },
                            )
                        }
                        FormatFilterNotice(hiddenSources = hiddenSources, formatFilters = formatFilters)
                        DiagnosticsFooter(
                            diagnostics = result?.diagnostics.orEmpty(),
                            showAlways = visibleSources.none { !isIptvSource(it) },
                        )
                    }
                }
            }
        }
    }
}

/** Het brede beeld rechts, met een horizontale en verticale mask zoals Apple's `VeyraSourceHeroBackdrop`. */
@Composable
private fun SourceHeroBackdrop(url: String?, headers: Map<String, String>, wide: Boolean) {
    val imageWidthFactor = if (wide) 0.72f else 1f
    val opacity = if (wide) 0.55f else 0.55f * 0.7f
    Box(Modifier.fillMaxSize()) {
        if (!url.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(imageWidthFactor)
                    .align(Alignment.CenterEnd)
                    .alpha(opacity)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0f to Color.Transparent,
                                (if (wide) 0.20f else 0f) to Color.Black.copy(alpha = 0.18f),
                                (if (wide) 0.38f else 0.40f) to Color.Black.copy(alpha = 0.62f),
                                (if (wide) 0.58f else 1f) to Color.Black,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Black,
                                0.60f to Color.Black,
                                1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                RemoteImage(
                    url = url,
                    headers = headers,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}

@Composable
private fun SourceHeader(title: String, description: String, logoUrl: String?, wide: Boolean) {
    if (wide) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Selecteer bron",
                    color = Color.White,
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 44.sp,
                )
                Text(
                    text = description,
                    color = Color.White.copy(alpha = 0.58f),
                    fontSize = 16.sp,
                )
            }
            Spacer(Modifier.weight(1f))
            Clearlogo(title = title, logoUrl = logoUrl, width = 380.dp, height = 92.dp, fontSize = 28)
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Selecteer bron",
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 36.sp,
                )
                Text(
                    text = description,
                    color = Color.White.copy(alpha = 0.58f),
                    fontSize = 14.sp,
                )
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Clearlogo(title = title, logoUrl = logoUrl, width = 220.dp, height = 58.dp, fontSize = 22)
            }
        }
    }
}

/** Rechts uitgelijnd clearlogo met de titel als terugval (Apple: `VeyraClearLogo`). */
@Composable
private fun Clearlogo(title: String, logoUrl: String?, width: Dp, height: Dp, fontSize: Int) {
    Box(Modifier.size(width, height), contentAlignment = Alignment.CenterEnd) {
        val logo = if (ArtworkOverrides.showsClearLogo) logoUrl else null
        if (logo != null) {
            RemoteImage(
                url = logo,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterEnd,
            )
        } else {
            Text(
                text = title,
                color = Color.White,
                fontSize = fontSize.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun FilterBar(
    filters: List<SourceFilter>,
    selected: SourceFilter,
    wide: Boolean,
    loading: Boolean,
    onSelect: (SourceFilter) -> Unit,
    onRefresh: () -> Unit,
    labelFor: (String) -> String = { it },
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(if (wide) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        filters.forEach { filter ->
            val label = when (filter) {
                SourceFilter.All -> "Alle"
                SourceFilter.Iptv -> "IPTV"
                is SourceFilter.Group -> labelFor(filter.name)
            }
            PillChip(
                text = label,
                selected = filter == selected,
                fontSize = if (wide) 18 else 15,
                horizontalPadding = if (wide) 22 else 15,
                verticalPadding = if (wide) 12 else 10,
            ) { onSelect(filter) }
        }
        // De Mac heeft geen veeggebaar en krijgt een "Ververs"-knop (Apple: `refreshChip`).
        val interaction = remember { MutableInteractionSource() }
        val hovered by interaction.collectIsHoveredAsState()
        Row(
            modifier = Modifier
                .alpha(if (loading) 0.5f else 1f)
                .clip(RoundedCornerShape(50))
                .hoverable(interaction)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = !loading,
                    onClick = onRefresh,
                )
                .border(
                    width = 1.5.dp,
                    brush = if (hovered) VeyraFrame.active else VeyraFrame.resting,
                    shape = RoundedCornerShape(50),
                )
                .padding(horizontal = 22.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
            } else {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Ververs",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text("Ververs", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ResolutionBar(
    resolutions: List<ResolutionClass>,
    selected: ResolutionClass?,
    wide: Boolean,
    onSelect: (ResolutionClass?) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (wide) 10.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ResolutionChip(text = "Alle", selected = selected == null, wide = wide) { onSelect(null) }
        resolutions.forEach { value ->
            ResolutionChip(text = value.label, selected = selected == value, wide = wide) { onSelect(value) }
        }
    }
}

@Composable
private fun ResolutionChip(text: String, selected: Boolean, wide: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                if (selected) VeyraFrame.fill else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)),
                shape,
            )
            .border(
                width = if (selected) 2.dp else 1.5.dp,
                brush = if (selected) VeyraFrame.active else VeyraFrame.resting,
                shape = shape,
            )
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = if (wide) 16.dp else 12.dp, vertical = if (wide) 8.dp else 7.dp),
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = if (wide) 15.sp else 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
        )
    }
}

@Composable
private fun PillChip(
    text: String,
    selected: Boolean,
    fontSize: Int,
    horizontalPadding: Int,
    verticalPadding: Int,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val highlighted = selected || hovered
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                if (highlighted) VeyraFrame.fill else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)),
                shape,
            )
            .border(
                width = if (highlighted) 2.dp else 1.5.dp,
                brush = if (highlighted) VeyraFrame.active else VeyraFrame.resting,
                shape = shape,
            )
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = horizontalPadding.dp, vertical = verticalPadding.dp),
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = fontSize.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
        )
    }
}

/** Eén bron als kaart in `VeyraRadius.posterShape`; een klik speelt meteen af (Apple: `sourceRow`). */
@Composable
private fun SourceRow(
    source: PlayableSource,
    wide: Boolean,
    itemTitle: String,
    itemYear: Int?,
    itemSeason: Int?,
    itemEpisode: Int?,
    footerLabel: String,
    badge: SourceBadges.Kind?,
    titleMismatch: Boolean,
    onClick: () -> Unit,
) {
    val shape = VeyraPosterShape
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val tags = FormatFilterRules.keysFor(source).map { FormatFilters.short(it) }
    // Instellingen > Bronverschijning > Bronformatter (Apple: `SourceFormatterStore.presentation`):
    // naam en beschrijving van de bron volgens de Veyra-formatter of het eigen sjabloon.
    val revision = SourceFormatterStore.revision
    val presentation = remember(source, itemTitle, itemYear, itemSeason, itemEpisode, footerLabel, revision) {
        SourceFormatterStore.presentation(source, itemTitle, itemYear, itemSeason, itemEpisode, footerLabel)
    }
    val badgeRevision = SourceBadgeStore.revision
    val sourceBadges = remember(source, presentation, badgeRevision) {
        SourceBadgeStore.badges(SourceBadgeRules.text(source, presentation))
    }
    val badgeSizes = SourceBadgeSizes.forSourceRow(wide)
    val size = presentation.sizeText
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(
                if (hovered) Brush.horizontalGradient(listOf(VeyraColors.cyan.copy(alpha = 0.14f), VeyraColors.cyan.copy(alpha = 0.14f)))
                else VeyraFrame.fill,
                shape,
            )
            .border(
                width = if (hovered) 2.dp else 1.dp,
                brush = if (hovered) Brush.horizontalGradient(listOf(VeyraColors.cyan, VeyraColors.cyan)) else VeyraFrame.resting,
                shape = shape,
            )
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = if (wide) 22.dp else 13.dp, vertical = if (wide) 21.dp else 14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(if (wide) 20.dp else 12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (wide) 9.dp else 7.dp),
        ) {
            Text(
                text = presentation.name,
                color = Color.White,
                fontSize = if (wide) 22.sp else 17.sp,
                lineHeight = if (wide) 28.sp else 22.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (presentation.description.isNotBlank()) {
                Text(
                    text = presentation.description,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = if (wide) 16.sp else 13.sp,
                    lineHeight = if (wide) 22.sp else 18.sp,
                )
            }
            Text(
                text = sourceFooter(source, footerLabel),
                color = VeyraColors.cyan.copy(alpha = 0.85f),
                fontSize = if (wide) 13.sp else 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (badge != null || titleMismatch || tags.isNotEmpty() || sourceBadges.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(if (wide) 9.dp else 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    sourceBadges.forEach { custom -> SourceBadgeChip(custom, badgeSizes) }
                    if (titleMismatch) {
                        SourceStatusBadge(text = "Mogelijk andere titel", tone = BadgeTone.Warning, wide = wide)
                    }
                    badge?.let { kind -> SourceStatusBadge(text = kind.label, tone = badgeTone(kind), wide = wide) }
                    tags.forEach { tag -> FormatBadge(text = tag, wide = wide) }
                }
            }
        }
        if (size != null) {
            Text(
                text = size,
                color = Color.White.copy(alpha = if (hovered) 1f else 0.85f),
                fontSize = if (wide) 17.sp else 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp),
            )
        } else {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = if (hovered) Color.White else VeyraColors.cyan,
                modifier = Modifier
                    .padding(top = 9.dp)
                    .size(if (wide) 21.dp else 16.dp),
            )
        }
    }
}

/** De herkomstregel onder de beschrijving (Apple: `sourceFooter`). */
private fun sourceFooter(source: PlayableSource, displayName: String): String {
    if (isIptvSource(source)) {
        return if (source.serverName.isNotBlank()) "IPTV VOD · ${source.serverName}" else "IPTV VOD"
    }
    return displayName
}

private enum class BadgeTone { Good, Warning, Danger }

private fun badgeTone(kind: SourceBadges.Kind): BadgeTone = when (kind) {
    SourceBadges.Kind.OftenUsed -> BadgeTone.Good
    SourceBadges.Kind.OftenFails, SourceBadges.Kind.OftenDrops -> BadgeTone.Danger
    SourceBadges.Kind.OftenStalls, SourceBadges.Kind.SlowStart -> BadgeTone.Warning
}

/** Een oordeelsbadge bij een bron (Apple: `reliabilityBadge`/`title-mismatch` uit `SourceSelectionView`). */
@Composable
private fun SourceStatusBadge(text: String, tone: BadgeTone, wide: Boolean) {
    val (fill, border, ink) = when (tone) {
        BadgeTone.Good -> Triple(Color(0xFF0F3A24), Color(0xFF3DDC84), Color(0xFFB6F5CF))
        BadgeTone.Warning -> Triple(Color(0xFF4A3200), Color(0xFFFFB020), Color(0xFFFFD27A))
        BadgeTone.Danger -> Triple(Color(0xFF4A1010), Color(0xFFFF5A5A), Color(0xFFFFB0B0))
    }
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(fill, shape)
            .border(1.3.dp, border, shape)
            .padding(horizontal = if (wide) 11.dp else 8.dp, vertical = if (wide) 5.dp else 4.dp),
    ) {
        Text(
            text = text,
            color = ink,
            fontSize = if (wide) 15.sp else 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Een formaatbadge in de kleuren van Apple's waarschuwingsbadge (#4A3200 / #FFB020 / #FFD27A). */
@Composable
private fun FormatBadge(text: String, wide: Boolean) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(Color(red = 0x4A / 255f, green = 0x32 / 255f, blue = 0f), shape)
            .border(1.3.dp, Color(red = 0xFF / 255f, green = 0xB0 / 255f, blue = 0x20 / 255f), shape)
            .padding(horizontal = if (wide) 11.dp else 8.dp, vertical = if (wide) 5.dp else 4.dp),
    ) {
        Text(
            text = text,
            color = Color(red = 0xFF / 255f, green = 0xD2 / 255f, blue = 0x7A / 255f),
            fontSize = if (wide) 17.sp else 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/** Melding als formaatinstellingen bronnen weglieten (Apple: `formatFilterNotice`). */
@Composable
private fun FormatFilterNotice(hiddenSources: List<PlayableSource>, formatFilters: FormatFilters) {
    if (hiddenSources.isEmpty()) return
    val parts = hiddenSources
        .flatMap { FormatFilterRules.keysFor(it) }
        .filter { formatFilters.blocks(it) }
        .distinct()
        .map { FormatFilters.short(it) }
    val count = hiddenSources.size
    val noun = if (count == 1) "bron" else "bronnen"
    val filters = if (parts.isEmpty()) "" else " (${parts.joinToString(", ")})"
    Text(
        text = "$count $noun verborgen door je formaatinstellingen$filters. Zet ze terug via Instellingen > Afspelen > Formaten.",
        color = Color.White.copy(alpha = 0.55f),
        fontSize = 15.sp,
        modifier = Modifier.padding(vertical = 6.dp),
    )
}

/** Geen bron gevonden, als glasvlak met "Opnieuw proberen" (Apple: `VeyraStatusMessage`). */
@Composable
private fun SourceStatusMessage(
    text: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.06f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = text,
            color = VeyraColors.secondary,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            textAlign = TextAlign.Center,
        )
        extra?.invoke()
        if (actionText != null && onAction != null) {
            VeyraButton(text = actionText, onClick = onAction, prominent = false)
        }
    }
}

/** Uitklapbare uitleg onder de lijst (Apple: `VeyraSourceDiagnosticsFooter`). */
@Composable
private fun DiagnosticsFooter(diagnostics: List<SourceDiagnostic>, showAlways: Boolean = false) {
    if (diagnostics.isEmpty()) return
    val anyFound = diagnostics.any { it.state == DiagnosticState.Found }
    if (!showAlways && anyFound) return
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.06f), shape)
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.MonitorHeart,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = "Waarom geen bron van mijn server?",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (expanded) {
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                diagnostics.forEach { diagnostic ->
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = diagnostic.serverName,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val color = when (diagnostic.state) {
                            DiagnosticState.Found -> VeyraColors.green
                            DiagnosticState.MatchedNoSources -> VeyraColors.amber
                            DiagnosticState.NotFound -> Color.White.copy(alpha = 0.70f)
                            DiagnosticState.Failed -> VeyraColors.red
                        }
                        Text(
                            text = diagnostic.message,
                            color = color,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
    }
}

/** Melding over de aftelling heen (Apple: `VeyraAutoSourceBanner`). */
@Composable
private fun AutoSourceBanner(remaining: Int, onChooseSelf: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(red = 0.02f, green = 0.045f, blue = 0.065f).copy(alpha = 0.74f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Bolt,
            contentDescription = null,
            tint = VeyraColors.cyan,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = "Eerste bron wordt gekozen over $remaining s",
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        VeyraButton(text = "Zelf kiezen", onClick = onChooseSelf, prominent = false)
    }
}
