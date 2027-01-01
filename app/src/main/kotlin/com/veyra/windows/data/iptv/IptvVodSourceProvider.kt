package com.veyra.windows.data.iptv

import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.TitleQuery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.text.Normalizer
import java.util.Locale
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
        val key = normalizedTitle(query.title)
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
                val matches = matchFilms(cached.second, titleKey, query.year)
                if (matches.isNotEmpty()) return matches
                if (!IptvVodCatalogLookAgain.mayLookAgain(cached.first, now)) return emptyList()
            }
        }
        return matchFilms(fetchFilms(provider, now), titleKey, query.year)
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
                val matches = matchSeries(cached.second, titleKey)
                if (matches.isNotEmpty()) return matches
                if (!IptvVodCatalogLookAgain.mayLookAgain(cached.first, now)) return emptyList()
            }
        }
        return matchSeries(fetchSeries(provider, now), titleKey)
    }

    /**
     * Port van Apple's `IPTVVODSourceProvider.matchingMovies` (1 januari 2027): de catalogus bevat
     * titels als "Power Book II Ghost" of "Power Book II: Ghost (2020)" naast de TMDB-titel
     * "Power Book II: Ghost". Alleen letters en cijfers tellen, kwaliteits- en taallabels en losse
     * jaartallen vallen weg, en daarna scoort een titel die de gezochte naam bevat (mits de extra
     * woorden louter labels zijn) hoog. Tot 1 januari 2027 vergeleek Windows de titels letterlijk,
     * waardoor zulke varianten geen bron gaven terwijl Apple ze wel vond.
     */
    internal fun matchFilms(catalog: List<IptvFilm>, target: String, targetYear: Int?): List<IptvFilm> {
        if (target.isEmpty()) return emptyList()
        val scored = catalog.mapNotNull { film ->
            val candidate = normalizedTitle(film.title)
            if (candidate.isEmpty()) return@mapNotNull null
            val score = matchScore(
                target = target,
                candidate = candidate,
                targetYear = targetYear,
                candidateYear = firstYear(film.title) ?: film.year,
            )
            if (score > 0) film to score else null
        }.sortedWith(compareByDescending<Pair<IptvFilm, Int>> { it.second }.thenBy { it.first.title.lowercase(Locale.ROOT) })
        val strong = scored.filter { it.second >= 600 }
        return (if (strong.isNotEmpty()) strong else scored.take(5)).map { it.first }
    }

    /** Port van Apple's `IPTVVODSourceProvider.matchingSeries`: het jaartal telt bij een serie niet mee. */
    internal fun matchSeries(catalog: List<IptvSeries>, target: String): List<IptvSeries> {
        if (target.isEmpty()) return emptyList()
        val scored = catalog.mapNotNull { series ->
            val candidate = normalizedTitle(series.title)
            if (candidate.isEmpty()) return@mapNotNull null
            val score = matchScore(
                target = target,
                candidate = candidate,
                targetYear = null,
                candidateYear = null,
            )
            if (score > 0) series to score else null
        }.sortedWith(compareByDescending<Pair<IptvSeries, Int>> { it.second }.thenBy { it.first.title.lowercase(Locale.ROOT) })
        val strong = scored.filter { it.second >= 600 }
        return (if (strong.isNotEmpty()) strong else scored.take(3)).map { it.first }
    }

    /** Woorden die een IPTV-titel mag toevoegen zonder een andere titel te worden (Apple: `noiseWords`). */
    private val noiseWords = setOf(
        "film", "movie", "hd", "sd", "hq", "vf", "vostfr", "sub", "subs", "subbed", "nl", "be", "en", "fr", "de",
        "uk", "us", "es", "it", "pt", "ar", "tr", "pl", "top", "vip", "multi", "dual", "dubbed", "ts", "cam",
        "extended", "directors", "cut", "uncut", "remastered", "edition", "imax", "3d", "vod", "new", "the",
    )

    /** Kwaliteits- en taallabels die niets over de titel zeggen (Apple: `removableWords`). */
    private val removableWords = setOf(
        "4k", "uhd", "fhd", "2160p", "2160", "1080p", "1080", "720p", "720",
        "hdr10", "hdr", "dolby", "atmos", "hevc", "x265", "x264", "h265", "h264",
        "webdl", "bluray", "remux", "nl", "be", "en", "multi", "dual", "dubbed",
    )

    private val removablePhrases = setOf("dolby vision", "web dl", "blu ray")

    /**
     * Hoe goed past een IPTV-titel bij de gezochte titel (Apple: `matchScore`)? >= 600 telt als
     * duidelijke match, daaronder is het een zwakke gok die alleen getoond wordt als er geen
     * duidelijke match is.
     */
    internal fun matchScore(target: String, candidate: String, targetYear: Int?, candidateYear: Int?): Int {
        if (target.isEmpty() || candidate.isEmpty()) return 0
        var yearBonus = 0
        if (targetYear != null && candidateYear != null) {
            if (kotlin.math.abs(candidateYear - targetYear) > 1) return 0
            yearBonus = 100
        }
        val targetWords = target.split(' ').filter { it.isNotEmpty() }
        val candidateWords = candidate.split(' ').filter { it.isNotEmpty() }
        if (targetWords.isEmpty() || candidateWords.isEmpty()) return 0
        var score = when {
            candidate == target -> 1000
            candidate.startsWith("$target ") || candidate.endsWith(" $target") || candidate.contains(" $target ") -> {
                val extras = candidateWords.filter { it !in targetWords }
                when {
                    extras.all { it in noiseWords } -> 900
                    candidate.startsWith("$target ") -> 520
                    else -> 480
                }
            }
            target.startsWith("$candidate ") && (candidate.length >= 6 || candidateWords.size >= 2) -> 450
            else -> {
                if (targetWords.size < 3 || candidateWords.size < 3) return 0
                val common = targetWords.toSet().intersect(candidateWords.toSet()).size
                val required = maxOf(2, minOf(targetWords.size, candidateWords.size) - 1)
                if (common < required) return 0
                300 + common * 20
            }
        }
        return score + yearBonus
    }

    /**
     * Normaliseert een titel voor de vergelijking (Apple: `IPTVVODSourceProvider.normalizedTitle`):
     * alleen woorden van letters en cijfers, kleine letters, zonder diakritische tekens, losse
     * jaartallen en kwaliteitslabels.
     */
    internal fun normalizedTitle(value: String): String {
        val folded = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
        val words = ArrayList<String>()
        val current = StringBuilder()
        for (char in folded) {
            if (char in 'a'..'z' || char in '0'..'9') {
                current.append(char)
            } else if (current.isNotEmpty()) {
                words += current.toString()
                current.clear()
            }
        }
        if (current.isNotEmpty()) words += current.toString()
        if (words.isEmpty()) return ""
        val kept = ArrayList<String>(words.size)
        var position = 0
        while (position < words.size) {
            val word = words[position]
            if (isYearToken(word)) {
                position += 1
                continue
            }
            if (position + 1 < words.size && "${word} ${words[position + 1]}" in removablePhrases) {
                position += 2
                continue
            }
            if (word in removableWords) {
                position += 1
                continue
            }
            kept += word
            position += 1
        }
        return kept.joinToString(" ")
    }

    private fun isYearToken(word: String): Boolean =
        word.length == 4 && word.all { it in '0'..'9' } && word.toInt() in 1900..2099

    private val yearPattern = Regex("(?<![0-9])(?:19|20)\\d{2}(?![0-9])")

    /** Het eerste losse jaartal in een titel ("Blade Runner 2049"), zoals Apple's `firstYear`. */
    private fun firstYear(value: String): Int? = yearPattern.find(value)?.value?.toIntOrNull()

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
}
