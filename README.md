# Veyra voor Windows

De Windows-versie van Veyra, als eigen desktop-app op **Compose Multiplatform (desktop)** in Kotlin.
De Apple-app (`~/Developer/Veyra`, SwiftUI) en de Google TV-app (`Veyra-google-tv`, Kotlin/Compose)
blijven hun eigen bron; deze map is de derde client en volgt Apple op functies en vormgeving.

Dit is **reeks 16** van een grote reeks: na het fundament en de catalogus (reeks 1), eigen
mediaservers en bronkeuze (reeks 2), de speler op libmpv (reeks 3), je persoonlijke lijsten,
Veyra Now en back-up (reeks 4), Live tv met IPTV, gids, terugkijken en multiview (reeks 5),
Sport met ESPN, competities, wedstrijden, standen, teams en highlights (reeks 6), privé en
vergrendeling met de Windows Credential Manager, meldingen, tekstgrootte en sneltoetsen (reeks 7),
verpakking en uitgifte met icoon, opstartscherm en updatecontrole (reeks 8), de Trakt-koppeling
met geschiedenissynchronisatie, live scrobbelen en openbare lijsten (reeks 9), Vraag Veyra en
Verras me (reeks 10), de Simkl-koppeling en MDBList (reeks 11), **podcasts** (reeks 12),
**muziekvideo's** (reeks 13), **Philips Hue** (reeks 14) en **Kronix-koppeling en synchronisatie
tussen apparaten** (reeks 15) brengt reeks 16 **Kronix-sociaal**: een scherm Sociaal met
aanbevelingen, vriendenactiviteit, gedeelde lijsten en Taste Match, de planken "Gedeeld met jou"
en "Wat vrienden kijken" op Home, delen vanaf de titelpagina en meldingen voor nieuwe
aanbevelingen. Muziek volgt apart.
De volledige volgorde staat in [REEKSEN.md](REEKSEN.md).

## Wat de Windows-versie van Strand gebruikt

In `~/Downloads` staat `Strand-Setup-2.0.0.exe` (naast de macOS-, iOS-, Apple TV-, Android- en
recorder-builds). Uit de installateur, de `.jar`-lijst en de `strings` blijkt:

| Onderdeel | Strand op Windows |
|---|---|
| Taal en UI | Kotlin 2.4.21, Compose Multiplatform 1.12.2 (desktop, Material 2, geen Material 3) |
| Tekenen | Skiko 0.150.2 (`skiko-awt`, `skiko-awt-runtime-windows-x64`) |
| Speler | `libmpv-2.dll` (libmpv/FFmpeg) met Vulkan-fallback (`vulkan-1.dll`) |
| Netwerk en beelden | OkHttp 5.5.1, Coil 3.6.3 |
| Opslag | SQLite JDBC 3.54.1 |
| Runtime | Java 21 JRE meegelinkt door jpackage (`.jpackage.xml`, `runtime/bin`) |
| Verpakking | jpackage app-image in **Squirrel.Windows** (`Squirrel.exe`, `.nuspec`, `Strand_ExecutionStub.exe`) |

Veyra voor Windows neemt dezelfde basis over: **Kotlin 2.4.21 + Compose Multiplatform 1.12.2,
Java 21, en gradle-taken voor MSI/EXE met jpackage**. De speler volgt in reeks 3 op libmpv, met
dezelfde DLL-aanpak en de LGPL-vermelding in de app. Reeks 8 krijgt het zelf-bijwerken zoals
Strand: de opstarthaken van Squirrel/Velopack worden afgehandeld en de app controleert bij GitHub
Releases en installeert de nieuwe jpackage-installateur stil.

## Wat reeks 1 doet

- Venster met de vaste zijbalk van Apple op iPad en Mac: Home, Films, Series, Favorieten,
  Geschiedenis, Kijklijst, Zoeken, Live, Sport, Instellingen en de acties Muziek, Podcasts,
  Vraag Veyra en Verras me.
- De kleuren, het glazen kaartkader en de achtergrond uit Apple's `VeyraTheme`
  (`Shared/Theme/VeyraColors.swift`, `Shared/Bento/VeyraBentoStyle.swift`,
  `Shared/Components/VeyraBackdrop.swift`, `VeyraBrandMark.swift`).
- Catalogus uit **TMDB**: Trending, populaire films, populaire series en zoeken (`search/multi`),
  met poster- en achtergrondbeelden via OkHttp en Skia.
- Titelpagina met achtergrond, soort, jaar, cijfer en omschrijving.
- Instellingen met het TMDB API Read Access Token en taal/regio, bewaard in
  `%APPDATA%\Veyra\settings.json` (op macOS in `~/Library/Application Support/Veyra/`).
  Zonder token toont de app uitleg en een knop naar Instellingen.

## Wat reeks 2 doet

- **Eigen mediaservers** in Instellingen → Bronnen: Jellyfin, Emby, Plex, Trellis-compatibel en
  WebDAV. Meerdere servers naast elkaar, in- en uitzetten, verbinding testen en live
  online/offline-badges. Gegevens staan in `%APPDATA%\Veyra\servers.json` (op macOS in
  `~/Library/Application Support/Veyra/servers.json`); wachtwoorden en tokens worden in logboeken
  afgeschermd.
- **Bibliotheek** in de zijbalk: kies een server en sectie en blader door films en series, met
  posters, paginering en lege toestanden. Bij een serie opent de seizoenen- en afleveringenlijst.
- **Bronnen zoeken** vanaf een titelpagina: parallel op alle ingeschakelde servers, film of
  aflevering, met slimme titel-/jaar-/IMDb-/TMDB-herkenning (Jellyfin/Emby/Trellis, Plex,
  WebDAV-bestandsnamen). Gevonden bronnen komen in "Selecteer bron" met herkomst, resolutie en
  formaatlabels.
- **"Waarom geen bron van mijn server?"**: per server een diagnose (niet bereikbaar, niets gevonden,
  uitgezette server, formaatfilter, enz.).
- **Formaatfilters**: Atmos, TrueHD, DTS-HD, DD+, HDR, Dolby Vision en 4K/UHD verbergen, bewaard in
  `%APPDATA%\Veyra\format-filters.json`.
- **Bronvolgorde**: onder Instellingen → Bronnen bepaal je welke herkomst eerst komt in "Selecteer
  bron"; die volgorde bepaalt ook de filterknoppen en de volgorde van de bronnen zelf
  (`source-order.json`).

## Wat reeks 3 doet

- **Speler op libmpv** (`playback/mpv/`, `ui/screens/PlayerScreen.kt`): roept `libmpv-2.dll` rechtstreeks
  aan via JNA, zoals Strand voor Windows. Het beeld gaat via de software-render-API naar een Skia-bitmap
  en wordt door Compose getekend; daaroverheen de bediening (afspelen/pauzeren, 10 s vooruit/terug,
  tijdlijn met skipmarkers, volume, sluiten, toetsenbord: spatie, pijlen, Escape). Zonder
  `libmpv-2.dll` naast de app of in de `PATH` toont de speler een nette melding met het herstelpad.
- **Spoor- en taalkeuze** (`data/playback/PlaybackModels.kt`): audiotrack en ingebakken ondertitel kiezen
  volgens de ingestelde voorkeurstalen (oorspronkelijk, Nederlands, Engels, Frans, Duits, Spaans), met
  ondertitelmodus uit / alleen verplicht / volledig / automatisch bij vreemde taal en een voorkeur voor
  of tegen slechthorenden-ondertitels. Keuzes bewaard in `%APPDATA%\Veyra\playback-settings.json`.
- **Online ondertitels**: OpenSubtitles, SubDL en SubSource achter één zoekopdracht, met release-score
  (groep, bron, resolutie, codec, aflevering, AI/machinevertaling, moviehash, downloads), ontdubbelen,
  archieven uitpakken, tekenset raden en lengtecontroleren. Vertraging in stappen van 0,5 s.
- **Verder kijken**: voortgang in `%APPDATA%\Veyra\progress.json`, hervatten met terugspoelregels op
  ouderdom (5/10/15/25 s), 3%-drempel, 90%-grens voor "gezien", en een rij "Verder kijken" op Home.
- **Overslaan en volgende aflevering**: intro/recap/aftiteling/preview uit TheIntroDB als markers op de
  tijdlijn en als knop, of stil overslaan; na het einde een aftelklok naar de volgende aflevering.
- **LGPL-vermelding**: "Over de speler" in het instellingenpaneel van de speler.

`libmpv-2.dll` (LGPL-bouw, x64, met de licentiebestanden in `app/resources/windows/mpv`) zit niet in
de repo maar wordt door de uitgifte-workflow opgehaald (zhongfly/mpv-winbuild, SHA-256 gecontroleerd)
en mee in de installateur gezet onder `app\resources\mpv`. De speler zoekt de bibliotheek naast de
app, in `resources\mpv`, `resources\lib`, `resources\bin`, `%APPDATA%\Veyra` en de `PATH`; staat de
DLL daar niet, dan toont de speler een nette melding met het herstelpad.

## Wat reeks 4a doet

- **Favorieten (`favorites.json`)** en **kijklijst (`watchlist.json`)**: je eigen lijsten in Veyra,
  altijd op dit apparaat en zonder koppeling. Op de titelpagina zet je het hart, "Kijklijst" of een
  cijfer; Favorieten heeft de volgorde van Apple (recent, alfabetisch, nieuwste/oudste jaartal, best
  beoordeeld) en onthoudt je keuze in `personal.json`. Dezelfde titelsleutel als Apple
  (`VeyraTitleKey`: TMDB → IMDb → genormaliseerde titel) houdt hart, cijfer en lijst bij dezelfde titel.
- **Beoordelen (`ratings.json`)**: 1 tot 10, nog eens op hetzelfde cijfer klikken haalt het weg;
  waarden buiten 1–10 worden geweigerd en een onleesbaar bestand wordt apart bewaard (`.unreadable`).
- **Geschiedenis (`history.json`)**: de speler legt elke kijkbeurt vast (begin, voortgang, einde) en
  de pagina Geschiedenis toont ze per dag — "Vandaag", "Gisteren", "zaterdag 24 oktober" — met
  afleveringscode, naam, tijd en "Uitgekeken" of het percentage. Een tik opent de film of de serie.
  "Geschiedenis wissen" wist ook de hervatpunten en de "gezien"-markering, net als Apple.
- **Collecties (`collections.json`)**: eigen collecties maken, hernoemen, titels toevoegen vanaf de
  titelpagina (ontdubbeld op TMDB/IMDb-identiteit), verplaatsen, verwijderen en sorteren op
  handmatige volgorde, releasedatum, titel, toevoegdatum of een zelf ingestelde chronologie (nooit
  geraden). Een officiële TMDB-filmreeks zoek je op in Collecties of verschijnt als "Filmreeks" op de
  filmpagina; "Bewaar als eigen collectie" maakt een eigen kopie. De voortgang staat erbij
  ("2 films · 1 bekeken", "COLLECTIE VOLTOOID").
- **Titelpagina**: naast bronnen en afleveringen staan nu favoriet, kijklijst, cijfer 1–10, de
  collecties waarin de titel zit, een veld voor een nieuwe collectie en de officiële filmreeks.

## Wat reeks 4b doet

- **Veyra Now in de zijbalk**: een eigen scherm dat je smaak samenvat ("Je kijkt vooral series",
  meest bekeken serie, gemiddeld cijfer, vaakst voorkomende decade), aanbevelingen toont per titel
  die je het laatst bekeek, bewaarde of op je kijklijst zette — "Omdat je *titel* keek" — en een
  tijdlijn van wat eraan komt. De aanbevelingen komen van TMDB (`recommendations`), gefilterd op wat
  je al kent (favorieten, kijklijst, geschiedenis).
- **Tijdlijn en herinneringen (`reminders.json`)**: "Vandaag", "Morgen" en de datum in het
  Nederlands, voor herinneringen die je zelf aanzet en voor de eerstvolgende aflevering van series
  op je kijklijst (TMDB `next_episode_to_air`, met afleveringscode en naam). Eén herinnering per
  titel, maximaal 120; een herinnering zetten of weghalen werkt direct in de tijdlijn.
- **Kale logica apart getoetst**: `data/personal/VeyraNow.kt` bevat `NowLogic` (zaadjes kiezen uit
  geschiedenis/favorieten/kijklijst, smaakprofiel, tijdlijngroepering, herinnering uit een
  uitzenddatum) en `NowRemindersStore`, met tests in `NowLogicTest`.

## Wat reeks 4c doet

- **Back-up in Instellingen** (`data/personal/PersonalBackup.kt`): "Maak back-up" schrijft al je
  persoonlijke gegevens naar `%APPDATA%\Veyra\backups\veyra-backup-<datum>-<tijd>.json` — favorieten,
  kijklijst, cijfers, collecties, geschiedenis, herinneringen en de volgorde van Favorieten. De
  nieuwste tien blijven staan. Instellingen, mediaservers, wachtwoorden en tokens zitten **niet**
  in een back-up, zodat je het bestand gerust kunt bewaren of delen.
- **Herstel**: kies een van de laatste back-ups of vul een pad in. Voor het vervangen van je
  huidige persoonlijke gegevens vraagt de app om bevestiging; daarna toont ze hoeveel er is
  hersteld. Een kapot bestand, een ander Veyra-bestand of een back-up van een andere versie wordt
  geweigerd zonder iets aan te raken.
- **Tests**: `PersonalBackupTest` dekt het maken, herstellen (vervangen in plaats van samenvoegen),
  de nieuwste tien, het herstellen van de nieuwste en het weigeren van ongeldige bestanden.

Wat nog **niet** in deze Windows-versie zit: muziek. De zijbalk toont "Veyra Now",
"Collecties", "Trakt" en "Simkl" erbij; dat zijn kleine afwijkingen van Apple's iPad/Mac-zijbalk,
waar Veyra Now als rail op Home, Collecties via Films en Trakt/Simkl via Instellingen gaan.

## Wat reeks 5 doet

- **Live tv in de zijbalk** (`ui/screens/LiveTvScreen.kt`): een gids van drie uur (een half uur
  terug, 2,5 uur vooruit) die met "← 3 uur terug", "Nu" en "3 uur verder →" schuift, met per zender
  de kanaalkolom (favoriet, logo, groep) naast de tijdbalk, nu/straks, voortgangsbalk en een
  panelen voor een uitzending (omschrijving, afleveringscode, "Straks", "Kijk live",
  "Terugkijken"/"Kijk vanaf begin", volgen en in een eigen map zetten).
- **IPTV-providers** (`data/iptv/`, Instellingen → Live tv): M3U-playlists (ook reserve-playlist) en
  Xtream-portals (portaladres, gebruiker, wachtwoord, reserve-server), met een optionele eigen
  XMLTV-gids. Verbinding controleren, aan/uit en verwijderen; inloggegevens staan alleen in
  `%APPDATA%\Veyra\iptv.json` en komen nooit in een foutzin.
- **Tv-gids** (`XmltvParser`, `IptvRepository`): streamend XMLTV (ook gzip), met de `<channel>`-blokken
  voor de koppeling op gids-id of genormaliseerde zendernaam, een begrensd tijdvenster en
  prioriteit voor favorieten en recente zenders. De gids wordt één uur bewaard en is ook op Xtream
  (`xmltv.php`) of via `url-tvg` in een M3U-lijst op te halen.
- **Categorieën, mappen, favorieten en recent:** categorieën verbergen, eigen mappen aanmaken en de
  zenders erin ordenen, favoriete zenders met een ster en de laatst bekeken zenders bovenaan de
  filters, plus zoeken op zendernaam, groep of tvg-id.
- **Terugkijken en gezien:** Xtream-archief (`timeshift`-pad met alternatieven en het oudere
  `timeshift.php`) en de `catchup`-attributen van een M3U-lijst (`{utc}`, `{lutc}`, `{start}`,
  `{duration}`). Een uitzending telt als gezien na 90% van de duur (`LiveEpisodeWatch`), een
  live-uitzending vanaf het moment dat je inschakelde.
- **Multiview** (`ui/screens/MultiviewScreen.kt`): twee tot vier zenders naast elkaar, elk in een
  eigen libmpv-speler; alleen het actieve vak heeft geluid, de pijltjestoetsen wisselen van vak,
  Escape gaat terug en per vak wissel je van zender.
- **IPTV-films en -series als bron:** een Xtream-portal met eigen videotheek en seriebibliotheek
  levert bronnen in "Selecteer bron", op genormaliseerde titel en jaartal (±1)
  (`IptvVodSourceProvider`).
- **Foutdetectie bij live:** `LiveLoopDetector` en `LiveLoopRecovery` herkennen een stilstaand
  fragment aan de speelpositie (zacht herladen, dan opnieuw verbinden, begrensd) en
  `StallPauseRecovery` vangt een pauze direct na een netwerkhapering.
- **Tests:** `IptvLogicTest` dekt M3U, XMLTV (ook gzip), Xtream (zenders, films, series,
  afleveringen), de gidsregels, nummers/titels/herhalingen, terugkijken, mappen, multiview,
  loopdetectie, andere-stream-matching, de gidskoppeling, de opslag en de VOD-zoekfunctie.

## Wat reeks 16 doet

- **Sociaal** (`data/kronix/KronixSocial.kt`, `KronixSocialController.kt`,
  `ui/screens/SociaalScreen.kt`): de zijbalk krijgt de bestemming **Sociaal** met vier tabbladen:
  **Aanbevelingen** (je inbox van vrienden, nieuw/gelezen, markeren, verwijderen, melden),
  **Activiteit van vrienden** (wat vrienden keken, beoordeelden en deelden, gegroepeerd per vriend;
  afleveringen van één serie vormen één regel met het aantal afleveringen), **Gedeelde lijsten**
  (lijsten en collecties die met je gedeeld zijn en die je deelt, met detailpagina: een
  meewerkende lijst hernoemen, eigen titels verwijderen en titels openen op de gewone titelpagina)
  en **Taste Match** (per vriend toestemming aan/uit, met het percentage en de gedeelde titels
  zodra beide kanten toestemming gaven).
- **Delen vanaf de titelpagina** (`KronixShareDialog.kt`, `DetailScreen.kt`): een film of serie
  met TMDB-id krijgt een knop **Delen** zolang Kronix gekoppeld is. Na het akkoord met de
  richtlijn deel je de titel als aanbeveling aan een vriend (met een persoonlijk woordje) of voeg
  je hem toe aan een gedeelde lijst waarin je kunt meewerken.
- **Home** (`HomeScreen.kt`): de plank **Gedeeld met jou** combineert nieuwe aanbevelingen en
  titels uit je gedeelde lijsten, met een stip voor nieuw, een badge voor ongelezen aanbevelingen
  en een verwijderknop (een aanbeveling verdwijnt ook bij Kronix, een titel uit een lijst wordt
  alleen hier verborgen). De plank **Wat vrienden kijken** toont per vriend diens recente titels
  en afleveringen, hoogstens vijf per vriend en dertig kaarten totaal.
- **Meldingen** (`KronixSocialAlerts` in `KronixSocialController.kt`, gekoppeld aan `SystemTray`):
  bij nieuwe aanbevelingen verschijnt een desktopmelding; verborgen titels heten daar "Veyra" en
  meer dan drie nieuwe aanbevelingen worden één samenvatting.
- **Privacy en opslag** (`KronixSocialPrefs`): `kronix-social.json` bewaart de verborgen titels,
  het akkoord met de richtlijn en het tijdstip van de laatste melding. Ontkoppelen of uitloggen
  wist de sociale stand uit het geheugen. Melden en blokkeren gaan naar Kronix' moderatieroutes.
- **Tests:** `KronixSocialTest` met 25 tests dekt de regels (groeperen per vriend en serie,
  posters en inhoud, titels openen, regels op knoppen, richtlijn, verwijderregel), de lezers van
  alle sociale antwoorden, de meldingsplanner, de voorkeuren en de opslag, de controller (inbox,
  gedeelde lijsten, meewerken, verbergen, verwijderen, smaak) en de client met een lokale
  HTTP-server; de volledige Windows-suite van 375 tests is op de Mac groen.
- **Grenzen en afwijkingen:** niet op Windows gebouwd, niet in CrossOver geprobeerd en niet met
  een echt Kronix-account en vrienden getest. Een aanbeveling melden vraagt de gelijnde
  sociale rechten (`social`); ontbreken die, dan vraagt Instellingen > Kronix om opnieuw te
  koppelen.

## Wat reeks 15 doet

- **Kronix-koppeling** (`data/kronix/`, `ui/screens/KronixSettingsSection.kt`): Instellingen krijgt
  de pagina **Kronix**. Koppelen gaat met de koppelcode-flow van Kronix: de app vraagt een code aan,
  toont die met het adres, controleert elke paar seconden of hij is goedgekeurd en bewaart daarna
  het toegangs- en vernieuwingstoken in de Windows Credential Manager (`kronix.tokens`), nooit in
  `kronix.json`. De openbare client-id en het serveradres komen uit de bouwinstellingen
  (`veyraKronixClientId`, `veyraKronixBaseUrl`, `VEYRA_KRONIX_CLIENT_ID` of `local.properties`);
  zonder client-id toont de pagina uitleg en blijft de koppeling uit. Het toestel heeft een vaste
  id (`kronix-device.json`) en meldt zich met naam, platform en appversie aan bij Kronix.
- **Kijkgeschiedenis en hervatpunten** (`KronixController`, `KronixClient`, `KronixOutbox`):
  eigen kijkbeurten van films en afleveringen met een TMDB-id gaan in porties van 500 naar
  `/v1/dev/profiles/{p}/events`; wat van Trakt of Kronix kwam gaat nooit terug. Pauzeren en
  stoppen geven een tussenstand door (`scrobble`) met dezelfde 3%- en 90%-drempels en maximaal
  eens per 30 seconden per titel. Wat Kronix van de website of een ander toestel weet komt in
  `history.json` en in `progress.json` (met een aparte `remotePercent` voor titels die hier nog
  geen duur hebben) en daarmee in "Verder kijken". "Geschiedenis wissen" stuurt een wissing van
  de hele geschiedenis (`*`); een wissing van één titel haalt hem lokaal en op Kronix weg.
- **Favorieten, kijklijst en cijfers**: bij het koppelen gaat wat al op deze pc stond eenmalig
  naar Kronix; daarna komen de rijen uit `/library` terug en gelden nog niet bevestigde lokale
  wijzigingen daar bovenop. Alleen titels met een TMDB-id doen mee; titels zonder id blijven
  lokaal. Het hart, de kijklijst en het cijfer op de titelpagina gaan rechtstreeks de wachtrij in.
- **Live feed en wachtrij**: één cursor volgt `/changes` (long-poll van 25 seconden) en past
  kijkbeurten, verborgen beurten, wissingen, voortgang en bibliotheekwijzigingen van andere
  toestellen binnen enkele seconden toe. Bij geen verbinding of een server die even weg is blijven
  gebeurtenissen, wissingen en lijstwijzigingen in `kronix-outbox.json` staan (de laatste wijziging
  per titel wint) en gaan ze bij de volgende ronde of flush alsnog mee. De app doet bij het starten
  een volledige ronde, daarna elke vijf minuten een ronde en een flush, en "Nu synchroniseren"
  vraagt ook de kop van de live feed opnieuw en loopt de hele geschiedenis langs.
- **Speler, titelpagina en geschiedenis**: de speler geeft de pauzeplek en de plek bij sluiten
  door en laat een kijkbeurt direct wegschrijven als je stopt of een titel uitkijkt; de titelpagina
  geeft favoriet, kijklijst en cijfer door; de geschiedenispagina geeft een wissing door.
  Ontkoppelen wist de tokens en de wachtrij, maar laat de geschiedenis en lijsten op deze pc
  staan. Nooit gaat een streamadres, wachtwoord of mediaservertoken naar Kronix.
- **Tests:** `KronixTest` met 20 tests dekt de regels en het omzetten van content-id's, datum- en
  apparaat-id, de opslag en de kluis, de wachtrij (ontdubbelen, laatste wint, wildcard-wissing,
  opnieuw openen), de client met een lokale HTTP-server (koppelen, tokenvernieuwing, 401 opnieuw,
  gebrekkige portie, bibliotheekpaginering, kijkbeurtvelden, scrobble, wissing en live feed) en de
  controller (koppelen, ronde in twee richtingen, eenmalige zaadronde, wijzigingen van dit
  toestel, geschiedenis wissen, pauzeplek, live feed toepassen en ontkoppelen); de volledige
  Windows-suite van 340 tests is op de Mac groen.
- **Grenzen en afwijkingen:** de client-id is niet meegeleverd in de repo; zonder
  `veyraKronixClientId` in de bouw blijft de koppeling uit. Het is niet op Windows gebouwd, niet in
  CrossOver geprobeerd en niet met een echt Kronix-account getest.

## Wat reeks 14 doet

- **Verlichting** (`data/lighting/`, `ui/screens/LightingSettingsSection.kt`): Instellingen krijgt
  de pagina **Verlichting**. Daar zoek je de Hue-bridge op je netwerk (mDNS, `_hue._tcp.local`),
  koppel je hem met de knop op de bridge (pushlink, maximaal dertig seconden), kies je een
  amusementsgebied met zijn kanalen en lampen, en bedien je de kamer: lampen aan/uit, een scène
  kiezen, lampen los schakelen en een proefpatroon (kleurenwiel en lamp voor lamp) van zes
  seconden draaien. Ook stel je het sfeerprofiel in (Origineel, Bioscoop, Sport, Muziek, Nacht,
  Meeslepend), de sterkte en het hoogste helderheidsniveau, de "wanneer"-stand (altijd, alleen
  donker, schema met van/tot), het donkere drempelniveau voor de lichtsensor-terugval, het gedrag
  bij pauzeren (vasthouden, dimmen, herstellen) en na het afspelen (herstellen of uit).
- **Koppelen en streamen** (`HueBridgeDiscovery`, `HueBridgeClient`, `HueEntertainmentStream`):
  de bridge-koppeling loopt over de HTTPS-API van de bridge; het adres, de applicatiesleutel, de
  clientsleutel, de bridge-id en de vingerafdruk staan in de Windows Credential Manager, nooit in
  `hue.json`. Het amusementsgebied streamt met het HueStream v2-pakket over DTLS 1.2 (PSK) naar
  poort 2100 van de bridge; BouncyCastle doet de DTLS-handshake.
- **Kleurpijplijn** (`HueColorPipeline`): het beeld wordt supergesampled naar een raster van
  16×9 en per gebied omgezet naar CIE 1931 xy. sRGB gaat eerst naar lineair licht met tooncurve
  (gain, knee, black lift), daarna volgen helderheidscompensatie, gamutklemming voor Gamut A, B en
  C (verzachten langs de rand), een smoother per kanaal, een bewegingstracker voor tempo en
  aftiteling (donker, schaars beeld), een flitsbegrenzer (hooguit drie flitsen per seconde),
  een zoneverdeling (links/midden/rechts, boven/onder) en een fade-in.
- **Speler en afspelen** (`HueLightSession`, `HueMpvFrameSource`): de speler geeft de ruwe
  BGRA-beelden van libmpv door aan de kleurpijplijn, op elke sprong in de tijdbalk na een schok
  (fade-in). Bij afspelen begint de verlichting als het beeld zichtbaar is; bij pauzeren volgt
  het gekozen gedrag, bij stoppen of sluiten wordt de oude toestand hersteld. Bij het starten van
  de app gaat de verlichting aan als het schema dat vraagt, bij afsluiten uit.
- **"Wanneer" en donkertest** (`HueLaunch`, `HueFrameSource`): een schema met begin- en eindtijd
  (stappen van een uur en kwartier) en een donkere drempel; de lichtsensor-terugval is dezelfde
  regel als op Apple. Wijzigen van gebied, profiel of schema stopt de lopende stream netjes en
  start hem opnieuw als dat nodig is.
- **Tests:** `HueLightingTest` dekt de kleurwiskunde, gamutklemming, smoother, flitsbegrenzer,
  zone-indeling, bewegingstracker en aftiteling, het frame-raster uit BGRA, de pakketopbouw van
  HueStream v2, de mDNS-vraag/antwoord-lezer, de "wanneer"-regels en de opslag/kluis; de volledige
  Windows-suite van 320 tests is op de Mac groen.
- **Grenzen en afwijkingen:** de bridge-API is vers 2 (CLIP v2) en de amusementsstream het
  HueStream v2-pakket; de streaming draait in een eigen coroutine, niet op een aparte thread per
  lamp. Het koppelen vraagt dat je binnen dertig seconden op de knop van de bridge drukt. De
  koppeling is niet op Windows gebouwd, niet in CrossOver geprobeerd en niet met een echte bridge
  en lampen getest.

## Wat reeks 13 doet

- **Muziekvideo's** (`data/musicvideo/`, `ui/screens/MusicVideosScreen.kt`): het scherm **Muziek**
  in de zijbalk heeft drie gezichten. **Ontdek** toont de populaire clips van Apple Music (de
  topfeed), de eigen muziekvideo's van je Jellyfin-, Emby- of Trellis-servers, de artiesten en je
  eigen lijsten. **Lijsten** bundelt Bibliotheek, Favorieten en je eigen lijsten, met een lijst
  openen, sorteren (A–Z, Z–A, laatst toegevoegd, meest bekeken), filteren op decennium en letter
  (op artiest of op titel), alles afspelen of shuffelen, een clip uit de lijst halen en een lijst
  verwijderen. **Zoeken** vraagt de Apple-catalogus (iTunes-zoeken) en je eigen bibliotheek en zet
  de treffers in lettersecties; op elke kaart staat waar de clip al staat.
- **Identiteit en catalogus** (`MusicVideoIdentity`, `MusicVideoCatalog`): een clip is
  `musicvideo:itunes:<trackId>` of `musicvideo:youtube:<videoId>`, een artiest
  `artist:itunes:<artistId>`. De catalogus leest de iTunes-zoek-API en de topfeed, houdt de
  verzoeken in een eigen tempo (ongeveer twintig per minuut) en bewaart antwoorden kort in het
  geheugen; de topfeed en eigen clips worden samengevoegd en ontdubbeld op titel en artiest.
- **Lijsten en opslag** (`MusicVideoStore`): Bibliotheek en Favorieten bestaan altijd; eigen
  lijsten maken, hernoemen en verwijderen gaat lokaal. Lijsten, wachtrij, smaak en uitgekeken
  beurten staan in `%APPDATA%\Veyra\musicvideos.json`; streamadressen worden nooit bewaard.
  Favorieten zijn een lijst, "bekeken" telt uitgekeken beurten die minstens tien minuten uit
  elkaar liggen en minstens de helft van de clip duurden (dezelfde regel als Google TV).
- **Slimme shuffle** (`MusicVideoShuffleRule`): de volgorde weegt wat je graag ziet, spreidt
  dezelfde artiest uit en geeft een clip die je net zag zeven dagen rust; clips die je binnen
  twintig seconden wegzapt of overslaat zakken in smaak. Een geschudde lijst begint bij de clip
  die je koos en schudt de rest; "opnieuw schudden" kan ook de hele lijst pakken.
- **Speler** (`MusicVideoPlayer`, `ui/screens/MusicVideoPlayerScreen.kt`): libmpv speelt de hele
  clip van je eigen server of de rest van een geschudde lijst, met de wachtrij als paneel (tikken
  om te springen, een clip eruit halen, alles wissen), vorige/volgende, pauzeren, shuffelen en
  zoeken in de tijdbalk. Vindt de speler geen bron, dan blijft de clip staan met de reden en de
  knop **Bekijk fragment** voor het fragment van dertig seconden uit de Apple-catalogus; een
  fragment speelt af maar telt niet als wegzappen en de rij loopt na een fragment niet door. De
  MTV-kaart met titel en artiest staat in de eerste zes seconden en in de laatste tien seconden van
  een hele clip, niet van een fragment.
- **Home en bediening:** Home krijgt een plank **Muziekvideo's** met de populaire en eigen clips;
  een tik opent het scherm Muziekvideo's. In de speler sluit **Sluiten** of Escape; de privacygate
  verbergt ook hier titels die je in de privémodus verborgen hebt.
- **Tests:** `MusicVideoModelsTest`, `MusicVideoShuffleTest`, `MusicVideoCatalogTest` en
  `MusicVideoStoreTest` dekken identiteit, lijsten, sorteren, filters, MTV-regels, delen,
  schudvolgorde, smaak, het tempo van verzoeken, het lezen van de topfeed, de catalogus met een
  lokale HTTP-server en het bewaren van lijsten, wachtrij, smaak en beurten; de volledige
  Windows-suite van 292 tests is op de Mac groen.
- **Grenzen en afwijkingen:** de Apple-catalogus is een openbare feed en geen ingelogde
  Apple Music-verzameling; eigen lijsten staan op dit toestel en niet in een Kronix-account (die
  koppeling volgt apart); er is geen losse mini-speler onderaan het venster (de speler is een
  volledig scherm met een wachtrijpaneel). Niet op Windows gebouwd, niet in CrossOver geprobeerd en
  niet met een echte mediabibliotheek vol muziekvideo's getest.

## Wat reeks 12 doet

- **Podcasts** (`data/podcast/`, `ui/screens/PodcastsScreen.kt`): abonneren met een feedadres
  (RSS 2.0 met `itunes:`-velden) via de pagina **Toevoegen** of de knop op een lege Home. De lezer
  haalt titel, maker, omschrijving, omslag, onderwerpen en afleveringen (duur, datum, expliciet,
  audio- of video-insluiting) op via SAX met externe entiteiten uit; beschrijvingen worden
  platte tekst. Een feed met een fout halverwege levert nog de afleveringen die ervoor staan.
- **Opslag** (`PodcastStore`): abonnementen, voortgang, wachtrij, volgorde per podcast, "tot hier
  beluisterd", gevolgde aanbieders en afspeelsnelheid staan in `%APPDATA%\Veyra\podcasts.json`;
  de laatst opgehaalde ruwe feed staat in `%APPDATA%\Veyra\podcasts-cache\<hash>.xml`. Wie opzegt
  wist ook voortgang, wachtrij, merkteken, volgorde en die cache.
- **Podcast Index** (`PodcastSearchClient`): met je eigen gratis sleutel en geheim (Instellingen >
  Podcasts, in de Windows Credential Manager en nooit in `podcasts.json`) zoek je op naam of
  onderwerp, krijg je aanbevelingen en "Net uitgebracht" in je taal en land, en kun je aanbieders
  volgen voor "Nieuw van je aanbieders". De client ondertekent met SHA-1 (`X-Auth-Key`,
  `X-Auth-Date`, `Authorization`) en vraagt voor videopodcasts per podcast de nieuwste aflevering
  na. Zonder sleutel blijft feedadres toevoegen en alles daarna gewoon werken; de knop toont dan
  "Zoeken niet ingesteld".
- **Speler** (`PodcastPlayer`): gebruikt dezelfde libmpv als de videospeler, dus geluid en het beeld
  van een videopodcast in hetzelfde venster. Terug 15 s, vooruit 30 s, snelheid (0,8× tot 2×),
  slaaptimer (15/30/60 min of na deze aflevering), automatisch doorspelen, **Volgende** (eerst de
  wachtrij, anders de eerstvolgende nieuwere onbeluisterde aflevering), pauzeren en stoppen.
  Voortgang wordt elke 10 s en bij pauzeren bewaard; "Verder luisteren" toont wat je begon en niet
  afmaakte (vanaf 10 s), "afgelopen" vanaf de laatste 60 s en 90%. De mini-speler onderaan brengt
  je terug naar **Nu bezig**.
- **Mijn podcasts en detail:** "Verder spelen" kiest de laatst beluisterde, de wachtrij of de eerste
  onbeluisterde; de volgorde onder Mijn podcasts is laatst beluisterd, dan wat de laatste twee
  weken uitkwam, dan het gehoorde deel. Op de pagina van een podcast kies je Nieuwste/Oudste/Niet
  beluisterd, vernieuw je, volg je de maker en zeg je op; per aflevering zet je haar in de wachtrij,
  markeer je haar als (niet) beluisterd, wis je de voortgang of zet je "Tot hier beluisterd".
- **Instellingen > Podcasts:** sleutel en geheim invullen of wissen (met een regel over wat naar
  Podcast Index gaat) en een telling van wat er op dit toestel staat; de zoekfunctie van
  Instellingen vindt de pagina op "Podcast Index", "feedadres", "slaaptimer" en "wachtrij".
- **Tests:** `PodcastFeedParserTest` (RSS, fout halverwege, duur/datum/media, platte tekst),
  `PodcastModelsTest` (drempels, merkteken, volgorde, nieuwigheid, bibliotheekvolgorde, feedadres),
  `PodcastStoreTest` (abonneren, bewaren, kluis, wachtrij, merkteken, nieuw ophalen, terugval,
  opzeggen, snelheid, snel spelen) en `PodcastSearchTest` (ondertekening, talen, aanbieders,
  resultaten, video, zoek- en afleveringsverzoeken); de volledige Windows-suite van 256 tests is op
  de Mac groen.
- **Grenzen en afwijkingen:** er is geen meegeleverde Podcast Index-sleutel (de gebruiker vult de
  eigen sleutel in, net als bij MDBList); de vaste aanbiederslijst op Toevoegen is per taal en land
  van Windows ingedeeld in plaats van Apple's lijst; video speelt in het venster (geen los
  beeld-in-beeld). Niet op Windows gebouwd, niet in CrossOver geprobeerd en niet met een echte
  Podcast Index-sleutel of op een telefoonachtige remote-bediening getest.

## Wat reeks 11 doet

- **Simkl-koppeling** (`data/simkl/`, Instellingen > Simkl, scherm Simkl in de zijbalk): Simkl is
  een vrijwillige koppeling en levert geen films of series; bronnen komen altijd uit je eigen
  mediaserver. Je maakt op simkl.com/oauth/applications een gratis app aan van het type
  "TV, devices & command line" en vult alleen de openbare client-id in; die staat, net als het
  token, in de Windows Credential Manager en niet in `simkl.json`. Koppelen gaat met een code op
  simkl.com/pin (`/oauth2/device`, scope `media:read media:write`); als Simkl alleen leesrechten
  geeft, staat delen van kijkvoortgang uit en zegt de app dat. Het token wordt binnen een uur voor
  afloop ververst; een geweigerde verversing of verlopen koppeling ruimt het token op. Op het scherm
  **Simkl** staan "Aan het kijken" en "Wil ik kijken" als gewone titels die de detailpagina openen,
  met zoeken in de lijst; de bibliotheek wordt alleen gelezen als je het scherm opent of op
  "Nu synchroniseren" drukt, nooit op een timer.
- **Kijkvoortgang naar Simkl** (`SimklController.scrobble`, `PlayerScreen`): alleen na een
  expliciete schakelaar en alleen als het token `media:write` heeft. Dezelfde toestandsmachine als
  Trakt meldt `start`, `pause` en `stop` met het percentage, voor films en afleveringen met een
  IMDb- of TMDB-id en niet voor live tv. Geen uitgaande wachtrij: Simkl houdt geen geschiedenis bij
  die een late melding kan herstellen en een oud percentage zou een hervatpunt overschrijven.
- **MDBList** (`data/mdblist/`, Instellingen > MDBList): met je eigen MDBList API-sleutel (weer in
  de kluis) controleert Veyra de sleutel met een proefaanroep en bewaart hem; zonder sleutel doet
  dit niets. Op de titelpagina verschijnen cijfers als chips (IMDb, Rotten Tomatoes, Popcornmeter,
  Metacritic, Letterboxd, Trakt, TMDB en MAL), zes uur bewaard en met terugval op het TMDB-cijfer;
  bij 401/402/403/429 pauzeert de client een half uur. In Instellingen > MDBList kies je tot acht
  lijsten (Mijn lijsten, Populaire lijsten, zoeken op naam, of een mdblist.com-link/nummer) die als
  planken op Home verschijnen; de titels krijgen poster, omschrijving en cijfer uit TMDB.
- **Tests:** `SimklTest` (modellen, bibliotheek, scrobble-body, client met lokale HTTP-server,
  opslag/kluis, sessie, controller) en `MdbListTest` (score-omzetting, lijsten, items, client met
  cache/pauze, opslag, controller); de volledige Windows-suite van 215 tests is op de Mac groen.
- **Grenzen en afwijkingen:** op Windows toont de koppelcode de link als tekst in plaats van een
  QR-code (muis en toetsenbord; Apple TV toont een QR-code). De volwassenfilter op Simkl-titels is
  niet overgenomen. Niet op Windows gebouwd, niet in CrossOver geprobeerd en niet met een echt
  Simkl- of MDBList-account getest.

## Wat reeks 10 doet

- **Vraag Veyra** (`data/ask/AskIntent.kt`, `AskFilter.kt`, `AskEngine.kt`, `ui/screens/AskScreen.kt`):
  een zin als "iets korts en spannends", "een komedie zonder horror", "series zoals Dark",
  "een film met Tom Hanks", "franse misdaadserie uit de jaren 90" of "wat is er nu live op tv?"
  wordt lokaal gelezen (genres, stemmingen, uitsluitingen, landen, decennia, lengte, persoon,
  voorbeeld, sport en live) zonder taalmodel of account. Dezelfde parser en filters als Apple's
  `VeyraAskIntent`/`VeyraAskFilter` en Google TV's `ask/`: TMDB krijgt genres, stemmingen via
  genres en keywords (thriller, horror, romantiek, geschiedenis en muziek bestaan voor series niet
  als genre, wel als keywords), landen, jaren en lengte; films en series komen om de beurt, zonder
  wat je al zag, zonder titels zonder poster of uit de toekomst. Elke titel en elke zender komt met
  de echte reden ("Past bij je vraag (thriller) en is hoog beoordeeld.", "Lijkt op Dark.", "Sport,
  nu op tv."). Vervolgvragen ("Iets anders", "Korter", "Liever een film", "Liever een serie",
  "zonder horror") passen de vorige vraag aan en slaan eerder getoonde titels over. Live tv komt
  uit je eigen IPTV-gids (wat er nu op staat).
- **Verras me** (`data/ask/Surprise.kt`, `ui/screens/SurpriseScreen.kt`): vijf passende,
  gevarieerde titels met de reden eronder ("Je kijkt veel komedie; dit is hoog beoordeeld en je
  hebt het nog niet gezien.", "Lijkt op Dark, dat je keek."). Kandidaten komen uit
  TMDB-aanbevelingen op je laatst bekeken en bewaarde titels, aangevuld met je favorieten en
  kijklijst (en bij een koud begin de populaire titels van dit moment). Wat je al zag, privé
  markeerde of de laatste 30 dagen al kreeg blijft weg; de gewichten komen uit de genres van je
  eigen lijsten. Wat getoond is staat in `surprise-shown.json` (max 200); "Andere suggesties"
  haalt een nieuw lijstje.
- **Grenzen:** "Vraag Veyra" gebruikt de eigen taalregels en geen taalmodel op het apparaat
  (Apple's `VeyraAskUnderstanding` heeft op de Mac een taalmodel; op Windows volgt dat later) en
  "Verras me" heeft nog geen duim-knoppen per kaart die het smaakprofiel bijstellen. De tests
  draaien op de Mac (`AskParserTest`, `AskEngineTest`, `SurpriseTest`); op Windows zelf is nog
  niet gebouwd of geprobeerd.

## Wat reeks 9 doet

- **Koppelen** (`data/trakt/TraktStore.kt`, `TraktClient.kt`, `TraktController.kt`): Trakt is een
  vrijwillige koppeling. Je maakt op trakt.tv/oauth/applications een gratis app aan en vult de
  client-id en het geheim in bij Instellingen > Trakt; die staan in de Windows Credential Manager.
  Koppelen gaat met een code op `auth.trakt.tv` (device-code-stroom); het token wordt in de kluis
  bewaard en binnen een dag voor afloop ververst. De koppeling verbreken trekt het token bij Trakt
  in. Trakt is ook bereikbaar op het eigen scherm **Trakt** in de zijbalk.
- **Trakt-scherm** (`ui/screens/TraktScreen.kt`): tabs voor je kijklijst, verder kijken (afspeelpunten
  en de volgende uitgezonden aflevering per serie, zoals Apple's `mergedWithLocalUpNext`),
  geschiedenis, beoordelingen en eigen lijsten. Titels openen de gewone titelpagina; knoppen zetten
  iets als gezien of ongezien, halen het van de kijklijst, wissen een afspeelpunt, halen een cijfer
  weg, maken of verwijderen een lijst en openen een lijst.
- **Geschiedenis synchroniseren** (`data/trakt/TraktSync.kt`, `WatchHistory.kt`): voltooide
  kijkbeurten met een TMDB-id die nog niet naar Trakt gingen worden in batches van 100 geupload;
  wat Trakt sinds de vorige ronde weet wordt geimporteerd en samengevoegd zonder dubbele (zelfde id
  of zelfde inhoud op hetzelfde moment). Uploaden en importeren hebben elk een eigen schakelaar in
  Instellingen > Trakt; bij het starten en met "Nu synchroniseren" draait een ronde. Een 429 houdt
  alles bij wat nog niet gelukt is en wacht volgens `Retry-After`.
- **Titelpagina** (`DetailScreen.kt`): het hart, de kijklijst-keuze en het cijfer 1–10 gaan naast
  de eigen opslag ook naar Trakt als de koppeling er is. Lukt doorgeven niet, dan blijft de keuze
  op deze pc staan met een melding.
- **Openbare lijsten** (`TraktListDiscovery` in `TraktClient.kt`, `TraktListsSection.kt`): lijsten
  van andere kijkers rond een titel ophalen, met een half uur bewaard en een sortering op likes en
  grootte; "Op Trakt-lijsten" op de titelpagina toont de beste en opent een doorzoekbaar overzicht.
- **Scrobbelen** (`TraktPlaybackScrobbler.kt`, `TraktOutbox.kt`): tijdens het afspelen gaat
  start/pauze/stop naar Trakt; mislukte meldingen wachten in `trakt-outbox.json` (tot 500, zeven
  dagen, met oplopende wachttijd) en gaan vanzelf mee als het netwerk het weer toestaat.
- **Grenzen:** Simkl en MDBList-scores volgen in reeks 11. De koppeling is op de Mac getest met een lokale
  HTTP-server (apparaatcode, kijklijst, synchronisatie, foutpaden) en niet tegen het echte
  Trakt-account.

## Wat reeks 8 doet

- **Icoon** (`app/src/main/resources/icons/veyra.ico`, `icons/veyra-icon-256.png`): het
  Veyra-app-icoon zoals op iPhone, iPad en Mac (`Veyra-iOS/AppIcon.appiconset` en
  `Veyra-macOS/MacAppIcon.appiconset` zijn identiek), met dezelfde maten 16, 24, 32, 48, 64,
  128 en 256 px in de jpackage-installateur (`iconFile` in `app/build.gradle.kts`), in het
  venster (`Window(icon = ...)`) en in het systeemvak voor meldingen. Het merk-icoon uit de
  losse Brand Kit-week is vervangen: dat is niet het logo dat de app op Apple draagt. De merklettertypen (`fonts/VeyraDisplay.ttf`, `fonts/VeyraTagline.ttf`)
  en het startmerk (`branding/LaunchBrandmark.png`) komen uit Apple's branding.
- **Opstartscherm** (`ui/LaunchAnimation.kt`, `theme/VeyraBrandFonts.kt`): over de app heen zoals
  Apple's `LaunchAnimationView` — het merk, VEYRA en "ALL YOUR MEDIA. ONE PLACE." in zilver met
  blauwe gloed, na elkaar in beeld en minimaal 2,6 seconden zichtbaar voordat het uitfadet. De
  animatie wacht tot Home klaar is, met een uiterste grens van 6 seconden. Beweging verminderen
  toont de vaste aanblik zonder in- en uitzoom.
- **Opstarthaken** (`data/updater/SquirrelLifecycle.kt`): Squirrel.Windows/Velopack start de app na
  installeren, bijwerken, verwijderen of verouderen met `--squirrel-install`, `--squirrel-updated`,
  `--squirrel-uninstall` en `--squirrel-obsolete`; de app handelt die af en sluit netjes af.
  `--squirrel-firstrun` start gewoon.
- **Updatecontrole en bijwerken** (`data/updater/AppUpdater.kt`, `UpdateController.kt`,
  `UpdaterLogic.kt`, `UpdaterStore.kt`): bij het opstarten (uit te zetten in Instellingen > Over)
  en met de knop "Controleren op updates" vraagt Veyra de nieuwste uitgave op bij GitHub Releases
  (`AppInfo.LATEST_RELEASE_API`; geen eigen server). Is er een nieuwere versie met een
  Windows-installateur, dan verschijnt een meldingsbalk en toont Instellingen > Over de release.
  Bijwerken downloadt de `.exe`, controleert het SHA-256-controlegetal en de grootte, schrijft
  `update.cmd` naast de installateur en start het stil (`/qn /norestart`) en daarna opnieuw. Een
  versie kan overgeslagen worden (`updater.json`); een eerdere overgeslagen versie is weer te
  melden. Buiten Windows (ontwikkeling) downloadt de knop wel, maar installeert niet.
- **Uitgifte** (`.github/workflows/package-windows.yml`): bouwt de tests en de `.exe`/`.msi` op
  `windows-latest` bij een push naar `main` of een tag `v*`. De versie in `AppInfo.VERSION` en
  `packageVersion` moet gelijk zijn; een test (`AppInfoTest`) controleert dat.
- **Grenzen:** code-ondertekening (EV-certificaat, SmartScreen-opbouw) en een eventuele MSIX/Store-
  uitgave zijn niet in deze reeks gedaan; zie de audit `WINDOWS-FEASIBILITY.md`. De updater is op de
  Mac getest met een lokale HTTP-server (download, controlesom, foutpaden) en niet op Windows zelf
  gedraaid.

## Wat reeks 7 doet

- **Privé** (`data/privacy/PrivacyGate.kt`, `ui/screens/PrivacySettingsSection.kt`): een pincode van
  4 tot 8 cijfers wordt als SHA-256-hash met zout in de kluis bewaard (nooit als tekst). Zolang
  Veyra vergrendeld is, blijven gemarkeerde mediaservers, IPTV-providers, IPTV-categorieën,
  collecties en titels weg uit Home, zoeken, Veyra Now, bibliotheek, bronkeuze, favorieten,
  kijklijst, geschiedenis, collecties en Live tv. Vijf foute pogingen blokkeren het ontgrendelen
  30 seconden; de ontgrendeling geldt tot de app sluit. "Pincode vergeten" zet pincode en
  markeringen terug; bronnen zelf blijven bestaan. Op de titelpagina markeer je een titel met
  "Maak privé".
- **Kluis** (`data/credential/SecretVault.kt`): op Windows gaan de TMDB-token, tokens en
  wachtwoorden van mediaservers, IPTV-wachtwoorden, OpenSubtitles/SubDL/SubSource/TheIntroDB-
  sleutels en de pincode-verifier rechtstreeks naar de Windows Credential Manager via JNA
  (`advapi32.dll`). De JSON-bestanden houden die sleutels leeg; oudere bestanden met een sleutel
  erin worden bij het laden verhuisd. Op macOS/Linux (ontwikkeling en tests) valt de kluis terug op
  een bestand dat alleen de eigenaar kan lezen.
- **Meldingen** (`data/notify/AppNotifier.kt`): herinneringen uit Veyra Now die vandaag uitkomen
  geven één lokale melding via het systeemvak (AWT `SystemTray`), met onthouding per herinnering
  over herstarts heen. Privé-titels blijven in de melding ongenoemd.
- **Instellingen met zoeken** (`data/settings/SettingsSearch.kt`, `SettingsScreen.kt`): negen
  pagina's (Algemeen, Afspelen, Bronnen, Live tv, Sport, Privé, Data, Sneltoetsen, Over) met een
  zoekveld dat accent- en hoofdletterongevoelig naar de juiste pagina verwijst. Algemeen krijgt
  tekstgrootte (Klein tot Extra groot, via Compose `LocalDensity`) en meldingsschakelaars;
  Afspelen bundelt aftelklok, overslaan, talen, ondertitelmodus en de ondertitelbronnen.
- **Sneltoetsen** (`data/shortcuts/Shortcuts.kt`, `VeyraRoot.kt`): Ctrl+1..9 voor de vaste
  schermen, Ctrl+L Live tv, Ctrl+F zoeken, Ctrl+, Instellingen, Ctrl+Shift+S Sport,
  Ctrl+Shift+L vergrendelen, Alt+Links/Esc terug en F11 volledig scherm. Knoppen en chips tonen een
  focusrand voor toetsenbordnavigatie.

## Wat reeks 6 doet

- **Sport** (`data/sports/`, `ui/screens/SportsScreen.kt`): wedstrijden per dag uit alle aangezette
  ESPN-competities (voetbal, American football en basketbal, inclusief de college-conferenties en
  de Top 25), met gisteren tot en met vijf dagen vooruit en Vandaag/Morgen/Gisteren als dagskeuzen.
  Filteren op Alles, Live, Programma en Uitslagen, zoeken op team of competitie, "Alleen favorieten",
  live-standen met situatie, time-outs en kaarten, en de Highlights-rij bovenaan.
- **Jouw teams en competities**: favoriete teams met hun eerstvolgende wedstrijd, aangezette
  competities met het aantal live wedstrijden, en een competitiedetailscherm met programma, stand
  (voetbal: G/+/-/Pnt; Amerikaans: W-V/%/Reeks), de AP Top 25-peiling voor College Football en
  het nieuws van de competitie.
- **Teampagina en wedstrijddetail**: seizoenwedstrijden en -resultaten, selectie per positiegroep,
  nieuws, stand en selectie, en het wedstrijddetail met statistieken naast elkaar, verloop
  (keyEvents/scoringPlays/commentaar), opstellingen of leiders, en samenvattingen (highlights) die
  in de libmpv-speler afspelen.
- **TheSportsDB-aanvulling** (`TheSportsDbClient`, `SportsBadgeStore`): ontbrekende teamlogo's
  worden naam voor naam bijgewerkt en één keer bewaard in `%APPDATA%\Veyra\sports-badges.json`.
- **Sportinstellingen** (Instellingen → Sport): teams zoeken in ESPN's teamlijst en TheSportsDB,
  sporten en competities aan- of uitzetten, teamlogo's aanvullen en uitslagen verbergen
  (spoilerbeveiliging). Alles staat in `%APPDATA%\Veyra\sports.json`.
- **Tests:** `EspnParsersTest` en `SportsLogicTest` dekken de scoreboard-, team-, stand-, nieuws-,
  wedstrijddetail-, seizoen-, selectie- en peilinglezing, de TheSportsDB-zoekfunctie, de
  rekenregels van het Sport-scherm (highlights, filters, ontdubbeling, badges, spoilerbeveiliging,
  samenvoegen en dagkeuze) en de opslag van favorieten, competities, logo's en voorkeuren.

## Bouwen en draaien

Vereist **JDK 21** (zelfde als Strands meegelinkte runtime). De Gradle-wrapper gebruikt Gradle
9.6.0, dezelfde als de Google TV-bouw.

Op Windows (PowerShell of cmd), vanuit deze map:

```powershell
.\gradlew.bat :app:run          # de app starten
.\gradlew.bat :app:test         # de unit-tests
.\gradlew.bat :app:packageExe   # installateur: app\build\compose\binaries\main\exe\Veyra-0.7.0.exe
.\gradlew.bat :app:packageMsi   # MSI: app\build\compose\binaries\main\msi\
```

Op de Mac (ontwikkeling, dezelfde Compose-desktop-app maar dan voor macOS):

```bash
./gradlew :app:run
./gradlew :app:test
```

De Windows-installateur zelf moet op Windows gebouwd worden: jpackage maakt alleen een
installateur voor het systeem waarop het draait. Er is hier geen Windows-machine, dus de
Windows-build en de eerste proef op Windows zijn voor Stijn.

Op GitHub doet de workflow `.github/workflows/package-windows.yml` dat automatisch: op
`windows-latest` draaien de tests en `:app:packageExe`/`:app:packageMsi`, en de `.exe` en `.msi`
komen als artifact `Veyra-windows-installateur` bij de workflow-run klaar (handmatig via
**Actions → Windows-installateur → Run workflow**, of bij een push naar `main` of een tag `v*`).
De workflow draait pas als deze repo op GitHub staat en gepusht is.

## Instellingen en sleutels

Het TMDB-token is geen developer-geheim in de repo; het staat in Instellingen en in de lokale
`settings.json`. Commit geen `settings.json`, `local.properties` of sleutels.

## Bronindeling

```
app/src/main/kotlin/com/veyra/windows/
  Main.kt                 venster en applicatie
  theme/VeyraTheme.kt     VeyraColors, VeyraFrame, VeyraBackground, VeyraBrandMark, thema
  data/
    AppPaths.kt           mappen per besturingssysteem (%APPDATA%\Veyra)
    AppInfo.kt            naam, versie, uitgifte-adressen
    updater/              opstarthaken (Squirrel/Velopack), updatecontrole, download, installatie
    AppSettings.kt        instellingen + SettingsStore (JSON)
    CatalogItem.kt        titelmodel, TMDB-beeld-URL's
    TmdbClient.kt         TMDB catalogus (trending, populair, zoeken)
    ImageStore.kt         beelden laden en decoderen (OkHttp + Skia)
    personal/             favorieten, kijklijst, cijfers, collecties, kijkgeschiedenis (4a), Veyra Now (4b), back-up (4c)
    iptv/                 M3U/Xtream/XMLTV, Live tv-opslag, gidsregels, mappen, multiview, foutenherstel (5)
    sports/               ESPN-parsers, client, opslag, logica en TheSportsDB-badges (6)
    playback/             ondertitels, voortgang, skipmarkers, spelerinstellingen
    servers/              mediaservers, bibliotheek, bronnen en filters
    trakt/                Trakt-koppeling: client, sleutels in de kluis, geschiedenissync, openbare lijsten, scrobbler en wachtrij
    ask/                  Vraag Veyra en Verras me: zinslezer, filters, zoekmotor, kiezer en getoonde titels
  playback/mpv/           libmpv C-API via JNA, gebeurtenissen en software-render naar Skia
      ServerModels.kt, ServerStore.kt, ServerHttp.kt
      JellyfinClient.kt   Jellyfin, Emby en Trellis
      PlexClient.kt       Plex
      WebDavClient.kt, WebDavLibrary.kt, WebDavDigestAuth.kt, WebDavNameParser.kt
      MediaServerConnector.kt, LibraryService.kt, SourceResolver.kt
      FormatFilters.kt, SourceOrder.kt, DerivedItemIds.kt, LibraryModels.kt
  ui/
    VeyraRoot.kt          zijbalk + bestemmingen + detailnavigatie
    Sidebar.kt            vaste zijbalk
    VeyraDestination.kt   bestemmingen en hun reeks
    VeyraComponents.kt    knoppen, invoerveld, kader, koppen, laden
    PosterCard.kt         posterkaart
    RemoteImage.kt        afbeelding met plaatshouder
    PlaybackTarget.kt     titel of bibliotheekitem als bronvraag
    screens/              Home, Films/Series, Bibliotheek, Afleveringen, Zoeken, Detail,
                          Selecteer bron, Instellingen (met serverbeheer), plaatshouder
```
