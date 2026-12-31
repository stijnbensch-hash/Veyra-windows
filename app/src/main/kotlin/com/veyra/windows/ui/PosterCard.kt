package com.veyra.windows.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.PosterRatingSource
import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.artwork.ArtworkType
import com.veyra.windows.data.artwork.ClearLogoStore
import com.veyra.windows.data.artwork.TitledPoster
import com.veyra.windows.data.artwork.TitledPosterStore
import com.veyra.windows.data.poster.PosterEnrichmentRules
import com.veyra.windows.data.poster.PosterEnrichmentStore
import com.veyra.windows.data.poster.PosterRibbonKind
import com.veyra.windows.data.settings.GeneralDisplaySettings
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.VeyraPosterShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal fun formatRating(value: Double): String {
    val rounded = (value * 10).roundToInt()
    return "${rounded / 10}.${rounded % 10}"
}

internal fun catalogMeta(item: CatalogItem): String =
    listOfNotNull(item.year, item.rating?.let { "★ ${formatRating(it)}" }).joinToString(" · ")

/**
 * Posterkaart zoals Apple's `VeyraPosterCard`: 2:3-beeld in de eigen ongelijke postervorm
 * (`VeyraPosterShape`: twee diagonale hoeken sterk rond), een donker verloop onderin met de
 * genre/cijfer-pil op het beeld, en daaronder de titel links en het jaar rechts. In rust een
 * dun kader, onder de muis het ijs→cyaan→rood kader met een zachte gloed.
 */
@Composable
fun PosterCard(
    item: CatalogItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    genre: String? = null,
    watched: WatchedState = WatchedState.None,
    /** Naam van de mediaserver waarop deze titel staat als TMDB hem niet kent (Apple: `sourceLabel`). */
    sourceLabel: String? = null,
    /** Deze titel is nu te spelen via een gekoppelde mediaserver (Apple: `streamAvailable`). */
    streamAvailable: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = VeyraPosterShape
    val placeholder = remember(item.title) {
        val hue = item.title.fold(7) { acc, c -> (acc * 31 + c.code) % 360 } / 360f
        Color(java.awt.Color.HSBtoRGB(hue, 0.30f, 0.24f))
    }
    // Instellingen > Metadata > Posterverrijking (Apple: `PosterEnrichmentDefaults`): zonder
    // Better Posters geen badges, en elke schakelaar geldt alleen voor zijn eigen deel.
    val enrichmentOn = PosterEnrichmentStore.mode == com.veyra.windows.data.PosterEnrichmentMode.BetterPosters
    val showRating = PosterEnrichmentStore.showRating
    val ratingSource = PosterEnrichmentStore.ratingSource
    // Beoordelingsbron van de posterbadge (Apple: `VeyraPoster.ratingLabel`): gekozen bron uit
    // MDBList, en zonder waarde de TMDB-score die al op de titel meegegeven is.
    val ratingText = if (!enrichmentOn || !showRating) {
        null
    } else if (ratingSource == PosterRatingSource.TMDB) {
        item.rating?.takeIf { it > 0 }?.let { ratingSource.badgeText(it) }
    } else {
        PosterEnrichmentStore.alternateRating(item.kind, item.id)?.takeIf { it > 0 }?.let { ratingSource.badgeText(it) }
            ?: item.rating?.takeIf { it > 0 }?.let { PosterRatingSource.TMDB.badgeText(it) }
    }
    val enrichment = if (!enrichmentOn) {
        null
    } else {
        listOfNotNull(
            genre?.takeIf { it.isNotBlank() && PosterEnrichmentStore.showGenre },
            ratingText,
            PosterEnrichmentStore.certification(item.kind, item.id).takeIf { PosterEnrichmentStore.showAgeRating },
        ).joinToString(" · ").takeIf { it.isNotEmpty() }
    }
    // Poster-DNA (Apple: `.veyraPosterTint(for:)`): de hoofdkleur van de poster zelf.
    val tint = rememberPosterTint(item.posterUrl())
    // Het clearlogo onder de poster (Apple: `VeyraPosterTitleLogo`): één opzoeking per titel,
    // uit de sessiecache van `ClearLogoStore`; zonder logo blijft de titeltekst staan.
    val showsLogo = ArtworkOverrides.showsClearLogo
    val logoUrl = if (!showsLogo || item.id <= 0) null else ClearLogoStore.cached(item.kind, item.id)
    LaunchedEffect(item.kind, item.id, showsLogo, ArtworkOverrides.logoLanguage, ArtworkOverrides.logoFallbackLanguage) {
        if (showsLogo && item.id > 0) ClearLogoStore.load(item.kind, item.id, item.title)
    }
    // De poster met het titellogo erop (Apple: `VeyraTitledPoster`): een zelf gekozen poster gaat
    // voor, en zonder Kronix-koppeling of bekende titel blijft de gewone poster staan.
    val isMovie = item.kind == MediaKind.Movie
    val chosenPoster = if (item.id > 0) ArtworkOverrides.url(item.kind, item.id, ArtworkType.Poster, 500) else null
    val shouldRequestTitled = chosenPoster == null && sourceLabel.isNullOrBlank() && item.id > 0
    val showGenre = PosterEnrichmentStore.showGenre
    val showAgeRatingForPoster = PosterEnrichmentStore.showAgeRating
    val titledPoster = remember(
        shouldRequestTitled, item.id, isMovie, enrichmentOn, showGenre, showRating, showAgeRatingForPoster,
        ratingSource, TitledPosterStore.active,
    ) {
        if (!shouldRequestTitled) null else TitledPoster.request(
            tmdbId = item.id, isMovie = isMovie,
            genre = enrichmentOn && showGenre,
            rating = enrichmentOn && showRating,
            age = enrichmentOn && showAgeRatingForPoster,
            source = ratingSource,
        )
    }
    var titledReady by remember(titledPoster) {
        mutableStateOf(titledPoster != null && TitledPosterStore.isKnown(titledPoster.name))
    }
    var titledSkipped by remember(titledPoster) { mutableStateOf(false) }
    LaunchedEffect(titledPoster) {
        val poster = titledPoster ?: return@LaunchedEffect
        if (titledReady || titledSkipped) return@LaunchedEffect
        // Zo lang als Apple wacht de kaart op Kronix; daarna de gewone poster, en wisselt alsnog
        // in één keer zodra de poster met logo binnen is.
        var finished = false
        launch {
            val ok = TitledPosterStore.load(poster)
            // Kwam hij pas na de wachttijd, dan stond de gewone poster er al: die maakt nu plaats.
            titledReady = ok
            titledSkipped = !ok
            finished = true
        }
        delay(2500)
        if (!finished && !titledReady) titledSkipped = true
    }
    val showsTitled = titledPoster != null && titledReady && !titledSkipped
    val waitingForTitled = titledPoster != null && !titledReady && !titledSkipped
    val plainPoster = !showsTitled && !waitingForTitled
    val displayPosterUrl = when {
        showsTitled -> titledPoster?.url
        waitingForTitled -> null
        else -> item.posterUrl()
    }
    val logoBitmap = rememberRemoteBitmap(if (plainPoster) logoUrl else null)
    // Posterverrijking (Apple: `VeyraPosterRibbon` + `VeyraDigitalReleaseMark`): haal de trending-,
    // bioscoop-, "keert terug"- en digitale-releasedata op; de snapshot-state tekent de kaart bij.
    val showAgeRating = showAgeRatingForPoster
    LaunchedEffect(item.id, item.kind, item.releaseDate, enrichmentOn, showAgeRating, showRating, ratingSource) {
        if (enrichmentOn) PosterEnrichmentStore.loadIfNeeded(item)
    }
    val ribbon = if (enrichmentOn && PosterEnrichmentStore.showTrending) {
        PosterEnrichmentRules.ribbon(
            isMovie = isMovie,
            inCinema = PosterEnrichmentStore.isInCinema(item.id),
            rank = PosterEnrichmentStore.trendingRank(item.id, isMovie),
            isFresh = PosterEnrichmentRules.isFresh(item.releaseDate, System.currentTimeMillis()),
            returning = PosterEnrichmentStore.isReturning(item.id),
        )
    } else {
        null
    }
    val digitalRelease = if (isMovie && enrichmentOn && PosterEnrichmentStore.showDigitalRelease) {
        PosterEnrichmentStore.digitalDate(item.id)?.takeIf { PosterEnrichmentStore.digitalAvailable(item.id) }
    } else {
        null
    }
    Column(
        modifier = modifier
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .shadow(
                    elevation = if (hovered) 14.dp else 0.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = tint?.copy(alpha = 0.55f) ?: VeyraColors.cyan.copy(alpha = 0.35f),
                    spotColor = tint?.copy(alpha = 0.55f) ?: VeyraColors.red.copy(alpha = 0.22f),
                )
                .clip(shape)
                .background(placeholder),
        ) {
            RemoteImage(
                url = displayPosterUrl,
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            // Trendlint bovenaan de poster, gecentreerd over de volle breedte (Apple: `VeyraPosterRibbon`).
            ribbon?.let { kind ->
                PosterRibbonBadge(
                    kind = kind,
                    modifier = Modifier
                        .align(Alignment.TopCenter),
                )
            }
            // Kijkstand rechtsboven (Apple: `traktWatchedCheckmark`, marge 7): ✓ cyaan als bekeken.
            // Staat er een lint, dan hangt het merkteken eronder in plaats van erover.
            PosterWatchedMark(
                state = watched,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = if (ribbon != null) 24.dp else 7.dp, end = 7.dp),
            )
            // Linksboven: digitaal-release-teken en de bronnaam als TMDB de titel niet kent
            // (Apple: `VeyraDigitalReleaseMark` + `sourceLabel`), samen in één kolom.
            if (digitalRelease != null || !sourceLabel.isNullOrBlank()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(5.dp),
                ) {
                    if (digitalRelease != null) {
                        DigitalReleaseMark(digitalRelease)
                    }
                    sourceLabel?.takeIf { it.isNotBlank() }?.let { label ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = label.uppercase(),
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            // Rechtsonder: "deze kun je nu starten" (Apple: `VeyraStreamBadge`).
            if (streamAvailable) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(VeyraColors.cyan)
                        .border(0.5.dp, Color.Black.copy(alpha = 0.18f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Stream beschikbaar",
                        tint = Color.Black,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
            // Zachte donkere voet onder de poster, zodat de pil op lichte beelden leesbaar blijft.
            Box(
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f)),
                        ),
                    ),
            )
            // Genre, beoordeling en leeftijd staan op een poster met logo al in het beeld.
            if (plainPoster && !enrichment.isNullOrEmpty()) {
                Box(
                    modifier = Modifier
                        .align(androidx.compose.ui.Alignment.BottomCenter)
                        .padding(start = 6.dp, end = 6.dp, bottom = 6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .border(1.dp, VeyraFrame.resting, RoundedCornerShape(50))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = enrichment,
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // Kader als aparte laag over het beeld (Apple: `VeyraFocusedPosterStroke` met
            // `veyraPosterTint`): in rust een dunne rand in de kleur van het beeld (42%), onder de
            // muis de gradient tint→wit→tint; zonder tint het ijs→cyaan→rood-kader.
            val strokeBrush: Brush? = when {
                hovered && tint != null -> Brush.horizontalGradient(
                    listOf(tint, Color.White.copy(alpha = 0.85f), tint),
                )
                hovered -> VeyraFrame.active
                tint != null -> SolidColor(tint.copy(alpha = 0.42f))
                else -> null
            }
            if (strokeBrush != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(
                            width = if (hovered) 2.5.dp else 1.2.dp,
                            brush = strokeBrush,
                            shape = shape,
                        ),
                )
            }
        }
        // Instellingen > Algemeen > Weergave (Apple: `VeyraPoster` + `VeyraBentoTiles`):
        // "Releasejaar tonen" en "Titel onder poster verbergen". Zonder titel blijft het jaar
        // rechts staan, zoals Apple (`if hideTitlesUnderPosters { yearLabel }`).
        val showYear = GeneralDisplaySettings.showReleaseYear && !item.year.isNullOrBlank()
        val hideTitle = GeneralDisplaySettings.hideTitlesUnderPosters
        if (!hideTitle || showYear) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = androidx.compose.ui.Alignment.Top,
            ) {
                // Met een poster met logo staat de titel al in het beeld; dan blijft alleen het jaar.
                if (!hideTitle && plainPoster) {
                    if (logoBitmap != null) {
                        // Met clearlogo: het logo gecentreerd op de posterbreedte, het jaar eronder
                        // (Apple: `VeyraPosterTitleRow`).
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Image(
                                bitmap = logoBitmap,
                                contentDescription = item.title,
                                modifier = Modifier.height(40.dp).widthIn(max = 150.dp),
                                contentScale = ContentScale.Fit,
                            )
                            if (ArtworkOverrides.showsTextUnderLogo) {
                                Text(
                                    text = item.title,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (showYear) {
                                Text(
                                    text = item.year.orEmpty(),
                                    color = VeyraColors.cyan,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        }
                    } else {
                        Text(
                            text = item.title,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 17.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (showYear && !(!hideTitle && logoBitmap != null)) {
                    if (!hideTitle) Spacer(Modifier.width(6.dp))
                    Text(
                        text = item.year.orEmpty(),
                        color = VeyraColors.cyan,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private val posterRibbonPurple = Color(red = 0.69f, green = 0.32f, blue = 0.87f)
private val posterRibbonGrey = Color(red = 0.50f, green = 0.50f, blue = 0.54f)

/**
 * Het trendlint bovenaan de poster (Apple: `VeyraPosterRibbon`): onderaan afgeronde hoeken, een
 * gedempte donkere vulling met de kleur van het lint erover, en witte vette tekst. De kleuren
 * volgen Apple: rood voor "In de bioscoop", cyaan voor de rangschikking, groen voor "Nieuw",
 * paars voor "Keert terug" en grijs voor "Trending".
 */
@Composable
private fun PosterRibbonBadge(kind: PosterRibbonKind, modifier: Modifier = Modifier) {
    val text = when (kind) {
        PosterRibbonKind.InCinema -> "In de bioscoop"
        is PosterRibbonKind.Rank -> "#${kind.rank} Vandaag"
        PosterRibbonKind.Fresh -> "Nieuw"
        PosterRibbonKind.Returning -> "Keert terug"
        PosterRibbonKind.Trending -> "Trending"
    }
    val accent = when (kind) {
        PosterRibbonKind.InCinema -> VeyraColors.red
        is PosterRibbonKind.Rank -> VeyraColors.cyan
        PosterRibbonKind.Fresh -> VeyraColors.green
        PosterRibbonKind.Returning -> posterRibbonPurple
        PosterRibbonKind.Trending -> posterRibbonGrey
    }
    val shape = RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp)
    Box(
        modifier = modifier
            .padding(horizontal = 22.dp)
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.72f))
            .background(accent.copy(alpha = 0.45f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val digitalReleaseFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("nl-NL"))

/**
 * Het digitale-release-teken linksboven op de poster (Apple: `VeyraDigitalReleaseMark`): een
 * gedempt rondje met een scherm-afspeelicoon, alleen voor films die al digitaal verschenen zijn.
 */
@Composable
private fun DigitalReleaseMark(date: java.time.LocalDate) {
    val label = "Digitaal verschenen op ${date.format(digitalReleaseFormatter)}"
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .border(1.dp, VeyraFrame.quiet, CircleShape)
            .padding(3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.SmartDisplay,
            contentDescription = label,
            tint = Color.White.copy(alpha = 0.92f),
            modifier = Modifier.size(10.dp),
        )
    }
}
