package com.veyra.windows.ui.screens

import com.veyra.windows.data.iptv.liveChannelRequest
import com.veyra.windows.data.iptv.IptvChannelOverrides
import com.veyra.windows.data.iptv.IptvPlayback
import com.veyra.windows.data.poster.PosterEnrichmentStore
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.HeroStyle
import com.veyra.windows.data.HeroSource
import com.veyra.windows.data.HeroSourceDefaults
import com.veyra.windows.data.HeroSourceMix
import com.veyra.windows.data.HomeCardSize
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.StreamingProvider
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.TmdbImages
import com.veyra.windows.data.home.StreamingStore
import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.artwork.ArtworkType
import com.veyra.windows.data.artwork.ClearLogoStore
import com.veyra.windows.data.artwork.TextlessArtworkStore
import com.veyra.windows.data.home.CoWatchMatrix
import com.veyra.windows.data.home.CoWatchStore
import com.veyra.windows.data.home.ForYouRule
import com.veyra.windows.data.home.DaypartTaste
import com.veyra.windows.data.home.GenreAversion
import com.veyra.windows.data.home.TasteGraph
import com.veyra.windows.data.home.RailBandit
import com.veyra.windows.data.home.RailLedger
import com.veyra.windows.data.home.RailStrategy
import com.veyra.windows.data.home.TasteSeeds
import com.veyra.windows.data.home.TasteSignals
import com.veyra.windows.data.home.HeroCurtain
import com.veyra.windows.data.home.HeroCurtainStage
import com.veyra.windows.data.home.UserActivity
import com.veyra.windows.data.home.HomeBackdrop
import com.veyra.windows.data.home.HomeLayout
import com.veyra.windows.data.home.HomeRow
import com.veyra.windows.data.home.HomeSectionEntry
import com.veyra.windows.data.home.HomeGuideLogic
import com.veyra.windows.data.home.HomeGuideRow
import com.veyra.windows.data.home.HomeLogic
import com.veyra.windows.data.home.HomeNewProgramme
import com.veyra.windows.data.home.HomeUpcoming
import com.veyra.windows.data.home.TasteRailRule
import com.veyra.windows.data.home.NowTimedGroup
import com.veyra.windows.data.home.NowTimedLogic
import com.veyra.windows.data.home.NewOnChannelsRule
import com.veyra.windows.data.home.RegionalPremieres
import com.veyra.windows.data.home.SeasonMark
import com.veyra.windows.data.iptv.ChannelMatching
import com.veyra.windows.data.iptv.GuideLogic
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvChannelIndex
import com.veyra.windows.data.iptv.IptvFilm
import com.veyra.windows.data.iptv.IptvSeries
import com.veyra.windows.data.iptv.IptvSourceType
import com.veyra.windows.data.iptv.IptvVodSourceProvider
import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.data.iptv.IptvRepository
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.data.iptv.LiveCatchUp
import com.veyra.windows.data.iptv.LiveEpisodeWatch
import com.veyra.windows.data.iptv.LiveZapList
import com.veyra.windows.data.kronix.KronixCalendarRow
import com.veyra.windows.data.kronix.KronixHomeRails
import com.veyra.windows.data.kronix.KronixHomeRule
import com.veyra.windows.data.kronix.KronixSocialController
import com.veyra.windows.data.kronix.KronixSocialRule
import com.veyra.windows.data.trakt.TraktCalendarEntry
import com.veyra.windows.data.trakt.TraktTitle
import com.veyra.windows.data.mdblist.MdbListController
import com.veyra.windows.data.mdblist.MdbScores
import com.veyra.windows.data.shelves.ShelfFetcher
import com.veyra.windows.data.shelves.ShelfSource
import com.veyra.windows.data.shelves.ShelvesController
import com.veyra.windows.data.shelves.UserShelf
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.musicvideo.MusicVideoStore
import com.veyra.windows.data.personal.AgeSuitability
import com.veyra.windows.data.personal.ExposureKeys
import com.veyra.windows.data.personal.WatchProfilesStore
import com.veyra.windows.data.personal.ExposureStore
import com.veyra.windows.data.personal.CollectionItem
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.personal.NowDismissals
import com.veyra.windows.data.personal.NowLogic
import com.veyra.windows.data.personal.NowQueueEntry
import com.veyra.windows.data.personal.NowRegion
import com.veyra.windows.data.personal.NowRegionalRule
import com.veyra.windows.data.personal.TasteChoices
import com.veyra.windows.data.personal.ViewingWindow
import com.veyra.windows.data.personal.HiddenTitlesStore
import com.veyra.windows.data.personal.WatchMemoryStore
import com.veyra.windows.data.personal.NowQueueStore
import com.veyra.windows.data.personal.NowRemindersStore
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.TitleFeedback
import com.veyra.windows.data.personal.TitleFeedbackStore
import com.veyra.windows.data.personal.TitleJudgement
import com.veyra.windows.data.personal.TitleKey
import com.veyra.windows.data.personal.TitleRatingsStore
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.personal.WatchedStatusKeys
import com.veyra.windows.data.podcast.Podcast
import com.veyra.windows.data.podcast.PodcastProgress
import com.veyra.windows.data.podcast.PodcastStore
import com.veyra.windows.data.settings.GeneralDisplaySettings
import com.veyra.windows.data.sports.EspnSportsClient
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.data.sports.SportsStore
import com.veyra.windows.data.sports.SportsTeam
import com.veyra.windows.data.ImageStore
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.playback.WatchProgressEntry
import com.veyra.windows.data.playback.cleanEntryTitle
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.VeyraImageSize
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.ShelfSourceIndex
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.VeyraPosterShape
import com.veyra.windows.theme.veyraGlass
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.PosterWatchedMark
import com.veyra.windows.ui.StartedMark
import com.veyra.windows.ui.WatchedState
import com.veyra.windows.ui.watchedState
import com.veyra.windows.ui.PosterCardWidth
import com.veyra.windows.ui.PosterTintGlow
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.VeyraHeroStage
import com.veyra.windows.ui.VeyraHeroStageState
import com.veyra.windows.ui.rememberRemoteBitmap
import com.veyra.windows.ui.veyraCinematicHeroVignette
import com.veyra.windows.ui.veyraHeroBackdropBlend
import com.veyra.windows.ui.SeasonMarkBadge
import com.veyra.windows.ui.rememberPosterTint
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraDestination
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraHairline
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraMenuPillShape
import com.veyra.windows.ui.HomeCardMenu
import com.veyra.windows.ui.NowDismissMenu
import com.veyra.windows.ui.VeyraNowRailHeader
import com.veyra.windows.ui.MetadataRatingsRow
import com.veyra.windows.ui.VeyraSectionTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** Een kaart in "Binnenkort": de herinnering met het achtergrondbeeld van TMDB waar dat er is. */
private data class HomeUpcomingCard(val entry: HomeUpcoming, val artUrl: String?, val logoUrl: String? = null)

/**
 * Een kaart in "Collecties": de eigen of bewaarde filmreeks met zijn beeld en zijn titels (voor
 * "Verder met je collecties", Apple: `VeyraContinueCollectionsSection`).
 */
private data class HomeCollectionCard(
    val id: String,
    val name: String,
    val count: Int,
    val artUrl: String?,
    val items: List<CollectionItem> = emptyList(),
)

/** Eén kaart in "Verder met je collecties": hoeveel titels je al zag en welke titel de volgende is. */
private data class ContinueCollectionCardData(
    val card: HomeCollectionCard,
    val watchedCount: Int,
    val nextTitle: String?,
)

/**
 * Een plank op Home, met de titels al aangevuld via TMDB: een gekozen MDBList-lijst (id is het
 * lijstnummer, zoals in de bestaande Home-indeling `shelf:<nummer>`) of een eigen plank of map
 * uit `shelves.json` (id is de UUID; mappen leveren hun bladen apart als planken).
 */
private data class HomeShelf(
    val id: String,
    val name: String,
    val items: List<CatalogItem>,
    val sourceLabel: String = "MDBList",
    val userShelf: UserShelf? = null,
)

/**
 * Eén kaart in "Nieuw op je zenders" / "Nieuw afgelopen 2 weken" (Apple: `VeyraNewProgramme` in
 * `VeyraHomeGroups.nowScreenHomeGroups`): de nieuwe reeks met de zender en de gids van die zender,
 * zodat de kaart live of via terugkijken te starten is.
 */
private data class HomeNewOnChannelsCard(
    val programme: HomeNewProgramme,
    val channel: IptvChannel,
    val programmes: List<IptvProgramme>,
)

/** Eén titel in de hero-wissel, met het opgezochte clearlogo en de genrenamen. */
private data class HomeSpotlight(
    val item: CatalogItem,
    val logoUrl: String?,
    val genre: String,
    /** Apple's `reasonLine` bovenin de hero ("Verder kijken · …" of "Nieuwe aflevering over … dagen"). */
    val reason: String? = null,
)

/**
 * Wat Home voor een "Verder kijken"-kaart uit TMDB bijhaalt als Kronix of de eigen geschiedenis het
 * niet meegaf: de echte titel (als er alleen een ruwe `tmdb:`-sleutel stond), de achtergrond en het
 * clearlogo (Apple: `enrichArtwork`).
 */
private data class ContinueArt(val title: String? = null, val backdrop: String? = null, val logo: String? = null)

/** De titel van een kijkregel zoals hij op een kaart hoort (Apple: `ContinueItem.title`). */
internal fun continueDisplayTitle(entry: WatchProgressEntry): String =
    cleanEntryTitle(if (entry.isEpisode) entry.seriesTitle ?: entry.title else entry.title)

/** De catalogusvorm van een "Verder kijken"-kaart voor het kaartmenu (`VeyraTitleMenuItems`). */
internal fun continueMenuCatalog(entry: WatchProgressEntry): CatalogItem = CatalogItem(
    id = entry.tmdbId?.toInt()?.takeIf { it > 0 } ?: 0,
    kind = if (entry.isEpisode) MediaKind.Series else MediaKind.Movie,
    title = continueDisplayTitle(entry),
    overview = "",
    posterPath = null,
    backdropPath = null,
    year = entry.year?.toString(),
    rating = null,
    imdbId = entry.imdbId,
    posterUrlOverride = entry.posterUrl,
    backdropUrlOverride = entry.backdropUrl,
)

/** Apple's `continueRibbonInfo`: "Verder kijken · <basisregel>" bovenin de hero. */
private fun heroContinueReason(entry: WatchProgressEntry): String {
    val base = if (entry.kind == "episode") {
        entry.episodeCode?.trim()?.takeIf { it.isNotEmpty() } ?: "Aflevering"
    } else {
        "Film"
    }
    val remainingSeconds = (entry.durationSeconds - entry.positionSeconds).coerceAtLeast(0.0)
    val progress = when {
        remainingSeconds > 0 -> "nog ${heroDurationText(remainingSeconds)}"
        entry.remotePercent != null -> "${entry.remotePercent.toInt()}%"
        else -> "${(entry.fraction.coerceIn(0f, 1f) * 100f).toInt()}%"
    }
    return "Verder kijken · $base · $progress"
}

/** Apple's `VeyraDuration.text`: uren en minuten leesbaar ("1 u 12 min", "20 min", "40 s"). */
private fun heroDurationText(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    return when {
        hours > 0 && minutes > 0 -> "$hours u $minutes min"
        hours > 0 -> "$hours u"
        minutes > 0 -> "$minutes min"
        else -> "$total s"
    }
}

/** Apple's `VeyraHeroExtras.nextEpisodeText`: binnen twee maanden gepland, anders `null`. */
private fun heroNextEpisodeReason(airDate: String?): String? {
    if (airDate.isNullOrBlank()) return null
    val date = runCatching { LocalDate.parse(airDate.trim().take(10)) }.getOrNull() ?: return null
    val days = ChronoUnit.DAYS.between(LocalDate.now(), date).toInt()
    return when (days) {
        0 -> "Nieuwe aflevering vandaag"
        1 -> "Nieuwe aflevering morgen"
        in 2..60 -> "Nieuwe aflevering over $days dagen"
        else -> null
    }
}

private sealed interface HomeLoad {
    object Loading : HomeLoad
    data class Ready(
        val spotlight: List<HomeSpotlight>,
        val upcoming: List<HomeUpcomingCard>,
        val collections: List<HomeCollectionCard>,
        /** De rij "Kijklijst" op Home: je bewaarde titels, nieuwste bovenaan (Apple: `VeyraWatchlistSection`). */
        val watchlist: List<CatalogItem> = emptyList(),
        val recommended: List<CatalogItem>,
        /** "Meer zoals <titel>": de laatst bekeken titel uit Verder kijken als zaad (Apple: `moreLikeItems`). */
        val moreLike: List<CatalogItem> = emptyList(),
        val moreLikeTitle: String = "",
        /** De streamingdiensten bovenaan Home (Apple: `VeyraCatalogSource.defaultStreamingEntries`). */
        val providers: List<StreamingProvider> = emptyList(),
        /** "Trending" (Apple: `BentoTile.trending`): TMDB's weektrend, dezelfde lijst als de hero. */
        val trending: List<CatalogItem> = emptyList(),
        /** Clearlogo's voor de Trending-kaarten (Apple: `HeroSpotlightItem.logoURL` in `VeyraDiscoveryFlow`). */
        val trendingLogos: Map<String, String> = emptyMap(),
        /** "Nieuwe films" (Apple: `BentoTile.releasesFilms`, `VeyraTMDBReleases.movies`). */
        val newFilms: List<CatalogItem> = emptyList(),
        /** "Nieuwe series" (Apple: `BentoTile.releasesSeries`, `VeyraTMDBReleases.series`). */
        val newSeries: List<CatalogItem> = emptyList(),
        /** "Omdat je dit keek" (Apple: `BentoTile.smaak`, `VeyraHomeTasteRail`): goed beoordeeld uit het zaad. */
        val taste: List<CatalogItem> = emptyList(),
        val tasteTitle: String = "",
        val tasteSubtitle: String = "",
        /** "Waarom zie ik dit?" per titel van "Aanbevolen voor jou". */
        val recommendedReasons: Map<String, String> = emptyMap(),
        /** Het zaadje van de smaakrij; "Alles bekijken" opent daarvan de vergelijkbaar-pagina. */
        val tasteSeed: CatalogItem? = null,
    ) : HomeLoad
    data class Failed(val message: String) : HomeLoad
}

internal val WideCardWidth = 230.dp

/** "Kaartgrootte" onder Home (Apple: `VeyraNowCardSize.growth`): schaalt de brede Veyra Now-kaarten. */
private val LocalHomeCardScale = staticCompositionLocalOf { 1f }

/**
 * De zijmarge van Home zoals Apple's Now-pagina op de Mac (`VeyraNowScreen.horizontalPadding` +
 * `VeyraHomeDensity.metric(24, regular: 14, compact: 10)`): 14 punten, niet de 36 van de andere
 * pagina's (`VeyraSpacing.page`). De rijtitels, kaarten en herotekst staan daardoor dichter tegen
 * de rand, net als op de Mac.
 */
private val HomePagePadding = 14.dp

@Composable
fun HomeScreen(
    client: TmdbClient,
    onOpenSettings: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onNavigate: (VeyraDestination) -> Unit = {},
    onOpenCollection: (String) -> Unit = {},
    onOpenStreaming: (StreamingProvider) -> Unit = {},
    continueWatching: List<WatchProgressEntry> = emptyList(),
    onContinueWatching: (WatchProgressEntry) -> Unit = {},
    /** Home-instellingen (Apple: Instellingen > Home > Verder kijken & Binnenkort). */
    showContinueWatching: Boolean = true,
    continueWatchingLimit: Int = 20,
    showUpcoming: Boolean = true,
    /** "Enkel favoriete zenders tonen" voor de TV-gids op Home (Apple: `liveFavoritesOnly`). */
    liveFavoritesOnly: Boolean = false,
    /** De Home-indeling (Apple: `VeyraHomeLayoutStore`): volgorde en zichtbaarheid van de rijen. */
    homeLayout: HomeLayout = HomeLayout(),
    /**
     * Slaat een wijziging uit "Rij bewerken…" (Apple: `VeyraRowEditSheet`) op in `HomeLayoutStore`.
     * `null` (een aanroeper zonder opslag, of de tests) laat de knop in het kaartmenu weg.
     */
    onHomeLayoutChange: ((HomeLayout) -> Unit)? = null,
    favorites: SavedTitlesStore? = null,
    watchlist: SavedTitlesStore? = null,
    ratings: TitleRatingsStore? = null,
    history: WatchHistoryStore? = null,
    reminders: NowRemindersStore? = null,
    collections: CollectionsStore? = null,
    /** "Mijn rij" (Apple: `VeyraNowQueue`): titels die je straks wilt kijken, in je eigen volgorde. */
    queue: NowQueueStore? = null,
    /** Titels die je uit Verder kijken verborgen hield (Apple: `VeyraHiddenTitles`). */
    hiddenTitles: HiddenTitlesStore? = null,
    /** Kijkgeheugen: gevolgde series leveren "Binnenkort"-herinneringen (Apple: `VeyraWatchMemory`). */
    watchMemory: WatchMemoryStore? = null,
    version: Int = 0,
    privacy: PrivacyGate? = null,
    /** Je eigen lijst streamingdiensten; zonder eigen lijst de standaardlijst van TMDB. */
    streamingStore: StreamingStore? = null,
    /** "Logo's in wit tonen" (Apple: `VeyraStreamingLogoStyle.whiteKey`) voor de streaminglogo's. */
    streamingLogosWhite: Boolean = false,
    mdbList: MdbListController? = null,
    /** Eigen planken en mappen (`shelves.json`), met TMDB-ontdekking, Trakt en de plankenbibliotheek. */
    shelvesController: ShelvesController? = null,
    traktController: TraktController? = null,
    musicVideos: MusicVideoStore? = null,
    onOpenMusic: () -> Unit = {},
    social: KronixSocialController? = null,
    kronixActive: Boolean = false,
    /** Seizoensmerken per titel ("premiere"/"finale") uit Kronix' rails (`/home`). */
    kronixSeasonMarks: Map<String, String> = emptyMap(),
    /** Kronix' rails: verder kijken en de volgende aflevering (Apple: `KronixHomeRails`). */
    kronixHomeRails: KronixHomeRails = KronixHomeRails(),
    /** Kronix' agenda voor "Binnenkort" (Apple: `KronixClient.calendar`). */
    kronixCalendar: List<KronixCalendarRow> = emptyList(),
    /** De kalender van Trakt (Apple: `TraktHome.upcoming`): komende afleveringen met exacte uitzendtijd. */
    traktCalendar: List<TraktCalendarEntry> = emptyList(),
    /** Je Trakt-beoordelingen op titelniveau (Apple: `TraktStore.shared.ratings`): zware cijfers buiten de lokale geschiedenis zijn zaadje voor de smaakrij. */
    traktRatings: List<TraktTitle> = emptyList(),
    iptvStore: IptvStore? = null,
    iptvRepository: IptvRepository? = null,
    /** Sport op Home (Apple: `SportSection`): de aangezette competities van ESPN. */
    sportsStore: SportsStore? = null,
    sportsClient: EspnSportsClient? = null,
    onOpenSports: () -> Unit = {},
    /** Tik op een livebalkje op Home (Apple: `VeyraHomeLiveMatchCard`, `onPlay(event, .live)`). */
    onPlaySportMatch: ((SportsMatch) -> Unit)? = null,
    /** "Kies zender…" in het menu van een livebalkje (Apple: `VeyraSportWatchMenu`, `onPlay(event, .chooseChannel)`). */
    onChooseSportChannel: ((SportsMatch) -> Unit)? = null,
    /** "Hero tonen op Home" (Apple: `VeyraHomeHeroMetrics.showHeroKey`). */
    showHeroOnHome: Boolean = true,
    /** Hero > "Op je smaak" (Apple: `HeroSpotlightSettings.usesTaste`): elke derde titel uit je smaak. */
    heroUsesTaste: Boolean = true,
    /** Hero > "Alleen onbekeken" (Apple: `HeroSpotlightSettings.unwatchedOnly`): verbergt wat je bekeek. */
    heroUnwatchedOnly: Boolean = false,
    /** Hero > stijl (Apple: `HeroSpotlightStyle`). */
    heroStyle: HeroStyle = HeroStyle.Fullscreen,
    /** Staat de speler open? Dan staat de hero-carrousel stil (Apple: W1477). */
    playerOpen: Boolean = false,
    /** Hero > Bronnen (Apple: `HeroSpotlightSettings.primarySource` / `secondarySource`), als `filmsoort:lijst`. */
    heroPrimarySource: String = HeroSourceDefaults.primary.storageKey,
    heroSecondarySource: String = HeroSourceDefaults.secondary.storageKey,
    /** "Kaartgrootte" (Apple: `VeyraNowCardSize`): schaalt de brede kaarten op Home. */
    homeCardSize: HomeCardSize = HomeCardSize.Normal,
    /** Home > Veyra Now > Kaarten: de schakelaars voor nieuw uitgebracht, smaak, sport en nieuwe zenders. */
    showNowReleases: Boolean = true,
    showNowTaste: Boolean = true,
    showNowSport: Boolean = true,
    showNowNewOnChannels: Boolean = true,
    /** "Volgende uit je rij als kaart tonen" (Apple: `showQueue`): de rij "Mijn rij" op Home. */
    showNowQueue: Boolean = true,
    /** "Mijn avond stopt rond" (Apple: `VeyraNowSettings.bedtimeMinutes`): begrenst de kijktijd waarop de aanbevelingen worden geordend. */
    bedtimeMinutes: Int? = null,
    /** "Meer uit mijn regio" (Apple: `VeyraNowSettings.regional`): nieuwe titels uit je land tussen de aanbevelingen. */
    regional: Boolean = true,
    /** "Mijn regio" (Apple: `VeyraNowSettings.regionCountry`): ISO-landcode van de eigen keuze, `null` = automatisch. */
    regionCountry: String? = null,
    /** "Niet interessant" (Apple: `VeyraNowSettings.dismissedIDs`): weggetikte titels blijven uit de aanbevelingen. */
    nowDismissedIds: List<String> = emptyList(),
    /** "Vandaag niet" (Apple: `VeyraNowSettings.snoozedUntil`): titelsleutel naar epoch-ms waarop de titel terugkomt. */
    nowSnoozedUntil: Map<String, Long> = emptyMap(),
    /** Tik een aanbeveling weg: `snooze = false` is "Niet interessant", `true` is "Vandaag niet". */
    onDismissNow: ((id: String, snooze: Boolean) -> Unit)? = null,
    /** "Interessant" (Apple: `VeyraTasteProfile.recordInterest(true)`): haalt een titel uit de weggetik-lijst. */
    onRestoreNow: ((id: String) -> Unit)? = null,
    /** Alle oordelen uit het kaartmenu op een voorstel; ze stellen de volgorde van de volgende voorstellen bij. */
    onJudge: ((CatalogItem, TitleJudgement) -> Unit)? = null,
    titleFeedback: TitleFeedbackStore? = null,
    /** "Vergelijkbaar" in het kaartmenu (Apple: `VeyraTitleMenuItems`): opent het venster met soortgelijke titels. */
    onOpenSimilar: ((CatalogItem) -> Unit)? = null,
    /** "Ander beeld" in het kaartmenu (Apple: `VeyraTitleMenuItems`): kies een andere achtergrond of poster. */
    onOpenArtwork: ((CatalogItem) -> Unit)? = null,
    /** Na een menuactie op een kaart (verbergen, herinnering, volgen): herlaadt de persoonlijke lijsten. */
    onPersonalChange: () -> Unit = {},
    /**
     * "Verwijderen van kijklijst" in het kaartmenu van de rij Kijklijst (Apple:
     * `VeyraHomeWatchlistSection`). Haalt de titel van de kijklijst en uit Kronix' lijst, en
     * meldt hem af bij Trakt als dat gekoppeld is. `null` laat de knop weg.
     */
    onRemoveFromWatchlist: ((CatalogItem) -> Unit)? = null,
    /** "Nieuw in je gekozen series" (Apple: `VeyraNewVODSeriesRule.chosenKey`): gekozen IPTV-seriecategorieën. */
    chosenIptvSeriesCategories: List<String> = emptyList(),
    /** "Podcasts: verder luisteren" op Home (Apple: `BentoTile.podcasts`). */
    podcasts: PodcastStore? = null,
    onPlayPodcast: (Podcast, PodcastProgress) -> Unit = { _, _ -> },
    /** "IPTV films" en "IPTV series" op Home (Apple: `BentoTile.iptvFilms` / `.iptvSeries`). */
    onOpenIptvFilm: (IptvFilm) -> Unit = {},
    onOpenIptvSeries: (IptvSeries) -> Unit = {},
    onPlayLive: ((PlaybackRequest, LiveZapList?, (Long) -> Unit) -> Unit)? = null,
    onReady: () -> Unit = {},
    /** Trakt gekoppeld (Apple: `TraktStore.shared.isConnected`), voor de leer-melding op een nieuwe Home. */
    traktConnected: Boolean = false,
    /** Gecombineerde kijkstand (geschiedenis + Trakt + Kronix) voor de ✓ en "N te gaan"-badges. */
    watchedKeys: Set<String> = emptySet(),
    /** Hoe vaak een titel al voorbij kwam zonder opening (Apple: `VeyraExposureStore`). */
    exposure: ExposureStore? = null,
    /** Welke manier van zaadjes kiezen werkt (Apple: `VeyraRailLedger`). */
    railLedger: RailLedger? = null,
    /** Bewaarde kijkpatronen (Apple: `VeyraCoWatchStore`), gedeeld met "Wat Veyra onthoudt". */
    coWatch: CoWatchStore? = null,
    /** Kijkprofielen; een kinderprofiel houdt te oude titels uit de voorstellen (W1543). */
    profiles: WatchProfilesStore? = null,
    /** Dezelfde kijkstand met het aantal openstaande afleveringen per serie (Apple: `ContinueItem.episodesLeft`). */
    watchedStatus: WatchedStatusKeys? = null,
) {
    LaunchedEffect(client.hasToken) { if (!client.hasToken) onReady() }
    if (!client.hasToken) {
        Box(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Column(Modifier.widthIn(max = 640.dp)) {
                VeyraSectionTitle("Home", subtitle = "Veyra voor Windows")
                Spacer(Modifier.height(18.dp))
                VeyraEmptyState(
                    title = "Verbind TMDB",
                    message = "De catalogus (films, series en zoeken) leest uit TMDB. Stel in Instellingen je TMDB API Read Access Token in; daarna vult Home zich met wat er nu populair is.",
                ) {
                    VeyraButton("Naar Instellingen", onOpenSettings)
                }
            }
        }
        return
    }

    // Met Kronix als bron komt "Verder kijken" uit Kronix' eigen rails, aangevuld met wat alleen
    // deze pc als onderbroken kent (Apple: `kronixOrLocalContinue` + `withKronixResumePoints`).
    val localContinue = continueWatching
    val mergedContinue = remember(kronixActive, kronixHomeRails, localContinue) {
        if (kronixActive) KronixHomeRule.continueEntries(kronixHomeRails, localContinue) else localContinue
    }
    // "Binnenkort" met Kronix: de agenda van Kronix voor de komende veertien dagen (Apple: `kronixUpcoming`).
    val calendarReminders = remember(kronixActive, kronixCalendar) {
        if (kronixActive) KronixHomeRule.reminders(kronixCalendar) else emptyList()
    }
    val calendarLogos = remember(kronixActive, kronixCalendar) {
        if (kronixActive) KronixHomeRule.calendarLogos(kronixCalendar) else emptyMap()
    }
    var attempt by remember(client) { mutableIntStateOf(0) }
    var state by remember(client) { mutableStateOf<HomeLoad>(HomeLoad.Loading) }
    // Nieuwe series in de eigen gids (de komende 36 uur): bron voor "Meer uit mijn regio", gevuld
    // zodra de programmagids geladen is; een wijziging laat de Home-ronde opnieuw kijken.
    var guidePremieres by remember { mutableStateOf<List<String>>(emptyList()) }
    // Het kijkpatroon (Apple's `VeyraCoWatchStore`): bewaard in `veyra-cowatch.json`, alleen
    // opnieuw opgebouwd als de geschiedenis veranderde. De winkel komt uit de root zodat
    // "Wat Veyra onthoudt" dezelfde stand ziet en hem kan wissen.
    val coWatchStore = coWatch ?: remember { CoWatchStore() }
    // Gekozen MDBList-lijsten als planken (Apple: `MDBListShelfSection`). Alleen met een sleutel;
    // de titels krijgen poster en omschrijving uit TMDB, want MDBList levert zelf geen posters.
    val mdbReady = mdbList?.takeIf { it.hasKey }
    val mdbLists = mdbList?.lists.orEmpty()
    val userShelves = shelvesController?.shelves.orEmpty()
    var shelves by remember(client, mdbList, shelvesController) { mutableStateOf<List<HomeShelf>>(emptyList()) }
    LaunchedEffect(client, mdbReady, mdbLists, userShelves, version, traktController) {
        val custom = userShelves.flatMap { it.leaves }
        // Een MDBList-lijst die al als eigen plank is toegevoegd, staat niet ook nog eens als
        // losse MDBList-plank op Home.
        val claimedMdb = custom.mapNotNull { (it.source as? ShelfSource.Mdb)?.listId }.toSet()
        val mdbShelves = mdbReady?.lists.orEmpty().filter { it.id !in claimedMdb }
        shelves = try {
            coroutineScope {
                val mdbJobs = mdbShelves.map { list ->
                    async {
                        val controller = mdbReady ?: return@async null
                        val entries = runCatching { controller.items(list.id) }.getOrDefault(emptyList())
                        val items = entries.take(12).mapNotNull { entry ->
                            val base = entry.toCatalogItem() ?: return@mapNotNull null
                            client.details(base.kind, base.id) ?: base
                        }
                        HomeShelf(list.id.toString(), list.name, items, "MDBList")
                    }
                }
                val customJobs = custom.map { shelf ->
                    async {
                        val items = ShelfFetcher.items(
                            shelf = shelf,
                            tmdb = client,
                            trakt = traktController,
                            mdbList = mdbList,
                            collections = collections,
                        ).let { list ->
                            val image = shelf.image?.takeIf { it.isNotBlank() }
                            if (image == null) list else list.map { it.copy(posterUrlOverride = image) }
                        }
                        if (items.isEmpty()) null
                        else HomeShelf(shelf.id, shelf.title, items, shelf.source.label.substringBefore(" · "), shelf)
                    }
                }
                (mdbJobs + customJobs).awaitAll().filterNotNull().filter { it.items.isNotEmpty() }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
    }

    val privacyLocked = privacy?.isLocked
    val privacyState = privacy?.store?.state
    // Het clearlogo en de achtergrond voor "Verder kijken"-kaarten die er nog geen beeld bij hebben:
    // van Kronix (als de rails ze gaven) of anders van TMDB (Apple: `enrichArtwork`). Een TMDB-beeld
    // dat de app eerder bewaarde kan de titel erop hebben zitten; dat mag alleen wijken voor een
    // tekstloos beeld van TMDB (Apple: `VeyraTMDBArtwork.bestTextlessBackdrop`).
    var continueArt by remember(client) { mutableStateOf<Map<String, ContinueArt>>(emptyMap()) }
    LaunchedEffect(client, mergedContinue, privacyLocked, privacyState) {
        val visible = PrivacyFilter.visibleProgress(mergedContinue, privacy)
        fun nonTmdbBackdrop(url: String?): String? =
            url?.trim()?.takeIf { it.isNotEmpty() && !TmdbImages.isTmdbUrl(it) }
        val missing = visible.filter { entry ->
            val tmdb = entry.tmdbId ?: 0L
            tmdb > 0 && (
                nonTmdbBackdrop(entry.backdropUrl) == null ||
                    entry.logoUrl == null ||
                    continueDisplayTitle(entry).isEmpty()
                )
        }
        if (missing.isEmpty()) {
            continueArt = emptyMap()
            return@LaunchedEffect
        }
        val resolved = HashMap<String, ContinueArt>()
        for (entry in missing) {
            val kind = if (entry.isEpisode) MediaKind.Series else MediaKind.Movie
            val id = entry.tmdbId!!.toInt()
            val knownTitle = continueDisplayTitle(entry)
            // Alleen de titel uit TMDB als Kronix en de geschiedenis die niet gaven.
            val detail = if (knownTitle.isEmpty()) {
                runCatching { client.details(kind, id) }.getOrNull()
            } else {
                null
            }
            val title = knownTitle.ifEmpty { detail?.title.orEmpty().trim() }
            // Kronix' eigen beeld eerst; anders de tekstloze achtergrond van TMDB.
            val kronixBackdrop = nonTmdbBackdrop(entry.backdropUrl)
            val backdrop = kronixBackdrop ?: client.textlessBackdropPath(kind, id)
                ?.let { TmdbImages.url(it, 780) }
            val logo = ClearLogoStore.cached(kind, id)
                ?: entry.logoUrl
                ?: runCatching { client.logoUrl(kind, id, title) }.getOrNull()
            resolved[entry.contentId] = ContinueArt(
                title = title.takeIf { it.isNotEmpty() },
                backdrop = backdrop,
                logo = logo,
            )
        }
        continueArt = resolved
    }

    // "Mijn rij": de volgorde en inhoud veranderen ter plekke (omhoog, omlaag, weghalen); een
    // eigen teller laat Home opnieuw lezen zonder de rest van het scherm te herladen.
    var queueVersion by remember { mutableIntStateOf(0) }
    val queueEntries = remember(queue, version, queueVersion, privacyLocked, privacyState) {
        val entries = queue?.all().orEmpty()
        val locked = privacy?.isLocked == true
        entries.filter { entry ->
            !(entry.privateEntry && locked) && privacy?.isTitleHidden(entry.title) != true
        }
    }
    // De eigen streaminglijst uit Instellingen → Home: verandert mee met de lijst en het land per dienst.
    val customStreaming = streamingStore?.entries
    LaunchedEffect(client, attempt, version, privacyLocked, privacyState, customStreaming, hiddenTitles, watchMemory, mergedContinue, calendarReminders, traktCalendar, traktRatings, heroUsesTaste, heroUnwatchedOnly, watchedKeys, regionCountry, regional, bedtimeMinutes, exposure, railLedger, guidePremieres, profiles) {
        // Bij een nieuwe ronde (andere Kronix-rails, voortgang of herinneringen) blijft de vorige
        // pagina staan tot de nieuwe klaar is; alleen de eerste keer of na een fout is er een laadscherm.
        if (state !is HomeLoad.Ready) state = HomeLoad.Loading
        state = try {
            val favoriteList = PrivacyFilter.visibleSaved(favorites?.all().orEmpty(), privacy)
            val watchList = PrivacyFilter.visibleSaved(watchlist?.all().orEmpty(), privacy)
            val events = PrivacyFilter.visibleEvents(history?.all().orEmpty(), privacy)
            val ratingMap = ratings?.all().orEmpty()
            // "Voor jou" gebruikt acht zaadjes, verdeeld over films en series (Apple: `VeyraForYou.balanced`).
            // Een verborgen of privé gemarkeerde titel blijft meedoen als zaadje (zijn
            // aanbevelingen zijn gewoon voor jou), maar mag niet als reden genoemd worden
            // ("Omdat je ... keek"; Apple: `VeyraForYou.seedTitle`).
            val isSeedHidden: (com.veyra.windows.data.personal.NowSeed) -> Boolean = { seed ->
                hiddenTitles?.isHidden(seed.tmdbId, seed.isMovie) == true ||
                    privacy?.isTitleMarked(seed.title) == true
            }
            val seeds = ForYouRule.balanced(
                NowLogic.seeds(favoriteList, watchList, events, limit = ForYouRule.SEED_POOL),
                limit = HomeLogic.RECOMMENDED_SEEDS,
            )
            val seen = NowLogic.seenIds(favoriteList, watchList, events)
            val watchSeries = watchList.filter { !it.isMovie && (it.tmdbId ?: 0) > 0 }.take(12)
            val stamp = System.currentTimeMillis()

            // De nabijheid in je eigen kijkpatroon (Apple's `VeyraCoWatch` en `VeyraTasteGraph`): vanuit
            // de zaadjes door de sessies van je kijkgeschiedenis lopen.
            val coWatch = coWatchStore.matrix(CoWatchStore.fingerprint(events)) { CoWatchMatrix.build(events) }
            // Eerst de vorige rij afronden: heb je daar iets van aangezet? Dat antwoord bepaalt welke
            // manier van zaadjes kiezen nu aan de beurt is (Apple's `VeyraRailLedger` + `VeyraRailBandit`).
            railLedger?.settle(
                watched = events.mapNotNull { CoWatchMatrix.titleKey(it.contentId) }.toSet(),
                now = stamp,
            )
            val railStrategy = RailBandit.choice(
                railLedger?.countsSnapshot().orEmpty(),
                seed = RailLedger.rotationBucket(stamp),
            ) ?: RailStrategy.CLUSTERED
            val tasteRatings = ratingMap.mapNotNull { (key, rating) ->
                TitleRatingsStore.contentKey(key)?.let { it to rating.value }
            }.toMap()
            val tasteSignals = TasteSignals.build(events, now = stamp)
            val signalSeeds = TasteSeeds.seeds(
                signals = tasteSignals,
                ratings = tasteRatings,
                strategy = railStrategy,
                coWatch = coWatch,
                traktRatings = traktRatings,
            )
            // Wat je in het kaartmenu van eerdere voorstellen vond (Apple: `VeyraNowBrain.feedbackBias`).
            val judged = titleFeedback?.load() ?: TitleFeedback()
            val tasteAversion = judged.aversion(GenreAversion.fromSignals(tasteSignals))
            fun judgedPenalty(item: CatalogItem): Double =
                judged.penalty(TitleFeedback.key(item), TasteRailRule.genreSlugs(item))
            // Een kinderprofiel houdt te oude titels uit alles wat hieronder als voorstel komt
            // (Apple: `VeyraAgeSuitability` in Voor jou, de smaakrij, de hero en Verras me).
            val suitability = profiles?.let { AgeSuitability.current(it) }
            // Zonder eigen geschiedenis (koud startscherm) blijven de gewone lijsten de bron, zoals voorheen.
            val tasteSeeds = signalSeeds.ifEmpty { seeds }
            // De sfeerwoorden van de zaadjes van de smaakrij (Apple's `textTokens(for: seeds)`).
            val tasteSeedKeys = tasteSeeds.map { it.contentId }.toSet()
            val tasteSeedTokens = tasteSignals
                .filter { it.key in tasteSeedKeys }
                .flatMap { it.tokens }
                .toSet()
            val tasteGraph = TasteGraph.expansion(
                coWatch.edges,
                tasteSeeds.mapNotNull { seed ->
                    CoWatchMatrix.titleKey(seed.contentId)?.let { key -> key to seed.weight }
                }.toMap(),
            )

            coroutineScope {
                val trendingTask = async { client.trending() }
                // De hero haalt zijn eerste en (eventueel) tweede lijst op uit de gekozen bronnen
                // (Apple: `HeroSpotlightSettings.primarySource` / `secondarySource`).
                val primarySource = HeroSource.parse(heroPrimarySource) ?: HeroSourceDefaults.primary
                val secondarySource = HeroSource.parse(heroSecondarySource)
                val heroPrimaryTask = async {
                    runCatching { client.heroSource(primarySource) }.getOrDefault(emptyList())
                }
                val heroSecondaryTask = if (secondarySource != null && secondarySource != primarySource) {
                    async { runCatching { client.heroSource(secondarySource) }.getOrDefault(emptyList()) }
                } else {
                    null
                }
                // "Nieuwe films" en "Nieuwe series" (Apple: `VeyraTMDBReleases`): nieuw uitgebrachte
                // titels van de laatste 45 (film) of 60 (serie) dagen, op populariteit.
                val newFilmsTask = async { client.newReleases(MediaKind.Movie) }
                val newSeriesTask = async { client.newReleases(MediaKind.Series) }
                val providersTask = async {
                    runCatching { customStreaming ?: client.streamingProviders() }.getOrDefault(emptyList())
                }
                // "Meer uit mijn regio" (Apple: `VeyraRegionalSeries`): eigen gids en TVmaze-schema
                // eerst, daarna de TMDB-catalogus van je land; alleen als de schakelaar aan staat.
                val regionalCountry = if (regional) NowRegion.country(regionCountry) else null
                val regionalGuide = guidePremieres
                val regionalTask = regionalCountry?.let { code ->
                    async {
                        val catalogue = runCatching { client.regionalTitles(code) }.getOrDefault(emptyList())
                        val premieres = runCatching {
                            RegionalPremieres.collect(client, code, regionalGuide)
                        }.getOrDefault(emptyList())
                        (premieres + catalogue).distinctBy { it.key }.filter { it.posterPath != null }
                    }
                }
                suspend fun ageFilter(items: List<CatalogItem>): List<CatalogItem> =
                    if (suitability == null) items else suitability.fitting(items, client)

                suspend fun recommendationsOf(seed: com.veyra.windows.data.personal.NowSeed): List<CatalogItem> {
                    val items = runCatching {
                        client.recommendations(seed.kind, seed.tmdbId.toInt())
                    }.getOrDefault(emptyList())
                    return ageFilter(
                        PrivacyFilter.visibleCatalog(items, privacy)
                            .let { NowLogic.filterUnseen(it, seen) },
                    )
                }
                val tasteTasks = seeds.map { seed ->
                    async { recommendationsOf(seed) }
                }
                // De smaakrij haalt zijn aanbevelingen bij de gewogen zaadjes van de gekozen strategie;
                // vallen die samen met de gewone zaadjes, dan is het dezelfde ronde.
                val railTasks = if (tasteSeeds.map { it.contentId } == seeds.map { it.contentId }) {
                    tasteTasks
                } else {
                    tasteSeeds.map { seed -> async { recommendationsOf(seed) } }
                }
                // Gevolgde series uit het kijkgeheugen die niet al in de kijklijst staan, doen mee aan Binnenkort.
                val followedSeries = watchMemory?.pinnedSeries().orEmpty()
                    .filter { entry -> watchList.none { it.tmdbId == entry.tmdbId } }
                    .map { it.toSavedTitle() }
                val airingTasks = (watchSeries + followedSeries).map { saved ->
                    async {
                        val airing = runCatching { client.seriesAiring(saved.tmdbId!!.toInt()) }.getOrNull()
                        NowLogic.reminderFromAiring(saved, airing, stamp)
                    }
                }

                // "Aanbevolen voor jou" (Apple: één rij, `voorJouItems`): de aanbevelingen van alle
                // smaakzaden samengevoegd, dubbels eruit, en titels die in je resterende kijktijd
                // passen eerst (Apple: `VeyraNowBrain.fitBoost` met "Mijn avond stopt rond").
                val tasteBySeed = tasteTasks.awaitAll()
                val railBySeed = railTasks.awaitAll()
                // Films en series om en om (Apple: `VeyraSimilarPicksRule.selectMixed`): eerst
                // samen afkappen gaf een rij van alleen series zodra de sterkste titels series waren.
                val generalRecommended = ForYouRule.mixed(
                    ViewingWindow.orderByFit(
                        tasteBySeed.flatten().distinctBy { it.key },
                        LocalDateTime.now(),
                        bedtimeMinutes,
                        penalty = { item -> (exposure?.penalty(ExposureKeys.of(item)) ?: 0.0) + judgedPenalty(item) },
                    ),
                    limit = HomeLogic.RECOMMENDED_LIMIT,
                )
                // "Meer uit mijn regio" (Apple: `VeyraRegionalSeries.picks` + `VeyraRegionalRule.weave`):
                // nieuwe titels uit je eigen land, goed genoeg en nog niet gezien, weven tussen de gewone.
                val regionalItems = ageFilter(
                    regionalTask?.await().orEmpty()
                        .let { PrivacyFilter.visibleCatalog(it, privacy) }
                        .let { NowLogic.filterUnseen(it, seen) }
                        .distinctBy { it.key },
                )
                val regionalPicks = NowRegionalRule.select(
                    regionalItems.map { NowRegionalRule.Entry(it.key, it.rating ?: 0.0, seen = false) },
                )
                val byKey = (generalRecommended + regionalItems).associateBy { it.key }
                val recommended = NowRegionalRule.weave(
                    general = generalRecommended.map { it.key },
                    regional = regionalPicks,
                    limit = HomeLogic.RECOMMENDED_LIMIT,
                ).mapNotNull { byKey[it] }
                val recommendedReasons = buildMap<String, String> {
                    seeds.zip(tasteBySeed).forEach { (seed, pool) ->
                        if (!isSeedHidden(seed) && seed.title.isNotBlank()) {
                            pool.forEach { putIfAbsent(it.key, NowLogic.becauseLabel(seed.title)) }
                        }
                    }
                    regionalItems.forEach { putIfAbsent(it.key, "Nieuw uit je eigen land, en goed beoordeeld") }
                }
                val derived = airingTasks.awaitAll().filterNotNull()

                // "Meer zoals <titel>" (Apple: `moreLikeSeed` in `VeyraHomeGroups.swift`): de laatst
                // bekeken titel uit "Verder kijken" met een TMDB-id; alles wat je al kent (favorieten,
                // kijklijst, geschiedenis), nog aan het kijken bent of al bij "Aanbevolen voor jou" staat,
                // gaat eruit.
                val visibleContinue = PrivacyFilter.visibleProgress(mergedContinue, privacy)
                    .filterNot { hiddenTitles?.isHidden(it.tmdbId, !it.isEpisode) == true }
                // Een ruwe TMDB-sleutel ("tmdb:tv:123") is geen titel om "Meer zoals ..." mee te vullen.
                val moreLikeSeed = visibleContinue
                    .filter { (it.tmdbId ?: 0) > 0 && continueDisplayTitle(it).isNotEmpty() }
                    .maxByOrNull { it.updatedAt }
                val moreLikeSeedTitle = moreLikeSeed?.let { continueDisplayTitle(it) }.orEmpty()
                val watching = visibleContinue.mapNotNull { it.contentId.takeIf { id -> id.isNotBlank() } }.toSet()
                val moreLike = moreLikeSeed?.tmdbId?.takeIf { it > 0 }?.let { seedId ->
                    val seedKind = if (moreLikeSeed.isEpisode) MediaKind.Series else MediaKind.Movie
                    val similar = runCatching {
                        client.similar(seedKind, seedId.toInt())
                    }.getOrDefault(emptyList())
                    val recommendedKeys = recommended.map { TitleKey.of(it) }.toSet()
                    val blocked = seen + watching
                    ageFilter(
                        PrivacyFilter.visibleCatalog(similar, privacy)
                            .filterNot { NowLogic.isSeen(it, blocked) }
                            .filterNot { TitleKey.of(it) in recommendedKeys }
                            .distinctBy { it.key },
                    ).take(HomeLogic.RECOMMENDED_LIMIT)
                }.orEmpty()

                // "Omdat je dit keek" (Apple: `BentoTile.smaak`, `VeyraHomeTasteRail`): de
                // aanbevelingen van het zwaarste zaadje (je laatst bekeken titel), kwaliteit eerst
                // (hoge beoordeling bovenop), zonder wat je al kent of kijkt.
                val tasteSeed = tasteSeeds.firstOrNull()
                // De aanbevelingen van alle zaadjes samen (Apple's `VeyraRecommendationService.pool`):
                // een titel die meerdere zaadjes aanraden weegt zwaarder dan eentje die bij één zaadje hoort.
                val tastePool = railBySeed.flatten().distinctBy { it.key }
                val tasteSeedCounts = HashMap<String, Int>()
                for (pool in railBySeed) {
                    for (item in pool) {
                        tasteSeedCounts[item.key] = (tasteSeedCounts[item.key] ?: 0) + 1
                    }
                }
                val listedGenres = NowLogic.genreWeights(
                    favoriteList, watchList, ratingMap, TasteChoices.genres,
                )
                val tasteWeightedGenres = if (judged.genres.isEmpty()) {
                    listedGenres
                } else {
                    judged.adjusted(listedGenres.toMap()).entries
                        .filter { it.value > 0.0 }
                        .sortedByDescending { it.value }
                        .map { it.key to it.value }
                }
                val tasteProfileGenres = tasteWeightedGenres.map { it.first }.take(2)
                // Wat je op dit moment van de week kijkt (Apple's `VeyraDaypartTaste`): een
                // dagdeel past de genres die je daar vaker of juist nooit kiest tot ±15% aan.
                val daypartTasteWeights = DaypartTaste.adjusted(
                    tasteWeightedGenres.toMap(),
                    DaypartTaste.multipliers(
                        DaypartTaste.examples(events),
                        DaypartTaste.bucket(stamp),
                    ),
                )
                val tasteRegion = tasteProfileGenres.firstOrNull()
                    ?.let { NowLogic.tasteRegionCountries(favoriteList, watchList, ratingMap, it, events, stamp) }
                    .orEmpty()
                // Wat je al een onvoldoende gaf (4 of lager) en wat je weg tikte ("Niet interessant"
                // of "Vandaag niet") gaat vóór het rangschikken uit de pool, zoals bij Apple; anders
                // valt er na de selectie een gat in de rij in plaats van een volgende titel.
                val tasteExcluded = HashSet<String>()
                tasteRatings.forEach { (key, value) -> if (value <= 4) tasteExcluded.add(key) }
                for (item in tastePool + regionalItems) {
                    if (judged.isRejected(TitleFeedback.key(item)) ||
                        NowDismissals.isHidden(nowDismissedIds, nowSnoozedUntil, NowDismissals.id(item), stamp)
                    ) {
                        tasteExcluded.add(TasteRailRule.graphKey(item))
                    }
                }
                val tasteLanguage = NowLogic.preferredLanguage(favoriteList, watchList, ratingMap, events, stamp)
                val tasteRanked = if (tasteSeed != null && tastePool.isNotEmpty()) {
                    TasteRailRule.rank(
                        items = tastePool,
                        weights = daypartTasteWeights,
                        region = tasteRegion,
                        seedCounts = tasteSeedCounts,
                        exposurePenalty = { item -> (exposure?.penalty(ExposureKeys.of(item)) ?: 0.0) + judgedPenalty(item) },
                        graphRanks = tasteGraph,
                        limit = HomeLogic.TASTE_LIMIT,
                        excluding = tasteExcluded,
                        preferredLanguage = tasteLanguage,
                        aversion = tasteAversion,
                        seedTokens = tasteSeedTokens,
                    )
                } else {
                    emptyList()
                }
                // De kop van de rij blijft staan, de staart wisselt per tijdvak van vier uur en
                // uitgeputte titels zakken naar de staart (Apple's `rotatingSelection`).
                val tasteBase = TasteRailRule.rotatingSelection(
                    ranked = tasteRanked,
                    limit = HomeLogic.TASTE_LIMIT,
                    bucket = RailLedger.rotationBucket(stamp),
                    stale = exposure?.current?.stale(stamp).orEmpty(),
                )
                // Meer uit je eigen regio: nieuwe titels uit je land en van je zenders komen op elke
                // derde plek van de smaakrij tussen de gewone aanbevelingen (Apple's
                // `VeyraRegionalRule.weave`, net als bij "Voor jou").
                val regionalTaste = regionalPicks
                    .mapNotNull { byKey[it] }
                    .filterNot { TasteRailRule.graphKey(it) in tasteExcluded }
                val taste = if (regionalTaste.isEmpty()) {
                    tasteBase
                } else {
                    val tasteByKey = (tasteBase + regionalTaste).associateBy { it.key }
                    NowRegionalRule.weave(
                        general = tasteBase.map { it.key },
                        regional = regionalTaste.map { it.key },
                        limit = HomeLogic.TASTE_LIMIT,
                    ).mapNotNull { tasteByKey[it] }
                }
                // Onthoud wat deze rij voorstelde, met de strategie erbij: de volgende verversing
                // meet of je er iets van hebt aangezet (Apple's `VeyraRailLedger.record`).
                if (taste.isNotEmpty()) {
                    railLedger?.record(
                        strategy = railStrategy,
                        ids = taste.map { TasteRailRule.graphKey(it) },
                        now = stamp,
                    )
                }
                val tasteTitle = tasteSeed
                    ?.takeUnless(isSeedHidden)
                    ?.title
                    ?.takeIf { it.isNotBlank() }
                    ?.let { "Omdat je $it keek" }
                    .orEmpty()
                // Apple's `VeyraHomeTasteRailSection`: "Alles bekijken" opent de vergelijkbaar-pagina van
                // precies het zaadje (de titel die je het meest en recentst keek).
                val tasteSeedItem = tasteSeed?.takeUnless(isSeedHidden)?.let { seed ->
                    CatalogItem(
                        id = seed.tmdbId.toInt(),
                        kind = if (seed.isMovie) MediaKind.Movie else MediaKind.Series,
                        title = seed.title,
                        overview = "",
                        posterPath = null,
                        backdropPath = null,
                        year = null,
                        rating = null,
                    )
                }
                // Apple's `VeyraTasteRail.railReason`: de sterkste genres uit je smaakprofiel, niet het
                // genre van het zaadje of van de aanbevolen titels zelf, plus de herkomstregio van het
                // sterkste genre (Apple's `originCountries(forGenre:)`, uit je taalverdeling per genre).
                val tasteSubtitle = tasteSeed
                    ?.takeUnless(isSeedHidden)
                    ?.let { HomeLogic.tasteRailReason(tasteProfileGenres, tasteRegion) }
                    .orEmpty()

                // De hero-wissel bovenaan (Apple: `spotlight` uit de trending-lijst), met per titel
                // het opgezochte clearlogo en de genrenamen.
                val trending = ageFilter(PrivacyFilter.visibleCatalog(trendingTask.await(), privacy))
                // Hero-instellingen (Apple: `HeroSpotlightSettings`): "Alleen onbekeken" haalt
                // bekeken titels weg, "Op je smaak" mengt elke derde titel uit de smaaklijst.
                val heroFirst = ageFilter(PrivacyFilter.visibleCatalog(heroPrimaryTask.await(), privacy))
                val heroSecond = heroSecondaryTask?.let { ageFilter(PrivacyFilter.visibleCatalog(it.await(), privacy)) }.orEmpty()
                val heroMixed = if (heroFirst.isEmpty()) trending else HeroSourceMix.alternate(heroFirst, heroSecond)
                val heroPrimary = HomeLogic.spotlight(heroMixed).let { items ->
                    if (heroUnwatchedOnly) items.filter { it.watchedState(watchedKeys) != WatchedState.Watched } else items
                }
                val heroTaste = if (heroUsesTaste) {
                    taste.filter { it.watchedState(watchedKeys) != WatchedState.Watched }
                } else {
                    emptyList()
                }
                val spotlight = HomeLogic.heroMix(heroPrimary, heroTaste).map { item ->
                    async {
                        val logo = ClearLogoStore.cached(item.kind, item.id)
                            ?: runCatching { client.logoUrl(item.kind, item.id, item.title) }.getOrNull()
                        // Het logo meteen in het geheugen laden, zodat de hero op het eerste beeld al
                        // het clearlogo toont en niet eerst een leeg vak (of de titel als terugval).
                        if (logo != null) runCatching { ImageStore.load(logo) }
                        // Apple's `cinematicContent`: de redenregel ("Verder kijken · …" als deze titel in
                        // "Verder kijken" staat, anders "Nieuwe aflevering over N dagen" uit TMDB's
                        // `next_episode_to_air` voor een serie).
                        val continueMatch = visibleContinue.firstOrNull { entry ->
                            entry.tmdbId == item.id.toLong() &&
                                (entry.kind == "episode") == (item.kind == MediaKind.Series)
                        }
                        val reason = if (continueMatch != null) {
                            heroContinueReason(continueMatch)
                        } else if (item.kind == MediaKind.Series && item.id > 0) {
                            val next = runCatching { client.seriesAiring(item.id) }.getOrNull()?.nextEpisode
                            heroNextEpisodeReason(next?.airDate)
                        } else {
                            null
                        }
                        HomeSpotlight(
                            item = item,
                            logoUrl = logo,
                            genre = HomeLogic.genreLabel(item.kind, item.genreIds),
                            reason = reason,
                        )
                    }
                }.awaitAll()

                // Clearlogo's voor "Trending" (Apple: `VeyraDiscoveryFlow` toont op de grote kaart het
                // clearlogo met een regel jaar, soort en genre). Wat de hero al ophaalde wordt hergebruikt;
                // de rest komt uit de clearlogo-cache of wordt bij TMDB opgevraagd.
                val trendingShown = trending.distinctBy { it.key }.take(18)
                val heroLogos = spotlight.mapNotNull { spot ->
                    spot.logoUrl?.let { spot.item.key to it }
                }.toMap()
                val trendingLogos = trendingShown.map { item ->
                    async {
                        val logo = heroLogos[item.key]
                            ?: ClearLogoStore.cached(item.kind, item.id)
                            ?: runCatching { client.logoUrl(item.kind, item.id, item.title) }.getOrNull()
                        if (logo != null) item.key to logo else null
                    }
                }.awaitAll().filterNotNull().toMap()

                val storedReminders = PrivacyFilter.visibleReminders(reminders?.all().orEmpty(), privacy)
                    .filterNot { hiddenTitles?.isHidden(it.tmdbId, it.isMovie) == true }
                // Trakt's kalender kent als enige het exacte uitzendtijdstip (Apple: `TraktHome.upcoming`):
                // die gaat vóór de datum-only herinneringen van Kronix en TMDB, en vult een bewaarde
                // herinnering zonder uur aan.
                val traktReminders = NowLogic.remindersFromCalendar(traktCalendar, stamp)
                val merged = HomeLogic.mergeReminders(storedReminders, traktReminders + calendarReminders + derived)
                val upcomingEntries = HomeLogic.upcoming(merged, LocalDate.now())
                    .filterNot { hiddenTitles?.isHidden(it.reminder.tmdbId, it.reminder.isMovie) == true }
                val upcomingCards = upcomingEntries.map { entry ->
                    async {
                        val reminder = entry.reminder
                        val kind = if (reminder.isMovie) MediaKind.Movie else MediaKind.Series
                        val tmdbId = reminder.tmdbId?.toInt()?.takeIf { it > 0 }
                        // Kronix' eigen agenda-beeld eerst; anders TMDB's tekstloze achtergrond.
                        // Een TMDB-achtergrond via `details` kan de titel erop hebben (Apple: `bestTextlessBackdrop`).
                        val kronixArt = reminder.posterUrl
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() && !TmdbImages.isTmdbUrl(it) }
                        val textless = if (kronixArt == null) {
                            tmdbId?.let { id ->
                                client.textlessBackdropPath(kind, id)?.let { TmdbImages.url(it, 780) }
                            }
                        } else {
                            null
                        }
                        val art = tmdbId?.let { id ->
                            ArtworkOverrides.url(kind, id, ArtworkType.Card, 780)
                                ?: ArtworkOverrides.url(kind, id, ArtworkType.Backdrop, 780)
                        } ?: kronixArt ?: textless
                        HomeUpcomingCard(
                            entry = entry,
                            artUrl = art,
                            logoUrl = if (art == null) {
                                tmdbId?.let { id -> ClearLogoStore.cached(kind, id) }
                                    ?: calendarLogos[reminder.titleKey]
                                    ?: tmdbId?.let { id ->
                                        runCatching { client.logoUrl(kind, id, reminder.title) }.getOrNull()
                                    }
                            } else {
                                null
                            },
                        )
                    }
                }.awaitAll()

                val visibleCollections = collections?.all().orEmpty()
                    .filterNot { privacy?.isCollectionHidden(it.id) == true }
                    .sortedByDescending { it.updatedAt }
                    .take(HomeLogic.COLLECTION_LIMIT)
                val collectionCards = visibleCollections.map { collection ->
                    async {
                        val first = collection.orderedItems.firstOrNull { (it.tmdbId ?: 0) > 0 }
                        val baseKind = first?.let { item -> if (item.kind == MediaKind.Movie) MediaKind.Movie else MediaKind.Series }
                        val derivedArt = if (first != null && baseKind != null) {
                            client.textlessBackdropPath(baseKind, first.tmdbId!!.toInt())
                                ?.let { TmdbImages.url(it, 780) }
                        } else {
                            null
                        }
                        HomeCollectionCard(
                            id = collection.id,
                            name = collection.name,
                            count = collection.orderedItems.size,
                            artUrl = collection.artworkUrl?.takeIf { it.isNotBlank() }
                                ?: collection.items.firstOrNull()?.backdropUrl?.takeIf { it.isNotBlank() }
                                ?: derivedArt
                                ?: collection.orderedItems.firstOrNull()?.posterUrl,
                            items = collection.orderedItems,
                        )
                    }
                }.awaitAll()

                val newFilms = ageFilter(PrivacyFilter.visibleCatalog(newFilmsTask.await(), privacy))
                val newSeries = ageFilter(PrivacyFilter.visibleCatalog(newSeriesTask.await(), privacy))
                HomeLoad.Ready(
                    spotlight = spotlight,
                    upcoming = upcomingCards,
                    collections = collectionCards,
                    watchlist = watchList.take(HomeLogic.WATCHLIST_LIMIT).map { it.toCatalogItem() },
                    recommended = recommended,
                    moreLike = moreLike,
                    moreLikeTitle = moreLikeSeedTitle,
                    providers = providersTask.await(),
                    trending = trendingShown,
                    trendingLogos = trendingLogos,
                    newFilms = newFilms,
                    newSeries = newSeries,
                    taste = taste,
                    tasteTitle = tasteTitle,
                    tasteSubtitle = tasteSubtitle,
                    recommendedReasons = recommendedReasons,
                    tasteSeed = tasteSeedItem,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            HomeLoad.Failed(error.message ?: "De catalogus kon niet worden geladen.")
        }
    }
    LaunchedEffect(state) { if (state !is HomeLoad.Loading) onReady() }

    // "Nieuw op je zenders" en "Nieuw afgelopen 2 weken" (Apple: `VeyraNewOnChannelsRule` +
    // `nowScreenHomeGroups`): nieuwe series en seizoenen op de favoriete live-zenders, uit de eigen
    // programmagids. Alleen met IPTV-favorieten; zonder favorieten of providers blijven de rijen weg.
    val favoriteChannels = iptvStore?.state?.favoriteChannelIds.orEmpty()
    val hiddenChannelIds = iptvStore?.state?.hiddenChannelIds.orEmpty().toSet()
    val channelNamesOverride = iptvStore?.state?.channelNames.orEmpty()
    val channelLogosOverride = iptvStore?.state?.channelLogos.orEmpty()
    val iptvProvidersKey = iptvStore?.state?.providers.orEmpty()
        .filter { it.enabled }
        .joinToString("|") { "${it.id}:${it.name}:${it.playlistUrl}:${it.serverUrl}:${it.guideUrl}:${it.backupPlaylistUrl}" }
    var newOnChannels by remember { mutableStateOf<List<HomeNewOnChannelsCard>>(emptyList()) }
    LaunchedEffect(iptvStore, iptvRepository, favoriteChannels, hiddenChannelIds, channelNamesOverride, channelLogosOverride, iptvProvidersKey, privacyLocked, privacyState, regional) {
        val store = iptvStore
        val repository = iptvRepository
        val favorites = favoriteChannels.toSet()
        if (store == null || repository == null || (favorites.isEmpty() && !regional)) {
            newOnChannels = emptyList()
            guidePremieres = emptyList()
            return@LaunchedEffect
        }
        while (true) {
            val seenGuide = repository.guideVersion.value
            val providers = PrivacyFilter.visibleProviders(store.state.providers.filter { it.enabled }, privacy)
            if (providers.isEmpty()) {
                newOnChannels = emptyList()
                guidePremieres = emptyList()
            } else {
                try {
                    val at = System.currentTimeMillis()
                    // Voor "Meer uit mijn regio" tellen alle zichtbare zenders; anders alleen de
                    // favorieten die de rijen "Nieuw op je zenders" nodig hebben.
                    val loadedChannels = withContext(Dispatchers.IO) {
                        val load = repository.allChannels(providers, now = at)
                        PrivacyFilter.visibleChannels(load.channels, privacy)
                            .filter { it.id !in hiddenChannelIds && (it.id in favorites || regional) }
                    }
                    if (loadedChannels.isEmpty()) {
                        newOnChannels = emptyList()
                        guidePremieres = emptyList()
                    } else {
                        val channels = loadedChannels.map { IptvChannelOverrides.apply(it, store.state) }
                        val priority = loadedChannels.flatMapTo(LinkedHashSet()) { channel ->
                            buildSet {
                                channel.tvgId?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }?.let { add(it) }
                                addAll(IptvRepository.channelGuideKeys(channel))
                            }
                        }
                        val guide = withContext(Dispatchers.IO) {
                            repository.guide(providers, loadedChannels, now = at, priority = priority)
                        }.programmes
                        val lineup = channels.map { channel -> channel to guide[channel.id].orEmpty() }
                        guidePremieres = if (regional) {
                            RegionalPremieres.guideTitles(lineup, at)
                        } else {
                            emptyList()
                        }
                        val favoriteLineup = lineup.filter { (channel, _) -> channel.id in favorites }
                        val found = NewOnChannelsRule.items(favoriteLineup, at)
                        // Op id opzoeken in plaats van voor elke vondst de hele zenderlijst aflopen
                        // (Apple's `VeyraEPGStore.visibleChannel(id:)`, 27 december 2026).
                        val channelIndex = IptvChannelIndex(channels)
                        newOnChannels = found.mapNotNull { programme ->
                            val channel = channelIndex.channel(programme.channelId) ?: return@mapNotNull null
                            HomeNewOnChannelsCard(programme, channel, guide[channel.id].orEmpty())
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Een netwerkstoring zegt niets: laat staan wat er al stond (Apple laat de bewaarde lijst ook staan).
                }
            }
            // Vijf minuten, of eerder als er een nieuwe gids binnen is.
            withTimeoutOrNull(5 * 60_000L) { repository.guideVersion.first { it != seenGuide } }
        }
    }

    // De TV-gids op Home (Apple: `VeyraHomeTVGuide`): de laatst bekeken zenders, elk met het
    // huidige programma en de rest van de uitzenddag (tot 06:00 de volgende ochtend). Alleen
    // met recente zenders en ingeschakelde IPTV-providers; de volgorde is die van het laatst
    // gekeken en de eerste vier blijven staan.
    // "Enkel favoriete zenders tonen" (Apple's Live TV-instelling in Indeling): dan telt alleen een
    // favoriete zender mee; zonder favorieten blijft de rij leeg zoals Apple's "Live nu".
    val allRecentChannels = iptvStore?.state?.recentChannelIds.orEmpty()
    val recentChannels = remember(allRecentChannels, favoriteChannels, liveFavoritesOnly, hiddenChannelIds) {
        allRecentChannels
            .filter { (!liveFavoritesOnly || it in favoriteChannels) && it !in hiddenChannelIds }
            .take(HomeGuideLogic.CHANNEL_LIMIT)
    }
    var guideRows by remember { mutableStateOf<List<HomeGuideRow>>(emptyList()) }
    LaunchedEffect(iptvStore, iptvRepository, recentChannels, hiddenChannelIds, channelNamesOverride, channelLogosOverride, iptvProvidersKey, privacyLocked, privacyState) {
        val store = iptvStore
        val repository = iptvRepository
        if (store == null || repository == null || recentChannels.isEmpty()) {
            guideRows = emptyList()
            return@LaunchedEffect
        }
        while (true) {
            val seenGuide = repository.guideVersion.value
            val providers = PrivacyFilter.visibleProviders(store.state.providers.filter { it.enabled }, privacy)
            if (providers.isEmpty()) {
                guideRows = emptyList()
            } else {
                try {
                    val at = System.currentTimeMillis()
                    val channels = withContext(Dispatchers.IO) {
                        PrivacyFilter.visibleChannels(repository.allChannels(providers, now = at).channels, privacy)
                    }
                    val channelIndex = IptvChannelIndex(channels)
                    val wanted = recentChannels.mapNotNull { id -> channelIndex.channel(id) }
                        .take(HomeGuideLogic.CHANNEL_LIMIT)
                    if (wanted.isEmpty()) {
                        guideRows = emptyList()
                    } else {
                        // De favorieten horen bij de voorrang: deze vraag is vaak de eerste, en een grote gids
                        // past niet helemaal.
                        val priority = (wanted + channels.filter { it.id in favoriteChannels }).flatMapTo(LinkedHashSet()) { channel ->
                            buildSet {
                                channel.tvgId?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }?.let { add(it) }
                                addAll(IptvRepository.channelGuideKeys(channel))
                            }
                        }
                        val guide = withContext(Dispatchers.IO) {
                            repository.guide(providers, wanted, now = at, priority = priority)
                        }.programmes
                        guideRows = wanted.map { channel ->
                            HomeGuideRow(IptvChannelOverrides.apply(channel, store.state), guide[channel.id].orEmpty())
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Een netwerkstoring zegt niets: laat staan wat er al stond.
                }
            }
            // Vijf minuten, of eerder als er een nieuwe gids binnen is.
            withTimeoutOrNull(5 * 60_000L) { repository.guideVersion.first { it != seenGuide } }
        }
    }

    // Sport op Home (Apple: `SportSection`): de wedstrijden van de aangezette competities uit
    // hetzelfde venster als de Sport-pagina (vier uur terug tot 21 dagen vooruit), elke vijf
    // minuten bijgewerkt en de klok elke minuut.
    var sportMatches by remember { mutableStateOf<List<SportsMatch>>(emptyList()) }
    var sportNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val sportsState = sportsStore?.state
    val sportsEnabledLeagues = remember(sportsState?.enabledCategories, sportsState?.enabledLeagueIds) {
        sportsStore?.enabledLeagues().orEmpty()
    }
    val sportsEnabledKey = remember(sportsEnabledLeagues) { sportsEnabledLeagues.joinToString(",") { it.id } }
    LaunchedEffect(sportsStore, sportsClient, sportsEnabledKey) {
        val store = sportsStore
        val client = sportsClient
        val leagues = sportsEnabledLeagues
        if (store == null || client == null || leagues.isEmpty()) {
            sportMatches = emptyList()
            return@LaunchedEffect
        }
        while (true) {
            val from = System.currentTimeMillis() - 4 * 3600_000L
            val to = System.currentTimeMillis() + 21 * 24 * 3600_000L
            val results = coroutineScope {
                leagues.map { league ->
                    async { league.id to runCatching { client.scoreboardRange(league, from, to) }.getOrNull() }
                }.awaitAll()
            }
            var next = sportMatches.filter { match -> leagues.any { it.id == match.league.id } }
            for ((leagueId, fresh) in results) {
                val kept = sportMatches.filter { it.league.id == leagueId }
                val replacement = fresh ?: kept
                next = next.filterNot { it.league.id == leagueId } + replacement
            }
            sportMatches = next
                .filter { store.isLeagueEnabled(it.league.id) }
                .distinctBy { it.id }
                .sortedWith(compareBy<SportsMatch> { it.date }.thenBy { it.id })
            // Een wedstrijd van je favoriete team die nu loopt ververst elke minuut; anders elke vijf.
            delay(HomeLiveMatches.refreshIntervalMs(sportMatches, store.favoriteIds(), System.currentTimeMillis()))
        }
    }
    LaunchedEffect(sportsStore) {
        while (true) {
            delay(60_000L)
            sportNow = System.currentTimeMillis()
        }
    }

    // "Podcasts: verder luisteren" (Apple: `BentoTile.podcasts`): afleveringen waarin je nog
    // bezig bent, uit `podcasts.json` van dit toestel; de kaart speelt de aflevering in de
    // podcastspeler (dezelfde als op de Podcasts-pagina).
    val podcastLibrary = podcasts?.state?.collectAsState()?.value
    val podcastContinue = remember(podcastLibrary) {
        val library = podcastLibrary ?: return@remember emptyList<Pair<Podcast, PodcastProgress>>()
        library.continueListening.take(8).mapNotNull { progress ->
            library.podcast(progress.feedId)?.let { podcast -> podcast to progress }
        }
    }
    // "Podcasts: nieuwe afleveringen" (Apple: `BentoTile.podcastsNieuw`, `VeyraPodcastsHomeRow(showsNew:)`):
    // wat de laatste twee weken bij je podcasts verscheen en je nog niet beluisterde. De feeds worden
    // bijgewerkt zoals Apple's `startRefreshNew`, zonder instellen: één keer per ronde, de winkel
    // onthoudt hoe lang dat geleden is.
    LaunchedEffect(podcasts, podcastLibrary?.podcasts?.size) {
        if (podcasts != null && !podcastLibrary?.podcasts.isNullOrEmpty()) {
            runCatching { podcasts.refreshNew() }
        }
    }
    val podcastNew = remember(podcastLibrary) {
        val library = podcastLibrary ?: return@remember emptyList<Pair<Podcast, PodcastProgress>>()
        library.fresh.take(12).mapNotNull { entry ->
            val podcast = library.podcast(entry.feedId) ?: return@mapNotNull null
            val progress = library.progress(entry.feedId, entry.episode.id) ?: PodcastProgress(
                feedId = entry.feedId,
                episode = entry.episode,
                position = 0,
                duration = entry.episode.duration ?: 0,
                completed = false,
                updatedAt = entry.episode.published ?: System.currentTimeMillis(),
            )
            podcast to progress
        }
    }
    // "IPTV films" en "IPTV series" (Apple: `BentoTile.iptvFilms` / `.iptvSeries`,
    // `VeyraIPTVNewSource`): de nieuw toegevoegde films en series van de ingeschakelde
    // Xtream-providers, de laatst toegevoegde eerst, zonder verborgen categorieën. Een tik
    // opent de bronzoeker voor die titel.
    val iptvStateValue = iptvStore?.state
    val iptvProviders = iptvStateValue?.providers.orEmpty()
    val iptvHiddenFilms = iptvStateValue?.hiddenFilmCategories.orEmpty().toSet()
    val iptvHiddenSeries = iptvStateValue?.hiddenSeriesCategories.orEmpty().toSet()
    val iptvKey = remember(iptvProviders, iptvHiddenFilms, iptvHiddenSeries) {
        iptvProviders.joinToString("|") { "${it.id}:${it.kind}:${it.enabled}:${it.serverUrl}:${it.username}:${it.playlistUrl}" } +
            "#" + iptvHiddenFilms.sorted().joinToString(",") + "#" + iptvHiddenSeries.sorted().joinToString(",")
    }
    var iptvRecentFilms by remember { mutableStateOf<List<IptvFilm>>(emptyList()) }
    var iptvRecentSeries by remember { mutableStateOf<List<IptvSeries>>(emptyList()) }
    // "Nieuw in je gekozen series" (Apple: `VeyraNewVODSeriesRow`): alleen de series uit de
    // seriecategorieën die je onder Home > Veyra Now koos, uit de afgelopen twee weken.
    val iptvChosenKey = remember(iptvProviders, iptvHiddenSeries, chosenIptvSeriesCategories) {
        iptvProviders.joinToString("|") { "${it.id}:${it.kind}:${it.enabled}:${it.serverUrl}:${it.username}:${it.playlistUrl}" } +
            "#" + iptvHiddenSeries.sorted().joinToString(",") +
            "#" + chosenIptvSeriesCategories.orEmpty().sorted().joinToString(",")
    }
    var iptvChosenSeries by remember { mutableStateOf<List<IptvSeries>>(emptyList()) }
    LaunchedEffect(iptvKey) {
        val xtream = iptvProviders.filter { it.enabled && it.kind == IptvSourceType.Xtream }
        if (xtream.isEmpty()) {
            iptvRecentFilms = emptyList()
            iptvRecentSeries = emptyList()
            return@LaunchedEffect
        }
        val films = runCatching { IptvVodSourceProvider.recentFilms(xtream, iptvHiddenFilms) }.getOrDefault(emptyList())
        val series = runCatching { IptvVodSourceProvider.recentSeries(xtream, iptvHiddenSeries) }.getOrDefault(emptyList())
        iptvRecentFilms = films
        iptvRecentSeries = series
    }
    LaunchedEffect(iptvChosenKey) {
        val xtream = iptvProviders.filter { it.enabled && it.kind == IptvSourceType.Xtream }
        val chosen = chosenIptvSeriesCategories.orEmpty().toSet()
        iptvChosenSeries = if (xtream.isEmpty() || chosen.isEmpty()) {
            emptyList()
        } else {
            runCatching {
                IptvVodSourceProvider.newSeriesInChosenCategories(xtream, chosen, iptvHiddenSeries)
            }.getOrDefault(emptyList())
        }
    }

    when (val current = state) {
        HomeLoad.Loading -> VeyraLoading("Catalogus laden…")
        is HomeLoad.Failed -> Box(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Column(Modifier.widthIn(max = 640.dp)) {
                VeyraSectionTitle("Home", subtitle = "Veyra voor Windows")
                Spacer(Modifier.height(18.dp))
                VeyraEmptyState(title = "Geen verbinding", message = current.message) {
                    VeyraButton("Opnieuw proberen", { attempt += 1 })
                }
            }
        }
        is HomeLoad.Ready -> HomeContent(
            state = current,
            onOpenItem = onOpenItem,
            onNavigate = onNavigate,
            onOpenCollection = onOpenCollection,
            onRefresh = { attempt += 1 },
            continueWatching = PrivacyFilter.visibleProgress(mergedContinue, privacy)
                .map { entry ->
                    val art = continueArt[entry.contentId]
                    val title = continueDisplayTitle(entry).ifEmpty { art?.title.orEmpty() }
                    // Een eigen keuze ("Artwork aanpassen") voor het kaartbeeld of logo gaat vóór
                    // wat Kronix of TMDB als beeld meegaven (Apple: `chosenCardURL`).
                    val kind = if (entry.isEpisode) MediaKind.Series else MediaKind.Movie
                    val tmdbId = entry.tmdbId?.toInt()?.takeIf { it > 0 }
                    val chosenBackdrop = tmdbId?.let { id ->
                        ArtworkOverrides.url(kind, id, ArtworkType.Card, 780)
                            ?: ArtworkOverrides.url(kind, id, ArtworkType.Backdrop, 780)
                    }
                    val chosenLogo = tmdbId?.let { id -> ClearLogoStore.cached(kind, id) }
                    entry.copy(
                        title = title,
                        seriesTitle = if (entry.isEpisode) title else entry.seriesTitle,
                        backdropUrl = chosenBackdrop
                            ?: if (art == null) {
                                entry.backdropUrl
                            } else {
                                art.backdrop ?: entry.backdropUrl?.takeIf { !TmdbImages.isTmdbUrl(it) }
                            },
                        logoUrl = chosenLogo ?: entry.logoUrl ?: art?.logo,
                    )
                }
                .filterNot { hiddenTitles?.isHidden(it.tmdbId, !it.isEpisode) == true },
            onContinueWatching = onContinueWatching,
            showContinueWatching = showContinueWatching,
            continueWatchingLimit = continueWatchingLimit,
            showUpcoming = showUpcoming,
            homeLayout = homeLayout,
            onHomeLayoutChange = onHomeLayoutChange,
            privacy = privacy,
            shelves = shelves,
            musicVideos = musicVideos,
            onOpenMusic = onOpenMusic,
            social = social,
            kronixActive = kronixActive,
            kronixSeasonMarks = kronixSeasonMarks,
            newOnChannels = newOnChannels,
            guideRows = guideRows,
            iptvStore = iptvStore,
            sportsStore = sportsStore,
            sportEvents = sportMatches,
            sportNow = sportNow,
            onOpenSports = onOpenSports,
            onPlaySportMatch = onPlaySportMatch,
            onChooseSportChannel = onChooseSportChannel,
            showHeroOnHome = showHeroOnHome,
            heroUsesTaste = heroUsesTaste,
            heroUnwatchedOnly = heroUnwatchedOnly,
            heroStyle = heroStyle,
            playerOpen = playerOpen,
            homeCardSize = homeCardSize,
            showNowReleases = showNowReleases,
            showNowTaste = showNowTaste,
            showNowSport = showNowSport,
            showNowNewOnChannels = showNowNewOnChannels,
            showNowQueue = showNowQueue,
            nowDismissedIds = nowDismissedIds,
            nowSnoozedUntil = nowSnoozedUntil,
            onDismissNow = onDismissNow,
            onRestoreNow = onRestoreNow,
            onJudge = onJudge,
            onOpenSimilar = onOpenSimilar,
            onOpenArtwork = onOpenArtwork,
            onPersonalChange = onPersonalChange,
            hiddenTitles = hiddenTitles,
            reminders = reminders,
            chosenIptvSeriesCategories = chosenIptvSeriesCategories,
            watchMemory = watchMemory,
            version = version,
            podcastContinue = podcastContinue,
            podcastNew = podcastNew,
            podcasts = podcasts,
            onPlayPodcast = onPlayPodcast,
            iptvFilms = iptvRecentFilms,
            iptvSeries = iptvRecentSeries,
            iptvChosenSeries = iptvChosenSeries,
            onOpenIptvFilm = onOpenIptvFilm,
            onOpenIptvSeries = onOpenIptvSeries,
            onPlayLive = onPlayLive,
            providers = current.providers,
            streamingLogosWhite = streamingLogosWhite,
            onOpenStreaming = onOpenStreaming,
            mdbList = mdbList,
            traktConnected = traktConnected,
            watchedKeys = watchedKeys,
            exposure = exposure,
            watchedStatus = watchedStatus,
            queue = queueEntries,
            onQueueOpen = { entry ->
                val tmdbId = entry.tmdbId
                if (tmdbId != null && tmdbId > 0) {
                    onOpenItem(
                        CatalogItem(
                            id = tmdbId.toInt(),
                            kind = if (entry.isMovie) MediaKind.Movie else MediaKind.Series,
                            title = entry.title,
                            overview = "",
                            posterPath = null,
                            backdropPath = null,
                            year = null,
                            rating = null,
                            backdropUrlOverride = entry.backdropUrl,
                        ),
                    )
                }
            },
            onQueueRemove = { id ->
                queue?.remove(id)
                queueVersion++
            },
            onQueueMove = { id, offset ->
                queue?.move(id, offset)
                queueVersion++
            },
            onToggleQueue = { item ->
                queue?.toggle(
                    title = item.title,
                    detail = null,
                    tmdbId = item.id.toLong().takeIf { it > 0 },
                    isMovie = item.kind == MediaKind.Movie,
                    backdropUrl = item.cardUrl(780),
                    logoUrl = ClearLogoStore.cached(item.kind, item.id),
                )
                queueVersion++
            },
            onToggleFollow = { item ->
                val store = watchMemory
                if (store != null) {
                    if (store.isFollowing(item.title)) {
                        store.unfollow(item.title)
                    } else {
                        store.follow(
                            item.title,
                            if (item.kind == MediaKind.Movie) "movie" else "series",
                            item.id.toLong().takeIf { it > 0 },
                        )
                    }
                    onPersonalChange()
                }
            },
            watchlistStore = watchlist,
            onRemoveFromWatchlist = onRemoveFromWatchlist,
        )
    }
}

@Composable
private fun HomeContent(
    state: HomeLoad.Ready,
    onOpenItem: (CatalogItem) -> Unit,
    onNavigate: (VeyraDestination) -> Unit,
    onOpenCollection: (String) -> Unit,
    onRefresh: () -> Unit,
    continueWatching: List<WatchProgressEntry>,
    onContinueWatching: (WatchProgressEntry) -> Unit,
    showHeroOnHome: Boolean = true,
    heroUsesTaste: Boolean = true,
    heroUnwatchedOnly: Boolean = false,
    heroStyle: HeroStyle = HeroStyle.Fullscreen,
    playerOpen: Boolean = false,
    homeCardSize: HomeCardSize = HomeCardSize.Normal,
    showNowReleases: Boolean = true,
    showNowTaste: Boolean = true,
    showNowSport: Boolean = true,
    showNowNewOnChannels: Boolean = true,
    showNowQueue: Boolean = true,
    nowDismissedIds: List<String> = emptyList(),
    nowSnoozedUntil: Map<String, Long> = emptyMap(),
    onDismissNow: ((id: String, snooze: Boolean) -> Unit)? = null,
    onRestoreNow: ((id: String) -> Unit)? = null,
    onJudge: ((CatalogItem, TitleJudgement) -> Unit)? = null,
    onOpenSimilar: ((CatalogItem) -> Unit)? = null,
    onOpenArtwork: ((CatalogItem) -> Unit)? = null,
    onPersonalChange: () -> Unit = {},
    onRemoveFromWatchlist: ((CatalogItem) -> Unit)? = null,
    hiddenTitles: HiddenTitlesStore? = null,
    reminders: NowRemindersStore? = null,
    chosenIptvSeriesCategories: List<String> = emptyList(),
    watchMemory: WatchMemoryStore? = null,
    version: Int = 0,
    showContinueWatching: Boolean = true,
    continueWatchingLimit: Int = 20,
    showUpcoming: Boolean = true,
    homeLayout: HomeLayout = HomeLayout(),
    onHomeLayoutChange: ((HomeLayout) -> Unit)? = null,
    privacy: PrivacyGate?,
    shelves: List<HomeShelf>,
    musicVideos: MusicVideoStore? = null,
    onOpenMusic: () -> Unit = {},
    social: KronixSocialController? = null,
    kronixActive: Boolean = false,
    kronixSeasonMarks: Map<String, String> = emptyMap(),
    newOnChannels: List<HomeNewOnChannelsCard> = emptyList(),
    guideRows: List<HomeGuideRow> = emptyList(),
    iptvStore: IptvStore? = null,
    sportsStore: SportsStore? = null,
    sportEvents: List<SportsMatch> = emptyList(),
    sportNow: Long = 0L,
    onOpenSports: () -> Unit = {},
    /** Tik op een livebalkje (Apple: `VeyraHomeLiveMatchCard`, `onPlay`). */
    onPlaySportMatch: ((SportsMatch) -> Unit)? = null,
    /** "Kies zender…" in het menu van een livebalkje (Apple: `VeyraSportWatchMenu`). */
    onChooseSportChannel: ((SportsMatch) -> Unit)? = null,
    podcastContinue: List<Pair<Podcast, PodcastProgress>> = emptyList(),
    podcastNew: List<Pair<Podcast, PodcastProgress>> = emptyList(),
    /** Apple's `VeyraPodcastsHomeRow`-kaartmenu: "Markeer als beluisterd" en "Voortgang wissen". */
    podcasts: PodcastStore? = null,
    onPlayPodcast: (Podcast, PodcastProgress) -> Unit = { _, _ -> },
    iptvFilms: List<IptvFilm> = emptyList(),
    iptvSeries: List<IptvSeries> = emptyList(),
    /** "Nieuw in je gekozen series" (Apple: `VeyraNewVODSeriesRow`). */
    iptvChosenSeries: List<IptvSeries> = emptyList(),
    onOpenIptvFilm: (IptvFilm) -> Unit = {},
    onOpenIptvSeries: (IptvSeries) -> Unit = {},
    onPlayLive: ((PlaybackRequest, LiveZapList?, (Long) -> Unit) -> Unit)? = null,
    providers: List<StreamingProvider> = emptyList(),
    streamingLogosWhite: Boolean = false,
    onOpenStreaming: (StreamingProvider) -> Unit = {},
    mdbList: MdbListController? = null,
    /** Trakt gekoppeld (Apple: `TraktStore.shared.isConnected`). */
    traktConnected: Boolean = false,
    watchedKeys: Set<String> = emptySet(),
    exposure: ExposureStore? = null,
    watchedStatus: WatchedStatusKeys? = null,
    queue: List<NowQueueEntry> = emptyList(),
    onQueueOpen: (NowQueueEntry) -> Unit = {},
    onQueueRemove: (String) -> Unit = {},
    onQueueMove: (String, Int) -> Unit = { _, _ -> },
    onToggleQueue: ((CatalogItem) -> Unit)? = null,
    onToggleFollow: ((CatalogItem) -> Unit)? = null,
    /** De kijklijst, voor "Zet in kijklijst"/"Haal van kijklijst" in het menu van een gedeelde titel. */
    watchlistStore: SavedTitlesStore? = null,
) {
    val now = rememberCurrentTime()
    val scope = rememberCoroutineScope()
    // "Rij bewerken…" (Apple: `VeyraRowEditButton` in `VeyraRowEditor.swift`): vanuit het
    // rechterklikmenu van een kaart op een rij van de Home-indeling. De vaste blokken van Apple's
    // Now-pagina (gids, mijn rij, tijdvakken) hebben op Apple geen rij-editor en hier dus ook niet;
    // zonder opslag (`onHomeLayoutChange == null`) valt de knop weg.
    var editingRow by remember { mutableStateOf<Pair<String, String>?>(null) }
    fun rowEditAction(row: HomeRow): (() -> Unit)? {
        if (onHomeLayoutChange == null) return null
        if (row == HomeRow.Guide || row == HomeRow.Queue || row == HomeRow.Teams ||
            row == HomeRow.Now || row == HomeRow.LaterToday || row == HomeRow.Recent
        ) return null
        return { editingRow = row.key to row.title }
    }
    fun shelfEditAction(shelf: HomeShelf): (() -> Unit)? {
        if (onHomeLayoutChange == null) return null
        return { editingRow = HomeLayout.shelfEntry(shelf.id) to shelf.name }
    }
    // Tekstloze achtergronden voor de brede kaarten en de hero (Apple: `VeyraTMDBArtwork`); zodra
    // ze binnen zijn, tekenen die kaarten meteen het beeld zonder titel erop. Kronix-beeld en een
    // eigen keuze blijven staan (zie `CatalogItem.backdropUrl`).
    // "Voor jou": deze titels stonden op het scherm. Een keer per titel per kijkmoment; een titel
    // die je daarna kijkt verdwijnt uit de telling (Apple: `VeyraExposureStore`).
    LaunchedEffect(state.recommended, state.taste, exposure) {
        exposure?.recordShown((state.recommended + state.taste).map { ExposureKeys.of(it) })
    }
    LaunchedEffect(watchedKeys, exposure) {
        exposure?.settle(watchedKeys)
    }
    LaunchedEffect(state.recommended, state.moreLike, state.spotlight) {
        coroutineScope {
            state.recommended.forEach { item ->
                launch { TextlessArtworkStore.loadBackdrop(item.kind, item.id) }
            }
            state.moreLike.forEach { item ->
                launch { TextlessArtworkStore.loadBackdrop(item.kind, item.id) }
            }
            state.spotlight.forEach { spot ->
                launch { TextlessArtworkStore.loadBackdrop(spot.item.kind, spot.item.id) }
                launch { TextlessArtworkStore.loadPoster(spot.item.kind, spot.item.id) }
            }
        }
    }
    // "Alles" bij Verder kijken: Apple's volledige raster (`VeyraContinueWatchingGridView`).
    var showAllContinue by remember { mutableStateOf(false) }
    // Het aantal openstaande afleveringen van een serie in Verder kijken: van Kronix' rail zelf,
    // anders uit de kijkstand (Apple: `ContinueItem.episodesLeft`, `VeyraWatchStack`).
    fun episodesLeft(entry: WatchProgressEntry): Int? {
        entry.episodesLeft?.let { return it }
        if (!entry.isEpisode) return null
        val tmdb = entry.tmdbId?.takeIf { it > 0 } ?: return null
        return watchedStatus?.partialRemaining("tmdb:tv:$tmdb")?.takeIf { it > 0 }
    }
    val nowMillis = now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    // "Je volgt" (Apple: `VeyraFollowingHomeRow`): gevolgde series die nog niet in "Verder kijken"
    // staan, met de eerstvolgende uitzending op de geladen gidsrijen. Wat al in Verder kijken staat,
    // hoort hier niet.
    data class FollowedCard(
        val entry: com.veyra.windows.data.personal.WatchMemoryEntry,
        val row: HomeGuideRow?,
        val programme: IptvProgramme?,
    )
    val continuingKeys = remember(continueWatching) {
        continueWatching.mapNotNull {
            val name = continueDisplayTitle(it)
            if (name.isBlank()) null else TitleKey.normalized(name)
        }.toSet()
    }
    val followedCards = remember(watchMemory, version, continuingKeys, guideRows, nowMillis) {
        val entries = watchMemory?.all().orEmpty()
            .filter { it.pinned && it.kind != "movie" && it.key !in continuingKeys }
        entries.map { entry ->
            var best: Pair<HomeGuideRow, IptvProgramme>? = null
            for (row in guideRows) {
                for (programme in row.programmes) {
                    if (programme.end <= nowMillis) continue
                    if (GuideLogic.followKey(programme.title) != entry.key) continue
                    val current = best
                    if (current == null || programme.start < current.second.start) best = row to programme
                }
            }
            FollowedCard(entry, best?.first, best?.second)
        }.sortedWith(compareBy<FollowedCard> { it.programme?.start ?: Long.MAX_VALUE }.thenBy { it.entry.title })
    }
    val guideTimeFormat = remember { DateTimeFormatter.ofPattern("EEE d MMM · HH:mm", java.util.Locale.forLanguageTag("nl-NL")) }
    val newOnChannelsUpcoming = newOnChannels.filter { it.programme.end > nowMillis }
    val newOnChannelsPast = newOnChannels.filter { it.programme.end <= nowMillis }.sortedByDescending { it.programme.start }

    /**
     * Start een uitzending van [channel]: een al afgelopen uitzending die terug te kijken is via de
     * archiefbron (Apple's `playID` "catchup:…"), anders de live zender met [programmes] als gids.
     * De gids op Home en "Nieuw op je zenders" gebruiken allebei deze route.
     */
    fun playProgramme(
        channel: IptvChannel,
        programme: IptvProgramme?,
        programmes: List<IptvProgramme>,
        fromStart: Boolean = false,
        zapList: LiveZapList? = null,
    ) {
        val store = iptvStore ?: return
        val play = onPlayLive ?: return
        val at = System.currentTimeMillis()
        val name = channel.name
        val ended = programme != null && programme.end <= at
        // "Kijk van begin" op een lopende uitzending loopt via dezelfde terugkijkroute als een
        // afgelopen uitzending (Apple: `watchFromStart`), en bestaat alleen als het archief het kan.
        val catchUp = if (programme != null && (ended || fromStart)) LiveCatchUp.source(channel, programme, at) else null
        if (catchUp != null && programme != null) {
            // Terugkijken op een al afgelopen uitzending, zoals Apple's `playID` ("catchup:…").
            val label = if (ended) "Terugkijken" else "Van begin"
            val request = PlaybackRequest(
                source = PlayableSource(
                    id = "live-catchup-${channel.id}-${programme.start}",
                    serverId = "iptv-${channel.providerId}",
                    serverName = channel.providerName,
                    name = programme.title,
                    description = listOfNotNull(name, label).joinToString(" · "),
                    url = catchUp.url,
                    releaseName = programme.title,
                    group = "IPTV",
                ),
                title = programme.title,
                subtitle = listOfNotNull(name, programme.subtitle.takeIf { it.isNotBlank() }).joinToString(" · "),
                queryTitle = programme.title,
                posterUrl = programme.iconUrl ?: channel.logoUrl,
                contentId = "live-catchup:${channel.id}:${programme.start}",
                isLive = true,
            )
            store.rememberChannel(channel.id)
            play(request, null) { watchedSeconds ->
                if (LiveCatchUp.countsAsWatched(programme, watchedSeconds)) {
                    store.markAiringWatched(LiveEpisodeWatch.airingKey(channel.id, programme))
                }
            }
            return
        }
        val joinedAt = at
        val current = GuideLogic.nowNext(programmes, at).now
        val request = liveChannelRequest(channel, programmes, at)
        store.rememberChannel(channel.id)
        // "Vorige zender" en "Volgende zender" in de speler lopen door de gids van Home (Apple: `favoritesGuide`).
        val zap = zapList ?: LiveZapList(guideRows.map { it.channel }) { next, list ->
            playProgramme(
                next, null, guideRows.firstOrNull { it.channel.id == next.id }?.programmes.orEmpty(), zapList = list,
            )
        }
        play(request, zap) { watchedSeconds ->
            if (current != null && LiveEpisodeWatch.watchedEnoughLive(watchedSeconds, joinedAt, current)) {
                store.markAiringWatched(LiveEpisodeWatch.airingKey(channel.id, current))
            }
        }
    }

    fun playNewProgramme(card: HomeNewOnChannelsCard) {
        val channel = card.channel
        val programme = card.programmes.firstOrNull { it.id == card.programme.programmeId }
            ?: card.programmes.firstOrNull { it.title == card.programme.title && it.start == card.programme.start }
            ?: IptvProgramme(
                channelId = channel.id,
                title = card.programme.title,
                start = card.programme.start,
                end = card.programme.end,
                season = card.programme.season.takeIf { it >= 1 },
                episode = card.programme.episode,
            )
        playProgramme(channel, programme, card.programmes)
    }

    // De planken "Gedeeld met jou" en "Wat vrienden kijken" (Apple: `VeyraSharedItemsSection` en
    // `VeyraFriendsActivitySection`): alleen met Kronix als bron en zodra er iets is.
    LaunchedEffect(social, kronixActive) {
        if (social != null && kronixActive) {
            social.refresh()
            social.refreshActivity()
        }
    }
    val sharedItems = social?.sharedItems.orEmpty()
        .filterNot { it -> privacy != null && privacy.isTitleMarked(it.title) }
    val friendsCards = if (social == null || !kronixActive) {
        emptyList()
    } else {
        val seen = social.activity.filter { it.type != "share" && (privacy == null || !privacy.isTitleMarked(it.title)) }
        KronixSocialRule.groupByFriend(seen).flatMap { group ->
            group.rows.mapNotNull { row ->
                KronixSocialRule.mediaItem(row.activity.contentID, row.activity.title, row.activity.poster)
                    ?.let { item -> Triple(group.friend, row, item) }
            }.take(KronixSocialRule.FRIENDS_CARDS_PER_FRIEND)
        }.take(KronixSocialRule.FRIENDS_CARDS_LIMIT)
    }


    // De blokafstanden van Apple's Now-pagina (`VeyraNowScreen`): 38 punten tussen twee rijen
    // (`VStack(spacing: usesRows ? 26 : 38)`; op de Mac en Apple TV dus 38), onder de hero 10
    // (`padding(.top, hero == nil ? 38 : 10)`) en onderaan 60 (`padding(.bottom, 60)`). Een blok
    // dat niet getoond wordt laat geen gat achter.
    var gapAboveNext: Dp = 0.dp
    fun LazyListScope.block(key: String, nextGap: Dp = 38.dp, content: @Composable () -> Unit) {
        // De afstand direct vastleggen: de inhoud van een item wordt pas getekend als de hele lijst
        // is opgebouwd, dus een rechtstreekse lezing van `gapAboveNext` zou de laatste waarde zien.
        val gap = gapAboveNext
        if (gap > 0.dp) item(key = "gap:$key") { Spacer(Modifier.height(gap)) }
        item(key = key) { content() }
        gapAboveNext = nextGap
    }
    // De Home-rijen in volgorde, met elke eigen plank (`shelf:<id>`) op zijn eigen plek.
    val shelfKeys = remember(shelves) { shelves.map { HomeLayout.shelfEntry(it.id) } }
    // Rijen met een planning (Apple: `VeyraRowSchedule`) verdwijnen buiten hun dagdeel of weekdag;
    // `sportNow` telt elke minuut, zodat een grens ook zonder nieuwe compilatie meegaat.
    val scheduleAt = remember(sportNow) {
        if (sportNow > 0L) Instant.ofEpochMilli(sportNow).atZone(ZoneId.systemDefault()) else ZonedDateTime.now()
    }
    val homeEntries = remember(homeLayout, shelfKeys, scheduleAt) { homeLayout.visibleSections(shelfKeys, scheduleAt) }
    // "Niet interessant" en "Vandaag niet" (Apple: `VeyraNowSettings.dismissedIDs` / `snoozedUntil`):
    // weggetikte titels blijven uit de aanbevelingen (hero, Aanbevolen voor jou, Meer zoals en
    // Omdat je dit keek). Een uitstel van gisteren telt niet meer en de titel komt gewoon terug.
    val dismissNow = System.currentTimeMillis()
    // De livebalkjes op de hero (Apple: `VeyraHomeLiveMatchCard`): alleen als "Sport op Home" aan
    // staat, je een favoriet team hebt en er een wedstrijd loopt of binnen een half uur begint.
    val favoriteSportIds = sportsStore?.favoriteIds().orEmpty()
    val sportHideScores = sportsStore?.hideScores() == true
    val liveMatchShown = remember(sportEvents, favoriteSportIds, sportNow, nowDismissedIds, nowSnoozedUntil) {
        HomeLiveMatches.ordered(sportEvents, favoriteSportIds, sportNow)
            .filterNot { NowDismissals.isHidden(nowDismissedIds, nowSnoozedUntil, liveMatchChipKey(it), sportNow) }
            .take(3)
    }
    val showLiveMatchChips = showNowSport && sportsStore != null &&
        favoriteSportIds.isNotEmpty() && liveMatchShown.isNotEmpty()
    val liveChipsPlay: (SportsMatch) -> Unit = { match ->
        onPlaySportMatch?.invoke(match) ?: onOpenSports()
    }
    val liveChipsChoose: (SportsMatch) -> Unit = { match ->
        onChooseSportChannel?.invoke(match) ?: onPlaySportMatch?.invoke(match) ?: onOpenSports()
    }
    val liveChipsDismiss: ((SportsMatch) -> Unit)? = onDismissNow?.let { callback ->
        { match: SportsMatch -> callback(liveMatchChipKey(match), true) }
    }
    // De tijdvakgroepen van Apple's Now-pagina (JOUW TEAMS, NU, LATER VANDAAG, ZOJUIST), uit
    // dezelfde wedstrijden en gidsrijen als de livebalkjes en de gids. Weggetikte kaarten vallen
    // weg op hun eigen sleutel (`ribbon-sport-*`, `ribbon-live-*`, `ribbon-tv-*`, `ribbon-missed-*`).
    val followedShowTitles = remember(continueWatching, watchMemory, version) {
        buildSet {
            for (entry in continueWatching) {
                val name = continueDisplayTitle(entry)
                if (name.isNotBlank()) add(GuideLogic.followKey(name))
            }
            for (entry in watchMemory?.all().orEmpty()) {
                add(entry.key)
                add(GuideLogic.followKey(entry.title))
            }
        }
    }
    val timedSport = remember(sportEvents, favoriteSportIds, sportNow, nowDismissedIds, nowSnoozedUntil, dismissNow, showNowSport, sportsStore) {
        if (!showNowSport || sportsStore == null) {
            emptyList()
        } else {
            NowTimedLogic.sportItems(sportEvents, favoriteSportIds, sportNow)
                .filterNot { NowDismissals.isHidden(nowDismissedIds, nowSnoozedUntil, it.dismissalKey, dismissNow) }
        }
    }
    val timedTv = remember(guideRows, followedShowTitles, nowMillis, nowDismissedIds, nowSnoozedUntil, dismissNow) {
        NowTimedLogic.programmeItems(guideRows, followedShowTitles, nowMillis)
            .filterNot { NowDismissals.isHidden(nowDismissedIds, nowSnoozedUntil, it.dismissalKey, dismissNow) }
    }
    val visibleSpotlight = NowDismissals.visible(
        state.spotlight, nowDismissedIds, nowSnoozedUntil, { NowDismissals.id(it.item) }, dismissNow,
    )
    val visibleRecommended = NowDismissals.visible(
        state.recommended, nowDismissedIds, nowSnoozedUntil, { NowDismissals.id(it) }, dismissNow,
    )
    val visibleMoreLike = NowDismissals.visible(
        state.moreLike, nowDismissedIds, nowSnoozedUntil, { NowDismissals.id(it) }, dismissNow,
    )
    val visibleTaste = NowDismissals.visible(
        state.taste, nowDismissedIds, nowSnoozedUntil, { NowDismissals.id(it) }, dismissNow,
    )
    // "Verder kijken" en "Binnenkort" hebben dezelfde wegklik (Apple's `ribbon-continue-<id>` /
    // `ribbon-upcoming-<id>`): een aflevering die je wegduwt laat geen gat vallen en komt morgen terug.
    val visibleUpcoming = state.upcoming.filterNot {
        NowDismissals.isHidden(
            nowDismissedIds, nowSnoozedUntil,
            NowDismissals.upcomingId(it.entry.reminder.titleKey), dismissNow,
        )
    }
    fun dismissMenu(item: CatalogItem): Pair<(() -> Unit)?, (() -> Unit)?> {
        val callback = onDismissNow ?: return null to null
        val id = NowDismissals.id(item)
        return ({ callback(id, false) }) to ({ callback(id, true) })
    }
    fun dismissMenuForId(id: String): Pair<(() -> Unit)?, (() -> Unit)?> {
        val callback = onDismissNow ?: return null to null
        return ({ callback(id, false) }) to ({ callback(id, true) })
    }
    fun interestedFor(id: String): (() -> Unit)? =
        onRestoreNow?.let { callback -> { callback(id) } }
    // De oordelen op een voorstel tellen ook mee in de volgorde (Apple: `recordInterest` en `giveFeedback`).
    fun judgedInterest(item: CatalogItem): (() -> Unit)? = interestedFor(NowDismissals.id(item))?.let { restore ->
        { onJudge?.invoke(item, TitleJudgement.Interested); restore() }
    }
    fun judgedDismiss(item: CatalogItem, dismiss: (() -> Unit)?): (() -> Unit)? = dismiss?.let { hide ->
        { onJudge?.invoke(item, TitleJudgement.NotInterested); hide() }
    }
    fun feedbackFor(item: CatalogItem): ((TitleJudgement) -> Unit)? =
        onJudge?.let { judge -> { judgement -> judge(item, judgement) } }
    val queuedIds = remember(queue) { queue.map { it.id }.toSet() }
    // Apple's `VeyraTitleMenuItems`: "Zet in mijn rij"/"Haal uit mijn rij" en "Volg deze film/serie"/
    // "Niet meer volgen", op dezelfde kaarten als de oordelen.
    fun queueMenuAction(item: CatalogItem): Pair<String, (() -> Unit)?> {
        val callback = onToggleQueue ?: return "Zet in mijn rij" to null
        val id = NowQueueStore.key(item.id.toLong().takeIf { it > 0 }, item.kind == MediaKind.Movie, item.title)
        return (if (id in queuedIds) "Haal uit mijn rij" else "Zet in mijn rij") to { callback(item) }
    }
    fun followMenuAction(item: CatalogItem): Pair<String, (() -> Unit)?> {
        val store = watchMemory ?: return "Volg deze serie" to null
        val movie = item.kind == MediaKind.Movie
        val label = if (store.isFollowing(item.title)) {
            "Niet meer volgen"
        } else if (movie) {
            "Volg deze film"
        } else {
            "Volg deze serie"
        }
        return label to { onToggleFollow?.invoke(item) }
    }
    // Apple's `VeyraTitleMenuItems`: "Maak privé" / "Niet meer privé" (alleen met een ingestelde pincode),
    // "Vergelijkbaar" en "Ander beeld" op dezelfde kaarten als de oordelen en de rij/volg-acties.
    fun privacyMenuAction(item: CatalogItem): Pair<String, (() -> Unit)?> {
        val gate = privacy ?: return "" to null
        if (!gate.hasPIN || item.title.isBlank()) return "" to null
        val marked = gate.isTitleMarked(item.title)
        val label = if (marked) "Niet meer priv\u00E9" else "Maak priv\u00E9"
        return label to {
            gate.setTitle(item.title, !marked, TitleKey.contentId(TitleKey.of(item)))
            onPersonalChange()
        }
    }
    // Apple's `VeyraTitleMenuItems`: een verborgen titel komt via het kaartmenu terug in "Verder kijken"
    // en "Binnenkort"; andere titels hebben deze knop niet.
    fun unhideMenuAction(tmdbId: Long?, isMovie: Boolean): (() -> Unit)? {
        val key = HiddenTitlesStore.key(tmdbId, isMovie) ?: return null
        if (hiddenTitles?.contains(key) != true) return null
        return {
            hiddenTitles.unhide(key)
            onPersonalChange()
        }
    }
    if (showAllContinue) {
        ContinueWatchingGridPage(
            items = continueWatching.map { entry ->
                val left = episodesLeft(entry)
                if (left == null || left == entry.episodesLeft) entry else entry.copy(episodesLeft = left)
            }
                // Dezelfde weggetikte titels als de rij verbergt (W1377).
                .filterNot {
                    NowDismissals.isHidden(
                        nowDismissedIds, nowSnoozedUntil,
                        NowDismissals.continueId(it.contentId), System.currentTimeMillis(),
                    )
                },
            watchedStatus = watchedStatus,
            kronixSeasonMarks = kronixSeasonMarks,
            onPlay = onContinueWatching,
            onBack = { showAllContinue = false },
            // Apple's `VeyraContinueWatchingGridView`: per kaart hetzelfde menu als in de rij
            // ("Verwijder uit Verder kijken" plus de titelacties `VeyraTitleMenuItems`).
            cardMenu = { entry, card ->
                val menuItem = continueMenuCatalog(entry)
                val hideKey = HiddenTitlesStore.key(entry.tmdbId, !entry.isEpisode)
                val (queueLabel, queueAction) = queueMenuAction(menuItem)
                val (followLabel, followAction) = followMenuAction(menuItem)
                val (privacyLabel, privacyAction) = privacyMenuAction(menuItem)
                val dismissId = NowDismissals.continueId(entry.contentId)
                val (dismiss, snooze) = dismissMenuForId(dismissId)
                HomeCardMenu(
                    onHideContinue = hideKey?.let { key ->
                        {
                            hiddenTitles?.hide(key, continueDisplayTitle(entry))
                            onPersonalChange()
                        }
                    },
                    onInterested = interestedFor(dismissId),
                    onDismiss = dismiss,
                    onSnooze = snooze,
                    onQueue = queueAction,
                    queueLabel = queueLabel,
                    onFollow = followAction,
                    followLabel = followLabel,
                    onSimilar = onOpenSimilar?.let { cb -> { cb(menuItem) } },
                    onArtwork = onOpenArtwork?.let { cb -> { cb(menuItem) } },
                    onUnhide = unhideMenuAction(entry.tmdbId, !entry.isEpisode),
                    onPrivacy = privacyAction,
                    privacyLabel = privacyLabel,
                ) { card() }
            },
        )
        return
    }

    // Apple's `heroHeight` bij tekst-op-beeld op de Mac: `min(780, max(440, availableHeight * 0.72))`.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val heroHeight = minOf(780.dp, maxOf(440.dp, maxHeight * 0.72f))
        // "Kaartgrootte" (Apple: `VeyraNowCardSize`): breedte en tekst van de brede kaarten.
        val cardScale = homeCardSize.scale
        // Het heldenbeeld hangt vast achter de pagina en de rijen schuiven eroverheen (Apple: `VeyraHeroStage`).
        // De kaartvorm houdt haar beeld binnen de kaart.
        val homeList = rememberLazyListState()
        val heroStage = remember(homeList) { VeyraHeroStageState(homeList) }
        val showsHeroStage = showHeroOnHome && visibleSpotlight.isNotEmpty() && !heroStyle.isCard
        if (showsHeroStage) VeyraHeroStage(heroStage, heroHeight)
        CompositionLocalProvider(LocalHomeCardScale provides cardScale) {
        LazyColumn(
            state = homeList,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 60.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
        if (showHeroOnHome && visibleSpotlight.isNotEmpty()) {
            block("hero", nextGap = 10.dp) {
                val heroItems = if (heroStyle == HeroStyle.FixedFullscreen) visibleSpotlight.take(1) else visibleSpotlight
                HomeHero(
                    items = heroItems,
                    onOpenItem = onOpenItem,
                    onSlideShown = exposure?.let { store -> { item -> store.recordShown(listOf(ExposureKeys.of(item))) } },
                    now = now,
                    mdbList = mdbList,
                    height = heroHeight,
                    style = heroStyle,
                    stageState = if (showsHeroStage) heroStage else null,
                    playerOpen = playerOpen,
                    // Apple's hero-menu (`heroMenu`): "Interessant" en "Niet interessant", geen "Vandaag niet".
                    onInterested = onRestoreNow?.let { callback -> { item: CatalogItem -> callback(NowDismissals.id(item)) } },
                    onDismiss = onDismissNow?.let { callback -> { item: CatalogItem -> callback(NowDismissals.id(item), false) } },
                    onJudge = onJudge,
                    liveMatchChips = if (showLiveMatchChips) {
                        {
                            HomeLiveMatchChips(
                                matches = liveMatchShown,
                                favoriteIds = favoriteSportIds,
                                now = sportNow,
                                hideScores = sportHideScores,
                                dismissedIds = nowDismissedIds,
                                snoozedUntil = nowSnoozedUntil,
                                onPlay = liveChipsPlay,
                                onChooseChannel = liveChipsChoose,
                                onDismiss = liveChipsDismiss,
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        } else {
            block("header") {
                Column(Modifier.fillMaxWidth()) {
                    HomeHeader(
                        now = now,
                        modifier = Modifier.padding(start = HomePagePadding, end = HomePagePadding, top = 18.dp),
                    )
                    if (showLiveMatchChips) {
                        Spacer(Modifier.height(10.dp))
                        HomeLiveMatchChips(
                            matches = liveMatchShown,
                            favoriteIds = favoriteSportIds,
                            now = sportNow,
                            hideScores = sportHideScores,
                            dismissedIds = nowDismissedIds,
                            snoozedUntil = nowSnoozedUntil,
                            onPlay = liveChipsPlay,
                            onChooseChannel = liveChipsChoose,
                            onDismiss = liveChipsDismiss,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = HomePagePadding),
                        )
                    }
                }
            }
        }
        // Apple's Now-pagina (`VeyraNowScreen.content`): een nieuwe gebruiker heeft nog niets
        // geleerd. Leg uit dat het scherm zich vult naarmate je kijkt, zonder koppelverzoek
        // (Apple: `!TraktStore.shared.isConnected, !VeyraWatchHistory.kronixActive,
        // VeyraWatchMemory.shared.entries.isEmpty`).
        if (!traktConnected && !kronixActive && watchMemory?.all().orEmpty().isEmpty()) {
            block("learn") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = HomePagePadding)
                        .veyraGlass(radius = 24.dp)
                        .padding(24.dp),
                ) {
                    Text(
                        text = "Veyra Now leert van wat je kijkt. Kijk een paar afleveringen of programma's en dit vult zich.",
                        color = VeyraColors.secondary,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        // De kaarten van de tijdvakrijen, wedstrijden vóór uitzendingen (Apple geeft sport een
        // hogere prioriteit dan live tv binnen dezelfde groep).
        val timedTeams = timedSport.filter { it.group == NowTimedGroup.Teams }.map { TimedCard.Sport(it) }
        val timedNow = timedSport.filter { it.group == NowTimedGroup.Now }.map { TimedCard.Sport(it) } +
            timedTv.filter { it.group == NowTimedGroup.Now }.map { TimedCard.Tv(it) }
        val timedSoon = timedSport.filter { it.group == NowTimedGroup.Soon }.map { TimedCard.Sport(it) } +
            timedTv.filter { it.group == NowTimedGroup.Soon }.map { TimedCard.Tv(it) }
        val timedRecent = timedSport.filter { it.group == NowTimedGroup.Recent }.map { TimedCard.Sport(it) } +
            timedTv.filter { it.group == NowTimedGroup.Recent }.map { TimedCard.Tv(it) }
        // Home-indeling (Apple: `VeyraHomeLayoutStore` + `sections(rowKeys:)`): alleen zichtbare
        // rijen, in de gekozen volgorde, met elke eigen plank (`shelf:<id>`) als eigen rij.
        homeEntries.forEach { entry ->
        when (entry) {
        is HomeSectionEntry.Shelf -> {
            val shelfId = HomeLayout.shelfId(entry.key) ?: return@forEach
            val shelf = shelves.firstOrNull { it.id == shelfId } ?: return@forEach
            val visible = PrivacyFilter.visibleCatalog(shelf.items, privacy)
            if (visible.isNotEmpty()) {
                block("mdb:${shelf.id}") {
                    // Apple's `VeyraBentoShelf`: een geplankt kader met de gekleurde titellijn, de bron
                    // rechts ("MDBList") en de titels als posters in een rij (Apple's standaarduiterlijk
                    // van een plank is `posters`, niet `wide`).
                    BentoShelfPanel(title = shelf.name, subtitle = shelf.sourceLabel) {
                        itemsIndexed(items = visible, key = { index, item -> "mdb:${shelf.id}:${item.key}:$index" }) { _, item ->
                            val (dismiss, snooze) = dismissMenu(item)
                            val (queueLabel, queueAction) = queueMenuAction(item)
                            val (followLabel, followAction) = followMenuAction(item)
                            HomeCardMenu(
                                onInterested = judgedInterest(item),
                                onDismiss = judgedDismiss(item, dismiss),
                                onSnooze = snooze,
                                onQueue = queueAction,
                                queueLabel = queueLabel,
                                onFollow = followAction,
                                followLabel = followLabel,
                                onSimilar = onOpenSimilar?.let { cb -> { cb(item) } },
                                onArtwork = onOpenArtwork?.let { cb -> { cb(item) } },
                                onUnhide = unhideMenuAction(item.id.toLong().takeIf { it > 0 }, item.kind == MediaKind.Movie),
                                onPrivacy = privacyMenuAction(item).second,
                                privacyLabel = privacyMenuAction(item).first,
                                onEditRow = shelfEditAction(shelf),
                            ) {
                                PosterCard(
                                    item = item,
                                    watched = item.watchedState(watchedKeys),
                                    onClick = { onOpenItem(item) },
                                    modifier = Modifier.width(PosterCardWidth),
                                )
                            }
                        }
                    }
                }
            }
        }
        is HomeSectionEntry.Row -> when (entry.row) {
        HomeRow.Continue -> if (showContinueWatching && continueWatching.isNotEmpty()) {
            // Apple: `continueWatchingLimitKey` begrenst de rij op Home; "Alles" opent nog altijd het raster.
            val continueRow = continueWatching
                .filterNot {
                    NowDismissals.isHidden(
                        nowDismissedIds, nowSnoozedUntil,
                        NowDismissals.continueId(it.contentId), dismissNow,
                    )
                }
                .take(continueWatchingLimit.coerceIn(1, 100))
            if (continueRow.isNotEmpty()) block("continue") {
                // Apple: `onAll: { showAllContinue = true }` — de "Alles"-knop opent het volledige raster.
                HomeSection(
                    // Apple's Now-groep `home-continue`: titel "VERDER KIJKEN" met de tellercapsule
                    // ernaast, en de "Alles"-capsule opent het volledige raster (`onAll`).
                    title = "Verder kijken",
                    count = continueRow.size,
                    onAction = { showAllContinue = true },
                ) {
                    HomeRail {
                        itemsIndexed(items = continueRow, key = { index, entry -> "continue:${entry.contentId}:$index" }) { _, entry ->
                            val dismissId = NowDismissals.continueId(entry.contentId)
                            val (dismiss, snooze) = dismissMenuForId(dismissId)
                            val hideKey = HiddenTitlesStore.key(entry.tmdbId, !entry.isEpisode)
                            val menuItem = continueMenuCatalog(entry)
                            val (queueLabel, queueAction) = queueMenuAction(menuItem)
                            val (followLabel, followAction) = followMenuAction(menuItem)
                            HomeCardMenu(
                                // Apple's `VeyraHomeGroups` + `VeyraTitleMenuItems`: "Verwijder uit Verder kijken"
                                // verbergt de titel in `VeyraHiddenTitles`; daarna de oordelen en titelacties.
                                onHideContinue = hideKey?.let { key ->
                                    {
                                        hiddenTitles?.hide(key, continueDisplayTitle(entry))
                                        onPersonalChange()
                                    }
                                },
                                onInterested = interestedFor(dismissId),
                                onDismiss = dismiss,
                                onSnooze = snooze,
                                onQueue = queueAction,
                                queueLabel = queueLabel,
                                onFollow = followAction,
                                followLabel = followLabel,
                                onSimilar = onOpenSimilar?.let { cb -> { cb(menuItem) } },
                                onArtwork = onOpenArtwork?.let { cb -> { cb(menuItem) } },
                                onUnhide = unhideMenuAction(entry.tmdbId, !entry.isEpisode),
                                onPrivacy = privacyMenuAction(menuItem).second,
                                privacyLabel = privacyMenuAction(menuItem).first,
                                onEditRow = rowEditAction(HomeRow.Continue),
                            ) {
                                // Apple's `VeyraHomeGroups.continueProgress` (W1367): de balk toont
                                // de afleveringsvoortgang van een serie, anders de positie in de aflevering.
                                val continueBar = if (entry.isEpisode) {
                                    watchedStatus?.continueProgress(entry.tmdbId, entry.fraction, entry.isUpNext) ?: entry.fraction
                                } else {
                                    entry.fraction
                                }
                                WideCard(
                                    artUrl = entry.backdropUrl,
                                    logoUrl = entry.logoUrl,
                                    title = continueDisplayTitle(entry),
                                    subtitle = HomeLogic.continueSubtitle(entry),
                                    // Kronix' merkteken gaat vóór; zonder Kronix de premiere uit de afleveringscode
                                    // (Apple: `resolvedSeasonMark`).
                                    seasonMark = SeasonMark.resolved(
                                        explicit = kronixSeasonMarks[KronixHomeRails.titleKey(entry.contentId)],
                                        episodeCode = entry.episodeCode,
                                    ),
                                    progress = continueBar.coerceIn(0f, 1f),
                                    // Apple's `playProgress`: de ijsblauwe kijkbalk onderaan het beeld
                                    // (VeyraHairline) naast de rode voortgangsbalk onder de tekstbalk.
                                    watchProgress = entry.fraction.coerceIn(0f, 1f),
                                    episodesLeft = episodesLeft(entry),
                                    onClick = { onContinueWatching(entry) },
                                )
                            }
                        }
                    }
                }
            }
        }
        // "Podcasts: verder luisteren" (Apple: `BentoTile.podcasts`): afleveringen waar je
        // middenin zit, met de voortgang onder het beeld; een tik speelt verder.
        HomeRow.Podcasts -> if (podcastContinue.isNotEmpty()) {
            block("podcasts") {
                HomeSection(
                    // Podsrijen zijn een Windows-toevoeging op Home; wel de kop van de Now-pagina.
                    title = "Podcasts: verder luisteren",
                    count = podcastContinue.size,
                    onAction = { onNavigate(VeyraDestination.Podcasts) },
                ) {
                    HomeRail {
                        itemsIndexed(
                            items = podcastContinue,
                            key = { index, (podcast, progress) -> "podcast:${podcast.id}:${progress.episode.id}:$index" },
                        ) { _, (podcast, progress) ->
                            // Apple's `VeyraPodcastsHomeRow.card`: vierkant artwork (150), cyaan
                            // voortgangsbalk, afleveringstitel (14 semibold) en podcastnaam (12,
                            // secundair) -- geen glazen tekstbalk en geen "nog X min" in de ondertitel.
                            PodcastCardMenu(podcasts, podcast, progress) {
                                PodcastHomeCard(
                                    episodeTitle = progress.episode.title,
                                    podcastTitle = podcast.title,
                                    artworkUrl = progress.episode.artworkUrl ?: podcast.artworkUrl,
                                    progress = progress.fraction,
                                    isVideo = progress.episode.isVideo,
                                    onClick = { onPlayPodcast(podcast, progress) },
                                )
                            }
                        }
                    }
                }
            }
        }
        // "Podcasts: nieuwe afleveringen" (Apple: `BentoTile.podcastsNieuw`): de nieuwste
        // afleveringen van je podcasts van de laatste twee weken, met de voortgang als je al
        // begonnen was; een tik start de aflevering in de podcastspeler.
        HomeRow.PodcastsNew -> if (podcastNew.isNotEmpty()) {
            block("podcastsNew") {
                HomeSection(
                    title = "Podcasts: nieuwe afleveringen",
                    count = podcastNew.size,
                    onAction = { onNavigate(VeyraDestination.Podcasts) },
                ) {
                    HomeRail {
                        itemsIndexed(
                            items = podcastNew,
                            key = { index, (podcast, progress) -> "podcast-new:${podcast.id}:${progress.episode.id}:$index" },
                        ) { _, (podcast, progress) ->
                            PodcastCardMenu(podcasts, podcast, progress) {
                                PodcastHomeCard(
                                    episodeTitle = progress.episode.title,
                                    podcastTitle = podcast.title,
                                    artworkUrl = progress.episode.artworkUrl ?: podcast.artworkUrl,
                                    progress = progress.fraction,
                                    isVideo = progress.episode.isVideo,
                                    onClick = { onPlayPodcast(podcast, progress) },
                                )
                            }
                        }
                    }
                }
            }
        }
        HomeRow.Upcoming -> if (showUpcoming && visibleUpcoming.isNotEmpty()) {
            // Apple's Now-groep `home-upcoming` (`VeyraHomeGroups.swift`): hoogstens twintig
            // kaarten, en de teller in de kop is het aantal dat getoond wordt.
            val upcomingRow = visibleUpcoming.take(20)
            block("upcoming") {
                HomeSection(title = "Binnenkort", count = upcomingRow.size) {
                    HomeRail {
                        itemsIndexed(
                            items = upcomingRow,
                            key = { index, card -> "upcoming:${card.entry.reminder.titleKey}:$index" },
                        ) { _, card ->
                            val dismissId = NowDismissals.upcomingId(card.entry.reminder.titleKey)
                            val (dismiss, snooze) = dismissMenuForId(dismissId)
                            val reminder = card.entry.reminder
                            val hideKey = HiddenTitlesStore.key(reminder.tmdbId, reminder.isMovie)
                            val menuItem = reminder.toCatalogItem()
                            val (queueLabel, queueAction) = queueMenuAction(menuItem)
                            val (followLabel, followAction) = followMenuAction(menuItem)
                            HomeCardMenu(
                                // Apple: "Herinner mij · <titel>" bovenaan het kaartmenu van Binnenkort.
                                onRemind = reminders?.let { store ->
                                    {
                                        if (store.find(reminder.titleKey) != null) {
                                            store.remove(reminder.titleKey)
                                        } else {
                                            store.put(reminder)
                                        }
                                        onPersonalChange()
                                    }
                                },
                                remindLabel = "Herinner mij · ${reminder.title}",
                                onHideContinue = hideKey?.let { key ->
                                    {
                                        hiddenTitles?.hide(key, reminder.title)
                                        onPersonalChange()
                                    }
                                },
                                onInterested = interestedFor(dismissId),
                                onDismiss = dismiss,
                                onSnooze = snooze,
                                onQueue = queueAction,
                                queueLabel = queueLabel,
                                onFollow = followAction,
                                followLabel = followLabel,
                                onSimilar = onOpenSimilar?.let { cb -> { cb(menuItem) } },
                                onArtwork = onOpenArtwork?.let { cb -> { cb(menuItem) } },
                                onUnhide = unhideMenuAction(reminder.tmdbId, reminder.isMovie),
                                onPrivacy = privacyMenuAction(menuItem).second,
                                privacyLabel = privacyMenuAction(menuItem).first,
                                onEditRow = rowEditAction(HomeRow.Upcoming),
                            ) {
                                WideCard(
                                    artUrl = card.artUrl,
                                    logoUrl = card.logoUrl,
                                    title = card.entry.reminder.title,
                                    subtitle = card.entry.detail,
                                    captionTrailing = card.entry.dateLabel,
                                    seasonMark = SeasonMark.resolved(
                                        explicit = card.entry.reminder.seasonMark,
                                        episodeCode = card.entry.reminder.episodeCode,
                                    ),
                                    // Apple's `UpcomingBentoCard.startsSoon`: binnen 30 minuten begint de
                                    // uitzending, dan een rode badge en een rood urgent kader.
                                    startsSoon = HomeLogic.startsSoon(card.entry.reminder.airAt, nowMillis),
                                    onClick = { onOpenItem(card.entry.reminder.toCatalogItem()) },
                                )
                            }
                        }
                    }
                }
            }
        }
        // TV-gids (Apple: `homeBlocks` zet `now-guide` direct na "Verder kijken" en "Binnenkort"):
        // de laatst bekeken zenders met wat er nu loopt en wat er daarna komt.
        HomeRow.Guide -> if (guideRows.isNotEmpty()) {
            block("guide") {
                HomeTvGuideSection(
                    rows = guideRows,
                    nowMillis = nowMillis,
                    onPlay = { channel, programme, programmes -> playProgramme(channel, programme, programmes) },
                    onPlayFromStart = { channel, programme, programmes ->
                        playProgramme(channel, programme, programmes, fromStart = true)
                    },
                    onOpenGuide = { onNavigate(VeyraDestination.Live) },
                    favoriteChannelIds = iptvStore?.state?.favoriteChannelIds.orEmpty().toSet(),
                    onToggleFavorite = { channel -> iptvStore?.toggleFavoriteChannel(channel.id) },
                    onHideChannel = { channel -> iptvStore?.setChannelHidden(channel.id, true) },
                    isFollowing = { title -> watchMemory?.isFollowing(title) == true },
                    onToggleFollow = { title ->
                        val memory = watchMemory
                        if (memory != null) {
                            if (memory.isFollowing(title)) memory.unfollow(title) else memory.follow(title)
                            onPersonalChange()
                        }
                    },
                    modifier = Modifier.padding(horizontal = HomePagePadding),
                )
            }
        }
        // "Mijn rij" (Apple: `homeBlocks` zet `now-queue` na de gids en vóór de getimede rijen):
        // een korte lijst titels die je straks wilt kijken, met het nummer en het kruisje op het
        // beeld; verplaatsen gaat via het rechterklikmenu ("Omhoog", "Omlaag"), zoals Apple's
        // `queueCard`. De kaart opent de titel.
        HomeRow.Queue -> if (showNowQueue && queue.isNotEmpty()) {
            block("queue") {
                HomeSection(title = "Mijn rij", count = queue.size) {
                    HomeRail {
                        itemsIndexed(items = queue, key = { index, entry -> "queue:${entry.id}:$index" }) { _, entry ->
                            val index = queue.indexOf(entry)
                            // Apple's `queueCard` contextMenu: Omhoog, Omlaag (uitgegrijsd aan de
                            // uiteinden) en Haal uit mijn rij. Zelfde menu als op de Now-pagina.
                            HomeCardMenu(
                                onMoveUp = { onQueueMove(entry.id, -1) },
                                canMoveUp = index > 0,
                                onMoveDown = { onQueueMove(entry.id, 1) },
                                canMoveDown = index < queue.lastIndex,
                                onRemove = { onQueueRemove(entry.id) },
                                onUnhide = unhideMenuAction(entry.tmdbId, entry.isMovie),
                            ) {
                                WideCard(
                                    artUrl = entry.backdropUrl,
                                    logoUrl = entry.logoUrl,
                                    title = entry.title,
                                    subtitle = entry.detail,
                                    queueNumber = index + 1,
                                    onRemove = { onQueueRemove(entry.id) },
                                    onClick = { onQueueOpen(entry) },
                                )
                            }
                        }
                    }
                }
            }
        }
        // De tijdvakgroepen van Apple's Now-pagina (`VeyraNowGrouping`): "Jouw teams", "Nu",
        // "Later vandaag" en "Zojuist", uit dezelfde wedstrijden en gidsrijen als de livebalkjes
        // en de gids. De kaarten dragen Apple's eigen wegzetsleutels.
        HomeRow.Teams -> if (timedTeams.isNotEmpty()) block("timed-teams") {
            HomeTimedSection(
                title = HomeRow.Teams.title,
                cards = timedTeams,
                now = nowMillis,
                hideScores = sportHideScores,
                onPlaySport = liveChipsPlay,
                onChooseChannel = liveChipsChoose,
                onPlayProgramme = { channel, programme, programmes -> playProgramme(channel, programme, programmes) },
                onDismissNow = onDismissNow,
            )
        }
        HomeRow.Now -> if (timedNow.isNotEmpty()) block("timed-now") {
            HomeTimedSection(
                title = HomeRow.Now.title,
                cards = timedNow,
                now = nowMillis,
                hideScores = sportHideScores,
                onPlaySport = liveChipsPlay,
                onChooseChannel = liveChipsChoose,
                onPlayProgramme = { channel, programme, programmes -> playProgramme(channel, programme, programmes) },
                onDismissNow = onDismissNow,
            )
        }
        HomeRow.LaterToday -> if (timedSoon.isNotEmpty()) block("timed-soon") {
            HomeTimedSection(
                title = HomeRow.LaterToday.title,
                cards = timedSoon,
                now = nowMillis,
                hideScores = sportHideScores,
                onPlaySport = liveChipsPlay,
                onChooseChannel = liveChipsChoose,
                onPlayProgramme = { channel, programme, programmes -> playProgramme(channel, programme, programmes) },
                onDismissNow = onDismissNow,
            )
        }
        HomeRow.Recent -> if (timedRecent.isNotEmpty()) block("timed-recent") {
            HomeTimedSection(
                title = HomeRow.Recent.title,
                cards = timedRecent,
                now = nowMillis,
                hideScores = sportHideScores,
                onPlaySport = liveChipsPlay,
                onChooseChannel = liveChipsChoose,
                onPlayProgramme = { channel, programme, programmes -> playProgramme(channel, programme, programmes) },
                onDismissNow = onDismissNow,
            )
        }
        // "Aanbevolen voor jou" (Apple's Now-groep `home-foryou`, VeyraHomeGroups.swift): kaarten
        // van 230 met de redenregel in de balk, net als Verder kijken en Binnenkort. De mozaïek
        // (`VeyraMosaicSection`) hoort bij de oude Home-tegels op de iPhone, niet bij de Now-pagina
        // die op de Mac en Apple TV Home is.
        HomeRow.Recommended -> if (visibleRecommended.isNotEmpty()) {
            block("recommended") {
                HomeSection(title = "Aanbevolen voor jou", count = visibleRecommended.size) {
                    HomeRail {
                        itemsIndexed(items = visibleRecommended, key = { index, item -> "recommended:${item.key}:$index" }) { _, item ->
                            val (dismiss, snooze) = dismissMenu(item)
                            val (queueLabel, queueAction) = queueMenuAction(item)
                            val (followLabel, followAction) = followMenuAction(item)
                            HomeCardMenu(
                                onInterested = judgedInterest(item),
                                onDismiss = judgedDismiss(item, dismiss),
                                why = state.recommendedReasons[item.key],
                                onFeedback = feedbackFor(item),
                                onSnooze = snooze,
                                onQueue = queueAction,
                                queueLabel = queueLabel,
                                onFollow = followAction,
                                followLabel = followLabel,
                                onSimilar = onOpenSimilar?.let { cb -> { cb(item) } },
                                onArtwork = onOpenArtwork?.let { cb -> { cb(item) } },
                                onUnhide = unhideMenuAction(item.id.toLong().takeIf { it > 0 }, item.kind == MediaKind.Movie),
                                onPrivacy = privacyMenuAction(item).second,
                                privacyLabel = privacyMenuAction(item).first,
                                onEditRow = rowEditAction(HomeRow.Recommended),
                            ) {
                                WideCard(
                                    artUrl = item.cardUrl(780),
                                    title = item.title,
                                    subtitle = HomeLogic.recommendationDetail(item),
                                    onClick = { onOpenItem(item) },
                                    watched = item.watchedState(watchedKeys),
                                )
                            }
                        }
                    }
                }
            }
        }
        HomeRow.MoreLike -> if (visibleMoreLike.isNotEmpty() && state.moreLikeTitle.isNotBlank()) {
            block("morelike") {
                HomeSection(title = "Meer zoals ${state.moreLikeTitle}", count = visibleMoreLike.size) {
                    HomeRail {
                        itemsIndexed(items = visibleMoreLike, key = { index, item -> "morelike:${item.key}:$index" }) { _, item ->
                            val (dismiss, snooze) = dismissMenu(item)
                            val (queueLabel, queueAction) = queueMenuAction(item)
                            val (followLabel, followAction) = followMenuAction(item)
                            HomeCardMenu(
                                onInterested = judgedInterest(item),
                                onDismiss = judgedDismiss(item, dismiss),
                                why = "Lijkt op ${state.moreLikeTitle}, dat je pas keek",
                                onFeedback = feedbackFor(item),
                                onSnooze = snooze,
                                onQueue = queueAction,
                                queueLabel = queueLabel,
                                onFollow = followAction,
                                followLabel = followLabel,
                                onSimilar = onOpenSimilar?.let { cb -> { cb(item) } },
                                onArtwork = onOpenArtwork?.let { cb -> { cb(item) } },
                                onUnhide = unhideMenuAction(item.id.toLong().takeIf { it > 0 }, item.kind == MediaKind.Movie),
                                onPrivacy = privacyMenuAction(item).second,
                                privacyLabel = privacyMenuAction(item).first,
                                onEditRow = rowEditAction(HomeRow.MoreLike),
                            ) {
                                WideCard(
                                    artUrl = item.cardUrl(780),
                                    title = item.title,
                                    // Apple's `home-morelike` (VeyraHomeGroups.swift) toont onder
                                    // "Meer zoals" alleen het jaartal, niet jaar én genre.
                                    subtitle = item.year.orEmpty(),
                                    onClick = { onOpenItem(item) },
                                    watched = item.watchedState(watchedKeys),
                                )
                            }
                        }
                    }
                }
            }
        }
        // "Omdat je dit keek" (Apple: `BentoTile.smaak`, `VeyraHomeTasteRail`): posters van
        // goed beoordeelde titels uit je smaak, met de kop "Omdat je <titel> keek".
        HomeRow.Taste -> if (showNowTaste && visibleTaste.isNotEmpty()) {
            block("taste") {
                val hasHeader = state.tasteTitle.isNotBlank()
                HomeSection(
                    title = state.tasteTitle,
                    subtitle = state.tasteSubtitle.takeIf { hasHeader && it.isNotBlank() },
                    count = if (hasHeader) visibleTaste.size else null,
                    onAction = if (hasHeader) state.tasteSeed?.let { seed -> onOpenSimilar?.let { cb -> { cb(seed) } } } else null,
                    showHeader = hasHeader,
                ) {
                    HomeRail {
                        itemsIndexed(items = visibleTaste, key = { index, item -> "taste:${item.key}:$index" }) { _, item ->
                            val (dismiss, snooze) = dismissMenu(item)
                            val (queueLabel, queueAction) = queueMenuAction(item)
                            val (followLabel, followAction) = followMenuAction(item)
                            HomeCardMenu(
                                onInterested = judgedInterest(item),
                                onDismiss = judgedDismiss(item, dismiss),
                                why = listOf(state.tasteTitle, state.tasteSubtitle).filter { it.isNotBlank() }.joinToString(" · "),
                                onFeedback = feedbackFor(item),
                                onSnooze = snooze,
                                onQueue = queueAction,
                                queueLabel = queueLabel,
                                onFollow = followAction,
                                followLabel = followLabel,
                                onSimilar = onOpenSimilar?.let { cb -> { cb(item) } },
                                onArtwork = onOpenArtwork?.let { cb -> { cb(item) } },
                                onUnhide = unhideMenuAction(item.id.toLong().takeIf { it > 0 }, item.kind == MediaKind.Movie),
                                onPrivacy = privacyMenuAction(item).second,
                                privacyLabel = privacyMenuAction(item).first,
                                onEditRow = rowEditAction(HomeRow.Taste),
                            ) {
                                PosterCard(
                                    item = item,
                                    genre = HomeLogic.genreLabel(item.kind, item.genreIds),
                                    watched = item.watchedState(watchedKeys),
                                    onClick = { onOpenItem(item) },
                                    modifier = Modifier.width(PosterCardWidth),
                                )
                            }
                        }
                    }
                }
            }
        }
        // Sport (Apple: `BentoTile.sport`, "Live sport en competities"): "Favorieten" en per
        // aangezette sport de wedstrijdkaarten, met de kop "Sport" en de tellers live/komende.
        HomeRow.Sport -> if (showNowSport && sportsStore != null && sportEvents.isNotEmpty()) {
            block("sport") {
                HomeSportRow(
                    events = sportEvents,
                    now = sportNow,
                    store = sportsStore,
                    onOpenSports = onOpenSports,
                )
            }
        }
        // Streamingdiensten (Apple: `nowScreenHomeGroups` groep `home-streaming`, op Home na de
        // aanbevelingen en vóór "Nieuw op je zenders"): het TMDB-logo past in de kaart, geen label
        // boven de kaart en de dienstnaam in de tekstbalk.
        // "IPTV films" (Apple: `BentoTile.iptvFilms`, "Nieuw toegevoegd"): de laatst toegevoegde
        // films van de Xtream-providers als posters met de provider als bronlabel.
        HomeRow.IptvFilms -> if (iptvFilms.isNotEmpty()) {
            block("iptvFilms") {
                HomeSection(title = "IPTV films", subtitle = "Nieuw toegevoegd", count = iptvFilms.size) {
                    HomeRail {
                        itemsIndexed(items = iptvFilms, key = { index, film -> "iptv-film:${film.id}:$index" }) { _, film ->
                            PosterCard(
                                item = iptvCatalogItem(
                                    title = film.title,
                                    kind = MediaKind.Movie,
                                    tmdbId = film.tmdbId,
                                    year = film.year?.toString(),
                                    rating = film.rating,
                                    poster = film.poster,
                                ),
                                sourceLabel = film.providerName,
                                onClick = { onOpenIptvFilm(film) },
                                modifier = Modifier.width(PosterCardWidth),
                            )
                        }
                    }
                }
            }
        }
        // "IPTV series" (Apple: `BentoTile.iptvSeries`, "Nieuw toegevoegd"): hetzelfde voor de
        // seriebibliotheek van de providers.
        HomeRow.IptvSeries -> if (iptvSeries.isNotEmpty()) {
            block("iptvSeries") {
                HomeSection(title = "IPTV series", subtitle = "Nieuw toegevoegd", count = iptvSeries.size) {
                    HomeRail {
                        itemsIndexed(items = iptvSeries, key = { index, show -> "iptv-series:${show.id}:$index" }) { _, show ->
                            val item = iptvCatalogItem(
                                title = show.title,
                                kind = MediaKind.Series,
                                tmdbId = show.tmdbId,
                                year = show.year?.toString(),
                                rating = show.rating,
                                poster = show.poster,
                            )
                            PosterCard(
                                item = item,
                                sourceLabel = show.providerName,
                                watched = item.watchedState(watchedKeys),
                                onClick = { onOpenIptvSeries(show) },
                                modifier = Modifier.width(PosterCardWidth),
                            )
                        }
                    }
                }
            }
        }
        HomeRow.Streaming -> if (providers.isNotEmpty()) {
            block("streaming") {
                HomeSection(title = "Streamingdiensten", count = providers.size) {
                    HomeRail {
                        itemsIndexed(items = providers, key = { index, provider -> "stream:${provider.id}:$index" }) { _, provider ->
                            // Apple's `home-streaming` menuContent: "Alles van <dienst> tonen".
                            HomeCardMenu(
                                onShowAll = { onOpenStreaming(provider) },
                                showAllLabel = "Alles van ${provider.name} tonen",
                                onEditRow = rowEditAction(HomeRow.Streaming),
                            ) {
                                WideCard(
                                    artUrl = provider.artUrl,
                                    title = provider.name,
                                    subtitle = null,
                                    onClick = { onOpenStreaming(provider) },
                                    logoFit = true,
                                    logoWhite = streamingLogosWhite,
                                )
                            }
                        }
                    }
                }
            }
        }
        HomeRow.NewOnChannels -> if (showNowNewOnChannels && (newOnChannelsUpcoming.isNotEmpty() || iptvChosenSeries.isNotEmpty())) {
            block("newonchannels") {
                if (newOnChannelsUpcoming.isNotEmpty()) {
                    HomeSection(title = "Nieuw op je zenders", count = newOnChannelsUpcoming.size) {
                        HomeRail {
                            itemsIndexed(
                                items = newOnChannelsUpcoming,
                                key = { index, card -> "newchan:${card.programme.id}:$index" },
                            ) { _, card ->
                                val live = card.programme.start <= nowMillis && nowMillis < card.programme.end
                                // Apple's `home-newchan`-menu (`VeyraFollowProgrammeButton`): "Volg dit
                                // programma" / "Niet meer volgen".
                                val title = card.programme.title
                                val following = watchMemory?.isFollowing(title) == true
                                HomeCardMenu(
                                    onFollow = watchMemory?.let { store ->
                                        {
                                            if (store.isFollowing(title)) store.unfollow(title) else store.follow(title)
                                            onPersonalChange()
                                        }
                                    },
                                    followLabel = if (following) "Niet meer volgen" else "Volg dit programma",
                                    onEditRow = rowEditAction(HomeRow.NewOnChannels),
                                ) {
                                    WideCard(
                                        artUrl = null,
                                        title = title,
                                        subtitle = "${card.channel.name} · ${card.programme.label}",
                                        // Apple kleurt het label van een lopende uitzending rood en laat
                                        // de tijd dan weg (`tagColor: item.isLive ? red : cyan`,
                                        // `trailing: item.isLive ? nil : timeText(...)`).
                                        captionTag = "Nieuw op je zenders",
                                        captionTagLive = live,
                                        captionTrailing = if (live) null else HomeLogic.airingTime(card.programme.start, now),
                                        backdropIcon = Icons.Filled.SmartDisplay,
                                        onClick = { playNewProgramme(card) },
                                    )
                                }
                            }
                        }
                    }
                }
                // "Nieuw in je gekozen series" (Apple: `VeyraNewVODSeriesRow`), onder de nieuwe
                // uitzendingen: de series uit de seriecategorieën die je zelf koos.
                if (iptvChosenSeries.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    HomeSection(title = "Nieuw in je gekozen series", count = iptvChosenSeries.size) {
                        HomeRail {
                            itemsIndexed(
                                items = iptvChosenSeries,
                                key = { index, series -> "chosenSeries:${series.id}:$index" },
                            ) { _, series ->
                                PosterCard(
                                    item = CatalogItem(
                                        id = (series.tmdbId ?: 0L).toInt(),
                                        kind = MediaKind.Series,
                                        title = series.title,
                                        overview = series.plot.orEmpty(),
                                        posterPath = null,
                                        backdropPath = null,
                                        posterUrlOverride = series.poster,
                                        year = series.year?.toString(),
                                        rating = series.rating,
                                    ),
                                    onClick = { onOpenIptvSeries(series) },
                                    sourceLabel = series.providerName,
                                    modifier = Modifier.width(PosterCardWidth),
                                )
                            }
                        }
                    }
                }
            }
        }
        HomeRow.NewOnChannelsPast -> if (showNowNewOnChannels && newOnChannelsPast.isNotEmpty()) {
            block("newonchannelspast") {
                HomeSection(title = "Nieuw afgelopen 2 weken", count = newOnChannelsPast.size) {
                    HomeRail {
                        itemsIndexed(
                            items = newOnChannelsPast,
                            key = { index, card -> "newpast:${card.programme.id}:$index" },
                        ) { _, card ->
                            // Apple's `home-newpast`-menu (`VeyraFollowProgrammeButton`): "Volg dit
                            // programma" / "Niet meer volgen".
                            val title = card.programme.title
                            val following = watchMemory?.isFollowing(title) == true
                            HomeCardMenu(
                                onFollow = watchMemory?.let { store ->
                                    {
                                        if (store.isFollowing(title)) store.unfollow(title) else store.follow(title)
                                        onPersonalChange()
                                    }
                                },
                                followLabel = if (following) "Niet meer volgen" else "Volg dit programma",
                                onEditRow = rowEditAction(HomeRow.NewOnChannelsPast),
                            ) {
                                WideCard(
                                    artUrl = null,
                                    title = title,
                                    subtitle = "${card.channel.name} · ${card.programme.label}",
                                    captionTag = "Nieuw afgelopen 2 weken",
                                    captionTrailing = HomeLogic.airingTime(card.programme.start, now),
                                    backdropIcon = Icons.Filled.SmartDisplay,
                                    onClick = { playNewProgramme(card) },
                                )
                            }
                        }
                    }
                }
            }
        }
        // "Je volgt" (Apple: `BentoTile.jeVolgt`, `VeyraFollowingHomeRow`): gevolgde titels die je
        // nog niet kijkt, als kaart met de zender en de volgende uitzending (of "Geen uitzending
        // gepland"). Nu bezig start de zender; anders opent de kaart de titelpagina als TMDB hem kent.
        HomeRow.Following -> if (followedCards.isNotEmpty()) {
            block("following") {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = HomePagePadding)) {
                    Text(
                        text = "Je volgt",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(
                            items = followedCards,
                            key = { index, card -> "follow:${card.entry.key}:$index" },
                        ) { _, card ->
                            val airing = card.programme
                            val row = card.row
                            val live = airing != null && airing.start <= nowMillis
                            // Apple's `VeyraFollowingHomeRow` geeft elke kaart een contextmenu met
                            // "Niet meer volgen" (destructief, het hartje eraf).
                            HomeCardMenu(
                                onFollow = watchMemory?.let { store ->
                                    {
                                        store.unfollow(card.entry.title)
                                        onPersonalChange()
                                    }
                                },
                                followLabel = "Niet meer volgen",
                                onUnhide = unhideMenuAction(card.entry.tmdbId, false),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .width(200.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(VeyraColors.surface)
                                        .clickable {
                                            when {
                                                live && row != null && airing != null -> playProgramme(row.channel, airing, row.programmes)
                                                (card.entry.tmdbId ?: 0L) > 0L -> onOpenItem(
                                                    CatalogItem(
                                                        id = card.entry.tmdbId!!.toInt(),
                                                        kind = MediaKind.Series,
                                                        title = card.entry.title,
                                                        overview = "",
                                                        posterPath = null,
                                                        backdropPath = null,
                                                        year = null,
                                                        rating = null,
                                                    ),
                                                )
                                                airing != null && row != null -> playProgramme(row.channel, airing, row.programmes)
                                            }
                                        }
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = card.entry.title,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (airing != null && row != null) {
                                        Text(
                                            text = row.channel.name,
                                            color = Color.White.copy(alpha = 0.60f),
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (live) "Nu bezig" else guideTimeFormat.format(
                                                Instant.ofEpochMilli(airing.start).atZone(ZoneId.systemDefault()),
                                            ),
                                            color = VeyraColors.cyan,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                        )
                                    } else {
                                        Text(
                                            text = "Geen uitzending gepland",
                                            color = Color.White.copy(alpha = 0.60f),
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        HomeRow.Collections -> if (state.collections.isNotEmpty()) {
            block("collections") {
                // Apple's Now-groep `home-collections`: titel "COLLECTIES" met telling, zonder
                // "Alles"-knop (het overzicht staat in de zijbalk); geen label boven de kaart.
                HomeSection(title = "Collecties", count = state.collections.size) {
                    HomeRail {
                        itemsIndexed(items = state.collections, key = { index, card -> "collection:${card.id}:$index" }) { _, card ->
                            // Apple's Now-groep `home-collections` (`VeyraHomeGroups.swift`): een gewone
                            // Now-kaart van 230 met het collectiebeeld in 16:9, en in de glazen
                            // tekstbalk de naam met daaronder "N titels". Geen label boven de kaart en
                            // geen bekeken-merkteken: die horen bij `VeyraYourCollectionsSection` op
                            // de oude iPhone-Home, niet bij de Now-pagina.
                            WideCard(
                                artUrl = card.artUrl,
                                title = card.name,
                                subtitle = HomeLogic.collectionCount(card.count),
                                onClick = { onOpenCollection(card.id) },
                            )
                        }
                    }
                }
            }
        }
        // "Verder met je collecties" (Apple: `VeyraContinueCollectionsSection`): een collectie
        // waarin je al minstens één titel zag en nog minstens één titel mist, met hoeveel je er
        // van zag, de voortgangsbalk en de volgende titel die je nog moet zien.
        HomeRow.ContinueCollections -> {
            val candidates = state.collections.mapNotNull { card ->
                val items = card.items
                if (items.isEmpty()) return@mapNotNull null
                val watchedCount = items.count { it.toCatalogItem().watchedState(watchedKeys) == WatchedState.Watched }
                if (watchedCount <= 0 || watchedCount >= items.size) return@mapNotNull null
                val next = items.firstOrNull { it.toCatalogItem().watchedState(watchedKeys) != WatchedState.Watched }
                ContinueCollectionCardData(card, watchedCount, next?.title)
            }
            if (candidates.isNotEmpty()) {
                block("continueCollections") {
                    HomeSection(title = "Verder met je collecties", count = candidates.size) {
                        HomeRail {
                            itemsIndexed(
                                items = candidates,
                                key = { index, data -> "continue-collection:${data.card.id}:$index" },
                            ) { _, data ->
                                ContinueCollectionCard(
                                    data = data,
                                    onClick = { onOpenCollection(data.card.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
        HomeRow.Watchlist -> if (state.watchlist.isNotEmpty()) {
            block("watchlist") {
                // Apple's `VeyraWatchlistSection`: hoogstens twintig, zonder lege kop als de lijst leeg is.
                HomeSection(title = "Kijklijst", count = state.watchlist.size) {
                    HomeRail {
                        itemsIndexed(items = state.watchlist, key = { index, item -> "watchlist:${item.key}:$index" }) { _, item ->
                            // Apple's `VeyraHomeWatchlistSection`: rechtsklik "Verwijderen van kijklijst"
                            // haalt de titel van de kijklijst (en uit Kronix' lijst, en van Trakt).
                            HomeCardMenu(
                                onRemove = onRemoveFromWatchlist?.let { remove -> { remove(item) } },
                                removeLabel = "Verwijderen van kijklijst",
                                onUnhide = unhideMenuAction(item.id.toLong().takeIf { it > 0 }, item.kind == MediaKind.Movie),
                                onEditRow = rowEditAction(HomeRow.Watchlist),
                            ) {
                                PosterCard(
                                    item = item,
                                    onClick = { onOpenItem(item) },
                                    streamAvailable = ShelfSourceIndex.hasSource(item),
                                    watched = item.watchedState(watchedKeys),
                                    modifier = Modifier.width(PosterCardWidth),
                                )
                            }
                        }
                    }
                }
            }
        }
        HomeRow.Shared -> if (kronixActive && sharedItems.isNotEmpty()) {
            block("shared") {
                // Apple's Now-groep `home-shared` (`VeyraHomeGroups.swift`): brede kaarten van 230
                // met het label "GEDEELD DOOR VRIENDEN" boven het beeld, de poster als beeld (vol
                // uitgesneden), in de balk de titel en "van <naam>", en rechtsklik "Zet in
                // kijklijst"/"Haal van kijklijst" plus "Verwijder".
                HomeSection(title = "Gedeeld door vrienden", count = sharedItems.size) {
                    HomeRail {
                        itemsIndexed(items = sharedItems, key = { index, shared -> "shared:${shared.contentID}:$index" }) { _, shared ->
                            val item = KronixSocialRule.mediaItem(shared.contentID, shared.title, shared.poster)
                            if (item != null) {
                                val store = watchlistStore
                                HomeCardMenu(
                                    onWatchlist = store?.let { saved ->
                                        {
                                            saved.toggle(item)
                                            onPersonalChange()
                                        }
                                    },
                                    watchlistLabel = if (store?.contains(item) == true) {
                                        "Haal van kijklijst"
                                    } else {
                                        "Zet in kijklijst"
                                    },
                                    onUnhide = unhideMenuAction(item.id.toLong().takeIf { it > 0 }, item.kind == MediaKind.Movie),
                                    onDelete = { scope.launch { social?.hideSharedItem(shared) } },
                                    onEditRow = rowEditAction(HomeRow.Shared),
                                ) {
                                    WideCard(
                                        artUrl = item.posterUrl(),
                                        title = item.title,
                                        subtitle = shared.from.takeIf { it.isNotBlank() }?.let { "van $it" },
                                        captionTag = "Gedeeld door vrienden",
                                        watched = item.watchedState(watchedKeys),
                                        onClick = {
                                            val controller = social
                                            if (controller != null) {
                                                val rec = controller.inbox.firstOrNull { it.contentID == shared.contentID }
                                                if (rec != null) scope.launch { controller.markRead(rec) }
                                            }
                                            onOpenItem(item)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        HomeRow.Friends -> if (kronixActive && friendsCards.isNotEmpty()) {
            block("friends") {
                HomeSection(title = "Wat vrienden kijken", count = friendsCards.size) {
                    HomeRail {
                        itemsIndexed(
                            items = friendsCards,
                            key = { index, entry -> "friend:${entry.first.handle}:${entry.third.key}:${entry.second.activity.type}:${entry.second.activity.at}:$index" },
                        ) { _, entry ->
                            val (friend, row, item) = entry
                            val episodes = row.episodes.size
                            SocialPosterCard(
                                item = item,
                                label = if (episodes > 1) "${friend.displayName} · $episodes afleveringen" else friend.displayName,
                                isNew = false,
                                watched = item.watchedState(watchedKeys),
                                onClick = { onOpenItem(item) },
                                onRemove = null,
                                modifier = Modifier.width(PosterCardWidth),
                            )
                        }
                    }
                }
            }
        }
        // Het blok "Eigen planken" levert geen eigen rij meer op: elke plank staat als eigen rij in
        // de volgorde (`HomeSectionEntry.Shelf`), met dit blok als plek en hoofdschakelaar.
        HomeRow.Shelves -> Unit
        // "Trending" (Apple: `BentoTile.trending`, `VeyraDiscoveryFlow`): TMDB's weektrend als
        // flow met een grote kaart (480x268, clearlogo met jaar, soort en genre) en kleine
        // buurtegels (128x268); een tik op een kleine kaart haalt hem naar voren.
        HomeRow.Trending -> if (state.trending.isNotEmpty()) {
            block("trending") {
                HomeSection(title = "Trending", count = state.trending.size) {
                    HomeDiscoveryFlow(
                        items = state.trending,
                        logos = state.trendingLogos,
                        onOpenItem = onOpenItem,
                    )
                }
            }
        }
        // "Nieuwe films" (Apple: `BentoTile.releasesFilms`, "Recent uitgebracht"): nieuw
        // uitgebrachte films van TMDB met dezelfde posterverrijking als elke andere poster.
        HomeRow.ReleasesFilms -> if (showNowReleases && state.newFilms.isNotEmpty()) {
            block("releasesFilms") {
                HomeSection(title = "Nieuwe films", subtitle = "Recent uitgebracht", count = state.newFilms.size) {
                    HomeRail {
                        itemsIndexed(items = state.newFilms, key = { index, item -> "release-film:${item.key}:$index" }) { _, item ->
                            PosterCard(
                                item = item,
                                genre = HomeLogic.genreLabel(item.kind, item.genreIds),
                                watched = item.watchedState(watchedKeys),
                                onClick = { onOpenItem(item) },
                                modifier = Modifier.width(PosterCardWidth),
                            )
                        }
                    }
                }
            }
        }
        // "Nieuwe series" (Apple: `BentoTile.releasesSeries`, "Recent uitgebracht"): hetzelfde
        // venster voor series (60 dagen).
        HomeRow.ReleasesSeries -> if (showNowReleases && state.newSeries.isNotEmpty()) {
            block("releasesSeries") {
                HomeSection(title = "Nieuwe series", subtitle = "Recent uitgebracht", count = state.newSeries.size) {
                    HomeRail {
                        itemsIndexed(items = state.newSeries, key = { index, item -> "release-series:${item.key}:$index" }) { _, item ->
                            PosterCard(
                                item = item,
                                genre = HomeLogic.genreLabel(item.kind, item.genreIds),
                                watched = item.watchedState(watchedKeys),
                                onClick = { onOpenItem(item) },
                                modifier = Modifier.width(PosterCardWidth),
                            )
                        }
                    }
                }
            }
        }
        HomeRow.MusicVideos -> if (musicVideos != null) {
            block("musicvideos") {
                MusicVideoHomeShelf(
                    store = musicVideos,
                    onOpen = onOpenMusic,
                    modifier = Modifier.padding(horizontal = HomePagePadding),
                )
            }
        }
        }
        }
        }
        }
        }
        // Het venster "Rij bewerken…" (Apple: `VeyraRowEditSheet`): staat bovenop de lijst zodra
        // een kaart op een rij het opent.
        editingRow?.let { (key, title) ->
            val applyLayout = onHomeLayoutChange
            if (applyLayout != null) {
                HomeRowEditDialog(
                    key = key,
                    title = title,
                    layout = homeLayout,
                    onApply = applyLayout,
                    onDismiss = { editingRow = null },
                )
            }
        }
    }
}

/**
 * De horizontale kaartrij zoals Apple's `horizontalRail` (VeyraNowScreen.swift): een `LazyRow`
 * met 20 punten tussen de kaarten (14 rasterruimte + 6) en 4/8 binnenmarge voor de schaduw en
 * de focusrand, zodat de eerste kaart niet tegen de rand wordt afgesneden.
 */
@Composable
internal fun HomeRail(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
        content = content,
    )
}

/** "HH:mm" voor het tijdslot van een live-uitzending. */
private fun clockOf(ms: Long): String =
    DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

@Composable
internal fun rememberCurrentTime(): LocalDateTime {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            val wait = 60_000L - (System.currentTimeMillis() % 60_000L)
            delay(wait.coerceAtLeast(1_000L))
        }
    }
    return now
}

/**
 * De kop van Home zoals Apple's Now-pagina op de Mac (`VeyraNowScreen.header`): alleen de datum
 * en het uur als opengeklapte menuknop rechtsboven. De symboolknoppen die op de Apple TV in de
 * kop staan, vervallen op de Mac omdat de zijbalk naast het scherm dezelfde bestemmingen al
 * toont (`headerHidesNavigation` + `actionsInSidebar` in VeyraNowScreen.swift); de losse
 * snelknoppenrij die hier eerder stond was dus een tweede menu op één scherm.
 */
@Composable
private fun HomeHeader(now: LocalDateTime, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.weight(1f))
        // Apple's `header(cards:)`: de datumregel houdt 56 punten rechts vrij voor de sluitknop
        // (`padding(.trailing, 56)`), ook op Home waar die knop weg is (Apple: `showsClose == false`).
        ClockPill(now = now, modifier = Modifier.padding(end = 56.dp))
    }
}

/**
 * Datum en uur in de vorm van Apple's `VeyraMenuPill` (Shared/Bento/VeyraMenuButtonStyle.swift),
 * dezelfde vorm als de klok in `VeyraNowScreen.dateLine()`: 50 punten hoog, hoeken 19/6/19/6,
 * witte 6%-onderlaag met een rand van 16% wit, een klok van 19 punten, de tijd in 19 punten vet
 * met vaste cijferbreedte en de datum in 11,5 punten cyaan.
 */
@Composable
fun ClockPill(now: LocalDateTime, modifier: Modifier = Modifier) {
    val side = 50.dp
    val shape = VeyraMenuPillShape
    Row(
        modifier = modifier
            .height(side)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.06f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.AccessTime,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(19.dp),
        )
        Column {
            Text(
                text = HomeLogic.clockText(now),
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Text(
                text = HomeLogic.dateText(now),
                color = VeyraColors.cyan,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

/**
 * De hero bovenaan Home: één doorlopend beeld van rand tot rand (Apple: `VeyraHeroSpotlightView`
 * met `textOnImage` en `fadesIntoPage` op de Now-pagina). De tekst staat linksonder op het beeld,
 * de klok rechtsboven en het beeld vloeit onderaan weg in de pagina. Geen kaart en geen zware
 * verduistering: het artwork houdt zijn eigen kleuren, alleen een zachte scrim onder de tekst.
 */
@Composable
private fun HomeHero(
    items: List<HomeSpotlight>,
    onOpenItem: (CatalogItem) -> Unit,
    onSlideShown: ((CatalogItem) -> Unit)? = null,
    now: LocalDateTime,
    mdbList: MdbListController? = null,
    height: Dp = 600.dp,
    style: HeroStyle = HeroStyle.Fullscreen,
    /** De vaste achtergrond achter de pagina; `null` bij de kaartvorm. */
    stageState: VeyraHeroStageState? = null,
    /** Staat de speler open? Dan draait de hero-carrousel niet door achter de speler (W1477). */
    playerOpen: Boolean = false,
    /** Rechtsklik op de hero: "Interessant" / "Niet interessant" (Apple: hero-menu op "Bekijken"). */
    onInterested: ((CatalogItem) -> Unit)? = null,
    onDismiss: ((CatalogItem) -> Unit)? = null,
    /** "Meer zoals dit" / "Minder zoals dit" en het gewicht achter de andere twee oordelen. */
    onJudge: ((CatalogItem, TitleJudgement) -> Unit)? = null,
    /** De livebalkjes van je favoriete wedstrijden rechts boven op het beeld (Apple: `VeyraHomeLiveMatchCard`). */
    liveMatchChips: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var index by remember(items) { mutableStateOf(0) }
    val safeIndex = if (items.isEmpty()) 0 else index.coerceIn(0, items.lastIndex)

    // Apple's `VeyraHeroCurtain` (26-27 december 2026): na een wissel 1,2 s alleen beeld, daarna
    // alles open, tot 8 s zonder bediening alleen het logo, en bij het openen van de app verborgen
    // tot de eerste handeling.
    var lastInput by remember { mutableLongStateOf(UserActivity.lastInputAt) }
    var touched by remember { mutableStateOf(UserActivity.hasBeenTouched) }
    var freshSince by remember { mutableStateOf<Long?>(null) }
    var stage by remember {
        mutableStateOf(
            if (UserActivity.hasBeenTouched) HeroCurtainStage.Open else HeroCurtainStage.Picture,
        )
    }
    LaunchedEffect(safeIndex, items.size) {
        if (items.isNotEmpty()) freshSince = System.currentTimeMillis()
        lastInput = UserActivity.lastInputAt
        touched = UserActivity.hasBeenTouched
        stage = HeroCurtain.stand(System.currentTimeMillis(), freshSince, lastInput, touched)
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(250L)
            lastInput = UserActivity.lastInputAt
            touched = UserActivity.hasBeenTouched
            stage = HeroCurtain.stand(System.currentTimeMillis(), freshSince, lastInput, touched)
        }
    }

    LaunchedEffect(items.size, items, hovered, style, playerOpen) {
        if (!HomeLogic.shouldRotate(items.size, hovered, playerOpen, style.rotates)) return@LaunchedEffect
        while (true) {
            delay(HomeLogic.ROTATION_SECONDS * 1000L)
            index = HomeLogic.nextIndex(index.coerceIn(0, items.lastIndex), items.size)
        }
    }

    val current = items.getOrNull(safeIndex)?.item
    LaunchedEffect(items, safeIndex) {
        current?.let { onSlideShown?.invoke(it) }
    }
    val stagePicture = current?.let { TmdbImages.hd(it.backdropUrl()) }
    LaunchedEffect(stageState, stagePicture) { stageState?.url = stagePicture }
    LaunchedEffect(stageState, stage) { stageState?.curtain = stage }
    val dismissCallback = onDismiss
    val interestedCallback = onInterested
    NowDismissMenu(
        onDismiss = if (dismissCallback != null && current != null) {
            { onJudge?.invoke(current, TitleJudgement.NotInterested); dismissCallback(current) }
        } else {
            null
        },
        onSnooze = null,
        onInterested = if (interestedCallback != null && current != null) {
            { onJudge?.invoke(current, TitleJudgement.Interested); interestedCallback(current) }
        } else {
            null
        },
        why = items.getOrNull(safeIndex)?.reason,
        onFeedback = if (onJudge != null && current != null) ({ onJudge(current, it) }) else null,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .let { base ->
                    if (style.isCard) {
                        base.padding(horizontal = 40.dp, vertical = 14.dp)
                            .clip(RoundedCornerShape(24.dp))
                    } else {
                        base
                    }
                }
                .hoverable(interaction),
        ) {
            Crossfade(targetState = safeIndex, animationSpec = tween(1200)) { shown ->
                val spot = items[shown.coerceIn(0, items.lastIndex)]
                HeroSlide(
                    spot = spot,
                    onOpen = { onOpenItem(spot.item) },
                    mdbList = mdbList,
                    heroHeight = height,
                    fadesIntoPage = !style.isCard,
                    curtain = stage,
                    stageState = stageState,
                )
            }
            if (items.size > 1 && style.rotates) {
                HeroArrow(
                    symbol = "‹",
                    onClick = { index = safeIndexOf(index - 1, items.size) },
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp),
                )
                HeroArrow(
                    symbol = "›",
                    onClick = { index = safeIndexOf(index + 1, items.size) },
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp),
                )
            }
            // De klok rechtsboven op het beeld (Apple: `heroHeader` → `header(cards:)` met dezelfde
            // 56 punten rechts vrij voor de sluitknop als in de gewone kop).
            Box(modifier = Modifier.align(Alignment.TopEnd).padding(top = 18.dp, end = HomePagePadding + 56.dp)) {
                ClockPill(now = now)
            }
            // De livebalkjes rechts onder de klok, weg van de titel en de knoppen van de hero
            // (Apple: `.padding(.top, 90 * scale + heroTopClearance)`).
            if (liveMatchChips != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 90.dp, end = HomePagePadding + 56.dp),
                ) {
                    liveMatchChips()
                }
            }
        }
    }
}

private fun safeIndexOf(index: Int, size: Int): Int =
    if (size <= 0) 0 else ((index % size) + size) % size

@Composable
private fun HeroArrow(symbol: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.12f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = symbol, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Eén beeld van de hero (Apple: `plainTextOnImageSlide`): het artwork van rand tot rand, met
 * "Bekijken" als cyaan tekstlink, de gegevensregel (jaar · genre · soort), een korte samenvatting
 * en het clearlogo onderaan. Het beeld dooft onderaan weg in de pagina en heeft alleen een zachte
 * scrim onder de tekst, zodat de kleuren van de foto zelf blijven.
 */
@Composable
private fun HeroSlide(
    spot: HomeSpotlight,
    onOpen: () -> Unit,
    mdbList: MdbListController? = null,
    heroHeight: Dp = 600.dp,
    /** Now-pagina op Mac/Windows: het beeld loopt onder de hero door en vloeit daar weg (Apple: `fadesIntoPage`). */
    fadesIntoPage: Boolean = true,
    /** Wat er van de tekst te zien is: alles, alleen het logo, of alleen het beeld. */
    curtain: HeroCurtainStage = HeroCurtainStage.Open,
    stageState: VeyraHeroStageState? = null,
) {
    val item = spot.item
    val textVisible = curtain == HeroCurtainStage.Open
    // Apple's `heroRatings(for:)`: de scores uit MDBList waar een sleutel is, anders de TMDB-score;
    // dezelfde rij als in de catalogus-hero en op de titelpagina (`MetadataRatingsView`, hooguit vijf).
    var scores by remember(item.key) { mutableStateOf<MdbScores?>(null) }
    LaunchedEffect(item.key, mdbList) {
        val controller = mdbList ?: return@LaunchedEffect
        scores = runCatching { controller.scores(item.id.toLong(), item.kind == MediaKind.Movie) }.getOrNull()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onOpen,
            ),
    ) {
        // Schermvullend hangt het beeld achter de pagina (`VeyraHeroStage`); alleen de kaart tekent het zelf.
        if (!fadesIntoPage) {
            // Kaartvorm: het beeld blijft binnen de kaart en dooft daarin weg.
            RemoteImage(
                url = TmdbImages.hd(item.backdropUrl()),
                contentDescription = item.title,
                modifier = Modifier
                    .fillMaxSize()
                    .veyraHeroBackdropBlend()
                    .veyraCinematicHeroVignette(),
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.38f),
                            Color.Black.copy(alpha = 0.12f),
                            Color.Transparent,
                        ),
                    ),
                ),
            )
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(heroHeight * 0.42f)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.28f), VeyraColors.background),
                        ),
                    ),
            )
        }
        // Apple's `cinematicContent` (27 december 2026): geen losse "Bekijken"-link op de Mac (de hele hero
        // is aan te klikken) maar de gegevensregel met leeftijdsgrens, daaronder de cijferrij, drie regels
        // omschrijving op vaste hoogte en het clearlogo onderin. De kolom is 66% van de breedte (320–760).
        val density = LocalDensity.current
        val heroShadow = remember(density) {
            Shadow(
                color = Color.Black.copy(alpha = 0.45f),
                offset = Offset(0f, with(density) { 2.dp.toPx() }),
                blurRadius = with(density) { 8.dp.toPx() },
            )
        }
        val shadowStyle = remember(heroShadow) { TextStyle(shadow = heroShadow) }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                // De tekst vervaagt terwijl de pagina scrolt (Apple: `VeyraHeroScrollFade`).
                .graphicsLayer { alpha = stageState?.textOpacity(heroHeight.toPx()) ?: 1f }
                // Apple's `heroTextBottom`: 12 op de Mac, zodat het logo vlak boven de eerste rij staat.
                .padding(start = HomePagePadding, end = HomePagePadding, bottom = 12.dp)
                .widthIn(max = 760.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val kind = if (item.kind == MediaKind.Movie) "Film" else "Serie"
            val year = item.year
            val genre = spot.genre.takeIf { it.isNotBlank() }
            LaunchedEffect(item.kind, item.id) {
                if (item.id > 0) PosterEnrichmentStore.loadCertification(item)
            }
            val certification = PosterEnrichmentStore.certification(item.kind, item.id)
            // Apple's `VeyraHeroCurtain`: buiten de rust staat de tekst (reden, gegevens, cijfers en
            // omschrijving) op alpha 1, in rust op 0 zodat alleen het logo overblijft.
            val textAlpha by animateFloatAsState(if (textVisible) 1f else 0f, tween(400), label = "hero-curtain")
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.graphicsLayer { alpha = textAlpha },
            ) {
            // Apple's `reasonLine`: klein, zacht (wit 66%), schaduw zwart 60% radius 3 y 1, hooguit één regel.
            if (!spot.reason.isNullOrBlank()) {
                Text(
                    text = spot.reason,
                    color = Color.White.copy(alpha = 0.66f),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 2.dp),
                    style = TextStyle(
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.6f),
                            offset = Offset(0f, with(density) { 1.dp.toPx() }),
                            blurRadius = with(density) { 3.dp.toPx() },
                        ),
                    ),
                )
            }
            // Apple's gegevensblok: de regel jaar + zes spaties + genre + leeftijdsgrens + "Film"/"Serie"
            // (jaar en soort in cyaan), daaronder de cijferrij. Vaste minimumhoogte (14 × 2,8 = 39) zodat
            // de rest van het blok niet verspringt zolang de scores onderweg zijn.
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(min = 39.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(19.6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                // `accented([jaar, genre], accents: [jaar], separator: "      ")`: na het
                                // jaar drie spaties in plaats van de punt.
                                listOfNotNull(year, genre).forEachIndexed { i, part ->
                                    if (i > 0) append(if (i == 1 && year != null) "   " else "      ")
                                    val accent = i == 0 && year != null
                                    withStyle(SpanStyle(color = if (accent) VeyraColors.cyan else Color.White.copy(alpha = 0.88f))) {
                                        append(part)
                                    }
                                }
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = shadowStyle,
                        )
                        if (!certification.isNullOrEmpty()) {
                            Text(
                                text = certification,
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier
                                    .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(5.dp))
                                    .padding(horizontal = 8.dp, vertical = 1.dp),
                                style = shadowStyle,
                            )
                        }
                    }
                    Text(
                        text = kind,
                        color = VeyraColors.cyan,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        style = shadowStyle,
                    )
                }
                if (scores != null || item.rating != null) {
                    MetadataRatingsRow(scores = scores, fallbackTmdbRating = item.rating, maxItems = 6)
                }
            }
            // Apple's omschrijving: 14 punten, wit 0,9, hooguit drie regels, hooguit 476 breed en met
            // vaste hoogte voor drie regels (`reservesSpace`).
            Text(
                text = item.overview,
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 14.sp,
                lineHeight = 20.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                style = shadowStyle,
                modifier = Modifier.widthIn(max = 476.dp).heightIn(min = 60.dp),
            )
            }
            // Het clearlogo zoals Apple's hero (`cinematicLogo`): een vast vak van 440×110 met het
            // logo onderin. Zonder logo (of zolang het nog niet binnen is) staat de titel er als
            // terugval; het logo wordt hier zelf ook opgezocht, zodat de hero het altijd krijgt.
            val showsLogo = ArtworkOverrides.showsClearLogo && item.id > 0
            if (showsLogo) {
                LaunchedEffect(item.kind, item.id, item.title) {
                    ClearLogoStore.load(item.kind, item.id, item.title)
                }
            }
            val logo = if (showsLogo) ClearLogoStore.cached(item.kind, item.id) ?: spot.logoUrl else null
            // Het logo hangt hier los in een vlak van 440×110; vraag de maat die daarbij past
            // (Apple: `VeyraImageSize.best(for:pixels:)`), zodat het op een groot scherm HD is.
            val logoPixels = remember(density) { VeyraImageSize.pixels(440f, density.density) }
            val logoBitmap = rememberRemoteBitmap(VeyraImageSize.best(logo, logoPixels))
            // In rust (alleen het logo) staat de reden als zachte regel vlak boven het logo, zoals
            // Apple's `restingReason` (commit 9ebfaf09, 27 december 2026): anders hing ze bovenin
            // los in het beeld of verdween ze met de rest van de tekst.
            val restingReasonAlpha by animateFloatAsState(
                if (curtain == HeroCurtainStage.Resting) 1f else 0f,
                tween(400),
                label = "hero-resting-reason",
            )
            // Net na een wissel is er alleen beeld, ook zonder logo.
            val logoAlpha by animateFloatAsState(
                if (curtain == HeroCurtainStage.Picture) 0f else 1f,
                tween(600),
                label = "hero-logo",
            )
            Box(
                contentAlignment = Alignment.BottomStart,
                modifier = Modifier.graphicsLayer { alpha = logoAlpha },
            ) {
                if (logoBitmap != null) {
                    Image(
                        bitmap = logoBitmap,
                        contentDescription = item.title,
                        modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth().height(110.dp),
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.BottomStart,
                    )
                } else {
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = shadowStyle,
                    )
                }
                if (!spot.reason.isNullOrBlank() && restingReasonAlpha > 0.001f) {
                    Text(
                        text = spot.reason,
                        color = Color.White.copy(alpha = 0.66f * restingReasonAlpha),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset(y = (-22).dp),
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.6f * restingReasonAlpha),
                                offset = Offset(0f, with(density) { 1.dp.toPx() }),
                                blurRadius = with(density) { 3.dp.toPx() },
                            ),
                        ),
                    )
                }
            }
        }
    }
}

/**
 * Een rij op Home met de kop van Apple's Now-pagina (`VeyraNowScreen.header`): witte titel,
 * aantal in een cyaan capsule, de knop "Alles" en een rustende lijn. Een ondertitel staat er
 * klein onder, zoals bij "Gedeeld met jou".
 */
/**
 * Een eigen plank op Home zoals Apple's `VeyraBentoShelf`: een kader in de postervorm met de
 * rustende vulling en rand, de titel in cyaan met een gekleurde lijn ernaast, de bronnaam
 * rechts in cyaan, en daaronder de posters in een rij. De maten zijn Apple's compacte plank
 * (de Mac gebruikt `compact: true`: 14 punten binnenmarge, 14 tussen de kaarten, bron 10 punten).
 */
@Composable
private fun BentoShelfPanel(
    title: String,
    subtitle: String?,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .padding(horizontal = HomePagePadding)
            .fillMaxWidth()
            .clip(VeyraPosterShape)
            .background(VeyraFrame.panelFill)
            .border(1.5.dp, VeyraFrame.quiet, VeyraPosterShape)
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title.uppercase(),
                color = VeyraColors.cyan.copy(alpha = 0.85f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            // De lijn tussen titel en bron (Apple: `VeyraSectionTitleLine`).
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(2.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.horizontalGradient(
                            listOf(VeyraColors.ice, VeyraColors.cyan, VeyraColors.red),
                        ),
                    ),
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = VeyraColors.cyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        HomeRail(content = content)
    }
}

@Composable
internal fun HomeSection(
    title: String,
    count: Int? = null,
    subtitle: String? = null,
    onAction: (() -> Unit)? = null,
    showHeader: Boolean = true,
    content: @Composable () -> Unit,
) {
    // Sinds 6 december 2026 is de Now-pagina (`VeyraNowScreen`) ook Home op de Mac en Apple TV, en
    // daaronder de iPad. De groepen daar gebruiken `VeyraNowScreen.header`: witte titel in
    // hoofdletters (15 vet, 2 spatiëring), het aantal in een cyaan capsule, de knop "Alles" als
    // capsule met rasterpictogram en daarna een dunne rustende lijn. De cyaantitel met lopende
    // ijs→cyaan→rode lijn en tekstknop (`VeyraRailHeader`) hoort bij de oude iPhone-Home en wordt
    // hier dus niet gebruikt.
    Column(Modifier.padding(horizontal = HomePagePadding)) {
        if (showHeader) {
            VeyraNowRailHeader(
                title = title,
                count = count,
                onAction = onAction,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = VeyraColors.ice.copy(alpha = 0.62f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                )
            }
            // Apple's Now-pagina: `VStack(alignment: .leading, spacing: 12 * scale)` = 12 punten op de Mac.
            Spacer(Modifier.height(12.dp))
        }
        content()
    }
}

/**
 * De achtergrond van een kaart zonder beeld (Apple: `VeyraProgrammeBackdrop`,
 * `Shared/Components/VeyraProgrammeBackdrop.swift`): een verloop in een vaste blauw-cyaan-paarse
 * tint uit het zaadje [seed], een zachte cyaan lichtvlek rechtsboven (en bij live een rode
 * linksonder), en een groot bleek symbool of logo schuin rechtsboven. Zo is een kaart zonder
 * poster of achtergrond geen kale vulling.
 */
@Composable
private fun ProgrammeBackdrop(
    seed: String,
    isLive: Boolean,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        val w = maxWidth
        val h = maxHeight
        val side = minOf(w, h)
        val density = LocalDensity.current
        val top = Color.hsv(HomeBackdrop.hue(seed) * 360f, 0.55f, 0.34f)
        val bottom = Color.hsv(HomeBackdrop.accentHue(seed) * 360f, 0.70f, 0.12f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(top, bottom))),
        )
        // Zachte lichtvlek als radiaal verloop (Apple's `glow`: geen dure blur per kaart).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to VeyraColors.cyan.copy(alpha = 0.14f),
                            0.5f to VeyraColors.cyan.copy(alpha = 0.115f),
                            0.82f to VeyraColors.cyan.copy(alpha = 0.042f),
                            1f to Color.Transparent,
                        ),
                        center = with(density) { Offset((w * 0.78f).toPx(), (h * 0.20f).toPx()) },
                        radius = with(density) { (side * 0.65f).toPx() },
                    ),
                ),
        )
        if (isLive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colorStops = arrayOf(
                                0f to VeyraColors.red.copy(alpha = 0.20f),
                                0.5f to VeyraColors.red.copy(alpha = 0.164f),
                                0.82f to VeyraColors.red.copy(alpha = 0.06f),
                                1f to Color.Transparent,
                            ),
                            center = with(density) { Offset((w * 0.20f).toPx(), (h * 0.84f).toPx()) },
                            radius = with(density) { (side * 0.45f).toPx() },
                        ),
                    ),
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.08f),
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = w * 0.24f, y = -h * 0.05f)
                .size(side * 0.55f),
        )
    }
}

/**
 * De brede kaart van Home, zoals Apple's kaart op de Now-pagina (`VeyraNowScreen.card`): 230
 * punten breed, met boven het beeld een labelregel (soort links in cyaan, tijd rechts in wit),
 * daaronder het 16:9-beeld in de eigen postervorm met een donker verloop aan de onderkant, en
 * tenslotte een glazen tekstbalk (`veyraGlass`, hoek 14) met de titel in gewone schrijfwijze
 * (15 semivetzwart), de ondertitel (12, wit 60%) en bij "Verder kijken" een rode voortgangs-
 * balk op de onderrand van die balk.
 */
@Composable
internal fun WideCard(
    artUrl: String?,
    title: String,
    subtitle: String?,
    /** Clearlogo als er geen achtergrondbeeld is (Apple: kaart met `logoURL` en `artFills: false`). */
    logoUrl: String? = null,
    captionTag: String? = null,
    /** Lopende uitzending: het label in het rood in plaats van cyaan (Apple: `tagColor: item.isLive ? red : cyan`). */
    captionTagLive: Boolean = false,
    captionTrailing: String? = null,
    /** "premiere" of "finale": de aflevering opent of sluit haar seizoen (Apple: `VeyraSeasonMarkBadge`). */
    seasonMark: String? = null,
    /** "Binnenkort" binnen dertig minuten (Apple: `UpcomingBentoCard.startsSoon`): rode badge en urgent kader. */
    startsSoon: Boolean = false,
    /** "Mijn rij": het volgnummer linksboven op het beeld (Apple: `cardArt(number:)`). */
    queueNumber: Int? = null,
    /** "Mijn rij": het kruisje rechtsboven op het beeld (Apple: de `xmark`-knop van `queueCard`). */
    onRemove: (() -> Unit)? = null,
    progress: Float? = null,
    /** De ijsblauwe kijkbalk onderaan het beeld (Apple: `VeyraHairline` met `playProgress`). */
    watchProgress: Float? = null,
    /** Streamingdienst: het logo past in de kaart in plaats van het beeld te vullen (Apple: `artFills: false`). */
    logoFit: Boolean = false,
    /** "Logo's in wit tonen": het streaminglogo in wit op haar dekking (Apple: `veyraWhiteLogoIfEnabled`). */
    logoWhite: Boolean = false,
    /** Symbool op de programma-achtergrond als er geen beeld is (Apple: `artView(icon:)`). */
    backdropIcon: ImageVector = Icons.Filled.PlayArrow,
    /** Wedstrijdkaart: de twee teamlogo's naast elkaar op het beeld (Apple: `teamLogo` in `artView`). */
    teamLogos: Pair<SportsTeam, SportsTeam>? = null,
    /** Wedstrijdkaart: de stand rechtsonder op het beeld (Apple: `cardArt(score:)`). */
    scoreText: String? = null,
    /** Redenregel in de tekstbalk, cyaan (Apple: `VeyraNowScreen.cardBar(reason:)`, "Omdat je X keek"). */
    reason: String? = null,
    /** Herinnering aan: het cyaan belletje linksonder op het beeld (Apple: `cardArt(reminded:)`). */
    reminded: Boolean = false,
    /** Kijkstand van de titel (Apple: `VeyraWatchedCheckmark` rechtsboven op de kaart). */
    watched: WatchedState = WatchedState.None,
    /** Resterende afleveringen: het rode cijfer rechts in de tekstbalk (Apple: `cardBar`, `episodesLeft`). */
    episodesLeft: Int? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale = LocalHomeCardScale.current
    val artShape = VeyraPosterShape
    val barShape = RoundedCornerShape(14.dp)
    // Poster-DNA (Apple: `veyraPosterTint` + `VeyraPosterTintGlow`): kader, gloed en de zachte
    // kleurgloed onderin in de hoofdkleur van het beeld zelf.
    val tint = rememberPosterTint(artUrl)
    Column(
        modifier = modifier
            .width(WideCardWidth * scale)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        // Apple's `cardCaption`: alleen voor het label links en de tijd rechts. Een kaart in
        // "Mijn rij" heeft die regel niet; daar staan het nummer en het kruisje op het beeld.
        if (!captionTag.isNullOrBlank() || !captionTrailing.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!captionTag.isNullOrBlank()) {
                    Text(
                        text = captionTag.uppercase(),
                        color = if (captionTagLive) VeyraColors.red else VeyraColors.cyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (!captionTrailing.isNullOrBlank()) {
                    Text(
                        text = captionTrailing,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .shadow(
                    elevation = if (hovered) 16.dp else if (startsSoon) 12.dp else 0.dp,
                    shape = artShape,
                    clip = false,
                    ambientColor = tint?.copy(alpha = 0.55f)
                        ?: if (startsSoon) VeyraColors.red.copy(alpha = 0.40f) else VeyraColors.cyan.copy(alpha = 0.32f),
                    spotColor = tint?.copy(alpha = 0.55f)
                        ?: if (startsSoon) VeyraColors.red.copy(alpha = 0.40f) else VeyraColors.red.copy(alpha = 0.20f),
                )
                .clip(artShape)
                .background(VeyraFrame.fill),
        ) {
            // Zonder beeld (of met alleen een logo): een eigen achtergrond in de huisstijl
            // (Apple: `VeyraProgrammeBackdrop` in `artView` zodra `url == nil || !fills`).
            if (artUrl == null) {
                ProgrammeBackdrop(
                    seed = title,
                    isLive = captionTagLive,
                    icon = backdropIcon,
                    modifier = Modifier.matchParentSize(),
                )
            }
            val clearLogo = if (ArtworkOverrides.showsClearLogo) logoUrl else null
            if (teamLogos != null && artUrl == null) {
                // Wedstrijdkaart: de twee teamlogo's naast elkaar in het midden (Apple: de
                // `HStack` met `teamLogo` in `artView`; een team zonder logo laat zijn plek leeg).
                Row(
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    TeamLogoBadge(teamLogos.first)
                    TeamLogoBadge(teamLogos.second)
                }
            } else if (logoFit || (artUrl == null && clearLogo != null)) {
                // Een streaminglogo of clearlogo is een merk op een transparante ondergrond: passend
                // in de kaart (Apple: `artView(fills: false)`), met ruimte eromheen, zonder verloop onderin.
                val logo = artUrl ?: clearLogo
                if (logo != null) {
                    RemoteImage(
                        url = logo,
                        contentDescription = title,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 34.dp, vertical = 26.dp),
                        contentScale = ContentScale.Fit,
                        white = logoWhite,
                    )
                } else {
                    Icon(
                        imageVector = backdropIcon,
                        contentDescription = null,
                        tint = VeyraColors.cyan,
                        modifier = Modifier.align(Alignment.Center).size(26.dp),
                    )
                }
            } else if (artUrl != null) {
                RemoteImage(
                    url = artUrl,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                // Donker verloop onderin (Apple: 44 punten hoog, zwart 55%) zodat een label op het beeld leesbaar blijft.
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                            ),
                        ),
                )
            }
            if (watched != WatchedState.None && queueNumber == null) {
                PosterWatchedMark(
                    state = watched,
                    modifier = Modifier.align(Alignment.TopEnd).padding(7.dp),
                )
            }
            // "BEGINT ZO" en het seizoensteken staan op de kaart zelf, linksboven op het beeld
            // (Apple: `UpcomingBentoCard` zet de rode capsule naast `VeyraSeasonMarkBadge`).
            if (startsSoon || SeasonMark.title(seasonMark) != null) {
                Row(
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy((6 * scale).dp),
                ) {
                    if (startsSoon) {
                        Text(
                            text = "BEGINT ZO",
                            color = Color.White,
                            fontSize = (9 * scale).sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(VeyraColors.red)
                                .padding(horizontal = (7 * scale).dp, vertical = (3 * scale).dp),
                        )
                    }
                    if (SeasonMark.title(seasonMark) != null) {
                        SeasonMarkBadge(mark = seasonMark)
                    }
                }
            }
            // "Mijn rij": volgnummer linksonder op het beeld en weghalen rechtsboven
            // (Apple: `cardArt(number: index + 1)` zet het nummer in de `bottomLeading`-HStack,
            // zwarte cirkel 60%, 26 punten, cyaan 14 heavy; het kruisje van `queueCard` staat rechtsboven).
            if (queueNumber != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.60f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "$queueNumber",
                        color = VeyraColors.cyan,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
            // Herinnering aan (Apple: `cardArt(reminded:)`, `bell.fill` 12 punten in cyaan, 8 punten
            // vanaf de rand linksonder).
            if (reminded) {
                Icon(
                    imageVector = Icons.Filled.Notifications,
                    contentDescription = "Herinnering aan",
                    tint = VeyraColors.cyan,
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp).size(14.dp),
                )
            }
            if (onRemove != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(onClick = onRemove),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Haal uit mijn rij",
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            // De stand rechtsonder op het beeld (Apple: `cardArt(score:)`): een zwarte capsule
            // (zwart 60%, volle ronding) met de stand in 16 vet wit, 8 punten van de rand.
            if (!scoreText.isNullOrBlank()) {
                Text(
                    text = scoreText,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.60f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            // Zachte gloed in de kleur van het beeld (Apple: `VeyraPosterTintGlow`).
            PosterTintGlow(tint = tint, modifier = Modifier.fillMaxSize())
            if (watchProgress != null && watchProgress > 0f) {
                VeyraHairline(
                    progress = watchProgress,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
            // Kader: in rust het ijs→cyaan→rood verloop, onder de muis de tint→wit→tint-gradient
            // als het beeld een duidelijke kleur heeft (Apple: `VeyraTintedCardFrame`).
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = if (hovered) 3.dp else if (startsSoon) 2.dp else 1.5.dp,
                        brush = if (hovered && tint != null) {
                            Brush.horizontalGradient(listOf(tint, Color.White.copy(alpha = 0.85f), tint))
                        } else if (hovered) {
                            VeyraFrame.active
                        } else if (startsSoon) {
                            SolidColor(VeyraColors.red.copy(alpha = 0.85f))
                        } else {
                            VeyraFrame.resting
                        },
                        shape = artShape,
                    ),
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .veyraGlass(radius = 14.dp)
                .border(
                    width = if (hovered) 2.dp else 0.dp,
                    brush = if (hovered) VeyraFrame.active else SolidColor(Color.Transparent),
                    shape = barShape,
                ),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = (12 * scale).dp, vertical = (9 * scale).dp),
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = (15 * scale).sp,
                    lineHeight = (19 * scale).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val showEpisodesLeft = (episodesLeft ?: 0) > 0 && !GeneralDisplaySettings.hideEpisodesRemaining
                if (!subtitle.isNullOrBlank() || showEpisodesLeft) {
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Apple's `cardBar`: de ondertitel (seizoen/aflevering, genre, jaar) staat er
                        // als gewone grijze tekst, zonder pil of kader. Een Pulse-pil hoort er niet:
                        // die staat op Apple buiten de tekstbalk, niet erin.
                        Text(
                            text = subtitle.orEmpty(),
                            color = Color.White.copy(alpha = 0.60f),
                            fontSize = (12 * scale).sp,
                            lineHeight = (16 * scale).sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        // Apple's `cardBar`: het aantal resterende afleveringen in rood, achter de
                        // ondertitel op dezelfde regel. "Resterende afleveringen verbergen" laat het weg.
                        if (showEpisodesLeft) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "$episodesLeft",
                                color = VeyraColors.red,
                                fontSize = (12 * scale).sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                }
                // Apple's `cardBar(reason:)`: de redenregel onder de ondertitel in cyaan 85%, 12 medium.
                if (!reason.isNullOrBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = reason,
                        color = VeyraColors.cyan.copy(alpha = 0.85f),
                        fontSize = (12 * scale).sp,
                        lineHeight = (16 * scale).sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (progress != null) {
                val fraction = progress.coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))
                        .background(Color.White.copy(alpha = 0.18f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .background(VeyraColors.red),
                    )
                }
            }
        }
    }
}

/**
 * Een teamlogo op een wedstrijdkaart (Apple: `teamLogo` in `VeyraNowScreen`): passend in de
 * breedte, hoogstens 30% van de kaartbreedte hoog, met een zachte zwarte schaduw. Zonder logo de
 * korte teamnaam in ijsblauw als plaatshouder (zoals het livebalkje op Home).
 */
@Composable
private fun TeamLogoBadge(team: SportsTeam) {
    if (!team.logoUrl.isNullOrBlank()) {
        RemoteImage(
            url = team.logoUrl,
            contentDescription = team.name,
            modifier = Modifier
                .height(69.dp)
                .widthIn(max = 96.dp)
                .shadow(
                    elevation = 4.dp,
                    shape = RoundedCornerShape(4.dp),
                    ambientColor = Color.Black.copy(alpha = 0.5f),
                    spotColor = Color.Black.copy(alpha = 0.5f),
                ),
            contentScale = ContentScale.Fit,
        )
    } else {
        Text(
            text = team.abbreviation.ifBlank { team.name.take(3).uppercase() },
            color = VeyraColors.cyan.copy(alpha = 0.6f),
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/**
 * Een kaart in de planken "Gedeeld met jou" en "Wat vrienden kijken": een gewone poster met de naam
 * van de vriend eronder (Apple: `VeyraFriendsActivitySection.card` en `VeyraSharedItemsSection.card`).
 * Bij "Gedeeld met jou" staat een klein kruisje om een titel weg te zetten; het haalt een
 * aanbeveling bij Kronix weg en verbergt een titel uit een gedeelde lijst alleen op dit toestel.
 */
@Composable
private fun SocialPosterCard(
    item: CatalogItem,
    label: String,
    isNew: Boolean,
    watched: WatchedState = WatchedState.None,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = VeyraPosterShape
    // Tekstloze poster als TMDB die heeft (Apple: `VeyraTextlessPoster`).
    LaunchedEffect(item.kind, item.id) {
        if (item.id > 0) TextlessArtworkStore.loadPoster(item.kind, item.id)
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
                    ambientColor = VeyraColors.cyan.copy(alpha = 0.35f),
                    spotColor = VeyraColors.red.copy(alpha = 0.22f),
                )
                .clip(shape)
                .background(VeyraColors.surface)
                .border(
                    width = if (hovered) 2.5.dp else 1.dp,
                    brush = if (hovered) VeyraFrame.active else SolidColor(Color.White.copy(alpha = 0.10f)),
                    shape = shape,
                ),
        ) {
            RemoteImage(
                url = item.posterUrl(),
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            if (watched != WatchedState.None) {
                PosterWatchedMark(
                    state = watched,
                    modifier = Modifier.align(Alignment.TopEnd).padding(7.dp),
                )
            }
            if (isNew) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .size(9.dp)
                        .clip(RoundedCornerShape(50))
                        .background(VeyraColors.cyan),
                )
            }
            if (onRemove != null && hovered) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xD9070B11))
                        .border(1.dp, VeyraFrame.resting, RoundedCornerShape(50))
                        .clickable(onClick = onRemove),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("×", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp,
        )
        if (label.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                color = VeyraColors.secondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Het volledige raster achter de "Alles"-knop van Verder kijken (Apple: `VeyraContinueWatchingGridView`). */
@Composable
internal fun ContinueWatchingGridPage(
    items: List<WatchProgressEntry>,
    kronixSeasonMarks: Map<String, String> = emptyMap(),
    onPlay: (WatchProgressEntry) -> Unit,
    onBack: () -> Unit,
    /** Het kaartmenu van Apple's raster (`VeyraContinueWatchingGridView.contextMenu`): verbergen plus titelacties. */
    cardMenu: (@Composable (WatchProgressEntry, @Composable () -> Unit) -> Unit)? = null,
    /** Apple's `continueProgress`: de kijkbalk van een serie telt afleveringen, niet de positie in de aflevering. */
    watchedStatus: WatchedStatusKeys? = null,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = HomePagePadding, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            VeyraBackButton(onClick = onBack)
            VeyraSectionTitle(text = "Verder kijken (${items.size})")
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 300.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 0.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            gridItemsIndexed(items = items, key = { index, entry -> "continue-grid:${entry.contentId}:$index" }) { _, entry ->
                val card: @Composable () -> Unit = {
                    ContinueGridCard(
                        entry = entry,
                        seasonMark = SeasonMark.resolved(
                            explicit = kronixSeasonMarks[KronixHomeRails.titleKey(entry.contentId)],
                            episodeCode = entry.episodeCode,
                        ),
                        progress = if (entry.isEpisode) {
                            watchedStatus?.continueProgress(entry.tmdbId, entry.fraction, entry.isUpNext) ?: entry.fraction
                        } else {
                            entry.fraction
                        },
                        onClick = { onPlay(entry) },
                    )
                }
                if (cardMenu != null) cardMenu(entry, card) else card()
            }
        }
    }
}

/**
 * Eén kaart in het Verder-kijken-raster, zoals Apple's `VeyraBentoContinueMiniContent`: 16:9-beeld
 * in de postervorm met donker verloop onderin en de ijsblauwe kijkbalk op de onderrand, daaronder
 * een bijschrift van 40 punten met de titel in wit en de meta (soort · nog X min) in cyaan.
 */
@Composable
private fun ContinueGridCard(
    entry: WatchProgressEntry,
    seasonMark: String? = null,
    onClick: () -> Unit,
    progress: Float? = null,
) {
    val artUrl = entry.backdropUrl ?: entry.posterUrl
    val title = continueDisplayTitle(entry)
    val logoUrl = if (ArtworkOverrides.showsClearLogo) entry.logoUrl else null
    val left = entry.episodesLeft?.takeIf { it > 0 }
    val tint = rememberPosterTint(artUrl)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .shadow(
                    elevation = if (hovered) 16.dp else 0.dp,
                    shape = VeyraPosterShape,
                    clip = false,
                    ambientColor = tint?.copy(alpha = 0.55f) ?: VeyraColors.cyan.copy(alpha = 0.32f),
                    spotColor = tint?.copy(alpha = 0.55f) ?: VeyraColors.red.copy(alpha = 0.20f),
                )
                .clip(VeyraPosterShape)
                .background(VeyraFrame.fill),
        ) {
            RemoteImage(
                url = artUrl,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.45f),
                        0.22f to Color.Transparent,
                        0.78f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.10f),
                    ),
                ),
            )
            PosterTintGlow(tint = tint, modifier = Modifier.align(Alignment.BottomCenter))
            // Seizoenspremière of finale linksboven op het beeld (Apple: `VeyraBentoContinueWide`).
            SeasonMarkBadge(
                mark = seasonMark,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            )
            // "N te gaan": rechtsboven op het beeld, het halve merkteken met het aantal erachter
            // (Apple: `VeyraBentoContinueMiniContent`, `.overlay(alignment: .topTrailing)`).
            if (left != null) {
                if (GeneralDisplaySettings.hideEpisodesRemaining) {
                    // Zonder telling blijft het halve merkteken staan (Apple: `VeyraBentoContinueMiniContent`).
                    StartedMark(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
                } else {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(VeyraColors.surface)
                            .border(1.dp, VeyraColors.amber.copy(alpha = 0.9f), CircleShape)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        // Het halve merkteken (Apple: `circle.lefthalf.filled`): een cirkel met de
                        // linkerhelft gevuld in amber.
                        Canvas(modifier = Modifier.size(13.dp)) {
                            val stroke = 1.4.dp.toPx()
                            drawCircle(
                                color = VeyraColors.amber,
                                radius = (size.minDimension - stroke) / 2f,
                                center = center,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
                            )
                            drawArc(
                                color = VeyraColors.amber,
                                startAngle = 90f,
                                sweepAngle = 180f,
                                useCenter = true,
                                topLeft = androidx.compose.ui.geometry.Offset(stroke / 2f, stroke / 2f),
                                size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                            )
                        }
                        Text(
                            text = "$left te gaan",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
            VeyraHairline(
                progress = (progress ?: entry.fraction).coerceIn(0f, 1f),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Clearlogo links, cyaan meta-tekst rechts -- buiten het kader, eronder
            // (Apple: `VeyraTitleLogo` naast `captionMetaText` in `VeyraBentoContinueMiniContent`).
            if (!logoUrl.isNullOrBlank()) {
                RemoteImage(
                    url = logoUrl,
                    contentDescription = title,
                    modifier = Modifier.height(34.dp).widthIn(max = 170.dp),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                )
            } else {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = continueMetaText(entry),
                color = VeyraColors.cyan,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** De meta onder een Verder-kijken-kaart (Apple: `ContinueItem.shortMetaText`). */
internal fun continueMetaText(entry: WatchProgressEntry): String {
    val parts = mutableListOf(if (!entry.isEpisode) "Film" else entry.episodeCode ?: "Aflevering")
    val remainingMinutes = ((entry.durationSeconds - entry.positionSeconds) / 60.0).roundToInt()
    if (entry.durationSeconds > 0 && entry.positionSeconds > 0 && remainingMinutes > 0) {
        parts += "nog ${continueDurationText(remainingMinutes)}"
    } else if (entry.fraction > 0f) {
        parts += "${(entry.fraction * 100).roundToInt()}%"
    }
    val left = entry.episodesLeft?.takeIf { it > 0 }
    if (left != null && !GeneralDisplaySettings.hideEpisodesRemaining) parts += "$left te gaan"
    return parts.joinToString(" · ")
}

/** Duur als tekst (Apple: `VeyraDuration.text`): "43 min", "1u", "1u 12min". */
private fun continueDurationText(totalMinutes: Int): String {
    val minutes = totalMinutes.coerceAtLeast(0)
    if (minutes < 60) return "$minutes min"
    val rest = minutes % 60
    return if (rest == 0) "${minutes / 60}u" else "${minutes / 60}u ${rest}min"
}

/**
 * De kaart van "Verder met je collecties" (Apple: `VeyraContinueCollectionsSection.card`): het
 * collectiebeeld met donker verloop, de collectienaam in kapitalen, "x / y bekeken" in cyaan, de
 * voortgangsbalk en de volgende titel. Een tik opent de collectie.
 */
@Composable
private fun ContinueCollectionCard(
    data: ContinueCollectionCardData,
    onClick: () -> Unit,
) {
    val card = data.card
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    // Apple's `VeyraContinueCollectionsSection` (Mac, regular): 280 breed, padding 18, naam 19 bold
    // in kapitalen, "x / y bekeken" 15 semibold in cyaan, balk van 6, "Volgende: ..." 15 secundair,
    // onderlinge afstand 8, hoek 16, dun kader VeyraFrame.resting (3 en tint onder de muis).
    val cardShape = RoundedCornerShape(16.dp)
    val tint = rememberPosterTint(card.artUrl)
    val fraction = if (card.count > 0) data.watchedCount.toFloat() / card.count else 0f
    Box(
        modifier = Modifier
            .width(280.dp)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .clip(cardShape)
            .background(VeyraColors.surface.copy(alpha = 0.4f)),
    ) {
        if (!card.artUrl.isNullOrBlank()) {
            RemoteImage(
                url = card.artUrl,
                contentDescription = card.name,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        // Apple: startPoint .bottom (zwart 90%) naar .top (zwart 15%).
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.15f),
                            0.5f to Color.Black.copy(alpha = 0.55f),
                            1f to Color.Black.copy(alpha = 0.90f),
                        ),
                    ),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = card.name.uppercase(),
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${data.watchedCount} / ${card.count} bekeken",
                color = VeyraColors.cyan,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.15f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction.coerceIn(0f, 1f))
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(VeyraColors.cyan),
                )
            }
            data.nextTitle?.takeIf { it.isNotBlank() }?.let { next ->
                Text(
                    text = "Volgende: $next",
                    color = VeyraColors.secondary,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(
                    width = if (hovered) 3.dp else 1.5.dp,
                    brush = if (hovered) {
                        tint?.let { Brush.horizontalGradient(listOf(it, Color.White.copy(alpha = 0.85f), it)) }
                            ?: VeyraFrame.active
                    } else {
                        VeyraFrame.resting
                    },
                    shape = cardShape,
                ),
        )
    }
}

/** Een IPTV-film of -serie als cataloguskaart voor [PosterCard] (zonder TMDB-id blijft de kaart anoniem). */
private fun iptvCatalogItem(
    title: String,
    kind: MediaKind,
    tmdbId: Long?,
    year: String?,
    rating: Double?,
    poster: String?,
): CatalogItem = CatalogItem(
    id = tmdbId?.toInt()?.takeIf { it > 0 } ?: 0,
    kind = kind,
    title = title,
    overview = "",
    posterPath = null,
    backdropPath = null,
    year = year,
    rating = rating,
    posterUrlOverride = poster?.takeIf { it.startsWith("http") },
)
