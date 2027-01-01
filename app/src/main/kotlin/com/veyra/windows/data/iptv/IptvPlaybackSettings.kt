package com.veyra.windows.data.iptv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/** Apple: `IPTVGuideTheme` — de kleuren van de programmagids. */
@Serializable
enum class IptvGuideTheme(val label: String) {
    Colourful("Kleurrijk"),
    Grey("Grijstinten"),
    Black("Zwart"),
}

/** Apple: `IPTVBufferDurationOption` — hoeveel live beeld de speler vooruit klaarhoudt. */
@Serializable
enum class IptvBufferDuration(val label: String, val seconds: Int) {
    None("Geen", 0),
    OneSecond("1 seconde", 1),
    TwoSeconds("2 seconden", 2),
    FiveSeconds("5 seconden", 5),
    TenSeconds("10 seconden", 10),
}

/** Apple: `IPTVCatchUpOffsetMode` — automatische of handmatige tijdcorrectie bij terugkijken. */
@Serializable
enum class IptvCatchUpOffsetMode(val label: String) {
    Automatic("Automatisch"),
    Manual("Handmatig"),
}

/** Apple: `IPTVCacheRefreshInterval` — hoe lang een zenderlijst of gids bewaard blijft. */
@Serializable
enum class IptvCacheRefreshInterval(val label: String, val seconds: Long) {
    OneHour("1 uur", 3_600),
    ThreeHours("3 uur", 10_800),
    SixHours("6 uur", 21_600),
    TwelveHours("12 uur", 43_200),
    TwentyFourHours("24 uur", 86_400),
    Never("Nooit", Long.MAX_VALUE);

    val millis: Long get() = if (seconds == Long.MAX_VALUE) Long.MAX_VALUE else seconds * 1_000L
}

/**
 * De voorkeuren voor live tv (Apple: `IPTVPlaybackSettingsDefaults`), bewaard in
 * `iptv-settings.json`: gidsthema, landcode verbergen, buffering, catch-up-tijdcorrectie en
 * verversintervallen. De Live TV-instellingen en de repository lezen deze ene stand.
 */
@Serializable
data class IptvPlaybackSettings(
    val guideTheme: IptvGuideTheme = IptvGuideTheme.Colourful,
    /** "Landcode voor zendernaam verbergen" (Apple: `iptv.hideCountryPrefix`, standaard aan). */
    val hideCountryPrefix: Boolean = true,
    val bufferDuration: IptvBufferDuration = IptvBufferDuration.None,
    val catchUpOffsetMode: IptvCatchUpOffsetMode = IptvCatchUpOffsetMode.Automatic,
    /** Extra seconden op de programmastart bij terugkijken, alleen bij Handmatig (-3600..3600). */
    val catchUpOffsetManualSeconds: Int = 0,
    val refreshChannelsInterval: IptvCacheRefreshInterval = IptvCacheRefreshInterval.SixHours,
    val refreshEPGInterval: IptvCacheRefreshInterval = IptvCacheRefreshInterval.TwelveHours,
    /** "Automatisch alles opnieuw laden" (Apple: `autoRefreshOnForeground`, standaard aan). */
    val autoRefreshOnForeground: Boolean = true,
    /**
     * Teletekstpagina (Apple: `VeyraLiveEnhancementKeys.teletextPage`, 100–899); 0 of leeg is
     * automatisch, dus de pagina die de zender zelf noemt (W1478).
     */
    val teletextPage: Int = 0,
    /** "Eén kijker per abonnement" (Apple: `IPTVLineWatch`, standaard aan): eerst vragen of er al een ander toestel kijkt. */
    val oneViewer: Boolean = true,
) {
    val catchUpOffsetSeconds: Int
        get() = if (catchUpOffsetMode == IptvCatchUpOffsetMode.Manual) catchUpOffsetManualSeconds.coerceIn(-3_600, 3_600) else 0

    /** De teletekstpagina als eigen keuze, of null wanneer de zenderpagina geldt. */
    val teletextPageOverride: Int?
        get() = IptvTeletextPage.override(teletextPage)
}

/** Apple's `VeyraLiveEnhancementSettings.teletextPage`: alleen 100–899 telt, 0 of leeg is automatisch. */
object IptvTeletextPage {
    val choices: List<Int> = listOf(0, 888, 777, 100, 101, 150, 199, 500, 700, 800)

    fun override(page: Int?): Int? = page?.takeIf { it in 100..899 }

    fun label(page: Int): String = if (page == 0) "Automatisch" else page.toString()
}

/**
 * Eén gedeelde stand van de live tv-voorkeuren, net als Apple's `UserDefaults`-sleutels.
 * De UI leest [settings] als Compose-state, de repository en de gids lezen dezelfde waarde.
 */
object IptvPlayback {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    var settings: IptvPlaybackSettings by mutableStateOf(IptvPlaybackSettings())
        private set

    private var file: Path? = null

    /** Laadt het bestand één keer en koppelt de stand aan [path]. */
    fun configure(path: Path) {
        file = path
        settings = runCatching {
            if (!Files.exists(path)) return@runCatching IptvPlaybackSettings()
            json.decodeFromString<IptvPlaybackSettings>(Files.readString(path))
        }.getOrDefault(IptvPlaybackSettings())
    }

    fun update(updated: IptvPlaybackSettings) {
        settings = updated
        val target = file ?: return
        runCatching {
            target.parent?.let { Files.createDirectories(it) }
            Files.writeString(target, json.encodeToString(updated))
        }
    }

    /** De zendernaam zoals Veyra hem toont; zonder landcode vooraan als de kijker dat wil. */
    fun channelName(name: String): String {
        val base = ChannelMatching.baseName(name).trim()
        return if (settings.hideCountryPrefix) ChannelMatching.displayName(base) else base
    }

    val channelsTtlMs: Long get() = settings.refreshChannelsInterval.millis
    val guideTtlMs: Long get() = settings.refreshEPGInterval.millis
}
