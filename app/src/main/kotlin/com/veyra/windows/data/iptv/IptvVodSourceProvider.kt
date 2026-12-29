package com.veyra.windows.data.iptv

import com.veyra.windows.data.personal.TitleKey
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.TitleQuery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Wanneer een bewaarde film- of seriecatalogus opnieuw van de aanbieder gevraagd mag worden als
 * een titel er niet in staat (Apple: `IPTVVODSourceProvider.mayLookAgain`, 27 december 2026,
 * `956563bc`). Een volledige catalogus is tientallen MB's; een titel die de aanbieder gewoon niet
 * heeft, mag niet elke ronde een nieuwe download kosten. Pas na twee uur is het aannemelijk dat er
 * iets bijgekomen is. De bewaarde lijst zelf blijft tot zes uur bruikbaar.
 */
internal object IptvVodCatalogLookAgain {
    const val LOOK_AGAIN_MS: Long = 2 * 60 * 60_000L
    const val CACHE_LIFETIME_MS: Long = 6 * 60 * 60_000L

    fun fromCache(loadedAt: Long, now: Long): Boolean = now - loadedAt < CACHE_LIFETIME_MS
    fun mayLookAgain(loadedAt: Long, now: Long): Boolean = now - loadedAt >= LOOK_AGAIN_MS
}

/**
 * IPTV-films en -series als bron in "Selecteer bron" (Apple: `IPTVVODSourceProvider`, Google TV:
 * `IptvCatalogSources`). Alleen Xtream-portals hebben een eigen videotheek en seriebibliotheek; een
 * M3U-playlist levert live zenders. Zoeken gaat op genormaliseerde titel en jaartal (±1), net als bij
 * een mediaserver. Een fout bij één portal laat de andere portals en servers ongemoeid.
 */
object IptvVodSourceProvider {
    /**
     * Hoe lang een film- of seriecatalogus in het geheugen blijft (Apple: `IPTVVODCatalogCache.lifetime`,
     * drie minuten). Daarna leest een volgende zoekactie hem van schijf; de schijfkopie blijft zes uur.
     */
    internal const val MEMORY_LIFETIME_MS = 3 * 60_000L
    internal const val MAX_MEMORY_ENTRIES = 2
    private const val MAX_MATCHES = 3
    private const val MAX_SERIES_EPISODES = 80

    private val filmCache = IptvVodMemoryCache<List<IptvFilm>>()
    private val seriesCache = IptvVodMemoryCache<List<IptvSeries>>()
    private val episodeCache = IptvVodMemoryCache<List<IptvEpisode>>()

    private val releaseExecutor = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "veyra-iptv-vod-cache").apply { isDaemon = true }
    }
    private val releaseLock = Any()
    private var releaseFuture: ScheduledFuture<*>? = null

    private fun scheduleMemoryRelease() {
        synchronized(releaseLock) {
            releaseFuture?.cancel(false)
            releaseFuture = releaseExecutor.schedule(
                { dropExpiredMemory() },
                MEMORY_LIFETIME_MS + 1_000L,
                TimeUnit.MILLISECONDS,
            )
        }
    }

    /** Verlopen betekent echt weg, ook als er daarna niets meer gevraagd wordt (Apple: `IPTVVODCatalogCache.dropExpired`). */
    internal fun dropExpiredMemory(now: Long = System.currentTimeMillis()) {
        val films = filmCache.dropExpired(now)
        val series = seriesCache.dropExpired(now)
        val episodes = episodeCache.dropExpired(now)
        if (films || series || episodes) scheduleMemoryRelease()
    }

    private fun filmDiskKey(providerId: String): String = "vod-films-$providerId"
    private fun seriesDiskKey(providerId: String): String = "vod-series-$providerId"

    suspend fun lookup(
        providers: List<IptvProvider>,
        query: TitleQuery,
        force: Boolean = false,
        now: Long = System.currentTimeMillis(),
    ): List<PlayableSource> {
        val xtream = providers.filter { it.enabled && it.kind == IptvSourceType.Xtream }
        if (xtream.isEmpty()) return emptyList()
        val key = TitleKey.normalized(query.title)
        if (key.isEmpty()) return emptyList()
        val lists = coroutineScope {
            xtream.map { provider ->
                async(Dispatchers.IO) {
                    try {
                        lookupProvider(provider, key, query, force, now)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }.awaitAll()
        }
        return lists.flatten().distinctBy { it.id }
    }

    private suspend fun lookupProvider(
        provider: IptvProvider,
        titleKey: String,
        query: TitleQuery,
        force: Boolean,
        now: Long,
    ): List<PlayableSource> {
        return when {
            query.isEpisode -> {
                val season = query.season ?: return emptyList()
                val number = query.episode ?: return emptyList()
                val shows = matchingShows(provider, titleKey, query, force, now)
                shows.flatMap { show ->
                    val id = show.id.substringAfter(':')
                    episodes(provider, id, force, now)
                        .filter { it.season == season && it.number == number }
                        .mapIndexed { index, episode -> episodeSource(provider, show, episode, index) }
                }
            }
            query.isSeries -> {
                val shows = matchingShows(provider, titleKey, query, force, now)
                shows.flatMap { show ->
                    val id = show.id.substringAfter(':')
                    episodes(provider, id, force, now)
                        .take(MAX_SERIES_EPISODES)
                        .mapIndexed { index, episode -> episodeSource(provider, show, episode, index) }
                }
            }
            else -> {
                val films = matchingFilms(provider, titleKey, query, force, now)
                films.mapIndexed { index, film -> filmSource(provider, film, index) }
            }
        }
    }

    private fun titleMatches(title: String, year: Int?, titleKey: String, queryYear: Int?): Boolean =
        TitleKey.normalized(title) == titleKey && yearMatches(year, queryYear)

    /**
     * Films voor een zoekvraag: een bewaarde lijst die nog geen zes uur oud is wordt gebruikt, en
     * alleen als de titel ontbreekt en de lijst twee uur of ouder is, wordt hij een keer vers
     * opgehaald (Apple: `IPTVVODSourceProvider.movieSources` + `mayLookAgain`).
     */
    private suspend fun matchingFilms(
        provider: IptvProvider,
        titleKey: String,
        query: TitleQuery,
        force: Boolean,
        now: Long,
    ): List<IptvFilm> {
        if (!force) {
            val cached = filmCatalog(provider, now)
            if (IptvVodCatalogLookAgain.fromCache(cached.first, now)) {
                val matches = cached.second.filter { titleMatches(it.title, it.year, titleKey, query.year) }.take(MAX_MATCHES)
                if (matches.isNotEmpty()) return matches
                if (!IptvVodCatalogLookAgain.mayLookAgain(cached.first, now)) return emptyList()
            }
        }
        return fetchFilms(provider, now)
            .filter { titleMatches(it.title, it.year, titleKey, query.year) }
            .take(MAX_MATCHES)
    }

    /** Series voor een zoekvraag, met dezelfde kijk-terug-regel als [matchingFilms]. */
    private suspend fun matchingShows(
        provider: IptvProvider,
        titleKey: String,
        query: TitleQuery,
        force: Boolean,
        now: Long,
    ): List<IptvSeries> {
        if (!force) {
            val cached = seriesCatalog(provider, now)
            if (IptvVodCatalogLookAgain.fromCache(cached.first, now)) {
                val matches = cached.second.filter { titleMatches(it.title, it.year, titleKey, query.year) }.take(MAX_MATCHES)
                if (matches.isNotEmpty()) return matches
                if (!IptvVodCatalogLookAgain.mayLookAgain(cached.first, now)) return emptyList()
            }
        }
        return fetchSeries(provider, now)
            .filter { titleMatches(it.title, it.year, titleKey, query.year) }
            .take(MAX_MATCHES)
    }

    /**
     * De nieuw toegevoegde films over de ingeschakelde Xtream-providers (Apple:
     * `VeyraIPTVNewSource.films`): de laatst toegevoegde eerst, zonder de verborgen categorieën,
     * elke titel één keer en hoogstens [limit]. Een kapotte provider laat de andere staan.
     */
    suspend fun recentFilms(
        providers: List<IptvProvider>,
        hiddenCategories: Set<String> = emptySet(),
        limit: Int = 20,
        now: Long = System.currentTimeMillis(),
    ): List<IptvFilm> {
        val xtream = providers.filter { it.enabled && it.kind == IptvSourceType.Xtream }
        if (xtream.isEmpty()) return emptyList()
        val lists = coroutineScope {
            xtream.map { provider ->
                async(Dispatchers.IO) {
                    try {
                        filmsList(provider, force = false, now = now).filter {
                            val category = it.categoryId
                            category.isNullOrEmpty() || "${provider.id}:$category" !in hiddenCategories
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }.awaitAll()
        }
        return lists.flatten()
            .distinctBy { it.id }
            .sortedWith(compareByDescending<IptvFilm> { it.added }.thenByDescending { it.id })
            .take(limit)
    }

    /** De nieuw toegevoegde series over de ingeschakelde Xtream-providers (Apple: `VeyraIPTVNewSource.series`). */
    suspend fun recentSeries(
        providers: List<IptvProvider>,
        hiddenCategories: Set<String> = emptySet(),
        limit: Int = 20,
        now: Long = System.currentTimeMillis(),
    ): List<IptvSeries> {
        val xtream = providers.filter { it.enabled && it.kind == IptvSourceType.Xtream }
        if (xtream.isEmpty()) return emptyList()
        val lists = coroutineScope {
            xtream.map { provider ->
                async(Dispatchers.IO) {
                    try {
                        seriesList(provider, force = false, now = now).filter {
                            val category = it.categoryId
                            category.isNullOrEmpty() || "${provider.id}:$category" !in hiddenCategories
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }.awaitAll()
        }
        return lists.flatten()
            .distinctBy { it.id }
            .sortedWith(compareByDescending<IptvSeries> { it.added }.thenByDescending { it.id })
            .take(limit)
    }

    /** Een seriecategorie van een Xtream-aanbieder, voor "Nieuw in je gekozen series" en zijn instellingen. */
    data class IptvSeriesCategoryChoice(val key: String, val providerId: String, val name: String)

    /**
     * De zichtbare seriecategorieën van de ingeschakelde Xtream-providers (Apple:
     * `VeyraNewVODSeriesStore.loadCategories`), met de aanbieder erbij als er meer dan één is.
     */
    suspend fun seriesCategoryChoices(
        providers: List<IptvProvider>,
        hiddenCategories: Set<String> = emptySet(),
    ): List<IptvSeriesCategoryChoice> {
        val xtream = providers.filter { it.enabled && it.kind == IptvSourceType.Xtream }
        if (xtream.isEmpty()) return emptyList()
        val several = xtream.size > 1
        val lists = coroutineScope {
            xtream.map { provider ->
                async(Dispatchers.IO) {
                    val found = try {
                        XtreamClient.seriesCategories(provider)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emptyList()
                    }
                    found.mapNotNull { category ->
                        val key = "${provider.id}:${category.id}"
                        if (key in hiddenCategories) null
                        else IptvSeriesCategoryChoice(
                            key = key,
                            providerId = provider.id,
                            name = if (several) "${category.name} · ${provider.displayName}" else category.name,
                        )
                    }
                }
            }.awaitAll()
        }
        return lists.flatten().distinctBy { it.key }
    }

    /**
     * De nieuw toegevoegde series uit de gekozen seriecategorieën (Apple:
     * `VeyraNewVODSeriesRule.pick`): alleen titels uit [chosenKeys], niet ouder dan twee weken,
     * de laatst toegevoegde eerst en hoogstens [limit].
     */
    suspend fun newSeriesInChosenCategories(
        providers: List<IptvProvider>,
        chosenKeys: Set<String>,
        hiddenCategories: Set<String> = emptySet(),
        limit: Int = 40,
        now: Long = System.currentTimeMillis(),
    ): List<IptvSeries> {
        if (chosenKeys.isEmpty()) return emptyList()
        val xtream = providers.filter { it.enabled && it.kind == IptvSourceType.Xtream }
        if (xtream.isEmpty()) return emptyList()
        val lists = coroutineScope {
            xtream.map { provider ->
                async(Dispatchers.IO) {
                    try {
                        seriesList(provider, force = false, now = now).filter { series ->
                            val category = series.categoryId
                            val key = category?.let { "${provider.id}:$it" }
                            key != null && key in chosenKeys && key !in hiddenCategories &&
                                series.added > 0 && now - series.added <= NEW_SERIES_LOOKBACK_MS
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }.awaitAll()
        }
        return lists.flatten()
            .distinctBy { it.id }
            .sortedWith(compareByDescending<IptvSeries> { it.added }.thenByDescending { it.id })
            .take(limit)
    }

    /** Twee weken, zoals Apple's `VeyraNewOnChannelsRule.lookback`. */
    const val NEW_SERIES_LOOKBACK_MS = 14L * 24 * 60 * 60 * 1000

    fun invalidate(providerId: String) {
        filmCache.removePrefix(providerId)
        seriesCache.removePrefix(providerId)
        episodeCache.removePrefix(providerId)
        IptvVodDiskCache.delete(filmDiskKey(providerId))
        IptvVodDiskCache.delete(seriesDiskKey(providerId))
    }

    fun clear() {
        filmCache.clear()
        seriesCache.clear()
        episodeCache.clear()
    }

    /** De bewaarde tijd en inhoud van de filmcatalogus: eerst geheugen (drie minuten), dan schijf (zes uur). */
    private suspend fun filmCatalog(provider: IptvProvider, now: Long): Pair<Long, List<IptvFilm>> {
        filmCache.get(provider.id, now)?.let { return it.at to it.value }
        val disk = IptvVodDiskCache.read<IptvFilm>(filmDiskKey(provider.id))
        if (disk != null && now - disk.savedAt < IptvVodCatalogLookAgain.CACHE_LIFETIME_MS && disk.value.isNotEmpty()) {
            filmCache.put(provider.id, disk.savedAt, disk.value)
            scheduleMemoryRelease()
            return disk.savedAt to disk.value
        }
        val value = fetchFilms(provider, now)
        return now to value
    }

    private suspend fun fetchFilms(provider: IptvProvider, now: Long): List<IptvFilm> {
        val value = XtreamClient.vodFilms(provider)
        if (value.isNotEmpty()) IptvVodDiskCache.write(filmDiskKey(provider.id), value, now)
        filmCache.put(provider.id, now, value)
        scheduleMemoryRelease()
        return value
    }

    private suspend fun filmsList(provider: IptvProvider, force: Boolean, now: Long): List<IptvFilm> =
        if (force) fetchFilms(provider, now) else filmCatalog(provider, now).second

    private suspend fun seriesCatalog(provider: IptvProvider, now: Long): Pair<Long, List<IptvSeries>> {
        seriesCache.get(provider.id, now)?.let { return it.at to it.value }
        val disk = IptvVodDiskCache.read<IptvSeries>(seriesDiskKey(provider.id))
        if (disk != null && now - disk.savedAt < IptvVodCatalogLookAgain.CACHE_LIFETIME_MS && disk.value.isNotEmpty()) {
            seriesCache.put(provider.id, disk.savedAt, disk.value)
            scheduleMemoryRelease()
            return disk.savedAt to disk.value
        }
        val value = fetchSeries(provider, now)
        return now to value
    }

    private suspend fun fetchSeries(provider: IptvProvider, now: Long): List<IptvSeries> {
        val value = XtreamClient.seriesList(provider)
        if (value.isNotEmpty()) IptvVodDiskCache.write(seriesDiskKey(provider.id), value, now)
        seriesCache.put(provider.id, now, value)
        scheduleMemoryRelease()
        return value
    }

    private suspend fun seriesList(provider: IptvProvider, force: Boolean, now: Long): List<IptvSeries> =
        if (force) fetchSeries(provider, now) else seriesCatalog(provider, now).second

    private suspend fun episodes(provider: IptvProvider, seriesId: String, force: Boolean, now: Long): List<IptvEpisode> {
        val key = "${provider.id}|$seriesId"
        val cached = episodeCache.get(key, now)
        if (!force && cached != null) return cached.value
        val value = XtreamClient.seriesEpisodes(provider, seriesId)
        episodeCache.put(key, now, value)
        scheduleMemoryRelease()
        return value
    }

    private fun filmSource(provider: IptvProvider, film: IptvFilm, index: Int): PlayableSource = PlayableSource(
        id = "iptv-film-${film.id}-$index",
        serverId = "iptv-${provider.id}",
        serverName = provider.displayName,
        name = film.title,
        description = listOfNotNull("IPTV-film", film.year?.toString(), film.rating?.let { "%.1f".format(java.util.Locale.US, it) }).joinToString(" · "),
        url = film.streamUrl,
        releaseName = film.title,
        group = "IPTV",
        filterGroup = null,
    )

    private fun episodeSource(provider: IptvProvider, show: IptvSeries, episode: IptvEpisode, index: Int): PlayableSource = PlayableSource(
        id = "iptv-episode-${show.id}-${episode.id}-$index",
        serverId = "iptv-${provider.id}",
        serverName = provider.displayName,
        name = "S%02dE%02d · %s".format(episode.season, episode.number, episode.title),
        description = listOfNotNull("IPTV-serie", show.title, show.year?.toString()).joinToString(" · "),
        url = episode.streamUrl,
        releaseName = show.title,
        group = "IPTV",
        filterGroup = null,
    )

    private fun yearMatches(candidate: Int?, query: Int?): Boolean {
        if (candidate == null || query == null) return true
        return kotlin.math.abs(candidate - query) <= 1
    }
}
