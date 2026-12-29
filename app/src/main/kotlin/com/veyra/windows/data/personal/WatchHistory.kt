package com.veyra.windows.data.personal

import com.veyra.windows.data.settings.VeyraClock
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.playback.ResumeRule
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Eén kijkbeurt in je eigen kijkgeschiedenis (Apple: `VeyraWatchEvent`, Google TV: `WatchEvent`):
 * wanneer je begon te kijken, hoe ver je kwam en of je het uitkeek. Bewaard in `history.json`, naast
 * `progress.json`; alleen de titel en de voortgang, nooit een bronadres of token.
 */
@Serializable
data class WatchEvent(
    val id: String,
    val contentId: String,
    val title: String,
    /** "movie" of "episode". */
    val kind: String,
    val seriesTitle: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val startedAt: Long = 0L,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val completed: Boolean = false,
    /** Waar deze kijkbeurt vandaan komt: "local" (op deze pc begonnen) of "trakt" (geimporteerd). */
    val source: String? = null,
    /** Of deze kijkbeurt al naar Trakt geupload is (Apple: `syncedToTrakt`). */
    val syncedToTrakt: Boolean = false,
    /** Of deze kijkbeurt al naar Kronix ging (of daar niet thuishoort); een kijkbeurt uit Kronix draagt "kronix". */
    val syncedToKronix: Boolean = false,
    /** De genreslugs van de titel, voor het dagdeel-profiel (Apple's `VeyraTasteExample.genres`). */
    val genres: List<String> = emptyList(),
    /** De beschrijving van de titel, voor de sfeerwoorden van de smaakrij (Apple: `VeyraTextMatch`). */
    val overview: String = "",
    /** TMDB's `original_language`, voor smaaktaal en herkomstregio uit de kijkgeschiedenis. */
    val originalLanguage: String? = null,
    /** Het kijkprofiel waartoe deze beurt hoort; leeg bij het standaardprofiel (Apple: `profile`). */
    val profile: String? = null,
) {
    companion object {
        const val SOURCE_LOCAL = "local"
        const val SOURCE_TRAKT = "trakt"
        const val SOURCE_KRONIX = "kronix"
    }
}

/**
 * Je eigen kijkgeschiedenis: per kijkbeurt één regel, begrensd op 1000 (Apple: `VeyraWatchHistoryEngine`).
 * De speler begint een beurt als het bestand geladen is, werkt hem tijdens het kijken bij en
 * sluit hem af als je stopt. Wist je de geschiedenis, dan is alles weg; Trakt of een mediaserver
 * blijven ongemoeid.
 */
class WatchHistoryStore(
    val file: Path,
    private val now: () -> Long = System::currentTimeMillis,
    /** Het actieve kijkprofiel; leeg of null is het standaardprofiel. */
    private val profile: () -> String? = { null },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    /** Eén regel per kijkbeurt voor het export-/importbestand (Apple: JSON Lines). */
    private val lineJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val events: MutableList<WatchEvent> = load().toMutableList()

    /**
     * Afgeleiden van de geschiedenis, tot er iets verandert. Home, de detailpagina's en de
     * zoekers vragen vaak naar dezelfde kijkstand; zonder deze stand rekende elk scherm die
     * opnieuw uit (Apple: `VeyraWatchHistoryEngine` bewaart zijn samenvatting, 26 december 2026).
     */
    private var cachedAll: List<WatchEvent>? = null
    private var cachedAllProfile: String? = null
    private var cachedWatchedKeys: Set<String>? = null
    private var cachedWatchedProfile: String? = null

    private fun activeProfile(): String = profile()?.takeIf { it.isNotBlank() } ?: ""

    /** Of een kijkbeurt bij het actieve profiel hoort (Apple: `VeyraWatchProfiles.matches`). */
    private fun matches(event: WatchEvent): Boolean =
        (event.profile.orEmpty()) == activeProfile()

    private fun load(): List<WatchEvent> = runCatching {
        if (!Files.exists(file)) return@runCatching emptyList()
        val text = Files.readString(file)
        runCatching { json.decodeFromString<List<WatchEvent>>(text) }
            .getOrElse {
                runCatching { Files.writeString(file.resolveSibling("${file.fileName}.unreadable"), text) }
                emptyList()
            }
    }.getOrDefault(emptyList()).filter { it.id.isNotBlank() && it.title.isNotBlank() && it.contentId.isNotBlank() }
        .distinctBy { it.id }
        .sortedByDescending { it.startedAt }
        .take(MAX_EVENTS)

    @Synchronized
    fun all(): List<WatchEvent> {
        val active = activeProfile()
        if (cachedAllProfile != active) {
            cachedAll = events.filter { matches(it) }
            cachedAllProfile = active
        }
        return cachedAll ?: emptyList()
    }

    /** Alle kijkbeurten van alle profielen, bijvoorbeeld voor export of opschoning. */
    @Synchronized
    fun allProfiles(): List<WatchEvent> = events.toList()

    /** Wist de kijkbeurten van één verwijderd profiel (Apple: `VeyraWatchHistoryEngine.removeEvents(profile:)`). */
    @Synchronized
    fun removeProfile(name: String) {
        val target = name.trim()
        if (target.isEmpty()) return
        if (events.removeAll { it.profile == target }) save()
    }

    @Synchronized
    fun count(): Int = all().size

    /** Begint een kijkbeurt en geeft de id terug, waarmee de speler hem bijwerkt en afsluit. */
    @Synchronized
    fun begin(request: PlaybackRequest, startedAt: Long = now()): String {
        val id = "${request.contentId}@$startedAt-${events.size}"
        events.add(
            0,
            WatchEvent(
                id = id,
                contentId = request.contentId,
                title = request.title,
                kind = if (request.isEpisode) "episode" else "movie",
                seriesTitle = request.seriesTitle ?: request.queryTitle.takeIf { request.isEpisode },
                season = request.season,
                episode = request.episode,
                startedAt = startedAt,
                genres = request.genres,
                overview = request.overview,
                originalLanguage = request.originalLanguage,
                profile = activeProfile().ifEmpty { null },
            ),
        )
        while (events.size > MAX_EVENTS) events.removeAt(events.size - 1)
        save()
        return id
    }

    @Synchronized
    fun update(id: String, positionSeconds: Double, durationSeconds: Double, completed: Boolean? = null) {
        val index = events.indexOfFirst { it.id == id }
        if (index < 0) return
        val existing = events[index]
        val position = positionSeconds.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: return
        val duration = durationSeconds.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val done = completed ?: (existing.completed || ResumeRule.isFinished(position, duration))
        if (position == existing.positionSeconds && duration == existing.durationSeconds && done == existing.completed) return
        events[index] = existing.copy(positionSeconds = position, durationSeconds = duration, completed = done)
        save()
    }

    @Synchronized
    fun finish(id: String, completed: Boolean) {
        val index = events.indexOfFirst { it.id == id }
        if (index < 0) return
        val existing = events[index]
        if (existing.completed == completed) return
        events[index] = existing.copy(completed = completed)
        save()
    }

    @Synchronized
    fun remove(id: String) {
        if (events.removeAll { it.id == id }) save()
    }

    @Synchronized
    fun clear() {
        val active = activeProfile()
        if (events.removeAll { (it.profile.orEmpty()) == active }) save()
    }

    /** Voltooide kijkbeurten die nog niet naar Trakt geupload zijn; alleen het standaardprofiel gaat de deur uit. */
    @Synchronized
    fun unsyncedCompleted(): List<WatchEvent> {
        if (activeProfile().isNotEmpty()) return emptyList()
        return events.filter { it.completed && !it.syncedToTrakt && it.profile.isNullOrBlank() }
    }

    /** Lokale kijkbeurten die nog niet naar Kronix gingen; wat uit Kronix of Trakt kwam gaat nooit terug. */
    @Synchronized
    fun unsyncedForKronix(): List<WatchEvent> {
        if (activeProfile().isNotEmpty()) return emptyList()
        return events.filter {
            !it.syncedToKronix && it.profile.isNullOrBlank() && (it.source == null || it.source == WatchEvent.SOURCE_LOCAL)
        }
    }

    /** Markeert kijkbeurten als naar Kronix geupload (of overgeslagen: geen Kronix-identiteit om te versturen). */
    @Synchronized
    fun markSyncedToKronix(ids: Set<String>) {
        if (ids.isEmpty()) return
        var changed = false
        for (index in events.indices) {
            val event = events[index]
            if (event.id in ids && !event.syncedToKronix) {
                events[index] = event.copy(syncedToKronix = true)
                changed = true
            }
        }
        if (changed) save()
    }

    /** Haalt een titel uit de geschiedenis, bijvoorbeeld omdat hij op een ander toestel als niet gezien werd gemarkeerd. */
    @Synchronized
    fun removeContent(contentId: String) {
        if (events.removeAll { it.contentId == contentId && matches(it) }) save()
    }

    /**
     * Haalt een titel en al zijn afleveringen uit de geschiedenis: `tmdb:movie:ID`, `tmdb:tv:ID` of
     * alle `tmdb:tv:ID:S:E` eronder. Voor "markeer als niet bekeken" op de titelpagina. Geeft de
     * content-id's terug die weggehaald zijn, zodat Kronix dezelfde wissingen kan krijgen.
     */
    @Synchronized
    fun removeContentAndEpisodes(contentId: String): List<String> {
        val removed = events.filter { matches(it) && (it.contentId == contentId || it.contentId.startsWith("$contentId:")) }
        if (removed.isNotEmpty() && events.removeAll { matches(it) && (it.contentId == contentId || it.contentId.startsWith("$contentId:")) }) {
            save()
        }
        return removed.map { it.contentId }.distinct()
    }

    /**
     * Haalt de kijkbeurten van één seizoen uit de geschiedenis ("Markeer seizoen als niet bekeken").
     * Geeft de weggehaalde content-id's terug voor de wissingen bij Kronix.
     */
    @Synchronized
    fun removeSeasonEpisodes(seriesContentId: String, season: Int): List<String> {
        val prefix = "$seriesContentId:$season:"
        val removed = events.filter { matches(it) && it.contentId.startsWith(prefix) }
        if (removed.isNotEmpty() && events.removeAll { matches(it) && it.contentId.startsWith(prefix) }) save()
        return removed.map { it.contentId }.distinct()
    }

    /** Haalt alle kijkbeurten die uit Kronix kwamen weg (na een wissing van de hele geschiedenis daar). */
    @Synchronized
    fun removeKronix() {
        if (events.removeAll { matches(it) && it.source == WatchEvent.SOURCE_KRONIX }) save()
    }

    /** Markeert kijkbeurten als naar Trakt geupload (of overgeslagen: geen TMDB-id om te versturen). */
    @Synchronized
    fun markSynced(ids: Set<String>) {
        if (ids.isEmpty()) return
        var changed = false
        for (index in events.indices) {
            val event = events[index]
            if (event.id in ids && !event.syncedToTrakt) {
                events[index] = event.copy(syncedToTrakt = true)
                changed = true
            }
        }
        if (changed) save()
    }

    /** Voegt kijkbeurten uit Trakt toe zonder dubbele (zelfde id of zelfde inhoud op hetzelfde moment). */
    @Synchronized
    fun merge(items: List<WatchEvent>) {
        if (items.isEmpty()) return
        val known = events.map { it.id }.toMutableSet()
        val contentAt = events.map { "${it.contentId}@${it.startedAt}" }.toMutableSet()
        val fresh = items.filter { it.id.isNotBlank() && it.contentId.isNotBlank() && known.add(it.id) && contentAt.add("${it.contentId}@${it.startedAt}") }
            .map { it.copy(profile = activeProfile().ifEmpty { null }) }
        if (fresh.isEmpty()) return
        events.addAll(fresh)
        events.sortByDescending { it.startedAt }
        while (events.size > MAX_EVENTS) events.removeAt(events.size - 1)
        save()
    }

    /** Vervangt de hele geschiedenis in een keer, bijvoorbeeld bij het herstellen van een back-up. */
    @Synchronized
    fun replaceAll(items: List<WatchEvent>) {
        val clean = items
            .filter { it.id.isNotBlank() && it.title.isNotBlank() && it.contentId.isNotBlank() }
            .distinctBy { it.id }
            .sortedByDescending { it.startedAt }
            .take(MAX_EVENTS)
        events.clear()
        events.addAll(clean)
        save()
    }

    /** De hele geschiedenis als JSON-regels, één kijkbeurt per regel (Apple: `exportJSONLines`). */
    @Synchronized
    fun exportJsonLines(): String = events.joinToString("\n") { lineJson.encodeToString(it) }

    /**
     * Leest een eerder geëxporteerd bestand met JSON-regels (Apple: `importJSONLines`). Bekende
     * kijkbeurten worden overgeslagen; wat binnenkomt telt als import en gaat nooit naar Trakt.
     * Geeft het aantal toegevoegde kijkbeurten terug.
     */
    @Synchronized
    fun importJsonLines(text: String): Int {
        if (text.isBlank()) return 0
        val knownIds = events.map { it.id }.toMutableSet()
        val contentAt = events.map { "${it.contentId}@${it.startedAt}" }.toMutableSet()
        val fresh = ArrayList<WatchEvent>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val parsed = runCatching { lineJson.decodeFromString<WatchEvent>(line) }.getOrNull() ?: continue
            if (parsed.id.isBlank() || parsed.title.isBlank() || parsed.contentId.isBlank()) continue
            if (!knownIds.add(parsed.id)) continue
            if (!contentAt.add("${parsed.contentId}@${parsed.startedAt}")) continue
            fresh.add(
                parsed.copy(
                    source = "import",
                    syncedToTrakt = true,
                    syncedToKronix = true,
                ),
            )
        }
        if (fresh.isEmpty()) return 0
        events.addAll(fresh)
        events.sortByDescending { it.startedAt }
        while (events.size > MAX_EVENTS) events.removeAt(events.size - 1)
        save()
        return fresh.size
    }

    /** Wist alleen wat uit Trakt is binnengehaald; wat op dit apparaat is gekeken blijft staan. */
    @Synchronized
    fun removeTraktImported(): Int {
        val before = events.size
        events.removeAll { it.source == WatchEvent.SOURCE_TRAKT }
        val removed = before - events.size
        if (removed > 0) save()
        return removed
    }

    /** De kijkbeurten per dag, nieuwste dag eerst (Apple: `VeyraHistoryTimeline.days`). */
    @Synchronized
    fun days(zone: ZoneId = ZoneId.systemDefault(), limit: Int = HistoryTimeline.LIMIT): List<HistoryDay> =
        HistoryTimeline.days(all(), zone, limit)

    /** De titels die je hebt uitgekeken, in content-id-vorm; een aflevering telt ook voor zijn serie. */
    @Synchronized
    fun watchedKeys(): Set<String> {
        val active = activeProfile()
        if (cachedWatchedProfile != active) {
            cachedWatchedKeys = HistoryTimeline.watchedKeys(all())
            cachedWatchedProfile = active
        }
        return cachedWatchedKeys ?: emptySet()
    }

    @Synchronized
    fun isWatched(contentId: String): Boolean = contentId in watchedKeys()

    private fun save() {
        cachedAll = null
        cachedAllProfile = null
        cachedWatchedKeys = null
        cachedWatchedProfile = null
        runCatching {
            Files.createDirectories(file.parent)
            Files.writeString(file, json.encodeToString(events.toList()))
        }
    }

    val path: Path get() = file

    companion object {
        const val MAX_EVENTS = 1_000
    }
}

/** Eén kijkbeurt zoals het geschiedenisscherm hem toont (Apple: `VeyraHistoryEntry`, Google TV: `HistoryMoment`). */
data class HistoryMoment(
    val id: String,
    val contentId: String,
    val title: String,
    val kind: String,
    /** Wanneer je begon te kijken; bepaalt ook bij welke dag de beurt hoort. */
    val at: Long,
    val percent: Double?,
    val completed: Boolean,
    val episodeCode: String?,
    val seriesTitle: String? = null,
) {
    /** Wat de regel bovenaan noemt: de serie bij een aflevering, anders de titel. */
    val heading: String get() = seriesTitle?.takeIf { it.isNotBlank() } ?: title

    fun clock(zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(at).atZone(zone).format(VeyraClock.formatter(Locale.forLanguageTag("nl-NL")))
}

/** Eén dag uit de tijdlijn (Apple: `VeyraHistoryDay`, Google TV: `HistoryDay`). */
data class HistoryDay(val date: LocalDate, val entries: List<HistoryMoment>)

/**
 * Je eigen kijkgeschiedenis als tijdlijn: per dag de kijkbeurten, de nieuwste eerst (Apple:
 * `VeyraHistoryTimeline`, Google TV: `HistoryTimeline`). Alleen de nieuwste 300 beurten worden getoond.
 */
object HistoryTimeline {
    const val LIMIT = 300

    fun days(events: List<WatchEvent>, zone: ZoneId = ZoneId.systemDefault(), limit: Int = LIMIT): List<HistoryDay> {
        val recent = events
            .filter { it.title.isNotBlank() }
            .sortedByDescending { it.startedAt }
            .take(maxOf(0, limit))
        val days = ArrayList<HistoryDay>()
        var current: LocalDate? = null
        var bucket = ArrayList<HistoryMoment>()
        for (event in recent) {
            val date = dayOf(event, zone)
            if (date != current) {
                if (current != null) days.add(HistoryDay(current, bucket))
                current = date
                bucket = ArrayList()
            }
            bucket.add(entry(event))
        }
        if (current != null) days.add(HistoryDay(current, bucket))
        return days
    }

    fun dayOf(event: WatchEvent, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(event.startedAt).atZone(zone).toLocalDate()

    fun entry(event: WatchEvent): HistoryMoment = HistoryMoment(
        id = event.id,
        contentId = event.contentId,
        title = event.title,
        kind = event.kind,
        at = event.startedAt,
        percent = percentOf(event),
        completed = event.completed,
        episodeCode = episodeCode(event),
        seriesTitle = event.seriesTitle?.takeIf { it.isNotBlank() },
    )

    /** Het percentage dat je van de titel zag (0–100), of `null` als de lengte niet bekend is. */
    fun percentOf(event: WatchEvent): Double? {
        if (event.durationSeconds <= 0) return null
        if (event.completed) return 100.0
        return (event.positionSeconds / event.durationSeconds * 100.0).coerceIn(0.0, 100.0)
    }

    /** "S02E05" bij een aflevering; `null` bij een film of een live uitzending. */
    fun episodeCode(event: WatchEvent): String? {
        val season = event.season ?: return null
        val episode = event.episode ?: return null
        if (season <= 0 || episode <= 0) return null
        return "S%02dE%02d".format(season, episode)
    }

    /**
     * Welk detailscherm bij deze beurt hoort: alleen een TMDB-titel opent. Een aflevering opent de
     * serie ("tmdb:tv:1399:2:5" → "tmdb:tv:1399"), want daar staan de seizoenen en de afleveringen.
     */
    fun openableItem(moment: HistoryMoment): CatalogItem? {
        if (moment.kind != "movie" && moment.kind != "episode" && moment.kind != "series") return null
        val parts = moment.contentId.split(':')
        if (parts.size < 3 || parts[0] != "tmdb") return null
        val kind = parts[1]
        if (kind != "movie" && kind != "tv") return null
        if (moment.kind != "movie" && kind != "tv") return null
        val id = parts[2].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val isMovie = kind == "movie"
        return CatalogItem(
            id = id,
            kind = if (isMovie) MediaKind.Movie else MediaKind.Series,
            title = if (isMovie) moment.title else (moment.seriesTitle ?: moment.title),
            overview = "",
            posterPath = null,
            backdropPath = null,
            year = null,
            rating = null,
        )
    }

    /** De titels die je hebt uitgekeken, inclusief de serie van elke uitgekeken aflevering. */
    fun watchedKeys(events: List<WatchEvent>): Set<String> {
        val keys = HashSet<String>()
        for (event in events) {
            if (!event.completed) continue
            keys.add(event.contentId)
            if (event.kind == "episode") {
                val parts = event.contentId.split(':')
                if (parts.size >= 3 && parts[0] == "tmdb" && parts[1] == "tv") {
                    keys.add("tmdb:tv:${parts[2]}")
                }
            }
        }
        return keys
    }

    /** "Vandaag", "Gisteren", of "zaterdag 25 oktober" — zoals iemand het zegt. */
    fun dayTitle(date: LocalDate, today: LocalDate = LocalDate.now(), locale: Locale = Locale("nl")): String = when (date) {
        today -> "Vandaag"
        today.minusDays(1) -> "Gisteren"
        else -> DateTimeFormatter.ofPattern("EEEE d MMMM", locale).format(date)
    }

    /** De regel onder een titel: "S02E05 · 21:47 · Uitgekeken" — alleen wat er te zeggen is. */
    fun detail(moment: HistoryMoment, zone: ZoneId = ZoneId.systemDefault()): String {
        val parts = ArrayList<String>(4)
        moment.episodeCode?.let { parts.add(it) }
        if (moment.seriesTitle != null && moment.title.isNotBlank() &&
            !moment.title.equals(moment.seriesTitle, ignoreCase = true)
        ) {
            parts.add(moment.title)
        }
        parts.add(moment.clock(zone))
        if (moment.completed) parts.add("Uitgekeken")
        else moment.percent?.takeIf { it > 0 }?.let { parts.add("${it.toInt()}%") }
        return parts.joinToString(" · ")
    }
}
