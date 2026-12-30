package com.veyra.windows.data.shelves

import java.util.Calendar

// Veyra-plankenbibliotheek (Apple: `Shared/Shelves/VeyraCuratedCatalog.swift`, Google TV:
// `shelves/VeyraCuratedCatalog.kt`): kant-en-klare planken en mappen (genres, filmreeksen,
// decennia, streamingdiensten, studio's, regisseurs, thema's en wereldcinema) die de gebruiker
// met een tik aan zijn planken toevoegt. Alles is een gewone `UserShelf` met een bestaande
// bron: TMDB-ontdekking, officiele TMDB-filmreeks of een openbare Trakt-lijst.

data class CuratedShelf(val id: String, val title: String, val subtitle: String, val source: ShelfSource) {
    fun makeShelf(): UserShelf = UserShelf(title = title, source = source)
}

data class CuratedCategory(val id: String, val title: String, val subtitle: String, val shelves: List<CuratedShelf>) {
    /** De hele categorie als map, met al zijn planken erin. */
    fun makeFolder(): UserShelf =
        UserShelf(title = title, source = ShelfSource.Folder, children = shelves.map { it.makeShelf() })
}

object VeyraCuratedCatalog {
    // Filmgenres zoals TMDB ze nummert.
    private const val ACTION = 28
    private const val ADVENTURE = 12
    private const val ANIMATION = 16
    private const val COMEDY = 35
    private const val CRIME = 80
    private const val DOCUMENTARY = 99
    private const val DRAMA = 18
    private const val FAMILY = 10751
    private const val FANTASY = 14
    private const val HORROR = 27
    private const val MYSTERY = 9648
    private const val ROMANCE = 10749
    private const val SCIENCE_FICTION = 878
    private const val THRILLER = 53
    private const val WESTERN = 37

    // Seriegenres zoals TMDB ze nummert (sommige namen verschillen van films).
    private const val SCIFI_FANTASY = 10765
    private const val ACTION_ADVENTURE_TV = 10759

    private val year: Int get() = Calendar.getInstance().get(Calendar.YEAR)

    fun categories(): List<CuratedCategory> = listOf(
        CuratedCategory("genres-film", "Films op genre", "Populaire filmgenres als eigen planken", listOf(
            movieGenre("film-actie", "Actie", "Actie en avontuur", listOf(ACTION, ADVENTURE)),
            movieGenre("film-komedie", "Komedie", "Lachen en feelgood", listOf(COMEDY)),
            movieGenre("film-drama", "Drama", "Ontroerend en meeslepend", listOf(DRAMA)),
            movieGenre("film-thriller", "Thriller", "Spanning tot de laatste minuut", listOf(THRILLER, MYSTERY)),
            movieGenre("film-scifi", "Sciencefiction", "Toekomst, ruimte en techniek", listOf(SCIENCE_FICTION)),
            movieGenre("film-horror", "Horror", "Eng en duister", listOf(HORROR)),
            movieGenre("film-animatie", "Animatie", "Getekend en verteld", listOf(ANIMATION)),
            movieGenre("film-romantiek", "Romantiek", "Liefde en verlangen", listOf(ROMANCE)),
            movieGenre("film-docu", "Documentaires", "Waargebeurd en verdiepend", listOf(DOCUMENTARY)),
            movieGenre("film-misdaad", "Misdaad", "Criminaliteit en recht", listOf(CRIME)),
            movieGenre("film-fantasie", "Fantasie", "Magie en mythen", listOf(FANTASY)),
            movieGenre("film-western", "Western", "Het wilde westen", listOf(WESTERN)),
        )),
        CuratedCategory("genres-serie", "Series op genre", "Series die passen bij elk moment", listOf(
            seriesGenre("serie-drama", "Drama", "Meeslepende verhalen", listOf(DRAMA)),
            seriesGenre("serie-komedie", "Komedie", "Luchtige series", listOf(COMEDY)),
            seriesGenre("serie-misdaad", "Misdaad", "Speurwerk en spanning", listOf(CRIME, MYSTERY)),
            seriesGenre("serie-scifi", "Sci-fi & fantasy", "Andere werelden", listOf(SCIFI_FANTASY)),
            seriesGenre("serie-actie", "Actie & avontuur", "Snel en avontuurlijk", listOf(ACTION_ADVENTURE_TV)),
            seriesGenre("serie-animatie", "Animatie", "Geanimeerde series", listOf(ANIMATION)),
            seriesGenre("serie-docu", "Documentaires", "Waargebeurde series", listOf(DOCUMENTARY)),
            seriesGenre("serie-western", "Western", "Series in het wilde westen", listOf(WESTERN)),
        )),
        CuratedCategory("reeksen", "Bekende filmreeksen", "Officiele TMDB-reeksen, oudste deel eerst", listOf(
            filmCollection("reeks-bond", "James Bond", 645),
            filmCollection("reeks-starwars", "Star Wars", 10),
            filmCollection("reeks-harrypotter", "Harry Potter", 4350),
            filmCollection("reeks-lotr", "The Lord of the Rings", 119),
            filmCollection("reeks-matrix", "The Matrix", 2344),
            filmCollection("reeks-mcu", "Marvel Cinematic Universe", 86311),
            filmCollection("reeks-fast", "Fast & Furious", 9485),
            filmCollection("reeks-jurassic", "Jurassic Park", 328),
            filmCollection("reeks-indiana", "Indiana Jones", 84),
            filmCollection("reeks-bttf", "Back to the Future", 264),
            filmCollection("reeks-toystory", "Toy Story", 2150),
            filmCollection("reeks-pirates", "Pirates of the Caribbean", 295),
            filmCollection("reeks-darkknight", "The Dark Knight", 263),
            filmCollection("reeks-mission", "Mission: Impossible", 87359),
        )),
        CuratedCategory("decennia-film", "Films per decennium", "Van de jaren zestig tot nu", listOf(
            decadeMovie("film-60s", "Jaren zestig", 1960, 1969),
            decadeMovie("film-70s", "Jaren zeventig", 1970, 1979),
            decadeMovie("film-80s", "Jaren tachtig", 1980, 1989),
            decadeMovie("film-90s", "Jaren negentig", 1990, 1999),
            decadeMovie("film-00s", "Jaren nul", 2000, 2009),
            decadeMovie("film-10s", "Jaren tien", 2010, 2019),
            decadeMovie("film-20s", "Jaren twintig", 2020, 2029),
        )),
        CuratedCategory("decennia-serie", "Series per decennium", "Series uit elk tijdperk", listOf(
            decadeSeries("serie-80s", "Series uit de jaren tachtig", 1980, 1989),
            decadeSeries("serie-90s", "Series uit de jaren negentig", 1990, 1999),
            decadeSeries("serie-00s", "Series uit de jaren nul", 2000, 2009),
            decadeSeries("serie-10s", "Series uit de jaren tien", 2010, 2019),
            decadeSeries("serie-20s", "Series uit de jaren twintig", 2020, 2029),
        )),
        CuratedCategory("diensten", "Streamingdiensten", "Originele series van bekende zenders en diensten", listOf(
            network("dienst-netflix", "Netflix", 213),
            network("dienst-hbo", "HBO", 49),
            network("dienst-apple", "Apple TV+", 2552),
            network("dienst-disney", "Disney+", 2739),
            network("dienst-prime", "Prime Video", 1024),
            network("dienst-hulu", "Hulu", 453),
            network("dienst-showtime", "Showtime", 67),
            network("dienst-amc", "AMC", 174),
            network("dienst-fx", "FX", 88),
            network("dienst-bbc", "BBC One", 4),
        )),
        CuratedCategory("studio", "Filmstudio's", "Films van bekende studio's en filmhuizen", listOf(
            studio("studio-a24", "A24", 41077),
            studio("studio-pixar", "Pixar", 3),
            studio("studio-marvel", "Marvel Studios", 420),
            studio("studio-warner", "Warner Bros.", 174),
            studio("studio-universal", "Universal", 33),
            studio("studio-paramount", "Paramount", 4),
            studio("studio-columbia", "Columbia Pictures", 5),
            studio("studio-disney", "Walt Disney Pictures", 2),
            studio("studio-dreamworks", "DreamWorks Animation", 521),
            studio("studio-ghibli", "Studio Ghibli", 10342),
            studio("studio-lucasfilm", "Lucasfilm", 1),
            studio("studio-fox", "20th Century Fox", 25),
        )),
        CuratedCategory("regisseurs", "Regisseurs", "Films van bekende regisseurs, hoogst gewaardeerd eerst", listOf(
            director("reg-nolan", "Christopher Nolan", 525),
            director("reg-tarantino", "Quentin Tarantino", 138),
            director("reg-spielberg", "Steven Spielberg", 488),
            director("reg-scorsese", "Martin Scorsese", 1032),
            director("reg-villeneuve", "Denis Villeneuve", 137427),
            director("reg-gerwig", "Greta Gerwig", 45400),
            director("reg-bong", "Bong Joon-ho", 21684),
            director("reg-miyazaki", "Hayao Miyazaki", 608),
            director("reg-scott", "Ridley Scott", 578),
            director("reg-fincher", "David Fincher", 7467),
            director("reg-cameron", "James Cameron", 2710),
            director("reg-jackson", "Peter Jackson", 108),
        )),
        CuratedCategory("themas", "Thema's", "Kant-en-klare selecties voor elk moment", listOf(
            CuratedShelf("thema-parels", "Verborgen parels", "Hoog gewaardeerd, minder bekend",
                discover("Movie", sortBy = "vote_average.desc", minVotes = 250, minRating = 7.5)),
            CuratedShelf("thema-klassiekers", "Klassiekers", "Films van voor 1990 die overeind bleven", classics()),
            CuratedShelf("thema-nieuw-film", "Nieuwe films", "Wat er nu uitkomt en vers uitkwam", newest("Movie")),
            CuratedShelf("thema-nieuw-serie", "Nieuwe series", "Series van dit en vorig seizoen", newest("Series")),
            CuratedShelf("thema-aanraders-serie", "Beste series", "Hoogst gewaardeerde series aller tijden",
                discover("Series", sortBy = "vote_average.desc", minVotes = 800, minRating = 8.0)),
            CuratedShelf("thema-actie-avond", "Actieavond", "Geen omkijken, gewoon knallen",
                discover("Movie", genres = listOf(ACTION, ADVENTURE), minVotes = 300)),
            CuratedShelf("thema-griezelen", "Griezelen", "Horror om donker bij te kijken",
                discover("Movie", genres = listOf(HORROR), minVotes = 150)),
            CuratedShelf("thema-samen", "Voor het hele gezin", "Familiefilms voor jong en oud",
                discover("Movie", genres = listOf(FAMILY), minVotes = 100)),
            CuratedShelf("thema-documentaire", "Documentaires met waardering", "Waargebeurd en bekroond",
                discover("Movie", genres = listOf(DOCUMENTARY), sortBy = "vote_average.desc", minVotes = 80, minRating = 7.2)),
            CuratedShelf("thema-romantiek", "Liefde op het scherm", "Romantiek en drama",
                discover("Movie", genres = listOf(ROMANCE), minVotes = 150)),
        )),
        CuratedCategory("wereldcinema", "Wereldcinema", "Films uit een land of taal, eigentalig opgehaald", listOf(
            language("taal-ja", "Japanse films", "ja"),
            language("taal-ko", "Koreaanse films", "ko"),
            language("taal-fr", "Franse films", "fr"),
            language("taal-it", "Italiaanse films", "it"),
            language("taal-es", "Spaanse films", "es"),
            language("taal-de", "Duitse films", "de"),
            language("taal-da", "Deense films", "da"),
            language("taal-sv", "Zweedse films", "sv"),
            language("taal-hi", "Hindi-films", "hi"),
            language("taal-pt", "Portugeestalige films", "pt"),
        )),
    )

    fun category(id: String): CuratedCategory? = categories().firstOrNull { it.id == id }

    // Fabriekjes
    private fun movieGenre(id: String, title: String, subtitle: String, genres: List<Int>) =
        CuratedShelf(id, title, subtitle, discover("Movie", genres = genres, minVotes = 100))

    private fun seriesGenre(id: String, title: String, subtitle: String, genres: List<Int>) =
        CuratedShelf(id, title, subtitle, discover("Series", genres = genres, minVotes = 80))

    private fun filmCollection(id: String, title: String, collectionId: Int) =
        CuratedShelf(id, title, "Officiele filmreeks", ShelfSource.TmdbCollection(collectionId, title))

    private fun decadeMovie(id: String, title: String, from: Int, to: Int) =
        CuratedShelf(id, title, "Films · $from–$to", ShelfSource.TmdbDiscover(TmdbDiscoverQuery(
            voteCountGte = 40, yearFrom = from, yearTo = minOf(to, year), pages = 2), "Movie"))

    private fun decadeSeries(id: String, title: String, from: Int, to: Int) =
        CuratedShelf(id, title, "Series · $from–$to", ShelfSource.TmdbDiscover(TmdbDiscoverQuery(
            voteCountGte = 20, yearFrom = from, yearTo = minOf(to, year), pages = 2), "Series"))

    private fun network(id: String, title: String, networkId: Int) =
        CuratedShelf(id, title, "Series · origineel van $title", discover("Series", networks = listOf(networkId), minVotes = 30))

    private fun studio(id: String, title: String, companyId: Int) =
        CuratedShelf(id, title, "Films van $title", discover("Movie", companies = listOf(companyId), minVotes = 60))

    private fun director(id: String, title: String, personId: Int) =
        CuratedShelf(id, title, "Films van $title", ShelfSource.TmdbDiscover(TmdbDiscoverQuery(
            sortBy = "vote_average.desc", voteCountGte = 150, crew = listOf(personId), pages = 2), "Movie"))

    private fun language(id: String, title: String, code: String) =
        CuratedShelf(id, title, "Films · ${title.lowercase()}", ShelfSource.TmdbDiscover(TmdbDiscoverQuery(
            voteCountGte = 40, originalLanguage = code, pages = 2), "Movie"))

    private fun classics() = ShelfSource.TmdbDiscover(TmdbDiscoverQuery(
        sortBy = "vote_average.desc", voteCountGte = 1500, voteAverageGte = 7.6, yearTo = 1989, pages = 2), "Movie")

    private fun newest(kind: String) = ShelfSource.TmdbDiscover(TmdbDiscoverQuery(
        voteCountGte = if (kind == "Movie") 20 else 10, yearFrom = year - 1, pages = 2), kind)

    private fun discover(
        kind: String,
        genres: List<Int>? = null,
        companies: List<Int>? = null,
        networks: List<Int>? = null,
        originalLanguage: String? = null,
        sortBy: String = "popularity.desc",
        minVotes: Int = 50,
        minRating: Double? = null,
        pages: Int = 2,
    ) = ShelfSource.TmdbDiscover(TmdbDiscoverQuery(
        sortBy = sortBy, voteCountGte = minVotes, voteAverageGte = minRating,
        originalLanguage = originalLanguage, genres = genres, companies = companies,
        networks = networks, pages = pages), kind)
}
