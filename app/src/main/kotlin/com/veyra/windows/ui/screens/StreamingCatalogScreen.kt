package com.veyra.windows.ui.screens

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
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * De overzichtspagina van één streamingdienst, zoals Apple's `VeyraBentoCatalogView` voor een
 * dienst (`Shared/Bento/VeyraBentoCatalog.swift`): bovenaan het logo en de naam van de dienst,
 * daaronder de tabbladen Films/Series (als beide iets hebben) en het posterraster van wat de
 * dienst in je kijkregio aanbiedt, nieuwste eerst. Een titel openen gaat naar de titelpagina.
 */
@Composable
fun StreamingCatalogScreen(
    provider: StreamingProvider,
    client: TmdbClient,
    onBack: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    privacy: PrivacyGate? = null,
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = ScreenPadding),
    ) {
        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            VeyraBackButton(onClick = onBack)
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(VeyraFrame.fill)
                    .border(1.5.dp, VeyraColors.cyan.copy(alpha = 0.42f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                RemoteImage(
                    url = provider.artUrl,
                    contentDescription = provider.name,
                    modifier = Modifier.fillMaxSize().padding(9.dp),
                    contentScale = ContentScale.Fit,
                )
            }
            Column {
                Text(
                    text = provider.name,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Films en series bij deze dienst",
                    color = VeyraColors.ice.copy(alpha = 0.62f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        when {
            loading -> VeyraLoading("Catalogus laden…")
            error != null -> Box(Modifier.fillMaxWidth().padding(top = 24.dp)) {
                VeyraEmptyState(
                    title = "Geen verbinding",
                    message = error ?: "De catalogus van deze dienst kon niet worden geladen.",
                    modifier = Modifier.widthIn(max = 640.dp),
                ) {
                    VeyraButton("Opnieuw proberen", { attempt += 1 })
                }
            }
            movies.isEmpty() && series.isEmpty() -> Box(Modifier.fillMaxWidth().padding(top = 24.dp)) {
                VeyraEmptyState(
                    title = "Geen titels gevonden",
                    message = "Er staan geen films of series van ${provider.name} in je kijkregio.",
                    modifier = Modifier.widthIn(max = 640.dp),
                )
            }
            else -> {
                val both = movies.isNotEmpty() && series.isNotEmpty()
                if (both) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ServiceTab("Films", movies.size, selectedKind == MediaKind.Movie) { selectedKind = MediaKind.Movie }
                        ServiceTab("Series", series.size, selectedKind == MediaKind.Series) { selectedKind = MediaKind.Series }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                if (selected.isEmpty()) {
                    VeyraEmptyState(
                        title = "Geen titels gevonden",
                        message = "Er staan geen titels in dit tabblad.",
                        modifier = Modifier.widthIn(max = 640.dp),
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 150.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = ScreenPadding),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        items(items = selected, key = { it.key }) { item ->
                            PosterCard(
                                item = item,
                                onClick = { onOpenItem(item) },
                                genre = HomeLogic.genreLabel(item.kind, item.genreIds),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Eén tabblad op de dienstpagina ("Films" / "Series"), in dezelfde cyaan capsule als Apple's tab. */
@Composable
private fun ServiceTab(title: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val active = hovered || focused
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .hoverable(interaction)
            .clip(shape)
            .background(
                VeyraColors.cyan.copy(alpha = if (selected) 0.26f else if (active) 0.16f else 0.06f),
                shape,
            )
            .border(
                1.dp,
                if (selected) VeyraColors.cyan else VeyraColors.cyan.copy(alpha = if (active) 0.7f else 0.3f),
                shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.86f),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Text(
            text = count.toString(),
            color = VeyraColors.cyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}
