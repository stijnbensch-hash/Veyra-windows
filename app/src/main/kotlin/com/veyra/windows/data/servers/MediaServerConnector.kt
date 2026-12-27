package com.veyra.windows.data.servers

import okhttp3.OkHttpClient

/**
 * Eén ingang voor aanmelden en bereikbaarheid per serversoort (Apple: `MediaServerConnector`):
 * Jellyfin, Emby en Trellis delen de Jellyfin-code, Plex heeft plex.tv-aanmelding, WebDAV controleert
 * de map met een PROPFIND.
 */
object MediaServerConnector {
    data class AuthResult(
        val kind: ServerKind,
        val serverName: String?,
        val userId: String,
        val username: String,
        val token: String,
    )

    suspend fun authenticate(
        kind: ServerKind,
        rawUrl: String,
        username: String,
        password: String,
        http: OkHttpClient = ServerHttp.client,
    ): AuthResult {
        val normalized = ServerAddress.normalize(rawUrl)
            ?: throw ServerFailure("Vul een geldig serveradres in, bijvoorbeeld http://192.168.1.10:8096.")
        return when (kind) {
            ServerKind.Jellyfin, ServerKind.Emby -> {
                if (username.trim().isEmpty()) throw ServerFailure("Vul je gebruikersnaam in.")
                val apiBase = apiBaseUrl(normalized, kind)
                val session = JellyfinClient.login(apiBase, username.trim(), password, http = http)
                val info = JellyfinClient.serverInfo(apiBase, http)
                // Trellis gedraagt zich als Jellyfin; de gebruiker koos Jellyfin en dit maakt er een Trellis-account van.
                val detected = if (info?.kind == ServerKind.Trellis) ServerKind.Trellis else kind
                AuthResult(
                    kind = detected,
                    serverName = info?.name,
                    userId = session.userId,
                    username = username.trim(),
                    token = session.token,
                )
            }
            ServerKind.Plex -> {
                if (username.trim().isEmpty()) throw ServerFailure("Vul je Plex-gebruikersnaam (e-mailadres) in.")
                val result = PlexClient.signIn(normalized, username.trim(), password, http = http)
                AuthResult(
                    kind = ServerKind.Plex,
                    serverName = result.serverName,
                    userId = result.userId,
                    username = result.username,
                    token = result.authToken,
                )
            }
            ServerKind.WebDav -> {
                val user = username.trim()
                WebDavClient(normalized, user, password, http).list(
                    ServerAddress.normalize(normalized) ?: normalized,
                )
                // Zonder gebruikersnaam is het een open map: dan gaat er ook geen wachtwoord mee.
                AuthResult(
                    kind = ServerKind.WebDav,
                    serverName = ServerAddress.hostOf(normalized) ?: normalized,
                    userId = user.ifEmpty { "webdav" },
                    username = user,
                    token = if (user.isEmpty()) "" else password,
                )
            }
            ServerKind.Trellis -> {
                if (username.trim().isEmpty()) throw ServerFailure("Vul je gebruikersnaam in.")
                val session = JellyfinClient.login(normalized, username.trim(), password, http = http)
                val info = JellyfinClient.serverInfo(normalized, http)
                AuthResult(ServerKind.Trellis, info?.name, session.userId, username.trim(), session.token)
            }
        }
    }

    suspend fun ping(account: MediaServerAccount, http: OkHttpClient = ServerHttp.client): Boolean =
        when (account.kind) {
            ServerKind.Plex -> PlexClient.ping(account, http)
            ServerKind.WebDav -> WebDavClient.ping(account, http)
            ServerKind.Jellyfin, ServerKind.Emby, ServerKind.Trellis -> JellyfinClient.ping(account, http)
        }
}
