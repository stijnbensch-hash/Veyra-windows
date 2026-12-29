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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.ask.SurpriseTaste
import com.veyra.windows.data.ask.SurpriseTasteStore
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.SeriesEpisode
import com.veyra.windows.data.SeriesSeason
import com.veyra.windows.data.kronix.KronixController
import com.veyra.windows.data.kronix.KronixList
import com.veyra.windows.data.kronix.KronixListRule
import com.veyra.windows.data.kronix.KronixSocialRule
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.personal.HiddenTitlesStore
import com.veyra.windows.data.personal.WatchMemoryStore
import com.veyra.windows.data.personal.JournalStore
import com.veyra.windows.data.personal.NowQueueStore
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.TitleKey
import com.veyra.windows.data.personal.TitleRatingsStore
import com.veyra.windows.data.personal.WatchEvent
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.playback.WatchProgressStore
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.trakt.TraktTitle
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraIconButton
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.launch

/** Eén keuze in het titelmenu (Apple: `VeyraTitleMenuItems`). */
private class TitleMenuAction(
    val label: String,
    val icon: ImageVector,
    val active: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * De ronde actieknoppen onder de brede knop van de titelpagina, in de volgorde van Apple's
 * `secondaryButtonRow` (film) en `seriesButtonRow` (serie): voortgang resetten (film), willekeurige
 * aflevering (serie), bekeken, kijkdagboek en titelmenu, favoriet, kijklijst, beoordelen, Trakt-lijst,
 * collectie en delen. De maten en standen komen van [VeyraIconButton] (38 dp, ijs→cyaan→rood kader,
 * `prominent` als de knop aan staat), net als Apple's `VeyraIconButtonStyle`.
 *
 * De knoppen die Windows nog niet kan dragen (Kronix-lijst, artwork kiezen, de officiële collectiepagina)
 * staan er bewust niet in; hun gegevenslaag bestaat hier nog niet.
 */
@Composable
internal fun DetailActionRow(
    item: CatalogItem,
    favorites: SavedTitlesStore,
    watchlist: SavedTitlesStore,
    ratings: TitleRatingsStore,
    collections: CollectionsStore,
    history: WatchHistoryStore,
    personalVersion: Int,
    onPersonalChange: () -> Unit,
    progressStore: WatchProgressStore? = null,
    trakt: TraktController? = null,
    kronix: KronixController? = null,
    journal: JournalStore? = null,
    /** "Mijn rij" (Apple: `VeyraNowQueue`): "Zet in mijn rij" / "Haal uit mijn rij" in het titelmenu. */
    queue: NowQueueStore? = null,
    /** Smaak ("Interessant" / "Niet interessant") uit het titelmenu (Apple: `VeyraTasteProfile.recordInterest`). */
    taste: SurpriseTasteStore? = null,
    /**
     * Hetzelfde oordeel in de Home-aanbevelingen (Apple: `VeyraNowSettings.dismissedIDs`, gevuld door
     * `VeyraTasteProfile.recordInterest`): "Niet interessant" haalt de titel van Home, "Interessant" zet
     * hem terug. `true` is interessant, `false` is niet interessant.
     */
    onTasteJudgement: ((CatalogItem, Boolean) -> Unit)? = null,
    /** Verborgen titels ("Verberg uit Verder kijken" / "Weer tonen", Apple: `VeyraHiddenTitles`). */
    hiddenTitles: HiddenTitlesStore? = null,
    /** Kijkgeheugen ("Volg deze film"/"Volg deze serie", Apple: `VeyraWatchMemory`). */
    watchMemory: WatchMemoryStore? = null,
    /** "Vergelijkbaar": opent het venster met soortgelijke titels (Apple: `VeyraSimilarAfterWatch.browse`). */
    onOpenSimilar: (() -> Unit)? = null,
    /** De officiële TMDB-collectie van deze titel openen (Apple: de collectieknop in de knoppenrij). */
    onOpenOfficialCollection: (() -> Unit)? = null,
    /** "Ander beeld" / de artworkknop: kies een andere achtergrond of poster (Apple: `VeyraArtworkPickerView`). */
    onOpenArtwork: (() -> Unit)? = null,
    privacy: PrivacyGate? = null,
    seasons: List<SeriesSeason> = emptyList(),
    randomEpisode: (suspend (List<SeriesSeason>) -> SeriesEpisode?)? = null,
    onOpenEpisode: ((SeriesEpisode) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val isMovie = item.kind == MediaKind.Movie
    val isSeries = item.kind == MediaKind.Series
    val isFavorite = remember(item.key, personalVersion) { favorites.contains(item) }
    val isListed = remember(item.key, personalVersion) { watchlist.contains(item) }
    val rating = remember(item.key, personalVersion) { ratings.rating(item) }
    val inCollection = remember(item.key, personalVersion) { collections.collectionsContaining(item).isNotEmpty() }
    val contentId = remember(item.key) { TitleKey.contentId(TitleKey.of(item)) }
    val shareContentID = remember(item.key) { KronixSocialRule.contentIDFor(item) }
    val social = kronix?.social

    var showShare by remember(item.key) { mutableStateOf(false) }
    var showJournal by remember(item.key) { mutableStateOf(false) }
    var showRating by remember(item.key) { mutableStateOf(false) }
    var showCollections by remember(item.key) { mutableStateOf(false) }
    var showTraktLists by remember(item.key) { mutableStateOf(false) }
    var showTitleMenu by remember(item.key) { mutableStateOf(false) }
    var showLists by remember(item.key) { mutableStateOf(false) }
    var tasteVersion by remember(item.key) { mutableStateOf(0) }
    val tasteNow = remember(item.key, tasteVersion) { taste?.load() ?: SurpriseTaste() }

    val hiddenKey = remember(item.key) { HiddenTitlesStore.key(item.id.toLong().takeIf { it > 0 }, isMovie) }
    var hiddenVersion by remember(item.key) { mutableStateOf(0) }
    val isHiddenNow = remember(hiddenKey, hiddenVersion, hiddenTitles) {
        hiddenKey != null && hiddenTitles?.contains(hiddenKey) == true
    }
    var followVersion by remember(item.key) { mutableStateOf(0) }
    val isFollowingNow = remember(item.key, followVersion, watchMemory) {
        watchMemory?.isFollowing(item.title) == true
    }
    var askReset by remember(item.key) { mutableStateOf(false) }
    var journalVersion by remember(item.key) { mutableStateOf(0) }
    val noted = remember(contentId, journal, journalVersion) {
        contentId != null && journal?.note(contentId) != null
    }

    // Het hervatpunt van een film: eigen voortgang (vanaf 3% bekeken) of een Trakt-afspeelpunt.
    val localProgress = remember(item.key, personalVersion, progressStore) {
        contentId?.let { progressStore?.entry(it) }?.takeIf { entry ->
            !entry.finished && (entry.positionSeconds > 0.0 || (entry.remotePercent ?: 0.0) > 0.0)
        }
    }
    val traktPlaybackId = remember(item.key, trakt?.library, trakt?.linked) {
        trakt?.library?.continueWatching.orEmpty().firstOrNull { title ->
            title.isMovie && item.id > 0 && title.tmdbId == item.id.toLong() && title.playbackId != null
        }?.playbackId
    }
    val showReset = isMovie && (localProgress != null || traktPlaybackId != null)

    val privacyMarked = privacy?.hasPIN == true && item.title.isNotBlank() && privacy.isTitleMarked(item.title)

    // Eigen lijsten bij Kronix (Apple: `AddToListButton` + `VeyraAddToListSheet`), alleen met een koppeling.
    val listContentId = remember(item.key) { KronixListRule.contentIdFor(item) }
    val listOptions = kronix?.takeIf { it.linked }?.titleLists().orEmpty()
    val onAnyList = listContentId != null && listOptions.any { it.contains(listContentId) }
    val titleMenuActions = buildList {
        // "Interessant" / "Niet interessant": hetzelfde oordeel als bij "Verras me", zodat een titel
        // die je afwijst daar niet meer terugkomt en een duim omhoog telt als genoteerd.
        if (taste != null && item.title.isNotBlank()) {
            val key = item.key
            val liked = key in tasteNow.liked
            val disliked = key in tasteNow.disliked
            add(
                TitleMenuAction(
                    label = "Interessant",
                    icon = Icons.Filled.ThumbUp,
                    active = liked,
                ) {
                    taste.record(key, true)
                    onTasteJudgement?.invoke(item, true)
                    tasteVersion++
                },
            )
            add(
                TitleMenuAction(
                    label = "Niet interessant",
                    icon = Icons.Filled.ThumbDown,
                    active = disliked,
                ) {
                    taste.record(key, false)
                    onTasteJudgement?.invoke(item, false)
                    tasteVersion++
                },
            )
        }
        // "Verberg uit Verder kijken" / "Weer tonen in Verder kijken" (Apple: `VeyraTitleMenuItems`).
        if (hiddenTitles != null && hiddenKey != null) {
            add(
                TitleMenuAction(
                    label = if (isHiddenNow) "Weer tonen in Verder kijken" else "Verberg uit Verder kijken",
                    icon = if (isHiddenNow) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                    active = isHiddenNow,
                ) {
                    if (isHiddenNow) hiddenTitles.unhide(hiddenKey) else hiddenTitles.hide(hiddenKey, item.title)
                    hiddenVersion++
                    onPersonalChange()
                },
            )
        }
        // "Ander beeld" (Apple: `VeyraTitleMenuItems`).
        if (onOpenArtwork != null) {
            add(
                TitleMenuAction(
                    label = "Ander beeld",
                    icon = Icons.Filled.Image,
                ) { onOpenArtwork() },
            )
        }
        // "Vergelijkbaar" (Apple: `VeyraTitleMenuItems`).
        if (onOpenSimilar != null) {
            add(
                TitleMenuAction(
                    label = "Vergelijkbaar",
                    icon = Icons.Filled.Collections,
                ) { onOpenSimilar() },
            )
        }
        // "Volg deze film"/"Volg deze serie" / "Niet meer volgen" (Apple: `VeyraTitleMenuItems`).
        if (watchMemory != null && item.title.isNotBlank()) {
            add(
                TitleMenuAction(
                    label = if (isFollowingNow) "Niet meer volgen" else if (isMovie) "Volg deze film" else "Volg deze serie",
                    icon = if (isFollowingNow) Icons.Filled.NotificationsOff else Icons.Filled.Notifications,
                    active = isFollowingNow,
                ) {
                    if (isFollowingNow) {
                        watchMemory.unfollow(item.title)
                    } else {
                        watchMemory.follow(
                            title = item.title,
                            kind = if (isMovie) "movie" else "series",
                            tmdbId = item.id.toLong().takeIf { it > 0 },
                        )
                    }
                    followVersion++
                    onPersonalChange()
                },
            )
        }
        // "Zet in mijn rij" / "Haal uit mijn rij" (Apple: `VeyraTitleMenuItems`).
        val queueStore = queue
        if (queueStore != null && item.title.isNotBlank()) {
            val queueId = NowQueueStore.key(item.id.toLong().takeIf { it > 0 }, isMovie, item.title)
            val queued = queueStore.contains(queueId)
            add(
                TitleMenuAction(
                    label = if (queued) "Haal uit mijn rij" else "Zet in mijn rij",
                    icon = if (queued) Icons.Filled.RemoveCircleOutline else Icons.Filled.PlaylistAdd,
                ) {
                    val privateEntry = privacy?.let { it.hasAnyMarker && !it.isLocked } == true
                    queueStore.toggle(
                        title = item.title,
                        tmdbId = item.id.toLong().takeIf { it > 0 },
                        isMovie = isMovie,
                        backdropUrl = item.backdropUrl(780),
                        privateEntry = privateEntry,
                    )
                    onPersonalChange()
                },
            )
        }
        if (privacy?.hasPIN == true) {
            add(
                TitleMenuAction(
                    label = if (privacyMarked) "Niet meer privé" else "Maak privé",
                    icon = if (privacyMarked) Icons.Filled.LockOpen else Icons.Filled.Lock,
                ) { privacy.setTitle(item.title, !privacyMarked, contentId) },
            )
        }
    }

    if (showShare && social != null) {
        KronixShareDialog(item = item, controller = social, onDismiss = { showShare = false })
    }
    if (showJournal && journal != null && contentId != null) {
        JournalEditorDialog(
            journal = journal,
            key = contentId,
            title = item.title,
            onSaved = { journalVersion++ },
            onDismiss = { showJournal = false },
        )
    }
    if (showRating) {
        RatingDialog(
            item = item,
            current = rating,
            onPick = { value ->
                ratings.setRating(item, value)
                kronix?.onRating(item, value)
                onPersonalChange()
                showRating = false
                scope.launch { trakt?.mirrorRating(item, value) }
            },
            onDismiss = { showRating = false },
        )
    }
    if (showCollections) {
        CollectionPickerDialog(
            item = item,
            collections = collections,
            version = personalVersion,
            onPersonalChange = onPersonalChange,
            onDismiss = { showCollections = false },
        )
    }
    if (showTraktLists && trakt != null) {
        TraktListDialog(item = item, trakt = trakt, onDismiss = { showTraktLists = false })
    }
    if (showLists && kronix != null && listContentId != null) {
        KronixListPickerDialog(
            item = item,
            contentId = listContentId,
            lists = listOptions,
            onToggle = { listId ->
                kronix.toggleList(listId, item)
                onPersonalChange()
            },
            onCreate = { name ->
                kronix.createList(name, item)
                onPersonalChange()
            },
            onDismiss = { showLists = false },
        )
    }
    if (showTitleMenu) {
        TitleMenuDialog(
            title = item.title,
            actions = titleMenuActions,
            onDismiss = { showTitleMenu = false },
        )
    }
    if (askReset) {
        ResetProgressDialog(
            title = item.title,
            onConfirm = {
                askReset = false
                contentId?.let { progressStore?.forget(it) }
                val playback = traktPlaybackId
                if (playback != null && trakt != null) scope.launch { trakt.removePlaybackItem(playback) }
                onPersonalChange()
            },
            onDismiss = { askReset = false },
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Film (Mac-breed): het hervatpunt wissen (Apple: `TraktProgressResetButton(compact: true)`).
        if (showReset) {
            VeyraIconButton(
                icon = Icons.Filled.Replay,
                contentDescription = "Voortgang resetten",
                onClick = { askReset = true },
            )
        }
        // Serie: een willekeurige, al uitgezonden aflevering (Apple: `VeyraRandomEpisodeButton`).
        if (isSeries && randomEpisode != null && onOpenEpisode != null) {
            RandomEpisodeButton(
                itemKey = item.key,
                seasons = seasons,
                pick = randomEpisode,
                onOpen = onOpenEpisode,
            )
        }
        // Bekeken / niet bekeken (Apple: `WatchedToggleButton`, het oog).
        WatchedToggleButton(
            item = item,
            isMovie = isMovie,
            seasons = seasons,
            history = history,
            progressStore = progressStore,
            personalVersion = personalVersion,
            onPersonalChange = onPersonalChange,
            trakt = trakt,
            kronix = kronix,
        )
        // Kijkdagboek + titelmenu (Apple: `VeyraTitleMenuButton`, het boekje naast de stippen).
        if (journal != null && contentId != null) {
            VeyraIconButton(
                icon = Icons.Filled.Book,
                contentDescription = "Kijkdagboek",
                prominent = noted,
                onClick = { showJournal = true },
            )
        }
        if (titleMenuActions.isNotEmpty()) {
            VeyraIconButton(
                icon = Icons.Filled.MoreHoriz,
                contentDescription = "Meer",
                onClick = { showTitleMenu = true },
            )
        }
        // Favoriet (Apple: `FavoriteToggleButton`): in Veyra en, als Trakt gekoppeld is, ook daar.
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
        // Kijklijst (Apple: `WatchlistToggleButton`).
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
        // Beoordelen (Apple: `VeyraRatingButton`, de ster).
        VeyraIconButton(
            icon = if (rating != null) Icons.Filled.Star else Icons.Filled.StarBorder,
            contentDescription = rating?.let { "Jouw beoordeling $it van 10. Wijzigen." } ?: "Beoordelen",
            prominent = rating != null,
            onClick = { showRating = true },
        )
        // Trakt-lijst (Apple: `TraktListButton`), alleen met een koppeling.
        if (trakt?.linked == true && trakt.configured && item.id > 0 && (isMovie || isSeries)) {
            VeyraIconButton(
                icon = Icons.AutoMirrored.Filled.List,
                contentDescription = "Toevoegen aan Trakt-lijst",
                onClick = { showTraktLists = true },
            )
        }
        // Collectie (Apple: `AddToCollectionButton`).
        VeyraIconButton(
            icon = Icons.Filled.Collections,
            contentDescription = "Toevoegen aan collectie",
            prominent = inCollection,
            onClick = { showCollections = true },
        )
        // Toevoegen aan lijst (Apple: `AddToListButton`), alleen met Kronix als bron en een TMDB-nummer.
        if (kronix?.linked == true && listContentId != null) {
            VeyraIconButton(
                icon = Icons.Filled.PlaylistAdd,
                contentDescription = "Toevoegen aan lijst",
                prominent = onAnyList,
                onClick = { showLists = true },
            )
        }
        // Artwork kiezen (Apple: `VeyraArtworkPickerView`), naast de collectieknoppen.
        if (onOpenArtwork != null) {
            VeyraIconButton(
                icon = Icons.Filled.Image,
                contentDescription = "Artwork",
                onClick = onOpenArtwork,
            )
        }
        // Officiële collectie (Apple: `rectangle.stack.fill` naast de artworkknop), alleen als de titel
        // tot een TMDB-collectie hoort.
        if (onOpenOfficialCollection != null) {
            VeyraIconButton(
                icon = Icons.Filled.CollectionsBookmark,
                contentDescription = "Collectie",
                onClick = onOpenOfficialCollection,
            )
        }
        // Delen (Apple: `KronixShareTitleButton`, het vliegtuigje), alleen met Kronix als bron.
        if (social != null && kronix?.linked == true && shareContentID != null) {
            VeyraIconButton(
                icon = Icons.AutoMirrored.Filled.Send,
                contentDescription = "Delen",
                onClick = { showShare = true },
            )
        }
    }
}

/** Bekeken / niet bekeken (Apple: `WatchedToggleButton`, het oog). */
@Composable
private fun WatchedToggleButton(
    item: CatalogItem,
    isMovie: Boolean,
    seasons: List<SeriesSeason>,
    history: WatchHistoryStore,
    progressStore: WatchProgressStore?,
    personalVersion: Int,
    onPersonalChange: () -> Unit,
    trakt: TraktController?,
    kronix: KronixController?,
) {
    if (item.id <= 0 || (item.kind != MediaKind.Movie && item.kind != MediaKind.Series)) return
    val scope = rememberCoroutineScope()
    val seriesId = item.id.toLong().takeIf { it > 0 }
    val contentId = remember(item.key) { TitleKey.contentId(TitleKey.of(item)) }
    val seriesContentId = seriesId?.let { "tmdb:tv:$it" }
    val watched = remember(item.key, personalVersion, history, progressStore) {
        if (isMovie) {
            (contentId != null && history.isWatched(contentId)) ||
                (contentId?.let { progressStore?.isWatched(it) } == true)
        } else if (seriesId != null) {
            (seriesContentId?.let { history.isWatched(it) } == true) ||
                (progressStore?.all()?.any { it.tmdbId == seriesId && it.isEpisode && it.finished } == true)
        } else {
            false
        }
    }
    val hasSeasons = seasons.any { it.number > 0 && it.episodeCount > 0 }
    val ready = isMovie || (hasSeasons && progressStore != null)
    var updating by remember(item.key) { mutableStateOf(false) }
    VeyraIconButton(
        icon = if (watched) Icons.Filled.RemoveRedEye else Icons.Filled.Visibility,
        contentDescription = if (watched) "Markeer als niet bekeken" else "Markeer als bekeken",
        prominent = watched,
        enabled = !updating && ready,
        onClick = {
            if (updating) return@VeyraIconButton
            updating = true
            val mark = !watched
            val stamp = System.currentTimeMillis()
            val year = item.year?.trim()?.take(4)?.toIntOrNull()
            val tmdbId = item.id.toLong().takeIf { it > 0 }
            if (isMovie && contentId != null) {
                if (mark) {
                    history.merge(
                        listOf(
                            WatchEvent(
                                id = "watched:$contentId:$stamp",
                                contentId = contentId,
                                title = item.title,
                                kind = "movie",
                                startedAt = stamp,
                                completed = true,
                                source = WatchEvent.SOURCE_LOCAL,
                            ),
                        ),
                    )
                    progressStore?.markWatched(
                        contentId = contentId,
                        kind = "movie",
                        title = item.title,
                        queryTitle = item.title,
                        year = year,
                        tmdbId = tmdbId,
                        imdbId = item.imdbId,
                        posterUrl = item.posterUrl(),
                        backdropUrl = item.backdropUrl(),
                    )
                } else {
                    history.removeContentAndEpisodes(contentId)
                    progressStore?.forget(contentId)
                }
            } else if (seriesId != null) {
                if (mark) {
                    // Apple's "bekeken" voor een serie is de hele serie: alle uitgezonden afleveringen.
                    val events = ArrayList<WatchEvent>()
                    progressStore?.let { store ->
                        for (season in seasons.filter { it.number > 0 && it.episodeCount > 0 }) {
                            for (number in 1..season.episodeCount) {
                                val episodeId = PlaybackRequest.contentId(seriesId, true, season.number, number, null)
                                store.markWatched(
                                    contentId = episodeId,
                                    kind = "episode",
                                    title = "Aflevering $number",
                                    seriesTitle = item.title,
                                    queryTitle = item.title,
                                    season = season.number,
                                    episode = number,
                                    year = year,
                                    tmdbId = seriesId,
                                    posterUrl = item.posterUrl(),
                                    backdropUrl = item.backdropUrl(),
                                )
                                // Ook als kijkbeurt in de geschiedenis, zodat Kronix (en Trakt) de
                                // gemarkeerde afleveringen van deze pc meekrijgen.
                                events += WatchEvent(
                                    id = "watched:$episodeId:$stamp",
                                    contentId = episodeId,
                                    title = "Aflevering $number",
                                    kind = "episode",
                                    seriesTitle = item.title,
                                    season = season.number,
                                    episode = number,
                                    startedAt = stamp,
                                    completed = true,
                                    source = WatchEvent.SOURCE_LOCAL,
                                )
                            }
                        }
                    }
                    if (events.isNotEmpty()) history.merge(events)
                } else {
                    progressStore?.forgetSeriesEpisodes(seriesId)
                    if (seriesContentId != null) history.removeContentAndEpisodes(seriesContentId)
                }
            }
            onPersonalChange()
            // Wat je net als bekeken markeerde gaat als kijkbeurt(en) de wachtrij in; een ronde
            // stuurt ze door (Apple: de kijkbeurt in `VeyraWatchHistory` met Kronix aan).
            if (mark && kronix?.linked == true) kronix.onWatchStopped()
            updating = false
            if (trakt?.linked == true && trakt.configured && tmdbId != null) {
                val title = TraktTitle(
                    kind = if (isMovie) "movie" else "show",
                    title = item.title,
                    year = year,
                    tmdbId = tmdbId,
                )
                scope.launch { trakt.markWatched(title, mark) }
            }
        },
    )
}

/** Een willekeurige, al uitgezonden aflevering (Apple: `VeyraRandomEpisodeButton`). */
@Composable
private fun RandomEpisodeButton(
    itemKey: String,
    seasons: List<SeriesSeason>,
    pick: suspend (List<SeriesSeason>) -> SeriesEpisode?,
    onOpen: (SeriesEpisode) -> Unit,
) {
    val seasonKey = remember(seasons) { seasons.map { it.number to it.episodeCount } }
    var episode by remember(itemKey) { mutableStateOf<SeriesEpisode?>(null) }
    LaunchedEffect(itemKey, seasonKey) {
        episode = null
        if (seasonKey.any { it.second > 0 }) episode = pick(seasons)
    }
    val chosen = episode
    if (chosen != null) {
        VeyraIconButton(
            icon = Icons.Filled.Shuffle,
            contentDescription = "Willekeurige aflevering",
            onClick = { onOpen(chosen) },
        )
    } else {
        // Apple houdt de plek met een onzichtbaar vakje van 1 bij 1 tot de keuze er is.
        Spacer(Modifier.size(1.dp))
    }
}

/** Het venster achter de ster: je cijfer 1–10 (Apple: `VeyraRatingSheet`). */
@Composable
private fun RatingDialog(
    item: CatalogItem,
    current: Int?,
    onPick: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = dialogCard(520.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = current?.let { "Jouw beoordeling: $it/10" } ?: "Nog geen beoordeling",
                color = VeyraColors.cyan,
                fontSize = 14.sp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (rowStart in 10 downTo 1 step 5) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (value in rowStart downTo (rowStart - 4)) {
                            RatingValueButton(
                                value = value,
                                selected = current == value,
                                onClick = { onPick(value) },
                            )
                        }
                    }
                }
            }
            if (current != null) {
                VeyraButton(
                    text = "Beoordeling verwijderen",
                    onClick = { onPick(null) },
                    prominent = false,
                    destructive = true,
                )
            }
            VeyraButton(text = "Sluiten", onClick = onDismiss, prominent = false)
        }
    }
}

/** Eén cijfer in het beoordelingsvenster: een ronde knop van 38 dp met het cijfer erin. */
@Composable
private fun RatingValueButton(value: Int, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val active = selected || hovered
    Box(
        modifier = Modifier
            .size(38.dp)
            .hoverable(interaction)
            .clip(CircleShape)
            .background(VeyraFrame.fill, CircleShape)
            .border(
                width = if (active) 2.5.dp else 1.5.dp,
                brush = if (active) VeyraFrame.active else VeyraFrame.resting,
                shape = CircleShape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = value.toString(),
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** "Toevoegen aan collectie" (Apple: `VeyraAddToCollectionSheet`): vinkjes per collectie en een nieuwe erbij. */
@Composable
private fun CollectionPickerDialog(
    item: CatalogItem,
    collections: CollectionsStore,
    version: Int,
    onPersonalChange: () -> Unit,
    onDismiss: () -> Unit,
) {
    val all = remember(version) { collections.all() }
    val membership = remember(item.key, version) { collections.collectionsContaining(item).map { it.id }.toSet() }
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = dialogCard(520.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Toevoegen aan collectie", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = item.title,
                color = VeyraColors.secondary,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text("Jouw collecties", color = VeyraColors.secondary, fontSize = 12.sp)
            if (all.isEmpty()) {
                Text(
                    text = "Geen collecties. Maak er hieronder een nieuwe.",
                    color = VeyraColors.secondary,
                    fontSize = 13.sp,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    all.forEach { collection ->
                        CollectionPickRow(
                            name = collection.name,
                            count = if (collection.items.size == 1) "1 film" else "${collection.items.size} films",
                            included = collection.id in membership,
                            onClick = {
                                collections.toggleItem(item, collection.id)
                                onPersonalChange()
                            },
                        )
                    }
                }
                Text(
                    text = "${item.title} kan in meerdere collecties tegelijk staan.",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
            }
            if (creating) {
                VeyraTextField(
                    value = newName,
                    onValueChange = { newName = it.take(120) },
                    placeholder = "Naam",
                    modifier = Modifier.fillMaxWidth(),
                )
                VeyraButton(
                    text = "Maken en toevoegen",
                    enabled = newName.trim().isNotEmpty(),
                    onClick = {
                        val created = collections.create(newName)
                        collections.addItem(item, created.id)
                        newName = ""
                        creating = false
                        onPersonalChange()
                    },
                )
            } else {
                VeyraButton(text = "+ Nieuwe collectie", onClick = { creating = true }, prominent = false)
            }
            VeyraButton(text = "Gereed", onClick = onDismiss, prominent = false)
        }
    }
}

/** Eén collectie in de kieslijst: een gevulde of lege cirkel, de naam en het aantal titels. */
@Composable
private fun CollectionPickRow(name: String, count: String, included: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (hovered) Color.White.copy(alpha = 0.06f) else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = if (included) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (included) VeyraColors.cyan else Color.White.copy(alpha = 0.45f),
            modifier = Modifier.size(20.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(text = count, color = VeyraColors.secondary, fontSize = 11.sp)
        }
    }
}

/** "Toevoegen aan lijst" (Apple: `VeyraAddToListSheet`): vinkjes per Kronix-lijst en een nieuwe erbij. */
@Composable
private fun KronixListPickerDialog(
    item: CatalogItem,
    contentId: String,
    lists: List<KronixList>,
    onToggle: (String) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = dialogCard(520.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Toevoegen aan lijst", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = item.title,
                color = VeyraColors.secondary,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text("Jouw lijsten", color = VeyraColors.secondary, fontSize = 12.sp)
            if (lists.isEmpty()) {
                Text(
                    text = "Geen lijsten. Maak er hieronder een nieuwe.",
                    color = VeyraColors.secondary,
                    fontSize = 13.sp,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    lists.forEach { list ->
                        val count = if (list.entries.size == 1) "1 titel" else "${list.entries.size} titels"
                        CollectionPickRow(
                            name = list.name,
                            count = count,
                            included = list.contains(contentId),
                            onClick = { onToggle(list.id) },
                        )
                    }
                }
                Text(
                    text = "${item.title} kan op meerdere lijsten tegelijk staan.",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
            }
            if (creating) {
                VeyraTextField(
                    value = newName,
                    onValueChange = { newName = it.take(60) },
                    placeholder = "Naam",
                    modifier = Modifier.fillMaxWidth(),
                )
                VeyraButton(
                    text = "Maken en toevoegen",
                    enabled = newName.trim().isNotEmpty(),
                    onClick = {
                        onCreate(newName)
                        newName = ""
                        creating = false
                    },
                )
            } else {
                VeyraButton(text = "+ Nieuwe lijst", onClick = { creating = true }, prominent = false)
            }
            VeyraButton(text = "Gereed", onClick = onDismiss, prominent = false)
        }
    }
}

/** Trakt-lijst kiezen (Apple: `TraktListSheet`). */
@Composable
private fun TraktListDialog(item: CatalogItem, trakt: TraktController, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val library = trakt.library
    var updating by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (!library.loaded && !library.loading) runCatching { trakt.loadLibrary() }
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = dialogCard(520.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text("Toevoegen aan een eigen Trakt-lijst", color = VeyraColors.cyan, fontSize = 14.sp)
            when {
                library.loading && library.lists.isEmpty() -> Text(
                    text = "Lijsten laden…",
                    color = VeyraColors.secondary,
                    fontSize = 13.sp,
                )
                library.lists.isEmpty() -> {
                    Text(
                        text = "Geen eigen Trakt-lijsten. Maak er een aan via het Trakt-scherm.",
                        color = VeyraColors.secondary,
                        fontSize = 13.sp,
                    )
                    VeyraButton(
                        text = "Vernieuwen",
                        onClick = { scope.launch { runCatching { trakt.loadLibrary() } } },
                        prominent = false,
                    )
                }
                else -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    library.lists.forEach { list ->
                        VeyraButton(
                            text = list.name,
                            enabled = !updating,
                            prominent = false,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                updating = true
                                notice = null
                                failure = null
                                scope.launch {
                                    val title = TraktTitle(
                                        kind = if (item.kind == MediaKind.Movie) "movie" else "show",
                                        title = item.title,
                                        year = item.year?.trim()?.take(4)?.toIntOrNull(),
                                        tmdbId = item.id.toLong().takeIf { it > 0 },
                                    )
                                    val result = trakt.toggleListItem(list.id, title, include = true)
                                    if (result.isSuccess) {
                                        notice = "Toegevoegd aan ${list.name}."
                                    } else {
                                        failure = result.exceptionOrNull()?.message ?: "Toevoegen aan de lijst lukte niet."
                                    }
                                    updating = false
                                }
                            },
                        )
                    }
                }
            }
            notice?.let { Text(text = it, color = VeyraColors.cyan, fontSize = 13.sp) }
            failure?.let { Text(text = it, color = VeyraColors.red, fontSize = 13.sp) }
            VeyraButton(text = "Sluiten", onClick = onDismiss, prominent = false)
        }
    }
}

/** Het titelmenu (Apple: `VeyraTitleMenuItems`): wat Windows aan keuzes kan bieden, met Annuleren eronder. */
@Composable
private fun TitleMenuDialog(title: String, actions: List<TitleMenuAction>, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = dialogCard(440.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            actions.forEach { action ->
                MenuActionRow(label = action.label, icon = action.icon, active = action.active) {
                    action.onClick()
                    onDismiss()
                }
            }
            MenuActionRow(label = "Annuleren", icon = Icons.Filled.Close) { onDismiss() }
        }
    }
}

/** Eén lange knop in het titelmenu: icoon links, label ernaast, zelfde kader als [VeyraButton]. */
@Composable
private fun MenuActionRow(label: String, icon: ImageVector, active: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hoverable(interaction)
            .clip(shape)
            .background(VeyraFrame.fill, shape)
            .border(
                width = if (hovered) 2.dp else 1.25.dp,
                brush = if (hovered) VeyraFrame.active else VeyraFrame.resting,
                shape = shape,
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) VeyraColors.cyan else Color.White,
            modifier = Modifier.size(17.dp),
        )
        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Bevestiging voor "Voortgang resetten" (Apple: `TraktProgressResetButton`'s confirmationDialog). */
@Composable
private fun ResetProgressDialog(title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = dialogCard(440.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Voortgang resetten?", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = "$title verdwijnt uit Verder kijken en je hervatpunt wordt vergeten. " +
                    "De bekeken-status blijft behouden. Het hervatpunt wordt ook bij Trakt verwijderd.",
                color = VeyraColors.secondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraButton(text = "Voortgang resetten", onClick = onConfirm, destructive = true)
                VeyraButton(text = "Annuleren", onClick = onDismiss, prominent = false)
            }
        }
    }
}

/** Het venster van de knoppen: donkere kaart met hetzelfde zachte kader als de andere dialogen. */
private fun dialogCard(width: Dp): Modifier = Modifier
    .width(width)
    .clip(RoundedCornerShape(20.dp))
    .background(VeyraFrame.panelFill)
    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
    .padding(22.dp)
