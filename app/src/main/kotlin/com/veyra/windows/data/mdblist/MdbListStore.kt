package com.veyra.windows.data.mdblist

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
import java.nio.file.StandardCopyOption

@Serializable
data class MdbListPreferences(val lists: List<MdbShelfList> = emptyList())

/**
 * De MDBList-sleutel van de gebruiker (in de kluis, [SecretVault]) en de lijsten die als planken op
 * Home staan (in `mdblist.json`). Alleen lokaal; de sleutel gaat nooit mee in een back-up of export.
 */
class MdbListStore(
    val path: Path = AppPaths.dataDir().resolve("mdblist.json"),
    private val vault: SecretVault = SecretVaults.platform(AppPaths.dataDir()),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val lock = Any()

    private fun load(): MdbListPreferences = synchronized(lock) {
        runCatching {
            if (!Files.exists(path)) MdbListPreferences()
            else json.decodeFromString<MdbListPreferences>(Files.readString(path))
        }.getOrDefault(MdbListPreferences())
    }

    private fun save(preferences: MdbListPreferences) {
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

    fun apiKey(): String? = runCatching { vault.get(SecretKeys.MDBLIST_API_KEY) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    fun saveApiKey(key: String?) {
        val clean = key?.trim().orEmpty()
        runCatching {
            if (clean.isEmpty()) vault.delete(SecretKeys.MDBLIST_API_KEY)
            else vault.put(SecretKeys.MDBLIST_API_KEY, clean)
        }.getOrThrow()
    }

    fun lists(): List<MdbShelfList> = load().lists

    fun saveLists(lists: List<MdbShelfList>) {
        save(MdbListPreferences(lists.distinctBy { it.id }.take(MAX_LISTS)))
    }

    fun clear() {
        runCatching { vault.delete(SecretKeys.MDBLIST_API_KEY) }
        save(MdbListPreferences())
    }

    companion object {
        const val MAX_LISTS = 8
    }
}
