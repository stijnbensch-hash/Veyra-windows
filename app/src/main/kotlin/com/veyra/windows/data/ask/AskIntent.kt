package com.veyra.windows.data.ask

import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale

// Port van Veyra's Android-TV-vertaling (Veyra-google-tv, app/src/main/java/com/veyra/tv/ask/AskIntent.kt)
// van Apple's Shared/Core/Now/VeyraAskIntent.swift en VeyraAskMood.swift: de gestructureerde vraag achter
// een zin als "iets korts en spannends zonder horror", lokaal uit de tekst gelezen (nl/en/fr/de).
// Geen netwerk.

enum class AskMedia { Any, Movie, Series }

data class AskIntent(
    val media: AskMedia = AskMedia.Any,
    /** Genres zoals in het smaakprofiel ("thriller", "comedy", …). */
    val genres: List<String> = emptyList(),
    val excludedGenres: List<String> = emptyList(),
    val maxMinutes: Int? = null,
    val wantsLive: Boolean = false,
    val wantsSport: Boolean = false,
    val moods: List<String> = emptyList(),
    val person: String? = null,
    /** De titel waar het op moet lijken ("iets zoals Dark"). */
    val like: String? = null,
    /** Landcodes voor "Zweeds" of "Koreaans", en het eerste en laatste jaar voor "jaren 90". */
    val countries: List<String> = emptyList(),
    val startYear: Int? = null,
    val endYear: Int? = null,
) {
    val isEmpty: Boolean
        get() = media == AskMedia.Any && excludedGenres.isEmpty() && !wantsLive && !wantsSport && !asksForTitles

    /** Vraagt de zin om een bepaald soort titels, los van film of serie? */
    val asksForTitles: Boolean
        get() = genres.isNotEmpty() || maxMinutes != null || moods.isNotEmpty() || person != null || like != null ||
            countries.isNotEmpty() || startYear != null

    /** De vorige vraag, aangepast met wat de nieuwe zin toevoegt (`new` is de lezing van die zin). */
    fun refined(new: AskIntent, text: String): AskIntent {
        val lower = AskParser.fold(text)
        var result = this
        if (new.media != AskMedia.Any) result = result.copy(media = new.media)
        result = result.copy(
            genres = result.genres + new.genres.filter { it !in result.genres },
            excludedGenres = result.excludedGenres + new.excludedGenres.filter { it !in result.excludedGenres },
        )
        // Wat je nu vraagt is niet langer uitgesloten; wat je nu uitsluit vraag je niet meer.
        result = result.copy(
            excludedGenres = result.excludedGenres.filter { it !in new.genres },
            genres = result.genres.filter { it !in new.excludedGenres },
        )
        if (listOf("korter", "shorter", "plus court", "kurzer").any { lower.contains(it) }) {
            result = result.copy(maxMinutes = minOf(result.maxMinutes ?: 90, 60))
        }
        if (listOf("langer", "longer", "plus long").any { lower.contains(it) }) {
            result = result.copy(maxMinutes = null)
        }
        new.maxMinutes?.let { result = result.copy(maxMinutes = it) }
        if (new.wantsLive) result = result.copy(wantsLive = true)
        if (new.wantsSport) result = result.copy(wantsSport = true)
        result = result.copy(moods = result.moods + new.moods.filter { it !in result.moods })
        new.person?.let { result = result.copy(person = it) }
        new.like?.let { result = result.copy(like = it) }
        if (new.countries.isNotEmpty()) result = result.copy(countries = new.countries)
        if (new.startYear != null) result = result.copy(startYear = new.startYear, endYear = new.endYear)
        if (listOf("niet te donker", "minder donker", "not too dark", "less dark").any { lower.contains(it) }) {
            result = result.copy(moods = result.moods.filter { it != "dark" })
        }
        return result
    }

    companion object {
        val allowedGenres = listOf(
            "action", "adventure", "animation", "comedy", "crime", "documentary", "drama", "family", "fantasy",
            "history", "horror", "music", "mystery", "romance", "science-fiction", "thriller", "war", "western",
        )

        private val followUpMarkers = listOf(
            "iets anders", "andere", "nog een", "nog wat", "korter", "langer", "ook ", "liever", "zonder ", "geen ",
            "maar ", "en dan", "meer ", "minder ", "something else", "another", "shorter", "longer", "also", "rather",
            "without", "but ", "more ", "less ", "autre chose", "plus court", "plus long", "etwas anderes", "kurzer",
            "langer ",
        )

        /**
         * Klinkt de zin als een aanpassing van de vorige vraag? Hij begint zo ("zonder horror", "liever een film"),
         * of het is een korte zin zonder eigen onderwerp ("iets korter graag"). "Een komedie zonder horror" is een
         * nieuwe vraag: die nam vroeger de sport of de acteur van de vorige mee.
         */
        fun isFollowUp(text: String): Boolean {
            val words = AskSentence.wordsIn(text)
            val lower = words.joinToString(" ", prefix = " ", postfix = " ")
            val intent = AskParser.parse(text)
            if (intent.like != null || intent.person != null) return false
            if (followUpMarkers.any { lower.startsWith(" " + it.trim()) }) return true
            return words.size <= 4 && intent.genres.isEmpty() && followUpMarkers.any { lower.contains(it) }
        }
    }
}

object AskParser {
    /** Kleine letters, zonder accenten. */
    fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)

    private val genreWords = listOf(
        "spannend" to "thriller", "thriller" to "thriller", "suspense" to "thriller", "spannung" to "thriller",
        "griezel" to "horror", "horror" to "horror", "eng " to "horror", "scary" to "horror", "gruselig" to "horror",
        "komedie" to "comedy", "comedy" to "comedy", "grappig" to "comedy", "lachen" to "comedy", "funny" to "comedy",
        "drole" to "comedy", "lustig" to "comedy",
        "romantisch" to "romance", "romantiek" to "romance", "romance" to "romance", "romcom" to "romance",
        "actie" to "action", "action" to "action",
        "avontuur" to "adventure", "adventure" to "adventure", "abenteuer" to "adventure", "aventure" to "adventure",
        "misdaad" to "crime", "crime" to "crime", "detective" to "crime", "krimi" to "crime",
        "drama" to "drama",
        "documentaire" to "documentary", "docu" to "documentary", "documentary" to "documentary",
        "familie" to "family", "family" to "family", "kinder" to "family", "famille" to "family",
        "sciencefiction" to "science-fiction", "science-fiction" to "science-fiction",
        "science fiction" to "science-fiction", "scifi" to "science-fiction", "sci-fi" to "science-fiction",
        "fantasy" to "fantasy", "fantastique" to "fantasy",
        "oorlog" to "war", "war " to "war", "krieg" to "war", "guerre" to "war",
        "western" to "western",
        "animatie" to "animation", "tekenfilm" to "animation", "animation" to "animation", "cartoon" to "animation",
        "mysterie" to "mystery", "mystery" to "mystery", "raadsel" to "mystery",
        "muziek" to "music", "music" to "music", "musical" to "music",
        "geschiedenis" to "history", "history" to "history", "historisch" to "history", "histoire" to "history",
    )
    private val negations = setOf("zonder", "geen", "niet", "no", "not", "without", "sans", "pas", "ohne", "kein", "keine", "nicht")
    /** Woorden die tussen de ontkenning en het genre mogen staan: "niet te donker", "geen zin in horror", "zonder horror of thriller". */
    private val fillers = setOf("te", "zo", "al", "zin", "in", "too", "so", "trop", "zu", "of", "en", "or", "and", "ou", "et", "oder", "und")
    private val shortWords = listOf("kort", "snel", "short", "quick", "bref", "kurz")
    private val liveWords = listOf("live ", "nu op tv", "op tv", "right now", "en direct", "gerade im tv", "zapp")
    private val sportWords = listOf("sport", "voetbal", "wedstrijd", "match", "football", "soccer", "fussball", "tennis", "f1", "formule")

    private fun matches(token: String, keyword: String) = AskSentence.matches(token, keyword.trim(), keyword.endsWith(' '))

    fun parse(text: String, nowYear: Int = LocalDate.now().year): AskIntent {
        // De titel uit "zoals Dark" doet niet mee met de rest: het woord "dark" is daar geen stemming.
        val (like, rest) = AskLike.split(text)
        val whole = AskSentence(rest)

        // Eerst wat niet gewild is. Die woorden vallen weg, zodat "zonder horror" niet ook om horror vraagt.
        val excluded = sortedSetOf<String>()
        val avoidedMoods = LinkedHashSet<String>()
        val kept = ArrayList<String>()
        var noLong = false
        var index = 0
        while (index < whole.words.size) {
            if (whole.words[index] !in negations) {
                kept.add(whole.words[index])
                index++
                continue
            }
            var next = index + 1
            var hits = 0
            while (next < whole.words.size) {
                val word = whole.words[next]
                val genre = genreWords.firstOrNull { matches(word, it.first) }
                val mood = AskMood.words.firstOrNull { matches(word, it.first) }
                if (genre != null) {
                    excluded.add(genre.second)
                    hits++
                } else if (mood != null) {
                    avoidedMoods.add(mood.second)
                    hits++
                } else if (word !in fillers) {
                    break
                }
                next++
            }
            if (hits == 0 && next < whole.words.size && (matches(whole.words[next], "lang") || matches(whole.words[next], "long"))) {
                noLong = true
                next++
                hits++
            }
            index = if (hits > 0) next else index + 1
        }
        val sentence = AskSentence(kept)
        val wanted = ArrayList<String>()
        for ((word, slug) in genreWords) {
            if (slug !in excluded && slug !in wanted && sentence.mentions(word)) wanted.add(slug)
        }
        for (mood in avoidedMoods) excluded.addAll(AskMood.avoidedGenres(mood))
        excluded.removeAll(wanted.toSet())

        val hasFilm = sentence.words.any { it in setOf("film", "films", "movie", "movies", "filmpje") || it.endsWith("film") || it.endsWith("films") }
        val hasSeries = sentence.words.any {
            it in setOf("show", "shows", "aflevering", "afleveringen", "episode", "episodes", "binge", "bingen") ||
                it.endsWith("serie") || it.endsWith("series")
        }
        val media = when {
            hasFilm && !hasSeries -> AskMedia.Movie
            hasSeries && !hasFilm -> AskMedia.Series
            else -> AskMedia.Any
        }

        // "30 minuten", "een half uur", "2 uur", "onder een uur", "iets korts".
        val joined = sentence.joined
        val maxMinutes = numberBefore(listOf("min"), sentence.words)?.coerceIn(5, 240) ?: run {
            when {
                listOf(" half uur ", " halfuur ", " half hour ").any { joined.contains(it) } -> 30
                joined.contains(" anderhalf uur ") -> 90
                else -> numberBefore(listOf("uur", "hour", "stunde", "heure"), sentence.words)
                    ?.takeIf { it in 1..4 }?.times(60)
                    ?: when {
                        listOf(" onder een uur ", " under an hour ", " minder dan een uur ").any { joined.contains(it) } ||
                            sentence.mentionsAny(shortWords) -> 60
                        noLong -> 100
                        else -> null
                    }
            }
        }
        val wantsSport = sentence.mentionsAny(sportWords)
        val wantsLive = sentence.mentionsAny(liveWords) || wantsSport

        val countries = AskRegions.countries(joined)
        val decade = AskRegions.decade(fold(rest), nowYear)
        // Eén jaar ("franse films 2019") telt alleen naast iets anders: "dune 2021" blijft een titel met een jaar.
        val year = if (decade == null && (wanted.isNotEmpty() || countries.isNotEmpty() || media != AskMedia.Any)) {
            sentence.words.firstNotNullOfOrNull { word ->
                word.takeIf { it.length == 4 }?.toIntOrNull()?.takeIf { it in 1920..nowYear + 1 }
            }
        } else null

        // Een stemming die een genre al vraagt ("spannend" -> thriller) voegt niets toe en maakt de zoekopdracht alleen smaller.
        val moods = AskMood.slugs(sentence).filter { it !in avoidedMoods }.toMutableList()
        if ("thriller" in wanted) moods.removeAll { it == "tense" }
        if ("romance" in wanted) moods.removeAll { it == "romantic" }
        if ("comedy" in wanted) moods.removeAll { it == "funny" }
        if ("horror" in excluded) moods.removeAll { it == "dark" }
        val person = AskPerson.name(rest) { word ->
            genreWords.any { matches(word, it.first) } || AskMood.words.any { matches(word, it.first) }
        }
        return AskIntent(
            media = media,
            genres = wanted,
            excludedGenres = excluded.toList(),
            maxMinutes = maxMinutes,
            wantsLive = wantsLive,
            wantsSport = wantsSport,
            moods = moods,
            person = person,
            like = like,
            countries = countries,
            startYear = decade?.first ?: year,
            endYear = decade?.second ?: year,
        )
    }

    /** Hoort dit woord bij een genre, een stemming of een lengte? Zoeken laat zulke woorden uit de titeltekst weg. */
    fun isFilterWord(word: String): Boolean = AskSentence.wordsIn(word).all { token ->
        genreWords.any { matches(token, it.first) } || AskMood.words.any { matches(token, it.first) } ||
            shortWords.any { AskSentence.matches(token, it) }
    }

    private fun numberBefore(units: List<String>, tokens: List<String>): Int? {
        for (index in 1 until tokens.size) {
            if (units.any { tokens[index].startsWith(it) }) tokens[index - 1].toIntOrNull()?.let { return it }
        }
        return null
    }
}

object AskMood {
    /**
     * Een stemming zoals je die zegt ("ontspannend"), vertaald naar wat een catalogus wel kent.
     *
     * TMDB heeft keywords zoals "cozy" en "feel good", maar daar hangen nul tot zes titels aan (gemeten 26 december
     * 2026): "iets ontspannends" vond niets. Daarom gaat het via genres, met wat er niet bij hoort, en alleen met
     * keywords waar genoeg titels achter zitten.
     */
    class Definition(
        val slug: String,
        val genres: List<String>,
        val without: List<String>,
        val keywords: List<Int> = emptyList(),
        /** Alleen films van minstens deze lengte ("episch"). */
        val minimumMinutes: Int? = null,
    )

    private val heavy = listOf("horror", "thriller", "crime", "war", "mystery")
    val definitions = listOf(
        Definition("feelgood", listOf("comedy", "family", "romance", "music"), heavy),
        Definition("cozy", listOf("comedy", "family", "romance", "animation"), heavy + "action"),
        Definition("tense", listOf("thriller", "crime", "mystery"), listOf("comedy", "family", "animation")),
        Definition(
            "mind-bending", listOf("mystery", "science-fiction", "thriller"), listOf("family", "comedy"),
            listOf(275311, 326438, 10854, 12565, 157171, 3307, 3972, 243230, 1453, 174089),
        ),
        Definition(
            "dark", listOf("crime", "thriller", "horror", "mystery", "drama"), listOf("comedy", "family", "animation", "romance"),
            listOf(207268, 10714, 191820, 210162, 259094, 230747),
        ),
        Definition("light", listOf("comedy", "romance", "family"), heavy),
        Definition(
            "sad", listOf("drama", "romance"), listOf("comedy", "action", "horror"),
            listOf(156924, 9872, 6564, 697, 10614, 253411, 10163),
        ),
        Definition("funny", listOf("comedy"), listOf("horror")),
        Definition("epic", listOf("adventure", "history", "war", "fantasy"), listOf("comedy", "family", "animation"), minimumMinutes = 130),
        Definition(
            "romantic", listOf("romance"), listOf("horror", "crime"),
            listOf(9840, 13072, 304976, 215295, 389245, 9799),
        ),
    )

    fun definition(slug: String): Definition? = definitions.firstOrNull { it.slug == slug }

    /** Wat je liever niet ziet als je een stemming afwijst: "niet te donker" houdt horror en misdaad weg. */
    fun avoidedGenres(slug: String): List<String> = when (slug) {
        "dark" -> listOf("horror", "crime", "war")
        "tense" -> listOf("thriller", "horror")
        "romantic" -> listOf("romance")
        "funny" -> listOf("comedy")
        else -> emptyList()
    }

    val words = listOf(
        "ontspann" to "cozy", "relax" to "cozy", "rustig" to "cozy", "gezellig" to "cozy",
        "feelgood" to "feelgood", "feel-good" to "feelgood", "vrolijk" to "feelgood", "blij" to "feelgood",
        "hartverwarm" to "feelgood", "uplifting" to "feelgood", "fijn" to "feelgood",
        "spannend" to "tense", "suspense" to "tense", "zinder" to "tense", "thrilling" to "tense",
        "nadenken" to "mind-bending", "hersenkraker" to "mind-bending", "mind-bending" to "mind-bending",
        "plot twist" to "mind-bending", "plottwist" to "mind-bending", "wending" to "mind-bending",
        "verrassend" to "mind-bending", "ingewikkeld" to "mind-bending",
        "donker" to "dark", "duister" to "dark", "grim " to "dark", "grimmig" to "dark", "dark" to "dark", "somber" to "dark",
        "licht" to "light", "luchtig" to "light", "lighthearted" to "light", "zwaar" to "dark", "zware" to "dark",
        "verdrietig" to "sad", "ontroerend" to "sad", "sad" to "sad", "emotioneel" to "sad",
        "grappig" to "funny", "lachen" to "funny", "funny" to "funny",
        "episch" to "epic", "groots" to "epic", "epic" to "epic",
        "romantisch" to "romantic", "romantiek" to "romantic", "romantic" to "romantic",
    )

    fun slugs(sentence: AskSentence): List<String> = words.filter { sentence.mentions(it.first) }.map { it.second }.distinct()

    /** Alleen de eerste twee stemmingen: meer keywords tegelijk maken de zoekopdracht te smal. */
    fun usefulSlugs(slugs: List<String>) = slugs.take(2)
}

object AskPerson {
    private val markers = listOf(" met ", " van ", " door ", " starring ", " with ", " by ", " avec ", " von ", " mit ")
    private val stops = setOf(
        "en", "of", "maar", "die", "dat", "waar", "over", "in", "op", "voor", "als", "graag", "iets", "een", "één", "the",
        "a", "an", "some", "any", "mij", "me", "ons", "us", "mijn", "my", "and", "or", "but", "that", "which", "about", "on",
        "for", "as", "please", "something", "et", "ou", "mais", "qui", "sur", "pour", "und", "oder", "aber", "der", "das",
        "für", "zonder", "without",
    )

    /** Woorden na "met" die een eigenschap zijn en geen naam: "met veel humor", "met goede acteurs". */
    private val describing = setOf(
        "veel", "weinig", "goed", "goede", "sterk", "sterke", "mooi", "mooie", "leuk", "leuke", "echt", "echte", "wat", "zijn", "haar",
        "humor", "vrienden", "kinderen", "gezin", "ondertitels", "ondertiteling", "lots", "good", "great", "strong", "much", "kids",
        "friends", "subtitles", "beaucoup", "viel", "vielen",
    )

    /**
     * De eerste naam, of null. [isCommon] herkent woorden die al iets anders betekenen (een genre, een stemming):
     * "met zwarte humor" gaat over niemand.
     */
    fun name(text: String, isCommon: (String) -> Boolean = { false }): String? {
        val lower = AskParser.fold(text)
        for (marker in markers) {
            val at = lower.indexOf(marker)
            if (at < 0) continue
            // Folden verwijdert alleen combining marks, dus de offsets kunnen verschillen; val dan terug op de gevouwen tekst.
            val source = if (lower.length == text.length) text else lower
            val tail = source.substring(at + marker.length)
            val name = ArrayList<String>()
            for (word in tail.split(Regex("[^\\p{L}\\-']+")).filter { it.isNotEmpty() }) {
                val key = AskParser.fold(word)
                if (key in stops || name.size == 4) break
                if (name.isEmpty() && key in setOf("de", "het", "the", "la", "le", "les", "den", "die")) break
                name.add(word)
            }
            val first = name.firstOrNull() ?: continue
            if (first.length < 2) continue
            if (!(name.size >= 2 || first.first().isUpperCase())) continue
            if (name.any { word -> AskParser.fold(word).let { it in describing || isCommon(it) } }) continue
            return name.joinToString(" ")
        }
        return null
    }
}
