package com.veyra.windows.data.trakt

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.personal.WatchHistoryStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** De stand van de Trakt-koppeling, gedeeld tussen het Trakt-scherm en Instellingen > Trakt. */
sealed interface TraktLinkState {
    /** Nog geen eigen Trakt-app ingevuld (client-id en geheim ontbreken). */
    data object Unconfigured : TraktLinkState

    /** Ingevuld, maar nog niet gekoppeld. */
    data object Unlinked : TraktLinkState

    /** Wacht op goedkeuring: de kijker voert [code] in op auth.trakt.tv. */
    data class Waiting(val code: DeviceCode) : TraktLinkState

    data object Linked : TraktLinkState
}

/** De Trakt-bibliotheek zoals het Trakt-scherm hem toont. */
data class TraktLibraryState(
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val watchlist: List<TraktTitle> = emptyList(),
    val continueWatching: List<TraktTitle> = emptyList(),
    val history: List<TraktTitle> = emptyList(),
    val ratings: List<TraktTitle> = emptyList(),
    val lists: List<TraktList> = emptyList(),
    val watchedMovies: Set<Long> = emptySet(),
    val watchedShows: Set<Long> = emptySet(),
    /**
     * Per serie hoeveel afleveringen je gezien hebt tegenover hoeveel er zijn uitgezonden
     * (Apple: `TraktStore.watchedShows` → `airedEpisodes`). Nodig voor het verschil tussen
     * "Bekeken" en "N te gaan" op posters en de titelpagina.
     */
    val watchedDetails: WatchedShowDetails = WatchedShowDetails(emptyMap(), emptySet(), emptyMap()),
    val error: String? = null,
)

/** Uitkomst van één synchronisatieronde, zoals het scherm die toont. */
data class TraktSyncSummary(
    val uploaded: Int = 0,
    val imported: Int = 0,
    val failure: TraktFailure? = null,
)

/**
 * Houdt de Trakt-koppeling bij voor de hele app (Apple: `TraktViewModel`, Google TV:
 * `TraktViewModel`): koppelen met een code, de bibliotheek laden, de kijkgeschiedenis in twee
 * richtingen synchroniseren en de persoonlijke acties op de titelpagina doorgeven aan Trakt.
 * Netwerkaanroepen lopen op de IO-draad; de toestand is veilig vanuit Compose te lezen.
 */
class TraktController(
    val store: TraktStore = TraktStore(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val clientFactory: (TraktCredentials) -> TraktClient = { TraktClient(it) },
    val outbox: TraktOutbox = TraktOutbox(store.path.resolveSibling("trakt-outbox.json")),
    private val airTimes: TVmazeAirTimes = TVmazeAirTimes.shared,
) {
    var linked by mutableStateOf(store.isLinked)
        private set
    var configured by mutableStateOf(store.credentials().configured)
        private set
    var linkState by mutableStateOf<TraktLinkState>(
        if (!configured) TraktLinkState.Unconfigured else if (linked) TraktLinkState.Linked else TraktLinkState.Unlinked,
    )
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    /**
     * De laatste echte storing van Trakt, voor de foutbalk op de titelpagina's (Apple's
     * `TraktStore.errorMessage` + `VeyraTraktErrorBanner`). `message` is de losse melding van een
     * handeling; deze blijft staan tot een geslaagde synchronisatie en slaat een 429/503 over,
     * want dat lost zichzelf op.
     */
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var library by mutableStateOf(TraktLibraryState())
        private set
    var lastSync by mutableStateOf<TraktSyncSummary?>(null)
        private set
    /** Hoeveel kijkgebeurtenissen nog op een nieuwe poging wachten. */
    var pendingOutbox by mutableStateOf(outbox.pendingCount())
        private set

    private var linkCancelled = false

    val uploadHistory: Boolean get() = store.load().uploadHistory
    val importHistory: Boolean get() = store.load().importHistory
    val scrobbleEnabled: Boolean get() = store.load().scrobbleEnabled

    private fun client(): TraktClient = clientFactory(store.credentials())

    private fun failureText(error: Throwable): String = when (error) {
        is TraktFailure -> error.message ?: "Trakt gaf geen antwoord."
        is UnknownHostException, is ConnectException -> "Geen verbinding met Trakt. Controleer je netwerk en probeer het opnieuw."
        is SocketTimeoutException -> "Trakt reageert niet op tijd. Probeer het later opnieuw."
        else -> error.message?.takeIf { it.isNotBlank() } ?: "De Trakt-koppeling lukte niet."
    }

    /** Apple: `TraktStore.isTemporaryThrottle` — een limiet (429) of tijdelijke pauze (503) lost zichzelf op. */
    private fun isTemporaryThrottle(error: Throwable): Boolean =
        error is TraktFailure && (error.status == 429 || error.status == 503)

    fun changeMessage(text: String?) {
        message = text
    }

    /** Bewaart de eigen Trakt-app (client-id en geheim) in de kluis. */
    fun saveCredentials(clientId: String, clientSecret: String) {
        store.saveCredentials(clientId, clientSecret)
        configured = store.credentials().configured
        linkState = when {
            !configured -> TraktLinkState.Unconfigured
            linked -> TraktLinkState.Linked
            linkState is TraktLinkState.Waiting -> linkState
            else -> TraktLinkState.Unlinked
        }
        message = if (configured) "De Trakt-app is bewaard." else "Vul zowel de client-id als het geheim in."
    }

    private fun refreshLinkState() {
        linked = store.isLinked
        configured = store.credentials().configured
        linkState = when {
            !configured -> TraktLinkState.Unconfigured
            linked -> TraktLinkState.Linked
            else -> TraktLinkState.Unlinked
        }
    }

    fun cancelLink() {
        linkCancelled = true
        if (!linked) linkState = if (configured) TraktLinkState.Unlinked else TraktLinkState.Unconfigured
        message = null
    }

    /**
     * Start de device-code-koppeling: vraagt een code op, toont hem en wacht tot de kijker hem op
     * auth.trakt.tv invoert. Daarna staat het token in de kluis. Suspenderend; vanaf een UI-scope.
     */
    suspend fun link() {
        if (linked || !configured || busy) return
        busy = true
        linkCancelled = false
        message = null
        try {
            val client = client()
            val code = withContext(Dispatchers.IO) { client.deviceCode() }
            linkState = TraktLinkState.Waiting(code)
            val deadline = clock() + code.expiresIn.coerceAtLeast(60) * 1000L
            while (!linkCancelled && clock() < deadline) {
                val token = withContext(Dispatchers.IO) { client.pollToken(code, clock()) }
                if (token != null) {
                    store.saveToken(token)
                    store.setImportedSince(0L)
                    refreshLinkState()
                    errorMessage = null
                    message = "Trakt is gekoppeld."
                    return
                }
                delay(code.interval.coerceAtLeast(1) * 1000L)
            }
            if (!linkCancelled) message = "De code is verlopen. Vraag een nieuwe aan."
            if (!linked) linkState = if (configured) TraktLinkState.Unlinked else TraktLinkState.Unconfigured
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            message = failureText(error)
            if (!linked) linkState = if (configured) TraktLinkState.Unlinked else TraktLinkState.Unconfigured
        } finally {
            busy = false
        }
    }

    /** Verbreekt de koppeling: het token wordt bij Trakt ingetrokken (als dat lukt) en uit de kluis gewist. */
    suspend fun disconnect() {
        if (busy) return
        busy = true
        try {
            withContext(Dispatchers.IO) {
                val token = store.token()
                if (token != null) runCatching { client().revoke(token) }
            }
        } finally {
            store.clearToken()
            store.setImportedSince(0L)
            outbox.removeAll()
            pendingOutbox = 0
            library = TraktLibraryState()
            lastSync = null
            refreshLinkState()
            message = "De koppeling met Trakt is verbroken."
            busy = false
        }
    }

    fun setUploadHistory(enabled: Boolean) {
        store.setUploadHistory(enabled)
    }

    fun setImportHistory(enabled: Boolean) {
        store.setImportHistory(enabled)
    }

    fun setScrobbleEnabled(enabled: Boolean) {
        store.setScrobbleEnabled(enabled)
    }

    /** Een geldig toegangstoken, of null (dan is de koppeling verlopen). */
    private fun access(): String? = TraktSession(store, client(), clock).accessToken {
        refreshLinkState()
        message = "Trakt heeft de koppeling ingetrokken. Koppel opnieuw."
    }?.also { refreshLinkState() }

    /**
     * Synchroniseert de kijkgeschiedenis in twee richtingen: uploadt wat nog niet naar Trakt ging en
     * importeert wat Trakt sinds de vorige ronde weet. Werkt alleen als de kijker de keuze aan heeft staan.
     */
    suspend fun syncHistory(historyStore: WatchHistoryStore): TraktSyncSummary {
        // Eerst wat er nog in de uitgaande wachtrij staat (Apple: `VeyraTraktHistorySync.cycle`),
        // dan pas de gewone geschiedenis-ronde.
        runCatching { flushOutbox() }
        val summary = runSync(historyStore)
        lastSync = summary
        summary.failure?.let { message = failureText(it) }
        return summary
    }

    private suspend fun runSync(historyStore: WatchHistoryStore): TraktSyncSummary {
        if (!linked || busy) return TraktSyncSummary(failure = null)
        busy = true
        try {
            return withContext(Dispatchers.IO) {
                val access = access() ?: return@withContext TraktSyncSummary()
                val prefs = store.load()
                val outcome = TraktSync.run(
                    client = client(),
                    access = access,
                    start = historyStore.all(),
                    importedSince = prefs.importedSince,
                    upload = prefs.uploadHistory,
                    now = clock(),
                )
                if (outcome.syncedIds.isNotEmpty()) historyStore.markSynced(outcome.syncedIds)
                if (prefs.importHistory) {
                    historyStore.merge(outcome.importedEvents)
                    store.setImportedSince(outcome.importedUpTo)
                }
                TraktSyncSummary(outcome.uploaded, if (prefs.importHistory) outcome.imported else 0, outcome.failure)
            }
        } finally {
            busy = false
        }
    }

    /** Bij het starten of na het koppelen: synchroniseert de geschiedenis en laadt de bibliotheek. */
    suspend fun syncOnStart(historyStore: WatchHistoryStore) {
        if (!linked) return
        val summary = syncHistory(historyStore)
        loadLibrary()
        if (summary.failure == null && summary.uploaded + summary.imported > 0) {
            message = "Gesynchroniseerd met Trakt: ${summary.uploaded} geupload, ${summary.imported} geimporteerd."
        }
    }

    /** Laadt kijklijst, verder kijken, geschiedenis, beoordelingen, lijsten en wat je gezien hebt. */
    suspend fun loadLibrary() {
        if (!linked) return
        library = library.copy(loading = true, error = null)
        errorMessage = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                val access = access() ?: throw TraktFailure("De koppeling met Trakt is verlopen.")
                val client = client()
                val lib = TraktLibrary(client)
                TraktLibraryState(
                    loaded = true,
                    loading = false,
                    watchlist = lib.watchlist(access),
                    continueWatching = lib.continueList(access),
                    history = lib.historyPage(access, 1).first,
                    ratings = lib.ratings(access),
                    lists = lib.lists(access),
                    watchedMovies = runCatching { lib.watchedMovies(access) }.getOrDefault(emptySet()),
                    watchedShows = runCatching { lib.watchedShows(access) }.getOrDefault(emptySet()),
                    watchedDetails = runCatching { lib.watchedDetails(access) }
                        .getOrDefault(WatchedShowDetails(emptyMap(), emptySet(), emptyMap())),
                )
            }
            library = loaded
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            library = library.copy(loading = false, loaded = true, error = failureText(error))
            if (!isTemporaryThrottle(error)) errorMessage = failureText(error)
        }
    }

    /**
     * De kalender van Trakt voor "Binnenkort" (Apple: `TraktHome.upcoming`): komende afleveringen
     * van wat je volgt en filmreleases, met de exacte uitzendtijd. Waar Trakt alleen middernacht
     * UTC als plaatsvervanger geeft, haalt [TVmazeAirTimes] het echte uur op zolang [exactTimes]
     * aan staat (Apple: `VeyraNowSettings.exactAirTimesOn`). Leeg als Trakt niet gekoppeld is of
     * niet antwoordt; het netwerk of een tijdelijke fout mag "Binnenkort" nooit blokkeren.
     */
    suspend fun calendarUpcoming(days: Int = 14, exactTimes: Boolean = true): List<TraktCalendarEntry> {
        if (!linked) return emptyList()
        return try {
            val entries = withContext(Dispatchers.IO) {
                val access = access() ?: return@withContext emptyList()
                TraktLibrary(client()).calendarUpcoming(access, days)
            }
            val corrected = if (exactTimes) {
                withContext(Dispatchers.IO) { airTimes.applyToCalendar(entries) }
            } else {
                entries
            }
            corrected.sortedBy { it.airAt }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun <T> withLibrary(block: (TraktLibrary, String) -> T): Result<T> {
        if (!linked) return Result.failure(TraktFailure("Trakt is niet gekoppeld."))
        return try {
            val result = withContext(Dispatchers.IO) {
                val access = access() ?: throw TraktFailure("De koppeling met Trakt is verlopen.")
                block(TraktLibrary(client()), access)
            }
            library = library.copy(loaded = false)
            loadLibrary()
            Result.success(result)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            message = failureText(error)
            if (!isTemporaryThrottle(error)) errorMessage = failureText(error)
            Result.failure(error)
        }
    }

    suspend fun markWatched(title: TraktTitle, watched: Boolean): Result<Unit> =
        withLibrary { lib, access -> lib.markWatched(access, title, watched) }

    /** Een heel seizoen van een serie als bekeken (of niet bekeken) op Trakt. */
    suspend fun markSeasonWatched(tmdbId: Long, season: Int, watched: Boolean): Result<Unit> =
        withLibrary { lib, access -> lib.markSeasonWatched(access, tmdbId, season, watched) }

    suspend fun rate(title: TraktTitle, rating: Int?): Result<Unit> =
        withLibrary { lib, access -> lib.rate(access, title, rating) }

    suspend fun removeWatchlistItem(title: TraktTitle): Result<Unit> =
        withLibrary { lib, access -> lib.removeWatchlist(access, title) }

    suspend fun removePlaybackItem(playbackId: Long): Result<Unit> =
        withLibrary { lib, access -> lib.removePlayback(access, playbackId) }

    suspend fun createList(name: String): Result<Unit> =
        withLibrary { lib, access -> lib.createList(access, name) }

    suspend fun renameList(id: String, name: String): Result<Unit> =
        withLibrary { lib, access -> lib.renameList(access, id, name) }

    suspend fun deleteList(id: String): Result<Unit> =
        withLibrary { lib, access -> lib.deleteList(access, id) }

    suspend fun toggleListItem(listId: String, title: TraktTitle, include: Boolean): Result<Unit> =
        withLibrary { lib, access -> lib.addToList(access, listId, title, include) }

    suspend fun listItems(listId: String): Result<List<TraktTitle>> {
        if (!linked) return Result.failure(TraktFailure("Trakt is niet gekoppeld."))
        return try {
            val items = withContext(Dispatchers.IO) {
                val access = access() ?: throw TraktFailure("De koppeling met Trakt is verlopen.")
                TraktLibrary(client()).listItems(access, listId)
            }
            Result.success(items)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            message = failureText(error)
            Result.failure(error)
        }
    }

    /** Een volgende pagina kijkgeschiedenis (Apple: `TraktStore.historyPage`). */
    suspend fun historyPage(page: Int): Result<Pair<List<TraktTitle>, Boolean>> {
        if (!linked) return Result.failure(TraktFailure("Trakt is niet gekoppeld."))
        return try {
            val result = withContext(Dispatchers.IO) {
                val access = access() ?: throw TraktFailure("De koppeling met Trakt is verlopen.")
                TraktLibrary(client()).historyPage(access, page)
            }
            Result.success(result)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            message = failureText(error)
            Result.failure(error)
        }
    }

    // Kijkvoortgang (scrobbelen), de uitgaande wachtrij en de openbare lijsten.

    private fun outboxEntry(ref: TraktRef, title: String, at: Long): TraktOutboxItem = TraktOutboxItem(
        kind = if (ref.isEpisode) "episode" else "movie",
        tmdbId = ref.tmdbId,
        title = title,
        season = if (ref.isEpisode) ref.season else null,
        number = if (ref.isEpisode) ref.number else null,
        watchedAt = at,
    )

    /**
     * Meldt kijkvoortgang aan Trakt (Apple: `TraktStore.scrobble`). Lukt versturen niet, dan gaat de
     * gebeurtenis de wachtrij in: een afgekeken titel wordt later met het echte kijkmoment als
     * geschiedenis toegevoegd, een hervatpunt (3-80%) als laatste stand. Alleen voor films en
     * afleveringen met een TMDB-id.
     */
    suspend fun scrobble(action: String, ref: TraktRef, title: String, progress: Double, now: Long? = null) {
        if (!linked || !scrobbleEnabled || !progress.isFinite() || ref.tmdbId <= 0) return
        if (action !in listOf("start", "pause", "stop")) return
        if (action != "start" && progress < 1.0) return
        val at = now ?: clock()
        // Trakt weigert start/pause op 100% (422 progress_too_high); alleen stop mag naar 100.
        val bounded = minOf(if (action == "stop") 100.0 else 99.9, maxOf(0.0, progress))
        val entry = outboxEntry(ref, title, at)
        val outcome = runCatching {
            withContext(Dispatchers.IO) {
                val access = access() ?: throw TraktFailure("De koppeling met Trakt is verlopen.")
                client().scrobble(access, action, ref, bounded)
            }
        }
        if (outcome.exceptionOrNull() == null) {
            outbox.supersede(
                entry,
                if (action == "stop" && bounded >= 80) setOf("progress", "remove") else setOf("progress"),
            )
        } else {
            when {
                action == "stop" && bounded >= 80 -> outbox.enqueue(entry)
                (action == "pause" || action == "stop") && bounded >= 3 && bounded < 80 -> outbox.upsert(
                    entry.copy(
                        id = "progress:${entry.kind}:${ref.tmdbId}:${ref.season ?: 0}:${ref.number ?: 0}",
                        action = "progress",
                        progressPercent = bounded,
                    ),
                )
            }
        }
        pendingOutbox = outbox.pendingCount()
    }

    /**
     * Verstuurt wat er in de uitgaande wachtrij staat en aan de beurt is (Apple: `flushOutbox`).
     * `force`: ook items proberen die nog op hun wachttijd staan. Stopt na de eerste fout, zodat
     * een storing of API-limiet niet tientallen keren geprobeerd wordt.
     */
    suspend fun flushOutbox(force: Boolean = false) {
        if (!linked || !scrobbleEnabled) {
            pendingOutbox = outbox.pendingCount()
            return
        }
        val due = outbox.due(if (force) Long.MAX_VALUE else clock())
        if (due.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                val access = access() ?: return@withContext
                val client = client()
                for (item in due) {
                    if (!linked || !scrobbleEnabled) break
                    val tmdb = item.tmdbId
                    if (tmdb == null) {
                        outbox.complete(item)
                        continue
                    }
                    try {
                        when (item.resolvedAction) {
                            "remove" -> client.syncHistory(
                                access, item.kind == "episode", include = false, tmdbId = tmdb,
                                season = item.season, number = item.number,
                            )
                            "progress" -> client.scrobble(
                                access, "pause",
                                TraktRef(item.kind == "episode", tmdb, item.season, item.number),
                                (item.progressPercent ?: 0.0).coerceIn(0.0, 99.9),
                            )
                            else -> client.syncHistory(
                                access, item.kind == "episode", include = true, tmdbId = tmdb,
                                watchedAt = item.watchedAt, season = item.season, number = item.number,
                            )
                        }
                        outbox.complete(item)
                    } catch (error: TraktFailure) {
                        outbox.fail(item.id, clock(), error.retryAfter?.takeIf { it > 0 }?.times(1000L))
                        // Apple: "Kijkvoortgang niet bevestigd door Trakt. …" — een limiet of tijdelijke
                        // pauze slaat de balk over, want de wachtrij probeert het vanzelf opnieuw.
                        if (!isTemporaryThrottle(error)) {
                            errorMessage = "Kijkvoortgang niet bevestigd door Trakt. ${failureText(error)}"
                        }
                        break
                    }
                }
            }
        }
        pendingOutbox = outbox.pendingCount()
    }

    @Volatile
    private var discovery: TraktListDiscovery? = null
    @Volatile
    private var discoveryClientId: String? = null

    @Synchronized
    private fun discovery(): TraktListDiscovery {
        val id = store.clientId()
        val current = discovery
        if (current != null && discoveryClientId == id) return current
        return TraktListDiscovery(clientFactory(store.credentials()), clock).also {
            discovery = it
            discoveryClientId = id
        }
    }

    /**
     * De openbare Trakt-lijsten van andere kijkers met deze titel (Apple: `TraktListLookup`).
     * `null` als Trakt niet ingesteld is of het ophalen faalde; een lege lijst betekent echt geen lijsten.
     */
    suspend fun publicLists(subject: TraktListSubject): List<TraktPublicList>? {
        if (!store.credentials().configured) return null
        return withContext(Dispatchers.IO) { runCatching { discovery().lists(subject) }.getOrNull() }
    }

    /** De titels van een openbare Trakt-lijst, voor het lijstscherm. */
    suspend fun publicListItems(list: TraktPublicList): List<TraktTitle> {
        if (!store.credentials().configured) return emptyList()
        return withContext(Dispatchers.IO) { runCatching { discovery().items(list) }.getOrDefault(emptyList()) }
    }

    /** De eigen lijsten van de gekoppelde Trakt-account, voor de plankkiezer. */
    suspend fun personalListsNow(): List<TraktList> {
        if (!linked) return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching {
                val access = access() ?: return@runCatching emptyList<TraktList>()
                TraktLibrary(client()).lists(access)
            }.getOrDefault(emptyList())
        }
    }

    /** Naam en openbaarheid van een openbare Trakt-lijst, voor een eigen plank. */
    suspend fun publicListInfoNow(listId: String): TraktPublicShelf.Info? {
        if (!store.credentials().configured) return null
        return withContext(Dispatchers.IO) {
            runCatching { TraktPublicShelf.info(client().publicRequest("lists/$listId?extended=full")) }.getOrNull()
        }
    }

    /** De titels van een openbare Trakt-lijst, voor een eigen plank. */
    suspend fun publicListTitlesNow(listId: String): List<TraktTitle> {
        if (!store.credentials().configured) return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching {
                TraktParse.listItems(client().publicRequest("lists/$listId/items/movie,show?limit=100&extended=full"))
            }.getOrDefault(emptyList())
        }
    }

    /**
     * Geeft een hart, kijklijst-keuze of cijfer van de titelpagina door aan Trakt, als de koppeling
     * er is. Lukt doorgeven niet, dan blijft de eigen keuze op deze pc staan en komt er een melding.
     */
    suspend fun mirrorFavorite(item: CatalogItem, include: Boolean) {
        mirror(item) { _, access, isMovie, tmdb -> client().setFavorite(access, isMovie, tmdb, include) }
    }

    suspend fun mirrorWatchlist(item: CatalogItem, include: Boolean) {
        mirror(item) { _, access, isMovie, tmdb -> client().setWatchlistItem(access, isMovie, tmdb, include) }
    }

    suspend fun mirrorRating(item: CatalogItem, rating: Int?) {
        mirror(item) { _, access, isMovie, tmdb -> client().setRating(access, isMovie, tmdb, rating) }
    }

    private suspend fun mirror(
        item: CatalogItem,
        block: (TraktLibrary, String, Boolean, Long) -> Unit,
    ) {
        if (!linked || item.id <= 0) return
        val tmdb = item.id.toLong()
        val isMovie = item.kind == MediaKind.Movie
        runCatching {
            withContext(Dispatchers.IO) {
                val access = access() ?: return@withContext
                block(TraktLibrary(client()), access, isMovie, tmdb)
            }
        }.exceptionOrNull()?.let { message = failureText(it) }
    }
}
