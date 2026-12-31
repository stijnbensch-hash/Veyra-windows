package com.veyra.windows.ui.screens

import com.veyra.windows.data.servers.ShelfSourceIndex
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.StreamingProvider
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.home.HomeLogic
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.CardTitleMenu
import com.veyra.windows.ui.CardTitleMenuHost
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.watchedState
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.LocalVeyraHeader
import com.veyra.windows.ui.PictureUnderHeader
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.rememberBackdropUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

/**
 * De overzichtspagina van één streamingdienst, zoals Apple's `VeyraBentoCatalogView` voor een
 * dienst (`Shared/Bento/VeyraBentoCatalog.swift`): bovenaan een doorlopend beeld van de dienst
 * (360 hoog op de Mac, van rand tot rand) dat in de pagina wegdooft en elke acht seconden naar de
 * volgende titel van het tabblad wisselt (`VeyraHeroRotation.catalogSeconds`), daarop het logo en
 * de naam van de dienst, daaronder de tabbladen Films/Series als pillen en het posterraster van
 * wat de dienst in je kijkregio aanbiedt, nieuwste eerst. Een titel openen gaat naar de
 * titelpagina.
 */
@Composable
fun StreamingCatalogScreen(
    provider: StreamingProvider,
    client: TmdbClient,
    onBack: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    privacy: PrivacyGate? = null,
    watchedKeys: Set<String> = emptySet(),
    /** "Logo's in wit tonen" (Apple: `VeyraStreamingLogoStyle.whiteKey`). */
    logosWhite: Boolean = false,
    /** Apple's `VeyraPosterCard` op de dienstpagina: het titelmenu plus bekeken/voortgang op elke kaart. */
    cardMenu: CardTitleMenu? = null,
) {
    val key = "${provider.id}|${provider.watchRegion.orEmpty()}"
    var movies by remember(key, client) { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var series by remember(key, client) { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var loading by remember(key, client) { mutableStateOf(true) }
    var error by remember(key, client) { mutableStateOf<String?>(null) }
    var attempt by remember(key, client) { mutableIntStateOf(0) }
    var selectedKind by remember(key, client) { mutableStateOf(MediaKind.Movie) }
    val privacyLocked = privacy?.isLocked
    val privacyState = privacy?.store?.state

    LaunchedEffect(key, client, attempt, privacyLocked, privacyState) {
        loading = true
        error = null
        try {
            // Het land waaruit de dienst is toegevoegd (of de algemene kijkregio) bepaalt de watch_region.
            val region = provider.watchRegion
            val (loadedMovies, loadedSeries) = coroutineScope {
                val films = async { client.providerTitles(MediaKind.Movie, provider.id, watchRegion = region) }
                val shows = async { client.providerTitles(MediaKind.Series, provider.id, watchRegion = region) }
                films.await() to shows.await()
            }
            movies = PrivacyFilter.visibleCatalog(loadedMovies, privacy)
            series = PrivacyFilter.visibleCatalog(loadedSeries, privacy)
            selectedKind = when {
                movies.isNotEmpty() -> MediaKind.Movie
                series.isNotEmpty() -> MediaKind.Series
                else -> MediaKind.Movie
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "De catalogus van deze dienst kon niet worden geladen."
        }
        loading = false
    }

    val selected = if (selectedKind == MediaKind.Movie) movies else series
    // Apple's `heroPool`: de eerste tien titels van het huidige tabblad met een backdrop.
    val heroPool = remember(selectedKind, movies, series) {
        selected.filter { it.backdropUrl() != null }.take(10)
    }
    val heroPoolKey = remember(heroPool) { heroPool.map { it.key } }
    var heroIndex by remember(heroPoolKey) { mutableStateOf(0) }
    LaunchedEffect(heroPoolKey) {
        heroIndex = 0
        if (heroPool.size <= 1) return@LaunchedEffect
        while (true) {
            delay(HERO_ROTATION_SECONDS * 1000L)
            heroIndex = (heroIndex + 1) % heroPool.size
        }
    }

    // Het beeld van de dienst loopt door onder de kop, waar ook de terugknop staat.
    PictureUnderHeader(heroPool.isNotEmpty())
    val headerInset = LocalVeyraHeader.current.inset
    Box(Modifier.fillMaxSize()) {
        if (heroPool.isNotEmpty()) {
            val safeHero = heroIndex.coerceIn(0, heroPool.lastIndex)
            Crossfade(
                targetState = safeHero,
                animationSpec = tween(900),
                modifier = Modifier.fillMaxWidth().height(STREAMING_HERO_HEIGHT + headerInset),
            ) { shown ->
                val spot = heroPool[shown.coerceIn(0, heroPool.lastIndex)]
                Box(Modifier.fillMaxSize()) {
                    RemoteImage(
                        url = rememberBackdropUrl(spot, 1280),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                    // Apple's `VeyraHeroArtworkBackground`: het beeld dooft onderaan weg in de pagina.
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.45f to Color.Transparent,
                                0.75f to VeyraColors.background.copy(alpha = 0.55f),
                                1.0f to VeyraColors.background,
                            ),
                        ),
                    )
                }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 192.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp + headerInset, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(26.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(VeyraFrame.fill),
                            contentAlignment = Alignment.Center,
                        ) {
                            RemoteImage(
                                url = provider.artUrl,
                                contentDescription = provider.name,
                                modifier = Modifier.fillMaxSize().padding(8.dp),
                                contentScale = ContentScale.Fit,
                                white = logosWhite,
                            )
                        }
                        Text(
                            text = provider.name,
                            color = Color.White,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val both = movies.isNotEmpty() && series.isNotEmpty()
                    if (both) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            ServiceTab("Films", selectedKind == MediaKind.Movie) { selectedKind = MediaKind.Movie }
                            ServiceTab("Series", selectedKind == MediaKind.Series) { selectedKind = MediaKind.Series }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
            when {
                loading -> item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                        VeyraLoading("Catalogus laden…")
                    }
                }
                error != null -> item(key = "error", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(top = 24.dp)) {
                        VeyraEmptyState(
                            title = "Geen verbinding",
                            message = error ?: "De catalogus van deze dienst kon niet worden geladen.",
                            modifier = Modifier.widthIn(max = 640.dp),
                        ) {
                            VeyraButton("Opnieuw proberen", { attempt += 1 })
                        }
                    }
                }
                movies.isEmpty() && series.isEmpty() -> item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(top = 24.dp)) {
                        VeyraEmptyState(
                            title = "Geen titels gevonden",
                            message = "Er staan geen films of series van ${provider.name} in je kijkregio.",
                            modifier = Modifier.widthIn(max = 640.dp),
                        )
                    }
                }
                selected.isEmpty() -> item(key = "empty-tab", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(top = 24.dp)) {
                        VeyraEmptyState(
                            title = "Geen titels gevonden",
                            message = "Er staan geen titels in dit tabblad.",
                            modifier = Modifier.widthIn(max = 640.dp),
                        )
                    }
                }
                else -> items(items = selected, key = { it.key }) { item ->
                    CardTitleMenuHost(menu = cardMenu, item = item) {
                        PosterCard(
                            item = item,
                            onClick = { onOpenItem(item) },
                            streamAvailable = ShelfSourceIndex.hasSource(item),
                            genre = HomeLogic.genreLabel(item.kind, item.genreIds),
                            watched = item.watchedState(watchedKeys),
                            // Apple's rasterrijafstand is 28 (`gridRowSpacing`); het raster zelf zet
                            // geen tussenruimte, zodat de kop en de tabbladen er 12 boven staan.
                            modifier = Modifier.padding(bottom = 28.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Apple's `serviceArtworkHeight` op de Mac (compact, breed scherm): 360. */
private val STREAMING_HERO_HEIGHT = 360.dp

/** Apple's `VeyraHeroRotation.catalogSeconds`: elke acht seconden een andere titel. */
private const val HERO_ROTATION_SECONDS = 8L

/**
 * Eén tabblad op de dienstpagina ("Films" / "Series"), zoals Apple's `tab(_ section)` in
 * `VeyraBentoCatalogView`: tekst in 16 semivetzwart, 14×7 marge, in een capsule; gekozen met
 * `VeyraFrame.fill` en een kader van 2, anders geen vulling en een kader van 1,5.
 */
@Composable
private fun ServiceTab(title: String, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val active = hovered || focused
    val shape = CircleShape
    Box(
        modifier = Modifier
            .hoverable(interaction)
            .clip(shape)
            .background(if (selected) VeyraFrame.fill else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)), shape)
            .border(
                width = if (selected) 2.dp else 1.5.dp,
                brush = if (selected || active) VeyraFrame.active else VeyraFrame.resting,
                shape = shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
