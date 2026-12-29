package com.veyra.windows.data.personal

import com.veyra.windows.data.ask.AskFilter
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.SeriesAiring
import com.veyra.windows.data.home.TasteSignals
import com.veyra.windows.data.settings.VeyraClock
import com.veyra.windows.data.trakt.TraktCalendarEntry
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
 * Eén herinnering voor Veyra Now (Apple: `VeyraNowAlerts` / `VeyraNowReminder`): de serie of film
 * waarvan je op deze dag een nieuwe aflevering of release verwacht, bewaard in `reminders.json`.
 * Alleen catalogusgegevens en de datum; nooit een bron of token.
 */
@Serializable
data class NowReminder(
    val titleKey: String,
    val title: String,
    val isMovie: Boolean,
    val tmdbId: Long? = null,
    val posterUrl: String? = null,
    /** ISO-datum ("2027-01-12"); `null` als de datum nog niet bekend is. */
    val airDate: String? = null,
    /**
     * Het exacte uitzendtijdstip in epoch-milliseconden, zoals Trakt's kalender het kent
     * (Apple: `UpcomingItem.airDate` + `isDateOnly`). `null` als alleen de dag bekend is:
     * een herinnering van Kronix, TMDB of de gebruiker zelf.
     */
    val airAt: Long? = null,
    val episodeCode: String? = null,
    val episodeName: String? = null,
    /** "premiere" of "finale" van Kronix (Apple: `UpcomingItem.seasonMark`). */
    val seasonMark: String? = null,
    val note: String? = null,
    val createdAt: Long = 0L,
) {
    val date: LocalDate? get() = NowLogic.parseDate(airDate)

    fun toCatalogItem(): CatalogItem = CatalogItem(
        id = tmdbId?.toInt() ?: 0,
        kind = if (isMovie) MediaKind.Movie else MediaKind.Series,
        title = title,
        overview = "",
        posterPath = null,
        backdropPath = null,
        year = null,
        rating = null,
        imdbId = null,
        posterUrlOverride = posterUrl,
        backdropUrlOverride = null,
    )
}

/**
 * Je herinneringen voor Veyra Now, bewaard in `reminders.json` naast de andere persoonlijke
 * bestanden. Eén herinnering per titel (de eerstvolgende aflevering), begrensd op 120.
 */
class NowRemindersStore(
    val file: Path,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val entries: MutableList<NowReminder> = load().toMutableList()

    private fun load(): List<NowReminder> = runCatching {
        if (!Files.exists(file)) return@runCatching emptyList()
        val text = Files.readString(file)
        runCatching { json.decodeFromString<List<NowReminder>>(text) }
            .getOrElse {
                runCatching { Files.writeString(file.resolveSibling("${file.fileName}.unreadable"), text) }
                emptyList()
            }
    }.getOrDefault(emptyList())
        .filter { it.titleKey.isNotBlank() && it.title.isNotBlank() }
        .distinctBy { it.titleKey }
        .take(MAX_REMINDERS)

    @Synchronized
    fun all(): List<NowReminder> = entries.sortedWith(
        compareBy<NowReminder>({ it.date == null }, { it.date ?: LocalDate.MAX }, { it.title.lowercase(Locale.ROOT) }),
    )

    @Synchronized
    fun count(): Int = entries.size

    @Synchronized
    fun find(titleKey: String): NowReminder? = entries.firstOrNull { it.titleKey == titleKey }

    private fun sanitized(reminder: NowReminder): NowReminder = reminder.copy(
        title = reminder.title.trim().take(300),
        tmdbId = reminder.tmdbId?.takeIf { it > 0 },
        posterUrl = reminder.posterUrl?.takeIf { it.startsWith("https://") },
        airDate = reminder.airDate?.trim()?.takeIf { NowLogic.parseDate(it) != null },
        episodeCode = reminder.episodeCode?.trim()?.takeIf { it.isNotEmpty() },
        episodeName = reminder.episodeName?.trim()?.takeIf { it.isNotEmpty() },
        seasonMark = reminder.seasonMark?.trim()?.takeIf { it == "premiere" || it == "finale" },
        note = reminder.note?.trim()?.takeIf { it.isNotEmpty() },
        createdAt = if (reminder.createdAt > 0) reminder.createdAt else now(),
    )

    /** Zet of vervangt de herinnering van deze titel. Geeft terug of er iets veranderde. */
    @Synchronized
    fun put(reminder: NowReminder): Boolean {
        if (reminder.titleKey.isBlank() || reminder.title.isBlank()) return false
        val clean = sanitized(reminder)
        val index = entries.indexOfFirst { it.titleKey == clean.titleKey }
        if (index >= 0) {
            if (entries[index] == clean) return false
            entries[index] = clean
        } else {
            entries.add(clean)
            while (entries.size > MAX_REMINDERS) {
                val oldest = entries.minByOrNull { it.createdAt } ?: break
                entries.remove(oldest)
            }
        }
        save()
        return true
    }

    @Synchronized
    fun remove(titleKey: String): Boolean {
        val removed = entries.removeAll { it.titleKey == titleKey }
        if (removed) save()
        return removed
    }

    @Synchronized
    fun clear() {
        if (entries.isEmpty()) return
        entries.clear()
        save()
    }

    /** Vervangt alle herinneringen in een keer, bijvoorbeeld bij het herstellen van een back-up. */
    @Synchronized
    fun replaceAll(items: List<NowReminder>) {
        val clean = items
            .filter { it.titleKey.isNotBlank() && it.title.isNotBlank() }
            .map { sanitized(it) }
            .distinctBy { it.titleKey }
            .take(MAX_REMINDERS)
        entries.clear()
        entries.addAll(clean)
        save()
    }

    private fun save() {
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(entries.toList()))
        }
    }

    companion object {
        const val MAX_REMINDERS = 120
    }
}

/** Een zaadje voor "Omdat je keek": een titel die je bekeek, bewaarde of op je kijklijst zette. */
data class NowSeed(
    val contentId: String,
    val title: String,
    val isMovie: Boolean,
    val tmdbId: Long,
    /** Hoe zwaar dit zaadje weegt in de smaakrij (Apple's `VeyraSeed.weight`); standaard 1. */
    val weight: Double = 1.0,
) {
    val kind: MediaKind get() = if (isMovie) MediaKind.Movie else MediaKind.Series
}

/** Je smaakprofiel zoals Veyra Now het toont: geteld uit je eigen lijsten, geschiedenis en cijfers. */
data class NowTaste(
    val favoriteCount: Int,
    val watchlistCount: Int,
    val ratedCount: Int,
    val averageRating: Double?,
    val lovedCount: Int,
    val watchEventCount: Int,
    val watchedMovies: Int,
    val watchedSeries: Int,
    val topSeries: List<Pair<String, Int>>,
    val topDecade: Int?,
    val summary: String,
    val isEmpty: Boolean,
    /** Zelf gekozen genres uit "Leer Veyra kennen" (Apple: `VeyraTasteChoices`), als TMDB-slugs. */
    val chosenGenres: List<String> = emptyList(),
    /** Genres die je het vaakst koos in de koude start ("welke van deze twee?"), sterkste eerst. */
    val pairwiseGenres: List<String> = emptyList(),
    /** Genres die je het vaakst kiest met hun aandeel (0..1), hoogste eerst (Apple: "Je smaak"). */
    val genreWeights: List<Pair<String, Double>> = emptyList(),
)

/** Eén regel in de tijdlijn van Veyra Now: wat eraan komt, gegroepeerd per dag. */
data class NowTimelineEntry(
    val reminder: NowReminder,
    val date: LocalDate?,
    val dateLabel: String,
    val detailLine: String,
    /** Het liggende beeld van TMDB, voor de Now-kaart; leeg als TMDB de titel niet kent. */
    val backdropUrl: String? = null,
)

data class NowTimelineDay(
    val date: LocalDate?,
    val label: String,
    val entries: List<NowTimelineEntry>,
)

/**
 * Het rekenwerk van Veyra Now zonder netwerk, zodat het te toetsen is: zaadjes kiezen uit je
 * geschiedenis en lijsten, je smaakprofiel samenvatten en herinneringen op de tijdlijn zetten.
 * De aanbevelingen zelf komen van TMDB (`recommendations`) en worden hier alleen gefilterd.
 */
object NowLogic {
    private val nl = Locale.forLanguageTag("nl-NL")
    private val dayFormat = DateTimeFormatter.ofPattern("EEEE d MMMM", nl)
    private val shortDayFormat = DateTimeFormatter.ofPattern("EEE d MMM", nl)

    fun parseDate(text: String?): LocalDate? = runCatching {
        text?.trim()?.takeIf { it.length >= 10 }?.let { LocalDate.parse(it.take(10)) }
    }.getOrNull()

    /** "Vandaag", "Morgen", of "maandag 5 januari" in het Nederlands. */
    fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Vandaag"
        today.plusDays(1) -> "Morgen"
        else -> dayFormat.format(date).replaceFirstChar { it.titlecase(nl) }
    }

    /**
     * De datumregel van een "Binnenkort"-kaart, zoals Apple's `VeyraHomeFormat.when(airDate, now,
     * dateOnly:)`: met een exacte uitzendtijd "Vandaag 20:00", "Morgen 20:00" of "vr 25 sep · 20:00";
     * zonder uur "Vandaag", "Morgen" of "vr 25 sep". Een tijdstip op middernacht telt als datum
     * zonder uur, en een onbekende datum zegt dat.
     */
    fun upcomingWhen(
        date: LocalDate?,
        airAt: Long?,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        if (date == null) return "Datum nog onbekend"
        val at = airAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
        val dateOnly = at == null || (at.hour == 0 && at.minute == 0 && at.second == 0)
        val label = when (date) {
            today -> "Vandaag"
            today.plusDays(1) -> "Morgen"
            else -> shortDayFormat.format(date)
        }
        if (dateOnly || at == null) return label
        val time = VeyraClock.formatter(nl).format(at)
        return if (date == today || date == today.plusDays(1)) "$label $time" else "$label · $time"
    }

    /**
     * De Trakt-kalender als herinneringen voor "Binnenkort" (Apple: `TraktHome.upcoming`): komende
     * afleveringen van een genummerd seizoen en films met een datum. De [NowReminder.airAt] houdt
     * het exacte uitzendtijdstip vast; een film of een datum-only aflevering houdt er geen.
     */
    fun remindersFromCalendar(
        entries: List<TraktCalendarEntry>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<NowReminder> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return entries.mapNotNull { entry ->
            if (!entry.isMovie && (entry.season == null || entry.season <= 0)) return@mapNotNull null
            val date = Instant.ofEpochMilli(entry.airAt).atZone(zone).toLocalDate()
            if (date < today) return@mapNotNull null
            val key = when {
                (entry.tmdbId ?: 0) > 0 -> "tmdb:${if (entry.isMovie) "movie" else "tv"}:${entry.tmdbId}"
                (entry.traktId ?: 0) > 0 -> "trakt:${if (entry.isMovie) "movie" else "tv"}:${entry.traktId}"
                else -> "trakt:cal:${entry.title.trim().lowercase(nl)}"
            }
            NowReminder(
                titleKey = key,
                title = entry.title,
                isMovie = entry.isMovie,
                tmdbId = entry.tmdbId,
                airDate = date.toString(),
                airAt = if (entry.isDateOnly) null else entry.airAt,
                episodeCode = entry.code,
                episodeName = entry.episodeTitle,
                createdAt = now,
            )
        }
    }

    /**
     * De titels die Veyra Now als "Omdat je keek" gebruikt: eerst wat je het laatst bekeek, dan je
     * favorieten, dan je kijklijst. Alleen titels met een TMDB-id, omdat aanbevelingen daarop steunen.
     */
    fun seeds(
        favorites: List<SavedTitle>,
        watchlist: List<SavedTitle>,
        events: List<WatchEvent>,
        limit: Int = 3,
    ): List<NowSeed> {
        val result = LinkedHashMap<String, NowSeed>()
        fun add(contentId: String?, title: String, isMovie: Boolean) {
            if (contentId == null || title.isBlank()) return
            val parts = contentId.split(':')
            if (parts.size != 3 || parts[0] != "tmdb" || (parts[1] != "movie" && parts[1] != "tv")) return
            val id = parts[2].toLongOrNull()?.takeIf { it > 0 } ?: return
            if (result.containsKey(contentId)) return
            result[contentId] = NowSeed(contentId = contentId, title = title, isMovie = parts[1] == "movie", tmdbId = id)
        }
        events.sortedByDescending { it.startedAt }.forEach { event ->
            val name = if (event.kind == "episode") event.seriesTitle?.takeIf { it.isNotBlank() } ?: event.title else event.title
            add(event.contentId, name, event.kind != "episode")
        }
        favorites.sortedByDescending { it.addedAt }.forEach { saved ->
            val id = saved.tmdbId?.takeIf { it > 0 } ?: return@forEach
            add("tmdb:${if (saved.isMovie) "movie" else "tv"}:$id", saved.title, saved.isMovie)
        }
        watchlist.sortedByDescending { it.addedAt }.forEach { saved ->
            val id = saved.tmdbId?.takeIf { it > 0 } ?: return@forEach
            add("tmdb:${if (saved.isMovie) "movie" else "tv"}:$id", saved.title, saved.isMovie)
        }
        return result.values.take(limit)
    }

    /** Alles wat je al kent (favorieten, kijklijst, geschiedenis) als titelsleutels en content-id's. */
    fun seenIds(
        favorites: List<SavedTitle>,
        watchlist: List<SavedTitle>,
        events: List<WatchEvent>,
    ): Set<String> {
        val keys = LinkedHashSet<String>()
        favorites.forEach { keys.add(it.id) }
        watchlist.forEach { keys.add(it.id) }
        events.forEach { keys.add(it.contentId) }
        return keys
    }

    fun isSeen(item: CatalogItem, seen: Set<String>): Boolean =
        TitleKey.of(item) in seen || (TitleKey.contentId(TitleKey.of(item))?.let { it in seen } == true)

    /** Houdt alleen titels over die je nog niet in een lijst of geschiedenis hebt. */
    fun filterUnseen(items: List<CatalogItem>, seen: Set<String>): List<CatalogItem> =
        items.filterNot { isSeen(it, seen) }.distinctBy { TitleKey.of(it) }

    /** De kop boven een "Omdat je keek"-rij. */
    fun becauseLabel(seedTitle: String): String = "Omdat je $seedTitle keek"

    /** De redenregel bij een titel uit je gekozen genres (Apple: "Je kijkt veel <genre>"). */
    fun tasteReason(slug: String): String = "Je kijkt veel ${TasteChoices.label(slug)}"

    /**
     * De TMDB-zoekopdracht voor "Op je smaak" uit één van je gekozen genres (Apple's smaakkeuze:
     * hoge beoordeling, genoeg stemmen, Nederlandstalige titels eruit). De films en series hebben
     * elk hun eigen genrenummers; een genre dat TMDB voor series niet kent (thriller, horror,
     * romantiek, geschiedenis, muziek) gaat via de trefwoorden van `AskLike`.
     */
    fun tasteDiscoverParams(slug: String, isMovie: Boolean): Map<String, String>? {
        val kindPhrase = if (isMovie) "movie" else "tv"
        val base = mapOf(
            "language" to "nl-NL",
            "sort_by" to "vote_average.desc",
            "vote_count.gte" to if (isMovie) "300" else "150",
            "include_adult" to "false",
        )
        AskFilter.genreId(slug, isMovie)?.let { id ->
            return base + ("with_genres" to id.toString())
        }
        if (isMovie) return null
        val keywords = AskFilter.seriesKeywords[slug]?.takeIf { it.isNotEmpty() } ?: return null
        return base + ("with_keywords" to keywords.joinToString("|"))
    }

    /**
     * Je smaakprofiel uit favorieten, kijklijst, cijfers en geschiedenis, aangevuld met je eigen
     * genrekeuze (Apple: `VeyraTasteChoices`, die zonder geschiedenis het profiel op gang trekt).
     */
    fun taste(
        favorites: List<SavedTitle>,
        watchlistCount: Int,
        ratings: Collection<TitleRating>,
        events: List<WatchEvent>,
        chosenGenres: List<String> = TasteChoices.genres,
        pairwiseWeights: Map<String, Double> = emptyMap(),
    ): NowTaste {
        val chosen = TasteChoices.normalize(chosenGenres)
        val pairwiseGenres = PairwiseTaste.preferredGenres(pairwiseWeights)
        val values = ratings.map { it.value }
        val average = values.takeIf { it.isNotEmpty() }?.average()?.let { kotlin.math.round(it * 10) / 10.0 }
        val movies = events.filter { it.kind == "movie" }.map { it.contentId }.distinct().size
        val series = events.filter { it.kind == "episode" }.map { it.contentId }.distinct().size
        val topSeries = events
            .filter { it.kind == "episode" }
            .groupBy { (it.seriesTitle?.takeIf { name -> name.isNotBlank() } ?: it.title).trim() }
            .mapValues { it.value.size }
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase(Locale.ROOT) })
            .take(3)
            .map { it.key to it.value }
        val decade = favorites.mapNotNull { it.year?.takeIf { year -> year in 1900..2100 } }
            .groupingBy { (it / 10) * 10 }
            .eachCount()
            .entries
            .maxWithOrNull(compareBy<Map.Entry<Int, Int>> { it.value }.thenByDescending { it.key })
            ?.key
        val loved = values.count { it >= 8 }
        val isEmpty = favorites.isEmpty() && watchlistCount == 0 && values.isEmpty() && events.isEmpty() &&
            chosen.isEmpty() && pairwiseGenres.isEmpty()
        val parts = ArrayList<String>()
        if (series > 0 || movies > 0) {
            parts.add(if (series > movies) "Je kijkt vooral series" else if (movies > series) "Je kijkt vooral films" else "Je kijkt films en series")
        }
        topSeries.firstOrNull()?.let { (name, count) ->
            parts.add("$name (${count}x bekeken)")
        }
        if (average != null) parts.add("gemiddeld cijfer ${formatOneDecimal(average)}")
        if (decade != null) parts.add("vaak uit de jaren ${decade % 100}")
        if (chosen.isNotEmpty()) parts.add("gekozen genres: " + chosen.joinToString(", ") { TasteChoices.label(it).lowercase(Locale.ROOT) })
        if (chosen.isEmpty() && pairwiseGenres.isNotEmpty()) {
            parts.add("beginstand uit je keuzes: " + pairwiseGenres.joinToString(", ") { TasteChoices.label(it).lowercase(Locale.ROOT) })
        }
        if (parts.isEmpty() && !isEmpty) parts.add("Veyra Now leert van je lijst en je cijfers")
        val summary = if (isEmpty) "Veyra Now leert van wat je kijkt." else parts.joinToString(" · ") + "."
        return NowTaste(
            favoriteCount = favorites.size,
            watchlistCount = watchlistCount,
            ratedCount = values.size,
            averageRating = average,
            lovedCount = loved,
            watchEventCount = events.size,
            watchedMovies = movies,
            watchedSeries = series,
            topSeries = topSeries,
            topDecade = decade,
            summary = summary,
            isEmpty = isEmpty,
            chosenGenres = chosen,
            pairwiseGenres = pairwiseGenres,
            genreWeights = genreWeights(favorites, emptyList(), emptyMap(), chosen, pairwiseWeights),
        )
    }

    /**
     * Je genres en hun aandeel (Apple: "Je smaak" in `VeyraWhatVeyraRemembersView`): favorieten
     * wegen zwaarder dan de kijklijst en je eigen keuze telt licht mee. De koude start ("welke van
     * deze twee?") telt lichter dan je eigen keuze (0,25 tegen 0,5): het is een beginstand uit zes
     * keuzes, geen bewuste lijst. Titels zonder genre-nummers tellen niet. De aandelen zijn het
     * gewicht gedeeld door het totaal en tellen op tot 1.
     */
    fun genreWeights(
        favorites: List<SavedTitle>,
        watchlist: List<SavedTitle>,
        ratings: Map<String, TitleRating> = emptyMap(),
        chosen: List<String> = emptyList(),
        pairwiseWeights: Map<String, Double> = emptyMap(),
    ): List<Pair<String, Double>> {
        val weights = LinkedHashMap<String, Double>()
        fun add(title: SavedTitle, weight: Double) {
            val kind = if (title.isMovie) MediaKind.Movie else MediaKind.Series
            for (genreId in title.genreIds) {
                val slug = slugFor(kind, genreId) ?: continue
                weights[slug] = (weights[slug] ?: 0.0) + weight
            }
        }
        favorites.forEach { add(it, 1.5) }
        watchlist.forEach { add(it, 0.75) }
        // Een hoog cijfer is een sterker signaal dan een bewaarde titel; het cijfer zelf kent geen
        // genres, dus een beoordeelde titel uit favorieten of kijklijst weegt extra.
        for ((id, rating) in ratings) {
            if (rating.value < 8) continue
            val title = favorites.firstOrNull { it.id == id || TitleKey.contentId(it.id) == id }
                ?: watchlist.firstOrNull { it.id == id || TitleKey.contentId(it.id) == id }
                ?: continue
            add(title, 1.0)
        }
        for (slug in TasteChoices.normalize(chosen)) {
            weights[slug] = (weights[slug] ?: 0.0) + 0.5
        }
        for ((slug, bonus) in PairwiseTaste.genreBonus(pairwiseWeights, 0.25)) {
            if (slug in TasteChoices.availableSlugs) weights[slug] = (weights[slug] ?: 0.0) + bonus
        }
        val total = weights.values.sum()
        if (total <= 0.0) return emptyList()
        return weights.entries
            .sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { TasteChoices.label(it.key) })
            .map { it.key to (it.value / total) }
    }

    /**
     * De taalverdeling per genre uit je eigen titels (Apple: `VeyraTasteRegions.languageWeights` +
     * `VeyraTasteProfile.genreLanguages`): alleen titels met een genre en een oorspronkelijke taal
     * tellen mee, met dezelfde gewichten als [genreWeights] (favorieten 1,5, kijklijst 0,75, een
     * hoog cijfer 1,0). Keuzes zonder titel dragen geen taal en tellen hier dus niet.
     */
    fun genreLanguageWeights(
        favorites: List<SavedTitle>,
        watchlist: List<SavedTitle>,
        ratings: Map<String, TitleRating> = emptyMap(),
        events: List<WatchEvent> = emptyList(),
        now: Long = System.currentTimeMillis(),
    ): Map<String, Map<String, Double>> {
        val result = LinkedHashMap<String, MutableMap<String, Double>>()
        fun addWeight(slug: String, code: String, weight: Double) {
            val byLanguage = result.getOrPut(slug) { LinkedHashMap() }
            byLanguage[code] = (byLanguage[code] ?: 0.0) + weight
        }
        fun add(title: SavedTitle, weight: Double) {
            val code = TasteRegions.normalizedLanguage(title.originalLanguage) ?: return
            val kind = if (title.isMovie) MediaKind.Movie else MediaKind.Series
            for (genreId in title.genreIds) {
                val slug = slugFor(kind, genreId) ?: continue
                addWeight(slug, code, weight)
            }
        }
        favorites.forEach { add(it, 1.5) }
        watchlist.forEach { add(it, 0.75) }
        for ((id, rating) in ratings) {
            if (rating.value < 8) continue
            val title = favorites.firstOrNull { it.id == id || TitleKey.contentId(it.id) == id }
                ?: watchlist.firstOrNull { it.id == id || TitleKey.contentId(it.id) == id }
                ?: continue
            add(title, 1.0)
        }
        // Wat je echt keek telt mee met het gewicht van het kijksignaal (herhaling en recentheid
        // zitten daarin); een titel die je nooit echt aanzette seedt geen taal en geen regio.
        for (signal in TasteSignals.build(events, now = now)) {
            if (signal.abandoned) continue
            val code = TasteRegions.normalizedLanguage(signal.language) ?: continue
            for (slug in signal.genres.distinct()) addWeight(slug, code, signal.weight)
        }
        return result.mapValues { (_, byLanguage) -> byLanguage.toMap() }
    }

    /**
     * Je overheersende oorspronkelijke taal (Apple's `VeyraLanguagePreference.dominant`): minstens
     * zes titels met een taal en één taal die de helft van het gewicht haalt. Favorieten wegen
     * 1,5, de kijklijst 0,75 en een hoog cijfer (8 of meer) 1,0; een titel telt één keer. Zonder
     * duidelijke taal `null`, dan stuurt de voorkeur niets bij.
     */
    fun preferredLanguage(
        favorites: List<SavedTitle>,
        watchlist: List<SavedTitle>,
        ratings: Map<String, TitleRating> = emptyMap(),
        events: List<WatchEvent> = emptyList(),
        now: Long = System.currentTimeMillis(),
    ): String? {
        val samples = LinkedHashMap<String, Pair<String, Double>>()
        fun add(title: SavedTitle, weight: Double) {
            val code = TasteRegions.normalizedLanguage(title.originalLanguage) ?: return
            val previous = samples[title.id]
            samples[title.id] = code to ((previous?.second ?: 0.0) + weight)
        }
        favorites.forEach { add(it, 1.5) }
        watchlist.forEach { add(it, 0.75) }
        for ((id, rating) in ratings) {
            if (rating.value < 8) continue
            val title = favorites.firstOrNull { it.id == id || TitleKey.contentId(it.id) == id }
                ?: watchlist.firstOrNull { it.id == id || TitleKey.contentId(it.id) == id }
                ?: continue
            add(title, 1.0)
        }
        // De kijkgeschiedenis telt mee met zijn eigen gewicht; zo telt ook een titel mee die nooit
        // in favorieten of de kijklijst stond.
        for (signal in TasteSignals.build(events, now = now)) {
            if (signal.abandoned) continue
            val code = TasteRegions.normalizedLanguage(signal.language) ?: continue
            val previous = samples[signal.key]
            samples[signal.key] = code to ((previous?.second ?: 0.0) + signal.weight)
        }
        if (samples.size < 6) return null
        val totals = LinkedHashMap<String, Double>()
        for ((_, sample) in samples) {
            val (code, weight) = sample
            totals[code] = (totals[code] ?: 0.0) + weight
        }
        val sum = totals.values.sum()
        if (sum <= 0.0) return null
        val top = totals.maxByOrNull { it.value } ?: return null
        return top.key.takeIf { top.value / sum >= 0.5 }
    }

    /** De herkomstlanden van één genre uit je taalverdeling (Apple: `originCountries(forGenre:)`). */
    fun tasteRegionCountries(
        favorites: List<SavedTitle>,
        watchlist: List<SavedTitle>,
        ratings: Map<String, TitleRating>,
        genre: String,
        events: List<WatchEvent> = emptyList(),
        now: Long = System.currentTimeMillis(),
    ): List<String> {
        val weights = genreLanguageWeights(favorites, watchlist, ratings, events, now)[genre].orEmpty()
        return TasteRegions.originCountries(weights)
    }

    /** TMDB-genre-nummer naar de gedeelde slug uit [TasteChoices], voor films en series. */
    fun slugFor(kind: MediaKind, genreId: Int): String? = if (kind == MediaKind.Movie) {
        when (genreId) {
            28 -> "action"
            12 -> "adventure"
            16 -> "animation"
            35 -> "comedy"
            80 -> "crime"
            99 -> "documentary"
            18 -> "drama"
            10751 -> "family"
            14 -> "fantasy"
            36 -> "history"
            27 -> "horror"
            9648 -> "mystery"
            10749 -> "romance"
            878 -> "science-fiction"
            53 -> "thriller"
            10752 -> "war"
            37 -> "western"
            else -> null
        }
    } else {
        when (genreId) {
            10759 -> "action"
            16 -> "animation"
            35 -> "comedy"
            80 -> "crime"
            99 -> "documentary"
            18 -> "drama"
            10751 -> "family"
            9648 -> "mystery"
            10765 -> "science-fiction"
            10768 -> "war"
            37 -> "western"
            else -> null
        }
    }

    private fun formatOneDecimal(value: Double): String {
        val rounded = kotlin.math.round(value * 10) / 10
        return if (rounded % 1.0 == 0.0) "$rounded".removeSuffix(".0") else "$rounded".replace('.', ',')
    }

    /**
     * De tijdlijn van wat eraan komt: alleen herinneringen vanaf vandaag, gegroepeerd per dag.
     * Herinneringen zonder datum staan onderaan onder "Datum nog onbekend".
     */
    fun timeline(reminders: List<NowReminder>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<NowTimelineDay> {
        val upcoming = reminders.mapNotNull { reminder ->
            val date = reminder.date
            if (date != null && date < today) return@mapNotNull null
            val detail = listOfNotNull(
                reminder.episodeCode,
                reminder.episodeName?.takeIf { it.isNotBlank() },
                reminder.note?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            NowTimelineEntry(
                reminder = reminder,
                date = date,
                dateLabel = upcomingWhen(date, reminder.airAt, today, zone),
                detailLine = detail.ifBlank { if (reminder.isMovie) "Film" else "Nieuwe aflevering" },
            )
        }
        val dated = upcoming.filter { it.date != null }.groupBy { it.date!! }.toSortedMap()
            .map { (date, entries) -> NowTimelineDay(date = date, label = dayLabel(date, today), entries = entries) }
        val undated = upcoming.filter { it.date == null }
        return if (undated.isEmpty()) dated else dated + NowTimelineDay(date = null, label = "Datum nog onbekend", entries = undated)
    }

    /** Maakt een herinnering van de eerstvolgende aflevering van een serie op je kijklijst. */
    fun reminderFromAiring(saved: SavedTitle, airing: SeriesAiring?, now: Long): NowReminder? {
        val next = airing?.nextEpisode ?: return null
        return NowReminder(
            titleKey = saved.id,
            title = saved.title,
            isMovie = false,
            tmdbId = saved.tmdbId,
            posterUrl = saved.posterUrl,
            airDate = next.airDate,
            episodeCode = next.code,
            episodeName = next.name.takeIf { it.isNotBlank() },
            createdAt = now,
        )
    }
}
