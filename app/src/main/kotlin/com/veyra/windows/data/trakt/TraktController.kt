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
    val error: String? = null,
)

/** Uitkomst van ��n synchronisatieronde, zoals het scherm die toont. */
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
    var library by mutableStateOf(TraktLibraryState())
        private set
    var lastSync by mutableStateOf<TraktSyncSummary?>(null)
        private set

    private var linkCancelled = false

    val uploadHistory: Boolean get() = store.load().uploadHistory
    val importHistory: Boolean get() = store.load().importHistory

    private fun client(): TraktClient = clientFactory(store.credentials())

    private fun failureText(error: Throwable): String = when (error) {
        is TraktFailure -> error.message ?: "Trakt gaf geen antwoord."
        is UnknownHostException, is ConnectException -> "Geen verbinding met Trakt. Controleer je netwerk en probeer het opnieuw."
        is SocketTimeoutException -> "Trakt reageert niet op tijd. Probeer het later opnieuw."
        else -> error.message?.takeIf { it.isNotBlank() } ?: "De Trakt-koppeling lukte niet."
    }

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
                )
            }
            library = loaded
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            library = library.copy(loading = false, loaded = true, error = failureText(error))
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
            Result.failure(error)
        }
    }

    suspend fun markWatched(title: TraktTitle, watched: Boolean): Result<Unit> =
        withLibrary { lib, access -> lib.markWatched(access, title, watched) }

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
