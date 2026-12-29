package com.veyra.windows.data.search

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.ask.AskIntent
import com.veyra.windows.data.ask.AskParser
import com.veyra.windows.data.ask.AskRegions
import com.veyra.windows.data.ask.AskSentence
import com.veyra.windows.data.ask.TmdbAskCatalog
import com.veyra.windows.data.ask.filter
import com.veyra.windows.data.TmdbClient
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Zoeken met een zin, zoals Apple's `VeyraSearchService.discovery`: "zweedse misdaadserie uit de
 * jaren 90", "iets ontspannends, niet te donker" of "film met Tom Hanks" geeft geen zoekresultaten
 * op titel maar dezelfde catalogusvraag als Vraag Veyra (W1499).
 *
 * Een echte titel blijft bovenaan: "The Dark Knight" vraagt niet om iets donkers, "Family Guy" niet
 * om een familiefilm en "Civil War" niet om oorlogsfilms. De titelcontrole kijkt naar de teksttreffers
 * van TMDB; alleen als er geen stevige titel tussen zit, wordt de zin als opdracht gelezen.
 */
object SearchCommand {
    /** Woorden die de opdracht zelf vormen en geen titelwoord zijn. */
    private val commandWords = setOf(
        "film", "films", "filmpje", "filmpjes", "movie", "movies", "serie", "series", "show", "shows", "reeks", "reeksen",
        "filmreeks", "aflevering", "afleveringen", "episode", "episodes", "binge", "bingen", "iets", "wat", "graag",
        "please", "some", "something", "any", "als", "like", "zoals", "met", "with", "starring", "van", "door", "by",
        "uit", "from", "rond", "around", "over", "about", "in", "de", "het", "een", "één", "the", "a", "an", "le", "la",
        "les", "un", "une", "des", "der", "die", "das", "ein", "eine", "einen", "und", "en", "of", "or", "mais", "maar",
        "and", "et", "ou", "oder", "aber", "voor", "for", "as", "that", "which", "op", "on", "bij", "nog", "eens",
        "zonder", "geen", "niet", "no", "not", "without", "sans", "pas", "ohne", "kein", "keine", "nicht", "te", "zo",
        "al", "zin", "too", "so", "trop", "zu", "minuten", "minuut", "min", "uur", "uren", "hour", "hours", "stunde",
        "heure", "half", "halfuur", "anderhalf", "lang", "lange", "long", "kort", "korte", "short", "snelle", "snel",
        "quick", "bref", "kurz", "beste", "goede", "leuke", "nieuwe", "mooie", "titels", "dingen", "ietsje",
        "jaren", "jaar", "decennium", "decennia", "years", "year", "vijftig", "zestig", "zeventig", "tachtig",
        "negentig", "nul", "begin", "eind", "rondom",
    )

    fun intent(text: String): AskIntent = AskParser.parse(text)

    /** Vraagt deze zoektekst om een catalogusopdracht in plaats van alleen om een titel? */
    fun isCommand(text: String): Boolean = !intent(text).isEmpty

    /** Bestaat de zoektekst alleen uit opdracht- en filterwoorden ("horror", "franse films 2019")? */
    fun isPureCommand(text: String, parsed: AskIntent = intent(text)): Boolean {
        val named = buildSet {
            parsed.person?.let { addAll(AskSentence.wordsIn(it)) }
            parsed.like?.let { addAll(AskSentence.wordsIn(it)) }
        }
        val rest = AskSentence.wordsIn(text).filter { token ->
            token !in named &&
                token !in commandWords &&
                !AskParser.isFilterWord(token) &&
                !AskRegions.isRegionWord(token) &&
                !isNumberToken(token)
        }
        return rest.isEmpty()
    }

    private fun isNumberToken(token: String): Boolean =
        token.toIntOrNull() != null || (token.endsWith("s") && token.dropLast(1).toIntOrNull() != null)

    /**
     * Staat er tussen TMDB's teksttreffers een titel die je echt bedoelde? Zo ja, dan blijft het een
     * gewone titelzoekopdracht. De drempel op stemmen houdt "#Horror" of "War" uit opdrachten weg.
     */
    fun strongTitle(items: List<CatalogItem>, text: String, parsed: AskIntent = intent(text)): CatalogItem? {
        if (items.isEmpty()) return null
        val plan = SearchRanking.plan(text)
        val pure = isPureCommand(text, parsed)
        val words = SearchRanking.normalized(plan.base).split(' ').count { it.isNotEmpty() }
        return items.firstOrNull { item ->
            val tier = SearchRanking.tier(
                SearchRanking.Candidate(
                    position = 0,
                    title = item.title,
                    originalTitle = item.originalTitle,
                    year = item.year?.toIntOrNull(),
                    popularity = item.popularity,
                    voteAverage = item.rating,
                    voteCount = item.voteCount,
                ),
                plan,
            )
            val votes = item.voteCount ?: 0
            if (pure) tier == 0 && votes >= 1000
            else (tier <= 1 && votes >= 20) || (tier == 2 && words >= 2 && votes >= 200)
        }
    }

    /** De titels voor een zoekopdracht, met dezelfde catalogus als Vraag Veyra. */
    suspend fun items(client: TmdbClient, parsed: AskIntent): List<CatalogItem> {
        val catalog = TmdbAskCatalog(client)
        val ordered = parsed.like != null || parsed.person != null
        val found = coroutineScope {
            when {
                parsed.like != null -> catalog.like(parsed.like, parsed.media)
                parsed.person != null -> catalog.person(parsed.person, parsed.filter, parsed.media)
                else -> {
                    val films = async {
                        if (parsed.media == com.veyra.windows.data.ask.AskMedia.Series) emptyList()
                        else catalog.byFilter(parsed.filter, true)
                    }
                    val series = async {
                        if (parsed.media == com.veyra.windows.data.ask.AskMedia.Movie) emptyList()
                        else catalog.byFilter(parsed.filter, false)
                    }
                    TmdbAskCatalog.blended(films.await(), series.await())
                }
            }
        }
        if (ordered) return found
        return found.sortedWith(
            compareByDescending<CatalogItem> { SearchRanking.qualityScore(it.rating, it.voteCount) ?: 0.0 }
                .thenByDescending { it.popularity ?: 0.0 },
        )
    }
}
