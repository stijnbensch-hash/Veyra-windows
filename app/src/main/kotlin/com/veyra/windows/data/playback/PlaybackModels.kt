package com.veyra.windows.data.playback

import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.credential.SecretKeys
import com.veyra.windows.data.credential.SecretVault
import com.veyra.windows.data.credential.SecretVaults
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.text.Normalizer
import java.util.Locale

/**
 * De talen die de speler kent (Apple: `PlaybackLanguageOption`, Google TV: `PlaybackLanguage`).
 * De oorspronkelijke taal betekent: de taal waarin de titel gemaakt is (TMDB's `original_language`),
 * niet het spoor dat het bestand vooraan zet (Apple's `VeyraOriginalLanguage`, 27 december 2026).
 */
enum class PlaybackLanguage(val label: String, val codes: Set<String>, private val names: List<String>) {
    Original("Oorspronkelijke taal", emptySet(), emptyList()),
    Dutch("Nederlands", setOf("nl", "nld", "dut"), listOf("dutch", "nederlands", "nederlandse", "vlaams", "flemish")),
    English("Engels", setOf("en", "eng"), listOf("english", "engels", "engelse")),
    French("Frans", setOf("fr", "fra", "fre"), listOf("french", "francais", "frans", "franse")),
    German("Duits", setOf("de", "deu", "ger"), listOf("german", "deutsch", "duits", "duitse")),
    Spanish("Spaans", setOf("es", "spa"), listOf("spanish", "espanol", "spaans", "spaanse"));

    /** De eerste taalcode zoals OpenSubtitles, SubDL en SubSource die vragen. */
    val primaryCode: String
        get() = codes.firstOrNull { it.length == 2 } ?: name.lowercase(Locale.ROOT)

    fun matches(code: String?, name: String?): Boolean {
        if (this == Original) return false
        val normalized = code?.trim()?.lowercase(Locale.ROOT)?.replace('_', '-')?.substringBefore('-')
        if (normalized in codes) return true
        val expected = normalizeText(name)
        return expected.isNotEmpty() && names.any { it in expected }
    }

    companion object {
        private fun normalizeText(text: String?): String =
            Normalizer.normalize(text.orEmpty(), Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")
                .lowercase(Locale.ROOT)
    }
}

/** Apple: `SubtitleMode` / Google TV: `SubtitleMode`. */
enum class SubtitleMode(val label: String) {
    Off("Uit"),
    ForcedOnly("Alleen verplichte ondertitels"),
    Full("Volledige ondertitels"),
    MatchAudio("Automatisch bij vreemde taal"),
}

/** Apple: `PlaybackMaxBitrateOption` — het bitrateplafond voor Plex- en Jellyfin-bronnen. */
@Serializable
enum class MaxBitrateOption(val kbps: Int, val label: String) {
    Unlimited(0, "Geen grens (direct afspelen)"),
    Mbps4(4_000, "4 Mbps"),
    Mbps8(8_000, "8 Mbps"),
    Mbps12(12_000, "12 Mbps"),
    Mbps20(20_000, "20 Mbps"),
    Mbps40(40_000, "40 Mbps"),
}

/**
 * Weergave van tekstondertitels (Apple: `VeyraSubtitleSize`, `VeyraSubtitlePosition`,
 * `VeyraSubtitleBackground`): grootte, plaatsing en achtergrond van de ondertitel in de speler.
 */
@Serializable
enum class SubtitleSize(val label: String, val multiplier: Double) {
    Small("Klein", 0.82),
    Normal("Normaal", 1.0),
    Large("Groot", 1.22),
}

@Serializable
enum class SubtitlePosition(val label: String, val subPos: Int) {
    Low("Laag", 96),
    Standard("Standaard", 91),
    High("Hoog", 84),
}

@Serializable
enum class SubtitleBackground(val label: String, val color: String, val box: Boolean) {
    None("Geen", "#00000000", false),
    Subtle("Subtiel", "#6B000000", true),
    Strong("Donker", "#B3000000", true),
}

/** Apple: `VeyraSubtitleHearingPreference` / Google TV: `SubtitleHearing`. */
enum class HearingPreference(val label: String) {
    Allow("Ook tonen"),
    Avoid("Liever niet"),
    Prefer("Liever wel");

    fun keeps(hearingImpaired: Boolean): Boolean = this != Avoid || !hearingImpaired

    companion object {
        fun of(raw: String?): HearingPreference = entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: Avoid
    }
}

/**
 * De afspeelkeuzes van de kijker (Apple: `PlaybackSettingsDefaults`, Google TV: `PlaybackSettings`).
 * Bewaard in `%APPDATA%\Veyra\playback-settings.json`, naast `settings.json` en `servers.json`.
 */
@Serializable
data class PlaybackSettings(
    val autoNext: Boolean = true,
    /** "Eerste bron automatisch selecteren": korte aftelling in "Selecteer bron" (Apple: `playback.autoSelectFirstSource`). */
    val autoSelectFirstSource: Boolean = false,
    /** "Aftelling voor volgende aflevering" (Apple: `playback.autoPlayNextCountdown`): uit = geen aftelklok, meteen de volgende. */
    val nextEpisodeCountdown: Boolean = true,
    /** "Details overslaan bij verdergaan" (Apple: `playback.skipContinueWatchingDetails`): meteen spelen vanaf Home. */
    val skipContinueWatchingDetails: Boolean = false,
    /** "Vergelijkbaar tonen na het kijken" (Apple: `playback.similarAfterWatch`): venster na een uitgekeken titel. */
    val similarAfterWatch: Boolean = true,
    /** "Intro-kaart voor het afspelen" (Apple: `veyra.playback.introCard`, standaard aan): laadscherm van de speler. */
    val introCard: Boolean = true,
    /** "Onbetrouwbare bronnen lager zetten" (Apple: `playback.sourceReliability`, standaard aan). */
    val sourceReliability: Boolean = true,
    /** "Bronnen met een andere titel markeren" (Apple: `playback.sourceTitleCheck`, standaard aan). */
    val sourceTitleCheck: Boolean = true,
    val countdownSeconds: Int = 10,
    val showSkipButtons: Boolean = true,
    /** Segmenttypes die stil worden overgeslagen: namen van [SkipSegmentType]. */
    val autoSkip: Set<String> = emptySet(),
    val hiddenSkipButtons: Set<String> = emptySet(),
    val audioLanguage: PlaybackLanguage = PlaybackLanguage.Original,
    val audioFallback: PlaybackLanguage = PlaybackLanguage.English,
    val subtitleLanguage: PlaybackLanguage = PlaybackLanguage.Dutch,
    val subtitleFallback: PlaybackLanguage = PlaybackLanguage.English,
    val subtitleMode: SubtitleMode = SubtitleMode.ForcedOnly,
    /** "Bitrateplafond" (Apple: `playback.maxStreamingBitrate`, standaard uit). */
    val maxStreamingBitrate: MaxBitrateOption = MaxBitrateOption.Unlimited,
    val subtitleDelaySeconds: Double = 0.0,
    /** "Automatisch gelijkzetten" (Apple: `VeyraSubtitleAutoSync`, standaard aan). */
    val subtitleAutoSync: Boolean = true,
    /** Weergave van tekstondertitels (Apple: `SubtitleAppearanceDefaults`): maat, plaatsing, achtergrond en schaduw. */
    val subtitleSize: SubtitleSize = SubtitleSize.Normal,
    val subtitlePosition: SubtitlePosition = SubtitlePosition.Low,
    val subtitleBackground: SubtitleBackground = SubtitleBackground.Subtle,
    val subtitleShadow: Boolean = true,
    val subtitleHearing: HearingPreference = HearingPreference.Avoid,
    val onlineSkipMarkers: Boolean = true,
    val openSubtitlesApiKey: String = "",
    val subDLKey: String = "",
    val subSourceKey: String = "",
    val introDbApiKey: String = "",
    val volume: Int = 100,
    /**
     * Vaste afspeelsnelheid (Apple: `VeyraPlaybackRateOption`, `playback.defaultRate`): elke film en
     * aflevering begint op deze snelheid; een zender houdt altijd zijn eigen tempo.
     */
    val defaultRate: Float = 1.0f,
    /** Audiovertraging in milliseconden; positief = het geluid komt later (Apple: `VeyraAudioDelay`). */
    val audioDelayMs: Int = 0,
    /** Geluidsvorming in het Audiomenu (Apple: `VeyraSoundShapingSettings`). */
    val nightMode: Boolean = false,
    val dialogueLift: Boolean = false,
    /**
     * Meerkanaalsgeluid naar stereo (Apple: "Meerkanaals naar stereo"). Op Windows standaard aan:
     * zonder downmix verdwijnt bij 5.1-bronnen het middenkanaal (de stemmen) op een stereo-uitvoer
     * en blijft alleen achtergrondgeluid over. De kijker kan het in het Audiomenu uitzetten.
     */
    val downmixStereo: Boolean = true,
    val downmixLtRt: Boolean = false,
    /**
     * Is de eenmalige overstap naar stereo-als-standaard al toegepast? Oudere bestanden hebben
     * `downmixStereo: false` als standaardwaarde opgeslagen; die zetten we één keer op aan, waarna
     * een eigen keuze (weer uit) bewaard blijft.
     */
    val stereoDefaultApplied: Boolean = false,
) {
    val countdown: Int get() = if (countdownSeconds in COUNTDOWNS) countdownSeconds else 10

    fun showsSkip(type: SkipSegmentType): Boolean = showSkipButtons && type.name !in hiddenSkipButtons

    fun shouldAutoSkip(type: SkipSegmentType): Boolean = type.name in autoSkip

    fun togglingSkipButton(type: SkipSegmentType): PlaybackSettings =
        copy(hiddenSkipButtons = if (type.name in hiddenSkipButtons) hiddenSkipButtons - type.name else hiddenSkipButtons + type.name)

    fun togglingAutoSkip(type: SkipSegmentType): PlaybackSettings =
        copy(autoSkip = if (type.name in autoSkip) autoSkip - type.name else autoSkip + type.name)

    fun nextCountdown(): PlaybackSettings {
        val next = COUNTDOWNS[(COUNTDOWNS.indexOf(countdown) + 1) % COUNTDOWNS.size]
        return copy(countdownSeconds = next)
    }

    val hasSubtitleSource: Boolean
        get() = openSubtitlesApiKey.isNotBlank() || subDLKey.isNotBlank() || subSourceKey.isNotBlank()

    /** De gekozen vaste snelheid, of 1× als er iets ongeldigs in het bestand staat. */
    val effectiveDefaultRate: Float get() = defaultRate.takeIf { it in DEFAULT_RATES } ?: 1f

    companion object {
        val COUNTDOWNS = listOf(5, 10, 15, 20)
        /** De keuzes voor de vaste afspeelsnelheid, zoals Apple's `VeyraPlaybackRateOption`. */
        val DEFAULT_RATES = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
    }
}

class PlaybackSettingsStore(
    private val file: Path = AppPaths.dataDir().resolve("playback-settings.json"),
    private val vault: SecretVault = SecretVaults.platform(file.toAbsolutePath().parent),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun load(): PlaybackSettings {
        val parsed = runCatching {
            if (Files.exists(file)) json.decodeFromString<PlaybackSettings>(Files.readString(file)) else PlaybackSettings()
        }.getOrDefault(PlaybackSettings())
        var migrated = false
        fun secret(key: String, legacy: String): String {
            val stored = vault.get(key)?.takeIf { it.isNotBlank() }
            if (stored != null) return stored
            if (legacy.isNotBlank()) {
                runCatching { vault.put(key, legacy) }
                migrated = true
            }
            return legacy
        }
        val withSecrets = parsed.copy(
            openSubtitlesApiKey = secret(SecretKeys.OPEN_SUBTITLES, parsed.openSubtitlesApiKey),
            subDLKey = secret(SecretKeys.SUBDL, parsed.subDLKey),
            subSourceKey = secret(SecretKeys.SUBSOURCE, parsed.subSourceKey),
            introDbApiKey = secret(SecretKeys.INTRODB, parsed.introDbApiKey),
        )
        val loaded = if (withSecrets.stereoDefaultApplied) {
            withSecrets
        } else {
            // Oude installatie: één keer stereo als standaard zetten. Daarna telt de keuze van de kijker.
            migrated = true
            withSecrets.copy(downmixStereo = true, stereoDefaultApplied = true)
        }
        if (migrated) runCatching { writeFile(loaded) }
        return loaded
    }

    fun save(settings: PlaybackSettings) {
        fun store(key: String, value: String) {
            runCatching {
                if (value.isNotBlank()) vault.put(key, value.trim()) else vault.delete(key)
            }
        }
        store(SecretKeys.OPEN_SUBTITLES, settings.openSubtitlesApiKey)
        store(SecretKeys.SUBDL, settings.subDLKey)
        store(SecretKeys.SUBSOURCE, settings.subSourceKey)
        store(SecretKeys.INTRODB, settings.introDbApiKey)
        writeFile(settings)
    }

    private fun writeFile(settings: PlaybackSettings) {
        Files.createDirectories(file.parent)
        Files.writeString(
            file,
            json.encodeToString(
                settings.copy(
                    openSubtitlesApiKey = "",
                    subDLKey = "",
                    subSourceKey = "",
                    introDbApiKey = "",
                ),
            ),
        )
    }

    val path: Path get() = file
}

/**
 * Wat de naam van een spoor zegt als de vlag ontbreekt (Apple's `VeyraSubtitleName`, `d8900ebc`):
 * "Verplicht" in tientallen talen betekent forced, en SDH/CC/HI/slechthorend betekent een spoor
 * voor doven en slechthorenden. mpv geeft voor ingebakken sporen geen hearing-impaired-vlag, dus
 * de naam is de enige bron.
 */
object SubtitleName {
    private val FORCED_WORDS = listOf(
        "forced", "geforceerd", "forcé", "forcee", "erzwungen", "forzado", "forzati", "forced-only",
    )
    private val NON_DESCRIPTIVE = listOf(
        "non sdh", "non-sdh", "nonsdh", "non hi", "non-hi", "nonhi", "hi remove", "sdh remove",
    )
    private val DESCRIPTIVE_TOKENS = setOf("sdh", "cc", "hi")
    private val DESCRIPTIVE_PHRASES = listOf(
        "hearing impaired", "hard of hearing", "closed caption", "slechthorend", "doof", "geluidsbeschrijving",
    )
    private val WORD = Regex("[\\p{L}\\p{N}]+")

    fun isForced(flag: Boolean, name: String?): Boolean {
        if (flag) return true
        val lower = name?.lowercase(Locale.ROOT)?.trim().orEmpty()
        if (lower.isEmpty()) return false
        return FORCED_WORDS.any { it in lower }
    }

    fun isHearingImpaired(name: String?): Boolean {
        val lower = name?.lowercase(Locale.ROOT)?.trim().orEmpty()
        if (lower.isEmpty()) return false
        if (NON_DESCRIPTIVE.any { it in lower }) return false
        if (DESCRIPTIVE_PHRASES.any { it in lower }) return true
        val tokens = WORD.findAll(lower).map { it.value }.toSet()
        return tokens.any { it in DESCRIPTIVE_TOKENS }
    }
}

/** Eén audiotrack of ingebakken ondertitel, zoals de taalkeuze hem nodig heeft. */
data class TrackDescriptor(
    val language: String?,
    val title: String? = null,
    val forced: Boolean = false,
    /** Aantal kanalen van een audiotrack; `null` als de speler het niet weet. */
    val channels: Int? = null,
    /** Of de muxer dit spoor als standaardspoor markeert. */
    val isDefault: Boolean = false,
    /** SDH: ondertitels voor doven en slechthorenden (flag of naam, Apple's `isHearingImpaired`). */
    val hearingImpaired: Boolean = false,
)

/**
 * De volgorde waarin de speler een audiotrack en een ondertitel kiest (Apple: `PlaybackAudioLanguages`,
 * `VeyraNativeTrackChoice` / Google TV: `PlaybackLanguages`). Alleen kiezen; het aanroepen van de
 * speler gebeurt in het speler-scherm.
 */
object PlaybackLanguages {
    data class SubtitleChoice(val trackIndex: Int?, val disabled: Boolean)

    /**
     * De index van de gekozen audiotrack, of null als de bron zelf mag bepalen.
     * [originalLanguage] is TMDB's `original_language`: bij "Oorspronkelijke taal" wint het spoor in
     * die taal; is de taal onbekend of ligt ze niet in het bestand, dan blijft het standaardspoor van
     * de bron staan (Apple's `VeyraNativeTrackChoice.bestAudio`).
     */
    fun audioTrackIndex(
        tracks: List<TrackDescriptor>,
        settings: PlaybackSettings,
        rememberedLanguage: String? = null,
        originalLanguage: String? = null,
    ): Int? {
        if (tracks.isEmpty()) return null
        val surroundCapable = !settings.downmixStereo
        val remembered = canonicalCode(rememberedLanguage)
        if (remembered != null) {
            pick(tracks.withIndex().filter { sameLanguage(it.value.language, remembered) }, surroundCapable)
                ?.let { return it.index }
        }
        if (settings.audioLanguage == PlaybackLanguage.Original) {
            val original = canonicalCode(originalLanguage) ?: return null
            return pick(
                tracks.withIndex().filter { sameLanguage(it.value.language, original) },
                surroundCapable,
            )?.index
        }
        pick(
            tracks.withIndex().filter { settings.audioLanguage.matches(it.value.language, it.value.title) },
            surroundCapable,
        )?.index?.let { return it }
        return pick(
            tracks.withIndex().filter { settings.audioFallback.matches(it.value.language, it.value.title) },
            surroundCapable,
        )?.index
    }

    /**
     * Het beste spoor binnen één taal: geen commentaar of audiobeschrijving, kanaalaantal passend bij
     * de uitvoer, en bij een gelijkspel het standaardspoor en anders het eerste spoor van het bestand.
     */
    private fun pick(
        candidates: List<IndexedValue<TrackDescriptor>>,
        surroundCapable: Boolean,
    ): IndexedValue<TrackDescriptor>? {
        if (candidates.isEmpty()) return null
        val plain = candidates.filterNot { isCommentary(it.value) }
        val pool = if (plain.isEmpty()) candidates else plain
        fun score(track: TrackDescriptor): Pair<Int, Int> {
            val channels = track.channels ?: 2
            val suitability = if (surroundCapable) minOf(channels, 8) else if (channels <= 2) 8 else maxOf(0, 8 - channels)
            return suitability to if (track.isDefault) 1 else 0
        }
        var best = pool.first()
        for (candidate in pool.drop(1)) {
            val a = score(candidate.value)
            val b = score(best.value)
            if (a.first > b.first || (a.first == b.first && a.second > b.second)) best = candidate
        }
        return best
    }

    private fun isCommentary(track: TrackDescriptor): Boolean {
        val name = track.title?.lowercase(Locale.ROOT).orEmpty()
        return COMMENTARY_WORDS.any { it in name }
    }

    private val COMMENTARY_WORDS = listOf(
        "commentary", "commentaar", "audio description", "audiodescriptie", "descriptive",
    )

    private fun normalizeCode(raw: String?): String? =
        raw?.trim()?.lowercase(Locale.ROOT)?.replace('_', '-')?.substringBefore('-')?.takeIf { it.isNotEmpty() }

    /** Brengt ISO 639-1 en 639-2/B (en veelvoorkomende talen) naar één code. */
    private fun canonicalCode(raw: String?): String? {
        val code = normalizeCode(raw) ?: return null
        return LANGUAGE_CODES[code] ?: code
    }

    /** Apple's `VeyraLanguageCode.normalized`: een tweeletterige code voor bekende talen, anders de kleine letters. */
    fun normalizedLanguage(raw: String?): String? = canonicalCode(raw)

    /** "en" en "eng" zijn dezelfde taal; een onbekende code matcht alleen exact. */
    private fun sameLanguage(trackLanguage: String?, remembered: String): Boolean {
        val code = canonicalCode(trackLanguage) ?: return false
        val wanted = canonicalCode(remembered) ?: return false
        return code == wanted
    }

    private val LANGUAGE_CODES: Map<String, String> = buildMap {
        fun add(canonical: String, vararg codes: String) {
            for (code in codes) put(code, canonical)
        }
        add("nl", "dut", "nld")
        add("en", "eng")
        add("fr", "fre", "fra")
        add("de", "ger", "deu")
        add("es", "spa")
        add("it", "ita")
        add("pt", "por")
        add("sv", "swe")
        add("no", "nor", "nb", "nob")
        add("da", "dan")
        add("fi", "fin")
        add("is", "ice", "isl")
        add("pl", "pol")
        add("cs", "cze", "ces")
        add("sk", "slo", "slk")
        add("hu", "hun")
        add("ro", "rum", "ron")
        add("ru", "rus")
        add("uk", "ukr")
        add("bg", "bul")
        add("el", "gre", "ell")
        add("tr", "tur")
        add("ar", "ara")
        add("he", "heb", "iw")
        add("fa", "per", "fas")
        add("hi", "hin")
        add("ja", "jpn")
        add("ko", "kor")
        add("zh", "chi", "zho", "cmn")
        add("th", "tha")
        add("vi", "vie")
        add("id", "ind")
        add("ms", "may", "msa")
        // Apple's `VeyraLanguageCode` (27 december 2026, c587014e): een bestand noemt de
        // drieletterige vorm, TMDB de tweeletterige; zonder deze regels zijn dat twee talen.
        add("no", "nn", "nno")
        add("sl", "slv")
        add("hr", "hrv")
        add("sr", "srp")
        add("et", "est")
        add("lv", "lav")
        add("lt", "lit")
        add("ca", "cat")
        add("eu", "eus", "baq")
        add("gl", "glg")
        add("ga", "gle")
        add("cy", "cym", "wel")
        add("ka", "kat", "geo")
        add("ta", "tam")
        add("te", "tel")
        add("ml", "mal")
        add("bn", "ben")
        add("zh", "cn", "yue")
    }

    /**
     * Welke ingebakken ondertitel automatisch aan moet, of "geen". Een spoor met alleen verplichte
     * regels telt in de modus "Volledige ondertitels" of "Automatisch bij vreemde taal" niet als
     * ondertitel: het laat het beeld vrijwel leeg en mag een volledig spoor niet tegenhouden (Apple,
     * 27 december 2026).
     */
    fun subtitleChoice(
        tracks: List<TrackDescriptor>,
        audio: TrackDescriptor?,
        settings: PlaybackSettings,
        rememberedSubtitle: String? = null,
        habit: SubtitleHabit? = null,
    ): SubtitleChoice {
        // Het beste volledige spoor binnen één taal (Apple's `VeyraNativeTrackChoice.bestFull`):
        // geen verplichte regels of commentaar, en een schoon spoor gaat voor een SDH-spoor.
        // Bij een gelijke stand houdt het eerste spoor (de volgorde van het bestand) de voorkeur.
        fun bestFull(matches: (TrackDescriptor) -> Boolean): Int? {
            val matching = tracks.indices.filter { index ->
                val track = tracks[index]
                matches(track) && !track.forced && !isCommentary(track)
            }
            if (matching.isEmpty()) return null
            val clean = matching.filterNot { tracks[it].hearingImpaired }
            return (clean.ifEmpty { matching }).first()
        }
        // De eigen keuze voor deze titel (of serie), ook "uit", gaat voor de automatische stand
        // (Apple's `chooseSubtitle`: de onthouden keuze staat vóór `autoSelect`).
        if (!rememberedSubtitle.isNullOrEmpty()) {
            if (rememberedSubtitle == SubtitleHabit.OFF) return SubtitleChoice(null, disabled = true)
            // Een onthouden taal kiest hetzelfde beste volledige spoor als de automatische stand:
            // geen commentaar, geen spoor met alleen verplichte regels en een schoon spoor vóór SDH
            // (Apple's `chooseSubtitle` met `bestFull`, sinds `c587014e`).
            val match = bestFull { sameLanguage(it.language, rememberedSubtitle) }
            if (match != null) return SubtitleChoice(match, disabled = false)
        }
        if (settings.subtitleMode == SubtitleMode.Off) return SubtitleChoice(null, disabled = true)
        if (settings.subtitleMode == SubtitleMode.MatchAudio &&
            audio != null &&
            settings.subtitleLanguage.matches(audio.language, audio.title)
        ) {
            return SubtitleChoice(null, disabled = true)
        }
        // Veyra leert uit je eigen keuzes welke ondertitel je bij welke audiotaal wilt
        // (Apple's `VeyraSubtitleMind`). Gewoonlijk geen ondertitels: dan blijft alleen de stand
        // "Alleen verplichte ondertitels" mogelijk.
        val habitChoice = habit?.suggestion(PlaybackLanguages.canonicalCode(audio?.language) ?: "")
        if (habitChoice != null) {
            if (habitChoice == SubtitleHabit.OFF) {
                if (settings.subtitleMode != SubtitleMode.ForcedOnly) return SubtitleChoice(null, disabled = true)
            } else {
                val match = bestFull { sameLanguage(it.language, habitChoice) }
                if (match != null) return SubtitleChoice(match, disabled = false)
            }
        }
        val forcedOnly = settings.subtitleMode == SubtitleMode.ForcedOnly
        val candidates = tracks.indices.filter { index ->
            if (forcedOnly) tracks[index].forced else !tracks[index].forced && !isCommentary(tracks[index])
        }
        // Een SDH-spoor is geen reden om je taal over te slaan: is er geen schoon spoor in je taal,
        // dan is SDH in je taal beter dan een schoon spoor in de terugvaltaal.
        fun best(matches: (TrackDescriptor) -> Boolean): Int? {
            val matching = candidates.filter { matches(tracks[it]) }
            if (matching.isEmpty()) return null
            val clean = matching.filterNot { tracks[it].hearingImpaired }
            return (clean.ifEmpty { matching }).first()
        }
        val chosen = best { settings.subtitleLanguage.matches(it.language, it.title) }
            ?: best { settings.subtitleFallback.matches(it.language, it.title) }
        return if (chosen == null) SubtitleChoice(null, disabled = true) else SubtitleChoice(chosen, disabled = false)
    }
}

/** Tijd als `m:ss` of `u:mm:ss`, zoals op Apple's tijdlabels (`playbackTime` in Google TV). */
fun formatPlaybackTime(seconds: Double): String {
    val total = if (seconds.isFinite() && seconds > 0) seconds.toLong() else 0L
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val secs = total % 60
    return if (hours > 0) String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, secs)
    else String.format(Locale.ROOT, "%d:%02d", minutes, secs)
}

/** Seconden met een teken, voor de ondertitelvertraging ("+0,2 s"). */
fun formatDelay(seconds: Double): String {
    val rounded = Math.round(seconds * 10.0) / 10.0
    val sign = if (rounded >= 0) "+" else "−"
    return String.format(Locale.ROOT, "%s%.1f s", sign, kotlin.math.abs(rounded))
}
