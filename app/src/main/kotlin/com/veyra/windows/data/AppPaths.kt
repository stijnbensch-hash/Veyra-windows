package com.veyra.windows.data

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * De mappen van de Windows-app. Apple bewaart instellingen in `UserDefaults` en iCloud; op Windows staat
 * alles in `%APPDATA%\Veyra` (zelfde gedachte als Strand: geen account, gegevens blijven op het toestel).
 * Op macOS en Linux valt het terug op de eigen mappen van het systeem, zodat ontwikkeling op de Mac
 * dezelfde paden gebruikt als een echte desktop.
 */
object AppPaths {
    private val osName = System.getProperty("os.name").orEmpty().lowercase()

    fun dataDir(): Path {
        val base = when {
            osName.contains("win") -> Paths.get(
                System.getenv("APPDATA") ?: System.getProperty("user.home"),
                "Veyra",
            )
            osName.contains("mac") -> Paths.get(
                System.getProperty("user.home"),
                "Library",
                "Application Support",
                "Veyra",
            )
            else -> Paths.get(
                System.getenv("XDG_CONFIG_HOME") ?: (System.getProperty("user.home") + "/.config"),
                "veyra",
            )
        }
        return Files.createDirectories(base)
    }

    fun cacheDir(): Path = Files.createDirectories(dataDir().resolve("cache"))
}
