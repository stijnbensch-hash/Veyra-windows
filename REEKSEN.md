# Reeksen: Veyra voor Windows, gelijk aan Veyra Apple

De Apple-app (`~/Developer/Veyra`, `Shared/` en `Veyra/`) is de bron van waarheid voor functies en
vormgeving. De Google TV-port (`Veyra-google-tv/AndroidTV`) en de Google-pariteitstabel
(`AndroidTV/PARITY.md`) zijn de kaart van wat er per functiegebied nodig is. Elke reeks is een
eigen commit in deze repo met een werklogregel in VeyraHub (`W`-nummer).

| Reeks | Inhoud | Status |
|---|---|---|
| 1 | Fundament en catalogus: Compose Desktop-venster, zijbalk als Apple, Veyra-kleuren/kaders/achtergrond, TMDB-catalogus (Home, Films, Series, Zoeken), titelpagina, Instellingen (TMDB-token, taal, regio), Windows-installateur via Gradle | **Af (deze commit)** |
| 2 | Bronnen en bibliotheek: Jellyfin, Emby, Plex, Trellis-compatibel, WebDAV; serverbeheer en meerdere servers; bibliotheekfilms/series/afleveringen; bronkeuze, bronvolgorde, diagnostiek ("Waarom geen bron?") en formaatfilters; Kronix-hubkoppeling als bron | **Af (deze commit), behalve Kronix-hubkoppeling als bron (volgt apart)** |
| 3 | Speler op libmpv (zoals Strand): `libmpv-2.dll`, HLS/DASH, spoor- en audiostreamkeuze, ondertitels (lokaal, OpenSubtitles, SubDL, SubSource, timing/vertraging), afleveringsoverzicht, verder kijken, volgende aflevering, intro/recap overslaan, herstelpad, LGPL-vermelding | **Af (deze commit), op Windows te bouwen en te proberen; `libmpv-2.dll` moet naast de app staan** |
| 4 | Persoonlijk: kijklijst, favorieten (eigen + Trakt), geschiedenis, beoordelen, collecties (eigen en officiële filmreeksen), Trakt/Simkl/MDBList, Veyra Now (tijdlijn, "omdat je keek", aanbevelingen, smaakprofiel, regio, herinneringen), Synchronisatie/back-up | **Bijna af:** eigen favorieten, kijklijst, geschiedenis, beoordelen, collecties (officiële filmreeksen inbegrepen), Veyra Now (tijdlijn, "omdat je keek", smaakprofiel, herinneringen), eigen back-up en herstel, Trakt (reeks 9), Simkl + MDBList (reeks 11) en synchronisatie tussen apparaten via Kronix (reeks 15). |
| 5 | Live tv: M3U, Xtream, XMLTV; gids met kanalen/favorieten/categorieën; kijk terug; herhaling- en fragmentdetectie; gekeken-markering voor uitzendingen; multiview; kanaalmappen; providerbeheer; IPTV-films en -series als bron | **Af (deze commit), op Windows te bouwen en te proberen** |
| 6 | Sport (ESPN/TheSportsDB, competities, teams, wedstrijden, standen, opstellingen) en de rest van de Apple-app: Kronix-sociaal, muziek/muziekvideo's, podcasts, Vraag Veyra, Verras me, Philips Hue | **Sport af (reeks 6), Vraag Veyra + Verras me af (reeks 10), podcasts af (reeks 12), muziekvideo's af (reeks 13), Philips Hue af (reeks 14) en Kronix-koppeling/synchronisatie af (reeks 15), op Windows te bouwen en te proberen**; Kronix-sociaal en muziek volgen apart |
| 7 | Private modus en vergrendeling, Windows Credential Manager voor sleutels, meldingen, volledige Instellingen (inclusief zoeken in instellingen), tekstgrootte, toegankelijkheid, toetsenbord/muis-sneltoetsen | **Af (deze commit), op Windows te bouwen en te proberen** |
| 8 | Verpakking en uitgifte: updatecontrole en stil bijwerken zoals Strand, Squirrel/Velopack-opstarthaken, goedgekeurd icoon en opstartscherm, uitgifte-workflow voor tags | **Af (deze commit), op Windows te bouwen en te proberen**; code-ondertekening/SmartScreen, eventuele MSIX en Microsoft Store volgen apart (zie `AndroidTV/docs/audits/WINDOWS-FEASIBILITY.md`) |
| 9 | Trakt-koppeling: eigen Trakt-app in de kluis, koppelen met code op auth.trakt.tv, Trakt-scherm (kijklijst, verder kijken, geschiedenis, beoordelingen, eigen lijsten), kijkgeschiedenis in twee richtingen synchroniseren, hart/kijklijst/cijfer doorgeven, scrobbelen tijdens het afspelen met een duurzame wachtrij en "Op Trakt-lijsten" op de titelpagina | **Af (reeks 9), op Windows te bouwen en te proberen** |

| 10 | Vraag Veyra en Verras me: zinslezer in gewoon Nederlands (genres, stemmingen, landen, decennia, lengte, persoon, voorbeeld, live en sport), TMDB-zoektocht met filters en beweegredenen, live tv uit je eigen gids, en een gevarieerd verrassingslijstje uit je smaak zonder wat je al zag | **Af (deze commit), op Windows te bouwen en te proberen**; taalmodel op het apparaat en duim-knoppen per kaart volgen apart |

| 11 | Simkl-koppeling en MDBList: eigen Simkl-app (openbare client-id) in de kluis, koppelen met code op simkl.com/pin, scherm Simkl met "Aan het kijken" en "Wil ik kijken", kijkvoortgang naar Simkl alleen na een expliciete keuze en met `media:write`, en met je eigen MDBList-sleutel cijfers op titelpagina's en gekozen lijsten als planken op Home | **Af (reeks 11), op Windows te bouwen en te proberen**; Kronix-sociaal en muziek volgen apart; Philips Hue is af (reeks 14) en synchronisatie tussen apparaten is af (reeks 15) |
| 12 | Podcasts: feedadres inlezen (RSS 2.0/iTunes, audio en video), eigen Podcast Index-sleutel en -geheim in de kluis voor zoeken, aanbevelingen en nieuwe afleveringen van gevolgde aanbieders, `podcasts.json` en feedcache, speler op libmpv met snelheid, slaaptimer, wachtrij en automatisch doorspelen, voortgang en "Tot hier beluisterd", en Instellingen > Podcasts | **Af (reeks 12), op Windows te bouwen en te proberen** |
| 13 | Muziekvideo's: Apple-catalogus (iTunes-zoeken en topfeed) en eigen clips van je mediaservers, lijsten (Bibliotheek, Favorieten en eigen lijsten) in `musicvideos.json`, slimme shuffle met smaak en wachttijd, sorteren op titel/jaar/artiest en decennium- en letterfilter, MTV-nowplaying-kaart, speler op libmpv met wachtrij, voorbeeld van 30 seconden en eigen plank op Home | **Af (deze commit), op Windows te bouwen en te proberen** |
| 14 | Philips Hue: bridge zoeken (mDNS) en koppelen (pushlink), amusementsgebied en kanalen, Entertainment-stream over DTLS 1.2 (HueStream v2), kleurpijplijn met sRGB/CIE xy, gamutklemming, twaalfdeling en vloeiing, flitsbegrenzer, helderheid, kamerbediening (aan/uit, scènelijst, lampen), sfeerprofielen, "wanneer"-schema met donkertest, pauzeren/stoppen en herstel, en Instellingen > Verlichting | **Af (reeks 14), op Windows te bouwen en te proberen** |
| 15 | Kronix-koppeling en synchronisatie tussen apparaten: koppelen met een code op telefoon of computer (device flow zonder geheim, client-id uit de bouwinstellingen), tokens in de Windows Credential Manager, kijkgeschiedenis en hervatpunten in twee richtingen (versturen, pauzeplek, wissingen en geschiedenis wissen), favorieten, kijklijst en cijfers (eenmalige zaadronde en daarna in twee richtingen), live feed met cursor voor wijzigingen van andere toestellen, duurzame wachtrij tijdens geen verbinding, en Instellingen > Kronix | **Af (reeks 15), op Windows te bouwen en te proberen** |

## Vaste regels

- **Apple is de referentie.** Wijk alleen af waar Windows een eigen invoer of weergave vraagt
  (muis/toetsenbord in plaats van remote/touch). Benoem de afwijking dan in de commit.
- **Geen eigen server.** Net als Apple heeft de Windows-app geen account en stuurt niets naar
  Veyra; bronnen en instellingen horen bij de gebruiker.
- **Nederlands in de UI**, dezelfde zinnen als Apple's `Localizable`/`Localizable.xcstrings`.
- **Niets forceren wat Stijn zelf bouwt.** De app wordt op Windows (of in de IDE) gebouwd; hier
  staat geen Windows-toolchain. Een wijziging is pas "klaar" als de bron is nagelezen en eerlijk
  is gemeld wat niet is gecontroleerd.
