package com.veyra.windows.data.simkl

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
 * Wat Veyra over de Simkl-koppeling onthoudt (Apple: `SimklStore`, Google TV: `SimklStore`).
 * De client-id en het token staan in de kluis ([SecretVault]), nooit in [path]; de schakelaar voor
 * het delen van kijkvoortgang staat in `simkl.json`. De koppeling staat bewust apart van Trakt en
 * van de instellingen en gaat nooit mee in een back-up of een export: elk toestel koppelt zijn
 * eigen Simkl-account, net als Apple de tokens buiten de iCloud-synchronisatie houdt.
 */
@Serializable
data class SimklPreferences(
    /** Kijkvoortgang automatisch doorgeven is een expliciete keuze, net als bij Trakt. */
    val scrobblingEnabled: Boolean = false,
)

class SimklStore(
    val path: Path = AppPaths.dataDir().resolve("simkl.json"),
    private val vault: SecretVault = SecretVaults.platform(AppPaths.dataDir()),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val lock = Any()

    fun load(): SimklPreferences = synchronized(lock) {
        runCatching {
            if (!Files.exists(path)) SimklPreferences()
            else json.decodeFromString<SimklPreferences>(Files.readString(path))
        }.getOrDefault(SimklPreferences())
    }

    private fun save(preferences: SimklPreferences) {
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

    var scrobblingEnabled: Boolean
        get() = load().scrobblingEnabled
        set(value) = save(load().copy(scrobblingEnabled = value))

    /** De client-id van de eigen Simkl-app (openbaar; er is geen geheim nodig). */
    fun clientId(): String = runCatching { vault.get(SecretKeys.SIMKL_CLIENT_ID) }.getOrNull().orEmpty()

    fun credentials(): SimklCredentials = SimklCredentials(clientId().trim())

    fun saveClientId(clientId: String) {
        runCatching {
            val clean = clientId.trim().filterNot { it.isWhitespace() || it.isISOControl() }
            if (clean.isEmpty()) vault.delete(SecretKeys.SIMKL_CLIENT_ID)
            else vault.put(SecretKeys.SIMKL_CLIENT_ID, clean)
        }
    }

    fun token(): SimklToken? = runCatching {
        vault.get(SecretKeys.SIMKL_TOKEN)?.let { raw -> SimklToken.fromStore(JSONObject(raw)) }
    }.getOrNull()

    fun saveToken(token: SimklToken) {
        runCatching { vault.put(SecretKeys.SIMKL_TOKEN, SimklToken.toStore(token).toString()) }.getOrThrow()
    }

    fun clearToken() {
        runCatching { vault.delete(SecretKeys.SIMKL_TOKEN) }
    }

    val isLinked: Boolean get() = token() != null

    /** De koppeling weg betekent ook de schakelaar uit: een token dat weg is mag niet als delend lijken. */
    fun clear() {
        clearToken()
        save(SimklPreferences(scrobblingEnabled = false))
    }
}

/**
 * Geeft een geldig toegangstoken en ververst het als het bijna verloopt (Apple:
 * `SimklClient.accessToken`). Weigert Simkl de verversing, dan wordt de koppeling weggehaald,
 * want een token dat Simkl niet meer accepteert levert alleen nog fouten op.
 */
class SimklSession(
    private val store: SimklStore,
    private val client: SimklClient,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** null als er geen koppeling is. [onRevoked] loopt als Simkl de verversing weigert. */
    fun accessToken(onRevoked: () -> Unit = {}): String? {
        val token = store.token() ?: return null
        val now = clock()
        if (!token.expiresSoon(now)) return token.accessToken
        val renewed = try {
            client.refresh(token, now).also { store.saveToken(it) }
        } catch (e: SimklFailure) {
            if (e.status == 401 || e.reason == "invalid_grant") {
                store.clear()
                onRevoked()
            }
            return null
        }
        return renewed.accessToken
    }
}
