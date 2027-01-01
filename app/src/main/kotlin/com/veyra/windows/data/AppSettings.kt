package com.veyra.windows.data

import com.veyra.windows.data.artwork.ArtworkLanguage
import com.veyra.windows.data.artwork.ArtworkTitleDisplay
import com.veyra.windows.data.credential.SecretKeys
import com.veyra.windows.data.settings.RatingSource
import com.veyra.windows.data.credential.SecretVault
import com.veyra.windows.data.credential.SecretVaults
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/** Posterverrijking: bron van de badges op posters (Apple: `PosterEnrichmentMode`, standaard Better Posters). */
@Serializable
enum class PosterEnrichmentMode(val label: String) {
    Off("Uit"),
    BetterPosters("Better Posters"),
}

/**
 * Beoordelingsbron voor de posterbadge (Apple: `PosterRatingSource`). Eén bron per poster, los van
 * de meerkeuze-toggles voor de detailpagina (`RatingSource`). IMDb, Rotten Tomatoes, Metacritic,
 * Popcornmeter en Letterboxd komen uit MDBList; zonder waarde valt de badge terug op TMDB.
 */
@Serializable
enum class PosterRatingSource(val label: String) {
    IMDb("IMDb"),
    TMDB("TMDB"),
    Tomatometer("Rotten Tomatoes"),
    Metacritic("Metacritic"),
    Popcornmeter("Popcornmeter"),
    Letterboxd("Letterboxd"),
    ;

    /** Tekst op de posterbadge, met Nederlandse komma: "★ 7,4", "★ 85%", "★ 85", "★ 4,2/5". */
    fun badgeText(value: Double): String {
        val rounded = kotlin.math.round(value * 10).toInt()
        val decimal = "${rounded / 10},${kotlin.math.abs(rounded % 10)}"
        return when (this) {
            Tomatometer, Popcornmeter -> "★ ${kotlin.math.round(value).toInt()}%"
            Metacritic -> "★ ${kotlin.math.round(value).toInt()}"
            Letterboxd -> "★ $decimal/5"
            IMDb, TMDB -> "★ $decimal"
        }
    }
}

/** Tekstgrootte zoals Apple's `GeneralTextSize` (Instellingen > Algemeen). */
@Serializable
enum class AppTextSize(val label: String, val scale: Float) {
    Small("Klein", 0.88f),
    Default("Standaard", 1.0f),
    Medium("Middel", 1.12f),
    Large("Groot", 1.24f),
    ExtraLarge("Extra groot", 1.38f),
}

/** De taalfilter voor automatisch samengestelde cataloguslijsten (Apple: `TMDBCatalogLanguageFilter`). */
@Serializable
enum class CatalogLanguageFilter(val label: String) {
    DutchEnglish("Nederlands en Engels"),
    All("Alle talen"),
}

/**
 * "Kaartgrootte" onder Instellingen > Home (Apple: `VeyraNowCardSize`): hoe groot de brede
 * kaarten van Veyra Now op Home zijn. De groeifactor werkt op breedte en tekst; "Normaal" (115%)
 * is de maat waarin de kaarten gebouwd zijn.
 */
@Serializable
enum class HomeCardSize(val label: String, val growth: Int) {
    Small("Klein", 100),
    Normal("Normaal", 115),
    Large("Groot", 135);

    /** De vermenigvuldiger ten opzichte van de gebouwde maat (Normaal = 1.0). */
    val scale: Float get() = growth / 115f
}

/**
 * Stijl van de Home-hero (Apple: `HeroSpotlightStyle`): de kaartcarrousel met zichtbare buren, het
 * schermvullende beeld dat vanzelf wisselt, of één vaste schermvullende titel zonder carrousel.
 */
@Serializable
enum class HeroStyle(val label: String, val helpText: String) {
    Classic("Kaartcarrousel", "Afgeronde carrouselkaart die vanzelf wisselt."),
    Fullscreen("Schermvullend, wisselt", "Rand-tot-rand beeld dat vanzelf door de lijst wisselt."),
    FixedFullscreen("Vast schermvullend", "Eén vaste titel van rand tot rand, zonder carrousel.");

    val rotates: Boolean get() = this != FixedFullscreen
    val isCard: Boolean get() = this == Classic
}

/** Tijdnotatie in de hele app (Apple: `VeyraTimeFormat.Style`): zoals het apparaat, 24-uurs of 12-uurs. */
@Serializable
enum class TimeFormatStyle(val label: String) {
    System("Automatisch (apparaat)"),
    Clock24("24-uurs (18:30)"),
    Clock12("12-uurs (6:30 p.m.)"),
}

/**
 * Instellingen die nu al bestaan. Volgt Apple's `GeneralSettings`/`DataSettings` op de punten die deze
 * reeksen nodig hebben: de TMDB-toegang, de taal/regio waarin de catalogus antwoordt, de tekstgrootte
 * en de meldingen. De TMDB-sleutel zelf staat niet in `settings.json` maar in [SecretVault]
 * (Windows Credential Manager); het veld in [AppSettings] is alleen de waarde in het geheugen.
 */
@Serializable
data class AppSettings(
    val tmdbReadAccessToken: String = "",
    val language: String = "nl-NL",
    val region: String = "NL",
    val textSize: AppTextSize = AppTextSize.Default,
    val notificationsEnabled: Boolean = true,
    val notifyReminders: Boolean = true,
    /** "Melden als een gevolgd programma begint" (Apple: `programmeAlertsOn`, standaard aan): de balk in de app. */
    val programmeAlerts: Boolean = true,
    /** De openingsanimatie bij een koude start (Apple: `general.startupAnimation`, standaard aan). */
    val startupAnimation: Boolean = true,
    /** "Verder kijken tonen" op Home (Apple: `showContinueWatchingKey`, standaard aan). */
    val showContinueWatching: Boolean = true,
    /** Hoeveel tegels "Verder kijken" op Home toont (Apple: `continueWatchingLimitKey`, standaard 20). */
    val continueWatchingLimit: Int = 20,
    /** "Binnenkort tonen" op Home (Apple: `showUpcomingKey`, standaard aan). */
    val showUpcoming: Boolean = true,
    /**
     * "Hero tonen op Home" (Apple: `VeyraHomeHeroMetrics.showHeroKey`): de grote carrousel bovenaan
     * Home. Op Windows standaard aan, zoals Stijn eerder vroeg (W1144); uit begint Home meteen bij de
     * kop en de rijen.
     */
    val showHeroOnHome: Boolean = true,
    /** Hero > "Op je smaak" (Apple: `HeroSpotlightSettings.usesTaste`, standaard aan): elke derde titel uit je smaak. */
    val heroUsesTaste: Boolean = true,
    /** Hero > "Alleen onbekeken" (Apple: `HeroSpotlightSettings.unwatchedOnly`, standaard uit): verbergt wat je al bekeek. */
    val heroUnwatchedOnly: Boolean = false,
    /** Hero > stijl (Apple: `HeroSpotlightStyle`), standaard schermvullend wisselend. */
    val heroStyle: HeroStyle = HeroStyle.Fullscreen,
    /** Hero > Bronnen (Apple: `HeroSpotlightSettings.primarySource` / `secondarySource`), als `filmsoort:lijst`. */
    val heroPrimarySource: String = HeroSourceDefaults.primary.storageKey,
    /** Leeg betekent "Uit": alleen de eerste bron. */
    val heroSecondarySource: String = HeroSourceDefaults.secondary.storageKey,
    /** "Kaartgrootte" van de brede Veyra Now-kaarten op Home (Apple: `VeyraNowCardSize.storageKey`). */
    val homeCardSize: HomeCardSize = HomeCardSize.Normal,
    /** Instellingen > Home > Veyra Now > Kaarten: "Nieuw uitgebracht tonen" (Apple: `showReleases`). */
    val showNowReleases: Boolean = true,
    /** "Aanbevelingen op basis van je kijkgeschiedenis" (Apple: `showTaste`). */
    val showNowTaste: Boolean = true,
    /**
     * Zelf gekozen genres van "Leer Veyra kennen" (Apple: `VeyraTasteChoices`, maximaal vijf TMDB-
     * slugs). Leeg = nog geen keuze.
     */
    val tasteGenres: List<String> = emptyList(),
    /**
     * "Verkennen" (Apple: `VeyraNowSettings.exploration`): 0 = vertrouwd, 1 = gebalanceerd (standaard),
     * 2 = verrassend. Scherpt de genregewichten van "Verras me" aan of vlakt ze af.
     */
    val exploration: Int = 1,
    /** "Sport en jouw teams" (Apple: `showSport`). */
    val showNowSport: Boolean = true,
    /** "Nieuw op je zenders" (Apple: `showNewOnChannels`, dekt beide zenderrijen). */
    val showNowNewOnChannels: Boolean = true,
    /** "Volgende uit je rij als kaart tonen" (Apple: `showQueue`): de rij "Mijn rij" op Home. */
    val showNowQueue: Boolean = true,
    /**
     * "Mijn avond stopt rond" (Apple: `VeyraNowSettings.bedtimeMinutes`): `null` = automatisch
     * (leren uit je kijkgedrag), `0` = geen grens, anders minuten na middernacht (1320 = 22:00 t/m
     * 1500 = 01:00). Begrenst hoeveel kijktijd er voor de aanbevelingen over is.
     */
    val bedtimeMinutes: Int? = null,
    /** "Meer uit mijn regio" (Apple: `VeyraNowSettings.regional`, standaard aan): nieuwe titels uit je land tussen de aanbevelingen. */
    val regional: Boolean = true,
    /** "Mijn regio" (Apple: `VeyraNowSettings.regionCountry`): ISO-landcode, `null` = automatisch (land van het toestel). */
    val regionCountry: String? = null,
    /** "Niet interessant" (Apple: `VeyraNowSettings.dismissedIDs`): titels die je van Home wegtikte, als titelsleutel ("tmdb:movie:603"). */
    val nowDismissedIds: List<String> = emptyList(),
    /** "Vandaag niet" (Apple: `VeyraNowSettings.snoozedUntil`): titelsleutel naar epoch-ms waarop de titel terugkomt (begin van morgen). */
    val nowSnoozedUntil: Map<String, Long> = emptyMap(),
    /** "Kijkgeheugen gebruiken" (Apple: `VeyraNowSettings.memoryOn`, standaard aan): uit laat Home het kijkgeheugen negeren; de bewaarde titels blijven staan. */
    val useWatchMemory: Boolean = true,
    /**
     * "Exacte uitzendtijden via TVmaze" (Apple: `VeyraNowSettings.exactAirTimes`, standaard aan):
     * waar Trakt alleen middernacht UTC als plaatsvervanger geeft, haalt Windows het echte uur bij TVmaze.
     */
    val exactAirTimes: Boolean = true,
    /** "Technische afspeelmetingen bijhouden" (Apple: `VeyraTechnicalEvents.optInKey`, standaard uit): legt per afspeelbeurt getallen vast op dit apparaat. */
    val technicalMeasurements: Boolean = false,
    /**
     * "Metingen delen met Veyra": stuurt elke minuut hoe de app zelf loopt naar Cortex en, met Kronix gekoppeld, hoe snel zoeken en
     * afspelen gaan. Op Windows standaard aan (keuze van Stijn, 30 december 2026). Los van [technicalMeasurements]: de lijst die de
     * kijker zelf kan bekijken blijft op deze pc.
     */
    val measurementSharing: Boolean = true,
    /** "Logregels meesturen" (Apple: `VeyraTechnicalEvents.logSharingKey`, standaard aan zodra er gedeeld wordt). */
    val measurementLogLines: Boolean = true,
    /**
     * "Nieuw in je gekozen series" (Apple: `VeyraNewVODSeriesRule.chosenKey`): de IPTV-seriecategorieën
     * waarvan je nieuwe toegevoegde series op Home wilt zien, als `providerId:categoryId`.
     */
    val chosenIptvSeriesCategories: List<String> = emptyList(),
    /**
     * "Enkel favoriete zenders tonen" (Apple: `GeneralSettingsDefaults.liveFavoritesOnlyKey`):
     * de TV-gids op Home toont dan alleen je favoriete zenders. Zonder favorieten blijft de rij weg.
     */
    val liveFavoritesOnly: Boolean = false,
    /** "Achtergrondgloed" (Apple: `VeyraEffects.backgroundGlowKey`, standaard aan): uit = egaal donkere achtergrond. */
    val backgroundGlow: Boolean = true,
    /** "Avondlicht" (Apple: `VeyraEffects.timeOfDayKey`, standaard aan): uit = gloed altijd op de avondtint (20:00). */
    val eveningLight: Boolean = true,
    /** Posterverrijking (Apple: `PosterEnrichmentDefaults.modeKey`, standaard Better Posters). */
    val posterEnrichmentMode: PosterEnrichmentMode = PosterEnrichmentMode.BetterPosters,
    /** Genre in de posterbadge (Apple: `showGenreKey`, standaard aan). */
    val posterShowGenre: Boolean = true,
    /** Beoordeling in de posterbadge (Apple: `showRatingKey`, standaard aan). */
    val posterShowRating: Boolean = true,
    /** Beoordelingsbron voor de posterbadge (Apple: `ratingSourceKey`, standaard TMDB). */
    val posterRatingSource: PosterRatingSource = PosterRatingSource.TMDB,
    /** "Leeftijdsclassificatie" (Apple: `posterEnrichment.showAgeRating`, standaard uit). */
    val posterShowAgeRating: Boolean = false,
    /** Trendlint bovenaan de poster: #N, Trending of Nieuw (Apple: `showTrendLabelsKey`, standaard aan). */
    val posterShowTrending: Boolean = true,
    /** Digitaal-verschenen-teken bij films (Apple: `showDigitalReleaseKey`, standaard aan). */
    val posterShowDigitalRelease: Boolean = true,
    /** "Clearlogo verbergen" (Apple: `ArtworkClearLogo.hideKey`, standaard uit): overal de titeltekst. */
    val hideClearLogo: Boolean = false,
    /** "Titelweergave" (Apple: `ArtworkSettings.titleDisplay`, standaard Automatisch). */
    val artworkTitleDisplay: ArtworkTitleDisplay = ArtworkTitleDisplay.Automatic,
    /** "Taalvoorkeur" voor clearlogo's (Apple: `ArtworkSettings.language`, standaard Nederlands). */
    val artworkLanguage: ArtworkLanguage = ArtworkLanguage.Dutch,
    /** "Fallbacktaal" voor clearlogo's (Apple: `ArtworkSettings.fallbackLanguage`, standaard Engels). */
    val artworkFallbackLanguage: ArtworkLanguage = ArtworkLanguage.English,
    /** "Logo's in wit tonen" (Apple: `VeyraStreamingLogoStyle.whiteKey`, standaard uit): streaminglogo's wit. */
    val streamingLogosWhite: Boolean = false,
    /** "Releasejaar tonen" (Apple: `GeneralSettingsDefaults.showReleaseYearKey`, standaard aan). */
    val showReleaseYear: Boolean = true,
    /** "Titel onder poster verbergen" (Apple: `hideTitlesUnderPostersKey`, standaard uit). */
    val hideTitlesUnderPosters: Boolean = false,
    /** "Resterende afleveringen verbergen" (Apple: `hideEpisodesRemainingKey`, standaard uit). */
    val hideEpisodesRemaining: Boolean = false,
    /** "Afleveringsspoilers verbergen" (Apple: `hideEpisodeSpoilersKey`, standaard uit). */
    val hideEpisodeSpoilers: Boolean = false,
    /** "Uitslag verbergen tot tik" (Apple: `hideScoreSpoilersKey`, standaard uit): stand vervaagt tot een tik. */
    val hideScoreSpoilers: Boolean = false,
    /** "Zender kiezen bij tik" (Apple: `general.chooseChannelOnTap`, standaard aan): bij sport eerst de zenderkeuze tonen. */
    val chooseChannelOnTap: Boolean = true,
    /** "Melding vóór het begin" in minuten (Apple: `reminderLeadMinutes`, 5/10/15/30, standaard 5 sinds 31 december 2026). */
    val reminderLeadMinutes: Int = 5,
    /** "Melden bij de aftrap van een wedstrijd van jouw team" (Apple: `matchStartAlerts`, standaard aan). */
    val matchStartAlerts: Boolean = true,
    /** "Melden bij de uitslag van een wedstrijd van jouw team" (Apple: `matchEndAlerts`, standaard aan). */
    val matchEndAlerts: Boolean = true,
    /** "Melding in de app bij belangrijke momenten" (Apple: `bannerAlerts`, standaard aan). */
    val nowBannerAlerts: Boolean = true,
    /** "Veyra Pulse-badges tonen" (Apple: `pulseBadgesKey`, standaard aan): icoon + tekst in een glazen pil. */
    val showPulseBadges: Boolean = true,
    /** "Recensies tonen" (Apple: `GeneralSettingsDefaults.showReviewsKey`, standaard aan). */
    val showReviews: Boolean = true,
    /** "Oorspronkelijke taal" (Apple: `TMDBCatalogLanguageFilter.key`, standaard Nederlands en Engels). */
    val catalogLanguageFilter: CatalogLanguageFilter = CatalogLanguageFilter.DutchEnglish,
    /** "Tijdnotatie" (Apple: `VeyraTimeFormat.key`, standaard zoals het apparaat). */
    val timeFormat: TimeFormatStyle = TimeFormatStyle.System,
    /** Zichtbare beoordelingsbronnen (Apple: Instellingen > Metadata > Ratings). */
    val shownRatings: Set<String> = RatingSource.allKeys,
    /** Eigen ratingsymbolen: JSON-lijst of https-link (Apple: `MetadataRatingIconCatalog.storageKey`). */
    val ratingIconsSource: String = "",
)

/**
 * Bewaart de instellingen als leesbare JSON naast de app-gegevens (`AppPaths.dataDir()`). Bewust geen
 * register of SharedPreferences: één bestand is op Windows te back-uppen en later door dezelfde
 * synchronisatie te nemen als Apple's iCloud-instellingen. De TMDB-sleutel gaat naar [vault]; oudere
 * bestanden met de sleutel er nog in worden bij het laden verhuisd.
 */
class SettingsStore(
    private val file: Path = AppPaths.dataDir().resolve("settings.json"),
    private val vault: SecretVault = SecretVaults.platform(file.toAbsolutePath().parent),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun load(): AppSettings {
        val parsed = runCatching {
            if (Files.exists(file)) json.decodeFromString<AppSettings>(Files.readString(file)) else AppSettings()
        }.getOrDefault(AppSettings())
        val stored = vault.get(SecretKeys.TMDB_TOKEN)?.takeIf { it.isNotBlank() }
        val legacy = parsed.tmdbReadAccessToken.takeIf { it.isNotBlank() }
        if (stored == null && legacy != null) {
            runCatching { vault.put(SecretKeys.TMDB_TOKEN, legacy) }
            runCatching { writeFile(parsed.copy(tmdbReadAccessToken = "")) }
            return parsed
        }
        return parsed.copy(tmdbReadAccessToken = stored.orEmpty())
    }

    fun save(settings: AppSettings) {
        val token = settings.tmdbReadAccessToken.trim()
        runCatching {
            if (token.isNotEmpty()) vault.put(SecretKeys.TMDB_TOKEN, token) else vault.delete(SecretKeys.TMDB_TOKEN)
        }
        writeFile(settings.copy(tmdbReadAccessToken = ""))
    }

    private fun writeFile(settings: AppSettings) {
        Files.createDirectories(file.parent)
        Files.writeString(file, json.encodeToString(settings))
    }

    val path: Path get() = file
}
