package com.veyra.windows.data.ask

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.iptv.IptvChannel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.LocalDate

// Port van Veyra-google-tv (app/src/main/java/com/veyra/tv/ask/AskEngine.kt) van Apple's
// Shared/Bento/VeyraAsk.swift: begrijpt een zin met de eigen parser en zoekt daarbij passende titels
// (TMDB, zonder wat je al zag) en live tv, allemaal met een echte reden.

data class AskTitle(val item: CatalogItem, val reason: String)

data class AskLive(val channel: IptvChannel, val title: String, val reason: String)

data class AskResult(
    val intent: AskIntent,
    val titles: List<AskTitle> = emptyList(),
    val live: List<AskLive> = emptyList(),
) {
    val isEmpty: Boolean get() = titles.isEmpty() && live.isEmpty()
}

/** Wat "Vraag Veyra" onthoudt tijdens één gesprek: de vorige vraag en welke titels al getoond zijn. */
data class AskMemory(val intent: AskIntent? = null, val shown: Set<Int> = emptySet())

/** Een zender met wat er nu op staat. */
data class AskLiveRow(val channel: IptvChannel, val title: String, val start: Long, val end: Long)

/** De catalogusvraag achter "Vraag Veyra", zodat de motor zonder netwerk te toetsen is. */
interface AskCatalog {
    suspend fun byFilter(filter: AskFilter, isMovie: Boolean): List<CatalogItem>
    suspend fun like(name: String, media: AskMedia): List<CatalogItem>
    suspend fun person(
        name: String,
        filter: AskFilter = AskFilter(),
        media: AskMedia = AskMedia.Any,
    ): List<CatalogItem>
}

object AskEngine {
    private val sportWords = listOf("sport", "voetbal", "football", "soccer", "tennis", "formule", "f1", "wielren", "darts", "basket")

    fun isSports(row: AskLiveRow): Boolean =
        listOfNotNull(row.channel.group, row.channel.name, row.title).joinToString(" ").lowercase().let { text ->
            sportWords.any { text.contains(it) }
        }

    suspend fun answer(
        text: String,
        live: List<AskLiveRow>,
        memory: AskMemory = AskMemory(),
        catalog: AskCatalog?,
        isWatched: (CatalogItem) -> Boolean = { false },
        now: Long = System.currentTimeMillis(),
    ): AskResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return AskResult(AskIntent())
        var intent = AskParser.parse(trimmed)
        val followUp = memory.intent != null && AskIntent.isFollowUp(trimmed)
        if (followUp) intent = memory.intent!!.refined(intent, trimmed)
        val skip = if (followUp) memory.shown else emptySet()

        // Een zin zonder herkenbare vraag ("hallo") geeft gewoon een persoonlijk lijstje.
        val wantsTitles = !(intent.wantsLive && intent.genres.isEmpty() && intent.media == AskMedia.Any)
        val liveAnswer = if (intent.wantsLive || intent.isEmpty) liveSuggestions(live, intent, now) else emptyList()
        val titles = if (wantsTitles || liveAnswer.isEmpty()) {
            titleSuggestions(intent, catalog, skip, isWatched)
        } else emptyList()
        return AskResult(intent.copy(genres = intent.genres.filter { it in AskIntent.allowedGenres }), titles, liveAnswer)
    }

    private fun liveSuggestions(rows: List<AskLiveRow>, intent: AskIntent, now: Long): List<AskLive> {
        val filtered = rows.filter { !intent.wantsSport || isSports(it) }
        // Zonder Live Mind op Windows: sport eerst als er om sport gevraagd is, daarna in de volgorde van de gids.
        val ranked = filtered.sortedWith(
            compareByDescending<AskLiveRow> { if (intent.wantsSport && isSports(it)) 1 else 0 }
                .thenByDescending { it.start },
        )
        return ranked.take(5).map { row ->
            AskLive(
                channel = row.channel,
                title = row.title.ifBlank { row.channel.name },
                reason = if (isSports(row)) "Sport, nu op tv." else "Nu op tv.",
            )
        }
    }

    private fun hasPoster(item: CatalogItem): Boolean =
        !item.posterPath.isNullOrBlank() || !item.posterUrlOverride.isNullOrBlank()

    private data class Found(
        val items: List<CatalogItem>,
        val ordered: Boolean,
        val example: String?,
        val person: String?,
    )

    private suspend fun titleSuggestions(
        intent: AskIntent,
        catalog: AskCatalog?,
        skip: Set<Int>,
        isWatched: (CatalogItem) -> Boolean,
    ): List<AskTitle> {
        catalog ?: return emptyList()
        val found = runCatching {
            when {
                intent.like != null -> Found(catalog.like(intent.like, intent.media), true, intent.like, null)
                intent.person != null -> Found(
                    catalog.person(intent.person, intent.filter, intent.media),
                    true,
                    null,
                    intent.person,
                )
                else -> {
                    val filter = intent.filter
                    val (films, series) = coroutineScope {
                        val filmsTask = async { if (intent.media == AskMedia.Series) emptyList() else catalog.byFilter(filter, true) }
                        val seriesTask = async { if (intent.media == AskMedia.Movie) emptyList() else catalog.byFilter(filter, false) }
                        filmsTask.await() to seriesTask.await()
                    }
                    Found(TmdbAskCatalog.blended(films, series), false, null, null)
                }
            }
        }.getOrNull() ?: return emptyList()

        // Zonder poster of nog niet uit: niet tonen.
        val nowYear = LocalDate.now().year
        val fresh = found.items.filter { item ->
            item.id !in skip && !isWatched(item) && hasPoster(item) &&
                (item.year == null || (item.year.toIntOrNull() ?: 0) <= nowYear)
        }.distinctBy { it.id }

        // Bij een voorbeeld of een naam telt de gelijkenis eerst; anders de beste beoordeling, met TMDB's volgorde als steun.
        val ranked = if (found.ordered) {
            fresh
        } else {
            fresh.withIndex().sortedByDescending { (index, item) ->
                (item.rating ?: 6.0) / 10.0 - index * 0.01
            }.map { it.value }
        }
        return ranked.take(6).map { AskTitle(it, reason(intent, it, found.example, found.person)) }
    }

    /** Waarom deze titel: wat er in de vraag bij past, in gewoon Nederlands. "Hoog beoordeeld" alleen als het zo is. */
    fun reason(intent: AskIntent, item: CatalogItem, example: String? = null, person: String? = null): String {
        if (example != null) return "Lijkt op $example."
        if (person != null) return "Met of van $person."
        if (intent.isEmpty) return "Veyra denkt dat dit bij je past."
        val praised = if ((item.rating ?: 0.0) >= 7.5) " en is hoog beoordeeld" else ""
        val isMovie = item.kind == MediaKind.Movie
        val matched = intent.genres.filter { slug ->
            AskFilter.genreId(slug, isMovie)?.let { it in item.genreIds } == true
        }
        return if (matched.isEmpty()) {
            "Past bij wat je vroeg$praised."
        } else {
            "Past bij je vraag (${matched.joinToString(", ") { genreLabel(it) }})$praised."
        }
    }

    fun genreLabel(slug: String): String = when (slug) {
        "action" -> "actie"
        "adventure" -> "avontuur"
        "animation" -> "animatie"
        "comedy" -> "komedie"
        "crime" -> "misdaad"
        "documentary" -> "documentaire"
        "drama" -> "drama"
        "family" -> "familie"
        "fantasy" -> "fantasy"
        "history" -> "geschiedenis"
        "horror" -> "horror"
        "music" -> "muziek"
        "mystery" -> "mysterie"
        "romance" -> "romantiek"
        "science-fiction" -> "sciencefiction"
        "thriller" -> "thriller"
        "war" -> "oorlog"
        "western" -> "western"
        else -> slug
    }

    fun moodLabel(slug: String): String = when (slug) {
        "feelgood" -> "feelgood"
        "cozy" -> "ontspannend"
        "tense" -> "spannend"
        "mind-bending" -> "met een wending"
        "dark" -> "donker"
        "light" -> "luchtig"
        "sad" -> "ontroerend"
        "funny" -> "grappig"
        "epic" -> "episch"
        "romantic" -> "romantisch"
        else -> slug
    }
}

/**
 * De TMDB-kant van "Vraag Veyra": drie pagina's naast elkaar (de best beoordeelde en de best bekende),
 * alleen de best beoordeelde gaf elke keer dezelfde veertig. Geen taalfilter: een Scandinavische
 * misdaadserie hoort er gewoon in.
 */
class TmdbAskCatalog(private val client: TmdbClient) : AskCatalog {
    override suspend fun byFilter(filter: AskFilter, isMovie: Boolean): List<CatalogItem> {
        val params = filter.params(isMovie) ?: return emptyList()
        // Een land of een tijd laat minder titels over, en die hebben ook minder stemmen.
        val narrow = filter.countries.isNotEmpty() || filter.startYear != null
        val votes = when {
            narrow -> if (isMovie) 60 else 25
            isMovie -> 500
            else -> 200
        }
        val kind = if (isMovie) MediaKind.Movie else MediaKind.Series
        suspend fun ask(filters: Map<String, String>, sort: String, page: Int): List<CatalogItem> = runCatching {
            client.discover(kind, mapOf("sort_by" to sort, "vote_count.gte" to votes.toString()) + filters, page)
        }.getOrDefault(emptyList())

        val found = coroutineScope {
            listOf("vote_average.desc" to 1, "vote_average.desc" to 2, "popularity.desc" to 1).map { (sort, page) ->
                async { ask(params, sort, page) }
            }.let { tasks -> tasks.map { it.await() } }
        }.flatten().distinctBy { it.id }
        // De keywords van een stemming kunnen te smal zijn naast een land of een lengte; dan nog eens op het genre alleen.
        if (found.size >= 12 || !filter.hasMoodKeywords) return found
        val wider = filter.copy(usesMoodKeywords = false).params(isMovie) ?: return found
        return (found + ask(wider, "vote_average.desc", 1)).distinctBy { it.id }
    }

    override suspend fun like(name: String, media: AskMedia): List<CatalogItem> {
        val results = runCatching { client.search(name) }.getOrDefault(emptyList())
        if (results.isEmpty()) return emptyList()
        val folded = AskParser.fold(name)
        fun fitsMedia(item: CatalogItem) = when (media) {
            AskMedia.Any -> true
            AskMedia.Movie -> item.kind == MediaKind.Movie
            AskMedia.Series -> item.kind == MediaKind.Series
        }
        // De titel iemand noemt als voorbeeld: de beste treffer, dan het gevraagde soort, dan de best bekende.
        val best = results.filter(::fitsMedia).sortedWith(
            compareBy<CatalogItem> { if (AskParser.fold(it.title) == folded) 0 else 1 }
                .thenByDescending { it.rating ?: 0.0 },
        ).firstOrNull() ?: return emptyList()
        val recommendations = runCatching { client.recommendations(best.kind, best.id) }.getOrDefault(emptyList())
        val similar = if (recommendations.size >= 4) emptyList() else {
            runCatching { client.similar(best.kind, best.id) }.getOrDefault(emptyList())
        }
        return (recommendations + similar).filter { it.id != best.id }.distinctBy { it.id }
    }

    override suspend fun person(name: String, filter: AskFilter, media: AskMedia): List<CatalogItem> {
        val id = runCatching { client.searchPersonId(name) }.getOrNull() ?: return emptyList()
        val (films, series) = coroutineScope {
            val filmsTask = async {
                if (media == AskMedia.Series) return@async emptyList()
                val params = filter.params(true) ?: return@async emptyList()
                runCatching {
                    client.discover(
                        MediaKind.Movie,
                        params + mapOf(
                            "with_people" to id.toString(),
                            "sort_by" to "popularity.desc",
                            "vote_count.gte" to "100",
                        ),
                    )
                }.getOrDefault(emptyList())
            }
            val seriesTask = async {
                if (media == AskMedia.Movie) return@async emptyList()
                // Series uit de filmografie, niet uit `discover` met `with_people`: anders komen er
                // willekeurige praatprogramma's en realityseries mee (Apple: `PersonService.combinedCredits`,
                // commit f8213cd7). Alleen echte rollen met minstens vijftig stemmen.
                val credits = runCatching { client.personCredits(id) }.getOrDefault(emptyList())
                AskPersonCredits.seriesFromCredits(credits, filter)
            }
            filmsTask.await() to seriesTask.await()
        }
        return blended(films, series)
    }

    companion object {
        /** Films en series om de beurt, zodat een vraag zonder voorkeur beide toont. */
        fun blended(films: List<CatalogItem>, series: List<CatalogItem>): List<CatalogItem> =
            (0 until maxOf(films.size, series.size)).flatMap { listOfNotNull(films.getOrNull(it), series.getOrNull(it)) }
                .distinctBy { it.key }
    }
}
