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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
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
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.veyra.windows.data.ask.SurprisePlan
import com.veyra.windows.data.ask.SurpriseRecommendation
import com.veyra.windows.data.ask.SurpriseShownStore
import com.veyra.windows.data.ask.SurpriseSuggestion
import com.veyra.windows.data.ask.SurpriseTasteStore
import com.veyra.windows.data.personal.AgeSuitability
import com.veyra.windows.data.personal.WatchProfilesStore
import com.veyra.windows.data.personal.NowExploration
import com.veyra.windows.data.personal.NowLogic
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.rememberPosterUrl
import com.veyra.windows.ui.formatRating
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** De kandidaten die bij het laden van Verras me zijn opgehaald, zodat een vervanger zonder netwerk kan. */
private data class SurpriseBase(
    val recommendations: List<SurpriseRecommendation>,
    val shelfItems: List<CatalogItem>,
    val fallbacks: List<CatalogItem>,
    val weights: Map<String, Double>,
    val seen: Set<String>,
)

/**
 * Verras me (Apple: `VeyraSurprisePanel`): vijf passende, gevarieerde titels als een verticale
 * lijst met poster (56 breed), soort · genre · score, de reden in cyaan en een chevron, met per titel
 * "Interessant" / "Niet interessant" en onderaan "Andere suggesties" en "Sluiten". De kandidaten
 * komen uit TMDB-aanbevelingen op wat je keek of bewaarde, aangevuld met je eigen favorieten en
 * kijklijst. Wat je al zag, al toonde, niet interessant vond of privé markeerde blijft weg.
 */
@Composable
fun SurpriseScreen(
    client: TmdbClient,
    favorites: SavedTitlesStore,
    watchlist: SavedTitlesStore,
    history: WatchHistoryStore,
    shownStore: SurpriseShownStore,
    tasteStore: SurpriseTasteStore,
    version: Int,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit,
    privacy: PrivacyGate? = null,
    /** "Verkennen" onder Home > Veyra Now (Apple: `VeyraNowSettings.explorationSharpness`). */
    explorationLevel: Int = NowExploration.BALANCED,
    /** Een kinderprofiel houdt te oude titels uit de suggesties (W1545). */
    profiles: WatchProfilesStore? = null,
) {
    if (!client.hasToken) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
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
    var base by remember { mutableStateOf<SurpriseBase?>(null) }
    var liked by remember { mutableStateOf(tasteStore.load().liked.toSet()) }
    var disliked by remember { mutableStateOf(tasteStore.load().disliked.toSet()) }

    fun planFrom(source: SurpriseBase, count: Int, blocked: Set<String>): SurprisePlan =
        Surprise.plan(
            count = count,
            recommendations = source.recommendations,
            shelfTitles = source.shelfItems,
            fallbackTitles = source.fallbacks,
            genreWeights = source.weights,
            isWatched = { item -> NowLogic.isSeen(item, source.seen) },
            isBlocked = { item -> privacy?.isTitleMarked(item.title) == true || item.key in blocked },
            recentlyShown = shownStore.shown(),
            explorationLevel = explorationLevel,
        )

    LaunchedEffect(client, reloadToken, version, privacyLocked, privacyState, profiles) {
        loading = true
        error = null
        try {
            val fav = PrivacyFilter.visibleSaved(favorites.all(), privacy)
            val wl = PrivacyFilter.visibleSaved(watchlist.all(), privacy)
            val ev = PrivacyFilter.visibleEvents(history.all(), privacy)
            val seeds = NowLogic.seeds(fav, wl, ev, limit = 6)
            val seen = NowLogic.seenIds(fav, wl, ev)
            val suitability = profiles?.let { AgeSuitability.current(it) }
            suspend fun ageFilter(items: List<CatalogItem>): List<CatalogItem> =
                if (suitability == null) items else suitability.fitting(items, client)

            val recommendations = coroutineScope {
                seeds.map { seed ->
                    async {
                        val items = runCatching {
                            client.recommendations(seed.kind, seed.tmdbId.toInt())
                        }.getOrDefault(emptyList())
                        ageFilter(PrivacyFilter.visibleCatalog(items, privacy)).map { item ->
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
                    ageFilter(
                        PrivacyFilter.visibleCatalog(
                            (trending.await() + movies.await() + series.await()).distinctBy { it.key },
                            privacy,
                        ),
                    )
                }
            } else emptyList()

            val shelfItems = ageFilter(
                (fav + wl).filter { (it.tmdbId ?: 0) > 0 }.map { it.toCatalogItem() },
            )
            val weights = Surprise.genreWeights(shelfItems)
            val loaded = SurpriseBase(recommendations, shelfItems, fallbacks, weights, seen)
            base = loaded
            val plan = planFrom(loaded, 5, disliked)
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

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 900.dp).fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Kop: dobbelsteen in cyaan, "Verras me" 28 bold, en rechts de sluitknop (xmark.circle.fill).
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Filled.Casino, contentDescription = null, tint = VeyraColors.cyan, modifier = Modifier.size(22.dp))
                Text("Verras me", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Icon(
                    imageVector = Icons.Filled.Cancel,
                    contentDescription = "Sluiten",
                    tint = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier.size(26.dp).clip(RoundedCornerShape(50)).clickable(onClick = onClose),
                )
            }

            when {
                error != null -> VeyraEmptyState(
                    title = "Er ging iets mis",
                    message = error ?: "Verras me kon niet worden geladen.",
                    modifier = Modifier.widthIn(max = 640.dp),
                ) {
                    VeyraButton("Opnieuw proberen", { reloadToken++ })
                }
                suggestions.isEmpty() && loading -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(vertical = 24.dp),
                ) {
                    CircularProgressIndicator(color = VeyraColors.cyan, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Text("Veyra zoekt een paar titels…", color = Color.White.copy(alpha = 0.7f), fontSize = 17.sp)
                }
                suggestions.isEmpty() && !loading -> Text(
                    text = "Nog geen suggesties. Veyra leert nog wat je mooi vindt.",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 17.sp,
                )
                else -> suggestions.forEach { suggestion ->
                    val key = suggestion.item.key
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SurpriseListRow(suggestion, onClick = { onOpenItem(suggestion.item) })
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            SurpriseRowButton(
                                text = if (key in liked) "Genoteerd" else "Interessant",
                                icon = Icons.Filled.ThumbUp,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val next = tasteStore.record(key, true)
                                    liked = next.liked.toSet()
                                    disliked = next.disliked.toSet()
                                },
                            )
                            SurpriseRowButton(
                                text = "Niet interessant",
                                icon = Icons.Filled.ThumbDown,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    // Niet interessant: voorgoed weg en meteen een vervanger, zoals Apple.
                                    val next = tasteStore.record(key, false)
                                    liked = next.liked.toSet()
                                    disliked = next.disliked.toSet()
                                    suggestions = suggestions.filterNot { it.item.key == key }
                                    val currentBase = base
                                    if (currentBase != null) {
                                        val existing = suggestions.map { it.item.key }.toSet()
                                        val replacement = planFrom(currentBase, 1, disliked + existing).suggestions.firstOrNull()
                                        if (replacement != null) {
                                            suggestions = suggestions + replacement
                                            shownStore.remember(listOf(replacement.item.key))
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // Onderaan: "Andere suggesties" en "Sluiten", elk de halve breedte.
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
                if (!loading || suggestions.isNotEmpty()) {
                    SurpriseRowButton(
                        text = "Andere suggesties",
                        icon = Icons.Filled.Refresh,
                        modifier = Modifier.weight(1f),
                        enabled = !loading,
                        onClick = { reloadToken++ },
                    )
                }
                SurpriseRowButton(
                    text = "Sluiten",
                    icon = Icons.Filled.Cancel,
                    modifier = Modifier.weight(1f),
                    onClick = onClose,
                )
            }
        }
    }
}

/** Apple's `meta`: "Film · Misdaad · ★ 7,4". */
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

/** Eén suggestie: poster 56×84, titel 17 semiveld, meta 14 wit 65%, reden 14 cyaan, chevron rechts. */
@Composable
private fun SurpriseListRow(suggestion: SurpriseSuggestion, onClick: () -> Unit) {
    val item = suggestion.item
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(16.dp)
    val fill = Brush.linearGradient(
        listOf(VeyraColors.cyan.copy(alpha = 0.12f), VeyraColors.cyan.copy(alpha = 0.04f)),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill, shape)
            .border(1.dp, if (hovered) VeyraColors.cyan else Color.White.copy(alpha = 0.10f), shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(84.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(VeyraColors.surface),
        ) {
            RemoteImage(
                url = rememberPosterUrl(item),
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = surpriseMeta(item)
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = suggestion.reason,
                color = VeyraColors.cyan,
                fontSize = 14.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = VeyraColors.cyan.copy(alpha = 0.8f),
            modifier = Modifier.size(18.dp),
        )
    }
}

/** Apple's `VeyraSurpriseRowStyle`: donkere kaart, cyaan kader onder de muis, nooit een wit vlak. */
@Composable
private fun SurpriseRowButton(
    text: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(16.dp)
    val fill = Brush.linearGradient(
        listOf(VeyraColors.cyan.copy(alpha = 0.12f), VeyraColors.cyan.copy(alpha = 0.04f)),
    )
    Row(
        modifier = modifier
            .clip(shape)
            .background(fill, shape)
            .border(1.dp, if (hovered && enabled) VeyraColors.cyan else Color.White.copy(alpha = 0.10f), shape)
            .hoverable(interaction, enabled = enabled)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = if (enabled) 1f else 0.5f),
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            color = Color.White.copy(alpha = if (enabled) 1f else 0.5f),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
