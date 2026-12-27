package com.veyra.windows.data.updater

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Wat de updater onthoudt: automatisch controleren, een overgeslagen versie en de laatste controle. */
@Serializable
data class UpdaterPreferences(
    val autoCheck: Boolean = true,
    val skippedVersion: String? = null,
    val lastCheckedAt: Long = 0L,
)

/** Bewaart de updater-voorkeuren in `updater.json` naast de andere app-gegevens. */
class UpdaterStore(val path: Path = AppPaths.dataDir().resolve("updater.json")) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val lock = Any()

    fun load(): UpdaterPreferences = synchronized(lock) {
        runCatching {
            if (!Files.exists(path)) UpdaterPreferences()
            else json.decodeFromString<UpdaterPreferences>(Files.readString(path))
        }.getOrDefault(UpdaterPreferences())
    }

    private fun save(preferences: UpdaterPreferences) {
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

    fun setAutoCheck(enabled: Boolean) = save(load().copy(autoCheck = enabled))

    /** [version] is de versie die de kijker overslaat; null haalt de overslag weg. */
    fun skip(version: String?) = save(load().copy(skippedVersion = version))

    fun recordCheck(at: Long) = save(load().copy(lastCheckedAt = at))
}
