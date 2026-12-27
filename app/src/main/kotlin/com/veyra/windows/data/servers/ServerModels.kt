package com.veyra.windows.data.servers

import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.UUID

/**
 * De soorten mediaservers uit Apple's `MediaServerKind` en Google TV's `ServerKind`.
 * Trellis staat bewust niet in de keuzelijst: die herkent de app zelf aan `/System/Info/Public`
 * (`TrellisVersion`), net als Apple. Wie zijn adres invult, kiest Jellyfin.
 */
@Serializable
enum class ServerKind(val label: String, val placeholder: String, val requiresLogin: Boolean) {
    Jellyfin("Jellyfin", "https://jouw-server:8096", true),
    Emby("Emby", "https://jouw-server:8096", true),
    Plex("Plex", "http://192.168.1.10:32400", true),
    WebDav("WebDAV", "https://nas.local:5006/video", false),
    Trellis("Trellis", "https://trellis.local:8477", true);

    /** Jellyfin, Emby en Trellis spreken dezelfde API; alleen het adres (Emby onder `/emby`) en de id's verschillen. */
    val usesJellyfinApi: Boolean
        get() = this == Jellyfin || this == Emby || this == Trellis

    /** WebDAV is een map met bestanden, geen catalogus met bibliotheken. */
    val supportsLibraries: Boolean
        get() = this != WebDav

    companion object {
        /** De keuzelijst van "Mediaserver toevoegen", zonder Trellis (dat is een herkenning, geen keuze). */
        val selectable: List<ServerKind> = listOf(Jellyfin, Emby, Plex, WebDav)

        fun parse(raw: String?): ServerKind? = entries.firstOrNull { it.name.equals(raw, true) }
    }
}

@Serializable
data class MediaServerAccount(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val kind: ServerKind,
    val url: String,
    val username: String = "",
    val userId: String = "",
    /** Plex-token, Jellyfin/Emby-token of WebDAV-wachtwoord. Nooit in logs of in [toString]. */
    val secret: String = "",
    val enabled: Boolean = true,
) {
    override fun toString(): String =
        "MediaServerAccount(id=$id, name=$name, kind=$kind, host=${ServerAddress.hostOf(url) ?: url}, secret=<redacted>)"

    val host: String get() = ServerAddress.hostOf(url) ?: url

    /** Het adres waar de API van deze server woont: Emby onder `/emby`, de rest zoals ingevuld. */
    val apiBase: String get() = apiBaseUrl(url, kind)

    val displayAddress: String get() = apiBase.removePrefix("https://").removePrefix("http://")
}

/** Emby heeft zijn API onder `/emby`; Jellyfin, Trellis en Plex staan aan de root. */
fun apiBaseUrl(rawUrl: String, kind: ServerKind): String {
    val trimmed = rawUrl.trim().trimEnd('/')
    if (kind != ServerKind.Emby) return trimmed
    return if (trimmed.endsWith("/emby", ignoreCase = true)) trimmed else "$trimmed/emby"
}

class ServerFailure(message: String, val status: Int = 0) : Exception(message)

/** Een sessie met een Jellyfin-compatibele server, ook gebruikt door de inlogcontrole van Plex en WebDAV. */
data class ServerSession(val address: String, val userId: String, val token: String, val userName: String)

/** Een antwoord van `/System/Info/Public`: de naam en of de server zich als Trellis aandient. */
data class ServerInfo(val name: String?, val kind: ServerKind?)

/**
 * Wat een bronzoeker over een titel moet weten (Apple: `MediaItem` / Google TV: `TitleQuery`).
 * Bij een aflevering is [tmdbId] het TMDB-id van de serie, niet van de aflevering zelf.
 */
data class TitleQuery(
    val title: String,
    val year: Int? = null,
    val isEpisode: Boolean = false,
    /** True als het om een serie gaat (nog geen aflevering); films laten dit false. */
    val isSeries: Boolean = false,
    val season: Int? = null,
    val episode: Int? = null,
    val tmdbId: Long? = null,
    val imdbId: String? = null,
)

/** Adresregels, gelijk aan Apple's `validatedServerURL` en Google TV's `ServerAddress`. */
object ServerAddress {
    /**
     * Maakt van "nas:8096" net als Apple "http://nas:8096", haalt de afsluitende streep weg en weigert
     * login, query of fragment in het adres. Leeg of ongeldig geeft null.
     */
    fun normalize(raw: String): String? {
        var trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (!trimmed.contains("://")) trimmed = "http://$trimmed"
        val url = trimmed.toHttpUrlOrNull() ?: return null
        if (url.scheme != "http" && url.scheme != "https") return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        if (url.query != null || url.fragment != null) return null
        return url.toString().trimEnd('/')
    }

    fun parse(raw: String): HttpUrl =
        normalize(raw)?.toHttpUrl() ?: throw ServerFailure("Vul een geldig serveradres in, bijvoorbeeld http://192.168.1.10:8096.")

    fun hostOf(raw: String): String? = raw.trim().takeIf { it.contains("://") }?.toHttpUrlOrNull()?.host

    /**
     * Een adres op deze computer of het eigen netwerk: localhost, een naam zonder punt ("nas"), `.local`
     * of een privé-IP-adres. Alleen daar mag een bron zonder https spelen.
     */
    fun isLocalHost(host: String): Boolean {
        val clean = host.trim().lowercase().trimEnd('.')
        if (clean.isEmpty()) return false
        if (clean == "localhost" || clean == "::1" || clean.endsWith(".local") || clean.endsWith(".lan") || clean.endsWith(".home")) return true
        if (!clean.contains('.')) return true
        val parts = clean.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size == 4 && parts.all { it in 0..255 }) {
            return parts[0] == 10 || parts[0] == 127 ||
                (parts[0] == 192 && parts[1] == 168) ||
                (parts[0] == 172 && parts[1] in 16..31)
        }
        return clean.startsWith("fd") && clean.contains(':')
    }

    fun sameOrigin(a: HttpUrl, b: HttpUrl): Boolean =
        a.scheme == b.scheme && a.host == b.host && a.port == b.port
}

/** Een vaste apparaat-id voor Jellyfin-, Emby- en Plex-koppen, bewaard naast de instellingen. */
object ServerIdentity {
    private val lock = Any()

    @Volatile
    private var cached: String? = null

    fun deviceId(): String {
        cached?.let { return it }
        synchronized(lock) {
            cached?.let { return it }
            val file = com.veyra.windows.data.AppPaths.dataDir().resolve("device-id")
            val existing = runCatching {
                if (java.nio.file.Files.exists(file)) java.nio.file.Files.readString(file).trim() else ""
            }.getOrDefault("")
            val value = existing.ifBlank { "veyra-windows-${UUID.randomUUID()}" }
            if (existing.isBlank()) runCatching { java.nio.file.Files.writeString(file, value) }
            cached = value
            return value
        }
    }

    fun authorizationHeader(deviceId: String, deviceName: String = "Windows"): String =
        "MediaBrowser Client=\"Veyra\", Device=\"$deviceName\", DeviceId=\"$deviceId\", Version=\"0.2.0\""
}
