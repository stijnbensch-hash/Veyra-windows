# Veyra voor Windows

De Windows-versie van Veyra, als eigen desktop-app op **Compose Multiplatform (desktop)** in Kotlin.
De Apple-app (`~/Developer/Veyra`, SwiftUI) en de Google TV-app (`Veyra-google-tv`, Kotlin/Compose)
blijven hun eigen bron; deze map is de derde client en volgt Apple op functies en vormgeving.

Dit is **reeks 1** van een grote reeks: het fundament en de catalogus. De volledige volgorde staat
in [REEKSEN.md](REEKSEN.md).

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
dezelfde DLL-aanpak en de LGPL-vermelding in de app. Squirrel.Windows (zelf-update met
`releasify`) volgt in reeks 8; tot dan maakt Gradle een gewone installateur.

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

Wat er nog **niet** is: eigen servers, afspelen, Live tv, Veyra Now, sport, Kronix, Trakt, enz.
De andere zijbalkitems tonen nu een korte uitleg in welke reeks ze komen.

## Bouwen en draaien

Vereist **JDK 21** (zelfde als Strands meegelinkte runtime). De Gradle-wrapper gebruikt Gradle
9.6.0, dezelfde als de Google TV-bouw.

Op Windows (PowerShell of cmd), vanuit deze map:

```powershell
.\gradlew.bat :app:run          # de app starten
.\gradlew.bat :app:test         # de unit-tests
.\gradlew.bat :app:packageExe   # installateur: app\build\compose\binaries\main\exe\Veyra-0.1.0.exe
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
    AppSettings.kt        instellingen + SettingsStore (JSON)
    CatalogItem.kt        titelmodel, TMDB-beeld-URL's
    TmdbClient.kt         TMDB catalogus (trending, populair, zoeken)
    ImageStore.kt         beelden laden en decoderen (OkHttp + Skia)
  ui/
    VeyraRoot.kt          zijbalk + bestemmingen + detailnavigatie
    Sidebar.kt            vaste zijbalk
    VeyraDestination.kt   bestemmingen en hun reeks
    VeyraComponents.kt    knoppen, invoerveld, kader, koppen, laden
    PosterCard.kt         posterkaart
    RemoteImage.kt        afbeelding met plaatshouder
    screens/              Home, Films/Series, Zoeken, Detail, Instellingen, plaatshouder
```
