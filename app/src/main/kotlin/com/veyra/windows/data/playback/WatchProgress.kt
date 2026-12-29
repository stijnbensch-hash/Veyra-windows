package com.veyra.windows.data.playback

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/**
 * Eén bekeken titel zoals "Verder kijken" en de afleveringsoverzicht hem nodig hebben. De titelgegevens
 * staan erbij zodat een kaart op Home ook zonder catalogus opnieuw een bronvraag kan maken
 * (Apple: `VeyraWatchHistory` + `VeyraPositionSummary`, Google TV: `WatchEvents`).
 */
@Serializable
data class WatchProgressEntry(
    val contentId: String,
    /** "movie" of "episode". */
    val kind: String = "movie",
    val title: String,
    val subtitle: String? = null,
    val seriesTitle: String? = null,
    /** Waarop de bronzoeker zoekt: de serietitel bij een aflevering, de filmtitel bij een film. */
    val queryTitle: String,
    val season: Int? = null,
    val episode: Int? = null,
    val year: Int? = null,
    val tmdbId: Long? = null,
    val imdbId: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    /** Het clearlogo dat Kronix of TMDB bij de titel gaf (Apple: `ContinueItem.logoURL`). */
    val logoUrl: String? = null,
    /** Hoeveel afleveringen er van de serie nog open staan, als de bron dat weet (Apple: `ContinueItem.episodesLeft`). */
    val episodesLeft: Int? = null,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val updatedAt: Long = 0L,
    val finished: Boolean = false,
    val finishedAt: Long? = null,
    /**
     * Voortgangspercentage (0-100) van een ander toestel via Kronix, zolang de duur hier nog niet bekend is.
     * Zodra deze pc de titel zelf afspeelt, vervalt het en telt de eigen positie en duur (Apple: `KronixProgressRow`).
     */
    val remotePercent: Double? = null,
    /**
     * Nog niet aan de volgende aflevering begonnen (Apple: `ContinueItem.isUpNext`): de kaart
     * wijst naar de volgende aflevering maar de kijkbalk telt voor dat lopende stuk 0.
     */
    val isUpNext: Boolean = false,
    /** De genreslugs van de titel, om "Verder kijken" zonder nieuwe catalogusvraag verder te spelen. */
    val genres: List<String> = emptyList(),
    /** De beschrijving van de titel, voor de sfeerwoorden in de smaakrij. */
    val overview: String = "",
    /** TMDB's `original_language`, voor smaaktaal en herkomstregio uit de kijkgeschiedenis. */
    val originalLanguage: String? = null,
    /** Het kijkprofiel waartoe deze regel hoort; leeg bij het standaardprofiel (Apple: `profile`). */
    val profile: String? = null,
) {
    val isEpisode: Boolean get() = kind == "episode" || (season != null && episode != null)

    val episodeCode: String?
        get() = if (season != null && episode != null) "S%02dE%02d".format(season, episode) else null

    val fraction: Float
        get() = when {
            durationSeconds > 0 -> (positionSeconds / durationSeconds).coerceIn(0.0, 1.0).toFloat()
            remotePercent != null -> (remotePercent / 100.0).coerceIn(0.0, 1.0).toFloat()
            else -> 0f
        }

    /** De groeperingssleutel voor "Verder kijken": één kaart per serie, met de laatst bekeken aflevering. */
    val seriesKey: String
        get() = if (isEpisode) "series:${tmdbId ?: seriesTitle ?: queryTitle}" else contentId
}

/**
 * Of deze titel eigenlijk een ruwe TMDB-sleutel is ("tmdb:tv:1399:2:5"), zoals Kronix die soms
 * meegeeft als de echte titel ontbreekt. Zo'n sleutel hoort nooit op een kaart; de titel wordt dan
 * uit TMDB bijgehaald.
 */
fun isRawContentTitle(raw: String?): Boolean =
    raw?.trim()?.startsWith("tmdb:", ignoreCase = true) == true

/** De titel zoals hij op een kaart hoort: leeg in plaats van een ruwe TMDB-sleutel. */
fun cleanEntryTitle(raw: String?): String {
    val text = raw?.trim().orEmpty()
    return if (text.isEmpty() || isRawContentTitle(text)) "" else text
}

/**
 * De drempels van hervatten, uit Apple's `VeyraResumeRewind` en `VeyraPositionSummary.resumePercent`
 * (ook in Google TV's `PlaybackStart.kt`):
 *  - onder 3% is geen hervatpunt (je begint dan toch vooraan);
 *  - vanaf 90% telt een titel als gezien en start hij niet midden in de aftiteling;
 *  - hoe langer geleden je stopte, hoe meer seconden je terugspoelt om de draad weer op te pakken.
 */
object ResumeRule {
    const val COMPLETED_RATIO = 0.9
    const val MIN_RESUME_RATIO = 0.03

    fun isFinished(positionSeconds: Double, durationSeconds: Double): Boolean =
        durationSeconds > 0 && positionSeconds / durationSeconds >= COMPLETED_RATIO

    fun rewindSeconds(elapsedSeconds: Long?): Double = when {
        elapsedSeconds == null || elapsedSeconds <= 0 -> 0.0
        elapsedSeconds < 300 -> 0.0      // net gestopt of een onderbreking
        elapsedSeconds < 3_600 -> 5.0
        elapsedSeconds < 86_400 -> 10.0  // dezelfde dag
        elapsedSeconds < 7 * 86_400 -> 15.0
        else -> 25.0                     // langer dan een week
    }

    fun startPosition(entry: WatchProgressEntry?, now: Long = System.currentTimeMillis()): Double {
        if (entry == null || entry.finished) return 0.0
        val position = entry.positionSeconds
        if (!position.isFinite() || position <= 0.0) return 0.0
        val duration = entry.durationSeconds
        if (duration > 0.0) {
            val ratio = position / duration
            if (ratio < MIN_RESUME_RATIO || ratio >= COMPLETED_RATIO) return 0.0
        }
        val elapsed = ((now - entry.updatedAt) / 1000).coerceAtLeast(0)
        val rewind = rewindSeconds(elapsed)
        if (rewind <= 0.0) return position
        // Een positie in de eerste halve minuut blijft staan: daar is terugspoelen zinloos.
        if (position <= 30.0) return position
        return (position - rewind).coerceAtLeast(0.0)
    }
}

/**
 * Bewaart de voortgang in `%APPDATA%\Veyra\progress.json` (op macOS in Application Support).
 * Eén bestand, leesbaar JSON, net als de andere opslag van de Windows-app.
 */
class WatchProgressStore(
    private val file: Path = AppPaths.dataDir().resolve("progress.json"),
    private val now: () -> Long = System::currentTimeMillis,
    /** Het actieve kijkprofiel; leeg of null is het standaardprofiel. */
    private val profile: () -> String? = { null },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val entries: MutableList<WatchProgressEntry> = load().toMutableList()
    private var cachedAll: List<WatchProgressEntry>? = null
    private var cachedAllProfile: String? = null
    private var cachedById: Map<String, WatchProgressEntry>? = null
    private var cachedByIdProfile: String? = null

    private fun activeProfile(): String = profile()?.takeIf { it.isNotBlank() } ?: ""

    private fun matches(entry: WatchProgressEntry): Boolean =
        (entry.profile.orEmpty()) == activeProfile()

    private fun load(): List<WatchProgressEntry> = runCatching {
        if (Files.exists(file)) json.decodeFromString<List<WatchProgressEntry>>(Files.readString(file)) else emptyList()
    }.getOrDefault(emptyList())

    /** Snapshot van alle regels; blijft gelijk tot er iets geschreven wordt (Apple's kijkstand-cache). */
    @Synchronized
    fun all(): List<WatchProgressEntry> {
        val active = activeProfile()
        if (cachedAllProfile != active) {
            cachedAll = entries.filter { matches(it) }
            cachedAllProfile = active
        }
        return cachedAll ?: emptyList()
    }

    /** Alle regels van alle profielen, voor opslag en synchronisatie. */
    @Synchronized
    fun allProfiles(): List<WatchProgressEntry> = entries.toList()

    /** Wist de voortgang van één verwijderd profiel, zodat die niet terugkomt bij een nieuwe naam. */
    @Synchronized
    fun removeProfile(name: String) {
        val target = name.trim()
        if (target.isEmpty()) return
        if (entries.removeAll { it.profile == target }) save()
    }

    /** Eén regel op zijn id; de opzoektabel wordt één keer gebouwd tot er iets geschreven wordt (Apple: f01f8d12). */
    @Synchronized
    fun entry(contentId: String): WatchProgressEntry? {
        val active = activeProfile()
        if (cachedByIdProfile != active) {
            cachedById = HashMap<String, WatchProgressEntry>(entries.size * 2).also { map ->
                for (item in entries) if (matches(item)) map.putIfAbsent(item.contentId, item)
            }
            cachedByIdProfile = active
        }
        return cachedById?.get(contentId)
    }

    /** Houdt de voortgang van deze weergave bij; 0 tot de clip klaar is. */
    @Synchronized
    fun record(request: PlaybackRequest, positionSeconds: Double, durationSeconds: Double) {
        if (!positionSeconds.isFinite() || !durationSeconds.isFinite()) return
        val position = positionSeconds.coerceAtLeast(0.0).coerceAtMost(if (durationSeconds > 0) durationSeconds else positionSeconds)
        if (position <= 0.0 && durationSeconds <= 0.0) return
        val stamp = now()
        val finished = ResumeRule.isFinished(position, durationSeconds) ||
            (durationSeconds > 0 && position >= durationSeconds - 1.0)
        val existing = entries.firstOrNull { it.contentId == request.contentId && matches(it) }
        val entry = WatchProgressEntry(
            contentId = request.contentId,
            kind = if (request.isEpisode) "episode" else "movie",
            title = request.title,
            subtitle = request.subtitle,
            seriesTitle = request.seriesTitle,
            queryTitle = request.queryTitle,
            season = request.season,
            episode = request.episode,
            year = request.year,
            tmdbId = request.tmdbId,
            imdbId = request.imdbId,
            posterUrl = request.posterUrl,
            backdropUrl = request.backdropUrl,
            positionSeconds = if (finished) maxOf(position, durationSeconds) else position,
            durationSeconds = durationSeconds,
            updatedAt = stamp,
            finished = finished,
            finishedAt = if (finished) existing?.finishedAt ?: stamp else null,
            genres = request.genres.ifEmpty { existing?.genres.orEmpty() },
            overview = request.overview.ifEmpty { existing?.overview.orEmpty() },
            originalLanguage = request.originalLanguage?.takeIf { it.isNotBlank() } ?: existing?.originalLanguage,
            profile = activeProfile().ifEmpty { null },
        )
        upsert(entry)
    }

    @Synchronized
    fun markFinished(request: PlaybackRequest) {
        val stamp = now()
        val existing = entry(request.contentId)
        val duration = existing?.durationSeconds ?: 0.0
        upsert(
            WatchProgressEntry(
                contentId = request.contentId,
                kind = if (request.isEpisode) "episode" else "movie",
                title = request.title,
                subtitle = request.subtitle,
                seriesTitle = request.seriesTitle,
                queryTitle = request.queryTitle,
                season = request.season,
                episode = request.episode,
                year = request.year,
                tmdbId = request.tmdbId,
                imdbId = request.imdbId,
                posterUrl = request.posterUrl,
                backdropUrl = request.backdropUrl,
                positionSeconds = duration,
                durationSeconds = duration,
                updatedAt = stamp,
                finished = true,
                finishedAt = stamp,
                genres = request.genres.ifEmpty { existing?.genres.orEmpty() },
                overview = request.overview.ifEmpty { existing?.overview.orEmpty() },
                originalLanguage = request.originalLanguage?.takeIf { it.isNotBlank() } ?: existing?.originalLanguage,
                profile = activeProfile().ifEmpty { null },
            ),
        )
    }

    /**
     * Zet een titel of aflevering handmatig op "gezien" (Apple: `WatchedToggleButton` in de eigen
     * kijkstatus). Dezelfde regel als [markFinished], maar zonder afspeelverzoek: de kijker zei het
     * zelf en er is niets afgespeeld, dus de duur blijft wat hij was (0 als de titel nooit speelde).
     * Een titel die al gezien was houdt zijn eerste `finishedAt`.
     */
    @Synchronized
    fun markWatched(
        contentId: String,
        kind: String,
        title: String,
        seriesTitle: String? = null,
        queryTitle: String = title,
        season: Int? = null,
        episode: Int? = null,
        year: Int? = null,
        tmdbId: Long? = null,
        imdbId: String? = null,
        posterUrl: String? = null,
        backdropUrl: String? = null,
    ) {
        val stamp = now()
        val existing = entries.firstOrNull { it.contentId == contentId && matches(it) }
        upsert(
            WatchProgressEntry(
                contentId = contentId,
                kind = kind,
                title = title,
                subtitle = existing?.subtitle,
                seriesTitle = seriesTitle,
                queryTitle = queryTitle,
                season = season,
                episode = episode,
                year = year,
                tmdbId = tmdbId,
                imdbId = imdbId,
                posterUrl = posterUrl,
                backdropUrl = backdropUrl,
                positionSeconds = existing?.durationSeconds ?: 0.0,
                durationSeconds = existing?.durationSeconds ?: 0.0,
                updatedAt = stamp,
                finished = true,
                finishedAt = existing?.finishedAt ?: stamp,
                profile = activeProfile().ifEmpty { null },
            ),
        )
    }

    /** Haalt alle afleveringen van een serie uit de voortgang (voor "niet bekeken" op de seriepagina). */
    @Synchronized
    fun forgetSeriesEpisodes(tmdbId: Long) {
        if (entries.removeAll { matches(it) && it.tmdbId == tmdbId && it.isEpisode }) save()
    }

    /**
     * De afleveringen van een serie die als bekeken in de voortgang staan (Apple: de bekende
     * "watched positions" die `KronixWatchWriter` bij "niet bekeken" als wissingen doorgeeft).
     * Met [season] erbij alleen dat seizoen.
     */
    @Synchronized
    fun finishedEpisodeIds(tmdbId: Long, season: Int? = null): List<String> = entries
        .filter { matches(it) && it.tmdbId == tmdbId && it.isEpisode && it.finished && (season == null || it.season == season) }
        .map { it.contentId }

    /** Haalt de afleveringen van één seizoen uit de voortgang ("Markeer seizoen als niet bekeken"). */
    @Synchronized
    fun forgetSeasonEpisodes(tmdbId: Long, season: Int) {
        if (entries.removeAll { matches(it) && it.tmdbId == tmdbId && it.isEpisode && it.season == season }) save()
    }

    @Synchronized
    fun forget(contentId: String) {
        if (entries.removeAll { matches(it) && it.contentId == contentId }) save()
    }

    @Synchronized
    fun isWatched(contentId: String): Boolean = entry(contentId)?.finished == true

    /**
     * Neemt de voortgang van een ander toestel over (Kronix, Apple: `KronixHistorySync.pullProgress`). Was hier een
     * nieuwere eigen stand, dan blijft die staan. Een afgekeken titel krijgt de vink "gezien"; een verwijderde of
     * lege voortgang haalt alleen de stand van elders weg en laat wat deze pc zelf zag ongemoeid.
     */
    @Synchronized
    fun applyRemote(
        contentId: String,
        title: String,
        percent: Double?,
        completed: Boolean,
        updatedAt: Long,
        deleted: Boolean = false,
        posterUrl: String? = null,
        backdropUrl: String? = null,
    ) {
        val index = entries.indexOfFirst { it.contentId == contentId && matches(it) }
        val existing = entries.getOrNull(index)
        if (deleted || (percent != null && percent <= 0.0)) {
            if (existing == null) return
            if (existing.remotePercent != null) {
                entries.removeAt(index)
                save()
            }
            return
        }
        if (existing != null && existing.updatedAt >= updatedAt && existing.remotePercent == null) return
        // Beeld dat Kronix nu meestuurt vult een oudere regel die nog zonder beeld stond (een titel
        // van een ander toestel). Wat deze pc al had blijft staan.
        fun withArt(entry: WatchProgressEntry): WatchProgressEntry = entry.copy(
            posterUrl = entry.posterUrl ?: posterUrl,
            backdropUrl = entry.backdropUrl ?: backdropUrl,
        )
        if (completed) {
            when {
                // Een titel die op een ander toestel werd afgekeken en hier nog niet bekend was,
                // krijgt een eigen afgekeken regel. Zonder deze stond een via Kronix bekeken film of
                // aflevering nergens als "gezien" (geen vink in de afleveringenlijst, geen seizoenstelling).
                existing == null -> {
                    val created = remoteEntry(contentId, title, updatedAt, posterUrl, backdropUrl, finished = true) ?: return
                    entries.add(created)
                    trim()
                    save()
                }
                !existing.finished -> {
                    entries[index] = withArt(existing).copy(
                        finished = true,
                        finishedAt = existing.finishedAt ?: updatedAt,
                        remotePercent = null,
                        updatedAt = maxOf(existing.updatedAt, updatedAt),
                    )
                    save()
                }
                withArt(existing) != existing -> {
                    entries[index] = withArt(existing)
                    save()
                }
            }
            return
        }
        val p = (percent ?: return).coerceIn(0.0, 100.0)
        if (existing != null) {
            if (existing.finished && existing.updatedAt >= updatedAt) return
            val base = withArt(existing)
            entries[index] = if (existing.durationSeconds > 0.0) {
                base.copy(
                    positionSeconds = existing.durationSeconds * p / 100.0,
                    finished = false,
                    finishedAt = null,
                    remotePercent = null,
                    updatedAt = updatedAt,
                )
            } else {
                base.copy(
                    finished = false,
                    finishedAt = null,
                    remotePercent = p,
                    updatedAt = updatedAt,
                )
            }
            save()
            return
        }
        val parts = contentId.split(':')
        val isMovie = parts.size >= 3 && parts[0] == "tmdb" && parts[1] == "movie"
        val isTv = parts.size >= 3 && parts[0] == "tmdb" && parts[1] == "tv"
        if (!isMovie && !isTv) return
        val tmdbId = parts[2].toLongOrNull() ?: return
        val season = if (parts.size >= 5) parts[3].toIntOrNull() else null
        val episode = if (parts.size >= 5) parts[4].toIntOrNull() else null
        // Geen ruwe TMDB-sleutel als titel: ontbreekt de titel, dan vult Home hem uit TMDB aan.
        val cleanTitle = cleanEntryTitle(title).take(300)
        entries.add(
            WatchProgressEntry(
                contentId = contentId,
                kind = if (isTv) "episode" else "movie",
                title = cleanTitle,
                seriesTitle = if (isTv) cleanTitle else null,
                queryTitle = cleanTitle,
                season = season,
                episode = episode,
                tmdbId = tmdbId,
                posterUrl = posterUrl,
                backdropUrl = backdropUrl,
                positionSeconds = 0.0,
                durationSeconds = 0.0,
                updatedAt = updatedAt,
                finished = false,
                remotePercent = p,
                profile = activeProfile().ifEmpty { null },
            ),
        )
        trim()
        save()
    }

    /**
     * Een reeks afgekeken kijkbeurten uit Kronix in één keer in de voortgang zetten (één schrijfactie
     * in plaats van per aflevering). Bestaande afgekeken regels blijven staan; een regel die hier al
     * stond en nog niet afgekeken was, krijgt de vink "gezien".
     */
    @Synchronized
    fun applyRemoteCompleted(rows: List<RemoteCompletion>) {
        if (rows.isEmpty()) return
        val byId = HashMap<String, Int>()
        entries.forEachIndexed { index, entry -> if (matches(entry)) byId[entry.contentId] = index }
        var changed = false
        for (row in rows) {
            val index = byId[row.contentId]
            if (index != null) {
                val existing = entries[index]
                if (!existing.finished) {
                    entries[index] = existing.copy(
                        finished = true,
                        finishedAt = existing.finishedAt ?: row.updatedAt,
                        remotePercent = null,
                        updatedAt = maxOf(existing.updatedAt, row.updatedAt),
                        posterUrl = existing.posterUrl ?: row.posterUrl,
                        backdropUrl = existing.backdropUrl ?: row.backdropUrl,
                    )
                    changed = true
                }
                continue
            }
            val created = remoteEntry(
                contentId = row.contentId,
                title = row.title,
                updatedAt = row.updatedAt,
                posterUrl = row.posterUrl,
                backdropUrl = row.backdropUrl,
                finished = true,
            ) ?: continue
            byId[row.contentId] = entries.size
            entries.add(created)
            changed = true
        }
        if (changed) {
            trim()
            save()
        }
    }

    /** Een regel voor een titel of aflevering die alleen via Kronix binnenkwam. `null` bij een onbekende vorm. */
    private fun remoteEntry(
        contentId: String,
        title: String,
        updatedAt: Long,
        posterUrl: String?,
        backdropUrl: String?,
        finished: Boolean,
    ): WatchProgressEntry? {
        val parts = contentId.split(':')
        if (parts.size < 3 || parts[0] != "tmdb") return null
        val tmdbId = parts[2].toLongOrNull()?.takeIf { it > 0 } ?: return null
        val isMovie = parts[1] == "movie" && parts.size == 3
        val isEpisode = parts[1] == "tv" && parts.size >= 5
        if (!isMovie && !isEpisode) return null
        val season = if (isEpisode) parts[3].toIntOrNull() else null
        val episode = if (isEpisode) parts[4].toIntOrNull() else null
        if (isEpisode && (season == null || episode == null)) return null
        // Geen ruwe TMDB-sleutel als titel: ontbreekt de titel, dan vult Home hem uit TMDB aan.
        val cleanTitle = cleanEntryTitle(title).take(300)
        return WatchProgressEntry(
            contentId = contentId,
            kind = if (isEpisode) "episode" else "movie",
            title = cleanTitle,
            seriesTitle = if (isEpisode) cleanTitle else null,
            queryTitle = cleanTitle,
            season = season,
            episode = episode,
            tmdbId = tmdbId,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            positionSeconds = 0.0,
            durationSeconds = 0.0,
            updatedAt = updatedAt,
            finished = finished,
            finishedAt = if (finished) updatedAt else null,
            // Afgekeken van elders: herkenbaar als externe regel, zodat een wissing bij Kronix haar
            // weer wegneemt en een eigen afspeelbeurt of handmatige vink haar overneemt.
            remotePercent = if (finished) 100.0 else null,
            profile = activeProfile().ifEmpty { null },
        )
    }

    private fun trim() {
        while (entries.size > MAX_ENTRIES) {
            val oldest = entries.minByOrNull { it.updatedAt } ?: break
            entries.remove(oldest)
        }
    }

    /**
     * "Verder kijken": niet afgekeken titels waar iets van is bekeken, de nieuwste bovenaan, één kaart per
     * serie (de laatst bekeken aflevering). Afgekeken titels vallen eruit, net als titels die pas net begonnen.
     */
    @Synchronized
    fun continueWatching(limit: Int = 20): List<WatchProgressEntry> {
        val eligible = entries.filter { entry ->
            if (entry.finished) return@filter false
            if (entry.durationSeconds > 0.0) {
                entry.positionSeconds > 0.0 &&
                    entry.positionSeconds / entry.durationSeconds > ResumeRule.MIN_RESUME_RATIO &&
                    entry.positionSeconds / entry.durationSeconds < ResumeRule.COMPLETED_RATIO
            } else if (entry.remotePercent != null) {
                entry.remotePercent > ResumeRule.MIN_RESUME_RATIO * 100 &&
                    entry.remotePercent < ResumeRule.COMPLETED_RATIO * 100
            } else {
                entry.positionSeconds > 30.0
            }
        }
        return eligible
            .sortedByDescending { it.updatedAt }
            .distinctBy { it.seriesKey }
            .take(limit)
    }

    /** De nieuwste aflevering van een serie die nog niet is afgekeken: de start van "Verder kijken" op een seriekaart. */
    @Synchronized
    fun latestForSeries(seriesKey: String): WatchProgressEntry? =
        entries.filter { it.seriesKey == seriesKey }.maxByOrNull { it.updatedAt }

    @Synchronized
    fun latestWatchedEpisode(seriesTmdbId: Long?): WatchProgressEntry? {
        if (seriesTmdbId == null) return null
        return entries
            .filter { it.tmdbId == seriesTmdbId && it.isEpisode }
            .maxByOrNull { it.updatedAt }
    }

    @Synchronized
    fun clear() {
        entries.clear()
        save()
    }

    private fun upsert(entry: WatchProgressEntry) {
        val index = entries.indexOfFirst { it.contentId == entry.contentId && matches(it) }
        if (index >= 0) entries[index] = entry else entries.add(entry)
        // Begrensd houden, zoals Apple's begrensde geschiedenis: de oudste regels vallen weg.
        trim()
        save()
    }

    private fun save() {
        cachedAll = null
        cachedAllProfile = null
        cachedById = null
        cachedByIdProfile = null
        runCatching {
            Files.createDirectories(file.parent)
            Files.writeString(file, json.encodeToString(entries.toList()))
        }
    }

    val path: Path get() = file

    companion object {
        // Ruim genoeg voor een hele Kronix-geschiedenis aan afgekeken afleveringen, zodat
        // seizoenstellingen en vinkjes niet wegvallen zodra je veel hebt gekeken.
        private const val MAX_ENTRIES = 2_000
        fun formatId(seriesTmdbId: Long?, season: Int?, episode: Int?): String =
            if (seriesTmdbId != null && season != null && episode != null) {
                "tmdb:tv:$seriesTmdbId:$season:$episode".lowercase(Locale.ROOT)
            } else {
                "episode:$seriesTmdbId:$season:$episode"
            }
    }
}

/** Eén afgekeken titel of aflevering van elders (Kronix-geschiedenis) om in de voortgang te zetten. */
data class RemoteCompletion(
    val contentId: String,
    val title: String,
    val updatedAt: Long,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
)
