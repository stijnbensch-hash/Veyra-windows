package com.veyra.windows.data.iptv

import kotlinx.serialization.Serializable
import java.util.UUID

/** De soorten IPTV-providers die Veyra leest (Apple: `IPTVSourceType`). */
@Serializable
enum class IptvSourceType { M3u, Xtream }

/** Terugkijken zoals een M3U-lijst het beschrijft (Apple: `IPTVCatchUpRule`). */
@Serializable
data class IptvCatchUpRule(
    /** `append`, `default`, `shift`, `flussonic`, `xc` ... */
    val mode: String,
    /** Eigen adres met `{utc}`, `{lutc}`, `{start}`, `{duration}`, `{offset}` enz. */
    val source: String? = null,
    /** Aantal dagen dat de provider bewaart; zonder opgave één dag. */
    val days: Int = 1,
)

/** Eén live zender uit een M3U-lijst of Xtream-portal. Het stroomadres kan provider-inloggegevens bevatten. */
@Serializable
data class IptvChannel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val logoUrl: String? = null,
    val group: String? = null,
    val tvgId: String? = null,
    val providerId: String = "",
    val providerName: String = "",
    val sourceType: IptvSourceType = IptvSourceType.M3u,
    val catchUp: IptvCatchUpRule? = null,
    /** Aantal dagen dat de provider archief heeft (Xtream `tv_archive_duration`); 0 is geen archief. */
    val archiveDays: Int = 0,
    /** De live-categorie-id van de provider, voor de categoriefilter. */
    val categoryId: String? = null,
) {
    override fun toString(): String =
        "IptvChannel(id=$id, name=$name, provider=$providerName, source=$sourceType)"
}

data class IptvCategory(val id: String, val name: String)

/** Eén uitzending uit XMLTV (Apple: `VeyraEPGProgramme`). */
@Serializable
data class IptvProgramme(
    val channelId: String,
    val title: String,
    val subtitle: String = "",
    val summary: String = "",
    val start: Long,
    val end: Long,
    val estimatedEnd: Boolean = false,
    val iconUrl: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val isRepeat: Boolean = false,
    val numbersDisputed: Boolean = false,
) {
    val id: String get() = "$channelId|$start|$title"
    val hasEpisodeNumbers: Boolean get() = season != null && episode != null
    fun isOnAir(at: Long): Boolean = start <= at && at < end
    val durationSeconds: Long get() = (end - start) / 1000
}

/** Een IPTV-provider zoals de gebruiker hem in Instellingen invoert. */
@Serializable
data class IptvProvider(
    val id: String = UUID.randomUUID().toString(),
    val kind: IptvSourceType,
    val name: String = "",
    val playlistUrl: String = "",
    val backupPlaylistUrl: String? = null,
    val guideUrl: String? = null,
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val backupServerUrl: String? = null,
    val enabled: Boolean = true,
) {
    val displayName: String
        get() = name.trim().ifEmpty { if (kind == IptvSourceType.Xtream) "IPTV (Xtream)" else "IPTV (M3U)" }

    /** De portal-basis zonder `player_api.php` of `get.php` (Apple: `XtreamConfiguration.portalURL`). */
    val portalUrl: String
        get() = XtreamAddress.parse(serverUrl)?.toString()?.trimEnd('/') ?: serverUrl.trim().trimEnd('/')

    /** De gids-URL die de gebruiker zelf opgaf, als hij een XMLTV-bron wil afdwingen. */
    val ownGuideUrl: String?
        get() = guideUrl?.trim()?.takeIf { it.isNotEmpty() }

    override fun toString(): String = "IptvProvider(id=$id, kind=$kind, name=$displayName, enabled=$enabled)"

    companion object {
        fun m3u(name: String, playlistUrl: String, backupPlaylistUrl: String? = null, guideUrl: String? = null): IptvProvider =
            IptvProvider(
                kind = IptvSourceType.M3u,
                name = name.trim(),
                playlistUrl = playlistUrl.trim(),
                backupPlaylistUrl = backupPlaylistUrl?.trim()?.takeIf { it.isNotEmpty() },
                guideUrl = guideUrl?.trim()?.takeIf { it.isNotEmpty() },
            )

        fun xtream(
            name: String,
            serverUrl: String,
            username: String,
            password: String,
            backupServerUrl: String? = null,
            guideUrl: String? = null,
        ): IptvProvider = IptvProvider(
            kind = IptvSourceType.Xtream,
            name = name.trim(),
            serverUrl = serverUrl.trim(),
            username = username.trim(),
            password = password,
            backupServerUrl = backupServerUrl?.trim()?.takeIf { it.isNotEmpty() },
            guideUrl = guideUrl?.trim()?.takeIf { it.isNotEmpty() },
        )
    }
}

/** Een door de gebruiker gemaakte kanaalmap (Apple: `LiveTVFolder`, Google TV: `LiveFolder`). */
@Serializable
data class LiveFolder(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val channelIds: List<String> = emptyList(),
)

/** Een fout van een IPTV-provider of EPG-bron; de zin noemt nooit het adres of een wachtwoord. */
open class IptvFailure(message: String, val status: Int? = null) : Exception(message)

/** Er speelt iets van deze aanbieder: de gids en de lijsten wachten tot daarna (Apple: `ProviderLineBusy`). */
class IptvLineBusy(message: String = LineRefused.BUSY) : IptvFailure(message)

/** De host van de aanbieder rust na herhaalde time-outs; er is niets gevraagd (Apple: `IPTVHostCircuit`). */
class IptvHostResting(message: String = IptvHostCircuit.RESTING_MESSAGE) : IptvFailure(message)

/** Een gearchiveerde uitzending die als bron te openen is. */
data class IptvCatchUpSource(
    val url: String,
    val alternates: List<String> = emptyList(),
)
