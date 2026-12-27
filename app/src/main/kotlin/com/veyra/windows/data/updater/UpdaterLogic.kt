package com.veyra.windows.data.updater

import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

/** Eén bestand dat aan een uitgave hangt (bijvoorbeeld `Veyra-0.8.0.exe`). */
data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long? = null,
    val sha256: String? = null,
)

/** Eén uitgave: de versie, de release-opmerkingen en de bestanden eraan. */
data class ReleaseInfo(
    val tag: String,
    val version: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val publishedAt: String?,
    val assets: List<ReleaseAsset>,
)

/**
 * De rekenregels van de updatecontrole, los van netwerk en Compose zodat ze te toetsen zijn.
 * De Windows-app kijkt in de GitHub-uitgaven van [com.veyra.windows.data.AppInfo.REPOSITORY]: er is
 * geen eigen update-server (zelfde regel als Apple en Strand: geen account, geen eigen dienst).
 */
object UpdaterLogic {
    /**
     * Maakt van een tag of versie een genormaliseerde waarde zonder leidende `v` en zonder
     * build-metadata. Een vooraanduiding (`-beta.1`) blijft staan zodat een proefversie lager telt.
     */
    fun normalizeVersion(raw: String): String? {
        val trimmed = raw.trim().removePrefix("v").removePrefix("V")
        if (trimmed.isEmpty()) return null
        val withoutBuild = trimmed.substringBefore('+')
        val main = withoutBuild.substringBefore('-')
        if (main.split('.').any { part -> part.isEmpty() || part.any { !it.isDigit() } }) return null
        return withoutBuild
    }

    /** Of [candidate] een nieuwere versie is dan [current]. Ongeldige invoer telt als niet nieuwer. */
    fun isNewer(candidate: String, current: String): Boolean = compareVersions(candidate, current) > 0

    /** Vergelijkt twee versies als semver: getallen per positie, dan een vooraanduiding. */
    fun compareVersions(a: String, b: String): Int {
        val left = parseVersion(a) ?: return 0
        val right = parseVersion(b) ?: return 0
        val positions = maxOf(left.numbers.size, right.numbers.size)
        for (index in 0 until positions) {
            val l = left.numbers.getOrElse(index) { 0 }
            val r = right.numbers.getOrElse(index) { 0 }
            if (l != r) return l.compareTo(r)
        }
        return when {
            left.prerelease == right.prerelease -> 0
            // Een gewone uitgave (zonder vooraanduiding) is nieuwer dan een proefversie.
            left.prerelease == null -> 1
            right.prerelease == null -> -1
            else -> left.prerelease.compareTo(right.prerelease)
        }
    }

    private data class ParsedVersion(val numbers: List<Int>, val prerelease: String?)

    private fun parseVersion(raw: String): ParsedVersion? {
        val normalized = normalizeVersion(raw) ?: return null
        val main = normalized.substringBefore('-')
        val prerelease = normalized.substringAfter('-', "").takeIf { it.isNotEmpty() }
        val numbers = main.split('.').mapNotNull { it.toIntOrNull() }
        if (numbers.size != main.split('.').size) return null
        return ParsedVersion(numbers, prerelease)
    }

    /** Het `digest`-veld van GitHub is `sha256:<hex>`; we bewaren alleen het hex-gedeelte. */
    fun parseDigest(digest: String?): String? {
        val value = digest?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val parts = value.split(':', limit = 2)
        if (parts.size != 2 || !parts[0].equals("sha256", ignoreCase = true)) return null
        val hex = parts[1].lowercase(Locale.ROOT)
        return hex.takeIf { it.length == 64 && it.all { char -> char in '0'..'9' || char in 'a'..'f' } }
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * Leest het antwoord van `releases/latest`. Een concept of een antwoord zonder tag levert null op;
     * de aanroeper toont dan een nette melding in plaats van te crashen.
     */
    fun parseLatestRelease(json: String): ReleaseInfo? = runCatching {
        val root = JSONObject(json)
        if (root.optBoolean("draft", false)) return null
        val tag = root.optString("tag_name").trim()
        if (tag.isEmpty()) return null
        val version = normalizeVersion(tag) ?: tag
        val assets = root.optJSONArray("assets")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                val asset = array.optJSONObject(index) ?: return@mapNotNull null
                val name = asset.optString("name").trim()
                val url = asset.optString("browser_download_url").trim()
                if (name.isEmpty() || url.isEmpty()) return@mapNotNull null
                ReleaseAsset(
                    name = name,
                    downloadUrl = url,
                    sizeBytes = asset.optLong("size", -1L).takeIf { it >= 0 },
                    sha256 = parseDigest(asset.optString("digest").takeIf { asset.has("digest") }),
                )
            }
        }.orEmpty()
        ReleaseInfo(
            tag = tag,
            version = version,
            title = root.optString("name").trim().ifEmpty { "Veyra $version" },
            notes = root.optString("body").orEmpty().trim(),
            htmlUrl = root.optString("html_url").trim(),
            publishedAt = root.optString("published_at").trim().takeIf { it.isNotEmpty() },
            assets = assets,
        )
    }.getOrNull()

    /**
     * Kiest de Windows-installateur uit de bestanden van een uitgave. Voorkeur voor de naam die
     * Gradle jpackage maakt (`Veyra-<versie>.exe`), dan een Velopack/Squirrel-Setup, daarna elke
     * andere Veyra-`.exe`. Een `.msi` kan niet stil over de oude versie heen en doet niet mee.
     */
    fun pickWindowsInstaller(assets: List<ReleaseAsset>, version: String): ReleaseAsset? {
        val exe = assets.filter { it.name.endsWith(".exe", ignoreCase = true) }
        val exact = exe.firstOrNull { it.name.equals("Veyra-$version.exe", ignoreCase = true) }
            ?: exe.firstOrNull { it.name.equals("Veyra-Setup-$version.exe", ignoreCase = true) }
        if (exact != null) return exact
        return exe.firstOrNull { asset ->
            val name = asset.name.lowercase(Locale.ROOT)
            name.startsWith("veyra") && (name.contains("setup") || name.contains("-win"))
        } ?: exe.firstOrNull { it.name.startsWith("Veyra", ignoreCase = true) }
    }

    /**
     * Het batch-bestand dat de app na het bijwerken start: wacht tot de jpackage-installateur klaar is
     * en opent daarna Veyra opnieuw. `jpackage`-EXE's geven `/qn /norestart` door aan de ingebakken
     * MSI (stille installatie), net als de JDK-test voor jpackage op Windows doet. De paden staan in
     * omgevingsvariabelen (zoals Strand doet) zodat spaties en aanhalingstekens geen probleem zijn.
     */
    fun buildUpdateScript(restart: Boolean): String = buildString {
        append("@echo off\r\n")
        append("start \"\" /wait \"%VEYRA_INSTALLER%\" /qn /norestart\r\n")
        if (restart) {
            append("if exist \"%VEYRA_APP%\" start \"\" /d \"%VEYRA_FOLDER%\" \"%VEYRA_APP%\"\r\n")
        }
    }

    /** Bestandsgrootte als `12,3 MB`, voor het voortgangsbericht van de update. */
    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "onbekend"
        if (bytes < 1024) return "$bytes B"
        val units = listOf("KB", "MB", "GB")
        var value = bytes / 1024.0
        var unit = 0
        while (value >= 1024.0 && unit < units.lastIndex) {
            value /= 1024.0
            unit += 1
        }
        val rounded = Math.round(value * 10.0) / 10.0
        return "${rounded.toString().replace('.', ',')} ${units[unit]}"
    }
}
