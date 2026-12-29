package com.veyra.windows.data.servers

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs

enum class DiagnosticState { Found, MatchedNoSources, NotFound, Failed }

/** Eén regel in "Waarom geen bron?": wat elke ingeschakelde server met deze titel deed. */
data class SourceDiagnostic(
    val serverId: String,
    val serverName: String,
    val kind: ServerKind,
    val state: DiagnosticState,
    val message: String,
)

data class SourceLookupResult(
    val sources: List<PlayableSource>,
    val diagnostics: List<SourceDiagnostic>,
) {
    val hasFailures: Boolean get() = diagnostics.any { it.state == DiagnosticState.Failed }
}

/** De afleveringen van een serie uit alle gekoppelde bibliotheken, met per server wat er gebeurde. */
data class SeriesEpisodesResult(
    val episodes: List<LibraryItem>,
    val diagnostics: List<SourceDiagnostic>,
) {
    val hasFailures: Boolean get() = diagnostics.any { it.state == DiagnosticState.Failed }
}

/**
 * Zoekt de bronnen van één titel bij alle ingeschakelde mediaservers tegelijk (Apple:
 * `SourceResolver` + `JellyfinSourceProvider` + `PlexSourceProvider` + `WebDAVSourceProvider`,
 * Google TV: `ExternalSources`). Een trage of kapotte server houdt de andere nooit tegen; elke server
 * levert een regel voor "Waarom geen bron?". Een volledige uitslag wordt drie minuten onthouden, en een
 * antwoord van het voorwerk (`keepingAnswer`) tien minuten.
 */
class SourceResolver(
    private val webDavLibrary: WebDavLibrary = WebDavLibrary(),
    private val now: () -> Long = System::currentTimeMillis,
    /** Alleen voor toetsen: vervangt het echte netwerkwerk per server. */
    private val accountLookup: (suspend (MediaServerAccount, TitleQuery) -> Pair<List<PlayableSource>, SourceDiagnostic>)? = null,
) {
    private data class Cached(val at: Long, val result: SourceLookupResult, val kept: Boolean)

    private val cache = LinkedHashMap<String, Cached>()
    private val inFlight = HashMap<String, CompletableDeferred<SourceLookupResult>>()

    /**
     * Zoekt de bronnen van een titel. Een tweede vraag voor dezelfde titel terwijl de eerste loopt, wacht op
     * hetzelfde antwoord in plaats van alle servers opnieuw te bevragen (Apple: `VeyraSourceLookupCoalescer`);
     * een antwoord van het voorwerk op de detailpagina (`keepingAnswer`) blijft tien minuten klaarliggen.
     */
    suspend fun lookup(
        accounts: List<MediaServerAccount>,
        query: TitleQuery,
        force: Boolean = false,
        keepingAnswer: Boolean = false,
    ): SourceLookupResult {
        val enabled = accounts.filter { it.enabled }
        if (enabled.isEmpty()) return SourceLookupResult(emptyList(), emptyList())
        val key = cacheKey(enabled, query)
        if (!force) cached(key)?.let { return it }

        if (force) return lookupFresh(key, enabled, query, keepingAnswer)
        val (pending, leader) = synchronized(inFlight) {
            val running = inFlight[key]
            if (running != null) {
                running to false
            } else {
                CompletableDeferred<SourceLookupResult>().also { inFlight[key] = it } to true
            }
        }
        if (!leader) return pending.await()
        return try {
            val result = lookupFresh(key, enabled, query, keepingAnswer)
            pending.complete(result)
            result
        } catch (cancelled: CancellationException) {
            pending.cancel(cancelled)
            throw cancelled
        } catch (failure: Throwable) {
            pending.completeExceptionally(failure)
            throw failure
        } finally {
            synchronized(inFlight) {
                if (inFlight[key] === pending) inFlight.remove(key)
            }
        }
    }

    private suspend fun lookupFresh(
        key: String,
        enabled: List<MediaServerAccount>,
        query: TitleQuery,
        keepingAnswer: Boolean,
    ): SourceLookupResult {
        val diagnostics = ArrayList<SourceDiagnostic>()
        val sources = ArrayList<PlayableSource>()
        coroutineScope {
            val outcomes = enabled.map { account ->
                async(Dispatchers.IO) {
                    val timed = withTimeoutOrNull(ACCOUNT_TIMEOUT_MS) {
                        accountLookup?.invoke(account, query) ?: lookupAccount(account, query)
                    }
                    if (timed == null) {
                        Pair(
                            emptyList<PlayableSource>(),
                            SourceDiagnostic(account.id, account.name, account.kind, DiagnosticState.Failed, "Reageert niet op tijd."),
                        )
                    } else {
                        timed
                    }
                }
            }.awaitAll()
            outcomes.forEach { (found, diagnostic) ->
                sources += found
                diagnostics += diagnostic
            }
        }
        val result = SourceLookupResult(sources.distinctBy { it.id }, diagnostics)
        // Een server die niet antwoordde is geen "deze titel heeft geen bron": die uitslag niet onthouden.
        if (!result.hasFailures) remember(key, result, keepingAnswer)
        return result
    }

    /**
     * De afleveringen van een serie uit elke ingeschakelde bibliotheek (Jellyfin, Emby, Trellis, Plex).
     * WebDAV heeft geen afleveringenlijst en zegt dat ook.
     */
    suspend fun episodes(
        accounts: List<MediaServerAccount>,
        query: TitleQuery,
    ): SeriesEpisodesResult {
        val enabled = accounts.filter { it.enabled }
        if (enabled.isEmpty()) return SeriesEpisodesResult(emptyList(), emptyList())
        val diagnostics = ArrayList<SourceDiagnostic>()
        val episodes = ArrayList<LibraryItem>()
        coroutineScope {
            val outcomes = enabled.map { account ->
                async(Dispatchers.IO) {
                    withTimeoutOrNull(ACCOUNT_TIMEOUT_MS) { episodesForAccount(account, query) }
                        ?: Pair(
                            emptyList<LibraryItem>(),
                            SourceDiagnostic(account.id, account.name, account.kind, DiagnosticState.Failed, "Reageert niet op tijd."),
                        )
                }
            }.awaitAll()
            outcomes.forEach { (found, diagnostic) ->
                episodes += found
                diagnostics += diagnostic
            }
        }
        // Dezelfde aflevering uit twee bibliotheken één keer tonen; de bronzoeker vraagt straks toch alle servers.
        val unique = episodes.distinctBy { episode ->
            if (episode.season != null && episode.episode != null) "S${episode.season}E${episode.episode}" else "id:${episode.id}"
        }
        return SeriesEpisodesResult(unique, diagnostics)
    }

    private suspend fun episodesForAccount(
        account: MediaServerAccount,
        query: TitleQuery,
    ): Pair<List<LibraryItem>, SourceDiagnostic> {
        return try {
            when {
                account.kind.usesJellyfinApi -> {
                    val client = JellyfinClient(account)
                    val show = findJellyfin(client, query, type = "Series")
                    if (show == null) {
                        Pair(emptyList(), diagnostic(account, DiagnosticState.NotFound, "Niet gevonden in de bibliotheek."))
                    } else {
                        val found = client.episodes(show.id)
                        if (found.isEmpty()) {
                            Pair(emptyList(), diagnostic(account, DiagnosticState.MatchedNoSources, "Serie gevonden, maar zonder afleveringen."))
                        } else {
                            val tagged = found.map { it.copy(serverId = account.id) }
                            Pair(tagged, diagnostic(account, DiagnosticState.Found, if (found.size == 1) "1 aflevering gevonden." else "${found.size} afleveringen gevonden."))
                        }
                    }
                }
                account.kind == ServerKind.Plex -> {
                    val client = PlexClient(account.url, account.secret)
                    val show = findPlex(client, query, "show")
                    val showKey = show?.ratingKey
                    if (show == null || showKey == null) {
                        Pair(emptyList(), diagnostic(account, DiagnosticState.NotFound, "Niet gevonden in de bibliotheek."))
                    } else {
                        val found = client.episodes(showKey)
                            .mapNotNull { plexLibraryItem(account, client, it, "Episode", showId = showKey) }
                            .filter { it.isEpisode }
                            .distinctBy { it.id }
                            .sortedWith(
                                compareBy<LibraryItem> { it.season ?: Int.MAX_VALUE }
                                    .thenBy { it.episode ?: Int.MAX_VALUE }
                                    .thenBy { it.name },
                            )
                        if (found.isEmpty()) {
                            Pair(emptyList(), diagnostic(account, DiagnosticState.MatchedNoSources, "Serie gevonden, maar zonder afleveringen."))
                        } else {
                            Pair(found, diagnostic(account, DiagnosticState.Found, if (found.size == 1) "1 aflevering gevonden." else "${found.size} afleveringen gevonden."))
                        }
                    }
                }
                account.kind == ServerKind.WebDav -> Pair(
                    emptyList(),
                    diagnostic(account, DiagnosticState.NotFound, "WebDAV heeft geen afleveringenlijst; bekijk de map of zoek een bron."),
                )
                else -> Pair(emptyList(), diagnostic(account, DiagnosticState.NotFound, "Niet gevonden in de bibliotheek."))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Pair(emptyList(), diagnostic(account, DiagnosticState.Failed, error.message ?: "Niet bereikbaar."))
        }
    }

    private suspend fun lookupAccount(
        account: MediaServerAccount,
        query: TitleQuery,
    ): Pair<List<PlayableSource>, SourceDiagnostic> {
        return try {
            when {
                account.kind.usesJellyfinApi -> lookupJellyfin(account, query)
                account.kind == ServerKind.Plex -> lookupPlex(account, query)
                account.kind == ServerKind.WebDav -> lookupWebDav(account, query)
                else -> Pair(emptyList(), diagnostic(account, DiagnosticState.NotFound, "Deze serversoort wordt niet doorzocht."))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: ServerFailure) {
            Pair(emptyList(), diagnostic(account, DiagnosticState.Failed, error.message ?: "Niet bereikbaar."))
        } catch (error: Exception) {
            Pair(emptyList(), diagnostic(account, DiagnosticState.Failed, error.message ?: "Niet bereikbaar."))
        }
    }

    private fun diagnostic(account: MediaServerAccount, state: DiagnosticState, message: String) =
        SourceDiagnostic(account.id, account.name, account.kind, state, message)

    private fun found(account: MediaServerAccount, sources: List<PlayableSource>, notes: String? = null): Pair<List<PlayableSource>, SourceDiagnostic> {
        val message = when (sources.size) {
            1 -> "1 bron gevonden."
            else -> "${sources.size} bronnen gevonden."
        } + (notes?.takeIf { it.isNotBlank() }?.let { " $it" } ?: "")
        return Pair(sources, diagnostic(account, DiagnosticState.Found, message))
    }

    // MARK: - Jellyfin, Emby en Trellis

    private suspend fun lookupJellyfin(
        account: MediaServerAccount,
        query: TitleQuery,
    ): Pair<List<PlayableSource>, SourceDiagnostic> {
        val client = JellyfinClient(account)
        val kindLabel = account.kind.label

        if (query.isSeries) {
            val match = findJellyfin(client, query, type = "Series")
            return if (match != null) {
                Pair(emptyList(), diagnostic(account, DiagnosticState.MatchedNoSources, "In je bibliotheek als serie: ${match.name}. Kies een aflevering in Bibliotheek om de bronnen te zien."))
            } else {
                Pair(emptyList(), diagnostic(account, DiagnosticState.NotFound, "Niet gevonden in de bibliotheek."))
            }
        }

        if (query.isEpisode) {
            val season = query.season
            val number = query.episode
            if (season == null || number == null) {
                return Pair(emptyList(), diagnostic(account, DiagnosticState.NotFound, "Seizoen of aflevering ontbreekt."))
            }
            val show = findJellyfin(client, query, type = "Series")
            if (show != null) {
                val episode = client.episodes(show.id).firstOrNull { it.season == season && it.episode == number }
                if (episode != null) {
                    val sources = client.sources(
                        itemId = episode.id,
                        titleHint = query.title,
                        year = episode.year ?: query.year,
                        itemDisplayTitle = episode.displayTitle,
                        itemOverview = episode.overview,
                    )
                    if (sources.isNotEmpty()) return found(account, sources)
                    val derived = tryDerivedJellyfin(client, account, query)
                    if (derived.isNotEmpty()) return found(account, derived)
                    return Pair(emptyList(), diagnostic(account, DiagnosticState.MatchedNoSources, "Aflevering S%02dE%02d staat in de bibliotheek, maar heeft geen direct afspeelbare bron.%s".format(season, number, notes(client))))
                }
            }
            val derived = tryDerivedJellyfin(client, account, query)
            if (derived.isNotEmpty()) return found(account, derived)
            return Pair(
                emptyList(),
                diagnostic(
                    account,
                    if (show != null) DiagnosticState.MatchedNoSources else DiagnosticState.NotFound,
                    if (show != null) "Aflevering S%02dE%02d niet gevonden op deze $kindLabel-server.%s".format(season, number, notes(client))
                    else "Niet gevonden in de bibliotheek.",
                ),
            )
        }

        // Film
        val match = findJellyfin(client, query, type = "Movie")
        if (match != null) {
            val sources = client.sources(
                itemId = match.id,
                titleHint = query.title,
                year = match.year ?: query.year,
                itemDisplayTitle = match.displayTitle,
                itemOverview = match.overview,
            )
            if (sources.isNotEmpty()) return found(account, sources)
            val derived = tryDerivedJellyfin(client, account, query)
            if (derived.isNotEmpty()) return found(account, derived)
            return Pair(emptyList(), diagnostic(account, DiagnosticState.MatchedNoSources, "Titel staat in de bibliotheek, maar heeft geen direct afspeelbare bron.%s".format(notes(client))))
        }
        val derived = tryDerivedJellyfin(client, account, query)
        if (derived.isNotEmpty()) return found(account, derived)
        return Pair(emptyList(), diagnostic(account, DiagnosticState.NotFound, "Niet gevonden in de bibliotheek."))
    }

    /** Extra uitleg uit de laatste bronvraag: plaatshouders en overgeslagen onbeveiligde bronnen. */
    private fun notes(client: JellyfinClient): String {
        val parts = ArrayList<String>()
        client.placeholderNotes.take(3).forEach { parts += it }
        if (client.insecureSkipped > 0) {
            parts += if (client.insecureSkipped == 1) {
                "Eén bron is overgeslagen: de server biedt die niet via https aan."
            } else {
                "${client.insecureSkipped} bronnen zijn overgeslagen: de server biedt ze niet via https aan."
            }
        }
        return if (parts.isEmpty()) "" else " " + parts.joinToString(" ")
    }

    private suspend fun findJellyfin(client: JellyfinClient, query: TitleQuery, type: String): LibraryItem? {
        val wantedType = type
        // Eerst op extern id: AnyProviderIdEquals=tmdb.N, dezelfde route als Apple en Google TV.
        val tmdb = query.tmdbId
        if (tmdb != null && tmdb > 0) {
            val byId = quietly {
                client.items(
                    includeItemTypes = wantedType,
                    startIndex = 0,
                    limit = 100,
                    recursive = true,
                    anyProviderIdEquals = "tmdb.$tmdb",
                    fields = "ProviderIds,ProductionYear",
                ).items
            }.orEmpty()
            byId.firstOrNull { it.type == wantedType && it.tmdbId == tmdb }?.let { return it }
        }
        // Daarna zoeken op titel en controleren op exact id of titel+jaar; een titel alleen is geen bewijs.
        val candidates = quietly { client.search(query.title, wantedType) }.orEmpty()
            .filter { it.type == wantedType }
        if (wantedType == "Series") {
            candidates.firstOrNull { candidate ->
                (tmdb != null && candidate.tmdbId == tmdb) ||
                    (!query.imdbId.isNullOrBlank() && candidate.imdbId.equals(query.imdbId, ignoreCase = true)) ||
                    WebDavNameParser.normalized(candidate.name) == WebDavNameParser.normalized(query.title)
            }?.let { return it }
        } else {
            candidates.firstOrNull { candidate ->
                (tmdb != null && candidate.tmdbId == tmdb) ||
                    (!query.imdbId.isNullOrBlank() && candidate.imdbId.equals(query.imdbId, ignoreCase = true))
            }?.let { return it }
            candidates.firstOrNull { candidate ->
                WebDavNameParser.normalized(candidate.name) == WebDavNameParser.normalized(query.title) &&
                    (query.year == null || candidate.year == null || abs(candidate.year - query.year) <= 1)
            }?.let { return it }
        }
        // Als de server AnyProviderIdEquals negeerde en de titel in een andere taal bewaart, is er niets meer.
        if (tmdb != null && tmdb > 0) {
            return quietly {
                client.items(
                    includeItemTypes = wantedType,
                    searchTerm = query.title,
                    startIndex = 0,
                    limit = 100,
                    recursive = true,
                    fields = "ProviderIds,ProductionYear",
                ).items.firstOrNull { it.type == wantedType && it.tmdbId == tmdb }
            }
        }
        return null
    }

    /** Een hulpvraag die mag mislukken zonder de rest te stoppen; annuleren (timeout) gaat wel door. */
    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    /**
     * De afgeleide id's waarop een Jellyfin-compatibele server (Trellis, of AIOStreams-achtige hub) een
     * titel direct kan openen. Alleen geprobeerd als de gewone route niets opleverde.
     */
    private suspend fun tryDerivedJellyfin(
        client: JellyfinClient,
        account: MediaServerAccount,
        query: TitleQuery,
    ): List<PlayableSource> {
        val candidates = if (account.kind == ServerKind.Trellis) trellisCandidates(query) else jellyfinDerivedCandidates(query)
        for (id in candidates) {
            val found = try {
                client.sources(
                    itemId = id,
                    titleHint = query.title,
                    year = query.year,
                    itemDisplayTitle = query.title,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                continue
            }
            if (found.isNotEmpty()) return found
        }
        return emptyList()
    }

    private fun trellisCandidates(query: TitleQuery): List<String> {
        val content = DerivedItemId.Trellis.contentId(query.imdbId, query.tmdbId) ?: return emptyList()
        return if (query.isEpisode) {
            val season = query.season
            val episode = query.episode
            if (season == null || episode == null) emptyList()
            else listOfNotNull(DerivedItemId.Trellis.episode(content, season, episode))
        } else if (query.isSeries) {
            emptyList()
        } else {
            listOf(DerivedItemId.Trellis.movie(content))
        }
    }

    private fun jellyfinDerivedCandidates(query: TitleQuery): List<String> {
        val result = ArrayList<String>()
        val imdb = query.imdbId?.trim()?.takeIf { it.isNotEmpty() }
        val tmdb = query.tmdbId?.takeIf { it > 0 }
        fun add(provider: String, value: String) {
            val id = if (query.isEpisode) {
                val season = query.season
                val episode = query.episode
                if (season == null || episode == null) null
                else DerivedItemId.jellyfin(provider, value, DerivedItemId.KIND_EPISODE, "series", season, episode)
            } else if (query.isSeries) {
                null
            } else {
                DerivedItemId.jellyfin(provider, value, DerivedItemId.KIND_MOVIE, "movie")
            }
            if (id != null) result += id
        }
        imdb?.let { add("imdb", it) }
        tmdb?.let { add("tmdb", it.toString()) }
        return result
    }

    // MARK: - Plex

    private suspend fun lookupPlex(
        account: MediaServerAccount,
        query: TitleQuery,
    ): Pair<List<PlayableSource>, SourceDiagnostic> {
        val client = PlexClient(account.url, account.secret)

        if (query.isSeries) {
            val show = findPlex(client, query, "show")
            return if (show != null) {
                Pair(emptyList(), diagnostic(account, DiagnosticState.MatchedNoSources, "In je bibliotheek als serie: ${show.title ?: query.title}. Kies een aflevering in Bibliotheek om de bronnen te zien."))
            } else {
                Pair(emptyList(), diagnostic(account, DiagnosticState.NotFound, "Niet gevonden in de bibliotheek."))
            }
        }

        if (query.isEpisode) {
            val season = query.season
            val number = query.episode
            if (season == null || number == null) {
                return Pair(emptyList(), diagnostic(account, DiagnosticState.NotFound, "Seizoen of aflevering ontbreekt."))
            }
            val show = findPlex(client, query, "show")
                ?: return Pair(emptyList(), diagnostic(account, DiagnosticState.NotFound, "Niet gevonden in de bibliotheek."))
            val showKey = show.ratingKey
                ?: return Pair(emptyList(), diagnostic(account, DiagnosticState.MatchedNoSources, "Deze serie heeft geen Plex-sleutel."))
            val episode = client.episodes(showKey).firstOrNull { it.parentIndex == season && it.index == number }
                ?: return Pair(emptyList(), diagnostic(account, DiagnosticState.MatchedNoSources, "Aflevering S%02dE%02d niet gevonden op deze Plex-server.".format(season, number)))
            val full = if (episode.media.isEmpty() && episode.ratingKey != null) {
                client.metadata(episode.ratingKey) ?: episode
            } else episode
            val sources = client.sources(full, account, "${query.title} S%02dE%02d".format(season, number))
            return if (sources.isNotEmpty()) found(account, sources)
            else Pair(emptyList(), diagnostic(account, DiagnosticState.MatchedNoSources, "Aflevering staat op Plex, maar heeft geen direct afspeelbare bron."))
        }

        val match = findPlex(client, query, "movie")
            ?: return Pair(emptyList(), diagnostic(account, DiagnosticState.NotFound, "Niet gevonden in de bibliotheek."))
        val full = match.ratingKey?.let { client.metadata(it) } ?: match
        val sources = client.sources(full, account, query.title)
        return if (sources.isNotEmpty()) found(account, sources)
        else Pair(emptyList(), diagnostic(account, DiagnosticState.MatchedNoSources, "Titel staat op Plex, maar heeft geen direct afspeelbare bron."))
    }

    private suspend fun findPlex(client: PlexClient, query: TitleQuery, plexType: String): PlexClient.Metadata? {
        val candidates = client.search(query.title, plexType)
        candidates.firstOrNull { candidate ->
            candidate.guids.any { PlexGuid.matches(it, query.imdbId, query.tmdbId) }
        }?.let { return it }
        val wanted = PlexGuid.normalized(query.title)
        if (wanted.isEmpty()) return null
        return candidates.firstOrNull { candidate ->
            if (PlexGuid.normalized(candidate.title.orEmpty()) != wanted) return@firstOrNull false
            plexType != "movie" || query.year == null || candidate.year == null || abs(candidate.year - query.year) <= 1
        }
    }

    // MARK: - WebDAV

    private suspend fun lookupWebDav(
        account: MediaServerAccount,
        query: TitleQuery,
    ): Pair<List<PlayableSource>, SourceDiagnostic> {
        if (query.isSeries) {
            return Pair(emptyList(), diagnostic(account, DiagnosticState.NotFound, "WebDAV heeft alleen losse bestanden; bekijk de map in Bibliotheek."))
        }
        val client = WebDavClient(account.url, account.username, account.secret)
        val sources = webDavLibrary.sources(query, account, client)
        return if (sources.isNotEmpty()) found(account, sources)
        else Pair(emptyList(), diagnostic(account, DiagnosticState.NotFound, "Geen videobestand gevonden dat bij deze titel past."))
    }

    // MARK: - Onthouden

    fun forget(serverId: String? = null) {
        if (serverId != null) webDavLibrary.forget(serverId)
        synchronized(cache) { cache.clear() }
    }

    fun forgetAll() {
        webDavLibrary.forgetAll()
        synchronized(cache) { cache.clear() }
    }

    private fun cacheKey(accounts: List<MediaServerAccount>, query: TitleQuery): String {
        val raw = accounts.joinToString("|") {
            listOf(it.id, it.kind.name, it.url, it.userId, it.secret, it.enabled.toString()).joinToString(":")
        } + "#" + listOf(
            query.title.lowercase(Locale.ROOT).trim(),
            query.year?.toString().orEmpty(),
            query.isEpisode.toString(),
            query.isSeries.toString(),
            query.season?.toString().orEmpty(),
            query.episode?.toString().orEmpty(),
            query.tmdbId?.toString().orEmpty(),
            query.imdbId.orEmpty(),
        ).joinToString("|")
        return MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    private fun cached(key: String): SourceLookupResult? = synchronized(cache) {
        val entry = cache[key] ?: return null
        val lifetime = if (entry.kept) KEEP_TTL_MS else CACHE_TTL_MS
        if (now() - entry.at >= lifetime) {
            cache.remove(key)
            return null
        }
        entry.result
    }

    private fun remember(key: String, result: SourceLookupResult, kept: Boolean) {
        synchronized(cache) {
            cache[key] = Cached(now(), result, kept)
            if (cache.size > 12) {
                val cutoff = now() - KEEP_TTL_MS
                cache.entries.removeAll { it.value.at < cutoff }
                while (cache.size > 12) {
                    val oldest = cache.entries.minByOrNull { it.value.at } ?: break
                    cache.remove(oldest.key)
                }
            }
        }
    }

    companion object {
        private const val ACCOUNT_TIMEOUT_MS = 20_000L
        private const val CACHE_TTL_MS = 3 * 60_000L
        /** Een antwoord van het voorwerk op de detailpagina staat tien minuten klaar (Apple: `readyLifetime`). */
        const val KEEP_TTL_MS = 10 * 60_000L
    }
}

/** De vraag die de catalogus aan de servers stelt. */
fun CatalogItem.toTitleQuery(): TitleQuery = TitleQuery(
    title = title,
    year = year?.toIntOrNull(),
    isEpisode = false,
    isSeries = kind == MediaKind.Series,
    tmdbId = id.toLong().takeIf { it > 0 },
)
