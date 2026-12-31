package com.veyra.windows.ui.screens

import com.veyra.windows.data.TmdbImages
import com.veyra.windows.data.TitleArtworkOptions
import com.veyra.windows.data.artwork.ArtworkOverrideStore
import com.veyra.windows.data.artwork.ArtworkType
import com.veyra.windows.data.ask.SurpriseTasteStore
import com.veyra.windows.data.personal.HiddenTitlesStore
import com.veyra.windows.data.personal.WatchMemoryStore
import com.veyra.windows.data.servers.ShelfSourceIndex
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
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
import androidx.compose.ui.draw.blur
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
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.CastPerson
import com.veyra.windows.data.DescriptionLanguage
import com.veyra.windows.data.DetailRefreshRule
import com.veyra.windows.data.FilmCollection
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.Review
import com.veyra.windows.data.SeriesEpisode
import com.veyra.windows.data.SeriesSeason
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.home.HomeLogic
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.personal.JournalStore
import com.veyra.windows.data.personal.NowQueueStore
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.TitleKey
import com.veyra.windows.data.settings.GeneralDisplaySettings
import com.veyra.windows.data.personal.TitleRatingsStore
import com.veyra.windows.data.mdblist.MdbListController
import com.veyra.windows.data.mdblist.MdbScores
import com.veyra.windows.data.kronix.KronixController
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.playback.ResumeRule
import com.veyra.windows.data.playback.WatchProgressEntry
import com.veyra.windows.data.playback.WatchProgressStore
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.personal.WatchedEdit
import com.veyra.windows.data.EpisodeGroup
import com.veyra.windows.data.EpisodeOrderingLayout
import com.veyra.windows.data.EpisodeOrderingStore
import com.veyra.windows.data.OrderedSeason
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.servers.LibraryItem
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.data.servers.SourceResolver
import com.veyra.windows.data.servers.toTitleQuery
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.MetadataRatingsRow
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.PulseBadge
import com.veyra.windows.ui.rememberBackdropUrl
import com.veyra.windows.ui.rememberPosterUrl
import com.veyra.windows.ui.PulseKind
import com.veyra.windows.ui.WatchedState
import com.veyra.windows.ui.watchedState
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.veyraHeroBackdropBlend
import com.veyra.windows.ui.PictureUnderHeader
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraSectionTitle
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    /** Zoekt de bronnen alvast op de achtergrond, zodat de bronkeuze ze meteen toont (Apple: `warmServerLookup`). */
    resolver: SourceResolver? = null,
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
    /** Opent de officiële TMDB-filmreeks van een titel ("Alles" in de Filmreeks-rij). */
    onOpenOfficialCollection: (Int, String) -> Unit = { _, _ -> },
    privacy: PrivacyGate? = null,
    trakt: TraktController? = null,
    kronix: KronixController? = null,
    mdbList: MdbListController? = null,
    journal: JournalStore? = null,
    /** "Mijn rij" (Apple: `VeyraNowQueue`) voor "Zet in mijn rij" in het titelmenu. */
    queue: NowQueueStore? = null,
    /** Smaak ("Interessant" / "Niet interessant") voor het titelmenu. */
    taste: SurpriseTasteStore? = null,
    /** Hetzelfde oordeel in de Home-aanbevelingen: `false` = "Niet interessant", `true` = "Interessant". */
    onTasteJudgement: ((CatalogItem, Boolean) -> Unit)? = null,
    /** Verborgen titels ("Verberg uit Verder kijken" / "Weer tonen"). */
    hiddenTitles: HiddenTitlesStore? = null,
    /** Kijkgeheugen ("Volg deze film"/"Volg deze serie"). */
    watchMemory: WatchMemoryStore? = null,
    /** Per titel gekozen beeld ("Ander beeld", Apple: `VeyraArtworkOverrideStore`). */
    artwork: ArtworkOverrideStore? = null,
    progressStore: WatchProgressStore? = null,
    /** Gecombineerde kijkstand (geschiedenis + Trakt + Kronix); leeg of null valt terug op de geschiedenis. */
    watchedStatusKeys: Set<String>? = null,
    /** Opent de persoonspagina van een castkaart (Apple: `CastRow` → `PersonDetailView`). */
    onOpenPerson: ((CastPerson) -> Unit)? = null,
    /** Per serie gekozen afleveringsvolgorde via TMDB episode groups (Apple: `EpisodeOrderingStore`). */
    episodeOrdering: EpisodeOrderingStore? = null,
) {
    val enabled = accounts.filter { it.enabled }
    // Voorwerk: na een seconde op de pagina begint het zoeken op de servers, en alleen zolang de pagina in beeld
    // blijft. Het antwoord ligt daarna klaar voor de bronkeuze (Apple: `VeyraSourcePrefetch.warmServerLookupWhileShown`).
    LaunchedEffect(item.key, resolver, accounts) {
        val lookup = resolver ?: return@LaunchedEffect
        if (enabled.isEmpty() || item.id <= 0) return@LaunchedEffect
        delay(1_000L)
        runCatching { lookup.lookup(accounts, item.toTitleQuery(), keepingAnswer = true) }
    }
    var filmCollection by remember(item.key) { mutableStateOf<FilmCollection?>(null) }
    var showSimilar by remember(item.key) { mutableStateOf(false) }
    var showArtwork by remember(item.key) { mutableStateOf(false) }
    var artworkOptions by remember(item.key) { mutableStateOf<TitleArtworkOptions?>(null) }
    LaunchedEffect(showArtwork, item.key) {
        if (showArtwork && artworkOptions == null) {
            artworkOptions = withContext(Dispatchers.IO) {
                runCatching { client.titleArtwork(item.kind, item.id) }.getOrNull()
            }
        }
    }
    // De volledige TMDB-gegevens van een film (Apple: `movieDetails` met `runtime`, `overview` en `genres`):
    // de lijst-items van TMDB dragen die niet mee, de detailvraag wel.
    var movieDetails by remember(item.key) { mutableStateOf<CatalogItem?>(null) }
    var movieDetailsChecked by remember(item.key) { mutableStateOf(false) }
    var mdbScores by remember(item.key) { mutableStateOf<MdbScores?>(null) }
    var logoUrl by remember(item.key) { mutableStateOf<String?>(null) }
    var similarTitles by remember(item.key) { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var cast by remember(item.key) { mutableStateOf<List<CastPerson>>(emptyList()) }
    var reviews by remember(item.key) { mutableStateOf<List<Review>>(emptyList()) }
    val watchedState = remember(item.key, personalVersion, history, watchedStatusKeys) {
        watchedStatusKeys?.let { item.watchedState(it) }
            ?: TitleKey.contentId(TitleKey.of(item))
                ?.let { if (history.isWatched(it)) WatchedState.Watched else WatchedState.None }
            ?: WatchedState.None
    }
    val watched = watchedState == WatchedState.Watched
    val fallbackWatchedKeys = remember(personalVersion, history) { history.watchedKeys() }
    val watchedKeys = watchedStatusKeys ?: fallbackWatchedKeys
    // Eigen gekozen logo ("Artwork aanpassen") gaat vóór het TMDB-logo en hoeft geen netwerk; de
    // lezing hangt aan de snapshot-state van de override-store zodat de kop meteen bijtekent.
    val overrideLogo = if (item.id > 0) ArtworkOverrides.clearLogoUrl(item.kind, item.id) else null

    // Clearlogo boven de titel, zoals Apple's titelpagina (`VeyraTitleLogo`); valt terug op tekst.
    LaunchedEffect(item.key, client) {
        if (item.id <= 0 || !client.hasToken) {
            logoUrl = null
            return@LaunchedEffect
        }
        logoUrl = runCatching { client.logoUrl(item.kind, item.id, item.title) }.getOrNull()
    }
    LaunchedEffect(item.key, client) {
        if (item.kind != MediaKind.Movie || item.id <= 0 || !client.hasToken) {
            movieDetailsChecked = true
            return@LaunchedEffect
        }
        val loaded = runCatching {
            withContext(Dispatchers.IO) { client.details(MediaKind.Movie, item.id) }
        }.getOrNull()
        // Een leeg antwoord bij dezelfde titel veegt de al geladen gegevens niet weg (Apple, W1089).
        movieDetails = DetailRefreshRule.keep(movieDetails, loaded)
        movieDetailsChecked = true
    }
    // Filmreeks van de titel (Apple: `VeyraFranchiseRow`). Bij een film de eigen reeks uit het
    // filmdetail; bij een serie via het deel vóór de dubbele punt van de titel, precies één
    // "<naam> Collection" in het Engels (Apple: `VeyraFranchiseService`).
    var seriesFranchise by remember(item.key) { mutableStateOf<FilmCollection?>(null) }
    LaunchedEffect(item.key, client) {
        if (item.id <= 0 || !client.hasToken) return@LaunchedEffect
        when (item.kind) {
            MediaKind.Movie -> {
                val loaded = runCatching {
                    withContext(Dispatchers.IO) { client.filmCollectionForMovie(item.id) }
                }.getOrNull()
                filmCollection = DetailRefreshRule.keep(filmCollection, loaded)
            }
            MediaKind.Series -> {
                val loaded = runCatching {
                    withContext(Dispatchers.IO) { client.franchiseForSeries(item.title) }
                }.getOrNull()
                seriesFranchise = DetailRefreshRule.keep(seriesFranchise, loaded)
            }
        }
    }

    // "Soortgelijke titels" onderaan de titelpagina, zoals Apple's `SimilarTitlesRow`.
    LaunchedEffect(item.key, client, privacy?.isLocked, privacy?.store?.state) {
        if (item.id <= 0 || !client.hasToken) {
            similarTitles = emptyList()
            return@LaunchedEffect
        }
        val loaded = runCatching { client.similar(item.kind, item.id) }.getOrDefault(emptyList())
        similarTitles = DetailRefreshRule.keepList(similarTitles, loaded)
    }

    // Cast en recensies van TMDB (Apple: `CastRow` en `ReviewsSection` onder de titelgegevens).
    LaunchedEffect(item.key, client) {
        if (item.id <= 0 || !client.hasToken) {
            cast = emptyList()
            reviews = emptyList()
            return@LaunchedEffect
        }
        cast = DetailRefreshRule.keepList(
            cast,
            runCatching { client.credits(item.kind, item.id) }.getOrDefault(emptyList()),
        )
        reviews = DetailRefreshRule.keepList(
            reviews,
            runCatching { client.reviews(item.kind, item.id) }.getOrDefault(emptyList()),
        )
    }

    // Cijfers van MDBList (Apple: `MDBListScores` in de titelkop), alleen met een eigen sleutel.
    LaunchedEffect(item.key, mdbList?.hasKey) {
        val controller = mdbList
        if (controller == null || !controller.hasKey || item.id <= 0) {
            mdbScores = null
            return@LaunchedEffect
        }
        val loaded = runCatching { controller.scores(item.id.toLong(), item.kind == MediaKind.Movie) }.getOrNull()
        mdbScores = DetailRefreshRule.keepScores(mdbScores, loaded)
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
    // Afleveringsvolgorde per serie via TMDB episode groups (Apple: `EpisodeOrderingLayout`).
    var orderingGroups by remember(item.key) { mutableStateOf<List<EpisodeGroup>>(emptyList()) }
    var orderingGroupId by remember(item.key) { mutableStateOf(episodeOrdering?.selected(item.id)) }
    var orderingLayout by remember(item.key) { mutableStateOf<List<OrderedSeason>?>(null) }

    LaunchedEffect(item.key, client) {
        if (item.kind != MediaKind.Series || item.id <= 0 || !client.hasToken) return@LaunchedEffect
        orderingGroups = runCatching {
            withContext(Dispatchers.IO) { client.episodeGroups(item.id) }
        }.getOrDefault(emptyList())
    }

    LaunchedEffect(item.key, client, orderingGroupId) {
        val groupId = orderingGroupId
        if (item.kind != MediaKind.Series || item.id <= 0 || !client.hasToken || groupId == null) {
            orderingLayout = null
            return@LaunchedEffect
        }
        val details = runCatching {
            withContext(Dispatchers.IO) { client.episodeGroup(groupId) }
        }.getOrNull()
        orderingLayout = details?.let { loaded ->
            EpisodeOrderingLayout.build(loaded, stillUrl = { path -> TmdbImages.url(path, 780) })
        }
    }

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
            client = client,
            privacy = privacy,
            trakt = trakt,
            kronix = kronix,
            journal = journal,
            queue = queue,
            taste = taste,
            onTasteJudgement = onTasteJudgement,
            hiddenTitles = hiddenTitles,
            watchMemory = watchMemory,
            artwork = artwork,
            history = history,
            watchedStatusKeys = watchedStatusKeys,
            onOpenPerson = onOpenPerson,
            randomEpisode = { seasons -> pickRandomEpisode(client, item.id, seasons) },
            logoUrl = overrideLogo ?: logoUrl,
            mdbScores = mdbScores,
            cast = cast,
            reviews = reviews,
            similarTitles = similarTitles,
            franchise = seriesFranchise,
            onOpenOfficialCollection = onOpenOfficialCollection,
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
            orderingGroups = orderingGroups,
            selectedOrderingId = orderingGroupId,
            orderingLayout = orderingLayout,
            onSelectOrdering = { groupId ->
                orderingGroupId = groupId
                episodeOrdering?.select(item.id, groupId)
            },
        )
        return
    }

    // Het beeld loopt door onder de kop; daar staat ook de terugknop (Apple: `veyraMacFloatingBack`).
    PictureUnderHeader()
    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        // Apple's titelpagina: het achtergrondbeeld staat bovenaan en loopt 120 punten door onder
        // zijn vak, waar het in de pagina vervaagt (Apple: `backdrop` + `veyraHeroBackdropBlend`).
        // Titel, cijfers en tekst staan in een eigen kolom dááronder, op die uitvloeiende staart.
        // De filmhero is wat ruimer dan de 380 dp van Apple en de clearlogo staat in het beeld
        // zelf (onderaan links), zodat het artwork het eerste is wat je ziet en de tekst eronder
        // meteen met de cijfers begint.
        val heroHeight = 480.dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight),
        ) {
            RemoteImage(
                url = rememberBackdropUrl(item),
                contentDescription = item.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .requiredHeight(heroHeight + 120.dp)
                    .align(Alignment.TopCenter)
                    .veyraHeroBackdropBlend(),
                contentScale = ContentScale.Crop,
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val logo = if (ArtworkOverrides.showsClearLogo) overrideLogo ?: logoUrl else null
                if (logo != null) {
                    RemoteImage(
                        url = logo,
                        contentDescription = item.title,
                        modifier = Modifier
                            .width(if (item.kind == MediaKind.Movie) 360.dp else 400.dp)
                            .height(96.dp),
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.BottomStart,
                    )
                    if (ArtworkOverrides.showsTextUnderLogo) {
                        Text(
                            text = item.title,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Cijfers van IMDb, TMDB, Tomatometer, Metacritic, Trakt, Popcornmeter, Letterboxd en
            // MAL als icoon+cijfer-rij (Apple: `MetadataRatingsView`), direct onder de clearlogo.
            MetadataRatingsRow(scores = mdbScores, fallbackTmdbRating = item.rating)

            // Het jaar in cyaan, de bekeken-badge en de speelduur (Apple: `veyraYearStyle` +
            // `VeyraWatchedBadge` + `VeyraPulseBadge` met de duur).
            val runtimeMinutes = movieDetails?.runtimeMinutes ?: item.runtimeMinutes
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
                if (runtimeMinutes != null) {
                    RuntimePulseBadge(minutes = runtimeMinutes)
                }
            }

            // De genres in cyaan, zoals Apple's `VeyraGenreLine`: hooguit drie, gescheiden door " · ".
            // De lijstvraag van TMDB geeft alleen genre-nummers bij catalogustitels; de detailvraag vult
            // ze aan voor titels uit een mediaserver of eigen lijst.
            val genreIds = item.genreIds.ifEmpty { movieDetails?.genreIds.orEmpty() }
            val genreLine = HomeLogic.genreNames(item.kind, genreIds).take(3).joinToString(" · ")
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

            // De Nederlandse omschrijving gaat voor de Engelse die een mediaserver of Trakt meebracht;
            // zolang de detailvraag nog loopt toont Apple een voortgangsindicator zonder beschrijving.
            val overview = DescriptionLanguage.choose(item.overview, movieDetails?.overview)
            if (overview != null) {
                Text(
                    text = overview,
                    style = MaterialTheme.typography.body1,
                    color = VeyraColors.secondary,
                )
            } else if (!movieDetailsChecked) {
                CircularProgressIndicator(color = VeyraColors.cyan, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text(
                    text = "Geen Nederlandse beschrijving beschikbaar.",
                    style = MaterialTheme.typography.body1,
                    color = VeyraColors.secondary,
                )
            }

            // De brede afspeelknop met daaronder de ronde actieknoppen (Apple's titelpagina):
            // "Hervatten" zodra er een hervatpunt is (Apple: `VeyraWatchStatus.progress(for:) != nil`),
            // anders "Play"; zonder mediaserver "Mediaservers beheren".
            val resumable = remember(item.key, personalVersion, progressStore) {
                TitleKey.contentId(TitleKey.of(item))
                    ?.let { progressStore?.entry(it) }
                    ?.let { ResumeRule.startPosition(it) > 0.0 } == true
            }
            VeyraButton(
                text = if (enabled.isEmpty()) "Mediaservers beheren" else if (resumable) "Hervatten" else "Play",
                onClick = { if (enabled.isEmpty()) onOpenSettings() else onSelectSources(item) },
                modifier = Modifier.fillMaxWidth(),
                icon = if (enabled.isEmpty()) null else Icons.Filled.PlayArrow,
            )
            DetailActionRow(
                item = item,
                favorites = favorites,
                watchlist = watchlist,
                ratings = ratings,
                collections = collections,
                history = history,
                personalVersion = personalVersion,
                onPersonalChange = onPersonalChange,
                progressStore = progressStore,
                trakt = trakt,
                kronix = kronix,
                journal = journal,
                queue = queue,
                taste = taste,
                onTasteJudgement = onTasteJudgement,
                hiddenTitles = hiddenTitles,
                watchMemory = watchMemory,
                onOpenSimilar = if (similarTitles.isNotEmpty()) ({ showSimilar = true }) else null,
                onOpenOfficialCollection = filmCollection
                    ?.takeIf { it.items.size > 1 }
                    ?.let { collection -> { onOpenOfficialCollection(collection.id, collection.name) } },
                onOpenArtwork = if (artwork != null && item.id > 0 && (item.kind == MediaKind.Movie || item.kind == MediaKind.Series)) {
                    { showArtwork = true }
                } else {
                    null
                },
                privacy = privacy,
            )
            if (showSimilar) {
                SimilarTitlesDialog(
                    item = item,
                    similarTitles = similarTitles,
                    watchedKeys = watchedKeys,
                    onDismiss = { showSimilar = false },
                    onOpenItem = onOpenItem,
                )
            }
            if (showArtwork) {
                ArtworkPickerDialog(
                    item = item,
                    options = artworkOptions,
                    artwork = artwork,
                    onPersonalChange = onPersonalChange,
                    onDismiss = { showArtwork = false },
                )
            }
            TraktErrorBanner(trakt = trakt, history = history)
        Spacer(Modifier.height(22.dp))
        // Apple's `VeyraFranchiseRow`: de andere delen van de reeks (deze film zelf hoort er niet
        // bij), alleen als er meer dan één deel is en er na het weglaten nog iets overblijft.
        filmCollection?.let { collection ->
            val others = if (item.id > 0) collection.items.filter { it.id != item.id } else collection.items
            if (collection.items.size > 1 && others.isNotEmpty()) {
                FranchiseRow(
                    collection = collection.copy(items = others),
                    onOpenItem = onOpenItem,
                    onOpenAll = { onOpenOfficialCollection(collection.id, collection.name) },
                    privacy = privacy,
                    watchedKeys = watchedKeys,
                )
                Spacer(Modifier.height(22.dp))
            }
        }
        CastRowSection(cast = cast, onOpenPerson = onOpenPerson)
        if (cast.isNotEmpty()) {
            Spacer(Modifier.height(22.dp))
        }
        ReviewsSection(reviews = reviews)
        if (reviews.isNotEmpty()) {
            Spacer(Modifier.height(22.dp))
        }
        // Apple's volgorde onderaan: Vergelijkbaar, dan de Trakt-lijsten.
        SimilarTitlesRow(
            titles = PrivacyFilter.visibleCatalog(similarTitles, privacy).filter { it.key != item.key },
            onOpenItem = onOpenItem,
            topSpacing = 28.dp,
            watchedKeys = watchedKeys,
        )
        TraktListsSection(item = item, trakt = trakt, onOpenItem = onOpenItem)
        Spacer(Modifier.height(40.dp))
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
private fun CastRowSection(cast: List<CastPerson>, onOpenPerson: ((CastPerson) -> Unit)? = null) {
    if (cast.isEmpty()) return
    VeyraSectionTitle("Cast")
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        cast.forEach { person ->
            Column(
                modifier = Modifier
                    .width(108.dp)
                    .then(if (onOpenPerson != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable { onOpenPerson(person) } else Modifier),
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
internal fun CastPortrait(person: CastPerson) {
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
    if (!GeneralDisplaySettings.showReviews || reviews.isEmpty()) return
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
    client: TmdbClient,
    privacy: PrivacyGate?,
    trakt: TraktController?,
    kronix: KronixController?,
    journal: JournalStore?,
    queue: NowQueueStore?,
    taste: SurpriseTasteStore?,
    onTasteJudgement: ((CatalogItem, Boolean) -> Unit)?,
    hiddenTitles: HiddenTitlesStore?,
    watchMemory: WatchMemoryStore?,
    artwork: ArtworkOverrideStore?,
    history: WatchHistoryStore,
    watchedStatusKeys: Set<String>?,
    onOpenPerson: ((CastPerson) -> Unit)?,
    randomEpisode: suspend (List<SeriesSeason>) -> SeriesEpisode?,
    logoUrl: String?,
    mdbScores: MdbScores?,
    cast: List<CastPerson>,
    reviews: List<Review>,
    similarTitles: List<CatalogItem>,
    franchise: FilmCollection?,
    onOpenOfficialCollection: (Int, String) -> Unit,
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
    orderingGroups: List<EpisodeGroup> = emptyList(),
    selectedOrderingId: String? = null,
    orderingLayout: List<OrderedSeason>? = null,
    onSelectOrdering: (String?) -> Unit = {},
) {
    val fallbackWatchedKeys = remember(personalVersion, history) { history.watchedKeys() }
    val watchedKeys = watchedStatusKeys ?: fallbackWatchedKeys
    // Een serie uit Trakt of een mediaserver brengt vaak Engelse tekst mee; de Nederlandse
    // omschrijving van TMDB gaat dan voor (Apple: `VeyraDescriptionFallback.choose`, W1479).
    var seriesOverview by remember(item.key) { mutableStateOf<String?>(null) }
    LaunchedEffect(item.key, client) {
        if (item.id <= 0 || !client.hasToken) return@LaunchedEffect
        if (item.overview.isNotBlank() && DescriptionLanguage.isNative(item.overview)) return@LaunchedEffect
        val loaded = runCatching {
            withContext(Dispatchers.IO) { client.details(MediaKind.Series, item.id) }
        }.getOrNull()
        seriesOverview = DescriptionLanguage.cleaned(loaded?.overview) ?: seriesOverview
    }
    var showSimilar by remember(item.key) { mutableStateOf(false) }
    var showArtwork by remember(item.key) { mutableStateOf(false) }
    var artworkOptions by remember(item.key) { mutableStateOf<TitleArtworkOptions?>(null) }
    LaunchedEffect(showArtwork, item.key) {
        if (showArtwork && artworkOptions == null) {
            artworkOptions = withContext(Dispatchers.IO) {
                runCatching { client.titleArtwork(item.kind, item.id) }.getOrNull()
            }
        }
    }
    PictureUnderHeader()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 900.dp
        if (wide) {
            SeriesWideBackdrop(url = rememberBackdropUrl(item), width = maxWidth * 0.68f)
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
                    .padding(horizontal = 16.dp),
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
                            watchedStatusKeys = watchedStatusKeys,
                        )
                        continueTarget?.let { target ->
                            VeyraButton(
                                text = if (target.isResuming) "Verder kijken" else "Play",
                                onClick = { onOpenContinue(target) },
                                modifier = Modifier.width(360.dp),
                                icon = Icons.Filled.PlayArrow,
                            )
                        }
                        DetailActionRow(
                            item = item,
                            favorites = favorites,
                            watchlist = watchlist,
                            ratings = ratings,
                            collections = collections,
                            history = history,
                            personalVersion = personalVersion,
                            onPersonalChange = onPersonalChange,
                            progressStore = progressStore,
                            trakt = trakt,
                            kronix = kronix,
                            journal = journal,
                            queue = queue,
                            taste = taste,
                            onTasteJudgement = onTasteJudgement,
                            hiddenTitles = hiddenTitles,
                            watchMemory = watchMemory,
                            onOpenSimilar = if (similarTitles.isNotEmpty()) ({ showSimilar = true }) else null,
                            onOpenOfficialCollection = franchise
                                ?.takeIf { it.items.size > 1 }
                                ?.let { collection -> { onOpenOfficialCollection(collection.id, collection.name) } },
                            onOpenArtwork = if (artwork != null && item.id > 0 && (item.kind == MediaKind.Movie || item.kind == MediaKind.Series)) {
                                { showArtwork = true }
                            } else {
                                null
                            },
                            privacy = privacy,
                            seasons = seasons.orEmpty(),
                            randomEpisode = randomEpisode,
                            onOpenEpisode = onOpenEpisode,
                        )
                        // Apple: de foutbalk staat direct onder de knoppenrij, boven de afleveringen.
                        TraktErrorBanner(trakt = trakt, history = history)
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
                            history = history,
                            trakt = trakt,
                            kronix = kronix,
                            onPersonalChange = onPersonalChange,
                            onSelectSeason = onSelectSeason,
                            onRetrySeasons = onRetrySeasons,
                            onRetryEpisodes = onRetryEpisodes,
                            onOpenEpisode = onOpenEpisode,
                            orderingGroups = orderingGroups,
                            selectedOrderingId = selectedOrderingId,
                            orderingLayout = orderingLayout,
                            onSelectOrdering = onSelectOrdering,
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
                            text = DescriptionLanguage.choose(item.overview, seriesOverview)
                                ?: "Geen Nederlandse beschrijving beschikbaar.",
                            style = MaterialTheme.typography.body1,
                            color = VeyraColors.secondary,
                        )
                    }
                }
                if (tab == SeriesTab.Details) {
                    // Apple: op de detailpagina van een serie staat de filmreeks (als de titel
                    // er een heeft) bovenaan, vóór de cast.
                    franchise?.let { collection ->
                        FranchiseRow(
                            collection = collection,
                            onOpenItem = onOpenItem,
                            onOpenAll = { onOpenOfficialCollection(collection.id, collection.name) },
                            privacy = privacy,
                            watchedKeys = watchedKeys,
                        )
                    }
                    CastRowSection(cast = cast, onOpenPerson = onOpenPerson)
                    if (cast.isNotEmpty()) Spacer(Modifier.height(4.dp))
                    ReviewsSection(reviews = reviews)
                    if (reviews.isNotEmpty()) Spacer(Modifier.height(4.dp))
                    // Apple's volgorde: Vergelijkbaar vóór de Trakt-lijsten.
                    SimilarTitlesRow(
                        titles = PrivacyFilter.visibleCatalog(similarTitles, privacy).filter { it.key != item.key },
                        onOpenItem = onOpenItem,
                        topSpacing = 4.dp,
                        watchedKeys = watchedKeys,
                    )
                    TraktListsSection(item = item, trakt = trakt, onOpenItem = onOpenItem)
                }
            }
        }
    }
    if (showSimilar) {
        SimilarTitlesDialog(
            item = item,
            similarTitles = similarTitles,
            watchedKeys = watchedKeys,
            onDismiss = { showSimilar = false },
            onOpenItem = onOpenItem,
        )
    }
    if (showArtwork) {
        ArtworkPickerDialog(
            item = item,
            options = artworkOptions,
            artwork = artwork,
            onPersonalChange = onPersonalChange,
            onDismiss = { showArtwork = false },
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
            .height(420.dp),
    ) {
        RemoteImage(
            url = rememberBackdropUrl(item),
            contentDescription = item.title,
            modifier = Modifier
                .fillMaxWidth()
                .requiredHeight(540.dp)
                .align(Alignment.TopCenter)
                .veyraHeroBackdropBlend(),
            contentScale = ContentScale.Crop,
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
    watchedStatusKeys: Set<String>? = null,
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
                url = rememberPosterUrl(item),
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val logo = if (ArtworkOverrides.showsClearLogo) logoUrl else null
            if (logo != null) {
                RemoteImage(
                    url = logo,
                    contentDescription = item.title,
                    modifier = Modifier.width(360.dp).height(80.dp),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart,
                )
                if (ArtworkOverrides.showsTextUnderLogo) {
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
                val statusLabel = remember(item.key, watchedStatusKeys) {
                    watchedStatusKeys?.let { keys ->
                        when (val status = item.watchedState(keys)) {
                            WatchedState.Watched -> "Bekeken"
                            is WatchedState.Partial -> status.remaining?.let { left ->
                                if (left == 1) "1 te gaan" else "$left te gaan"
                            } ?: "Gestart"
                            WatchedState.None -> null
                        }
                    }
                }
                val badge = statusLabel ?: remember(item.key, seasons, personalVersion, progressStore) {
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
    history: WatchHistoryStore,
    trakt: com.veyra.windows.data.trakt.TraktController?,
    kronix: com.veyra.windows.data.kronix.KronixController?,
    onPersonalChange: () -> Unit,
    onSelectSeason: (Int) -> Unit,
    onRetrySeasons: () -> Unit,
    onRetryEpisodes: () -> Unit,
    onOpenEpisode: (SeriesEpisode) -> Unit,
    orderingGroups: List<EpisodeGroup> = emptyList(),
    selectedOrderingId: String? = null,
    orderingLayout: List<OrderedSeason>? = null,
    onSelectOrdering: (String?) -> Unit = {},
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
        seasons.isNullOrEmpty() -> {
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
    val chosenLayout = orderingLayout
    if (chosenLayout != null && chosenLayout.isNotEmpty()) {
        OrderedEpisodesSection(
            item = item,
            layout = chosenLayout,
            standardSeasons = available,
            orderingGroups = orderingGroups,
            selectedOrderingId = selectedOrderingId,
            continueTarget = continueTarget,
            progressStore = progressStore,
            onSelectOrdering = onSelectOrdering,
            onOpenEpisode = onOpenEpisode,
        )
        return
    }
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
        OrderingSelector(groups = orderingGroups, selectedId = selectedOrderingId, onSelect = onSelectOrdering)
        // Seizoenkaarten: poster 126×189, naam, "gezien/totaal" en een voortgangsbalk. Minder
        // seizoenen dan de paginabreedte: de rij staat gecentreerd (Apple: W1593); meer dan er
        // passen schuift zoals voorheen en de kaarten houden hun maat.
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier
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
            // Het hele seizoen in één keer markeren (Apple: `seasonHeader` in `VeyraSeriesEpisodes`).
            // Specials (seizoen 0) en een seizoen zonder afleveringen doen niet mee.
            if (season.number > 0 && totalOfSeason > 0) {
                val done = watchedOfSeason >= totalOfSeason
                val scope = rememberCoroutineScope()
                var marking by remember(item.key, season.number) { mutableStateOf(false) }
                val episodeNumbers = remember(loaded, season) {
                    if (loaded != null) loaded.filter { !isUnreleased(it.airDate) }.map { it.number }.sorted()
                    else (1..season.episodeCount).toList()
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !marking) {
                            marking = true
                            scope.launch {
                                val ok = WatchedEdit.setSeasonWatched(
                                    item = item,
                                    season = season.number,
                                    episodes = episodeNumbers,
                                    mark = !done,
                                    history = history,
                                    progressStore = progressStore,
                                    trakt = trakt,
                                    kronix = kronix,
                                )
                                marking = false
                                if (ok) onPersonalChange()
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (done) Icons.Filled.Undo else Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = VeyraColors.cyan,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (done) "Markeer seizoen ${season.number} als niet bekeken"
                        else "Markeer seizoen ${season.number} als bekeken",
                        color = VeyraColors.cyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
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

/** Keuzemenu "Afleveringsvolgorde" boven de seizoenkaarten (Apple: `VeyraSeriesEpisodes` menu). */
@Composable
private fun OrderingSelector(
    groups: List<EpisodeGroup>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
) {
    if (groups.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val selected = groups.firstOrNull { it.id == selectedId }
    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { open = true }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Afleveringsvolgorde: ${selected?.orderingTitle ?: "Standaard"}",
                color = VeyraColors.cyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = null,
                tint = VeyraColors.cyan,
                modifier = Modifier.size(18.dp),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(onClick = {
                open = false
                onSelect(null)
            }) {
                Text("Standaard")
            }
            groups.forEach { group ->
                DropdownMenuItem(onClick = {
                    open = false
                    onSelect(group.id)
                }) {
                    Text(group.orderingTitle)
                }
            }
        }
    }
}

/**
 * De seizoenen en afleveringen in een gekozen afleveringsvolgorde (Apple: `isAlternateOrdering`
 * in `VeyraSeriesEpisodes`). De canonieke seizoen- en afleveringsnummers blijven de identiteit:
 * voortgang, vinkjes en de speler gebruiken die, terwijl de lijst de groepsnummers toont. Een
 * seizoen als geheel markeren kan hier niet, omdat een groep niet met één canoniek seizoen samenvalt.
 */
@Composable
private fun OrderedEpisodesSection(
    item: CatalogItem,
    layout: List<OrderedSeason>,
    standardSeasons: List<SeriesSeason>,
    orderingGroups: List<EpisodeGroup>,
    selectedOrderingId: String?,
    continueTarget: ContinueTarget?,
    progressStore: WatchProgressStore?,
    onSelectOrdering: (String?) -> Unit,
    onOpenEpisode: (SeriesEpisode) -> Unit,
) {
    val posterBySeason = remember(standardSeasons) { standardSeasons.associate { it.number to it.posterUrl } }
    val fallbackPoster = remember(standardSeasons) { standardSeasons.firstOrNull { it.posterUrl != null }?.posterUrl }
    val seasons = remember(layout, posterBySeason, fallbackPoster) {
        layout.map { ordered ->
            SeriesSeason(
                number = ordered.number,
                name = ordered.name,
                episodeCount = ordered.episodes.size,
                posterUrl = posterBySeason[ordered.posterSeasonNumber] ?: fallbackPoster,
                airDate = ordered.airDate,
            )
        }
    }
    var selectedOrder by remember(item.key, layout) {
        mutableStateOf(
            continueTarget?.let { target ->
                layout.firstOrNull { ordered ->
                    ordered.episodes.any { it.season == target.season && it.number == target.episode }
                }?.number
            } ?: layout.firstOrNull { it.number > 0 }?.number ?: layout.firstOrNull()?.number,
        )
    }
    val selected = seasons.firstOrNull { it.number == selectedOrder } ?: seasons.first()
    val orderedSeason = layout.first { it.number == selected.number }
    val aired = orderedSeason.episodes.filter { !isUnreleased(it.airDate) }
    val watched = aired.count { episode ->
        progressEntry(progressStore, item.id, episode.season, episode.number)?.finished == true
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OrderingSelector(groups = orderingGroups, selectedId = selectedOrderingId, onSelect = onSelectOrdering)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                seasons.forEach { entry ->
                    val episodes = layout.first { it.number == entry.number }.episodes
                    val airedHere = episodes.filter { !isUnreleased(it.airDate) }
                    val watchedHere = airedHere.count { episode ->
                        progressEntry(progressStore, item.id, episode.season, episode.number)?.finished == true
                    }
                    SeasonCard(
                        season = entry,
                        watched = watchedHere,
                        total = airedHere.size,
                        selected = entry.number == selected.number,
                        onClick = { selectedOrder = entry.number },
                        title = entry.name,
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = orderedSeason.name,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "$watched/${aired.size} bekeken",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 12.sp,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            orderedSeason.episodes.forEach { episode ->
                SeriesEpisodeRow(
                    episode = episode,
                    progress = progressEntry(progressStore, item.id, episode.season, episode.number),
                    isNext = continueTarget?.season == episode.season && continueTarget?.episode == episode.number,
                    isResuming = continueTarget?.isResuming == true,
                    onClick = { onOpenEpisode(episode) },
                )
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
    title: String = seasonTitle(season),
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
                contentDescription = title,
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
            text = title,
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
    val shownNumber = episode.shownEpisode ?: episode.number
    val title = episodeDisplayName(episode.name, shownNumber)
    // "Afleveringsspoilers verbergen" (Apple: `VeyraEpisodeSpoilerModifier`): beeld vervaagt met
    // 24 en de beschrijving met 7 zolang je de aflevering nog niet gezien hebt; de titel blijft.
    val hideSpoiler = GeneralDisplaySettings.hideEpisodeSpoilers && !watched && !unreleased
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
                    modifier = Modifier.fillMaxSize().then(if (hideSpoiler) Modifier.blur(24.dp) else Modifier),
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
                    text = "E$shownNumber",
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
                    modifier = if (hideSpoiler) Modifier.blur(7.dp) else Modifier,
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

/** Speelduur in Apple's vorm (`VeyraDuration`): "45 min", "2u", "2u 15min". */
private fun durationText(totalMinutes: Int): String {
    val minutes = totalMinutes.coerceAtLeast(0)
    if (minutes < 60) return "$minutes min"
    val rest = minutes % 60
    return if (rest == 0) "${minutes / 60}u" else "${minutes / 60}u ${rest}min"
}

/**
 * De speelduurbadge naast jaar en bekeken (Apple: `VeyraPulseBadge` compact met het film-symbool):
 * icoon + tekst in een cyaan glazen pil.
 */
@Composable
private fun RuntimePulseBadge(minutes: Int) {
    PulseBadge(
        kind = PulseKind.Movie,
        text = durationText(minutes),
        fontSize = 13,
    )
}

/** De "Vergelijkbaar"-rij (Apple: `SimilarTitlesRow`): posters 130 dp, 38 tussenruimte, hooguit 18. */
@Composable
private fun SimilarTitlesRow(
    titles: List<CatalogItem>,
    onOpenItem: (CatalogItem) -> Unit,
    topSpacing: androidx.compose.ui.unit.Dp,
    watchedKeys: Set<String> = emptySet(),
) {
    if (titles.isEmpty()) return
    Spacer(Modifier.height(topSpacing))
    VeyraSectionTitle("Vergelijkbaar")
    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(38.dp),
    ) {
        titles.take(18).forEach { similar ->
            PosterCard(
                item = similar,
                onClick = { onOpenItem(similar) },
                streamAvailable = ShelfSourceIndex.hasSource(similar),
                modifier = Modifier.width(130.dp),
                genre = HomeLogic.genreLabel(similar.kind, similar.genreIds),
                watched = similar.watchedState(watchedKeys),
            )
        }
    }
}

/**
 * De foutbalk van Trakt onder de knoppenrij (Apple: `VeyraTraktErrorBanner` → `VeyraStatusMessage`
 * met "Opnieuw proberen"). "Opnieuw proberen" ververst de geschiedenis en de bibliotheek.
 */
@Composable
private fun TraktErrorBanner(trakt: TraktController?, history: WatchHistoryStore) {
    val controller = trakt ?: return
    val message = controller.errorMessage ?: return
    val scope = rememberCoroutineScope()
    SeriesStatusMessage(
        text = message,
        onRetry = { scope.launch { controller.syncOnStart(history) } },
    )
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
/**
 * Kiest een willekeurige aflevering uit de seizoenen van een serie (Apple: `VeyraRandomEpisodeButton`).
 * Kiest eerst een seizoen en daaruit een aflevering, zodat elke aflevering even veel kans maakt; de
 * afleveringen worden pas bij de keuze opgehaald.
 */
private suspend fun pickRandomEpisode(
    client: TmdbClient,
    seriesId: Int,
    seasons: List<SeriesSeason>,
): SeriesEpisode? {
    if (seriesId <= 0 || !client.hasToken) return null
    val candidates = seasons.filter { it.number > 0 && it.episodeCount > 0 }
        .ifEmpty { seasons.filter { it.number > 0 } }
    if (candidates.isEmpty()) return null
    val counts = candidates.map { season ->
        val episodes = runCatching {
            withContext(Dispatchers.IO) { client.seasonEpisodes(seriesId, season.number) }
        }.getOrNull().orEmpty()
        episodes
    }
    val total = counts.sumOf { it.size }
    if (total <= 0) return null
    var target = kotlin.random.Random.nextInt(total)
    for (episodes in counts) {
        if (target < episodes.size) return episodes[target]
        target -= episodes.size
    }
    return null
}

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
 * De officiële filmreeks als posterrij zoals Apple's `VeyraFranchiseRow`: "Filmreeks" met de naam
 * erbij als ondertitel, de delen als posters van 130 dp (tussenruimte 38, Apple: `VeyraSpacing.rail`)
 * en rechts "Alles" naar de reekspagina (waar ook "Bewaar als eigen collectie" staat). Bij een film
 * is deze film er zelf al uit gelaten; bij een serie staan alle delen erin.
 */
@Composable
private fun FranchiseRow(
    collection: FilmCollection,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenAll: () -> Unit,
    privacy: PrivacyGate? = null,
    watchedKeys: Set<String> = emptySet(),
) {
    val visibleItems = remember(collection.items, privacy?.isLocked, privacy?.store?.state) {
        PrivacyFilter.visibleCatalog(collection.items, privacy)
    }
    if (visibleItems.isEmpty()) return
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VeyraSectionTitle(
                text = "Filmreeks",
                subtitle = collection.name,
                modifier = Modifier.weight(1f),
            )
            // Apple's "Alles" in `VeyraSeeAllButtonStyle`: geen pil, een kale tekst die onder de
            // muis cyaan wordt met een streep eronder.
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            Column(
                modifier = Modifier
                    .padding(bottom = 10.dp)
                    .hoverable(interaction)
                    .clickable(interactionSource = interaction, indication = null, onClick = onOpenAll),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Alles",
                    color = if (hovered) VeyraColors.cyan else Color.White.copy(alpha = 0.92f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                if (hovered) {
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(VeyraColors.cyan),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(38.dp),
        ) {
            visibleItems.forEach { film ->
                PosterCard(
                    item = film,
                    onClick = { onOpenItem(film) },
                    streamAvailable = ShelfSourceIndex.hasSource(film),
                    modifier = Modifier.width(130.dp),
                    genre = HomeLogic.genreLabel(film.kind, film.genreIds),
                    watched = film.watchedState(watchedKeys),
                )
            }
        }
    }
}

/** Het venster "Vergelijkbaar met ..." met de soortgelijke titels in een raster. */
@Composable
fun SimilarTitlesDialog(
    item: CatalogItem,
    similarTitles: List<CatalogItem>,
    watchedKeys: Set<String>,
    onDismiss: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        val dialogShape = RoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .width(760.dp)
                .height(560.dp)
                .clip(dialogShape)
                .background(VeyraColors.surface)
                .border(1.dp, VeyraFrame.resting, dialogShape)
                .padding(20.dp),
        ) {
            Text(
                text = "Vergelijkbaar met ${item.title}",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 120.dp),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(similarTitles, key = { it.key }) { similar ->
                    PosterCard(
                        item = similar,
                        onClick = {
                            onDismiss()
                            onOpenItem(similar)
                        },
                        modifier = Modifier.width(120.dp),
                        genre = HomeLogic.genreLabel(similar.kind, similar.genreIds),
                        watched = similar.watchedState(watchedKeys),
                        streamAvailable = ShelfSourceIndex.hasSource(similar),
                    )
                }
            }
        }
    }
}
