package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import com.veyra.windows.ui.HomeCardMenu
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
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
import androidx.compose.ui.text.font.FontWeight
import com.veyra.windows.theme.VeyraFrame
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.home.HomeLogic
import com.veyra.windows.data.home.SeasonMark
import com.veyra.windows.data.kronix.KronixHomeRails
import com.veyra.windows.data.personal.TitleJudgement
import com.veyra.windows.data.personal.HiddenTitlesStore
import com.veyra.windows.data.personal.NowDismissals
import com.veyra.windows.data.personal.NowLogic
import com.veyra.windows.data.personal.NowQueueStore
import com.veyra.windows.data.personal.NowReminder
import com.veyra.windows.data.personal.NowRemindersStore
import com.veyra.windows.data.personal.NowTaste
import com.veyra.windows.data.personal.PairwiseTasteStore
import com.veyra.windows.data.personal.NowTimelineDay
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.TitleKey
import com.veyra.windows.data.personal.TitleRatingsStore
import com.veyra.windows.data.personal.WatchedStatusKeys
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.personal.WatchMemoryStore
import com.veyra.windows.data.playback.WatchProgressEntry
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.settings.GeneralDisplaySettings
import com.veyra.windows.data.trakt.TraktCalendarEntry
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.watchedState
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraSectionTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class NowRail(val seedTitle: String, val items: List<CatalogItem>, val reason: String)

private sealed interface NowLoad {
    object Loading : NowLoad
    data class Ready(
        val rails: List<NowRail>,
        val days: List<NowTimelineDay>,
        val taste: NowTaste,
        val rememberedKeys: Set<String>,
    ) : NowLoad
    data class Failed(val message: String) : NowLoad
}

/**
 * Veyra Now (Apple: `VeyraNowScreen` + `VeyraNowBrain`): wat je bezig was, wat je smaak is en wat
 * eraan komt. De aanbevelingen komen van TMDB op basis van wat je het laatst bekeek ("Omdat je ...
 * keek"), de tijdlijn uit je herinneringen en de eerstvolgende afleveringen van series op je
 * kijklijst. Al het rekenwerk zonder netwerk staat in `NowLogic`, zodat het te toetsen is.
 */
@Composable
fun VeyraNowScreen(
    client: TmdbClient,
    favorites: SavedTitlesStore,
    watchlist: SavedTitlesStore,
    ratings: TitleRatingsStore,
    history: WatchHistoryStore,
    reminders: NowRemindersStore,
    version: Int,
    onPersonalChange: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenSettings: () -> Unit,
    privacy: PrivacyGate? = null,
    /** Gecombineerde kijkstand (geschiedenis + Trakt + Kronix); null valt terug op de geschiedenis. */
    watchedStatusKeys: WatchedStatusKeys? = null,
    /** De keuzes uit "Leer Veyra kennen met zes keuzes" (Apple: `VeyraPairwiseTasteStore`). */
    pairwiseStore: PairwiseTasteStore? = null,
    /** "Mijn rij" (Apple: `VeyraNowQueue`): de bewaarplaats van je rij, voor het blok "MIJN RIJ". */
    queue: com.veyra.windows.data.personal.NowQueueStore? = null,
    /** "Verder kijken" (Apple: de groep `VERDER KIJKEN`, `home-continue`): de kijkvoortgang van deze pc en Kronix. */
    continueWatching: List<WatchProgressEntry> = emptyList(),
    /** Een tik op een "Verder kijken"-kaart: meteen spelen of eerst de titelpagina (Apple: `onPlay` / `onOpenContinue`). */
    onContinueWatching: (WatchProgressEntry) -> Unit = {},
    /** "Verwijder uit Verder kijken" verbergt de titel (Apple: `VeyraHiddenTitles`). */
    hiddenTitles: HiddenTitlesStore? = null,
    /** Seizoenspremière of -finale uit Kronix' rails (Apple: `resolvedSeasonMark`). */
    kronixSeasonMarks: Map<String, String> = emptyMap(),
    /** De kalender van Trakt (Apple: `TraktHome.upcoming`): komende afleveringen met exacte uitzendtijd. */
    traktCalendar: List<TraktCalendarEntry> = emptyList(),
    /** "Niet interessant" (Apple: `VeyraNowSettings.dismissedIDs`): weggetikte titels blijven uit "Voor jou". */
    nowDismissedIds: List<String> = emptyList(),
    /** "Vandaag niet" (Apple: `VeyraNowSettings.snoozedUntil`): titelsleutel naar epoch-ms waarop de titel terugkomt. */
    nowSnoozedUntil: Map<String, Long> = emptyMap(),
    /** Tik een aanbeveling weg: `snooze = false` is "Niet interessant", `true` is "Vandaag niet". */
    onDismissNow: ((id: String, snooze: Boolean) -> Unit)? = null,
    /** "Interessant": haalt een titel weer uit de weggetik-lijst. */
    onRestoreNow: ((id: String) -> Unit)? = null,
    /** Alle oordelen uit het kaartmenu op een voorstel; ze stellen de volgorde van de volgende voorstellen bij. */
    onJudge: ((com.veyra.windows.data.CatalogItem, TitleJudgement) -> Unit)? = null,
    /** "Volg deze film/serie" (Apple: `VeyraWatchMemory`); null als volgen uit staat. */
    watchMemory: WatchMemoryStore? = null,
    /** "Vergelijkbaar" in het kaartmenu (Apple: `VeyraTitleMenuItems`). */
    onOpenSimilar: ((CatalogItem) -> Unit)? = null,
    /** "Ander beeld" in het kaartmenu (Apple: `VeyraTitleMenuItems`). */
    onOpenArtwork: ((CatalogItem) -> Unit)? = null,
) {
    if (!client.hasToken) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            VeyraSectionTitle("Veyra Now", subtitle = "Wat je bezig was, en wat eraan komt")
            Spacer(Modifier.height(18.dp))
            VeyraEmptyState(
                title = "Verbind TMDB",
                message = "Veyra Now haalt aanbevelingen uit TMDB en de eerstvolgende afleveringen van je kijklijst. Stel je TMDB-token in bij Instellingen.",
                modifier = Modifier.widthIn(max = 640.dp),
            ) {
                VeyraButton("Naar Instellingen", onOpenSettings)
            }
        }
        return
    }

    var attempt by remember(client) { mutableIntStateOf(0) }
    var state by remember(client) { mutableStateOf<NowLoad>(NowLoad.Loading) }
    val privacyLocked = privacy?.isLocked
    val privacyState = privacy?.store?.state
    // De kijkstand op de posters (Apple: het ✓-merkteken via `traktWatchedCheckmark`); vergrendeld
    // met de privacykluis toont de pagina geen kijkgeschiedenis, dus dan geen merktekens.
    val fallbackWatchedKeys = remember(version, history) { history.watchedKeys() }
    val watchedKeys = if (privacyLocked == true) emptySet() else watchedStatusKeys ?: fallbackWatchedKeys

    LaunchedEffect(client, attempt, version, privacyLocked, privacyState, traktCalendar, com.veyra.windows.data.personal.TasteChoices.genres) {
        state = NowLoad.Loading
        state = try {
            val favoriteList = PrivacyFilter.visibleSaved(favorites.all(), privacy)
            val watchList = PrivacyFilter.visibleSaved(watchlist.all(), privacy)
            val events = PrivacyFilter.visibleEvents(history.all(), privacy)
            val ratingMap = ratings.all()
            val seeds = NowLogic.seeds(favoriteList, watchList, events, limit = 3)
            val seen = NowLogic.seenIds(favoriteList, watchList, events)
            val watchSeries = watchList.filter { !it.isMovie && (it.tmdbId ?: 0) > 0 }.take(12)
            val stamp = System.currentTimeMillis()

            val loaded = coroutineScope {
                val railsTask = seeds.map { seed ->
                    async {
                        val items = runCatching {
                            client.recommendations(seed.kind, seed.tmdbId.toInt())
                        }.getOrDefault(emptyList())
                        val visible = PrivacyFilter.visibleCatalog(items, privacy)
                        NowRail(seed.title, NowLogic.filterUnseen(visible, seen).take(18), NowLogic.becauseLabel(seed.title))
                    }
                }
                // "Op je smaak" uit je eigen genrekeuze ("Leer Veyra kennen"): ook zonder
                // kijkgeschiedenis vult Veyra Now zich, in de genres die je koos, hoog beoordeeld
                // en nog niet gezien. Films en series wisselen elkaar af.
                val tasteTask = com.veyra.windows.data.personal.TasteChoices.genres.map { slug ->
                    async {
                        val movies = NowLogic.tasteDiscoverParams(slug, isMovie = true)?.let { params ->
                            runCatching { client.discover(com.veyra.windows.data.MediaKind.Movie, params) }.getOrDefault(emptyList())
                        }.orEmpty()
                        val series = NowLogic.tasteDiscoverParams(slug, isMovie = false)?.let { params ->
                            runCatching { client.discover(com.veyra.windows.data.MediaKind.Series, params) }.getOrDefault(emptyList())
                        }.orEmpty()
                        val mixed = buildList {
                            val most = maxOf(movies.size, series.size)
                            for (i in 0 until most) {
                                movies.getOrNull(i)?.let { add(it) }
                                series.getOrNull(i)?.let { add(it) }
                            }
                        }
                        val visible = PrivacyFilter.visibleCatalog(mixed, privacy)
                        val label = com.veyra.windows.data.personal.TasteChoices.label(slug)
                        NowRail(label, NowLogic.filterUnseen(visible, seen).take(18), NowLogic.tasteReason(slug))
                    }
                }
                val airingTask = watchSeries.map { saved ->
                    async {
                        val airing = runCatching { client.seriesAiring(saved.tmdbId!!.toInt()) }.getOrNull()
                        NowLogic.reminderFromAiring(saved, airing, stamp)
                    }
                }
                (railsTask.awaitAll() + tasteTask.awaitAll()).filter { it.items.isNotEmpty() } to airingTask.awaitAll().filterNotNull()
            }
            val (rails, derived) = loaded
            val stored = PrivacyFilter.visibleReminders(reminders.all(), privacy)
            val storedKeys = stored.map { it.titleKey }.toSet()
            // Trakt's kalender kent het exacte uitzendtijdstip (Apple: `TraktHome.upcoming`): die
            // gaat vóór de datum-only herinneringen, en vult een bewaarde herinnering zonder uur aan.
            val calendarReminders = NowLogic.remindersFromCalendar(traktCalendar, stamp)
            // "Verwijder uit Verder kijken" op een Binnenkort-kaart (Apple: `hideUpcoming` →
            // `VeyraHiddenTitles`) haalt de titel uit de dagblokken, ook als hij uit een herinnering of
            // TMDB' eerstvolgende aflevering kwam.
            val merged = HomeLogic.mergeReminders(stored, calendarReminders + derived)
                .filterNot { hiddenTitles?.isHidden(it.tmdbId, it.isMovie) == true }
            // Het liggende beeld voor de Now-kaarten (Apple: `backdropURL` van de herinnering): één
            // opzoeking per titel, hoogstens 24; zonder antwoord valt de kaart op de poster terug.
            val backdrops: Map<String, String> = runCatching {
                coroutineScope {
                    merged.filter { (it.tmdbId ?: 0) > 0 }.distinctBy { "${it.isMovie}:${it.tmdbId}" }.take(24).map { reminder ->
                        async {
                            val kind = if (reminder.isMovie) com.veyra.windows.data.MediaKind.Movie else com.veyra.windows.data.MediaKind.Series
                            val detail = runCatching { client.details(kind, reminder.tmdbId!!.toInt()) }.getOrNull()
                            "${reminder.isMovie}:${reminder.tmdbId}" to detail?.backdropUrl(780)
                        }
                    }.awaitAll().mapNotNull { (key, url) -> url?.let { key to it } }.toMap()
                }
            }.getOrDefault(emptyMap())
            val days = NowLogic.timeline(merged, LocalDate.now()).map { day ->
                day.copy(entries = day.entries.map { entry ->
                    val url = backdrops["${entry.reminder.isMovie}:${entry.reminder.tmdbId}"]
                    if (url != null) entry.copy(backdropUrl = url) else entry
                })
            }
            NowLoad.Ready(
                rails = rails,
                days = days,
                taste = NowLogic.taste(
                    favoriteList,
                    watchList.size,
                    ratingMap.values,
                    events,
                    pairwiseWeights = pairwiseStore?.weights().orEmpty(),
                ),
                rememberedKeys = storedKeys,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            NowLoad.Failed(error.message ?: "Veyra Now kon niet worden geladen.")
        }
    }

    // De klok van de Now-kop (Apple: `VeyraNowScreen.dateLine`): rechtsboven in dezelfde vorm als op Home,
    // met 56 punten rechts vrij. De titel "Veyra Now" en de ondertitel staan niet in Apple's kop.
    // "Mijn rij": de bewaarplaats is niet vanzelf waarneembaar, dus de compositie leest hem bij
    // elke persoonlijke wijziging (`version`) opnieuw; een privétitel blijft weg zolang de kluis dicht is.
    val queueEntries = remember(queue, version, privacyLocked) {
        queue?.all().orEmpty().filter { !it.privateEntry || privacyLocked != true }
    }
    // Welke titels al in "Mijn rij" staan, voor het kaartmenu "Zet in mijn rij" / "Haal uit mijn rij".
    val queueIds = remember(queueEntries) { queueEntries.map { it.id }.toSet() }
    // "Verder kijken" op de Now-pagina (Apple's `home-continue`: `hidingHiddenTitles` en
    // `hidingPrivateListTitles`): verborgen titels en privétitels blijven weg; een ruwe
    // TMDB-sleutel zonder echte titel levert geen kaart op. Een Titel die je met "Niet interessant"
    // of "Vandaag niet tonen" weg tikte, blijft hier ook weg (net als op Home, W1377).
    val continueRow = remember(
        continueWatching, hiddenTitles, version, privacyLocked, privacyState,
        nowDismissedIds, nowSnoozedUntil,
    ) {
        val dismissalClock = System.currentTimeMillis()
        PrivacyFilter.visibleProgress(continueWatching, privacy)
            .filterNot { hiddenTitles?.isHidden(it.tmdbId, !it.isEpisode) == true }
            .filterNot {
                NowDismissals.isHidden(
                    nowDismissedIds, nowSnoozedUntil,
                    NowDismissals.continueId(it.contentId), dismissalClock,
                )
            }
            .filter { continueDisplayTitle(it).isNotBlank() }
    }
    var clockNow by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            clockNow = LocalDateTime.now()
            delay(30_000)
        }
    }
    // "Alles" naast de kop van "Verder kijken" (Apple: `onAll: { showAllContinue = true }`): het
    // volledige raster (`VeyraContinueWatchingGridView`) vervangt de Now-pagina tot Terug.
    var showAllContinue by remember { mutableStateOf(false) }
    LaunchedEffect(continueRow.isEmpty()) { if (continueRow.isEmpty()) showAllContinue = false }
    // Apple's `VeyraTitleMenuItems`: een verborgen titel komt via het kaartmenu terug in "Verder kijken"
    // en "Binnenkort"; andere titels hebben deze knop niet.
    fun unhideAction(tmdbId: Long?, isMovie: Boolean): (() -> Unit)? {
        val key = HiddenTitlesStore.key(tmdbId, isMovie) ?: return null
        if (hiddenTitles?.contains(key) != true) return null
        return {
            hiddenTitles.unhide(key)
            onPersonalChange()
        }
    }
    if (showAllContinue) {
        ContinueWatchingGridPage(
            items = continueRow,
            kronixSeasonMarks = kronixSeasonMarks,
            onPlay = onContinueWatching,
            onBack = { showAllContinue = false },
            watchedStatus = watchedStatusKeys,
            // Apple's `VeyraContinueWatchingGridView`: hetzelfde kaartmenu als de rij op Now.
            cardMenu = { entry, card ->
                val menuItem = continueMenuCatalog(entry)
                val queueId = NowQueueStore.key(
                    entry.tmdbId?.takeIf { it > 0 },
                    !entry.isEpisode,
                    menuItem.title,
                )
                val queued = queueId in queueIds
                val followLabel = when {
                    watchMemory?.isFollowing(menuItem.title) == true -> "Niet meer volgen"
                    !entry.isEpisode -> "Volg deze film"
                    else -> "Volg deze serie"
                }
                val gate = privacy
                val canPrivacy = gate != null && gate.hasPIN && menuItem.title.isNotBlank()
                val privacyLabel = if (gate != null && canPrivacy && gate.isTitleMarked(menuItem.title)) {
                    "Niet meer priv\u00E9"
                } else {
                    "Maak priv\u00E9"
                }
                val hideKey = HiddenTitlesStore.key(entry.tmdbId, !entry.isEpisode)
                val dismissId = NowDismissals.continueId(entry.contentId)
                HomeCardMenu(
                    onHideContinue = hideKey?.let { key ->
                        {
                            hiddenTitles?.hide(key, continueDisplayTitle(entry))
                            onPersonalChange()
                        }
                    },
                    onInterested = onRestoreNow?.let { cb -> { cb(dismissId) } },
                    onDismiss = onDismissNow?.let { cb -> { cb(dismissId, false) } },
                    onSnooze = onDismissNow?.let { cb -> { cb(dismissId, true) } },
                    onQueue = {
                        queue?.toggle(
                            title = menuItem.title,
                            detail = null,
                            tmdbId = menuItem.id.toLong().takeIf { it > 0 },
                            isMovie = menuItem.kind == com.veyra.windows.data.MediaKind.Movie,
                            backdropUrl = menuItem.backdropUrl(),
                            logoUrl = null,
                        )
                        onPersonalChange()
                    },
                    queueLabel = if (queued) "Haal uit mijn rij" else "Zet in mijn rij",
                    onFollow = watchMemory?.let { store ->
                        {
                            if (store.isFollowing(menuItem.title)) {
                                store.unfollow(menuItem.title)
                            } else {
                                store.follow(
                                    menuItem.title,
                                    if (menuItem.kind == com.veyra.windows.data.MediaKind.Movie) "movie" else "series",
                                    menuItem.id.toLong().takeIf { it > 0 },
                                )
                            }
                            onPersonalChange()
                        }
                    },
                    followLabel = followLabel,
                    onSimilar = onOpenSimilar?.let { cb -> { cb(menuItem) } },
                    onArtwork = onOpenArtwork?.let { cb -> { cb(menuItem) } },
                    onUnhide = unhideAction(entry.tmdbId, !entry.isEpisode),
                    onPrivacy = if (canPrivacy) {
                        {
                            val gateNow = privacy
                            if (gateNow != null) {
                                gateNow.setTitle(
                                    menuItem.title,
                                    !gateNow.isTitleMarked(menuItem.title),
                                    TitleKey.contentId(TitleKey.of(menuItem)),
                                )
                                onPersonalChange()
                            }
                        }
                    } else {
                        null
                    },
                    privacyLabel = privacyLabel,
                ) { card() }
            },
        )
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Apple's Now-pagina (`VeyraNowScreen.header`): links geen vernieuwknop; de datumregel
            // staat rechtsboven, met 56 punten ruimte voor de sluitknop. De pagina laadt zelf.
            Spacer(Modifier.weight(1f))
            ClockPill(now = clockNow, modifier = Modifier.padding(end = 56.dp))
        }
        Spacer(Modifier.height(16.dp))
        when (val current = state) {
            NowLoad.Loading -> VeyraLoading("Veyra Now vult zich…")
            is NowLoad.Failed -> VeyraEmptyState(
                title = "Geen verbinding",
                message = current.message,
                modifier = Modifier.widthIn(max = 640.dp),
            ) {
                VeyraButton("Opnieuw proberen", { attempt += 1 })
            }
            is NowLoad.Ready -> NowContent(
                state = current,
                watchedKeys = watchedKeys,
                queue = queueEntries,
                continueRow = continueRow,
                watchedStatus = if (privacyLocked == true) null else watchedStatusKeys,
                kronixSeasonMarks = kronixSeasonMarks,
                onContinueWatching = onContinueWatching,
                onOpenAllContinue = { showAllContinue = true },
                nowDismissedIds = nowDismissedIds,
                nowSnoozedUntil = nowSnoozedUntil,
                onDismissNow = onDismissNow,
                onRestoreNow = onRestoreNow,
                onJudge = onJudge,
                queueIds = queueIds,
                watchMemory = watchMemory,
                privacy = privacy,
                onToggleQueue = { item ->
                    queue?.toggle(
                        title = item.title,
                        detail = null,
                        tmdbId = item.id.toLong().takeIf { it > 0 },
                        isMovie = item.kind == com.veyra.windows.data.MediaKind.Movie,
                        backdropUrl = item.backdropUrl(),
                        logoUrl = null,
                    )
                    onPersonalChange()
                },
                onToggleFollow = { item ->
                    val store = watchMemory
                    if (store != null) {
                        if (store.isFollowing(item.title)) {
                            store.unfollow(item.title)
                        } else {
                            store.follow(
                                item.title,
                                if (item.kind == com.veyra.windows.data.MediaKind.Movie) "movie" else "series",
                                item.id.toLong().takeIf { it > 0 },
                            )
                        }
                        onPersonalChange()
                    }
                },
                onPrivacyToggle = { item ->
                    val gate = privacy
                    if (gate != null && gate.hasPIN && item.title.isNotBlank()) {
                        val marked = gate.isTitleMarked(item.title)
                        gate.setTitle(item.title, !marked, TitleKey.contentId(TitleKey.of(item)))
                        onPersonalChange()
                    }
                },
                onOpenSimilar = onOpenSimilar,
                onOpenArtwork = onOpenArtwork,
                hiddenTitles = hiddenTitles,
                onPersonalChange = onPersonalChange,
                onHideContinue = { entry ->
                    val key = HiddenTitlesStore.key(entry.tmdbId, !entry.isEpisode)
                    if (key != null) {
                        hiddenTitles?.hide(key, continueDisplayTitle(entry))
                        onPersonalChange()
                    }
                },
                // Apple's `hideUpcoming` op een Binnenkort-kaart: de titel verdwijnt via `VeyraHiddenTitles`
                // uit de dagblokken; een eigen herinnering aan die titel ruimt mee op.
                onHideUpcoming = { reminder ->
                    val key = HiddenTitlesStore.key(reminder.tmdbId, reminder.isMovie)
                    if (key != null) {
                        hiddenTitles?.hide(key, reminder.title)
                        reminders.remove(reminder.titleKey)
                        onPersonalChange()
                    }
                },
                onOpenItem = onOpenItem,
                onQueueOpen = { entry ->
                    val tmdbId = entry.tmdbId
                    if (tmdbId != null && tmdbId > 0) {
                        onOpenItem(
                            CatalogItem(
                                id = tmdbId.toInt(),
                                kind = if (entry.isMovie) com.veyra.windows.data.MediaKind.Movie else com.veyra.windows.data.MediaKind.Series,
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
                    onPersonalChange()
                },
                onQueueMove = { id, offset ->
                    queue?.move(id, offset)
                    onPersonalChange()
                },
                onToggleReminder = { entry ->
                    val key = entry.titleKey
                    if (reminders.find(key) != null) {
                        reminders.remove(key)
                    } else {
                        reminders.put(entry.copy(createdAt = 0))
                    }
                    onPersonalChange()
                },
            )
        }
    }
}

@Composable
private fun NowContent(
    state: NowLoad.Ready,
    watchedKeys: Set<String>,
    queue: List<com.veyra.windows.data.personal.NowQueueEntry>,
    continueRow: List<WatchProgressEntry>,
    watchedStatus: WatchedStatusKeys?,
    kronixSeasonMarks: Map<String, String>,
    onContinueWatching: (WatchProgressEntry) -> Unit,
    onOpenAllContinue: () -> Unit,
    nowDismissedIds: List<String>,
    nowSnoozedUntil: Map<String, Long>,
    onDismissNow: ((id: String, snooze: Boolean) -> Unit)?,
    onRestoreNow: ((id: String) -> Unit)?,
    onJudge: ((com.veyra.windows.data.CatalogItem, TitleJudgement) -> Unit)?,
    queueIds: Set<String>,
    watchMemory: WatchMemoryStore?,
    privacy: PrivacyGate?,
    onToggleQueue: (CatalogItem) -> Unit,
    onToggleFollow: (CatalogItem) -> Unit,
    onPrivacyToggle: (CatalogItem) -> Unit,
    onOpenSimilar: ((CatalogItem) -> Unit)?,
    onOpenArtwork: ((CatalogItem) -> Unit)?,
    hiddenTitles: HiddenTitlesStore?,
    onPersonalChange: () -> Unit,
    onHideContinue: (WatchProgressEntry) -> Unit,
    onHideUpcoming: (NowReminder) -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    onQueueOpen: (com.veyra.windows.data.personal.NowQueueEntry) -> Unit,
    onQueueRemove: (String) -> Unit,
    onQueueMove: (String, Int) -> Unit,
    onToggleReminder: (NowReminder) -> Unit,
) {
    // Apple's `VeyraTitleMenuItems`: een verborgen titel komt via het kaartmenu terug in "Verder kijken"
    // en "Binnenkort"; andere titels hebben deze knop niet.
    fun unhideAction(tmdbId: Long?, isMovie: Boolean): (() -> Unit)? {
        val key = HiddenTitlesStore.key(tmdbId, isMovie) ?: return null
        if (hiddenTitles?.contains(key) != true) return null
        return {
            hiddenTitles.unhide(key)
            onPersonalChange()
        }
    }
    // Volgorde van Apple's Now-pagina (`VeyraNowGroup.allCases`): "VERDER KIJKEN", dan de rij en
    // aanbevelingen ("VOOR JOU"), dan "BINNENKORT" (de dagblokken van later). Elke groep heeft
    // Apple's kop: witte titel in hoofdletters met 2 punten spatiëring, een cyaan tellercapsule en
    // een dunne lijn ernaast.
    // Apple's Now-pagina (`VeyraNowScreen`): `VStack(spacing: usesRows ? 26 : 38)` = 38 punten op
    // de Mac en Apple TV, en 60 punten onderaan (`padding(.bottom, 60)`).
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 60.dp),
        verticalArrangement = Arrangement.spacedBy(38.dp),
    ) {
        if (state.rails.isEmpty() && state.days.isEmpty() && state.taste.isEmpty && queue.isEmpty() && continueRow.isEmpty()) {
            item(key = "empty") {
                VeyraEmptyState(
                    title = "Nog niets voor jou",
                    message = "Veyra Now leert van wat je kijkt. Kijk een paar afleveringen of programma's, bewaar een titel of geef een cijfer en dit vult zich.",
                    modifier = Modifier.widthIn(max = 640.dp),
                )
            }
        }
        // "Verder kijken" (Apple's Now-pagina: de groep `VERDER KIJKEN` uit `home-continue`,
        // `hidesCardTag: true`): kaarten van 230 breed met het liggende beeld, de ijsblauwe kijkbalk
        // onderaan het beeld en in de tekstbalk de rode voortgangsbalk en het aantal openstaande
        // afleveringen; rechtsklik "Verwijder uit Verder kijken". Staat als eerste groep bovenaan.
        if (continueRow.isNotEmpty()) {
            item(key = "continue") {
                Column {
                    // Apple's `header(... all:)`: de ronde "Alles"-knop opent het raster.
                    NowGroupHeader(
                        title = "VERDER KIJKEN",
                        count = continueRow.size,
                        actionLabel = "Alles",
                        onAction = onOpenAllContinue,
                    )
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        itemsIndexed(
                            items = continueRow,
                            key = { index, entry -> "continue:${entry.contentId}:$index" },
                        ) { _, entry ->
                            val mark = SeasonMark.resolved(
                                explicit = kronixSeasonMarks[KronixHomeRails.titleKey(entry.contentId)],
                                episodeCode = entry.episodeCode,
                            )
                            // De ijsblauwe kijkbalk op het beeld is de positie in de lopende aflevering;
                            // de rode balk onder de tekstbalk is Apple's `continueProgress`: bij een serie
                            // met bekende aantallen gezien plus het lopende stuk, gedeeld door uitgezonden.
                            val playFraction = entry.fraction.takeIf { it > 0f }
                            val fraction = (if (entry.isEpisode) {
                                watchedStatus?.continueProgress(entry.tmdbId, entry.fraction, entry.isUpNext) ?: entry.fraction
                            } else {
                                entry.fraction
                            }).takeIf { it > 0f }
                            // Apple's `VeyraHomeGroups` continue-kaart: "Verwijder uit Verder kijken" gevolgd
                            // door de volledige titelacties (`VeyraTitleMenuItems`).
                            val menuItem = continueMenuCatalog(entry)
                            val queueId = NowQueueStore.key(
                                entry.tmdbId?.takeIf { it > 0 },
                                !entry.isEpisode,
                                menuItem.title,
                            )
                            val queued = queueId in queueIds
                            val followLabel = when {
                                watchMemory?.isFollowing(menuItem.title) == true -> "Niet meer volgen"
                                !entry.isEpisode -> "Volg deze film"
                                else -> "Volg deze serie"
                            }
                            val gate = privacy
                            val canPrivacy = gate != null && gate.hasPIN && menuItem.title.isNotBlank()
                            val privacyLabel = if (gate != null && canPrivacy && gate.isTitleMarked(menuItem.title)) {
                                "Niet meer priv\u00E9"
                            } else {
                                "Maak priv\u00E9"
                            }
                            val dismissId = NowDismissals.continueId(entry.contentId)
                            HomeCardMenu(
                                onHideContinue = { onHideContinue(entry) },
                                onInterested = onRestoreNow?.let { cb -> { cb(dismissId) } },
                                onDismiss = onDismissNow?.let { cb -> { cb(dismissId, false) } },
                                onSnooze = onDismissNow?.let { cb -> { cb(dismissId, true) } },
                                onQueue = { onToggleQueue(menuItem) },
                                queueLabel = if (queued) "Haal uit mijn rij" else "Zet in mijn rij",
                                onFollow = watchMemory?.let { { onToggleFollow(menuItem) } },
                                followLabel = followLabel,
                                onSimilar = onOpenSimilar?.let { cb -> { cb(menuItem) } },
                                onArtwork = onOpenArtwork?.let { cb -> { cb(menuItem) } },
                                onUnhide = unhideAction(entry.tmdbId, !entry.isEpisode),
                                onPrivacy = if (canPrivacy) {
                                    { onPrivacyToggle(menuItem) }
                                } else {
                                    null
                                },
                                privacyLabel = privacyLabel,
                            ) {
                                WideCard(
                                    artUrl = entry.backdropUrl ?: entry.posterUrl,
                                    logoUrl = entry.logoUrl,
                                    title = continueDisplayTitle(entry),
                                    subtitle = HomeLogic.continueSubtitle(entry),
                                    seasonMark = mark,
                                    progress = fraction,
                                    watchProgress = playFraction,
                                    // Apple's `cardBar`: `showsLeft = (episodesLeft ?? 0) > 0 && !hideEpisodesRemaining`.
                                    episodesLeft = continueEpisodesLeft(entry, watchedStatus)
                                        ?.takeIf { !GeneralDisplaySettings.hideEpisodesRemaining },
                                    onClick = { onContinueWatching(entry) },
                                )
                            }
                        }
                    }
                }
            }
        }
        // "Mijn rij" (Apple's Now-pagina: `queueSection` / `queueContent` met de kop "MIJN RIJ"): de
        // kaarten van 230 breed met het volgnummer linksboven en het kruisje rechtsboven op het
        // beeld; verplaatsen gaat via het rechterklikmenu, zoals Apple's `queueCard` (het menu
        // "Omhoog", "Omlaag", "Haal uit mijn rij"). Een tik opent de titel. Staat vóór "VOOR JOU".
        if (queue.isNotEmpty()) {
            item(key = "queue") {
                Column {
                    NowGroupHeader(title = "MIJN RIJ", count = queue.size)
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        items(
                            items = queue,
                            key = { entry -> "queue:${entry.id}" },
                        ) { entry ->
                            val index = queue.indexOf(entry)
                            // Apple's `contextMenu` bij een kaart in "Mijn rij": Omhoog, Omlaag (uitgegrijsd
                            // aan de uiteinden) en Haal uit mijn rij.
                            HomeCardMenu(
                                onMoveUp = { onQueueMove(entry.id, -1) },
                                canMoveUp = index > 0,
                                onMoveDown = { onQueueMove(entry.id, 1) },
                                canMoveDown = index < queue.lastIndex,
                                onRemove = { onQueueRemove(entry.id) },
                                onUnhide = unhideAction(entry.tmdbId, entry.isMovie),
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
        // Apple's Now-pagina toont de aanbevelingen als één groep "VOOR JOU" met kaarten van 230 breed:
        // boven het beeld geen label (Apple's `hidesTag` voor `home-foryou-`), onder het beeld de
        // tekstbalk met titel, soort (Film/Serie) en in cyaan de redenregel "Omdat je X keek"
        // (Apple: `cardBar`).
        // "Niet interessant" en "Vandaag niet" houden een weggetikte titel uit de groep
        // (Apple: `VeyraNowSettings.dismissedIDs` / `snoozedUntil`), net als op Home.
        val picks = NowDismissals.visible(
            state.rails
                .flatMap { rail -> rail.items.map { item -> item to rail.reason } }
                .distinctBy { (item, _) -> item.key },
            nowDismissedIds,
            nowSnoozedUntil,
            { (item, _) -> NowDismissals.id(item) },
            System.currentTimeMillis(),
        )
        if (picks.isNotEmpty()) {
            item(key = "picks") {
                Column {
                    NowGroupHeader(title = "VOOR JOU", count = picks.size)
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        items(
                            items = picks,
                            key = { (item, reason) -> "now:${item.key}:${item.title}:$reason" },
                        ) { (item, reason) ->
                            val id = NowDismissals.id(item)
                            // Apple's `VeyraTitleMenuItems`: Interessant, Niet interessant, Vergelijkbaar,
                            // Ander beeld, Zet/Haal uit mijn rij, Volg/Niet meer volgen en Maak privé.
                            val queueId = NowQueueStore.key(
                                item.id.toLong().takeIf { it > 0 },
                                item.kind == com.veyra.windows.data.MediaKind.Movie,
                                item.title,
                            )
                            val queued = queueId in queueIds
                            val followLabel = when {
                                watchMemory?.isFollowing(item.title) == true -> "Niet meer volgen"
                                item.kind == com.veyra.windows.data.MediaKind.Movie -> "Volg deze film"
                                else -> "Volg deze serie"
                            }
                            val gate = privacy
                            val canPrivacy = gate != null && gate.hasPIN && item.title.isNotBlank()
                            val privacyLabel = if (gate != null && canPrivacy && gate.isTitleMarked(item.title)) {
                                "Niet meer priv\u00E9"
                            } else {
                                "Maak priv\u00E9"
                            }
                            HomeCardMenu(
                                onInterested = onRestoreNow?.let { cb -> { onJudge?.invoke(item, TitleJudgement.Interested); cb(id) } },
                                onDismiss = onDismissNow?.let { cb -> { onJudge?.invoke(item, TitleJudgement.NotInterested); cb(id, false) } },
                                why = reason,
                                onFeedback = onJudge?.let { judge -> { judgement -> judge(item, judgement) } },
                                onSnooze = onDismissNow?.let { cb -> { cb(id, true) } },
                                onQueue = { onToggleQueue(item) },
                                queueLabel = if (queued) "Haal uit mijn rij" else "Zet in mijn rij",
                                onFollow = watchMemory?.let { { onToggleFollow(item) } },
                                followLabel = followLabel,
                                onSimilar = onOpenSimilar?.let { cb -> { cb(item) } },
                                onArtwork = onOpenArtwork?.let { cb -> { cb(item) } },
                                onUnhide = unhideAction(item.id.toLong().takeIf { it > 0 }, item.kind == com.veyra.windows.data.MediaKind.Movie),
                                onPrivacy = if (canPrivacy) {
                                    { onPrivacyToggle(item) }
                                } else {
                                    null
                                },
                                privacyLabel = privacyLabel,
                            ) {
                                WideCard(
                                    artUrl = item.backdropUrl(780),
                                    title = item.title,
                                    subtitle = if (item.kind == com.veyra.windows.data.MediaKind.Movie) "Film" else "Serie",
                                    // Apple verbergt de kaarttag voor `home-foryou-`
                                    // (`hidesTag`): geen "OP JE SMAAK" boven de kaart.
                                    reason = reason,
                                    watched = item.watchedState(watchedKeys),
                                    onClick = { onOpenItem(item) },
                                )
                            }
                        }
                    }
                }
            }
        }
        items(items = state.days, key = { "day:${it.label}" }) { day ->
            TimelineDay(
                day = day,
                state = state,
                onOpenItem = onOpenItem,
                onToggleReminder = onToggleReminder,
                onHideUpcoming = onHideUpcoming,
                queueIds = queueIds,
                watchMemory = watchMemory,
                privacy = privacy,
                onToggleQueue = onToggleQueue,
                onToggleFollow = onToggleFollow,
                onPrivacyToggle = onPrivacyToggle,
                onOpenSimilar = onOpenSimilar,
                onOpenArtwork = onOpenArtwork,
                hiddenTitles = hiddenTitles,
                onPersonalChange = onPersonalChange,
            )
        }
        // Apple's Now-pagina kent onderaan de rijen geen smaakkaart: de smaak zit in de
        // aanbevelingen ("Omdat je X keek") en in Instellingen > Veyra Now. De smaakkaart was
        // een Windows-toevoeging en is weg.
    }
}

/**
 * De groeps kop van Apple's Now-pagina (`VeyraNowScreen.header(_:count:all:)`): titel in
 * hoofdletters (15 punts vet, 2 punten spatiëring, wit), het aantal in een cyaan capsule
 * (12 punts vet, cyaan 16% ondergrond) en daarna een dunne lijn (`VeyraFrame.resting`).
 */
@Composable
private fun NowGroupHeader(
    title: String,
    count: Int,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = count.toString(),
            color = VeyraColors.cyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(CircleShape)
                .background(VeyraColors.cyan.copy(alpha = 0.16f))
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
        // Apple's `headerButton` (`HeaderCapsule`): "Alles" met het rasterpictogram in een cyaan
        // capsule (16% ondergrond, 1 punt rand in cyaan 50%), 15 punts semivetzwart.
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(VeyraColors.cyan.copy(alpha = 0.16f))
                    .border(1.dp, VeyraColors.cyan.copy(alpha = 0.5f), CircleShape)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.GridView,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = actionLabel,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(VeyraFrame.resting),
        )
    }
}

/**
 * Het aantal openstaande afleveringen van een serie in "Verder kijken": van Kronix' rail zelf,
 * anders uit de kijkstand (`watchedStatusKeys.partialRemaining`), zoals op Home
 * (Apple: `ContinueItem.episodesLeft`, `VeyraWatchStack`).
 */
private fun continueEpisodesLeft(entry: WatchProgressEntry, status: WatchedStatusKeys?): Int? {
    entry.episodesLeft?.let { return it }
    if (!entry.isEpisode) return null
    val tmdb = entry.tmdbId?.takeIf { it > 0 } ?: return null
    return status?.partialRemaining("tmdb:tv:$tmdb")?.takeIf { it > 0 }
}

/** De korte dagnaam bij "BINNENKORT": "Vandaag", "Morgen" of "wo 9 dec" (Apple's `dayLabel`). */
private fun nowDayLabel(day: NowTimelineDay): String {
    val date = day.date ?: return day.label
    val today = LocalDate.now()
    return when (date) {
        today -> "Vandaag"
        today.plusDays(1) -> "Morgen"
        else -> DateTimeFormatter.ofPattern("EEE d MMM", Locale.forLanguageTag("nl-NL")).format(date)
    }
}

@Composable
private fun TimelineDay(
    day: NowTimelineDay,
    state: NowLoad.Ready,
    onOpenItem: (CatalogItem) -> Unit,
    onToggleReminder: (NowReminder) -> Unit,
    onHideUpcoming: (NowReminder) -> Unit,
    queueIds: Set<String>,
    watchMemory: WatchMemoryStore?,
    privacy: PrivacyGate?,
    onToggleQueue: (CatalogItem) -> Unit,
    onToggleFollow: (CatalogItem) -> Unit,
    onPrivacyToggle: (CatalogItem) -> Unit,
    onOpenSimilar: ((CatalogItem) -> Unit)?,
    onOpenArtwork: ((CatalogItem) -> Unit)?,
    hiddenTitles: HiddenTitlesStore?,
    onPersonalChange: () -> Unit,
) {
    // Apple's `VeyraTitleMenuItems`: een verborgen titel komt via het kaartmenu terug in "Verder kijken"
    // en "Binnenkort"; andere titels hebben deze knop niet.
    fun unhideAction(tmdbId: Long?, isMovie: Boolean): (() -> Unit)? {
        val key = HiddenTitlesStore.key(tmdbId, isMovie) ?: return null
        if (hiddenTitles?.contains(key) != true) return null
        return {
            hiddenTitles.unhide(key)
            onPersonalChange()
        }
    }
    val now = rememberCurrentTime()
    val nowMillis = now.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Apple's kop per dag: "BINNENKORT · VANDAAG" / "BINNENKORT · WO 9 DEC" met het aantal.
        NowGroupHeader(
            title = "BINNENKORT · ${nowDayLabel(day).uppercase(Locale.forLanguageTag("nl-NL"))}",
            count = day.entries.size,
        )
        Spacer(Modifier.height(4.dp))
        // Apple's Now-pagina toont de herinneringen per dag als kaarten van 230 breed (Apple:
        // `VeyraNowScreen.card`): links in de labelregel leeg (het label "BINNENKORT" is daar
        // verborgen), rechts de datum, op het beeld het seizoensteken, de bel als de herinnering
        // aanstaat en het bekeken-merkteken, en onder het beeld de tekstbalk met titel en
        // afleveringsregel. Rechtsklik wisselt de herinnering ("Herinner mij · <titel>"), zoals
        // Apple's kaartmenu.
        LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            items(
                items = day.entries,
                key = { entry -> "day:${day.label}:${entry.reminder.titleKey}:${entry.reminder.airDate}:${entry.dateLabel}" },
            ) { entry ->
                val reminder = entry.reminder
                val remembered = reminder.titleKey in state.rememberedKeys
                // Apple's `home-upcoming`-kaartmenu: "Herinner mij" gevolgd door de volledige
                // titelacties (`VeyraTitleMenuItems`).
                val menuItem = reminder.toCatalogItem()
                val queueId = NowQueueStore.key(
                    reminder.tmdbId,
                    reminder.isMovie,
                    reminder.title,
                )
                val queued = queueId in queueIds
                val followLabel = when {
                    watchMemory?.isFollowing(reminder.title) == true -> "Niet meer volgen"
                    reminder.isMovie -> "Volg deze film"
                    else -> "Volg deze serie"
                }
                val gate = privacy
                val canPrivacy = gate != null && gate.hasPIN && reminder.title.isNotBlank()
                val privacyLabel = if (gate != null && canPrivacy && gate.isTitleMarked(reminder.title)) {
                    "Niet meer priv\u00E9"
                } else {
                    "Maak priv\u00E9"
                }
                HomeCardMenu(
                    onRemind = { onToggleReminder(reminder) },
                    // Apple's `home-upcoming`-menu (`VeyraHomeGroups.swift`) houdt de tekst altijd
                    // "Herinner mij · <titel>"; de bel op de kaart laat zien dat hij aanstaat.
                    remindLabel = "Herinner mij · ${reminder.title}",
                    // Apple's `home-upcoming`-menu: na "Herinner mij" de verbergknop (`hideUpcoming`).
                    onHideContinue = { onHideUpcoming(reminder) },
                    onQueue = { onToggleQueue(menuItem) },
                    queueLabel = if (queued) "Haal uit mijn rij" else "Zet in mijn rij",
                    onFollow = watchMemory?.let { { onToggleFollow(menuItem) } },
                    followLabel = followLabel,
                    onSimilar = onOpenSimilar?.let { cb -> { cb(menuItem) } },
                    onArtwork = onOpenArtwork?.let { cb -> { cb(menuItem) } },
                    onUnhide = unhideAction(reminder.tmdbId, reminder.isMovie),
                    onPrivacy = if (canPrivacy) {
                        { onPrivacyToggle(menuItem) }
                    } else {
                        null
                    },
                    privacyLabel = privacyLabel,
                ) {
                    WideCard(
                        artUrl = entry.backdropUrl,
                        logoUrl = reminder.posterUrl,
                        title = reminder.title,
                        subtitle = entry.detailLine,
                        // Apple's Now-pagina verbergt het label "BINNENKORT" boven de kaart
                        // (`hidesTag` voor `home-upcoming-`, en `hidesCardTag: true` op de groep);
                        // alleen de datum staat rechts in de labelregel.
                        // Apple's `cardCaption(trailing:)` + `timeText`: met een exacte uitzendtijd
                        // vandaag alleen het uur ("20:00"), morgen "Morgen 20:00" en verder vooruit
                        // de korte dag en maand; zonder uur "Vandaag", "Morgen" of "wo 9 dec".
                        // Een herinnering zonder datum heeft geen tijd en dus geen rechtertekst.
                        captionTrailing = if (day.date != null) {
                            val airAt = reminder.airAt
                            if (airAt != null) HomeLogic.airingTime(airAt, now) else nowDayLabel(day)
                        } else {
                            null
                        },
                        seasonMark = SeasonMark.resolved(
                            explicit = reminder.seasonMark,
                            episodeCode = reminder.episodeCode,
                        ),
                        // Apple's `UpcomingBentoCard.startsSoon`: binnen 30 minuten begint de uitzending.
                        startsSoon = HomeLogic.startsSoon(reminder.airAt, nowMillis),
                        reminded = remembered,
                        onClick = { onOpenItem(reminder.toCatalogItem()) },
                    )
                }
            }
        }
    }
}
