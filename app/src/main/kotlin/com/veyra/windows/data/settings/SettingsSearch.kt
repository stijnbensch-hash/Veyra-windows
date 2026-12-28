package com.veyra.windows.data.settings

import java.text.Normalizer
import java.util.Locale

/** De pagina's die Instellingen op Windows heeft (Apple: `SettingsDestination`). */
enum class SettingsPage(val title: String) {
    General("Algemeen"),
    Playback("Afspelen"),
    Home("Home"),
    Sources("Bronnen"),
    LiveTv("Live tv"),
    Sports("Sport"),
    Privacy("Privé"),
    Trakt("Trakt"),
    Simkl("Simkl"),
    Kronix("Kronix"),
    MdbList("MDBList"),
    Podcasts("Podcasts"),
    Lighting("Verlichting"),
    Data("Data"),
    Shortcuts("Sneltoetsen"),
    About("Over"),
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
        page(
            SettingsPage.General,
            listOf(
                "TMDB", "TMDB API Read Access Token", "Taal", "Regio", "Tekstgrootte", "Klein", "Standaard",
                "Middel", "Groot", "Extra groot", "Meldingen", "Meldingen aan", "Herinneringen melden",
            ),
        )
        page(
            SettingsPage.Playback,
            listOf(
                "Volgende aflevering automatisch afspelen", "Aftelklok", "Skipknoppen tonen",
                "Skipmarkers online ophalen", "Intro automatisch overslaan", "Recap automatisch overslaan",
                "Aftiteling automatisch overslaan", "Preview automatisch overslaan", "Ondertitels",
                "Ondertitelmodus", "Ondertiteltaal", "Audiotaal", "Slechthorenden",
                "OpenSubtitles", "SubDL", "SubSource", "TheIntroDB", "Volume",
            ),
        )
        page(
            SettingsPage.Home,
            listOf(
                "Home", "Streamingdiensten", "Streamingdiensten op Home", "Diensten in jouw regio toevoegen",
                "Standaardlijst herstellen", "Land", "Eigen logo", "Logo", "Volgorde", "Verwijderen",
            ),
        )
        page(
            SettingsPage.Sources,
            listOf(
                "Mediaservers", "Jellyfin", "Emby", "Plex", "Trellis", "WebDAV", "Server toevoegen",
                "Formaatfilters", "Bronvolgorde", "Standaardvolgorde",
            ),
        )
        page(
            SettingsPage.LiveTv,
            listOf(
                "IPTV-providers", "Live tv", "M3U", "Xtream", "Playlist", "Gids", "XMLTV",
            ),
        )
        page(
            SettingsPage.Sports,
            listOf(
                "Jouw teams", "Team zoeken", "Competities", "Weergave", "Sport", "ESPN", "TheSportsDB",
                "Favoriete teams", "Uitslag verbergen",
            ),
        )
        page(
            SettingsPage.Privacy,
            listOf(
                "Pincode", "Pincode instellen", "Ontgrendelen", "Vergrendelen", "Nu vergrendelen",
                "Privé", "Privé-bronnen", "Privé-titels", "Mediaservers", "IPTV-providers",
                "Categorieën", "Collecties", "Pincode vergeten", "Pincode verwijderen",
            ),
        )
        page(
            SettingsPage.Trakt,
            listOf(
                "Trakt", "Trakt-koppeling", "Koppelen", "Client-id", "Client-geheim", "Trakt-app",
                "Kijkgeschiedenis synchroniseren", "Synchroniseren", "Import", "Export", "auth.trakt.tv",
            ),
        )
        page(
            SettingsPage.Simkl,
            listOf(
                "Simkl", "Simkl-koppeling", "Koppelen", "Client-id", "Simkl-app", "simkl.com/pin",
                "Kijkvoortgang automatisch delen", "Aan het kijken", "Wil ik kijken", "Synchroniseren",
            ),
        )
        page(
            SettingsPage.Kronix,
            listOf(
                "Kronix", "Kronix-koppeling", "Koppelen", "Koppel met Kronix", "Apparaten",
                "Synchroniseren", "Nu synchroniseren", "Verbinding verbreken",
                "Kijkgeschiedenis synchroniseren", "Hervatpunten", "Favorieten", "Kijklijst",
                "Cijfers", "Live feed", "Profiel",
            ),
        )
        page(
            SettingsPage.MdbList,
            listOf(
                "MDBList", "MDBList API-sleutel", "MDBList loskoppelen", "Planken op Home", "Mijn lijsten",
                "Populaire lijsten", "Lijst zoeken", "mdblist.com",
            ),
        )
        page(
            SettingsPage.Podcasts,
            listOf(
                "Podcasts", "Podcast Index", "Podcast Index API-sleutel", "Podcast Index geheim",
                "Abonneren", "feedadres", "Verder luisteren", "slaaptimer", "wachtrij", "Videopodcasts",
            ),
        )
        page(
            SettingsPage.Lighting,
            listOf(
                "Verlichting", "Philips Hue", "Hue", "Bridges zoeken", "Koppelen", "Ontkoppelen",
                "Beeldkleuren volgen", "Intensiteit", "Maximale helderheid", "Bij pauzeren",
                "Na het kijken", "Lichtsynchronisatie testen", "Lampen één voor één controleren",
                "Automatisch starten bij afspelen", "Lampen aan bij openen, uit bij sluiten",
            ),
        )
        page(
            SettingsPage.Data,
            listOf(
                "Persoonlijk en back-up", "Back-up", "Maak back-up", "Herstel uit back-up",
                "Favorieten", "Kijklijst", "Kijkgeschiedenis", "Cijfers", "Collecties", "Herinneringen",
            ),
        )
        page(
            SettingsPage.Shortcuts,
            listOf(
                "Sneltoetsen", "Zoeken", "Instellingen", "Home", "Veyra Now", "Films", "Series",
                "Bibliotheek", "Vastleggen", "Terug", "Vergrendelen",
            ),
        )
        page(
            SettingsPage.About,
            listOf(
                "Over Veyra", "Versie", "Reeksen", "Instellingenbestand", "Credential Manager",
                "Updates", "Bijwerken", "Nieuwe versie", "Controleren op updates", "GitHub",
            ),
        )
        page(
            SettingsPage.More,
            listOf(
                "Meer", "Veyra Now", "Kijklijst", "Bibliotheek", "Collecties", "Trakt", "Simkl",
                "Sociaal", "Kronix",
            ),
        )
        page(
            SettingsPage.Licenses,
            listOf(
                "Licenties", "Open-source", "Licentie", "TMDB", "libmpv", "FFmpeg", "dav1d", "zimg",
                "libzvbi", "Broncode",
            ),
        )
        page(
            SettingsPage.PrivacyPolicy,
            listOf(
                "Privacybeleid", "Privacy", "Gegevens", "Tracking", "Discord", "Trakt-privacybeleid",
            ),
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
