package com.veyra.windows.data

import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.artwork.TextlessArtworkRules
import com.veyra.windows.data.artwork.TextlessImage
import com.veyra.windows.data.catalog.CatalogFeed
import com.veyra.windows.data.catalog.CatalogFilter
import com.veyra.windows.data.catalog.CatalogSort
import com.veyra.windows.data.home.HomeLogic
import com.veyra.windows.data.home.LogoOption
import com.veyra.windows.data.home.RegionalPremieres
import com.veyra.windows.data.personal.NowRegionalRule
import com.veyra.windows.data.poster.PosterEnrichmentRules
import com.veyra.windows.data.search.SearchPeople
import com.veyra.windows.data.search.SearchCommand
import com.veyra.windows.data.search.SearchRanking
import com.veyra.windows.data.shelves.TmdbDiscoverQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.TimeUnit

@Serializable
private data class TmdbPage<T>(
    val results: List<T> = emptyList(),
    val page: Int = 1,
    val total_pages: Int = 1,
)

/** Eén pagina uit de catalogus, met het paginanummer dat TMDB teruggaf (voor "meer laden"). */
data class CatalogPageResult(
    val items: List<CatalogItem>,
    val page: Int,
    val totalPages: Int,
    /** Acteurs en makers uit dezelfde `search/multi`-ronde (Apple's `VeyraSearchService` mensenrij). */
    val people: List<SearchPerson> = emptyList(),
    /** De zoekopdracht gaat over iemand ("tom hanks"): dan staat de persoon boven de titels. */
    val isAboutPerson: Boolean = false,
    /** De antwoorden komen uit een zinsopdracht ("zweedse misdaadserie"), niet uit een titelzoekopdracht. */
    val fromCommand: Boolean = false,
) {
    val hasMore: Boolean get() = page < totalPages
}

@Serializable
private data class TmdbMovieCollectionRef(val id: Int = 0, val name: String = "")

@Serializable
private data class TmdbMovieDetailsDto(val belongs_to_collection: TmdbMovieCollectionRef? = null)

@Serializable
private data class TmdbCollectionDto(
    val id: Int = 0,
    val name: String = "",
    val overview: String? = null,
    val poster_path: String? = null,
    val backdrop_path: String? = null,
    val parts: List<TmdbItemDto> = emptyList(),
)

@Serializable
private data class TmdbCollectionSearchDto(val results: List<TmdbCollectionSummary> = emptyList())

@Serializable
private data class TmdbExternalIdsDto(val imdb_id: String? = null)

@Serializable
private data class TmdbFindDto(val tv_results: List<TmdbItemDto> = emptyList())

@Serializable
private data class TmdbEpisodeAirDto(
    val air_date: String? = null,
    val season_number: Int? = null,
    val episode_number: Int? = null,
    val name: String? = null,
) {
    fun toUpcoming(): UpcomingEpisode? {
        val season = season_number ?: return null
        val episode = episode_number ?: return null
        if (season <= 0 || episode <= 0) return null
        return UpcomingEpisode(
            airDate = air_date?.trim()?.takeIf { it.isNotEmpty() },
            season = season,
            episode = episode,
            name = name?.trim().orEmpty(),
        )
    }
}

@Serializable
private data class TmdbTitleDetailsDto(
    val id: Int = 0,
    val name: String? = null,
    val title: String? = null,
    val status: String? = null,
    val next_episode_to_air: TmdbEpisodeAirDto? = null,
    val last_episode_to_air: TmdbEpisodeAirDto? = null,
)

/**
 * Eén streamingdienst uit TMDB's watch-providers-lijst (Apple: `BentoStreamingEntry` in
 * `VeyraBentoCatalog.swift`). `logoUrl` is het vierkante logo dat TMDB zelf meegeeft.
 */
@Serializable
data class StreamingProvider(
    val id: Int,
    val name: String,
    val logoUrl: String? = null,
    /** Eigen logo van de gebruiker (https-adres); gaat vóór het standaardlogo van TMDB. */
    val customLogo: String? = null,
    /**
     * Land (ISO 3166-1) van waaruit deze dienst is toegevoegd met de landkiezer; bepaalt welke
     * `watch_region` de dienstpagina gebruikt. `null` = de algemene kijkregio van de app.
     */
    val watchRegion: String? = null,
) {
    /** Het logo zoals de kaart en de dienstpagina het tonen: eigen logo, anders TMDB's logo. */
    val artUrl: String? get() = customLogo?.trim()?.takeIf { it.isNotEmpty() } ?: logoUrl
}

/** Een land in de landkiezer van de streamingdiensten (Apple: `availableProviderCountries`). */
data class ProviderCountry(
    val code: String,
    val name: String,
)

/** De kiesbare beelden van één titel: clearlogo's, posters en achtergronden als TMDB-paden. */
data class TitleArtworkOptions(
    val logos: List<String> = emptyList(),
    val backdrops: List<String> = emptyList(),
    val posters: List<String> = emptyList(),
)

@Serializable
private data class TmdbCountryDto(
    val iso_3166_1: String = "",
    val native_name: String = "",
)

@Serializable
private data class TmdbWatchProviderDto(
    val provider_id: Int = 0,
    val provider_name: String = "",
    val logo_path: String? = null,
    val display_priority: Int? = null,
)

@Serializable
private data class TmdbWatchProviderPageDto(
    val results: List<TmdbWatchProviderDto> = emptyList(),
)

/** Eén officiële filmreeks uit TMDB als overzicht (zoekresultaat of bewaarde kopie). */
@Serializable
data class TmdbCollectionSummary(
    val id: Int = 0,
    val name: String = "",
    val poster_path: String? = null,
    val backdrop_path: String? = null,
) {
    val posterUrl: String? get() = TmdbImages.url(poster_path, 500)
    val backdropUrl: String? get() = TmdbImages.url(backdrop_path, 1280)
}

/** Een officiële filmreeks met al zijn films (Apple: `VeyraOfficialCollectionResolver`). */
data class FilmCollection(
    val id: Int,
    val name: String,
    val overview: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val items: List<CatalogItem>,
)

/** De eerstvolgende of laatst uitgezonden aflevering van een serie. */
data class UpcomingEpisode(
    val airDate: String?,
    val season: Int,
    val episode: Int,
    val name: String,
) {
    val code: String get() = "S%02dE%02d".format(season, episode)
}

/** Wat er van een serie te verwachten is: status en de volgende (of laatste) aflevering. */
data class SeriesAiring(
    val id: Int,
    val title: String,
    val status: String?,
    val nextEpisode: UpcomingEpisode?,
    val lastEpisode: UpcomingEpisode?,
)

/** Eén seizoen van een serie uit TMDB (Apple: `TMDBSeason`), voor de seizoenkaarten op de seriepagina. */
data class SeriesSeason(
    val number: Int,
    val name: String,
    val episodeCount: Int,
    val posterUrl: String?,
    val airDate: String?,
)

/** Eén aflevering van een seizoen uit TMDB (Apple: `TMDBEpisode`), voor de afleveringsrijen. */
data class SeriesEpisode(
    val id: Int,
    val season: Int,
    val number: Int,
    val name: String,
    val overview: String,
    val airDate: String?,
    val stillUrl: String?,
    val runtime: Int?,
    val rating: Double?,
    /** Weergavenummer uit een gekozen episode group; leeg bij de gewone uitzendvolgorde. */
    val shownSeason: Int? = null,
    val shownEpisode: Int? = null,
)

@Serializable
private data class TmdbSeasonDto(
    val id: Int = 0,
    val name: String? = null,
    val poster_path: String? = null,
    val season_number: Int = 0,
    val episode_count: Int = 0,
    val air_date: String? = null,
)

@Serializable
private data class TmdbSeriesDetailsDto(
    val id: Int = 0,
    val number_of_seasons: Int? = null,
    val seasons: List<TmdbSeasonDto> = emptyList(),
)

@Serializable
private data class TmdbEpisodeDto(
    val id: Int = 0,
    val name: String? = null,
    val overview: String? = null,
    val season_number: Int = 0,
    val episode_number: Int = 0,
    val air_date: String? = null,
    val still_path: String? = null,
    val runtime: Int? = null,
    val vote_average: Double? = null,
)

@Serializable
private data class TmdbSeasonEpisodesDto(val episodes: List<TmdbEpisodeDto> = emptyList())

@Serializable
private data class TmdbItemDto(
    val id: Int = 0,
    val media_type: String? = null,
    val title: String? = null,
    val name: String? = null,
    val original_title: String? = null,
    val original_name: String? = null,
    val overview: String? = null,
    val poster_path: String? = null,
    val backdrop_path: String? = null,
    val release_date: String? = null,
    val first_air_date: String? = null,
    val vote_average: Double? = null,
    val vote_count: Int? = null,
    val popularity: Double? = null,
    val genre_ids: List<Int> = emptyList(),
    val runtime: Int? = null,
    val genres: List<TmdbGenreDto> = emptyList(),
    val origin_country: List<String> = emptyList(),
    val original_language: String? = null,
    val profile_path: String? = null,
    val known_for_department: String? = null,
    val adult: Boolean? = null,
    val known_for: List<TmdbKnownForDto> = emptyList(),
    val status: String? = null,
    val budget: Long? = null,
    val revenue: Long? = null,
    val production_companies: List<TmdbCompanyDto> = emptyList(),
    val production_countries: List<TmdbCountryEntryDto> = emptyList(),
    val networks: List<TmdbCompanyDto> = emptyList(),
)

/** Een maatschappij of zender uit TMDB's detailvraag (voor "Over deze titel"). */
@Serializable
private data class TmdbCompanyDto(val name: String? = null)

/** Een productieland uit TMDB's detailvraag (voor "Over deze titel"). */
@Serializable
private data class TmdbCountryEntryDto(val iso_3166_1: String? = null, val name: String? = null)

@Serializable
private data class TmdbKnownForDto(
    val title: String? = null,
    val name: String? = null,
)

@Serializable
private data class TmdbGenreDto(val id: Int = 0, val name: String? = null)

@Serializable
private data class TmdbIdDto(val id: Int = 0)

@Serializable
private data class TmdbIdsPage(val results: List<TmdbIdDto> = emptyList())

@Serializable
private data class TmdbSeriesStatusDto(val status: String? = null)

@Serializable
private data class TmdbReleaseDatesPayload(
    val results: List<TmdbReleaseDatesEntry> = emptyList(),
)

@Serializable
private data class TmdbReleaseDatesEntry(
    val iso_3166_1: String = "",
    val release_dates: List<TmdbReleaseDate> = emptyList(),
)

@Serializable
private data class TmdbReleaseDate(
    val type: Int? = null,
    val release_date: String? = null,
    val certification: String? = null,
)

@Serializable
private data class TmdbContentRatingsPayload(
    val results: List<TmdbContentRating> = emptyList(),
)

@Serializable
private data class TmdbContentRating(
    val iso_3166_1: String = "",
    val rating: String = "",
)

@Serializable
private data class TmdbImagesDto(
    val logos: List<TmdbLogoDto> = emptyList(),
    val backdrops: List<TmdbArtworkDto> = emptyList(),
    val posters: List<TmdbArtworkDto> = emptyList(),
)

@Serializable
private data class TmdbArtworkDto(
    val file_path: String = "",
    val iso_639_1: String? = null,
    val vote_average: Double = 0.0,
    val vote_count: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
) {
    fun toTextless(): TextlessImage = TextlessImage(
        path = file_path,
        language = iso_639_1?.trim()?.takeIf { it.isNotEmpty() },
        voteAverage = vote_average,
        voteCount = vote_count ?: 0,
        width = width ?: 0,
        height = height ?: 0,
    )
}

@Serializable
private data class TmdbLogoDto(
    val file_path: String = "",
    val iso_639_1: String? = null,
    val vote_average: Double = 0.0,
    val aspect_ratio: Double = 0.0,
)

@Serializable
private data class TmdbPersonDto(val id: Int = 0, val name: String? = null)

/** Eén acteur of maker in de zoekresultaten (Apple's `VeyraSearchPerson`): naam, portret en waar je hem van kent. */
data class SearchPerson(
    val id: Int,
    val name: String,
    val profileUrl: String?,
    /** Waar je hem of haar van kent: "Forrest Gump, Cast Away". */
    val knownFor: String = "",
)

@Serializable
private data class TmdbPersonSearchDto(val results: List<TmdbPersonDto> = emptyList())

@Serializable
private data class TmdbCreditsDto(
    val cast: List<TmdbCastMemberDto> = emptyList(),
    val crew: List<TmdbCrewMemberDto> = emptyList(),
)

@Serializable
private data class TmdbCastMemberDto(
    val id: Int = 0,
    val name: String? = null,
    val character: String? = null,
    val profile_path: String? = null,
    val order: Int = 0,
)

@Serializable
private data class TmdbCrewMemberDto(
    val id: Int = 0,
    val name: String? = null,
    val job: String? = null,
    val profile_path: String? = null,
)

/** Eén acteur of maker voor de cast-rij (Apple: `CastRow.Person`). */
data class CastPerson(
    val id: Int,
    val name: String,
    val role: String?,
    val profileUrl: String?,
)

@Serializable
private data class TmdbReviewsDto(val results: List<TmdbReviewDto> = emptyList())

@Serializable
private data class TmdbReviewDto(
    val author: String? = null,
    val content: String? = null,
    val author_details: TmdbReviewAuthorDto? = null,
)

@Serializable
private data class TmdbReviewAuthorDto(
    val name: String? = null,
    val username: String? = null,
    val rating: Double? = null,
    val avatar_path: String? = null,
)

/** Eén kijker-recensie van TMDB (Apple: `TMDBReview`), platgeslagen tekst en een avatar. */
data class Review(
    val author: String,
    val content: String,
    val rating: Double?,
    val avatarUrl: String?,
) {
    companion object {
        /** TMDB-recensies zijn Markdown, soms met HTML; de kaart toont gewone tekst (Apple: `plainContent`). */
        fun plainText(raw: String?): String {
            var text = raw ?: return ""
            text = Regex("""!\[[^\]]*\]\([^)]*\)""").replace(text, "")            // plaatjes
            text = Regex("""\[([^\]]*)\]\([^)]*\)""").replace(text) { it.groupValues[1] } // linktekst
            text = Regex("""</?[a-zA-Z][^>]*>""").replace(text, "")               // HTML-tags
            text = Regex("""(?m)^\s{0,3}(#{1,6}|>)\s*""").replace(text, "")       // koppen/citaten
            text = Regex("""\*\*|__|~~""").replace(text, "")                      // vet/doorhalen
            text = Regex("""(?<![\w*])\*(?=\S)([^*\n]+?)(?<=\S)\*(?![\w*])""").replace(text) { it.groupValues[1] }
            text = Regex("""(?<![\w/])_(?=\S)([^_\n]+?)(?<=\S)_(?![\w/])""").replace(text) { it.groupValues[1] }
            return text.trim()
        }
    }
}

private fun TmdbItemDto.toItem(kindHint: MediaKind? = null): CatalogItem? {
    val kind = kindHint ?: when (media_type) {
        "tv" -> MediaKind.Series
        "movie" -> MediaKind.Movie
        else -> return null // personen en verzamelreeksen horen niet in de catalogus
    }
    val displayName = (if (kind == MediaKind.Series) this.name ?: this.title else this.title ?: this.name)
        ?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val date = if (kind == MediaKind.Series) first_air_date ?: release_date else release_date ?: first_air_date
    return CatalogItem(
        id = id,
        kind = kind,
        title = displayName,
        overview = overview.orEmpty().trim(),
        posterPath = poster_path?.trim()?.takeIf { it.isNotEmpty() },
        backdropPath = backdrop_path?.trim()?.takeIf { it.isNotEmpty() },
        year = date?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) },
        rating = vote_average?.takeIf { it > 0.0 },
        // De lijstvragen geven `genre_ids`; de detailvraag (`movie/{id}`) geeft `genres` met dezelfde nummers.
        genreIds = genre_ids.ifEmpty { genres.map { it.id }.filter { it > 0 } },
        runtimeMinutes = runtime?.takeIf { it > 0 },
        releaseDate = date?.trim()?.takeIf { it.isNotEmpty() },
        originalLanguage = original_language?.trim()?.lowercase()?.takeIf { it.isNotEmpty() },
        originCountry = origin_country.firstOrNull { it.isNotBlank() }?.trim()?.uppercase(Locale.ROOT),
        originalTitle = (if (kind == MediaKind.Series) original_name ?: original_title else original_title ?: original_name)
            ?.trim()?.takeIf { it.isNotEmpty() },
        popularity = popularity,
        voteCount = vote_count,
        status = status?.trim()?.takeIf { it.isNotEmpty() },
        budgetUsd = budget?.takeIf { it > 0 },
        revenueUsd = revenue?.takeIf { it > 0 },
        productionCountries = production_countries.mapNotNull { country ->
            val code = country.iso_3166_1?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
            val name = country.name?.trim()?.takeIf { it.isNotEmpty() }
            if (code == null && name == null) null else TmdbCountry(code = code, name = name)
        }.distinct(),
        productionCompanies = production_companies.mapNotNull { it.name?.trim()?.takeIf { n -> n.isNotEmpty() } }.distinct(),
        networks = networks.mapNotNull { it.name?.trim()?.takeIf { n -> n.isNotEmpty() } }.distinct(),
    )
}

/**
 * Catalogusclient voor TMDB, dezelfde bron en hetzelfde `Bearer`-token als de Apple-app en Google TV.
 * De sleutel zit ingebakken in de app (`TmdbBuildConfig.TOKEN`, zoals Apple's `TMDBReadAccessToken`
 * uit Info.plist); een eigen sleutel in Instellingen gaat daarvóór. Alleen lezen; er wordt niets naar
 * de kijker teruggeschreven.
 */
/** De persoon achter een castkaart (Apple: `TMDBPersonDetails`). */
data class PersonDetails(
    val id: Int,
    val name: String,
    val biography: String?,
    val profileUrl: String?,
    val birthday: String?,
    val deathday: String?,
    val placeOfBirth: String?,
    val knownForDepartment: String?,
) {
    /** Leeftijd (of leeftijd bij overlijden) uit `birthday`/`deathday` ("yyyy-MM-dd"); `null` als die ontbreekt. */
    val age: Int? get() {
        val birth = parseDay(birthday) ?: return null
        val end = parseDay(deathday) ?: LocalDate.now()
        return java.time.Period.between(birth, end).years
    }

    private fun parseDay(raw: String?): LocalDate? = runCatching {
        val text = raw?.trim()?.takeIf { it.length >= 10 } ?: return null
        LocalDate.parse(text.take(10))
    }.getOrNull()
}

/** Eén titel uit de filmografie van een persoon (Apple: `TMDBPersonCredit`): film of serie, rol of functie. */
data class PersonCredit(
    val id: Int,
    val isMovie: Boolean,
    val title: String,
    val character: String?,
    val job: String?,
    val posterPath: String?,
    val date: String?,
    val voteAverage: Double?,
    val voteCount: Int?,
    val popularity: Double?,
    val genreIds: List<Int> = emptyList(),
    /** In hoeveel afleveringen iemand meespeelt; alleen bij series (Apple: `TMDBPersonCredit.episodeCount`). */
    val episodeCount: Int? = null,
) {
    val year: String? get() = date?.takeIf { it.length >= 4 }?.take(4)?.takeIf { it.all(Char::isDigit) }
    /** Rol als acteur, anders de crewfunctie (regisseur, producer, ...). */
    val roleLabel: String? get() = character?.takeIf { it.isNotBlank() } ?: job?.takeIf { it.isNotBlank() }
    val posterUrl: String? get() = TmdbImages.url(posterPath, 342)

    fun toCatalogItem(): CatalogItem = CatalogItem(
        id = id,
        kind = if (isMovie) MediaKind.Movie else MediaKind.Series,
        title = title,
        overview = "",
        posterPath = posterPath,
        backdropPath = null,
        year = year,
        rating = voteAverage?.takeIf { it > 0.0 },
        genreIds = genreIds,
        releaseDate = date,
    )
}

@Serializable
private data class TmdbPersonDetailsDto(
    val id: Int = 0,
    val name: String? = null,
    val biography: String? = null,
    val profile_path: String? = null,
    val birthday: String? = null,
    val deathday: String? = null,
    val place_of_birth: String? = null,
    val known_for_department: String? = null,
)

@Serializable
private data class TmdbCombinedCreditsDto(
    val cast: List<TmdbPersonCreditDto> = emptyList(),
    val crew: List<TmdbPersonCreditDto> = emptyList(),
)

@Serializable
private data class TmdbPersonCreditDto(
    val id: Int = 0,
    val media_type: String? = null,
    val title: String? = null,
    val name: String? = null,
    val character: String? = null,
    val job: String? = null,
    val poster_path: String? = null,
    val release_date: String? = null,
    val first_air_date: String? = null,
    val vote_average: Double? = null,
    val vote_count: Int? = null,
    val popularity: Double? = null,
    val genre_ids: List<Int> = emptyList(),
    val episode_count: Int? = null,
) {
    fun toCredit(): PersonCredit? {
        val movie = media_type == "movie" || (media_type == null && title != null)
        val display = (if (movie) title ?: name else name ?: title)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val date = if (movie) release_date ?: first_air_date else first_air_date ?: release_date
        return PersonCredit(
            id = id,
            isMovie = movie,
            title = display,
            character = character?.trim()?.takeIf { it.isNotEmpty() },
            job = job?.trim()?.takeIf { it.isNotEmpty() },
            posterPath = poster_path?.trim()?.takeIf { it.isNotEmpty() },
            date = date?.trim()?.takeIf { it.isNotEmpty() },
            voteAverage = vote_average?.takeIf { it > 0.0 },
            voteCount = vote_count,
            popularity = popularity,
            genreIds = genre_ids,
            episodeCount = episode_count,
        )
    }
}

class TmdbClient(
    private val token: String,
    private val language: String = "nl-NL",
    /** De kijkregio van de catalogus (Apple's `catalog.watchRegion`), ook voor de filtersamenvatting. */
    val region: String = "NL",
    /** "Oorspronkelijke taal" voor automatisch samengestelde lijsten (Apple: `TMDBCatalogLanguageFilter`). */
    private val catalogLanguages: CatalogLanguageFilter = CatalogLanguageFilter.DutchEnglish,
    private val http: OkHttpClient = sharedHttp(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    val hasToken: Boolean get() = token.isNotBlank()

    /** Clearlogo's per titel; een lege tekenreeks betekent "geen logo" en voorkomt een tweede vraag. */
    private val logoCache = HashMap<String, String>()

    /** De taal-loze beelden (`/images?include_image_language=null`) per titel, voor tekstloze posters en achtergronden. */
    private val textlessImagesCache = HashMap<String, TmdbImagesDto?>()

    /** "Cache legen" (Apple: `AppCacheManager.clearAll`): de onthouden logo's, taal-loze beelden en landenlijst weg. */
    fun clearCaches() {
        synchronized(logoCache) { logoCache.clear() }
        synchronized(textlessImagesCache) { textlessImagesCache.clear() }
        countryCache = null
    }

    /** De taalfilter op cataloguslijsten (Apple: `TMDBCatalogLanguageFilter.allows`). */
    private fun List<CatalogItem>.languageFiltered(): List<CatalogItem> =
        filter { CatalogLanguageRule.allows(it.originalLanguage, catalogLanguages) }

    suspend fun trending(): List<CatalogItem> =
        requestPage("trending/all/week").mapNotNull { it.toItem() }.languageFiltered()

    /**
     * Eén TMDB-lijst voor de Home-hero (Apple: `ShelfSource.tmdb(list:kind:)`): films en series
     * hebben elk hun eigen pad; "binnenkort" bestaat alleen voor films.
     */
    suspend fun heroSource(source: HeroSource): List<CatalogItem> {
        val path = when (source.list) {
            HeroList.Popular -> if (source.kind == MediaKind.Movie) "movie/popular" else "tv/popular"
            HeroList.TopRated -> if (source.kind == MediaKind.Movie) "movie/top_rated" else "tv/top_rated"
            HeroList.TrendingDay -> if (source.kind == MediaKind.Movie) "trending/movie/day" else "trending/tv/day"
            HeroList.TrendingWeek -> if (source.kind == MediaKind.Movie) "trending/movie/week" else "trending/tv/week"
            HeroList.NowPlayingOrOnTheAir -> if (source.kind == MediaKind.Movie) "movie/now_playing" else "tv/on_the_air"
            HeroList.Upcoming -> "movie/upcoming"
        }
        return requestPage(path).mapNotNull { it.toItem(source.kind) }.languageFiltered()
    }

    /**
     * De id's van TMDB's trending-lijst van vandaag (Apple: `PosterEnrichmentDataStore`, "day"),
     * in TMDB's volgorde zodat de positie de rangschikking "#N Vandaag" geeft.
     */
    suspend fun trendingIds(kind: MediaKind): List<Int> {
        val path = if (kind == MediaKind.Movie) "trending/movie/day" else "trending/tv/day"
        val body = get(path, emptyMap())
        return json.decodeFromString<TmdbIdsPage>(body).results.map { it.id }.filter { it > 0 }
    }

    /** Films die nu in de bioscoop draaien in [region] (Apple: `/movie/now_playing`). */
    suspend fun nowPlayingMovieIds(region: String): List<Int> {
        val body = get("movie/now_playing", mapOf("region" to region))
        return json.decodeFromString<TmdbIdsPage>(body).results.map { it.id }.filter { it > 0 }
    }

    /** Of TMDB deze serie "Returning Series" noemt; `null` bij een fout (Apple: `/tv/{id}`). */
    suspend fun seriesIsReturning(tvId: Int): Boolean? {
        val body = get("tv/$tvId", emptyMap())
        return json.decodeFromString<TmdbSeriesStatusDto>(body).status == "Returning Series"
    }

    /**
     * De releasedatums van een film uit TMDB's `release_dates` (Apple: `TMDBReleaseDatesPayload`):
     * dezelfde ene aanvraag voedt het leeftijdsclassificatie- en het digitale-release-teken.
     */
    suspend fun releaseDates(movieId: Int): List<PosterEnrichmentRules.Release>? = runCatching {
        val body = get("movie/$movieId/release_dates", emptyMap())
        json.decodeFromString<TmdbReleaseDatesPayload>(body).results.flatMap { entry ->
            entry.release_dates.mapNotNull { release ->
                val type = release.type ?: return@mapNotNull null
                PosterEnrichmentRules.Release(
                    country = entry.iso_3166_1,
                    type = type,
                    date = PosterEnrichmentRules.parseDate(release.release_date),
                    certification = release.certification?.takeIf { it.isNotBlank() },
                )
            }
        }
    }.getOrNull()

    /**
     * De leeftijdsclassificatie van een serie uit TMDB's `content_ratings` (Apple:
     * `PosterEnrichmentDataStore.certification(tvID:)`): Nederland eerst, dan de VS, anders de
     * eerste niet-lege waarde.
     */
    suspend fun contentRating(tvId: Int): String? = runCatching {
        val body = get("tv/$tvId/content_ratings", emptyMap())
        val entries = json.decodeFromString<TmdbContentRatingsPayload>(body).results
        PosterEnrichmentRules.pickCertification(entries.map { it.iso_3166_1 to listOf(it.rating) })
    }.getOrNull()

    suspend fun popularMovies(page: Int = 1): List<CatalogItem> =
        requestPage("movie/popular", mapOf("page" to page.toString())).mapNotNull { it.toItem(MediaKind.Movie) }.languageFiltered()

    suspend fun popularSeries(page: Int = 1): List<CatalogItem> =
        requestPage("tv/popular", mapOf("page" to page.toString())).mapNotNull { it.toItem(MediaKind.Series) }.languageFiltered()

    /**
     * Nieuw uitgebrachte titels (Apple: `VeyraTMDBReleases`): hetzelfde venster als "Nieuw" in de
     * catalogus (45 dagen voor films, 60 dagen voor series), op populariteit, met de taalfilter.
     */
    suspend fun newReleases(kind: MediaKind, limit: Int = 18): List<CatalogItem> {
        val query = CatalogFeed.query(kind, CatalogFilter(sort = CatalogSort.Newest), region)
        return runCatching { catalogPage(kind, query.path, query.params, 1).items }
            .getOrDefault(emptyList())
            .take(limit)
    }

    /**
     * Nieuwe titels uit één land (Apple: `VeyraRegionalSeries.catalogueTitles`): series en films
     * met dat land als herkomstland uit de laatste 180 dagen (tot 30 dagen vooruit), op
     * populariteit. Series eerst (max 20), films vullen aan (max 8).
     */
    suspend fun regionalTitles(country: String, today: LocalDate = LocalDate.now()): List<CatalogItem> {
        val code = country.trim().uppercase(Locale.ROOT)
        if (code.length != 2) return emptyList()
        val from = today.minusDays(NowRegionalRule.NEW_SERIES_DAYS).toString()
        val until = today.plusDays(30).toString()
        // Regionale titels gaan niet door de taalfilter van de catalogus: anders valt juist de
        // Zweedse of Japanse titel weg waarvoor de kijker "Meer uit mijn regio" aanzette.
        val series = runCatching {
            requestPage(
                "discover/tv",
                mapOf(
                    "with_origin_country" to code,
                    "first_air_date.gte" to from,
                    "first_air_date.lte" to until,
                    "sort_by" to "popularity.desc",
                    "include_adult" to "false",
                ),
            ).mapNotNull { it.toItem(MediaKind.Series) }
        }.getOrDefault(emptyList())
        val films = runCatching {
            requestPage(
                "discover/movie",
                mapOf(
                    "with_origin_country" to code,
                    "primary_release_date.gte" to from,
                    "primary_release_date.lte" to until,
                    "sort_by" to "popularity.desc",
                    "include_adult" to "false",
                ),
            ).mapNotNull { it.toItem(MediaKind.Movie) }
        }.getOrDefault(emptyList())
        return (series.take(20) + films.take(8)).distinctBy { it.key }
    }

    /**
     * De serie van een IMDb-id (Apple: `VeyraRegionalSeries.scheduledPremieres` via TMDB `/find`):
     * TVmaze geeft alleen het IMDb-id van een seizoenpremière, TMDB zet het om naar een titel.
     */
    suspend fun findSeriesByImdb(imdbId: String): CatalogItem? {
        if (!imdbId.startsWith("tt", ignoreCase = true)) return null
        return runCatching {
            val body = get("find/$imdbId", mapOf("external_source" to "imdb_id"))
            json.decodeFromString<TmdbFindDto>(body).tv_results.firstNotNullOfOrNull { it.toItem(MediaKind.Series) }
        }.getOrNull()
    }

    /**
     * De serie waarvan de (genormaliseerde) titel exact klopt (Apple: `VeyraRegionalSeries.guideCandidates`):
     * een programmatitel uit de eigen gids is geen gok, alleen een letterlijke match telt.
     */
    suspend fun findSeriesByTitle(title: String): CatalogItem? {
        val text = title.trim()
        if (text.length < 2) return null
        val wanted = RegionalPremieres.normalizedTitle(text)
        if (wanted.isEmpty()) return null
        return runCatching {
            val body = get(
                "search/multi",
                mapOf("query" to text, "include_adult" to "false", "page" to "1"),
            )
            json.decodeFromString<TmdbPage<TmdbItemDto>>(body).results
                .filter { it.media_type == "tv" }
                .mapNotNull { it.toItem(MediaKind.Series) }
                .firstOrNull { series ->
                    RegionalPremieres.normalizedTitle(series.title) == wanted ||
                        RegionalPremieres.normalizedTitle(series.originalTitle.orEmpty()) == wanted
                }
        }.getOrNull()
    }

    /**
     * Het clearlogo (transparant titellogo) van een titel, zoals Apple's `ClearLogoService`: TMDB's
     * `/images` met de hoofdtaal, het Engels en taal-loze logo's, en dezelfde keuze (`HomeLogic
     * .chooseLogo`). Het antwoord wordt per titel onthouden, ook als er geen logo is.
     */
    suspend fun logoUrl(kind: MediaKind, id: Int, title: String = ""): String? {
        if (id <= 0) return null
        // Een eigen gekozen logo ("Artwork aanpassen") gaat vóór TMDB en hoeft geen netwerk.
        ArtworkOverrides.clearLogoUrl(kind, id)?.let { return it }
        if (token.isBlank()) return null
        // Taalvoorkeur en terugval uit Instellingen > Metadata > Artwork (Apple: `ArtworkSettings`).
        val primary = ArtworkOverrides.logoLanguage.code
        val fallback = ArtworkOverrides.logoFallbackLanguage.code
        // De titel bepaalt of een liggend lockup-logo nodig is ("Dexter: Resurrection"); hij hoort
        // dus in de sleutel, anders deelt een ruwe titel ("tmdb:...") het antwoord met de echte.
        val key = "${kind.name}-$id-$primary-$fallback-${if (HomeLogic.hasSubtitle(title)) "wide" else "any"}"
        synchronized(logoCache) { logoCache[key] }?.let { return it.ifEmpty { null } }
        val path = if (kind == MediaKind.Movie) "movie/$id/images" else "tv/$id/images"
        val include = if (primary == fallback) "$primary,null" else "$primary,$fallback,null"
        // Eén herkansing: een hapering (of een korte 429) mag een titel niet voor de hele sessie
        // logo-loos maken. Een geslaagde opvraging zonder bruikbaar logo telt wel als antwoord.
        var found: String? = null
        var answered = false
        for (attempt in 0 until 2) {
            try {
                val body = get(path, mapOf("include_image_language" to include))
                val dto = json.decodeFromString<TmdbImagesDto>(body)
                val options = dto.logos.map { logo ->
                    LogoOption(
                        path = logo.file_path,
                        language = logo.iso_639_1?.trim()?.takeIf { it.isNotEmpty() },
                        voteAverage = logo.vote_average,
                        aspectRatio = logo.aspect_ratio,
                    )
                }
                found = HomeLogic.chooseLogo(options, primary, fallback, title)
                    ?.let { "https://image.tmdb.org/t/p/w500${it.path}" }
                answered = true
                break
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (attempt == 0) kotlinx.coroutines.delay(300)
            }
        }
        if (!answered) return null
        val resolved = found.orEmpty()
        synchronized(logoCache) { logoCache[key] = resolved }
        return resolved.ifEmpty { null }
    }

    /**
     * Eén titel bij zijn TMDB-id, met poster, achtergrond, omschrijving en cijfer. Gebruikt voor
     * titels uit een eigen lijst (MDBList-planken op Home) die zelf alleen een TMDB-id en naam
     * meeleveren; `null` als TMDB de titel niet (meer) kent.
     */
    /**
     * De beschikbare clearlogo's, posters en achtergronden van een titel, beste beoordeling eerst
     * (Apple: `ArtworkCandidateService.candidates` + `VeyraArtworkPickerView`). Hetzelfde beeld dient
     * voor "Achtergrond" en "Kaart".
     */
    suspend fun titleArtwork(kind: MediaKind, id: Int): TitleArtworkOptions? {
        if (id <= 0 || token.isBlank()) return null
        val path = if (kind == MediaKind.Movie) "movie/$id/images" else "tv/$id/images"
        return runCatching {
            // `get` zet standaard `language=nl-NL`, maar TMDB's `/images` gebruikt die parameter
            // als filter: dan blijven alleen Nederlandse beelden over en is de keuzelijst bij
            // bijna elke titel leeg. Apple's `ArtworkCandidateService` vraagt `/images` zonder
            // taal, zodat alle posters, achtergronden en logo's als keuze verschijnen.
            val dto = json.decodeFromString<TmdbImagesDto>(get(path, emptyMap(), sendLanguage = false))
            fun files(images: List<Pair<String, Double>>): List<String> =
                images.sortedByDescending { it.second }
                    .map { it.first }
                    .filter { it.isNotBlank() }
                    .distinct()
            TitleArtworkOptions(
                logos = files(dto.logos.map { it.file_path to it.vote_average }),
                backdrops = files(dto.backdrops.map { it.file_path to it.vote_average }),
                posters = files(dto.posters.map { it.file_path to it.vote_average }),
            )
        }.getOrNull()
    }

    /**
     * De tekstloze poster van een titel (Apple: `VeyraTextlessPoster`): TMDB's taal-loze posters
     * (`include_image_language=null`), gekozen met dezelfde vorm- en stemregels als Kronix.
     * `null` als TMDB er geen heeft; dan blijft de gewone poster staan.
     */
    suspend fun textlessPosterPath(kind: MediaKind, id: Int): String? {
        val dto = textlessImages(kind, id) ?: return null
        return TextlessArtworkRules.bestPosterPath(dto.posters.map { it.toTextless() })
    }

    /**
     * De tekstloze achtergrond van een titel (Apple: `VeyraTMDBArtwork.bestTextlessBackdrop`):
     * alleen een brede, beeldloze plaat zonder titel erop. `null` als TMDB er geen heeft; liever
     * geen beeld dan de titel twee keer (het clearlogo of de titel staat al onder de kaart).
     */
    suspend fun textlessBackdropPath(kind: MediaKind, id: Int): String? {
        val dto = textlessImages(kind, id) ?: return null
        return TextlessArtworkRules.bestBackdropPath(dto.backdrops.map { it.toTextless() })
    }

    /** Eén `/images`-vraag per titel voor beide soorten; een hapering wordt niet onthouden. */
    private suspend fun textlessImages(kind: MediaKind, id: Int): TmdbImagesDto? {
        if (id <= 0 || token.isBlank()) return null
        val key = "${kind.name}-$id"
        synchronized(textlessImagesCache) { textlessImagesCache[key] }?.let { return it }
        val path = if (kind == MediaKind.Movie) "movie/$id/images" else "tv/$id/images"
        val dto = try {
            json.decodeFromString<TmdbImagesDto>(get(path, mapOf("include_image_language" to "null")))
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        }
        synchronized(textlessImagesCache) { textlessImagesCache[key] = dto }
        return dto
    }

    suspend fun details(kind: MediaKind, id: Int): CatalogItem? {
        if (id <= 0) return null
        val path = if (kind == MediaKind.Movie) "movie/$id" else "tv/$id"
        return runCatching {
            json.decodeFromString<TmdbItemDto>(get(path, emptyMap())).toItem(kind)?.copy(id = id)
        }.getOrNull()
    }

    suspend fun search(query: String): List<CatalogItem> {
        val text = query.trim()
        if (text.length < 2) return emptyList()
        return requestPage(
            "search/multi",
            mapOf("query" to text, "include_adult" to "false", "page" to "1"),
        ).mapNotNull { it.toItem() }
    }

    /**
     * Eén pagina van TMDB's `search/multi`, met paginanummer en totaal, zoals Apple's
     * `VeyraSearchService.page`: het zoekraster vraagt de volgende pagina pas als je onderaan komt.
     */
    suspend fun searchPage(query: String, page: Int = 1): CatalogPageResult {
        val text = query.trim()
        if (text.length < 2) return CatalogPageResult(emptyList(), page, page)
        val body = get(
            "search/multi",
            mapOf("query" to text, "include_adult" to "false", "page" to page.toString()),
        )
        val dto = json.decodeFromString<TmdbPage<TmdbItemDto>>(body)
        val plan = SearchRanking.plan(text)
        val parsed = dto.results.mapNotNull { raw -> raw.toItem()?.let { raw to it } }
        // Apple's `VeyraSearchService.people`: een persoon is alleen het onderwerp als de bekendste
        // passende persoon populairder is dan de bekendste passende titel ("tom hanks" wel,
        // "matrix" niet, ook al heet er iemand zo).
        val bestTitlePopularity = parsed
            .filter { (_, catalog) ->
                SearchRanking.tier(
                    SearchRanking.Candidate(position = 0, title = catalog.title, originalTitle = catalog.originalTitle),
                    plan,
                ) < 4
            }
            .maxOfOrNull { (raw, _) -> raw.popularity ?: 0.0 } ?: 0.0
        val personCandidates = dto.results
            .filter { it.media_type == "person" && it.id > 0 && it.adult != true && it.profile_path != null }
            .mapNotNull { item ->
                val name = item.name?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                SearchPeople.PersonCandidate(
                    id = item.id,
                    name = name,
                    popularity = item.popularity ?: 0.0,
                    profileUrl = TmdbImages.url(item.profile_path, 185),
                    knownForTitles = item.known_for.mapNotNull { it.title ?: it.name }.filter { it.isNotBlank() },
                )
            }
        val selection = SearchPeople.select(personCandidates, plan, bestTitlePopularity)
        val textItems = parsed.map { it.second }
        // Zoeken zoals Vraag Veyra (Apple: `VeyraSearchService.discovery`, W1499): een zin als
        // "zweedse misdaadserie uit de jaren 90" gaat naar de catalogus met filters. Een echte
        // titel ("The Dark Knight", "Family Guy", "Civil War") blijft een gewone titelzoekopdracht.
        val intent = SearchCommand.intent(text)
        if (SearchCommand.isCommand(text) && SearchCommand.strongTitle(textItems, text, intent) == null) {
            val found = runCatching { SearchCommand.items(this, intent) }.getOrDefault(emptyList())
            val merged = (found + textItems).distinctBy { SearchRanking.dedupeKey(it.title, it.year?.toIntOrNull()) }
            return CatalogPageResult(
                items = merged,
                page = 1,
                totalPages = 1,
                people = selection.people,
                isAboutPerson = selection.isAboutPerson,
                fromCommand = true,
            )
        }
        return CatalogPageResult(
            items = textItems,
            page = dto.page.takeIf { it > 0 } ?: page,
            totalPages = dto.total_pages.takeIf { it > 0 } ?: page,
            people = selection.people,
            isAboutPerson = selection.isAboutPerson,
        )
    }

    /**
     * De officiële filmreeks waar een film bij hoort (bijv. Alien → Alien Collection), met alle films
     * op releasedatum. `null` als de film in geen reeks zit of de reeks niet bestaat.
     */
    suspend fun filmCollectionForMovie(movieId: Int): FilmCollection? {
        val body = get("movie/$movieId", emptyMap())
        val ref = json.decodeFromString<TmdbMovieDetailsDto>(body).belongs_to_collection ?: return null
        if (ref.id <= 0) return null
        return collection(ref.id)
    }

    /** Eén officiële TMDB-filmreeks (`/collection/{id}`), dezelfde vorm als Apple's `VeyraOfficialCollection`. */
    suspend fun collection(collectionId: Int): FilmCollection? {
        val body = get("collection/$collectionId", emptyMap())
        val dto = json.decodeFromString<TmdbCollectionDto>(body)
        if (dto.id <= 0 || dto.name.isBlank()) return null
        return FilmCollection(
            id = dto.id,
            name = dto.name.trim(),
            overview = dto.overview.orEmpty().trim(),
            posterUrl = TmdbImages.url(dto.poster_path, 500),
            backdropUrl = TmdbImages.url(dto.backdrop_path, 1280),
            items = dto.parts.mapNotNull { it.toItem(MediaKind.Movie) }.sortedWith(
                compareBy<CatalogItem> { it.year == null }.thenBy { it.year ?: "" },
            ),
        )
    }

    /** Zoek officiële filmreeksen op naam ("Alien", "James Bond") om ze als eigen collectie te bewaren. */
    suspend fun searchCollections(query: String): List<TmdbCollectionSummary> {
        val text = query.trim()
        if (text.length < 2) return emptyList()
        val body = get("search/collection", mapOf("query" to text, "page" to "1"))
        return json.decodeFromString<TmdbCollectionSearchDto>(body).results
            .filter { it.id > 0 && it.name.isNotBlank() }
            .distinctBy { it.id }
    }

    /**
     * De filmreeks van een serie (Apple: `VeyraFranchiseService.matchedCollection(forSeriesTitle:)`):
     * koppelt via het deel vóór de dubbele punt van de titel ("Star Wars: ..." → "Star Wars"), zoekt
     * in het Engels naar precies één reeks die exact "<naam> Collection" heet, en haalt de reeks
     * daarna in de app-taal op. `null` als de titel geen dubbele punt heeft of er niets exact past.
     */
    suspend fun franchiseForSeries(seriesTitle: String): FilmCollection? {
        val pieces = seriesTitle.split(":", limit = 2)
        if (pieces.size != 2) return null
        val prefix = pieces[0].trim()
        if (prefix.length < 3) return null
        val results = runCatching {
            // Zoeken in het Engels: TMDB vertaalt de suffix van de collectienaam ("Star Wars
            // Collectie", "Saga Spider-Man"), waardoor de vaste "<naam> Collection"-controle in
            // de eigen taal nooit zou kloppen (zelfde reden als in Apple's service).
            val body = get("search/collection", mapOf("query" to prefix, "page" to "1", "language" to "en-US"))
            json.decodeFromString<TmdbCollectionSearchDto>(body).results
        }.getOrNull().orEmpty()
        val want = franchiseNormalized(prefix) + " collection"
        val exact = results.filter { it.id > 0 && franchiseNormalized(it.name) == want }
        if (exact.size != 1) return null
        return collection(exact[0].id)
    }

    /** Apple's `VeyraFranchiseService.normalized`: kleine letters, zonder diakritische tekens, alleen cijfers en letters. */
    private fun franchiseNormalized(text: String): String {
        val folded = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.US)
        val words = folded.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
        return words.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    }

    /** Wat TMDB aanbeveelt bij een film of serie ("Omdat je X keek", Apple: `VeyraRecommendationService`). */
    suspend fun recommendations(kind: MediaKind, id: Int): List<CatalogItem> {
        if (id <= 0) return emptyList()
        val path = if (kind == MediaKind.Movie) "movie/$id/recommendations" else "tv/$id/recommendations"
        return requestPage(path).mapNotNull { it.toItem(kind) }.languageFiltered()
    }

    /**
     * De catalogus met filters, zoals Apple's en Google TV's `discover`: "Vraag Veyra" en "Verras me"
     * geven hier genres, stemmingen, landen, jaren en een lengte aan TMDB mee.
     */
    suspend fun discover(kind: MediaKind, params: Map<String, String>, page: Int = 1): List<CatalogItem> {
        val path = if (kind == MediaKind.Movie) "discover/movie" else "discover/tv"
        return requestPage(path, params + ("page" to page.toString())).mapNotNull { it.toItem(kind) }.languageFiltered()
    }

    /**
     * Een eigen plank uit de plankenbibliotheek: `/3/discover` met de filters van [query], over
     * [query]'s aantal pagina's (Apple: `TMDBClient.discoverShelf(kind:query:)`, Google TV:
     * `TmdbClient.discoverShelf`). Faalt een latere pagina, dan blijven de eerdere titels staan.
     */
    suspend fun discoverShelf(kind: String, query: TmdbDiscoverQuery): List<CatalogItem> {
        val series = kind == "Series"
        val media = if (series) MediaKind.Series else MediaKind.Movie
        val params = buildMap {
            if (query.sortBy.isNotBlank()) put("sort_by", query.sortBy)
            query.voteCountGte?.let { put("vote_count.gte", it.toString()) }
            query.voteAverageGte?.let { put("vote_average.gte", it.toString()) }
            query.originalLanguage?.takeIf { it.isNotBlank() }?.let { put("with_original_language", it) }
            query.genres?.takeIf { it.isNotEmpty() }?.let { put("with_genres", it.joinToString("|")) }
            query.excludeGenres?.takeIf { it.isNotEmpty() }?.let { put("without_genres", it.joinToString("|")) }
            query.companies?.takeIf { it.isNotEmpty() }?.let { put("with_companies", it.joinToString("|")) }
            if (!series) query.crew?.takeIf { it.isNotEmpty() }?.let { put("with_crew", it.joinToString("|")) }
            query.networks?.takeIf { it.isNotEmpty() }?.let { put("with_networks", it.joinToString("|")) }
            query.keywords?.takeIf { it.isNotEmpty() }?.let { put("with_keywords", it.joinToString("|")) }
            query.watchProviderIDs?.takeIf { it.isNotEmpty() }?.let { put("with_watch_providers", it.joinToString("|")) }
            query.watchRegion?.takeIf { it.isNotBlank() }?.let { put("watch_region", it) }
            val fromKey = if (series) "first_air_date.gte" else "primary_release_date.gte"
            val toKey = if (series) "first_air_date.lte" else "primary_release_date.lte"
            query.yearFrom?.let { put(fromKey, "$it-01-01") }
            query.yearTo?.let { put(toKey, "$it-12-31") }
        }
        val pages = (query.pages ?: 2).coerceIn(1, 5)
        val collected = mutableListOf<CatalogItem>()
        val seen = mutableSetOf<String>()
        for (page in 1..pages) {
            val items = try {
                discover(media, params, page)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                break
            }
            val fresh = items.filter { seen.add("${it.kind}:${it.id}") }
            collected += fresh
            if (items.isEmpty()) break
        }
        return collected
    }

    /**
     * Eén pagina uit de catalogus met het bijbehorende paginanummer en totaal, zoals Apple's
     * `VeyraCatalogFeed`: `discover` met filters of het `trending`-eindpunt. De query komt uit
     * `CatalogFeed.query`.
     */
    suspend fun catalogPage(
        kind: MediaKind,
        path: String,
        params: Map<String, String>,
        page: Int,
    ): CatalogPageResult {
        val body = get(path, params + ("page" to page.toString()))
        val dto = json.decodeFromString<TmdbPage<TmdbItemDto>>(body)
        return CatalogPageResult(
            items = dto.results.mapNotNull { it.toItem(kind) }.languageFiltered(),
            page = dto.page.takeIf { it > 0 } ?: page,
            totalPages = dto.total_pages.takeIf { it > 0 } ?: page,
        )
    }

    /** De titels die lijken op deze titel ("zoals Dark"): TMDB's `similar`-lijst. */
    suspend fun similar(kind: MediaKind, id: Int): List<CatalogItem> {
        if (id <= 0) return emptyList()
        val path = if (kind == MediaKind.Movie) "movie/$id/similar" else "tv/$id/similar"
        return requestPage(path).mapNotNull { it.toItem(kind) }.languageFiltered()
    }

    /**
     * De cast en makers van een titel (Apple: `CastRow`/`CreditsService`): de eerste twintig
     * acteurs op volgorde, daarachter de regisseur(s) en, bij een serie, de bedenker. Zonder cast
     * of makers is het antwoord leeg.
     */
    suspend fun credits(kind: MediaKind, id: Int): List<CastPerson> {
        if (id <= 0) return emptyList()
        val path = if (kind == MediaKind.Movie) "movie/$id/credits" else "tv/$id/credits"
        return runCatching {
            val dto = json.decodeFromString<TmdbCreditsDto>(get(path, emptyMap()))
            val cast = dto.cast.sortedBy { it.order }
                .mapNotNull { m ->
                    val name = m.name?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    CastPerson(m.id, name, m.character?.trim()?.takeIf { it.isNotEmpty() }, TmdbImages.url(m.profile_path, 185))
                }
                .take(20)
            val castIds = cast.map { it.id }.toSet()
            val makers = dto.crew
                .filter { it.job == "Director" || it.job == "Creator" }
                .mapNotNull { m ->
                    val name = m.name?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    if (m.id in castIds) return@mapNotNull null
                    CastPerson(m.id, name, if (m.job == "Creator") "Bedenker" else "Regisseur", TmdbImages.url(m.profile_path, 185))
                }
            cast + makers
        }.getOrDefault(emptyList())
    }

    /** Kijker-recensies van TMDB (Apple: `ReviewsSection`/`MetadataReviewsService`). */
    suspend fun reviews(kind: MediaKind, id: Int): List<Review> {
        if (id <= 0) return emptyList()
        val path = if (kind == MediaKind.Movie) "movie/$id/reviews" else "tv/$id/reviews"
        return runCatching {
            // Reviews zijn bij TMDB Engelstalig; met `language=nl-NL` filtert TMDB ze praktisch
            // allemaal weg en bleef de sectie leeg. Apple vraagt ze daarom altijd in het Engels op.
            val dto = json.decodeFromString<TmdbReviewsDto>(get(path, mapOf("language" to "en-US")))
            dto.results.mapNotNull { r ->
                val content = Review.plainText(r.content)
                if (content.isBlank()) return@mapNotNull null
                val details = r.author_details
                val name = details?.name?.trim()?.takeIf { it.isNotEmpty() }
                Review(
                    author = name ?: r.author?.trim()?.takeIf { it.isNotEmpty() } ?: "Kijker",
                    content = content,
                    rating = details?.rating?.takeIf { it in 0.0..10.0 },
                    avatarUrl = details?.avatar_path?.trim()?.takeIf { it.isNotEmpty() }?.let { p ->
                        if (p.startsWith("/http")) p.removePrefix("/") else TmdbImages.url(p, 185)
                    },
                )
            }
        }.getOrDefault(emptyList())
    }


    /**
     * Persoon voor de persoonspagina (Apple: `PersonService.details`). Zonder Nederlandse biografie
     * valt hij terug op de Engelse, want TMDB vertaalt die niet voor iedereen.
     */
    suspend fun personDetails(id: Int): PersonDetails? {
        if (id <= 0) return null
        val path = "person/$id"
        fun parse(body: String): PersonDetails? = runCatching {
            val dto = json.decodeFromString<TmdbPersonDetailsDto>(body)
            val name = dto.name?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            PersonDetails(
                id = dto.id.takeIf { it > 0 } ?: id,
                name = name,
                biography = dto.biography?.trim()?.takeIf { it.isNotEmpty() },
                profileUrl = TmdbImages.url(dto.profile_path, 632),
                birthday = dto.birthday?.trim()?.takeIf { it.isNotEmpty() },
                deathday = dto.deathday?.trim()?.takeIf { it.isNotEmpty() },
                placeOfBirth = dto.place_of_birth?.trim()?.takeIf { it.isNotEmpty() },
                knownForDepartment = dto.known_for_department?.trim()?.takeIf { it.isNotEmpty() },
            )
        }.getOrNull()
        val localized = runCatching { parse(get(path, emptyMap())) }.getOrNull()
        if (localized?.biography != null) return localized
        val english = runCatching { parse(get(path, mapOf("language" to "en-US"))) }.getOrNull()
        return when {
            localized == null -> english
            english == null -> localized
            else -> localized.copy(
                biography = english.biography,
                profileUrl = localized.profileUrl ?: english.profileUrl,
                birthday = localized.birthday ?: english.birthday,
                deathday = localized.deathday ?: english.deathday,
                placeOfBirth = localized.placeOfBirth ?: english.placeOfBirth,
                knownForDepartment = localized.knownForDepartment ?: english.knownForDepartment,
            )
        }
    }

    /**
     * De volledige filmografie van een persoon (Apple: `PersonService.combinedCredits`): cast gaat
     * vóór crew op titel-id + soort (één titel kan twee keer voorkomen), nieuwste datum eerst.
     */
    suspend fun personCredits(id: Int): List<PersonCredit> {
        if (id <= 0) return emptyList()
        return runCatching {
            val dto = json.decodeFromString<TmdbCombinedCreditsDto>(get("person/$id/combined_credits", emptyMap()))
            val seen = HashSet<String>()
            val merged = ArrayList<PersonCredit>()
            for (credit in (dto.cast + dto.crew).mapNotNull { it.toCredit() }) {
                val key = "${if (credit.isMovie) "movie" else "tv"}-${credit.id}"
                if (seen.add(key)) merged.add(credit)
            }
            merged.sortedByDescending { it.date.orEmpty() }
        }.getOrDefault(emptyList())
    }

    /** Het TMDB-nummer van een acteur, regisseur of maker, voor "een film met Tom Hanks". */
    suspend fun searchPersonId(name: String): Int? {
        val text = name.trim()
        if (text.length < 2) return null
        val body = get("search/person", mapOf("query" to text, "include_adult" to "false", "page" to "1"))
        return json.decodeFromString<TmdbPersonSearchDto>(body).results.firstOrNull { it.id > 0 }?.id
    }

    /** De IMDb-id van een titel, voor lijsten die op IMDb nummeren; `null` als TMDB er geen heeft. */
    suspend fun imdbId(kind: MediaKind, id: Int): String? {
        if (id <= 0) return null
        val path = if (kind == MediaKind.Movie) "movie/$id/external_ids" else "tv/$id/external_ids"
        return runCatching {
            json.decodeFromString<TmdbExternalIdsDto>(get(path, emptyMap())).imdb_id?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    /** De eerstvolgende aflevering van een serie, voor "Komt eraan" in Veyra Now (Apple: `VeyraNowReminders`). */
    suspend fun seriesAiring(id: Int): SeriesAiring? {
        if (id <= 0) return null
        val dto = json.decodeFromString<TmdbTitleDetailsDto>(get("tv/$id", emptyMap()))
        val name = (dto.name ?: dto.title)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return SeriesAiring(
            id = dto.id.takeIf { it > 0 } ?: id,
            title = name,
            status = dto.status?.trim()?.takeIf { it.isNotEmpty() },
            nextEpisode = dto.next_episode_to_air?.toUpcoming(),
            lastEpisode = dto.last_episode_to_air?.toUpcoming(),
        )
    }

    /**
     * De seizoenen van een serie (Apple: `SeriesService.seriesDetails`), voor de seizoenkaarten op de
     * seriepagina. Specials (seizoen 0) horen erbij; de kaartrij toont ze vooraan, net als Apple en Kronix.
     */
    suspend fun seriesSeasons(seriesId: Int): List<SeriesSeason> {
        if (seriesId <= 0) return emptyList()
        val body = get("tv/$seriesId", emptyMap())
        val dto = json.decodeFromString<TmdbSeriesDetailsDto>(body)
        return dto.seasons
            .filter { it.episode_count > 0 }
            .sortedBy { it.season_number }
            .map { season ->
                SeriesSeason(
                    number = season.season_number,
                    name = season.name?.trim()?.takeIf { it.isNotEmpty() }
                        ?: if (season.season_number > 0) "Seizoen ${season.season_number}" else "Specials",
                    episodeCount = season.episode_count,
                    posterUrl = TmdbImages.url(season.poster_path, 342),
                    airDate = season.air_date?.trim()?.takeIf { it.isNotEmpty() },
                )
            }
    }

    /** De afleveringen van één seizoen (Apple: `SeriesService.season`), op afleveringsnummer. */
    suspend fun seasonEpisodes(seriesId: Int, seasonNumber: Int): List<SeriesEpisode> {
        if (seriesId <= 0) return emptyList()
        val body = get("tv/$seriesId/season/$seasonNumber", emptyMap())
        val dto = json.decodeFromString<TmdbSeasonEpisodesDto>(body)
        return dto.episodes
            .sortedBy { it.episode_number }
            .map { episode ->
                SeriesEpisode(
                    id = episode.id,
                    season = episode.season_number.takeIf { it > 0 || seasonNumber == 0 } ?: seasonNumber,
                    number = episode.episode_number,
                    name = episode.name?.trim().orEmpty(),
                    overview = episode.overview?.trim().orEmpty(),
                    airDate = episode.air_date?.trim()?.takeIf { it.isNotEmpty() },
                    stillUrl = TmdbImages.url(episode.still_path, 780),
                    runtime = episode.runtime?.takeIf { it > 0 },
                    rating = episode.vote_average?.takeIf { it > 0.0 },
                )
            }
    }

    /**
     * De afleveringsvolgorden die TMDB voor een serie aanbiedt (`/3/tv/{id}/episode_groups`; Apple:
     * `SeriesService.episodeGroups`). Lege lijst als er geen groepen zijn of de aanvraag faalt.
     */
    suspend fun episodeGroups(seriesId: Int): List<EpisodeGroup> {
        if (seriesId <= 0) return emptyList()
        val body = get("tv/$seriesId/episode_groups", emptyMap())
        return runCatching {
            json.decodeFromString<EpisodeGroupListDto>(body).results.sortedBy { it.order }
        }.getOrDefault(emptyList())
    }

    /**
     * De inhoud van één episode group (`/3/tv/episode_group/{id}`; Apple: `SeriesService.episodeGroup`).
     * Ontbreken titel of omschrijving in de catalogustaal, dan vult een Engelse aanvraag ze aan.
     */
    suspend fun episodeGroup(groupId: String): EpisodeGroupDetails? {
        if (groupId.isBlank()) return null
        val body = get("episode_group/$groupId", emptyMap())
        val details = runCatching { json.decodeFromString<EpisodeGroupDetails>(body) }.getOrNull() ?: return null
        val needFallback = details.groups.any { group ->
            group.episodes.any { it.name.isNullOrBlank() || it.overview.isNullOrBlank() }
        }
        if (!needFallback) return details
        val english = runCatching {
            json.decodeFromString<EpisodeGroupDetails>(
                get("episode_group/$groupId", mapOf("language" to "en-US"), sendLanguage = false),
            )
        }.getOrNull() ?: return details
        val englishById = english.groups.flatMap { it.episodes }.associateBy { it.id }
        return details.copy(
            groups = details.groups.map { group ->
                group.copy(
                    episodes = group.episodes.map { entry ->
                        val fill = englishById[entry.id]
                        entry.copy(
                            name = entry.name?.takeIf { it.isNotBlank() } ?: fill?.name,
                            overview = entry.overview?.takeIf { it.isNotBlank() } ?: fill?.overview,
                        )
                    },
                )
            },
        )
    }

    /** Films die de komende weken in de bioscoop uitkomen (per regio), voor "Binnenkort". */
    suspend fun upcomingMovies(page: Int = 1): List<CatalogItem> =
        requestPage("movie/upcoming", mapOf("page" to page.toString())).mapNotNull { it.toItem(MediaKind.Movie) }.languageFiltered()

    /** "nl-NL" → "NL": TMDB's watch_region verwacht een ISO 3166-1-code van twee letters. */
    val watchRegion: String
        get() = region.substringBefore('-').trim().uppercase().takeIf { it.length == 2 } ?: "NL"

    /**
     * Alle abonnementen en winkels in één land, op TMDB's `display_priority`
     * (Apple: `VeyraCatalogSource.regionalProviders`). De landkiezer in Instellingen geeft hier
     * ook een ánder land door dan je kijkregio, om diensten daaruit toe te voegen.
     */
    suspend fun regionalProviders(region: String = watchRegion): List<StreamingProvider> {
        val body = get(
            "watch/providers/movie",
            mapOf("language" to "en-US", "watch_region" to region),
        )
        return json.decodeFromString<TmdbWatchProviderPageDto>(body).results
            .sortedBy { it.display_priority ?: 999 }
            .mapNotNull { dto ->
                val id = dto.provider_id.takeIf { it > 0 } ?: return@mapNotNull null
                StreamingProvider(
                    id = id,
                    name = dto.provider_name.trim().ifEmpty { "Streamingdienst" },
                    logoUrl = TmdbImages.url(dto.logo_path, 154),
                )
            }
    }

    /**
     * De standaardlijst streamingdiensten zoals Apple's Now-pagina die bovenaan Home toont
     * (`VeyraCatalogSource.defaultStreamingEntries` in `VeyraBentoCatalog.swift`): eerst de vaste
     * merken in vaste volgorde (Netflix, Prime Video, Disney+, HBO Max, Apple TV, Paramount+, Hulu,
     * Peacock, Starz), daarna de overige abonnementen in je kijkregio op populariteit, zonder winkels
     * en dubbele "with ads"-varianten. Per merk wint de eerste id die in de regio bestaat; als een
     * merk hier niet te krijgen is, valt het weg. `region` is de TMDB-standaardregio (NL/BE/…).
     */
    suspend fun streamingProviders(region: String = watchRegion): List<StreamingProvider> {
        val all = regionalProviders(region)
        val result = LinkedHashMap<Int, StreamingProvider>()
        for (brand in STREAMING_BRAND_IDS) {
            val hit = brand.firstNotNullOfOrNull { id -> all.firstOrNull { it.id == id } } ?: continue
            if (hit.id !in result) result[hit.id] = hit
        }
        for (entry in all) {
            if (result.size >= STREAMING_LIMIT) break
            if (isExcludedProvider(entry.name)) continue
            if (entry.id !in result) result[entry.id] = entry
        }
        return result.values.toList()
    }

    /**
     * Aanbieders die je nog kunt toevoegen in een land; winkels vallen af
     * (Apple: `VeyraCatalogSource.selectableProviders(region:)`).
     */
    suspend fun selectableProviders(region: String): List<StreamingProvider> =
        regionalProviders(region).filter { !isExcludedProvider(it.name) }

    /**
     * Landen waaruit je diensten kunt kiezen (ISO 3166-1-code + lokale naam), gesorteerd op naam
     * (Apple: `availableProviderCountries` via TMDB's `/configuration/countries`). De landenlijst
     * verandert zelden: hij wordt per client onthouden.
     */
    suspend fun availableProviderCountries(): List<ProviderCountry> {
        countryCache?.let { return it }
        val body = get("configuration/countries", mapOf("language" to "en-US"))
        val countries = json.decodeFromString<List<TmdbCountryDto>>(body)
            .map { dto ->
                val code = dto.iso_3166_1.trim().uppercase()
                val localized = runCatching {
                    Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.forLanguageTag("nl-NL"))
                }.getOrNull()?.takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) }
                ProviderCountry(code = code, name = localized ?: dto.native_name.trim().ifEmpty { code })
            }
            .filter { it.code.length == 2 }
            .sortedBy { it.name.lowercase() }
        if (countries.isNotEmpty()) countryCache = countries
        return countries
    }

    private var countryCache: List<ProviderCountry>? = null

    /**
     * De overzichtspagina van één streamingdienst (Apple: `VeyraCatalogSource.discover` in
     * `VeyraBentoCatalog.swift`): films of series bij die dienst in de kijkregio (of het land
     * waaruit de dienst is toegevoegd), nieuwste eerst (of op populariteit als de datum-sortering
     * leeg blijft, want sommige regionale aanbieders geven daar niets voor), zonder titels zonder
     * poster, tot [PROVIDER_CATALOG_LIMIT] titels. Apple haalt 15 pagina's op (300 titels); hier
     * zijn het er [PROVIDER_CATALOG_PAGES] (100), parallel opgehaald.
     */
    suspend fun providerTitles(
        kind: MediaKind,
        providerId: Int,
        pages: Int = PROVIDER_CATALOG_PAGES,
        watchRegion: String? = null,
    ): List<CatalogItem> {
        val isMovie = kind == MediaKind.Movie
        val path = if (isMovie) "discover/movie" else "discover/tv"
        val today = LocalDate.now().toString()
        val regionCode = watchRegion?.trim()?.uppercase()?.takeIf { it.length == 2 } ?: this.watchRegion
        suspend fun fetch(sortBy: String): List<CatalogItem> {
            val dateKey = if (isMovie) "primary_release_date.lte" else "first_air_date.lte"
            val base = mapOf(
                "with_watch_providers" to providerId.toString(),
                "watch_region" to regionCode,
                "with_watch_monetization_types" to "flatrate|free|ads",
                "sort_by" to sortBy,
                dateKey to today,
                "include_adult" to "false",
            )
            val perPage = coroutineScope {
                (1..pages.coerceAtLeast(1)).map { page ->
                    async {
                        runCatching { requestPage(path, base + ("page" to page.toString())) }.getOrDefault(emptyList())
                    }
                }.awaitAll()
            }
            val result = ArrayList<CatalogItem>()
            val seen = HashSet<Int>()
            for (items in perPage) {
                for (dto in items) {
                    if (dto.poster_path.isNullOrBlank()) continue
                    if (!seen.add(dto.id)) continue
                    result += dto.toItem(kind) ?: continue
                }
                if (items.size < 20) break
            }
            return result
        }
        val newest = fetch(if (isMovie) "primary_release_date.desc" else "first_air_date.desc")
        val all = newest.ifEmpty { fetch("popularity.desc") }
        return all.languageFiltered().sortedByDescending { it.year.orEmpty() }.take(PROVIDER_CATALOG_LIMIT)
    }

    /** Winkels (kopen/huren) en dubbele varianten vallen af (Apple: `VeyraCatalogSource.isExcluded`). */
    private fun isExcludedProvider(name: String): Boolean {
        val lower = name.lowercase()
        return listOf("amazon video", "google play", "itunes", "youtube", "channel", "with ads", "microsoft store", "rakuten")
            .any { lower.contains(it) }
    }

    private suspend fun requestPage(path: String, query: Map<String, String> = emptyMap()): List<TmdbItemDto> {
        val params = if ("page" in query) query else query + ("page" to "1")
        val body = get(path, params)
        return json.decodeFromString<TmdbPage<TmdbItemDto>>(body).results
    }

    private suspend fun get(
        path: String,
        query: Map<String, String>,
        sendLanguage: Boolean = true,
    ): String = withContext(Dispatchers.IO) {
        if (token.isBlank()) throw CatalogFailure("Stel eerst de TMDB-toegang in bij Instellingen.")
        val builder = "https://api.themoviedb.org/3/$path".toHttpUrl().newBuilder()
        // Een aanroep mag de taal zelf meegeven (de reekszoeker doet dat in het Engels); dan geen dubbele parameter.
        // `/images` vraagt om geen taal (zie `titleArtwork`): daar filtert `language` de beelden.
        if (sendLanguage && language.isNotBlank() && "language" !in query) builder.addQueryParameter("language", language)
        if (region.isNotBlank() && path.startsWith("movie/") && "region" !in query) {
            builder.addQueryParameter("region", region)
        }
        query.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        val request = Request.Builder()
            .url(builder.build())
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = when (response.code) {
                    401, 403 -> "Controleer de TMDB-toegang in Instellingen."
                    429 -> "TMDB vraagt om even te wachten. Probeer het zo opnieuw."
                    else -> "De catalogus is tijdelijk niet beschikbaar (HTTP ${response.code})."
                }
                throw CatalogFailure(message)
            }
            body
        }
    }

    companion object {
        /** Apple's `VeyraCatalogSource.brands`: per merk de TMDB-provider-id's in voorrang. */
        private val STREAMING_BRAND_IDS: List<List<Int>> = listOf(
            listOf(8),
            listOf(9, 119),
            listOf(337, 122),
            listOf(1899),
            listOf(350),
            listOf(531),
            listOf(15),
            listOf(386, 387),
            listOf(99),
            listOf(524, 510, 520),
            listOf(43),
            listOf(34),
            listOf(526),
        )

        /** Apple's `VeyraCatalogSource.maxProviders`. */
        private const val STREAMING_LIMIT = 36

        /** Pagina's (20 titels elk) en maximum per soort op de overzichtspagina van een dienst. */
        const val PROVIDER_CATALOG_PAGES = 5
        const val PROVIDER_CATALOG_LIMIT = 100

        fun sharedHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }
}
