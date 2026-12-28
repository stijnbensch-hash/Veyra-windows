package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.CastPerson
import com.veyra.windows.data.FilmCollection
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.Review
import com.veyra.windows.data.SeriesEpisode
import com.veyra.windows.data.SeriesSeason
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.home.HomeLogic
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.personal.JournalStore
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.TitleKey
import com.veyra.windows.data.personal.TitleRatingsStore
import com.veyra.windows.data.mdblist.MdbListController
import com.veyra.windows.data.mdblist.MdbScores
import com.veyra.windows.data.kronix.KronixController
import com.veyra.windows.data.kronix.KronixSocialRule
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.playback.ResumeRule
import com.veyra.windows.data.playback.WatchProgressEntry
import com.veyra.windows.data.playback.WatchProgressStore
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.servers.LibraryItem
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.RatingPickerRow
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraIconButton
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** De twee tabbladen van de seriepagina (Apple: `VeyraSeriesTab`). */
private enum class SeriesTab { Episodes, Details }

/** De aflevering die de brede knop op de seriepagina start (Apple: `VeyraContinueRule.Target`). */
private data class ContinueTarget(val season: Int, val episode: Int, val isResuming: Boolean)

/**
 * Titelpagina zoals Apple's films/series-detail. Bij een film: achtergrond bovenaan, clearlogo,
 * cijfers en omschrijving, met "Play" naar de bronzoeker. Bij een serie de seriepagina van Apple
 * (`SeriesDetailView` + `VeyraSeriesEpisodes`): de tabbladen "Afleveringen"/"Details", een brede
 * knop "Verder kijken"/"Play", seizoenkaarten met posters en de TMDB-afleveringen met thumbnails.
 */
@Composable
fun DetailScreen(
    item: CatalogItem,
    accounts: List<MediaServerAccount>,
    client: TmdbClient,
    favorites: SavedTitlesStore,
    watchlist: SavedTitlesStore,
    ratings: TitleRatingsStore,
    collections: CollectionsStore,
    history: WatchHistoryStore,
    personalVersion: Int,
    onPersonalChange: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectSources: (CatalogItem) -> Unit,
    onSelectEpisode: (CatalogItem, LibraryItem) -> Unit,
    onEpisodes: (CatalogItem, List<LibraryItem>) -> Unit = { _, _ -> },
    privacy: PrivacyGate? = null,
    trakt: TraktController? = null,
    kronix: KronixController? = null,
    mdbList: MdbListController? = null,
    journal: JournalStore? = null,
    progressStore: WatchProgressStore? = null,
) {
    val enabled = accounts.filter { it.enabled }
    var filmCollection by remember(item.key) { mutableStateOf<FilmCollection?>(null) }
    var mdbScores by remember(item.key) { mutableStateOf<MdbScores?>(null) }
    var logoUrl by remember(item.key) { mutableStateOf<String?>(null) }
    var similarTitles by remember(item.key) { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var cast by remember(item.key) { mutableStateOf<List<CastPerson>>(emptyList()) }
    var reviews by remember(item.key) { mutableStateOf<List<Review>>(emptyList()) }
    val watched = remember(item.key, personalVersion, history) {
        TitleKey.contentId(TitleKey.of(item))?.let { history.isWatched(it) } == true
    }

    // Clearlogo boven de titel, zoals Apple's titelpagina (`VeyraTitleLogo`); valt terug op tekst.
    LaunchedEffect(item.key, client) {
        if (item.id <= 0 || !client.hasToken) {
            logoUrl = null
            return@LaunchedEffect
        }
        logoUrl = runCatching { client.logoUrl(item.kind, item.id, item.title) }.getOrNull()
    }
    LaunchedEffect(item.key, client) {
        if (item.kind != MediaKind.Movie || item.id <= 0 || !client.hasToken) return@LaunchedEffect
        filmCollection = runCatching {
            withContext(Dispatchers.IO) { client.filmCollectionForMovie(item.id) }
        }.getOrNull()
    }

    // "Soortgelijke titels" onderaan de titelpagina, zoals Apple's `SimilarTitlesRow`.
    LaunchedEffect(item.key, client, privacy?.isLocked, privacy?.store?.state) {
        if (item.id <= 0 || !client.hasToken) {
            similarTitles = emptyList()
            return@LaunchedEffect
        }
        similarTitles = runCatching { client.similar(item.kind, item.id) }.getOrDefault(emptyList())
    }

    // Cast en recensies van TMDB (Apple: `CastRow` en `ReviewsSection` onder de titelgegevens).
    LaunchedEffect(item.key, client) {
        if (item.id <= 0 || !client.hasToken) {
            cast = emptyList()
            reviews = emptyList()
            return@LaunchedEffect
        }
        cast = runCatching { client.credits(item.kind, item.id) }.getOrDefault(emptyList())
        reviews = runCatching { client.reviews(item.kind, item.id) }.getOrDefault(emptyList())
    }

    // Cijfers van MDBList (Apple: `MDBListScores` in de titelkop), alleen met een eigen sleutel.
    LaunchedEffect(item.key, mdbList?.hasKey) {
        val controller = mdbList
        if (controller == null || !controller.hasKey || item.id <= 0) {
            mdbScores = null
            return@LaunchedEffect
        }
        mdbScores = runCatching { controller.scores(item.id.toLong(), item.kind == MediaKind.Movie) }.getOrNull()
    }

    // Seriepagina: seizoenen en afleveringen van TMDB (Apple: SeriesDetailView + VeyraSeriesEpisodes).
    var seriesSeasons by remember(item.key) { mutableStateOf<List<SeriesSeason>?>(null) }
    var seasonsError by remember(item.key) { mutableStateOf<String?>(null) }
    var seasonsAttempt by remember(item.key) { mutableIntStateOf(0) }
    var seasonEpisodes by remember(item.key) { mutableStateOf<Map<Int, List<SeriesEpisode>>>(emptyMap()) }
    var seasonError by remember(item.key) { mutableStateOf<Pair<Int, String>?>(null) }
    var episodesAttempt by remember(item.key) { mutableIntStateOf(0) }
    var selectedSeason by remember(item.key) { mutableStateOf<Int?>(null) }
    var seriesTab by remember(item.key) { mutableStateOf(SeriesTab.Episodes) }

    LaunchedEffect(item.key, client, seasonsAttempt) {
        if (item.kind != MediaKind.Series) return@LaunchedEffect
        if (item.id <= 0 || !client.hasToken) {
            seriesSeasons = emptyList()
            seasonsError = null
            return@LaunchedEffect
        }
        seasonsError = null
        try {
            seriesSeasons = withContext(Dispatchers.IO) { client.seriesSeasons(item.id) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            seasonsError = error.message ?: "De serie kon niet worden geladen."
        }
    }

    val seasonList = seriesSeasons.orEmpty()
    val continueTarget = remember(item.key, seasonList, personalVersion, progressStore) {
        if (item.kind == MediaKind.Series) seriesContinueTarget(item.id, seasonList, progressStore) else null
    }
    val initialSeason = remember(item.key, seasonList, continueTarget) {
        continueTarget?.season?.takeIf { number -> seasonList.any { it.number == number } }
            ?: seasonList.firstOrNull { it.number > 0 }?.number
            ?: seasonList.firstOrNull()?.number
    }
    LaunchedEffect(initialSeason) {
        if (selectedSeason == null && initialSeason != null) selectedSeason = initialSeason
    }

    LaunchedEffect(item.key, client, selectedSeason, episodesAttempt) {
        val season = selectedSeason ?: return@LaunchedEffect
        if (item.kind != MediaKind.Series || item.id <= 0 || !client.hasToken) return@LaunchedEffect
        if (seasonEpisodes[season] != null) return@LaunchedEffect
        seasonError = null
        try {
            val loaded = withContext(Dispatchers.IO) { client.seasonEpisodes(item.id, season) }
            seasonEpisodes = seasonEpisodes + (season to loaded)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            seasonError = season to (error.message ?: "De afleveringen konden niet worden geladen.")
        }
    }

    // De geladen afleveringen als bibliotheekitems, zodat de speler na het einde de volgende kan starten.
    LaunchedEffect(item.key, seasonEpisodes) {
        if (item.kind != MediaKind.Series) return@LaunchedEffect
        val all = seasonEpisodes.values.flatten().map { it.toLibraryItem(item) }
        if (all.isNotEmpty()) onEpisodes(item, all)
    }

    if (item.kind == MediaKind.Series) {
        SeriesDetailPage(
            item = item,
            enabledAccountCount = enabled.size,
            favorites = favorites,
            watchlist = watchlist,
            ratings = ratings,
            collections = collections,
            personalVersion = personalVersion,
            onPersonalChange = onPersonalChange,
            onOpenItem = onOpenItem,
            onBack = onBack,
            onOpenSettings = onOpenSettings,
            onSelectSources = { onSelectSources(item) },
            onOpenEpisode = { episode -> onSelectEpisode(item, episode.toLibraryItem(item)) },
            onOpenContinue = { target ->
                val episode = seasonEpisodes[target.season]?.firstOrNull { it.number == target.episode }
                    ?: SeriesEpisode(
                        id = 0,
                        season = target.season,
                        number = target.episode,
                        name = "Aflevering ${target.episode}",
                        overview = "",
                        airDate = null,
                        stillUrl = null,
                        runtime = null,
                        rating = null,
                    )
                onSelectEpisode(item, episode.toLibraryItem(item))
            },
            privacy = privacy,
            trakt = trakt,
            kronix = kronix,
            journal = journal,
            logoUrl = logoUrl,
            mdbScores = mdbScores,
            cast = cast,
            reviews = reviews,
            similarTitles = similarTitles,
            seasons = seriesSeasons,
            seasonsError = seasonsError,
            seasonEpisodes = seasonEpisodes,
            seasonError = seasonError,
            selectedSeason = selectedSeason,
            continueTarget = continueTarget,
            tab = seriesTab,
            onTabChange = { seriesTab = it },
            onSelectSeason = { selectedSeason = it },
            onRetrySeasons = { seasonsAttempt += 1 },
            onRetryEpisodes = {
                selectedSeason?.let { season -> seasonEpisodes = seasonEpisodes - season }
                episodesAttempt += 1
            },
            progressStore = progressStore,
        )
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        // Apple's titelpagina: het achtergrondbeeld staat bovenaan en loopt 120 punten door onder
        // zijn vak, waar het in de pagina vervaagt (Apple: `backdrop` + `veyraHeroBackdropBlend`).
        // Titel, cijfers en tekst staan in een eigen kolom dááronder, op die uitvloeiende staart.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(380.dp),
        ) {
            RemoteImage(
                url = item.backdropUrl(),
                contentDescription = item.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(500.dp)
                    .align(Alignment.Center),
                contentScale = ContentScale.Crop,
            )
            // Het beeld dooft onderaan uit in de paginagloed (Apple's 5-stop masker).
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(500.dp)
                    .align(Alignment.Center)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                Color.Transparent,
                                VeyraColors.background.copy(alpha = 0.15f),
                                VeyraColors.background.copy(alpha = 0.70f),
                                VeyraColors.background,
                            ),
                        ),
                    ),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val logo = logoUrl
            if (logo != null) {
                RemoteImage(
                    url = logo,
                    contentDescription = item.title,
                    modifier = Modifier
                        .width(if (item.kind == MediaKind.Movie) 320.dp else 360.dp)
                        .height(80.dp),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart,
                )
            } else {
                Text(
                    text = item.title,
                    color = Color.White,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Cijfers van IMDb, TMDB, Tomatometer, Metacritic, Trakt, Popcornmeter, Letterboxd en
            // MAL als icoon+cijfer-rij (Apple: `MetadataRatingsView`), direct onder de clearlogo.
            MetadataRatingsRow(scores = mdbScores, fallbackTmdbRating = item.rating)

            // Het jaar in cyaan en de bekeken-badge (Apple: `veyraYearStyle` + `VeyraWatchedBadge`).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item.year?.let { year ->
                    Text(
                        text = year,
                        color = VeyraColors.cyan.copy(alpha = 0.85f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                if (watched) {
                    WatchedBadge()
                }
            }

            // De genres in cyaan, zoals Apple's `VeyraGenreLine`: hooguit drie, gescheiden door " · ".
            val genreLine = HomeLogic.genreNames(item.kind, item.genreIds).take(3).joinToString(" · ")
            if (genreLine.isNotBlank()) {
                Text(
                    text = genreLine,
                    color = VeyraColors.cyan,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (item.overview.isNotBlank()) {
                Text(
                    text = item.overview,
                    style = MaterialTheme.typography.body1,
                    color = VeyraColors.secondary,
                )
            } else {
                Text(
                    text = "Geen Nederlandse beschrijving beschikbaar.",
                    style = MaterialTheme.typography.body1,
                    color = VeyraColors.secondary,
                )
            }

            // De brede afspeelknop met daaronder de ronde actieknoppen (Apple's titelpagina).
        DetailActionBar(
            item = item,
            enabledAccountCount = enabled.size,
            favorites = favorites,
            watchlist = watchlist,
            personalVersion = personalVersion,
            onPersonalChange = onPersonalChange,
            onSelectSources = { onSelectSources(item) },
            onOpenSettings = onOpenSettings,
            trakt = trakt,
            kronix = kronix,
            journal = journal,
        )
        if (privacy != null && privacy.hasPIN) {
            Spacer(Modifier.height(14.dp))
            val marked = privacy.isTitleMarked(item.title)
            VeyraChip(
                text = if (marked) "Privé" else "Maak privé",
                selected = marked,
                onClick = {
                    privacy.setTitle(item.title, !marked, TitleKey.contentId(TitleKey.of(item)))
                },
            )
        }
        Spacer(Modifier.height(20.dp))
        PersonalActionsCard(
            item = item,
            ratings = ratings,
            collections = collections,
            personalVersion = personalVersion,
            onPersonalChange = onPersonalChange,
            trakt = trakt,
            kronix = kronix,
        )
        Spacer(Modifier.height(22.dp))
        filmCollection?.let { collection ->
            OfficialCollectionCard(
                collection = collection,
                collections = collections,
                personalVersion = personalVersion,
                onOpenItem = onOpenItem,
                onPersonalChange = onPersonalChange,
                privacy = privacy,
            )
            Spacer(Modifier.height(22.dp))
        }
        CastRowSection(cast = cast)
        if (cast.isNotEmpty()) {
            Spacer(Modifier.height(22.dp))
        }
        ReviewsSection(reviews = reviews)
        if (reviews.isNotEmpty()) {
            Spacer(Modifier.height(22.dp))
        }
        TraktListsSection(item = item, trakt = trakt, onOpenItem = onOpenItem)
        if (trakt != null && trakt.linked && trakt.configured) {
            Spacer(Modifier.height(22.dp))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .veyraCard(radius = 18.dp)
                .padding(20.dp),
        ) {
            Text(
                text = "Bronnen en afspelen",
                style = MaterialTheme.typography.h4,
                color = Color.White,
            )
            Spacer(Modifier.height(6.dp))

            if (enabled.isEmpty()) {
                Text(
                    text = "Nog geen mediaservers gekoppeld. Koppel je eigen Jellyfin-, Emby-, Plex- of WebDAV-server; daarna zoekt Veyra bij deze titel naar direct afspeelbare bronnen.",
                    style = MaterialTheme.typography.body1,
                    color = VeyraColors.secondary,
                )
                Spacer(Modifier.height(12.dp))
                VeyraButton("Mediaservers beheren", onOpenSettings)
            } else {
                Text(
                    text = "Veyra vraagt al je ingeschakelde mediaservers tegelijk naar een direct afspeelbare bron wanneer je op \"Afspelen\" tikt, en laat in \"Waarom geen bron van mijn server?\" zien wat elke server deed.",
                    style = MaterialTheme.typography.body1,
                    color = VeyraColors.secondary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (enabled.size == 1) "1 mediaserver ingeschakeld" else "${enabled.size} mediaservers ingeschakeld",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
            }
        }
        val visibleSimilar = PrivacyFilter.visibleCatalog(similarTitles, privacy).filter { it.key != item.key }
        if (visibleSimilar.isNotEmpty()) {
            Spacer(Modifier.height(28.dp))
            VeyraSectionTitle("Vergelijkbaar")
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(38.dp),
            ) {
                visibleSimilar.take(18).forEach { similar ->
                    PosterCard(
                        item = similar,
                        onClick = { onOpenItem(similar) },
                        modifier = Modifier.width(130.dp),
                        genre = HomeLogic.genreLabel(similar.kind, similar.genreIds),
                    )
                }
            }
        }
        Spacer(Modifier.height(ScreenPadding))
        }
    }
        // De ronde terugknop zweeft linksboven over de pagina (Apple: `.overlay` + `ignoresSafeArea`).
        VeyraBackButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 16.dp, top = 50.dp),
        )
    }
}

/**
 * De actierij van de titelpagina zoals Apple's titelacties: de brede "Afspelen"-knop (bij een film;
 * bij een serie kies je hieronder een aflevering) en daaronder de ronde glasknoppen voor favoriet,
 * kijklijst en delen.
 */
@Composable
private fun DetailActionBar(
    item: CatalogItem,
    enabledAccountCount: Int,
    favorites: SavedTitlesStore,
    watchlist: SavedTitlesStore,
    personalVersion: Int,
    onPersonalChange: () -> Unit,
    onSelectSources: () -> Unit,
    onOpenSettings: () -> Unit,
    trakt: TraktController? = null,
    kronix: KronixController? = null,
    journal: JournalStore? = null,
) {
    val scope = rememberCoroutineScope()
    val isFavorite = remember(item.key, personalVersion) { favorites.contains(item) }
    val isListed = remember(item.key, personalVersion) { watchlist.contains(item) }
    val social = kronix?.social
    val shareContentID = KronixSocialRule.contentIDFor(item)
    var showShare by remember(item.key) { mutableStateOf(false) }
    val journalKey = remember(item.key) { TitleKey.contentId(TitleKey.of(item)) }
    var showJournal by remember(item.key) { mutableStateOf(false) }
    var journalVersion by remember(item.key) { mutableIntStateOf(0) }
    val noted = remember(journalKey, journal, journalVersion) {
        journalKey != null && journal?.note(journalKey) != null
    }
    if (showShare && social != null) {
        KronixShareDialog(item = item, controller = social, onDismiss = { showShare = false })
    }
    if (showJournal && journal != null && journalKey != null) {
        JournalEditorDialog(
            journal = journal,
            key = journalKey,
            title = item.title,
            onSaved = { journalVersion++ },
            onDismiss = { showJournal = false },
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (item.kind == MediaKind.Movie) {
            VeyraButton(
                text = if (enabledAccountCount == 0) "Mediaservers beheren" else "Play",
                onClick = { if (enabledAccountCount == 0) onOpenSettings() else onSelectSources() },
                modifier = Modifier.fillMaxWidth(),
                icon = if (enabledAccountCount == 0) null else Icons.Filled.PlayArrow,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VeyraIconButton(
                icon = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = if (isFavorite) "Uit favorieten" else "In favorieten",
                prominent = isFavorite,
                onClick = {
                    val nowFavorite = favorites.toggle(item)
                    kronix?.onFavorite(item, nowFavorite)
                    scope.launch { trakt?.mirrorFavorite(item, nowFavorite) }
                    onPersonalChange()
                },
            )
            VeyraIconButton(
                icon = if (isListed) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                contentDescription = if (isListed) "Van kijklijst" else "Op kijklijst",
                prominent = isListed,
                onClick = {
                    val nowListed = watchlist.toggle(item)
                    kronix?.onWatchlist(item, nowListed)
                    scope.launch { trakt?.mirrorWatchlist(item, nowListed) }
                    onPersonalChange()
                },
            )
            if (social != null && kronix?.linked == true && shareContentID != null) {
                VeyraIconButton(
                    icon = Icons.Filled.Share,
                    contentDescription = "Delen",
                    onClick = { showShare = true },
                )
            }
            if (journal != null && journalKey != null) {
                VeyraIconButton(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = "Kijkdagboek",
                    prominent = noted,
                    onClick = { showJournal = true },
                )
            }
        }
    }
}

/**
 * De cijferrij onder de clearlogo zoals Apple's `MetadataRatingsView`: voor elke bron het icoon
 * (hier een monogram, want Veyra Windows heeft geen merken-icons) en het cijfer in vette,
 * afgeronde cijfers. Volgorde en opmaak als Apple: IMDb, TMDB, Tomatometer, Metacritic, Trakt,
 * Popcornmeter, Letterboxd, MAL; percentages met "%", de rest met één decimaal.
 */
@Composable
private fun MetadataRatingsRow(scores: MdbScores?, fallbackTmdbRating: Double?) {
    data class Entry(val monogram: String, val color: Color, val value: String)
    val entries = buildList {
        scores?.imdb?.let { add(Entry("IM", Color(0xFFF5C518), MdbScores.rating(it))) }
        (scores?.tmdb ?: fallbackTmdbRating)?.let { add(Entry("TM", Color(0xFF01B4E4), MdbScores.rating(it))) }
        scores?.tomatometer?.let { add(Entry("RT", Color(0xFFFA320A), "$it%")) }
        scores?.metacritic?.let { add(Entry("MC", Color.White, "$it")) }
        scores?.trakt?.let { add(Entry("TR", Color(0xFFED1C24), MdbScores.rating(it))) }
        scores?.popcornmeter?.let { add(Entry("PM", Color(0xFFFF8A00), "$it%")) }
        scores?.letterboxd?.let { add(Entry("LB", Color(0xFF00E054), MdbScores.rating(it))) }
        scores?.mal?.let { add(Entry("MA", Color(0xFF2E51A2), MdbScores.rating(it))) }
    }
    if (entries.isEmpty()) return
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        entries.forEach { entry ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(VeyraColors.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = entry.monogram,
                        color = entry.color,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = entry.value,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

/** De "Bekeken"- of "N te gaan"-badge naast het jaar (Apple: `VeyraWatchedBadge` in cyaan met een vinkje). */
@Composable
private fun WatchedBadge(text: String = "Bekeken") {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(VeyraColors.surface)
            .border(1.dp, VeyraColors.cyan.copy(alpha = 0.9f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = null,
            tint = VeyraColors.cyan,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = text,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** De cast-rij boven "Vergelijkbaar" (Apple: `CastRow`): portretten van 84 dp met naam en rol. */
@Composable
private fun CastRowSection(cast: List<CastPerson>) {
    if (cast.isEmpty()) return
    VeyraSectionTitle("Cast")
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        cast.forEach { person ->
            Column(
                modifier = Modifier.width(108.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CastPortrait(person)
                Text(
                    text = person.name,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                person.role?.let { role ->
                    Text(
                        text = role,
                        color = VeyraColors.secondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CastPortrait(person: CastPerson) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .size(84.dp)
            .clip(shape)
            .background(VeyraColors.surface)
            .border(1.5.dp, VeyraFrame.resting, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (person.profileUrl != null) {
            RemoteImage(
                url = person.profileUrl,
                contentDescription = person.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                text = person.name.take(1).uppercase(),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** De recensies van kijkers (Apple: `ReviewsSection`): hooguit zes kaarten, uitklapbaar. */
@Composable
private fun ReviewsSection(reviews: List<Review>) {
    if (reviews.isEmpty()) return
    var expanded by remember { mutableStateOf<Set<Int>>(emptySet()) }
    VeyraSectionTitle("Recensies")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        reviews.take(6).forEachIndexed { index, review ->
            val isExpanded = index in expanded
            val isLong = review.content.length > 320
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VeyraFrame.fill)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ReviewAvatar(review)
                    Text(
                        text = review.author,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    review.rating?.let { rating ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = VeyraColors.cyan,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = MdbScores.rating(rating),
                                color = VeyraColors.cyan,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Text(
                    text = review.content,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 14.sp,
                    maxLines = if (isExpanded) Int.MAX_VALUE else 5,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isLong) {
                    Text(
                        text = if (isExpanded) "Minder tonen" else "Meer tonen",
                        color = VeyraColors.cyan,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable {
                            expanded = if (isExpanded) expanded - index else expanded + index
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReviewAvatar(review: Review) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(VeyraColors.surface),
        contentAlignment = Alignment.Center,
    ) {
        if (review.avatarUrl != null) {
            RemoteImage(
                url = review.avatarUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                text = review.author.take(1).uppercase(),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/**
 * De seriepagina van Apple (`SeriesDetailView` op iPad/Mac): het brede beeld als kolom rechts met
 * een zachte linkerrand, de tabbladen "Afleveringen"/"Details", de kop met poster, clearlogo,
 * cijfers, jaar, aantal seizoenen en omschrijving, de brede knop "Verder kijken"/"Play", de ronde
 * actieknoppen en daaronder de seizoenkaarten en de afleveringen van TMDB.
 */
@Composable
private fun SeriesDetailPage(
    item: CatalogItem,
    enabledAccountCount: Int,
    favorites: SavedTitlesStore,
    watchlist: SavedTitlesStore,
    ratings: TitleRatingsStore,
    collections: CollectionsStore,
    personalVersion: Int,
    onPersonalChange: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectSources: () -> Unit,
    onOpenEpisode: (SeriesEpisode) -> Unit,
    onOpenContinue: (ContinueTarget) -> Unit,
    privacy: PrivacyGate?,
    trakt: TraktController?,
    kronix: KronixController?,
    journal: JournalStore?,
    logoUrl: String?,
    mdbScores: MdbScores?,
    cast: List<CastPerson>,
    reviews: List<Review>,
    similarTitles: List<CatalogItem>,
    seasons: List<SeriesSeason>?,
    seasonsError: String?,
    seasonEpisodes: Map<Int, List<SeriesEpisode>>,
    seasonError: Pair<Int, String>?,
    selectedSeason: Int?,
    continueTarget: ContinueTarget?,
    tab: SeriesTab,
    onTabChange: (SeriesTab) -> Unit,
    onSelectSeason: (Int) -> Unit,
    onRetrySeasons: () -> Unit,
    onRetryEpisodes: () -> Unit,
    progressStore: WatchProgressStore?,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 900.dp
        if (wide) {
            SeriesWideBackdrop(url = item.backdropUrl(), width = maxWidth * 0.68f)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 40.dp),
        ) {
            if (wide) {
                Spacer(Modifier.height(90.dp))
            } else {
                SeriesTopBackdrop(item)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ScreenPadding),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 960.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SeriesTabBar(tab = tab, onSelect = onTabChange)
                    if (tab == SeriesTab.Episodes) {
                        SeriesHeader(
                            item = item,
                            logoUrl = logoUrl,
                            mdbScores = mdbScores,
                            seasons = seasons.orEmpty(),
                            progressStore = progressStore,
                            personalVersion = personalVersion,
                        )
                        continueTarget?.let { target ->
                            VeyraButton(
                                text = if (target.isResuming) "Verder kijken" else "Play",
                                onClick = { onOpenContinue(target) },
                                modifier = Modifier.width(360.dp),
                                icon = Icons.Filled.PlayArrow,
                            )
                        }
                        SeriesActionRow(
                            item = item,
                            favorites = favorites,
                            watchlist = watchlist,
                            personalVersion = personalVersion,
                            onPersonalChange = onPersonalChange,
                            trakt = trakt,
                            kronix = kronix,
                            journal = journal,
                        )
                        SeriesEpisodesSection(
                            item = item,
                            seasons = seasons,
                            seasonsError = seasonsError,
                            seasonEpisodes = seasonEpisodes,
                            seasonError = seasonError,
                            selectedSeason = selectedSeason,
                            continueTarget = continueTarget,
                            progressStore = progressStore,
                            personalVersion = personalVersion,
                            onSelectSeason = onSelectSeason,
                            onRetrySeasons = onRetrySeasons,
                            onRetryEpisodes = onRetryEpisodes,
                            onOpenEpisode = onOpenEpisode,
                        )
                    } else {
                        val genreLine = HomeLogic.genreNames(item.kind, item.genreIds).take(3).joinToString(" · ")
                        if (genreLine.isNotBlank()) {
                            Text(
                                text = genreLine,
                                color = VeyraColors.cyan,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = item.overview.ifBlank { "Geen Nederlandse beschrijving beschikbaar." },
                            style = MaterialTheme.typography.body1,
                            color = VeyraColors.secondary,
                        )
                    }
                }
                if (tab == SeriesTab.Details) {
                    CastRowSection(cast = cast)
                    if (cast.isNotEmpty()) Spacer(Modifier.height(4.dp))
                    ReviewsSection(reviews = reviews)
                    if (reviews.isNotEmpty()) Spacer(Modifier.height(4.dp))
                    TraktListsSection(item = item, trakt = trakt, onOpenItem = onOpenItem)
                    val visibleSimilar = PrivacyFilter.visibleCatalog(similarTitles, privacy).filter { it.key != item.key }
                    if (visibleSimilar.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        VeyraSectionTitle("Vergelijkbaar")
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(38.dp),
                        ) {
                            visibleSimilar.take(18).forEach { similar ->
                                PosterCard(
                                    item = similar,
                                    onClick = { onOpenItem(similar) },
                                    modifier = Modifier.width(130.dp),
                                    genre = HomeLogic.genreLabel(similar.kind, similar.genreIds),
                                )
                            }
                        }
                    }
                }
            }
        }
        // De ronde terugknop zweeft linksboven over de pagina (Apple: `.overlay` + `ignoresSafeArea`).
        VeyraBackButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 16.dp, top = 50.dp),
        )
    }
}

/** Het brede beeld van de serie als kolom tegen de rechterrand (Apple: `wideBackdrop`). */
@Composable
private fun SeriesWideBackdrop(url: String?, width: androidx.compose.ui.unit.Dp) {
    Box(Modifier.fillMaxSize()) {
        if (!url.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(width)
                    .align(Alignment.CenterEnd)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0f to Color.Transparent,
                                0.20f to Color.Black.copy(alpha = 0.18f),
                                0.40f to Color.Black.copy(alpha = 0.62f),
                                0.60f to Color.Black,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                RemoteImage(
                    url = url,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        // Donker onder de tekstkolom, zodat de titel en de afleveringen leesbaar blijven (Apple's overlay).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = 0.72f),
                        0.32f to Color.Black.copy(alpha = 0.48f),
                        0.55f to Color.Black.copy(alpha = 0.16f),
                        0.74f to Color.Transparent,
                    ),
                ),
        )
    }
}

/** Het achtergrondbeeld boven de seriepagina op smalle vensters (Apple: `backdrop`). */
@Composable
private fun SeriesTopBackdrop(item: CatalogItem) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp),
    ) {
        RemoteImage(
            url = item.backdropUrl(),
            contentDescription = item.title,
            modifier = Modifier.fillMaxWidth().height(460.dp).align(Alignment.Center),
            contentScale = ContentScale.Crop,
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(460.dp)
                .align(Alignment.Center)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            Color.Transparent,
                            VeyraColors.background.copy(alpha = 0.15f),
                            VeyraColors.background.copy(alpha = 0.70f),
                            VeyraColors.background,
                        ),
                    ),
                ),
        )
    }
}

/** De tabbladen "Afleveringen"/"Details" (Apple: `VeyraSeriesTabBar`, niet-tvOS-maten). */
@Composable
private fun SeriesTabBar(tab: SeriesTab, onSelect: (SeriesTab) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(SeriesTab.Episodes to "Afleveringen", SeriesTab.Details to "Details").forEach { (value, label) ->
            val selected = tab == value
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = if (selected) 0.92f else 0.10f))
                    .clickable { onSelect(value) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = label,
                    color = if (selected) Color.Black else Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/** De kop van de seriepagina: poster 130×195 naast clearlogo, cijfers, feiten en omschrijving. */
@Composable
private fun SeriesHeader(
    item: CatalogItem,
    logoUrl: String?,
    mdbScores: MdbScores?,
    seasons: List<SeriesSeason>,
    progressStore: WatchProgressStore?,
    personalVersion: Int,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.Top,
    ) {
        val posterShape = RoundedCornerShape(12.dp)
        Box(
            modifier = Modifier
                .size(width = 130.dp, height = 195.dp)
                .clip(posterShape)
                .background(Color.White.copy(alpha = 0.08f)),
        ) {
            RemoteImage(
                url = item.posterUrl(),
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (logoUrl != null) {
                RemoteImage(
                    url = logoUrl,
                    contentDescription = item.title,
                    modifier = Modifier.width(360.dp).height(80.dp),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart,
                )
            } else {
                Text(
                    text = item.title,
                    color = Color.White,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MetadataRatingsRow(scores = mdbScores, fallbackTmdbRating = item.rating)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item.year?.let { year ->
                    Text(
                        text = year,
                        color = VeyraColors.cyan.copy(alpha = 0.85f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                val seasonCount = seasons.count { it.number > 0 }
                if (seasonCount > 0) {
                    Text(
                        text = if (seasonCount == 1) "1 seizoen" else "$seasonCount seizoenen",
                        color = VeyraColors.secondary,
                        fontSize = 15.sp,
                    )
                }
                val badge = remember(item.key, seasons, personalVersion, progressStore) {
                    seriesWatchedBadgeText(item.id, seasons, progressStore)
                }
                if (badge != null) {
                    WatchedBadge(text = badge)
                }
            }
            if (item.overview.isNotBlank()) {
                Text(
                    text = item.overview,
                    color = VeyraColors.secondary,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** De ronde actieknoppen onder "Verder kijken"/"Play" (Apple: `seriesButtonRow`, hier de knoppen die Windows heeft). */
@Composable
private fun SeriesActionRow(
    item: CatalogItem,
    favorites: SavedTitlesStore,
    watchlist: SavedTitlesStore,
    personalVersion: Int,
    onPersonalChange: () -> Unit,
    trakt: TraktController?,
    kronix: KronixController?,
    journal: JournalStore?,
) {
    val scope = rememberCoroutineScope()
    val isFavorite = remember(item.key, personalVersion) { favorites.contains(item) }
    val isListed = remember(item.key, personalVersion) { watchlist.contains(item) }
    val social = kronix?.social
    val shareContentID = KronixSocialRule.contentIDFor(item)
    var showShare by remember(item.key) { mutableStateOf(false) }
    val journalKey = remember(item.key) { TitleKey.contentId(TitleKey.of(item)) }
    var showJournal by remember(item.key) { mutableStateOf(false) }
    var journalVersion by remember(item.key) { mutableIntStateOf(0) }
    val noted = remember(journalKey, journal, journalVersion) {
        journalKey != null && journal?.note(journalKey) != null
    }
    if (showShare && social != null) {
        KronixShareDialog(item = item, controller = social, onDismiss = { showShare = false })
    }
    if (showJournal && journal != null && journalKey != null) {
        JournalEditorDialog(
            journal = journal,
            key = journalKey,
            title = item.title,
            onSaved = { journalVersion++ },
            onDismiss = { showJournal = false },
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VeyraIconButton(
            icon = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = if (isFavorite) "Uit favorieten" else "In favorieten",
            prominent = isFavorite,
            onClick = {
                val nowFavorite = favorites.toggle(item)
                kronix?.onFavorite(item, nowFavorite)
                scope.launch { trakt?.mirrorFavorite(item, nowFavorite) }
                onPersonalChange()
            },
        )
        VeyraIconButton(
            icon = if (isListed) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
            contentDescription = if (isListed) "Van kijklijst" else "Op kijklijst",
            prominent = isListed,
            onClick = {
                val nowListed = watchlist.toggle(item)
                kronix?.onWatchlist(item, nowListed)
                scope.launch { trakt?.mirrorWatchlist(item, nowListed) }
                onPersonalChange()
            },
        )
        if (social != null && kronix?.linked == true && shareContentID != null) {
            VeyraIconButton(
                icon = Icons.Filled.Share,
                contentDescription = "Delen",
                onClick = { showShare = true },
            )
        }
        if (journal != null && journalKey != null) {
            VeyraIconButton(
                icon = Icons.AutoMirrored.Filled.MenuBook,
                contentDescription = "Kijkdagboek",
                prominent = noted,
                onClick = { showJournal = true },
            )
        }
    }
}

/** Seizoenkaarten en de afleveringen van het gekozen seizoen (Apple: `VeyraSeriesEpisodes`). */
@Composable
private fun SeriesEpisodesSection(
    item: CatalogItem,
    seasons: List<SeriesSeason>?,
    seasonsError: String?,
    seasonEpisodes: Map<Int, List<SeriesEpisode>>,
    seasonError: Pair<Int, String>?,
    selectedSeason: Int?,
    continueTarget: ContinueTarget?,
    progressStore: WatchProgressStore?,
    personalVersion: Int,
    onSelectSeason: (Int) -> Unit,
    onRetrySeasons: () -> Unit,
    onRetryEpisodes: () -> Unit,
    onOpenEpisode: (SeriesEpisode) -> Unit,
) {
    when {
        seasons == null && seasonsError == null -> {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = VeyraColors.cyan, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("Afleveringen laden…", color = VeyraColors.secondary, fontSize = 15.sp)
            }
            return
        }
        seasonsError != null -> {
            SeriesStatusMessage(text = "Serie kon niet worden geladen. $seasonsError", onRetry = onRetrySeasons)
            return
        }
        seasons.isEmpty() -> {
            Text(
                text = "Geen seizoenen gevonden voor deze serie.",
                color = VeyraColors.secondary,
                fontSize = 15.sp,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            return
        }
    }
    val available = seasons.orEmpty()
    val season = available.firstOrNull { it.number == selectedSeason }
        ?: available.firstOrNull { it.number > 0 }
        ?: available.first()
    val loaded = seasonEpisodes[season.number]
    val watchedOfSeason = remember(item.key, season, loaded, personalVersion, progressStore) {
        loaded.orEmpty().count { episode ->
            progressEntry(progressStore, item.id, episode.season, episode.number)?.finished == true
        }
    }
    val totalOfSeason = remember(loaded, season) {
        if (loaded != null) loaded.count { !isUnreleased(it.airDate) } else season.episodeCount
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Seizoenkaarten: poster 126×189, naam, "gezien/totaal" en een voortgangsbalk.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            available.forEach { entry ->
                val episodes = seasonEpisodes[entry.number]
                val watched = if (episodes != null) {
                    episodes.count { episode -> progressEntry(progressStore, item.id, episode.season, episode.number)?.finished == true }
                } else {
                    0
                }
                val total = if (episodes != null) episodes.count { !isUnreleased(it.airDate) } else entry.episodeCount
                SeasonCard(
                    season = entry,
                    watched = if (episodes != null) watched else watchedFromHistory(progressStore, item.id, entry.number),
                    total = total,
                    selected = entry.number == season.number,
                    onClick = { onSelectSeason(entry.number) },
                )
            }
        }

        // Kop boven de afleveringen: welk seizoen en hoeveel er gezien is.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = seasonTitle(season),
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "$watchedOfSeason/$totalOfSeason bekeken",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 12.sp,
            )
        }

        when {
            loaded == null && seasonError?.first == season.number -> {
                SeriesStatusMessage(
                    text = "Afleveringen konden niet worden geladen. ${seasonError.second}",
                    onRetry = onRetryEpisodes,
                )
            }
            loaded == null -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = VeyraColors.cyan, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Afleveringen laden…", color = VeyraColors.secondary, fontSize = 15.sp)
                }
            }
            loaded.isEmpty() -> {
                Text(
                    text = "Geen afleveringen in dit seizoen.",
                    color = VeyraColors.secondary,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    loaded.forEach { episode ->
                        SeriesEpisodeRow(
                            episode = episode,
                            progress = progressEntry(progressStore, item.id, episode.season, episode.number),
                            isNext = continueTarget?.season == episode.season && continueTarget.episode == episode.number,
                            isResuming = continueTarget?.isResuming == true,
                            onClick = { onOpenEpisode(episode) },
                        )
                    }
                }
            }
        }
    }
}

/** Eén seizoen als kaart (Apple: `VeyraSeasonCardLabel` + `VeyraSeasonCardStyle`). */
@Composable
private fun SeasonCard(
    season: SeriesSeason,
    watched: Int,
    total: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(14.dp)
    val complete = total > 0 && watched >= total
    val posterWidth = 126.dp
    Column(
        modifier = Modifier
            .width(posterWidth + 16.dp)
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.28f), shape)
            .background(Color.White.copy(alpha = if (hovered) 0.14f else if (selected) 0.10f else 0.04f), shape)
            .border(
                width = when {
                    hovered -> 3.dp
                    selected -> 2.dp
                    else -> 1.2.dp
                },
                brush = if (hovered) VeyraFrame.active else if (selected) Brush.horizontalGradient(listOf(VeyraColors.cyan, VeyraColors.cyan)) else VeyraFrame.resting,
                shape = shape,
            )
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        val posterShape = RoundedCornerShape(10.dp)
        Box(
            modifier = Modifier
                .width(posterWidth)
                .height(posterWidth * 1.5f)
                .clip(posterShape)
                .background(Color.White.copy(alpha = 0.08f)),
        ) {
            RemoteImage(
                url = season.posterUrl,
                contentDescription = seasonTitle(season),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            // Zelfde kleurgloed onderin als op de kaarten op Home (Apple: `VeyraPosterTintGlow`).
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.25f)),
                        ),
                    ),
            )
        }
        Text(
            text = seasonTitle(season),
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "$watched/$total" + if (complete) " ✓" else "",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 12.sp,
        )
        Box(
            modifier = Modifier
                .width(posterWidth)
                .height(4.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f)),
        ) {
            if (total > 0 && watched > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(posterWidth * (watched.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        .clip(CircleShape)
                        .background(VeyraColors.cyan),
                )
            }
        }
    }
}

/** Eén aflevering als rij (Apple: `VeyraSeriesEpisodes.row` + `rowLabel`). */
@Composable
private fun SeriesEpisodeRow(
    episode: SeriesEpisode,
    progress: WatchProgressEntry?,
    isNext: Boolean,
    isResuming: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(16.dp)
    val unreleased = isUnreleased(episode.airDate)
    val watched = progress?.finished == true
    val fraction = if (progress != null && !watched) progress.fraction else 0f
    val title = episodeDisplayName(episode.name, episode.number)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (unreleased) 0.45f else 1f)
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.28f), shape)
            .background(Color.White.copy(alpha = if (hovered) 0.14f else 0.05f), shape)
            .border(
                width = if (hovered) 2.dp else 1.dp,
                brush = if (hovered) VeyraFrame.active else VeyraFrame.resting,
                shape = shape,
            )
            .hoverable(interaction, enabled = !unreleased)
            .clickable(interactionSource = interaction, indication = null, enabled = !unreleased, onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Thumbnail 142×80 met de voortgangsbalk onderin.
        val thumbShape = RoundedCornerShape(10.dp)
        Box(
            modifier = Modifier
                .width(142.dp)
                .height(80.dp)
                .clip(thumbShape)
                .background(Color.White.copy(alpha = 0.08f)),
        ) {
            if (episode.stillUrl != null) {
                RemoteImage(
                    url = episode.stillUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.size(28.dp).align(Alignment.Center),
                )
            }
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(fraction)
                        .height(4.dp)
                        .background(VeyraColors.cyan),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "E${episode.number}",
                    color = VeyraColors.cyan,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (title != null) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val details = episodeDetails(episode)
            if (details.isNotBlank()) {
                Text(
                    text = details,
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (episode.overview.isNotBlank()) {
                Text(
                    text = episode.overview,
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (isNext) {
            Text(
                text = if (isResuming) "Verder kijken" else "Volgende",
                color = Color.Black,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(VeyraColors.cyan)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        } else if (watched) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Bekeken",
                tint = VeyraColors.cyan,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** "Geen bron gevonden"-vlak van de seriepagina, met "Opnieuw proberen" (Apple: `VeyraStatusMessage`). */
@Composable
private fun SeriesStatusMessage(text: String, onRetry: () -> Unit) {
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
            textAlign = TextAlign.Center,
        )
        VeyraButton(text = "Opnieuw proberen", onClick = onRetry, prominent = false)
    }
}

private fun seasonTitle(season: SeriesSeason): String =
    if (season.number > 0) "Seizoen ${season.number}" else season.name

private fun progressEntry(progressStore: WatchProgressStore?, seriesId: Int, season: Int, episode: Int): WatchProgressEntry? {
    if (progressStore == null || seriesId <= 0) return null
    return progressStore.entry(PlaybackRequest.contentId(seriesId.toLong(), true, season, episode, null))
}

/** Hoeveel afleveringen van dit seizoen al afgekeken zijn volgens de eigen voortgang (ook zonder de lijst). */
private fun watchedFromHistory(progressStore: WatchProgressStore?, seriesId: Int, seasonNumber: Int): Int {
    if (progressStore == null || seriesId <= 0) return 0
    return progressStore.all().count { entry ->
        entry.tmdbId == seriesId.toLong() && entry.isEpisode && entry.season == seasonNumber && entry.finished
    }
}

/** De kijkstand van de hele serie als badge: "Bekeken" of "N te gaan" (Apple: `VeyraWatchedBadge`). */
private fun seriesWatchedBadgeText(seriesId: Int, seasons: List<SeriesSeason>, progressStore: WatchProgressStore?): String? {
    if (progressStore == null || seriesId <= 0 || seasons.isEmpty()) return null
    val total = seasons.filter { it.number > 0 }.sumOf { it.episodeCount }
    if (total <= 0) return null
    val finished = progressStore.all().count { it.tmdbId == seriesId.toLong() && it.isEpisode && it.finished }
    if (finished <= 0) return null
    val remaining = (total - finished).coerceAtLeast(0)
    return if (remaining == 0) "Bekeken" else "$remaining te gaan"
}

/**
 * De aflevering die de brede knop start (Apple: `VeyraContinueRule.target`): hervatten waar je
 * gebleven bent, anders de eerstvolgende nog niet bekeken aflevering, anders de eerste aflevering.
 */
private fun seriesContinueTarget(seriesId: Int, seasons: List<SeriesSeason>, progressStore: WatchProgressStore?): ContinueTarget? {
    val offered = seasons.filter { it.number > 0 && it.episodeCount > 0 }.sortedBy { it.number }
    val firstSeason = offered.firstOrNull() ?: return null
    if (seriesId <= 0 || progressStore == null) return ContinueTarget(firstSeason.number, 1, isResuming = false)
    val latest = progressStore.all()
        .filter { it.tmdbId == seriesId.toLong() && it.isEpisode && it.season != null && it.episode != null }
        .maxByOrNull { it.updatedAt }
        ?: return ContinueTarget(firstSeason.number, 1, isResuming = false)
    val season = offered.firstOrNull { it.number == latest.season } ?: firstSeason
    val number = (latest.episode ?: 1).coerceIn(1, season.episodeCount)
    val percent = when {
        latest.finished -> 0.0
        latest.durationSeconds > 0.0 -> latest.positionSeconds / latest.durationSeconds * 100.0
        latest.remotePercent != null -> latest.remotePercent!!
        else -> 0.0
    }
    val inProgress = !latest.finished &&
        percent > ResumeRule.MIN_RESUME_RATIO * 100.0 &&
        percent < ResumeRule.COMPLETED_RATIO * 100.0
    if (inProgress) return ContinueTarget(season.number, number, isResuming = true)
    if (latest.finished) {
        if (number < season.episodeCount) return ContinueTarget(season.number, number + 1, isResuming = true)
        val nextSeason = offered.firstOrNull { it.number > season.number }
        return if (nextSeason != null) {
            ContinueTarget(nextSeason.number, 1, isResuming = true)
        } else {
            ContinueTarget(season.number, number, isResuming = true)
        }
    }
    return ContinueTarget(season.number, number, isResuming = true)
}

/** De aflevering als bibliotheekitem, zodat de bronzoeker en de speler hetzelfde nummer gebruiken. */
private fun SeriesEpisode.toLibraryItem(item: CatalogItem): LibraryItem = LibraryItem(
    id = if (id > 0) "tmdb:episode:$id" else "tmdb:episode:${item.id}:$season:$number",
    serverId = "",
    type = "Episode",
    name = name.ifBlank { "Aflevering $number" },
    overview = overview,
    season = season,
    episode = number,
    seriesName = item.title,
    tmdbId = item.id.toLong().takeIf { it > 0 },
    imageUrl = stillUrl ?: item.posterUrl(),
    backdropUrl = item.backdropUrl(),
)

private val episodeDateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM yyyy", Locale("nl"))

private fun parseAirDate(raw: String?): LocalDate? {
    val text = raw?.trim()?.takeIf { it.length >= 10 } ?: return null
    return runCatching { LocalDate.parse(text.take(10)) }.getOrNull()
}

private fun isUnreleased(airDate: String?): Boolean {
    val date = parseAirDate(airDate) ?: return false
    return date.isAfter(LocalDate.now())
}

private fun formattedAirDate(airDate: String?): String? {
    val date = parseAirDate(airDate) ?: return null
    return runCatching { date.format(episodeDateFormatter) }.getOrDefault(airDate.orEmpty())
}

/** "43 min • ★ 8.0", of de uitzenddatum als de aflevering nog moet komen (Apple: `details(of:)`). */
private fun episodeDetails(episode: SeriesEpisode): String {
    if (isUnreleased(episode.airDate)) return formattedAirDate(episode.airDate).orEmpty()
    val parts = ArrayList<String>()
    episode.runtime?.let { if (it > 0) parts += "$it min" }
    episode.rating?.let { if (it > 0.0) parts += "★ " + MdbScores.rating(it) }
    if (parts.isEmpty()) formattedAirDate(episode.airDate)?.let { parts += it }
    return parts.joinToString(" • ")
}

private val episodeTitleWords = listOf("aflevering", "episode", "afl.", "afl")

private fun episodeAfterLeadingWord(name: String): String? {
    for (word in episodeTitleWords) {
        if (name.startsWith(word, ignoreCase = true)) return name.substring(word.length)
    }
    return null
}

/** Alleen een echte titel: "Aflevering 3" valt weg en "Aflevering 3: De brief" wordt "De brief" (Apple: `VeyraEpisodeTitle`). */
private fun episodeDisplayName(name: String?, number: Int): String? {
    val trimmed = name?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val afterWord = episodeAfterLeadingWord(trimmed) ?: return trimmed
    var rest = afterWord.trimStart()
    val digits = rest.takeWhile { it.isDigit() }
    if (digits.isEmpty() || digits.toIntOrNull() != number) return trimmed
    rest = rest.drop(digits.length).trimStart()
    if (rest.isEmpty()) return null
    val separator = rest.first()
    val title = if (separator in ":-–—|·") rest.drop(1).trim() else rest.trim()
    return title.ifEmpty { null }
}

/**
 * Je persoonlijke keuzes bij deze titel die Apple in het titelmenu onderbrengt: je cijfer 1–10 en
 * in welke collecties hij zit. De favoriet-, kijklijst- en deelknop staan als ronde knoppen in de
 * actierij erboven (zie [DetailActionBar]).
 */
@Composable
private fun PersonalActionsCard(
    item: CatalogItem,
    ratings: TitleRatingsStore,
    collections: CollectionsStore,
    personalVersion: Int,
    onPersonalChange: () -> Unit,
    trakt: TraktController? = null,
    kronix: KronixController? = null,
) {
    val scope = rememberCoroutineScope()
    val rating = remember(item.key, personalVersion) { ratings.rating(item) }
    val membership = remember(item.key, personalVersion) {
        collections.collectionsContaining(item).map { it.id }.toSet()
    }
    val all = remember(personalVersion) { collections.all() }
    var newCollection by remember(item.key) { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
    ) {
        Text(
            text = if (rating != null) "Jouw cijfer · $rating/10 (nog eens klikken haalt het weg)" else "Jouw cijfer (1–10)",
            color = VeyraColors.secondary,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(8.dp))
        RatingPickerRow(
            current = rating,
            onPick = { value ->
                ratings.setRating(item, value)
                kronix?.onRating(item, value)
                scope.launch { trakt?.mirrorRating(item, value) }
                onPersonalChange()
            },
        )
        Spacer(Modifier.height(14.dp))
        Text("In collecties", color = VeyraColors.secondary, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        if (all.isEmpty()) {
            Text(
                text = "Nog geen collecties. Maak er hieronder een aan of op de pagina Collecties.",
                color = VeyraColors.faint,
                fontSize = 12.sp,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                all.forEach { collection ->
                    val included = collection.id in membership
                    VeyraChip(
                        text = if (included) "✓ ${collection.name}" else collection.name,
                        selected = included,
                        onClick = {
                            collections.toggleItem(item, collection.id)
                            onPersonalChange()
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraTextField(
                value = newCollection,
                onValueChange = { newCollection = it.take(120) },
                placeholder = "Nieuwe collectie, bijv. Kerstfilms",
                modifier = Modifier.weight(1f),
            )
            VeyraButton(
                text = "Maak en voeg toe",
                enabled = newCollection.trim().isNotEmpty(),
                onClick = {
                    val created = collections.create(newCollection)
                    collections.addItem(item, created.id)
                    newCollection = ""
                    onPersonalChange()
                },
            )
        }
    }
}

/**
 * De officiële TMDB-filmreeks waar deze film bij hoort (Apple: "Filmreeks" op de titelpagina), met
 * alle films en de knop om hem als eigen collectie te bewaren. De officiële reeks blijft ongemoeid.
 */
@Composable
/**
 * De officiële filmreeks als posterrij zoals Apple's `VeyraFranchiseRow`: "Filmreeks" met de naam
 * erbij als ondertitel, en de delen als posters van 130 dp (tussenruimte 38, Apple: `VeyraSpacing.rail`).
 * In afwachting van een officiële-collectie-pagina blijft "Bewaar als eigen collectie" er als actie
 * onder staan; Apples "Alles"-link en de reeks-koppeling voor series volgen later.
 */
@Composable
private fun OfficialCollectionCard(
    collection: FilmCollection,
    collections: CollectionsStore,
    personalVersion: Int,
    onOpenItem: (CatalogItem) -> Unit,
    onPersonalChange: () -> Unit,
    privacy: PrivacyGate? = null,
) {
    val alreadySaved = remember(personalVersion, collection.id) {
        collections.all().any { it.copiedFromTmdbCollectionId == collection.id }
    }
    val visibleItems = remember(collection.items, privacy?.isLocked, privacy?.store?.state) {
        PrivacyFilter.visibleCatalog(collection.items, privacy)
    }
    Column {
        VeyraSectionTitle("Filmreeks", subtitle = collection.name)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(38.dp),
        ) {
            visibleItems.forEach { film ->
                PosterCard(
                    item = film,
                    onClick = { onOpenItem(film) },
                    modifier = Modifier.width(130.dp),
                    genre = HomeLogic.genreLabel(film.kind, film.genreIds),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        VeyraButton(
            text = if (alreadySaved) "Al in je collecties" else "Bewaar als eigen collectie",
            enabled = !alreadySaved && collection.items.isNotEmpty(),
            onClick = {
                collections.saveAsOwn(collection.name, collection.id, collection.items)
                onPersonalChange()
            },
        )
    }
}
