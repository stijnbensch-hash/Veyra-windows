package com.veyra.windows.data.settings

import java.text.Normalizer
import java.util.Locale

/**
 * De pagina's van Instellingen, in dezelfde indeling en met dezelfde namen als Apple's
 * `SettingsDestination` (iPhone, iPad en Mac). De laatste regels zijn Windows-eigen pagina's die
 * niet in Apple's menu staan maar wel bereikbaar blijven via zoeken.
 */
enum class SettingsPage(val title: String) {
    Kronix("Kronix"),
    Home("Home"),
    Shelves("Eigen planken"),
    General("Algemeen"),
    Metadata("Metadata"),
    Playback("Afspelen"),
    Subtitles("Ondertitels"),
    SourceAppearance("Bronverschijning"),
    Lighting("Verlichting"),
    MediaServers("Mediaservers"),
    Iptv("IPTV"),
    LiveTvSettings("Live TV instellingen"),
    Account("Account"),
    Privacy("Privé"),
    Data("Data"),
    Backup("Backup"),
    Podcasts("Podcasts"),
    Shortcuts("Sneltoetsen"),
    About("Over Veyra"),
    More("Meer"),
    Licenses("Licenties"),
    PrivacyPolicy("Privacybeleid"),
}

data class SettingsSearchEntry(
    val page: SettingsPage,
    val title: String,
)

/**
 * Zoeken in Instellingen, gelijk aan Apple's `VeyraSettingsSearch`: alle woorden van de zoekopdracht
 * moeten in de naam van de instelling of de naam van de pagina staan. Hoofdletters en accenten doen
 * niet mee. Een treffer opent die pagina.
 */
object SettingsSearch {
    private val entries: List<SettingsSearchEntry> = buildList {
        page(SettingsPage.Kronix, listOf("Kronix-koppeling", "Koppelen", "Koppel met Kronix", "Apparaten", "Synchroniseren", "Nu synchroniseren", "Verbinding verbreken"))
        page(
            SettingsPage.Home,
            listOf(
                "Indeling", "Alles", "Films en series", "Live-tv en sport", "Aanbevolen", "Trending",
                "Enkel favoriete zenders tonen", "Live-tv",
                "Menu & effecten", "Achtergrond", "Achtergrondgloed", "Avondlicht",
                "Gloed volgt het uur", "Egaal donkere achtergrond",
                "Standaardindeling herstellen", "Laatste wijziging ongedaan maken", "Blokken op Home",
                "Rij bewerken", "Tonen op", "Dagdeel", "Weekdag", "Nacht", "Ochtend", "Middag", "Avond",
                "Altijd tonen", "Planning",
                "Omhoog", "Omlaag", "Verder kijken tonen", "Aantal tegels", "Binnenkort tonen",
                "Veyra Pulse-badges tonen", "Pulse-badges", "Podcasts: verder luisteren", "Podcasts: nieuwe afleveringen",
                "Verder luisteren", "Nieuwe afleveringen", "Alles bekijken",
                "Kaartgrootte", "Klein", "Normaal", "Groot",
                "Nieuw uitgebracht tonen", "Aanbevelingen op basis van je kijkgeschiedenis",
                "Sport en jouw teams", "Nieuw op je zenders", "Nieuw in je gekozen series", "Nieuwe series uit IPTV",
                "Volgende uit je rij als kaart tonen", "Mijn rij", "Rij leegmaken", "Kijkgeheugen", "Kijkgeheugen gebruiken", "Kijkgeheugen wissen",
                "Verkennen", "Vertrouwd", "Gebalanceerd", "Verrassend",
                "Meer uit mijn regio", "Mijn regio", "Regio", "Automatisch (leer van mijn kijkgedrag)",
                "Weggetikt", "Niet interessant", "Vandaag niet", "Vandaag niet tonen", "Weggetikte items terugzetten",
                "Mijn avond stopt rond", "Avond", "Bedtijd", "Geen grens", "22:00", "23:00", "00:00", "01:00",
                "Je volgt", "Volglijst", "Dupliceren",
                "Hero tonen op Home", "Hero", "Hero-modus", "Bronnen", "Eerste bron", "Tweede bron", "Uit",
                "TMDB populair", "TMDB best beoordeeld", "TMDB trending (vandaag)", "TMDB trending (deze week)",
                "TMDB nu in de bioscoop", "TMDB nu op tv", "TMDB binnenkort", "Op je smaak", "Alleen onbekeken",
                "Lijsten bij Films & Series", "Herinneringen", "Sportmeldingen", "Ontdekkingen",
                "Kaartcarrousel", "Schermvullend, wisselt", "Vast schermvullend",
                "Verder met je collecties", "Omdat je dit keek", "Nieuwe films", "Nieuwe series",
                "Voor jou", "Jouw collecties", "Gedeeld met jou", "Gedeeld door vrienden", "Muziekvideo's", "Eigen planken",
                "IPTV films", "IPTV series",
                "Kijklijst", "Bewaarde titels",
                "Verborgen titels", "Weer tonen",
                "Streamingdiensten", "Streamingdiensten op Home", "Diensten in jouw regio toevoegen",
                "Standaardlijst herstellen", "Land", "Eigen logo", "Logo", "Volgorde", "Verwijderen",
                "Logo's in wit tonen", "Witte logo's",
            ),
        )
        page(
            SettingsPage.Shelves,
            listOf(
                "Eigen planken", "Planken", "Mappen", "Map", "Nieuwe plank", "Plank toevoegen",
                "Veyra-bibliotheek", "Plankenbibliotheek", "TMDB-ontdekking", "TMDB-filmreeks",
                "Trakt-lijst", "Openbare Trakt-lijst", "MDBList-lijst", "Collectie", "Eigen afbeelding",
            ),
        )
        page(
            SettingsPage.General,
            listOf(
                "Tijdnotatie", "Openingsanimatie", "Oorspronkelijke taal", "Recensies tonen",
                "Afleveringsspoilers verbergen", "Uitslag verbergen tot tik", "Uitslagen verbergen", "Zender kiezen bij tik",
                "Favoriete teams", "Getoonde sporten", "Releasejaar tonen", "Titel onder poster verbergen",
                "Resterende afleveringen verbergen", "Tekstgrootte", "Menubalk automatisch verbergen",
                "Klein", "Standaard", "Middel", "Groot", "Extra groot", "Eenvoudige weergave", "Eenvoudige weergave aanzetten", "Taal", "Regio",
                "Meldingen", "Meldingen aan", "Herinneringen melden", "Melding vóór het begin", "5 minuten", "10 minuten", "15 minuten", "30 minuten",
                "Melden als een gevolgd programma begint", "Volg dit programma", "Meldingsbalk",
                "Testmelding", "Testmelding sturen",
                "Sport", "Jouw teams", "Team zoeken", "Competities", "Weergave", "ESPN", "TheSportsDB",
            ),
        )
        page(
            SettingsPage.Metadata,
            listOf(
                "Posterverrijking", "Trendlabels", "Leeftijdsclassificatie", "Digitaal verschenen",
                "Better Posters", "Bron", "Genre", "Beoordeling",
                "Artwork", "Titeltekst", "Titelweergave", "Taalvoorkeur", "Fallbacktaal",
                "Automatisch", "ClearLogo indien beschikbaar", "Altijd tekst", "ClearLogo + tekst",
                "Nederlands", "Engels",
                "Ratings", "Ratingsymbolen", "Clearlogo verbergen", "MDBList",
                "MDBList API-sleutel", "MDBList loskoppelen", "Planken op Home", "Mijn lijsten",
                "Populaire lijsten", "Lijst zoeken", "mdblist.com", "IMDb", "Rotten Tomatoes",
                "Metacritic", "Letterboxd",
            ),
        )
        page(
            SettingsPage.Playback,
            listOf(
                "Volgende aflevering automatisch afspelen", "Aftelklok", "Skipknoppen tonen",
                "Skipmarkers online ophalen", "Intro automatisch overslaan", "Recap automatisch overslaan",
                "Aftiteling automatisch overslaan", "Preview automatisch overslaan",
                "Eerste bron automatisch selecteren", "Audiotaal", "Volume", "TheIntroDB",
                "Vergelijkbaar tonen na het kijken", "Details overslaan bij verdergaan",
                "Intro-kaart voor het afspelen", "Afspeelsnelheid", "Onbetrouwbare bronnen lager zetten",
                "Bronnen met een andere titel markeren", "Betrouwbaarheidsgeschiedenis wissen", "Atmos via AirPlay proberen",
                "Alleen wat dit toestel kan afspelen", "Samenvatting automatisch overslaan",
                "Aftelling voor volgende aflevering", "Speler", "Taal", "Formaten",
                "Audiotaal (terugval)", "Ondertiteltaal (terugval)",
                "Knop 'Intro overslaan' tonen", "Knop 'Samenvatting overslaan' tonen",
                "Knop 'Aftiteling overslaan' tonen", "Knop 'Preview overslaan' tonen",
            ),
        )
        page(
            SettingsPage.Subtitles,
            listOf(
                "Standaardtaal", "Ondertitelmodus", "Ondertiteltaal", "Slechthorenden",
                "OpenSubtitles", "SubDL", "SubSource", "Ondertitelbronnen",
                "Weergave", "Tekstgrootte", "Plaatsing", "Achtergrond", "Schaduw", "Synchronisatie", "Automatisch gelijkzetten",
                "10 sec vroeger", "0,1 sec vroeger", "0,1 sec later", "10 sec later", "Ondertitelweergave",
            ),
        )
        page(
            SettingsPage.SourceAppearance,
            listOf("Bronvolgorde", "Formaatfilters", "Standaardvolgorde", "Bronnamen"),
        )
        page(
            SettingsPage.Lighting,
            listOf(
                "Philips Hue", "Hue", "Bridges zoeken", "Koppelen", "Ontkoppelen",
                "Beeldkleuren volgen", "Intensiteit", "Maximale helderheid", "Bij pauzeren",
                "Na het kijken", "Lichtsynchronisatie testen", "Lampen één voor één controleren",
                "Automatisch starten bij afspelen", "Lampen aan bij openen, uit bij sluiten",
            ),
        )
        page(
            SettingsPage.MediaServers,
            listOf(
                "Jellyfin", "Emby", "Plex", "Trellis", "WebDAV", "Server toevoegen",
            ),
        )
        page(
            SettingsPage.Iptv,
            listOf(
                "Live tv en VOD via Xtream of M3U", "IPTV-providers", "M3U", "Xtream", "Playlist",
                "Gids", "XMLTV",
            ),
        )
        page(
            SettingsPage.LiveTvSettings,
            listOf(
                "Gidsthema", "Landcode voor zendernaam verbergen", "Afspeelmotor", "Buffering",
                "Catch-up-tijdcorrectie", "Zenderlijst verversen", "Programmagids verversen",
                "Automatisch alles opnieuw laden", "Kanaalcache",
                "Teletekstpagina", "Teletekst", "Ondertitels teletekst", "888",
            ),
        )
        page(
            SettingsPage.Account,
            listOf(
                "Trakt", "Trakt-koppeling", "Client-id", "Client-geheim", "Trakt-app",
                "Kijkgeschiedenis synchroniseren", "Synchroniseren", "Import", "Export", "auth.trakt.tv",
                "Simkl", "Simkl-koppeling", "Simkl-app", "simkl.com/pin", "Kijkvoortgang automatisch delen",
                "Aan het kijken", "Wil ik kijken", "TMDB", "TMDB API Read Access Token",
                "OMDb", "fanart.tv", "TheIntroDB",
            ),
        )
        page(
            SettingsPage.Privacy,
            listOf(
                "Pincode", "Pincode instellen", "Ontgrendelen", "Vergrendelen", "Nu vergrendelen",
                "Privé-titels", "Privé-bronnen", "Mediaservers", "IPTV-providers",
                "Categorieën", "Collecties", "Pincode vergeten", "Pincode verwijderen",
            ),
        )
        page(
            SettingsPage.Data,
            listOf(
                "Cache", "Kijkgeschiedenis", "Synchroniseer via iCloud",
                "Deel kijkvoortgang via je mediaserver", "Technische afspeelmetingen bijhouden", "Technische metingen", "Metingen delen met Veyra", "Metingen delen", "Logregels meesturen", "Metingen bekijken", "Wis bewaarde metingen", "Metingen verbergen",
                "Afbeeldingscache", "Afbeeldingscache wissen", "Wis kijkgeschiedenis op dit apparaat", "Persoonlijk",
                "Exporteer kijkgeschiedenis", "Importeer kijkgeschiedenis", "Wis geïmporteerde Trakt-gegevens",
                "Wat Veyra onthoudt", "Vergeet mijn cijfers", "Vergeet mijn genres", "Vergeet herinneringen",
                "Vergeet wat Veyra heeft geleerd", "Bronvoorkeuren", "Vergeet ondertitelgewoonte", "Vergeet audiokeuzes",
                "Vergeet kijkgeheugen", "Maak mijn rij leeg", "Leer Veyra kennen", "Je smaak",
                "genreverdeling", "Genres", "zes keuzes", "Welke spreekt je meer aan",
                "Uit je keuzes", "Vergeet mijn keuzes", "koude start",
            ),
        )
        page(
            SettingsPage.Backup,
            listOf(
                "Back-up", "Maak back-up", "Herstel uit back-up", "Favorieten", "Kijklijst",
                "Kijkgeschiedenis", "Cijfers", "Collecties", "Herinneringen",
            ),
        )
        page(
            SettingsPage.Podcasts,
            listOf(
                "Podcast Index", "Podcast Index API-sleutel", "Podcast Index geheim",
                "Abonneren", "feedadres", "Verder luisteren", "slaaptimer", "wachtrij", "Videopodcasts",
            ),
        )
        page(
            SettingsPage.Shortcuts,
            listOf(
                "Zoeken", "Home", "Veyra Now", "Films", "Series",
                "Bibliotheek", "Vastleggen", "Terug", "Vergrendelen",
            ),
        )
        page(
            SettingsPage.About,
            listOf(
                "Versie", "Reeksen", "Instellingenbestand", "Credential Manager",
                "Updates", "Bijwerken", "Nieuwe versie", "Controleren op updates", "GitHub",
            ),
        )
        page(
            SettingsPage.More,
            listOf(
                "Veyra Now", "Kijklijst", "Bibliotheek", "Collecties", "Trakt", "Simkl",
                "Sociaal", "Kronix",
            ),
        )
        page(
            SettingsPage.Licenses,
            listOf(
                "Open-source", "Licentie", "TMDB", "libmpv", "FFmpeg", "dav1d", "zimg",
                "libzvbi", "Broncode",
            ),
        )
        page(
            SettingsPage.PrivacyPolicy,
            listOf("Privacy", "Gegevens", "Tracking", "Discord", "Trakt-privacybeleid"),
        )
    }

    private fun MutableList<SettingsSearchEntry>.page(page: SettingsPage, titles: List<String>) {
        add(SettingsSearchEntry(page, page.title))
        titles.forEach { title -> add(SettingsSearchEntry(page, title)) }
    }

    fun all(): List<SettingsSearchEntry> = entries

    fun results(query: String): List<SettingsSearchEntry> {
        val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.map(::normalize)
        if (words.isEmpty()) return emptyList()
        return entries.filter { entry ->
            val text = normalize(entry.title + " " + entry.page.title)
            words.all { word -> text.contains(word) }
        }.distinct()
    }

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
}
