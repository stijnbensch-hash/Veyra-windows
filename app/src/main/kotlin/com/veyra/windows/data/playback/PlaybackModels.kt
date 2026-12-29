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
 * De oorspronkelijke taal betekent: laat de bron bepalen welke audiotrack als eerste speelt.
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
    /** Audiovertraging in milliseconden; positief = het geluid komt later (Apple: `VeyraAudioDelay`). */
    val audioDelayMs: Int = 0,
    /** Geluidsvorming in het Audiomenu (Apple: `VeyraSoundShapingSettings`). */
    val nightMode: Boolean = false,
    val dialogueLift: Boolean = false,
    val downmixStereo: Boolean = false,
    val downmixLtRt: Boolean = false,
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

    companion object {
        val COUNTDOWNS = listOf(5, 10, 15, 20)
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
        val loaded = parsed.copy(
            openSubtitlesApiKey = secret(SecretKeys.OPEN_SUBTITLES, parsed.openSubtitlesApiKey),
            subDLKey = secret(SecretKeys.SUBDL, parsed.subDLKey),
            subSourceKey = secret(SecretKeys.SUBSOURCE, parsed.subSourceKey),
            introDbApiKey = secret(SecretKeys.INTRODB, parsed.introDbApiKey),
        )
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

/** Eén audiotrack of ingebakken ondertitel, zoals de taalkeuze hem nodig heeft. */
data class TrackDescriptor(
    val language: String?,
    val title: String? = null,
    val forced: Boolean = false,
)

/**
 * De volgorde waarin de speler een audiotrack en een ondertitel kiest (Apple: `PlaybackAudioLanguages` /
 * Google TV: `PlaybackLanguages`). Alleen kiezen; het aanroepen van de speler gebeurt in het speler-scherm.
 */
object PlaybackLanguages {
    data class SubtitleChoice(val trackIndex: Int?, val disabled: Boolean)

    /** De index van de gekozen audiotrack, of null als de bron zelf mag bepalen. */
    fun audioTrackIndex(
        tracks: List<TrackDescriptor>,
        settings: PlaybackSettings,
        rememberedLanguage: String? = null,
    ): Int? {
        val remembered = normalizeCode(rememberedLanguage)
        if (!remembered.isNullOrEmpty()) {
            val index = tracks.indexOfFirst { track -> sameLanguage(track.language, remembered) }
            if (index >= 0) return index
        }
        if (settings.audioLanguage == PlaybackLanguage.Original) return null
        tracks.indexOfFirst { settings.audioLanguage.matches(it.language, it.title) }
            .takeIf { it >= 0 }
            ?.let { return it }
        return tracks.indexOfFirst { settings.audioFallback.matches(it.language, it.title) }.takeIf { it >= 0 }
    }

    private fun normalizeCode(raw: String?): String? =
        raw?.trim()?.lowercase(Locale.ROOT)?.replace('_', '-')?.substringBefore('-')?.takeIf { it.isNotEmpty() }

    /** "en" en "eng" zijn dezelfde taal; een onbekende code matcht alleen exact. */
    private fun sameLanguage(trackLanguage: String?, remembered: String): Boolean {
        val code = normalizeCode(trackLanguage) ?: return false
        if (code == remembered) return true
        val languages = PlaybackLanguage.entries.filter { it != PlaybackLanguage.Original && it.matches(remembered, null) }
        return languages.isNotEmpty() && languages.any { it.matches(code, null) }
    }

    /** Welke ingebakken ondertitel automatisch aan moet, of "geen". */
    fun subtitleChoice(
        tracks: List<TrackDescriptor>,
        audio: TrackDescriptor?,
        settings: PlaybackSettings,
    ): SubtitleChoice {
        if (settings.subtitleMode == SubtitleMode.Off) return SubtitleChoice(null, disabled = true)
        if (settings.subtitleMode == SubtitleMode.MatchAudio &&
            audio != null &&
            settings.subtitleLanguage.matches(audio.language, audio.title)
        ) {
            return SubtitleChoice(null, disabled = true)
        }
        val candidates = tracks.indices.filter {
            settings.subtitleMode != SubtitleMode.ForcedOnly || tracks[it].forced
        }
        val chosen = candidates.firstOrNull { settings.subtitleLanguage.matches(tracks[it].language, tracks[it].title) }
            ?: candidates.firstOrNull { settings.subtitleFallback.matches(tracks[it].language, tracks[it].title) }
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
