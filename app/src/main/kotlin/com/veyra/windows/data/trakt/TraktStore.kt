package com.veyra.windows.data.trakt

import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.credential.SecretKeys
import com.veyra.windows.data.credential.SecretVault
import com.veyra.windows.data.credential.SecretVaults
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Wat Veyra over de Trakt-koppeling onthoudt (Apple: `TraktStore`, Google TV: `TraktStore`):
 * `uploadHistory` en `importHistory` zijn expliciete keuzen van de kijker, `importedSince` is het
 * laatste moment waarvan de geschiedenis al uit Trakt gehaald is. Bewaard in `trakt.json`; de
 * API-sleutel van de gebruiker en het token staan in de kluis, nooit in dit bestand.
 */
@Serializable
data class TraktPreferences(
    val uploadHistory: Boolean = true,
    val importHistory: Boolean = true,
    /** Kijkvoortgang tijdens het afspelen aan Trakt doorgeven (Apple: `scrobblingEnabled`). */
    val scrobbleEnabled: Boolean = true,
    val importedSince: Long = 0L,
    val linkedAt: Long = 0L,
)

/** Bewaart de Trakt-voorkeuren en de sleutel/token in de kluis ([SecretVault]). */
class TraktStore(
    val path: Path = AppPaths.dataDir().resolve("trakt.json"),
    private val vault: SecretVault = SecretVaults.platform(AppPaths.dataDir()),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val lock = Any()

    fun load(): TraktPreferences = synchronized(lock) {
        runCatching {
            if (!Files.exists(path)) TraktPreferences()
            else json.decodeFromString<TraktPreferences>(Files.readString(path))
        }.getOrDefault(TraktPreferences())
    }

    private fun save(preferences: TraktPreferences) {
        synchronized(lock) {
            runCatching {
                Files.createDirectories(path.parent)
                val temp = path.resolveSibling("${path.fileName}.tmp")
                Files.writeString(temp, json.encodeToString(preferences))
                runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }
                    .getOrElse {
                        Files.deleteIfExists(temp)
                        Files.writeString(path, json.encodeToString(preferences))
                    }
            }
        }
    }

    fun setUploadHistory(enabled: Boolean) = save(load().copy(uploadHistory = enabled))

    fun setImportHistory(enabled: Boolean) = save(load().copy(importHistory = enabled))

    fun setScrobbleEnabled(enabled: Boolean) = save(load().copy(scrobbleEnabled = enabled))

    fun setImportedSince(at: Long) = save(load().copy(importedSince = at))

    fun clientId(): String = runCatching { vault.get(SecretKeys.TRAKT_CLIENT_ID) }.getOrNull().orEmpty()

    fun clientSecret(): String = runCatching { vault.get(SecretKeys.TRAKT_CLIENT_SECRET) }.getOrNull().orEmpty()

    fun credentials(): TraktCredentials = TraktCredentials(clientId().trim(), clientSecret().trim())

    /** Bewaart de eigen Trakt-app (gratis aan te maken op trakt.tv/oauth/applications). Leeg wissen mag. */
    fun saveCredentials(clientId: String, clientSecret: String) {
        runCatching {
            val id = clientId.trim()
            val secret = clientSecret.trim()
            if (id.isEmpty()) vault.delete(SecretKeys.TRAKT_CLIENT_ID) else vault.put(SecretKeys.TRAKT_CLIENT_ID, id)
            if (secret.isEmpty()) vault.delete(SecretKeys.TRAKT_CLIENT_SECRET) else vault.put(SecretKeys.TRAKT_CLIENT_SECRET, secret)
        }
    }

    fun token(): TraktToken? = runCatching {
        vault.get(SecretKeys.TRAKT_TOKEN)?.let { raw ->
            val o = JSONObject(raw)
            TraktToken(o.getString("a"), o.getString("r"), o.getLong("e"))
        }
    }.getOrNull()

    fun saveToken(token: TraktToken) {
        val raw = JSONObject().put("a", token.accessToken).put("r", token.refreshToken).put("e", token.expiresAt).toString()
        runCatching { vault.put(SecretKeys.TRAKT_TOKEN, raw) }.getOrThrow()
    }

    fun clearToken() {
        runCatching { vault.delete(SecretKeys.TRAKT_TOKEN) }
    }

    val isLinked: Boolean get() = token() != null

    fun clearAll() {
        clearToken()
        save(TraktPreferences())
    }
}

/**
 * Gedeeld tokenbeheer: geeft een geldig toegangstoken terug en ververst het als het binnen een dag
 * verloopt. Weigert Trakt de verversing, dan wordt de koppeling weggehaald (Apple: `TraktSession`).
 */
class TraktSession(
    private val store: TraktStore,
    private val client: TraktClient,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** null als er geen koppeling is. [onRevoked] loopt als Trakt de verversing weigert en de koppeling weg is. */
    fun accessToken(onRevoked: () -> Unit = {}): String? {
        var token = store.token() ?: return null
        val now = clock()
        if (token.expiresSoon(now)) {
            token = try {
                client.refresh(token, now).also { store.saveToken(it) }
            } catch (e: TraktFailure) {
                if (e.status == 401 || e.status == 400 || e.reason == "invalid_grant") {
                    store.clearToken()
                    onRevoked()
                }
                return null
            }
        }
        return token.accessToken
    }
}
