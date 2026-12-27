package com.veyra.windows.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/**
 * Instellingen die nu al bestaan. Volgt Apple's `GeneralSettings`/`DataSettings` op de punten die deze
 * eerste reeks nodig heeft: de TMDB-toegang en de taal/regio waarin de catalogus antwoordt.
 */
@Serializable
data class AppSettings(
    val tmdbReadAccessToken: String = "",
    val language: String = "nl-NL",
    val region: String = "NL",
)

/**
 * Bewaart de instellingen als leesbare JSON naast de app-gegevens (`AppPaths.dataDir()`). Bewust geen
 * register of SharedPreferences: één bestand is op Windows te back-uppen en later door dezelfde
 * synchronisatie te nemen als Apple's iCloud-instellingen.
 */
class SettingsStore(private val file: Path = AppPaths.dataDir().resolve("settings.json")) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun load(): AppSettings = runCatching {
        if (Files.exists(file)) json.decodeFromString<AppSettings>(Files.readString(file)) else AppSettings()
    }.getOrDefault(AppSettings())

    fun save(settings: AppSettings) {
        Files.createDirectories(file.parent)
        Files.writeString(file, json.encodeToString(settings))
    }

    val path: Path get() = file
}
