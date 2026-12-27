# Veyra-windows — afspraken

- Dit is de Windows-port van Veyra (Compose Multiplatform desktop, Kotlin, Gradle) naast de
  Apple-app (`~/Developer/Veyra`) en de Google TV-app (`/Volumes/Stijn/Developer/Veyra-google-tv/AndroidTV`).
  Werk uitsluitend in deze map; pas Apple, Google TV, Samsung Tizen, Kronix en VeyraHub niet aan,
  behalve de werklogregel in `VeyraHub/docs/plans/VEYRA-AI-WERKLOG.md` die bij een commit hoort.
- Apple (`Shared/`) is de bron van waarheid voor functies en vormgeving. Google TV's `PARITY.md`
  en `PORT-STATUS.md` zijn de werkkaart. Nieuwe functies komen per **reeks** (zie `REEKSEN.md`).
- **Niet pushen, niet uitrollen, niet ondertekenen** zonder expliciete opdracht in het gesprek.
- **Eén wijziging, één commit**, boodschap in het Nederlands in de vorm van de geschiedenis
  ("wat er anders is", geen `fix`/`update`), lichaam met de aanleiding, de grens en wat er
  gecontroleerd is — en eerlijk wat niet gebouwd/gedraaid is.
- **Geen build- of compileercontrole forceren.** Stijn bouwt en test zelf (op Windows of in de
  IDE). Lees de aangeraakte bron, controleer imports/typen/call sites en meld wat je niet kon
  controleren. Alleen `go`/`python3` hulpmiddelen van de hub vallen buiten deze regel.
- **Geen sleutels in git.** Het TMDB-token staat in Instellingen/`settings.json`, nooit in de
  repo; `local.properties`, `build/`, `.gradle/` en `.idea/` blijven buiten git.
- **UI-teksten in het Nederlands**, waar mogelijk dezelfde zinnen als Apple.
- Werklog: na een reeks een regel bijwerken in `VeyraHub/docs/plans/VEYRA-AI-WERKLOG.md` en die
  in dezelfde VeyraHub-commit meenemen als de code-commit in deze repo (twee commits, één
  werklogletter, zelfde W-nummer).
