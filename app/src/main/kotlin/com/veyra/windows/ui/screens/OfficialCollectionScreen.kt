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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.FilmCollection
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraPosterShape
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.rememberBackdropUrl
import com.veyra.windows.ui.rememberPosterUrl
import com.veyra.windows.ui.rememberTitledPosterDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * De officiële TMDB-filmreeks als eigen pagina, zoals Apple's `VeyraCollectionDetailView` met
 * `source: .official(tmdbCollectionID:name:)`: bovenaan het clearlogo van het eerste deel (anders
 * de naam), het vervagende beeld, de omschrijving, "N films · M bekeken" met voortgangsbalk en
 * de brede knop "GA VERDER" (of "OPNIEUW BEKIJKEN" als alles bekeken is), plus "Bewaar als eigen
 * collectie". Daaronder de tijdlijn "VOLGORDE" op releasedatum: jaar, stip, poster, titel en
 * status (BEKEKEN / VOLGENDE / ONBEKEKEN).
 */
@Composable
fun OfficialCollectionScreen(
    collectionId: Int,
    name: String,
    client: TmdbClient,
    collections: CollectionsStore,
    watchedKeys: Set<String>,
    version: Int,
    onBack: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onPersonalChange: () -> Unit,
    privacy: PrivacyGate? = null,
) {
    var collection by remember(collectionId) { mutableStateOf<FilmCollection?>(null) }
    var loading by remember(collectionId) { mutableStateOf(true) }
    var error by remember(collectionId) { mutableStateOf<String?>(null) }
    var logoUrl by remember(collectionId) { mutableStateOf<String?>(null) }

    LaunchedEffect(collectionId, client) {
        loading = true
        error = null
        try {
            val loaded = withContext(Dispatchers.IO) { client.collection(collectionId) }
            if (loaded == null) {
                error = "Deze filmreeks kon niet worden gevonden."
            } else {
                collection = loaded
                // Apple: het clearlogo van het eerste deel van de reeks; zonder logo de naam als tekst.
                val first = loaded.items.firstOrNull { it.id > 0 }
                logoUrl = first?.let {
                    runCatching { client.logoUrl(MediaKind.Movie, it.id, it.title) }.getOrNull()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "De filmreeks kon niet worden geladen."
        }
        loading = false
    }

    // Een eigen gekozen logo voor het eerste deel ("Artwork aanpassen") gaat vóór TMDB's logo.
    val firstWithLogo = collection?.items?.firstOrNull { it.id > 0 }
    val chosenLogo = firstWithLogo?.let { ArtworkOverrides.clearLogoUrl(MediaKind.Movie, it.id) }
    Box(Modifier.fillMaxSize()) {
        when {
            loading && collection == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = VeyraColors.cyan, strokeWidth = 2.5.dp)
            }
            collection == null -> Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
            ) {
                VeyraBackButton(onBack)
                Spacer(Modifier.height(16.dp))
                VeyraEmptyState(
                    title = "Filmreeks niet gevonden",
                    message = error ?: "Deze filmreeks is niet beschikbaar.",
                )
            }
            else -> OfficialCollectionContent(
                collection = collection!!,
                name = name,
                logoUrl = chosenLogo ?: logoUrl,
                collections = collections,
                watchedKeys = watchedKeys,
                version = version,
                onOpenItem = onOpenItem,
                onPersonalChange = onPersonalChange,
                privacy = privacy,
            )
        }
        // De ronde terugknop zweeft linksboven over de pagina (Apple: `veyraMacFloatingBack`).
        VeyraBackButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 16.dp, top = 24.dp),
        )
    }
}

@Composable
private fun OfficialCollectionContent(
    collection: FilmCollection,
    name: String,
    logoUrl: String?,
    collections: CollectionsStore,
    watchedKeys: Set<String>,
    version: Int,
    onOpenItem: (CatalogItem) -> Unit,
    onPersonalChange: () -> Unit,
    privacy: PrivacyGate?,
) {
    val visible = remember(collection.items, privacy?.isLocked, privacy?.store?.state) {
        PrivacyFilter.visibleCatalog(collection.items, privacy)
    }
    val title = collection.name.ifBlank { name }
    val watched = remember(visible, watchedKeys) {
        visible.map { "tmdb:movie:${it.id}" in watchedKeys }
    }
    val watchedCount = watched.count { it }
    val fullyWatched = visible.isNotEmpty() && watchedCount == visible.size
    val nextIndex = watched.indexOfFirst { !it }
    val alreadySaved = remember(version, collections, collection.id) {
        collections.all().any { it.copiedFromTmdbCollectionId == collection.id }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            // Apple's `VeyraCollectionDetailView` buiten tvOS: 16 langs de randen, 16 boven en onder.
            .padding(bottom = 16.dp),
    ) {
        // De kop staat gecentreerd boven het beeld; het beeld vervaagt aan alle randen in de achtergrond.
        Box(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (!logoUrl.isNullOrBlank()) {
                RemoteImage(
                    url = logoUrl,
                    contentDescription = title,
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .heightIn(max = 70.dp),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        FadedBackdrop(
            url = collection.backdropUrl ?: visible.firstOrNull()?.let { rememberBackdropUrl(it) },
            contentDescription = title,
        )

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (collection.overview.isNotBlank()) {
                Text(
                    text = collection.overview,
                    color = VeyraColors.secondary,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (visible.isNotEmpty()) {
                Text(
                    text = if (fullyWatched) "COLLECTIE VOLTOOID · $watchedCount/${visible.size} bekeken"
                    else "${visible.size} films · $watchedCount bekeken",
                    color = VeyraColors.cyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.4.sp,
                )
                Box(
                    modifier = Modifier
                        .widthIn(max = 260.dp)
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.15f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(watchedCount.toFloat() / visible.size)
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(VeyraColors.cyan),
                    )
                }
                Spacer(Modifier.height(2.dp))
            }
            if (fullyWatched) {
                VeyraButton(
                    text = "OPNIEUW BEKIJKEN",
                    onClick = { onOpenItem(visible.first()) },
                    icon = Icons.Filled.PlayArrow,
                    modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                )
            } else if (nextIndex in visible.indices) {
                VeyraButton(
                    text = "GA VERDER",
                    onClick = { onOpenItem(visible[nextIndex]) },
                    icon = Icons.Filled.PlayArrow,
                    modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                )
            }
            VeyraButton(
                text = if (alreadySaved) "Al in je collecties" else "Bewaar als eigen collectie",
                enabled = !alreadySaved && visible.isNotEmpty(),
                onClick = {
                    collections.saveAsOwn(collection.name, collection.id, collection.items)
                    onPersonalChange()
                },
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(20.dp))

        // Apple's `journey()`: "VOLGORDE" in cyaan, dan de tijdlijn op releasedatum.
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(
                text = "VOLGORDE",
                color = VeyraColors.cyan.copy(alpha = 0.85f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp,
            )
            Spacer(Modifier.height(14.dp))
            if (visible.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    visible.forEachIndexed { index, film ->
                        JourneyCard(
                            film = film,
                            watched = watched[index],
                            isNext = index == nextIndex,
                            onClick = { onOpenItem(film) },
                        )
                    }
                }
            } else {
                Text(
                    text = "Geen films in deze reeks.",
                    color = VeyraColors.secondary,
                    fontSize = 14.sp,
                )
            }
        }
    }
}

/** Het reeksbeeld met vervagende randen (Apple: `stageArtworkFaded`, 220 punten hoog). */
@Composable
private fun FadedBackdrop(url: String?, contentDescription: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.2f to Color.Black,
                        0.8f to Color.Black,
                        1f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.2f to Color.Black,
                        0.8f to Color.Black,
                        1f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        RemoteImage(
            url = url,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
}

/**
 * Eén kaart in de reeks-tijdlijn (Apple: `journeyCard`): het jaar boven de poster, een stip
 * (cyaan als volgende, lichter als bekeken, anders grijs), de poster met een vinkje als hij
 * bekeken is, de titel eronder en de statusregel.
 */
@Composable
internal fun JourneyCard(
    film: CatalogItem,
    watched: Boolean,
    isNext: Boolean,
    onClick: () -> Unit,
    // Apple's `journeyCard`: bij chronologisch een volgnummer ("01") i.p.v. het jaar.
    label: String = film.year.orEmpty(),
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = VeyraPosterShape
    val placeholder = remember(film.title) {
        val hue = film.title.fold(7) { acc, c -> (acc * 31 + c.code) % 360 } / 360f
        Color(java.awt.Color.HSBtoRGB(hue, 0.30f, 0.24f))
    }
    // De poster met het titellogo erop, net als op de andere posterkaarten; met de gewone poster
    // blijft de titel als tekst eronder staan.
    rememberPosterUrl(film)
    val poster = rememberTitledPosterDisplay(film)
    Column(
        modifier = Modifier
            .width(100.dp)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            color = VeyraColors.secondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(
                    when {
                        watched -> VeyraColors.cyan.copy(alpha = 0.35f)
                        isNext -> VeyraColors.cyan
                        else -> Color.White.copy(alpha = 0.15f)
                    },
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .shadow(
                    elevation = if (hovered) 12.dp else 0.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = VeyraColors.cyan.copy(alpha = 0.35f),
                    spotColor = VeyraColors.red.copy(alpha = 0.22f),
                )
                .clip(shape)
                .background(placeholder),
        ) {
            RemoteImage(
                url = poster.url,
                contentDescription = film.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            // Zachte donkere voet onder de poster, zoals op `PosterCard`.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(42.dp)
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f))),
                    ),
            )
            if (watched) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Bekeken",
                    tint = VeyraColors.cyan,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(20.dp),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = if (hovered) 2.5.dp else 1.dp,
                        brush = if (hovered) {
                            Brush.verticalGradient(listOf(VeyraColors.ice, VeyraColors.cyan, VeyraColors.red))
                        } else {
                            SolidColor(Color.White.copy(alpha = 0.10f))
                        },
                        shape = shape,
                    ),
            )
        }
        if (poster.plain) {
            Text(
                text = film.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            // De titel staat al op de poster; even hoog houden zodat de kaarten op één lijn blijven.
            Spacer(Modifier.height(36.dp))
        }
        Text(
            text = when {
                watched -> "BEKEKEN"
                isNext -> "VOLGENDE"
                else -> "ONBEKEKEN"
            },
            color = when {
                isNext && !watched -> VeyraColors.cyan
                else -> VeyraColors.secondary
            },
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
        )
    }
}
