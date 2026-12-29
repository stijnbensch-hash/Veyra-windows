package com.veyra.windows.data.ask

// Port van Veyra-google-tv (app/src/main/java/com/veyra/tv/ask/AskFilter.kt) en Apple's
// Shared/Core/Now/VeyraAskSentence.swift + VeyraAskFilter.swift: de woorden van een vraag, en de
// filters die TMDB snapt. Eén plek voor "Vraag Veyra" en voor Zoeken, zodat dezelfde zin in beide
// dezelfde titels geeft. Geen netwerk.

/**
 * Een zin als losse woorden, met één regel voor "zit dit keyword erin".
 *
 * Letters in het midden van een woord zoeken ging mis op echte titels: "Oliver Twist" was live tv ("live"),
 * "Transactie" een actiefilm. Gemeten op 552 bekende titels (26 december 2026) werden 30 zo als opdracht
 * gelezen; met deze regel 22, en die worden gevangen door de titelcontrole.
 */
class AskSentence(val words: List<String>) {
    constructor(text: String) : this(wordsIn(text))

    /** Dezelfde woorden met één spatie ertussen en er omheen, voor keywords van meer dan één woord. */
    val joined: String = words.joinToString(" ", prefix = " ", postfix = " ")

    /** Een keyword met een spatie erachter ("war ") telt alleen als heel woord. */
    fun mentions(keyword: String): Boolean {
        val word = keyword.trim()
        if (word.contains(' ')) return joined.contains(" $word ")
        val exact = keyword.endsWith(' ')
        return words.any { matches(it, word, exact) }
    }

    fun mentionsAny(keywords: List<String>) = keywords.any { mentions(it) }

    companion object {
        /** Gewone uitgangen: "korte", "donkerder", "relaxed". */
        private val endings = setOf("e", "s", "en", "er", "es", "n", "te", "ed", "ing", "end", "ende", "st", "ste", "d", "rs")

        /** Wat het Nederlands achter een genre plakt: "actiefilm", "misdaadserie", "oorlogsdrama". */
        private val compounds = listOf("film", "serie", "reeks", "verhaal", "komedie", "thriller", "drama", "docu")

        /** Genres die er zelf achteraan staan: "kostuumdrama", "natuurdocumentaire". */
        private val closing = setOf("komedie", "comedy", "thriller", "horror", "drama", "documentaire", "docu", "fantasy", "western", "musical")

        /** Kleine letters, zonder accenten en leestekens. Een koppelteken blijft: "sci-fi", "feel-good". */
        fun wordsIn(text: String): List<String> = AskParser.fold(text)
            .split(Regex("[^\\p{L}\\p{N}-]+"))
            .map { it.trim('-') }
            .filter { it.isNotEmpty() }

        /** Hoort dit woord bij dit keyword? Aan het begin met een gewone uitgang of samenstelling, of als eind van een samenstelling. Nooit in het midden. */
        fun matches(token: String, word: String, exact: Boolean = false): Boolean {
            if (token == word) return true
            if (exact || word.isEmpty()) return false
            if (token.startsWith(word)) {
                val rest = token.removePrefix(word)
                if (word.length >= 6 || rest in endings) return true
                val joined = if (rest.startsWith("s")) rest.drop(1) else rest
                return compounds.any { rest.startsWith(it) || joined.startsWith(it) }
            }
            return word in closing && token.endsWith(word) && token.length >= word.length + 4
        }
    }
}

/** "Iets zoals Dark", "series als The Bridge": de titel waar het op moet lijken, apart van de rest van de zin. */
object AskLike {
    /** Zinsneden die een voorbeeld aankondigen. Bij "series als" hoort het eerste woord nog bij de vraag. */
    private val markers = listOf(
        listOf("in", "de", "stijl", "van") to 0, listOf("vergelijkbaar", "met") to 0, listOf("gelijkaardig", "aan") to 0,
        listOf("lijkt", "op") to 0, listOf("lijken", "op") to 0, listOf("lijkend", "op") to 0, listOf("net", "als") to 0,
        listOf("iets", "als") to 0, listOf("serie", "als") to 1, listOf("series", "als") to 1, listOf("film", "als") to 1,
        listOf("films", "als") to 1, listOf("zoals") to 0, listOf("something", "like") to 0, listOf("similar", "to") to 0,
        listOf("shows", "like") to 1, listOf("series", "like") to 1, listOf("movies", "like") to 1, listOf("films", "like") to 1,
        listOf("ahnlich", "wie") to 0, listOf("dans", "le", "style", "de") to 0,
    )

    /** Hier eindigt de titel: "zoals Dark maar korter". */
    private val stops = setOf("maar", "zonder", "but", "without", "mais", "sans", "aber", "ohne", "graag", "liefst", "please")
    private val vague = setOf("dit", "deze", "die", "dat", "this", "that", "these", "gisteren", "altijd")

    fun split(text: String): Pair<String?, String> {
        val raw = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val plain = raw.map { AskSentence.wordsIn(it).joinToString("-") }
        for ((words, keeps) in markers) {
            if (raw.size <= words.size) continue
            val start = (0..raw.size - words.size - 1).firstOrNull { plain.subList(it, it + words.size) == words } ?: continue
            var end = start + words.size
            val title = ArrayList<String>()
            while (end < raw.size && title.size < 8 && plain[end] !in stops) {
                title.add(raw[end])
                end++
                // Een komma of vraagteken sluit de titel.
                if (title.last().last() in ",;?") break
            }
            val name = title.joinToString(" ").trim { it in " ,;?!.\"'“”‘’" }
            if (name.length < 2 || AskParser.fold(name) in vague) continue
            return name to (raw.take(start + keeps) + raw.drop(end)).joinToString(" ")
        }
        return null to text
    }
}

data class AskFilter(
    val genres: List<String> = emptyList(),
    /** True: een titel moet elk gevraagde genre hebben ("romantische komedie"). False: één is genoeg, voor een rij op smaak. */
    val requiresAllGenres: Boolean = true,
    val excludedGenres: List<String> = emptyList(),
    val moods: List<String> = emptyList(),
    val countries: List<String> = emptyList(),
    val startYear: Int? = null,
    val endYear: Int? = null,
    val maxMinutes: Int? = null,
    /** Vroeg de zin met zoveel woorden om films? Dan blijven korte films ook voor "30 minuten" staan. */
    val wantsOnlyMovies: Boolean = false,
    /** Uit: alleen het genre, voor wanneer de keywords van een stemming te weinig opleveren. */
    val usesMoodKeywords: Boolean = true,
) {
    private val moodDefinitions: List<AskMood.Definition>
        get() = AskMood.usefulSlugs(moods).mapNotNull { AskMood.definition(it) }

    /** Zijn er keywords van een stemming in het spel? Dan is een tweede poging breder zonder die keywords mogelijk. */
    val hasMoodKeywords: Boolean
        get() = usesMoodKeywords && genres.isEmpty() && moodDefinitions.any { it.keywords.isNotEmpty() }

    /** De filters voor films of series. Null: dit soort kan niets geven wat gevraagd is; dan liever niets dan iets anders. */
    fun params(isMovie: Boolean): Map<String, String>? {
        if (isMovie && maxMinutes != null && maxMinutes <= 45 && !wantsOnlyMovies) return null
        val definitions = moodDefinitions
        var withGenres = emptyList<Int>()
        var separator = if (requiresAllGenres) "," else "|"
        var withKeywords = emptyList<Int>()
        if (genres.isEmpty()) {
            separator = "|"
            if (usesMoodKeywords) withKeywords = definitions.firstOrNull { it.keywords.isNotEmpty() }?.keywords.orEmpty()
            // Voor series zijn de keywords smal genoeg; het genre erbovenop laat bijna niets over.
            if (withKeywords.isEmpty() || isMovie) withGenres = shared(definitions).mapNotNull { genreId(it, isMovie) }
        } else {
            for (slug in genres) {
                val id = genreId(slug, isMovie)
                if (id != null) {
                    withGenres = withGenres + id
                } else if (requiresAllGenres) {
                    val words = seriesKeywords[slug]
                    if (words == null || isMovie) return null
                    if (withKeywords.isEmpty()) withKeywords = words
                }
            }
        }
        withGenres = withGenres.distinct()
        // Een rij op smaak met alleen genres die TMDB voor series niet kent: via de keywords, in plaats van zonder genre.
        if (withGenres.isEmpty() && withKeywords.isEmpty() && !isMovie) {
            withKeywords = genres.flatMap { seriesKeywords[it].orEmpty() }.distinct()
        }

        val unwanted = (excludedGenres + definitions.flatMap { it.without }).distinct().filter { it !in genres }
        // Twee genres kunnen voor series hetzelfde nummer hebben (fantasy en sciencefiction): wat gevraagd is blijft.
        val withoutGenres = unwanted.mapNotNull { genreId(it, isMovie) }.distinct().filter { it !in withGenres }
        // Alleen wat je zelf uitsluit; een stemming hoeft een serie niet op één keyword weg te gooien.
        val withoutKeywords = if (isMovie) emptyList() else {
            excludedGenres.flatMap { seriesKeywords[it].orEmpty() }.filter { it !in withKeywords }
        }

        val result = LinkedHashMap<String, String>()
        if (withGenres.isNotEmpty()) result["with_genres"] = withGenres.joinToString(separator)
        if (withoutGenres.isNotEmpty()) result["without_genres"] = withoutGenres.joinToString(",")
        if (withKeywords.isNotEmpty()) result["with_keywords"] = withKeywords.joinToString("|")
        if (withoutKeywords.isNotEmpty()) result["without_keywords"] = withoutKeywords.joinToString(",")
        if (countries.isNotEmpty()) result["with_origin_country"] = countries.joinToString("|")
        val date = if (isMovie) "primary_release_date" else "first_air_date"
        startYear?.let { result["$date.gte"] = "$it-01-01" }
        endYear?.let { result["$date.lte"] = "$it-12-31" }
        runtimeLimit(isMovie)?.let { result["with_runtime.lte"] = it.toString() }
        if (isMovie && maxMinutes == null) {
            definitions.mapNotNull { it.minimumMinutes }.maxOrNull()?.let { result["with_runtime.gte"] = it.toString() }
        }
        return result
    }

    /** "Iets korts" is een uur: voor een film betekent dat hooguit anderhalf uur, omdat een film van een uur nauwelijks bestaat. Een zelf genoemde lengte mag tien minuten over. */
    fun runtimeLimit(isMovie: Boolean): Int? =
        maxMinutes?.let { if (isMovie) (if (it == 60) 95 else it + 10) else it + 5 }

    /** Past een titel bij de stemming en wat je uitsloot? Voor lijsten die niet door deze filters kwamen. */
    fun allows(titleGenres: List<String>, isMovie: Boolean): Boolean {
        val ids = titleGenres.mapNotNull { genreId(it, isMovie) }
        val asked = genres.mapNotNull { genreId(it, isMovie) }.toSet()
        val unwanted = (excludedGenres + moodDefinitions.flatMap { it.without }).mapNotNull { genreId(it, isMovie) }.toSet() - asked
        return ids.none { it in unwanted } && ids.containsAll(asked)
    }

    companion object {
        internal val movieGenres = linkedMapOf(
            "action" to 28, "adventure" to 12, "animation" to 16, "comedy" to 35, "crime" to 80, "documentary" to 99,
            "drama" to 18, "family" to 10751, "fantasy" to 14, "history" to 36, "horror" to 27, "music" to 10402,
            "mystery" to 9648, "romance" to 10749, "science-fiction" to 878, "thriller" to 53, "war" to 10752, "western" to 37,
        )
        internal val seriesGenres = linkedMapOf(
            "action" to 10759, "adventure" to 10759, "animation" to 16, "comedy" to 35, "crime" to 80, "documentary" to 99,
            "drama" to 18, "family" to 10751, "fantasy" to 10765, "mystery" to 9648, "science-fiction" to 10765,
            "war" to 10768, "western" to 37,
        )

        /**
         * TMDB kent voor series geen thriller, horror, romantiek, geschiedenis of muziek. Zo'n vraag gaf niets, of
         * (als het genre wegviel) alleen populaire series. Die vijf gaan via keywords waar titels achter zitten:
         * 230 series voor thriller, 143 voor horror, 471 voor romantiek (26 december 2026).
         */
        val seriesKeywords = mapOf(
            "thriller" to listOf(316362, 12565, 288394, 470, 10410),
            "horror" to listOf(315058, 256183, 12377, 295907, 3358),
            "romance" to listOf(9840),
            "history" to listOf(192772, 15060, 15126),
            "music" to listOf(4344, 283297, 4048, 311916),
        )

        fun genreId(slug: String, isMovie: Boolean): Int? = (if (isMovie) movieGenres else seriesGenres)[slug]

        /** De slankste van deze genre-nummers, of alle, voor een redelijke zin. */
        fun slugForGenreId(genreId: Int, isMovie: Boolean): String? =
            (if (isMovie) movieGenres else seriesGenres).entries.firstOrNull { it.value == genreId }?.key

        /** Wat twee stemmingen gemeen hebben ("grappig en romantisch"), of anders alles van de eerste. */
        private fun shared(definitions: List<AskMood.Definition>): List<String> {
            val first = definitions.firstOrNull() ?: return emptyList()
            return first.genres.filter { slug -> definitions.all { slug in it.genres } }.ifEmpty { first.genres }
        }
    }
}

val AskIntent.filter: AskFilter
    get() = AskFilter(genres, true, excludedGenres, moods, countries, startYear, endYear, maxMinutes, media == AskMedia.Movie)

/**
 * Landen en decennia uit een zin (Apple: `VeyraSearchIntent`). Eén tabel, zodat "zweeds", "zweden" en
 * "scandinavisch" hetzelfde geven.
 */
object AskRegions {
    private val REGION_WORDS = listOf(
        "scandinav" to listOf("SE", "DK", "NO", "FI", "IS"),
        "nordic" to listOf("SE", "DK", "NO", "FI", "IS"),
        "zweeds" to listOf("SE"), "zweden" to listOf("SE"), "swedish" to listOf("SE"), "sweden" to listOf("SE"),
        "deens" to listOf("DK"), "denemarken" to listOf("DK"), "danish" to listOf("DK"), "denmark" to listOf("DK"),
        "noors" to listOf("NO"), "noorwegen" to listOf("NO"), "norwegian" to listOf("NO"), "norway" to listOf("NO"),
        "fins" to listOf("FI"), "finland" to listOf("FI"), "finnish" to listOf("FI"),
        "ijsland" to listOf("IS"), "iceland" to listOf("IS"),
        "korea" to listOf("KR"), "korean" to listOf("KR"),
        "japan" to listOf("JP"), "japanese" to listOf("JP"),
        "chinees" to listOf("CN", "TW", "HK"), "china" to listOf("CN"), "chinese" to listOf("CN", "TW", "HK"),
        "frans" to listOf("FR", "BE"), "frankrijk" to listOf("FR"), "french" to listOf("FR", "BE"), "france" to listOf("FR"),
        "duits" to listOf("DE", "AT"), "duitsland" to listOf("DE"), "german" to listOf("DE", "AT"), "germany" to listOf("DE"),
        "spaans" to listOf("ES", "MX", "AR"), "spanje" to listOf("ES"), "spanish" to listOf("ES", "MX", "AR"),
        "mexicaans" to listOf("MX"), "argentijns" to listOf("AR"),
        "italiaans" to listOf("IT"), "italy" to listOf("IT"), "italian" to listOf("IT"),
        "brits" to listOf("GB"), "engels" to listOf("GB"), "british" to listOf("GB"), "britain" to listOf("GB"),
        "amerikaans" to listOf("US"), "american" to listOf("US"), "hollywood" to listOf("US"),
        "indiaas" to listOf("IN"), "india" to listOf("IN"), "bollywood" to listOf("IN"),
        "russisch" to listOf("RU"), "russia" to listOf("RU"), "russian" to listOf("RU"),
        "pools" to listOf("PL"), "poland" to listOf("PL"), "polish" to listOf("PL"),
        "turks" to listOf("TR"), "turkey" to listOf("TR"), "turkish" to listOf("TR"),
        "nederlands" to listOf("NL", "BE"), "dutch" to listOf("NL", "BE"),
        "belgisch" to listOf("BE"), "belgian" to listOf("BE"),
        "braziliaans" to listOf("BR"), "brazilian" to listOf("BR"),
        "thais" to listOf("TH"), "thai" to listOf("TH"),
        "israelisch" to listOf("IL"), "israeli" to listOf("IL"),
        "iraans" to listOf("IR"), "iranian" to listOf("IR"),
        "grieks" to listOf("GR"), "greek" to listOf("GR"),
    )

    private val DECADE_WORDS = listOf("vijftig" to 1950, "zestig" to 1960, "zeventig" to 1970, "tachtig" to 1980, "negentig" to 1990, "nul" to 2000)

    fun countries(lower: String): List<String> {
        val result = ArrayList<String>()
        for (token in lower.split(Regex("[^a-z]+")).filter { it.isNotEmpty() }) {
            for ((word, codes) in REGION_WORDS) if (matches(token, word)) for (code in codes) if (code !in result) result.add(code)
        }
        return result
    }

    /**
     * Hoort dit woord bij een land: hele woorden en de gewone verbuigingen ("zweeds", "zweedse",
     * "scandinavische"), maar niet elk woord dat toevallig met dezelfde letters begint — "Indiana Jones" is geen zoektocht naar India.
     */
    fun matches(token: String, root: String): Boolean {
        if (token == root) return true
        if (!token.startsWith(root)) return false
        val rest = token.removePrefix(root)
        return rest in setOf("s", "se", "e", "en", "a", "er", "isch", "ische", "sk", "ska", "k", "t", "es", "anse", "aanse")
    }

    /** Hoort dit woord bij een land? */
    fun isRegionWord(token: String): Boolean = token.isNotEmpty() && REGION_WORDS.any { matches(token, it.first) }

    /** Noemt deze tekst een land? */
    fun hasRegionWord(text: String): Boolean = AskParser.fold(text).split(Regex("[^a-z]+")).any { token ->
        isRegionWord(token)
    }

    /** "jaren 90", "jaren '90", "90s", "jaren negentig" en "1990". */
    fun decade(lower: String, nowYear: Int): Pair<Int, Int>? {
        for (marker in listOf("jaren ", "years ", "decennium ")) {
            val index = lower.indexOf(marker)
            if (index < 0) continue
            val tail = lower.substring(index + marker.length).trimStart('\'', '’')
            DECADE_WORDS.firstOrNull { tail.startsWith(it.first) }?.let { return it.second to it.second + 9 }
            val value = leadingNumber(tail) ?: continue
            val start = if (value < 100) (if (value >= 30) 1900 + value else 2000 + value) else value / 10 * 10
            if (start > nowYear) continue
            return start to start + 9
        }
        // "90s" of "90's" zonder het woord "jaren".
        if (lower.endsWith("s")) {
            val head = lower.dropLast(1)
            val digits = head.reversed().takeWhile { it.isDigit() }.reversed()
            if (digits.length == 2 && head.length > digits.length + 1) {
                val value = digits.toIntOrNull() ?: return null
                val start = if (value >= 30) 1900 + value else 2000 + value
                if (start <= nowYear) return start to start + 9
            }
        }
        return null
    }

    private fun leadingNumber(text: String): Int? {
        val digits = text.takeWhile { it.isDigit() }
        if (digits.length != 2 && digits.length != 4) return null
        val value = digits.toIntOrNull() ?: return null
        if (digits.length == 4 && value < 1900) return null
        return value
    }

    fun regionName(countries: List<String>): String {
        val scandinavia = setOf("SE", "DK", "NO", "FI", "IS")
        return if (countries.toSet().containsAll(scandinavia)) "Scandinavië" else countries.joinToString(", ")
    }
}
