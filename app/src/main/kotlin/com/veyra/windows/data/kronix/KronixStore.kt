package com.veyra.windows.data.kronix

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
 * Wat Veyra over de Kronix-koppeling onthoudt (Apple: `KronixStore`, Google TV: `KronixStore`):
 * wanneer er voor het laatst gesynchroniseerd is, welke cursor de live feed heeft en of wat al op
 * dit toestel stond eenmalig naar Kronix is gegaan. De tokens staan in de kluis ([SecretKeys.KRONIX_TOKENS]),
 * nooit in `kronix.json`; de koppeling staat bewust apart van de instellingen en gaat niet mee in een back-up.
 */
@Serializable
data class KronixPreferences(
    val lastSync: Long = 0L,
    val cursor: Long? = null,
    val librarySeeded: Boolean = false,
)

class KronixStore(
    val path: Path = AppPaths.dataDir().resolve("kronix.json"),
    private val vault: SecretVault = SecretVaults.platform(AppPaths.dataDir()),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val lock = Any()

    fun load(): KronixPreferences = synchronized(lock) {
        runCatching {
            if (!Files.exists(path)) KronixPreferences()
            else json.decodeFromString<KronixPreferences>(Files.readString(path))
        }.getOrDefault(KronixPreferences())
    }

    private fun save(preferences: KronixPreferences) {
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

    fun lastSync(): Long = load().lastSync

    fun saveLastSync(at: Long) = save(load().copy(lastSync = at))

    fun cursor(): Long? = load().cursor

    /** De positie in de live feed; `null` wist hem (bijvoorbeeld bij "Nu synchroniseren"). */
    fun saveCursor(cursor: Long?) = save(load().copy(cursor = cursor))

    fun librarySeeded(): Boolean = load().librarySeeded

    fun setLibrarySeeded(seeded: Boolean) = save(load().copy(librarySeeded = seeded))

    fun readTokens(): KronixTokens? = runCatching {
        vault.get(SecretKeys.KRONIX_TOKENS)?.let { raw ->
            val o = JSONObject(raw)
            KronixTokens(
                accessToken = o.getString("a"),
                refreshToken = o.getString("r"),
                expiresAt = o.getLong("e"),
                profileID = o.optString("p").ifEmpty { null },
                profileName = o.optString("n").ifEmpty { null },
            )
        }
    }.getOrNull()

    fun saveTokens(tokens: KronixTokens) {
        val raw = JSONObject()
            .put("a", tokens.accessToken)
            .put("r", tokens.refreshToken)
            .put("e", tokens.expiresAt)
            .put("p", tokens.profileID ?: "")
            .put("n", tokens.profileName ?: "")
            .toString()
        runCatching { vault.put(SecretKeys.KRONIX_TOKENS, raw) }.getOrThrow()
    }

    fun clearTokens() {
        runCatching { vault.delete(SecretKeys.KRONIX_TOKENS) }
    }

    val isLinked: Boolean get() = readTokens() != null

    /** De opslag die [KronixClient] gebruikt: dezelfde kluis, zodat er maar één plek met tokens is. */
    val tokenStorage: KronixTokenStorage = object : KronixTokenStorage {
        override fun read(): KronixTokens? = readTokens()
        override fun save(tokens: KronixTokens) = saveTokens(tokens)
        override fun clear() = clearTokens()
    }

    /** De interne naam van het standaardprofiel heet op het scherm "Mijn Veyra", net als op Apple en Google TV. */
    fun displayName(name: String?): String? {
        val trimmed = name?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.equals("default", ignoreCase = true)) {
            return if (name == null) null else "Mijn Veyra"
        }
        return trimmed
    }
}
