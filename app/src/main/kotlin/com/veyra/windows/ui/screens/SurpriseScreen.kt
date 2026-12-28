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
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.ask.AskEngine
import com.veyra.windows.data.ask.AskFilter
import com.veyra.windows.data.ask.Surprise
import com.veyra.windows.data.ask.SurpriseRecommendation
import com.veyra.windows.data.ask.SurpriseShownStore
import com.veyra.windows.data.ask.SurpriseSuggestion
import com.veyra.windows.data.personal.NowLogic
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.VeyraPosterShape
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.formatRating
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Verras me (Apple: `VeyraSurprisePanel`, Google TV: `SurpriseOverlay`): een paar passende,
 * gevarieerde titels met de echte reden eronder. De kandidaten komen uit TMDB-aanbevelingen op wat
 * je keek of bewaarde, aangevuld met je eigen favorieten en kijklijst. Wat je al zag, al toonde of
 * privé markeerde blijft weg. Alles lokaal gekozen; er wordt niets verstuurd.
 */
@Composable
fun SurpriseScreen(
    client: TmdbClient,
    favorites: SavedTitlesStore,
    watchlist: SavedTitlesStore,
    history: WatchHistoryStore,
    shownStore: SurpriseShownStore,
    version: Int,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenSettings: () -> Unit,
    privacy: PrivacyGate? = null,
) {
    if (!client.hasToken) {
        Column(Modifier.fillMaxSize().padding(ScreenPadding)) {
            VeyraSectionTitle("Verras me", subtitle = "Een paar titels die bij je passen, met de reden eronder")
            Spacer(Modifier.height(18.dp))
            VeyraEmptyState(
                title = "Verbind TMDB",
                message = "Verras me haalt aanbevelingen uit TMDB op basis van wat je keek en bewaarde. Stel je TMDB-token in bij Instellingen.",
                modifier = Modifier.widthIn(max = 640.dp),
            ) {
                VeyraButton("Naar Instellingen", onOpenSettings)
            }
        }
        return
    }

    val privacyLocked = privacy?.isLocked
    val privacyState = privacy?.store?.state
    var reloadToken by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var suggestions by remember { mutableStateOf<List<SurpriseSuggestion>>(emptyList()) }

    LaunchedEffect(client, reloadToken, version, privacyLocked, privacyState) {
        loading = true
        error = null
        try {
            val fav = PrivacyFilter.visibleSaved(favorites.all(), privacy)
            val wl = PrivacyFilter.visibleSaved(watchlist.all(), privacy)
            val ev = PrivacyFilter.visibleEvents(history.all(), privacy)
            val seeds = NowLogic.seeds(fav, wl, ev, limit = 6)
            val seen = NowLogic.seenIds(fav, wl, ev)

            val recommendations = coroutineScope {
                seeds.map { seed ->
                    async {
                        val items = runCatching {
                            client.recommendations(seed.kind, seed.tmdbId.toInt())
                        }.getOrDefault(emptyList())
                        PrivacyFilter.visibleCatalog(items, privacy).map { item ->
                            SurpriseRecommendation(
                                item = item,
                                genreSlug = Surprise.genreSlugs(item).firstOrNull().orEmpty(),
                                because = seed.title,
                            )
                        }
                    }
                }.awaitAll().flatten().distinctBy { it.item.key }
            }

            // Koud begin (nog niets gekeken of bewaard): de populaire titels van dit moment vullen aan.
            val fallbacks = if (recommendations.isEmpty()) {
                coroutineScope {
                    val trending = async { runCatching { client.trending() }.getOrDefault(emptyList()) }
                    val movies = async { runCatching { client.popularMovies() }.getOrDefault(emptyList()) }
                    val series = async { runCatching { client.popularSeries() }.getOrDefault(emptyList()) }
                    PrivacyFilter.visibleCatalog(
                        (trending.await() + movies.await() + series.await()).distinctBy { it.key },
                        privacy,
                    )
                }
            } else emptyList()

            val shelfItems = (fav + wl).filter { (it.tmdbId ?: 0) > 0 }.map { it.toCatalogItem() }
            val weights = Surprise.genreWeights(shelfItems)
            val plan = Surprise.plan(
                count = 5,
                recommendations = recommendations,
                shelfTitles = shelfItems,
                fallbackTitles = fallbacks,
                genreWeights = weights,
                isWatched = { item -> NowLogic.isSeen(item, seen) },
                isBlocked = { item -> privacy?.isTitleMarked(item.title) == true },
                recentlyShown = shownStore.shown(),
            )
            shownStore.remember(plan.pickedKeys)
            suggestions = plan.suggestions
            loading = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "Verras me kon niet worden geladen."
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = ScreenPadding, vertical = ScreenPadding)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                VeyraSectionTitle(
                    "Verras me",
                    subtitle = "Uit je smaak en je planken; wat je al zag of wegklikte blijft weg.",
                )
            }
            VeyraButton(
                text = if (loading) "Veyra zoekt…" else "Andere suggesties",
                onClick = { reloadToken++ },
                enabled = !loading,
            )
        }
        Spacer(Modifier.height(18.dp))
        when {
            loading && suggestions.isEmpty() -> VeyraLoading("Veyra zoekt een paar titels…")
            error != null -> VeyraEmptyState(
                title = "Er ging iets mis",
                message = error ?: "Verras me kon niet worden geladen.",
                modifier = Modifier.widthIn(max = 640.dp),
            ) {
                VeyraButton("Opnieuw proberen", { reloadToken++ })
            }
            suggestions.isEmpty() && !loading -> VeyraEmptyState(
                title = "Nog geen suggesties",
                message = "Veyra leert nog wat je mooi vindt. Zet een paar favorieten op je lijst of kijk iets, dan volgt hier vanzelf een lijstje.",
                modifier = Modifier.widthIn(max = 640.dp),
            )
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 196.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(suggestions, key = { it.item.key }) { suggestion ->
                    SurpriseCard(suggestion, onOpenItem)
                }
            }
        }
    }
}

private fun surpriseMeta(item: CatalogItem): String {
    val genre = item.genreIds.firstOrNull()?.let { id ->
        AskFilter.slugForGenreId(id, item.kind == MediaKind.Movie)
    }
    return listOfNotNull(
        if (item.kind == MediaKind.Movie) "Film" else "Serie",
        genre?.let { AskEngine.genreLabel(it) },
        item.rating?.let { "★ ${formatRating(it)}" },
    ).joinToString(" · ")
}

@Composable
private fun SurpriseCard(suggestion: SurpriseSuggestion, onOpenItem: (CatalogItem) -> Unit) {
    val item = suggestion.item
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = VeyraPosterShape
    Column(
        modifier = Modifier
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = { onOpenItem(item) }),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(shape)
                .background(
                    Brush.linearGradient(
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
                url = item.posterUrl(),
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(2.dp))
        val meta = surpriseMeta(item)
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                color = VeyraColors.secondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = suggestion.reason,
            color = VeyraColors.cyan,
            fontSize = 12.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 16.sp,
        )
    }
}
