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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.FilmCollection
import com.veyra.windows.data.MediaKind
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
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.servers.DiagnosticState
import com.veyra.windows.data.servers.LibraryItem
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.data.servers.SourceDiagnostic
import com.veyra.windows.data.servers.SourceResolver
import com.veyra.windows.data.servers.toTitleQuery
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.PosterCardWidth
import com.veyra.windows.ui.RatingPickerRow
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraIconButton
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraPill
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.VeyraTextField
import com.veyra.windows.ui.formatRating
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed interface SeriesState {
    object Loading : SeriesState
    data class Ready(val episodes: List<LibraryItem>, val diagnostics: List<SourceDiagnostic>) : SeriesState
    data class Failed(val message: String) : SeriesState
}

/**
 * Titelpagina zoals Apple's films/series-detail: achtergrond bovenaan, soort en cijfer, omschrijving.
 * Bij een film opent "Selecteer bron" de bronzoeker bij al je mediaservers; bij een serie haalt Veyra
 * de afleveringen uit je eigen bibliotheken en opent een aflevering de bronzoeker voor die aflevering.
 */
@Composable
fun DetailScreen(
    item: CatalogItem,
    accounts: List<MediaServerAccount>,
    resolver: SourceResolver,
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
) {
    val enabled = accounts.filter { it.enabled }
    val accountsKey = enabled.joinToString("|") { "${it.id}:${it.kind}:${it.url}:${it.userId}" }
    var episodesAttempt by remember(item.key) { mutableIntStateOf(0) }
    var episodesState by remember(item.key) { mutableStateOf<SeriesState>(SeriesState.Loading) }
    var filmCollection by remember(item.key) { mutableStateOf<FilmCollection?>(null) }
    var mdbScores by remember(item.key) { mutableStateOf<MdbScores?>(null) }
    var logoUrl by remember(item.key) { mutableStateOf<String?>(null) }
    var similarTitles by remember(item.key) { mutableStateOf<List<CatalogItem>>(emptyList()) }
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

    // Cijfers van MDBList (Apple: `MDBListScores` in de titelkop), alleen met een eigen sleutel.
    LaunchedEffect(item.key, mdbList?.hasKey) {
        val controller = mdbList
        if (controller == null || !controller.hasKey || item.id <= 0) {
            mdbScores = null
            return@LaunchedEffect
        }
        mdbScores = runCatching { controller.scores(item.id.toLong(), item.kind == MediaKind.Movie) }.getOrNull()
    }

    LaunchedEffect(item.key, accountsKey, episodesAttempt) {
        if (item.kind != MediaKind.Series) return@LaunchedEffect
        if (enabled.isEmpty()) {
            episodesState = SeriesState.Ready(emptyList(), emptyList())
            return@LaunchedEffect
        }
        episodesState = SeriesState.Loading
        episodesState = try {
            val result = resolver.episodes(accounts, item.toTitleQuery())
            onEpisodes(item, result.episodes)
            SeriesState.Ready(result.episodes, result.diagnostics)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            SeriesState.Failed(error.message ?: "De afleveringen konden niet worden geladen.")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        // Apple's titelpagina begint met een schermvullende backdrop waar de clearlogo en de
        // ronde terugknop overheen liggen; de rest van de pagina staat eronder op de paginamarge.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(380.dp),
        ) {
            RemoteImage(
                url = item.backdropUrl(),
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF070B11).copy(alpha = 0.30f),
                            Color.Transparent,
                            Color(0xFF070B11).copy(alpha = 0.92f),
                        ),
                    ),
                ),
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF070B11).copy(alpha = 0.55f), Color.Transparent, Color.Transparent),
                    ),
                ),
            )
            VeyraBackButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(24.dp),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = ScreenPadding, end = ScreenPadding, bottom = 26.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    VeyraPill(
                        text = if (item.kind == MediaKind.Movie) "FILM" else "SERIE",
                        color = VeyraColors.cyan,
                    )
                    item.year?.let { year ->
                        // Apple's `veyraYearStyle` op de Mac: jaar in cyaan, 18 punten medium.
                        Text(
                            text = year,
                            color = VeyraColors.cyan.copy(alpha = 0.85f),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    if (watched) {
                        VeyraPill(text = "GEZIEN", color = VeyraColors.green)
                    }
                    item.rating?.let { rating ->
                        VeyraPill(text = "★ ${formatRating(rating)}", color = VeyraColors.amber)
                    }
                }
                Spacer(Modifier.height(10.dp))
                val logo = logoUrl
                if (logo != null) {
                    RemoteImage(
                        url = logo,
                        contentDescription = item.title,
                        modifier = Modifier.width(360.dp).height(110.dp),
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.BottomStart,
                    )
                } else {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.h1,
                        color = Color.White,
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenPadding),
        ) {
        Spacer(Modifier.height(16.dp))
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
            Spacer(Modifier.height(10.dp))
        }
        val scores = mdbScores
        if (scores != null && (scores.chips.isNotEmpty() || (scores.tmdb == null && item.rating != null))) {
            MdbScoresRow(scores = scores, fallbackTmdbRating = item.rating)
            Spacer(Modifier.height(12.dp))
        }
        if (item.overview.isNotBlank()) {
            Text(
                text = item.overview,
                style = MaterialTheme.typography.body1,
                color = VeyraColors.secondary,
                lineHeight = 22.sp,
            )
        } else {
            Text(
                text = "TMDB heeft nog geen omschrijving in deze taal.",
                style = MaterialTheme.typography.body1,
                color = VeyraColors.secondary,
            )
        }
        Spacer(Modifier.height(16.dp))
        // De brede afspeelknop met daaronder de ronde actieknoppen (Apple's titelpagina):
        // Afspelen/Selecteer bron, dan favoriet, kijklijst en delen als ronde glasknoppen.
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
                text = if (item.kind == MediaKind.Movie) "Bronnen en afspelen" else "Afleveringen uit je bibliotheek",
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
            } else if (item.kind == MediaKind.Movie) {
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
            } else {
                when (val current = episodesState) {
                    SeriesState.Loading -> VeyraLoading("Afleveringen laden…", Modifier.fillMaxWidth().height(110.dp))
                    is SeriesState.Failed -> {
                        Text(current.message, style = MaterialTheme.typography.body1, color = VeyraColors.amber)
                        Spacer(Modifier.height(10.dp))
                        VeyraButton("Opnieuw proberen", { episodesAttempt += 1 })
                    }
                    is SeriesState.Ready -> SeriesEpisodesContent(
                        episodes = current.episodes,
                        diagnostics = current.diagnostics,
                        accounts = accounts,
                        onRetry = { episodesAttempt += 1 },
                        onSelectEpisode = { episode -> onSelectEpisode(item, episode) },
                    )
                }
            }
        }
        val visibleSimilar = PrivacyFilter.visibleCatalog(similarTitles, privacy).filter { it.key != item.key }
        if (visibleSimilar.isNotEmpty()) {
            Spacer(Modifier.height(28.dp))
            VeyraSectionTitle("Soortgelijke titels")
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                visibleSimilar.take(12).forEach { similar ->
                    PosterCard(
                        item = similar,
                        onClick = { onOpenItem(similar) },
                        modifier = Modifier.width(PosterCardWidth),
                        genre = HomeLogic.genreLabel(similar.kind, similar.genreIds),
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = "TMDB-id: ${item.id}",
            color = VeyraColors.faint,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(ScreenPadding))
        }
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
                text = if (enabledAccountCount == 0) "Mediaservers beheren" else "Afspelen",
                onClick = { if (enabledAccountCount == 0) onOpenSettings() else onSelectSources() },
                modifier = Modifier.widthIn(min = 240.dp).width(360.dp),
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

@Composable
private fun SeriesEpisodesContent(
    episodes: List<LibraryItem>,
    diagnostics: List<SourceDiagnostic>,
    accounts: List<MediaServerAccount>,
    onRetry: () -> Unit,
    onSelectEpisode: (LibraryItem) -> Unit,
) {
    if (episodes.isEmpty()) {
        Text(
            text = "Geen afleveringen gevonden in je bibliotheken.",
            style = MaterialTheme.typography.body1,
            color = VeyraColors.secondary,
        )
        if (diagnostics.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                diagnostics.forEach { diagnostic ->
                    val color = when (diagnostic.state) {
                        DiagnosticState.Found -> VeyraColors.green
                        DiagnosticState.MatchedNoSources -> VeyraColors.amber
                        DiagnosticState.NotFound -> VeyraColors.secondary
                        DiagnosticState.Failed -> VeyraColors.red
                    }
                    Text(
                        text = "${diagnostic.serverName} · ${diagnostic.kind.label}: ${diagnostic.message}",
                        color = color,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraButton("Opnieuw zoeken", onRetry)
            Text(
                text = "Open een serie ook via Bibliotheek om door je eigen bibliotheken te bladeren.",
                color = VeyraColors.faint,
                fontSize = 12.sp,
            )
        }
        return
    }

    val seasons = episodes.groupBy { it.season ?: 0 }.toSortedMap()
    var openSeasons by remember(episodes.map { it.id }) { mutableStateOf<Set<Int>?>(null) }
    val effectiveOpen = openSeasons ?: setOf(seasons.keys.firstOrNull() ?: 0)

    Text(
        text = if (episodes.size == 1) "1 aflevering uit je bibliotheek" else "${episodes.size} afleveringen uit je bibliotheken",
        color = VeyraColors.secondary,
        fontSize = 13.sp,
        modifier = Modifier.padding(bottom = 8.dp),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        seasons.forEach { (season, list) ->
            val open = season in effectiveOpen
            val interaction = remember(season) { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            val headerShape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(headerShape)
                    .background(Color.White.copy(alpha = if (hovered) 0.08f else 0.045f), headerShape)
                    .hoverable(interaction)
                    .clickable(interactionSource = interaction, indication = null) {
                        openSeasons = if (open) effectiveOpen - season else effectiveOpen + season
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(if (open) "▾" else "▸", color = VeyraColors.cyan, fontSize = 13.sp)
                Text(
                    text = if (season > 0) "Seizoen $season" else "Overige afleveringen",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (list.size == 1) "1 aflevering" else "${list.size} afleveringen",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
            }
            if (open) {
                list.forEach { episode ->
                    EpisodePickRow(
                        episode = episode,
                        serverName = accounts.firstOrNull { it.id == episode.serverId }?.name ?: episode.serverId,
                        onClick = { onSelectEpisode(episode) },
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        VeyraButton("Opnieuw zoeken", onRetry)
        Text(
            text = "Een aflevering openen zoekt bronnen bij al je mediaservers.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun EpisodePickRow(
    episode: LibraryItem,
    serverName: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .veyraCard(active = hovered, radius = 12.dp)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val number = if (episode.season != null && episode.episode != null) {
            "S%02dE%02d".format(episode.season, episode.episode)
        } else {
            "—"
        }
        Text(number, color = VeyraColors.cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Column(Modifier.weight(1f)) {
            Text(
                text = episode.name,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (episode.overview.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = episode.overview,
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        VeyraPill(text = serverName.uppercase(), color = VeyraColors.amber)
        Text("Bronnen →", color = if (hovered) VeyraColors.ice else VeyraColors.secondary, fontSize = 12.sp)
    }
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Filmreeks",
                style = MaterialTheme.typography.h4,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            VeyraPill(text = "OFFICIËLE REEKS", color = VeyraColors.cyan)
        }
        Spacer(Modifier.height(4.dp))
        Text(collection.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        if (collection.overview.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = collection.overview,
                color = VeyraColors.secondary,
                fontSize = 12.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            visibleItems.forEach { film ->
                PosterCard(
                    item = film,
                    onClick = { onOpenItem(film) },
                    modifier = Modifier.width(PosterCardWidth),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            VeyraButton(
                text = if (alreadySaved) "Al in je collecties" else "Bewaar als eigen collectie",
                enabled = !alreadySaved && collection.items.isNotEmpty(),
                onClick = {
                    collections.saveAsOwn(collection.name, collection.id, collection.items)
                    onPersonalChange()
                },
            )
            Text(
                text = "De officiële reeks blijft ongemoeid; je krijgt een eigen kopie om zelf te ordenen.",
                color = VeyraColors.faint,
                fontSize = 12.sp,
            )
        }
    }
}
