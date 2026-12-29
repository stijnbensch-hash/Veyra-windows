package com.veyra.windows.data.poster

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.PosterRatingSource
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.mdblist.MdbListClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate

/**
 * Posterverrijking, port van Apple's `PosterEnrichmentDataStore` en `VeyraDigitalReleaseMind`
 * (`Shared/Components/PosterEnrichmentDataStore.swift`, `Shared/Core/Now/VeyraDigitalReleaseMind.swift`):
 * de trendinglijst van vandaag, de bioscooplijst, of een serie "Returning Series" is en de
 * digitale releasedatum van films.
 *
 * Eén gedeelde opslag per sessie, net als Apple's singletons, zodat een posterrooster niet
 * telkens dezelfde titel bevraagt. De digitale releasedata worden bewaard in
 * `poster-enrichment.json`, zodat een film maar één keer opgevraagd hoeft te worden — ook na
 * een herstart.
 */
object PosterEnrichmentStore {
    @Serializable
    private data class StoredRecord(val date: String? = null, val checkedAt: Long = 0L)

    @Serializable
    private data class StoredFile(val digitalReleases: Map<String, StoredRecord> = emptyMap())

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var client: TmdbClient? = null
    private var region: String = "NL"
    private var dataFile: Path? = null

    private val trendingMovieOrder = mutableStateListOf<Int>()
    private val trendingTvOrder = mutableStateListOf<Int>()
    private var trendingLoadedAt by mutableStateOf(0L)
    private var trendingJob: Job? = null

    private val inCinemaIds = mutableStateMapOf<Int, Boolean>()
    private val returningById = mutableStateMapOf<Int, Boolean>()
    private val returningInFlight = mutableSetOf<Int>()

    private val digitalRecords = mutableStateMapOf<Int, PosterEnrichmentRules.DigitalRecord>()
    private val digitalInFlight = mutableSetOf<Int>()

    /** Leeftijdsclassificatie per "movie:id"/"tv:id" (Apple: `certificationCache`); null = niet geladen. */
    private val certifications = mutableStateMapOf<String, String>()
    private val certificationInFlight = mutableSetOf<String>()

    /** Beoordeling van de gekozen bron per "BRON:movie:id"/"BRON:tv:id" (Apple: `alternateRating`). */
    private val alternateRatings = mutableStateMapOf<String, Double>()
    private val alternateChecked = mutableSetOf<String>()
    private val alternateInFlight = mutableSetOf<String>()
    private var mdbList: MdbListClient? = null
    private var mdbKeyProvider: (() -> String?)? = null

    // Instellingen > Metadata > Posterverrijking (Apple: `PosterEnrichmentDefaults`): de
    // schakelaars en de bron, in snapshot-state zodat elke poster meteen bijtekent.
    var mode by mutableStateOf(com.veyra.windows.data.PosterEnrichmentMode.BetterPosters)
        private set
    var showGenre by mutableStateOf(true)
        private set
    var showRating by mutableStateOf(true)
        private set
    var showTrending by mutableStateOf(true)
        private set
    var showDigitalRelease by mutableStateOf(true)
        private set
    /** "Leeftijdsclassificatie" (Apple: `posterEnrichment.showAgeRating`, standaard uit). */
    var showAgeRating by mutableStateOf(false)
        private set
    /** "Beoordelingsbron" voor de posterbadge (Apple: `PosterRatingSource`, standaard TMDB). */
    var ratingSource by mutableStateOf(PosterRatingSource.TMDB)
        private set

    /** Hoeveel films Veyra Mind al kent voor het digitale-release-teken (Apple's `knownCount`). */
    val knownDigitalCount: Int get() = digitalRecords.size

    fun configureDisplay(
        mode: com.veyra.windows.data.PosterEnrichmentMode,
        showGenre: Boolean,
        showRating: Boolean,
        showTrending: Boolean,
        showDigitalRelease: Boolean,
        showAgeRating: Boolean = false,
        ratingSource: PosterRatingSource = PosterRatingSource.TMDB,
    ) {
        this.mode = mode
        this.showGenre = showGenre
        this.showRating = showRating
        this.showTrending = showTrending
        this.showDigitalRelease = showDigitalRelease
        this.showAgeRating = showAgeRating
        this.ratingSource = ratingSource
    }

    /** Koppelt MDBList (de sleutel van de gebruiker) voor de beoordelingsbron op de poster. */
    fun configureMdbList(keyProvider: (() -> String?)?) {
        mdbKeyProvider = keyProvider
        if (keyProvider != null && mdbList == null) mdbList = MdbListClient()
    }

    /**
     * Koppelt de opslag aan de actieve TMDB-client, de kijkregio en het bewaarbestand.
     * Een nieuwe client (andere sleutel of taal) leegt de trendinglijst zodat die opnieuw
     * opgehaald wordt; de digitale releasedata blijven staan.
     */
    fun configure(client: TmdbClient?, region: String, dataFile: Path) {
        val changed = this.client !== client
        this.client = client
        this.region = region
        if (this.dataFile != dataFile) {
            this.dataFile = dataFile
            loadDigitalRecords()
        }
        if (changed) {
            trendingMovieOrder.clear()
            trendingTvOrder.clear()
            inCinemaIds.clear()
            returningById.clear()
            returningInFlight.clear()
            certifications.clear()
            certificationInFlight.clear()
            alternateRatings.clear()
            alternateChecked.clear()
            alternateInFlight.clear()
            trendingLoadedAt = 0L
            trendingJob = null
        }
    }

    // MARK: - Lezen (in de compositie; de snapshot-state zorgt voor hertekenen)

    fun trendingRank(id: Int, isMovie: Boolean): Int? {
        if (id <= 0) return null
        val list = if (isMovie) trendingMovieOrder else trendingTvOrder
        val index = list.indexOf(id)
        return if (index >= 0) index + 1 else null
    }

    fun isInCinema(movieId: Int): Boolean = movieId > 0 && inCinemaIds[movieId] == true

    fun isReturning(tvId: Int): Boolean = tvId > 0 && returningById[tvId] == true

    fun digitalDate(movieId: Int): LocalDate? = if (movieId > 0) digitalRecords[movieId]?.date else null

    /** De leeftijdsclassificatie van een titel, of null als die nog niet geladen of onbekend is. */
    fun certification(kind: MediaKind, id: Int): String? {
        if (id <= 0) return null
        val key = if (kind == MediaKind.Movie) "movie:$id" else "tv:$id"
        return certifications[key]?.takeIf { it.isNotBlank() }
    }

    /**
     * De beoordeling van de gekozen bron (Apple: `PosterEnrichmentDataStore.alternateRating`), uit
     * MDBList. Null betekent: nog niet geladen of geen waarde; de poster valt dan terug op TMDB.
     */
    fun alternateRating(kind: MediaKind, id: Int): Double? {
        if (id <= 0 || ratingSource == PosterRatingSource.TMDB) return null
        return alternateRatings[alternateKey(ratingSource, kind, id)]
    }

    private fun alternateKey(source: PosterRatingSource, kind: MediaKind, id: Int): String =
        "${source.name}:${if (kind == MediaKind.Movie) "movie" else "tv"}:$id"

    private fun loadAlternateRatingIfNeeded(item: CatalogItem) {
        val source = ratingSource
        if (source == PosterRatingSource.TMDB || !showRating || item.id <= 0) return
        val key = alternateKey(source, item.kind, item.id)
        if (key in alternateChecked || !alternateInFlight.add(key)) return
        val apiKey = mdbKeyProvider?.invoke()?.trim()?.takeIf { it.isNotEmpty() }
        val mdb = mdbList
        if (apiKey == null || mdb == null) {
            alternateInFlight.remove(key)
            return
        }
        val isMovie = item.kind == MediaKind.Movie
        val tmdbId = item.id
        scope.launch {
            val scores = withContext(Dispatchers.IO) {
                runCatching { mdb.scores(apiKey, tmdbId.toLong(), isMovie) }.getOrNull()
            }
            alternateInFlight.remove(key)
            // Alleen een geslaagd antwoord markeren; een storing mag later opnieuw mogen.
            if (scores != null) {
                val value = when (source) {
                    PosterRatingSource.IMDb -> scores.imdb
                    PosterRatingSource.Tomatometer -> scores.tomatometer?.toDouble()
                    PosterRatingSource.Metacritic -> scores.metacritic?.toDouble()
                    PosterRatingSource.Popcornmeter -> scores.popcornmeter?.toDouble()
                    PosterRatingSource.Letterboxd -> scores.letterboxd
                    PosterRatingSource.TMDB -> null
                }
                if (value != null && value > 0) alternateRatings[key] = value
                alternateChecked.add(key)
            }
        }
    }

    /** Voor de hero: Apple haalt de leeftijdsgrens daar op los van de posterschakelaar. */
    fun loadCertification(item: CatalogItem) = loadCertificationIfNeeded(item, force = true)

    /** Een al opgehaalde kijkwijzer bewaren (voor de leeftijdscorrectie van een kinderprofiel, W1543). */
    fun rememberCertification(kind: MediaKind, id: Int, value: String) {
        if (id <= 0 || value.isBlank()) return
        val key = if (kind == MediaKind.Movie) "movie:$id" else "tv:$id"
        certifications[key] = value
    }

    private fun loadCertificationIfNeeded(item: CatalogItem, force: Boolean = false) {
        val client = client ?: return
        if (!client.hasToken || item.id <= 0 || (!force && !showAgeRating)) return
        val key = if (item.kind == MediaKind.Movie) "movie:${item.id}" else "tv:${item.id}"
        if (certifications.containsKey(key) || !certificationInFlight.add(key)) return
        scope.launch {
            val value = runCatching {
                if (item.kind == MediaKind.Movie) {
                    client.releaseDates(item.id)?.let { PosterEnrichmentRules.certification(it) }
                } else {
                    client.contentRating(item.id)
                }
            }.getOrNull()
            certificationInFlight.remove(key)
            // Alleen een geslaagd antwoord bewaren; een netwerkstoring mag geen "geen classificatie" worden.
            if (value != null) certifications[key] = value
        }
    }

    fun digitalAvailable(movieId: Int, now: Long = System.currentTimeMillis()): Boolean =
        movieId > 0 && PosterEnrichmentRules.isAvailable(digitalRecords[movieId], now)

    // MARK: - Voeden

    /** Start het ophalen dat deze titel nodig heeft; veilig om vaak aan te roepen. */
    fun loadIfNeeded(item: CatalogItem) {
        if (item.id <= 0 || client?.hasToken != true) return
        loadTrendingIfNeeded()
        when (item.kind) {
            MediaKind.Movie -> loadDigitalIfNeeded(item.id)
            MediaKind.Series -> loadReturningIfNeeded(item.id)
        }
        loadCertificationIfNeeded(item)
        loadAlternateRatingIfNeeded(item)
    }

    private fun loadTrendingIfNeeded() {
        val client = client ?: return
        if (!client.hasToken) return
        val now = System.currentTimeMillis()
        if (trendingLoadedAt > 0 && now - trendingLoadedAt < PosterEnrichmentRules.TRENDING_TTL_MS) return
        if (trendingJob?.isActive == true) return
        trendingJob = scope.launch {
            val movies = runCatching { client.trendingIds(MediaKind.Movie) }.getOrNull()
            val shows = runCatching { client.trendingIds(MediaKind.Series) }.getOrNull()
            val cinema = runCatching { client.nowPlayingMovieIds(region) }.getOrNull()
            // Beide trendinglijsten mislukt: niet een uur vastzetten, de volgende poster mag het opnieuw.
            // Een lege lijst is wel een antwoord.
            if (movies == null && shows == null) return@launch
            trendingMovieOrder.clear()
            trendingMovieOrder.addAll(movies.orEmpty())
            trendingTvOrder.clear()
            trendingTvOrder.addAll(shows.orEmpty())
            inCinemaIds.clear()
            cinema.orEmpty().forEach { inCinemaIds[it] = true }
            trendingLoadedAt = System.currentTimeMillis()
        }
    }

    private fun loadReturningIfNeeded(tvId: Int) {
        val client = client ?: return
        if (!client.hasToken || tvId <= 0) return
        if (returningById.containsKey(tvId) || !returningInFlight.add(tvId)) return
        scope.launch {
            val returning = runCatching { client.seriesIsReturning(tvId) }.getOrNull()
            returningInFlight.remove(tvId)
            // Een mislukte aanvraag niet onthouden: de volgende poster mag het opnieuw.
            if (returning != null) returningById[tvId] = returning
        }
    }

    private fun loadDigitalIfNeeded(movieId: Int) {
        val client = client ?: return
        if (!client.hasToken || movieId <= 0) return
        val now = System.currentTimeMillis()
        val existing = digitalRecords[movieId]
        if (existing != null && !PosterEnrichmentRules.shouldRecheck(existing, now)) return
        if (!digitalInFlight.add(movieId)) return
        scope.launch {
            val releases = runCatching { client.releaseDates(movieId) }.getOrNull()
            digitalInFlight.remove(movieId)
            // Alleen een geslaagd antwoord bewaren; een netwerkstoring mag geen "geen release" worden.
            if (releases != null) {
                recordDigital(movieId, PosterEnrichmentRules.digitalDate(releases), System.currentTimeMillis())
            }
        }
    }

    /** Apple's `VeyraDigitalReleaseMind.record`: `date == null` betekent gekeken, (nog) geen release. */
    private fun recordDigital(movieId: Int, date: LocalDate?, now: Long) {
        val record = PosterEnrichmentRules.DigitalRecord(date = date, checkedAt = now)
        if (digitalRecords[movieId] == record) return
        digitalRecords[movieId] = record
        val pruned = PosterEnrichmentRules.pruned(digitalRecords.toMap(), now)
        if (pruned.size != digitalRecords.size || pruned.keys != digitalRecords.keys) {
            digitalRecords.clear()
            digitalRecords.putAll(pruned)
        }
        saveDigitalRecords()
    }

    // MARK: - Opslag van digitale releasedata

    private fun loadDigitalRecords() {
        digitalRecords.clear()
        val file = dataFile ?: return
        val stored = runCatching {
            if (!Files.exists(file)) return@runCatching emptyMap<String, StoredRecord>()
            json.decodeFromString<StoredFile>(Files.readString(file)).digitalReleases
        }.getOrDefault(emptyMap())
        stored.forEach { (key, record) ->
            val id = key.toIntOrNull() ?: return@forEach
            digitalRecords[id] = PosterEnrichmentRules.DigitalRecord(
                date = PosterEnrichmentRules.parseDate(record.date),
                checkedAt = record.checkedAt,
            )
        }
    }

    private fun saveDigitalRecords() {
        val file = dataFile ?: return
        val payload = StoredFile(
            digitalReleases = digitalRecords.entries.associate { (id, record) ->
                id.toString() to StoredRecord(date = record.date?.toString(), checkedAt = record.checkedAt)
            },
        )
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(payload))
        }
    }
}
