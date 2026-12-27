package com.veyra.windows.data.updater

import com.veyra.windows.data.AppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Een mislukte controle of download met een melding die rechtstreeks aan de kijker getoond kan worden. */
class UpdateCheckException(message: String) : Exception(message)

/** De uitkomst van één controle op een nieuwe versie. */
sealed interface UpdateCheckResult {
    data object UpToDate : UpdateCheckResult
    data class Available(val release: ReleaseInfo, val asset: ReleaseAsset) : UpdateCheckResult

    /** Er is een nieuwere uitgave, maar er hangt (nog) geen Windows-installateur aan. */
    data class NoInstaller(val release: ReleaseInfo) : UpdateCheckResult
}

/**
 * De updatecontrole en de stille installatie, zoals Strand voor Windows doet: de app kijkt bij de
 * uitgaven van de eigen opslagplaats (GitHub Releases, geen eigen server), downloadt de nieuwe
 * jpackage-installateur naar de tijdelijke map, controleert het SHA-256-controlegetal als GitHub dat
 * meegeeft, start de installateur met `/qn /norestart` en opent daarna de nieuwe versie weer.
 */
class AppUpdater(
    private val currentVersion: String = AppInfo.VERSION,
    private val latestReleaseUrl: String = AppInfo.LATEST_RELEASE_API,
    private val http: OkHttpClient = sharedHttp(),
    private val tempDir: Path = Paths.get(System.getProperty("java.io.tmpdir") ?: ".", "Veyra-update"),
    private val windows: Boolean = System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT).contains("win"),
) {
    /** Of deze app de installateur ook kan starten (alleen op Windows). */
    fun canInstall(): Boolean = windows

    /** Het pad van de draaiende app, zoals jpackage het meegeeft; null bij `gradle run`. */
    fun appPath(): String? = System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }

    suspend fun check(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(latestReleaseUrl)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "${AppInfo.NAME}-Windows/$currentVersion")
            .build()
        http.newCall(request).execute().use { response ->
            if (response.code == 404) {
                throw UpdateCheckException("Er staat nog geen uitgave van Veyra voor Windows klaar.")
            }
            if (!response.isSuccessful) {
                throw UpdateCheckException("De updatecontrole kreeg geen goed antwoord (HTTP ${response.code}).")
            }
            val body = response.body?.string().orEmpty()
            val release = UpdaterLogic.parseLatestRelease(body)
                ?: throw UpdateCheckException("Het antwoord van GitHub kon niet worden gelezen.")
            if (!UpdaterLogic.isNewer(release.version, currentVersion)) {
                return@withContext UpdateCheckResult.UpToDate
            }
            val asset = UpdaterLogic.pickWindowsInstaller(release.assets, release.version)
                ?: return@withContext UpdateCheckResult.NoInstaller(release)
            UpdateCheckResult.Available(release, asset)
        }
    }

    /**
     * Downloadt de installateur naar de tijdelijke map met voortgang en controleert het
     * SHA-256-controlegetal en de bestandsgrootte. Een onvolledige of beschadigde download wordt
     * weggegooid en geeft een [UpdateCheckException].
     */
    suspend fun download(
        asset: ReleaseAsset,
        onProgress: (received: Long, total: Long) -> Unit = { _, _ -> },
    ): File = withContext(Dispatchers.IO) {
        val safeName = asset.name.substringAfterLast('/').substringAfterLast('\\').trim()
        if (safeName.isEmpty() || !safeName.endsWith(".exe", ignoreCase = true)) {
            throw UpdateCheckException("Het bestand van de uitgave is geen Windows-installateur.")
        }
        Files.createDirectories(tempDir)
        val target = tempDir.resolve(safeName)
        val partial = tempDir.resolve("$safeName.part")
        val request = Request.Builder()
            .url(asset.downloadUrl)
            .header("Accept", "application/octet-stream")
            .header("User-Agent", "${AppInfo.NAME}-Windows/$currentVersion")
            .build()
        try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw UpdateCheckException("De installateur kon niet worden gedownload (HTTP ${response.code}).")
                }
                val body = response.body ?: throw UpdateCheckException("De download gaf geen bestand terug.")
                val contentLength = body.contentLength().takeIf { it > 0 }
                val total = asset.sizeBytes ?: contentLength ?: -1L
                val digest = MessageDigest.getInstance("SHA-256")
                var received = 0L
                var lastReported = 0L
                body.byteStream().use { input ->
                    Files.newOutputStream(partial).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            received += read
                            if (received - lastReported >= 128 * 1024 || (total > 0 && received >= total)) {
                                lastReported = received
                                onProgress(received, total)
                            }
                        }
                    }
                }
                onProgress(received, total)
                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                val expectedSha = asset.sha256?.lowercase(Locale.ROOT)
                if (expectedSha != null && actualSha != expectedSha) {
                    throw UpdateCheckException("De gedownloade installateur is beschadigd (het controlegetal klopt niet).")
                }
                if (asset.sizeBytes != null && received != asset.sizeBytes) {
                    throw UpdateCheckException("De download is niet compleet (${received} van ${asset.sizeBytes} bytes).")
                }
                runCatching { Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING) }
                    .getOrElse {
                        Files.deleteIfExists(target)
                        Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING)
                    }
                target.toFile()
            }
        } catch (error: Exception) {
            runCatching { Files.deleteIfExists(partial) }
            throw error
        }
    }

    /**
     * Schrijft `update.cmd` naast de installateur en start het via cmd.exe: de app sluit daarna, de
     * installateur installeert stil en start Veyra weer. Geeft false als dat niet kan (niet op Windows,
     * geen installateur of start mislukt). Op macOS/Linux (ontwikkeling) gebeurt er niets.
     */
    fun launchInstaller(installer: File, appPath: String? = appPath()): Boolean {
        if (!windows) return false
        if (!installer.isFile) return false
        return runCatching {
            val folder = installer.parentFile ?: return false
            val script = File(folder, "update.cmd")
            script.writeText(UpdaterLogic.buildUpdateScript(restart = !appPath.isNullOrBlank()))
            val systemRoot = System.getenv("SystemRoot")?.takeIf { it.isNotBlank() } ?: "C:\\Windows"
            val command = listOf(File(systemRoot, "System32\\cmd.exe").absolutePath, "/d", "/c", script.absolutePath)
            val builder = ProcessBuilder(command)
                .directory(folder)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
            builder.environment()["VEYRA_INSTALLER"] = installer.absolutePath
            if (!appPath.isNullOrBlank()) {
                builder.environment()["VEYRA_APP"] = appPath
                builder.environment()["VEYRA_FOLDER"] = File(appPath).parent ?: folder.absolutePath
            }
            builder.start()
            true
        }.getOrDefault(false)
    }

    /** Opent de releasepagina in de browser, als terugval wanneer bijwerken niet kan. */
    fun openReleasePage(url: String): Boolean = runCatching {
        val address = URI(url.ifBlank { AppInfo.RELEASES_URL })
        if (java.awt.Desktop.isDesktopSupported()) {
            val desktop = java.awt.Desktop.getDesktop()
            if (desktop.isSupported(java.awt.Desktop.Action.BROWSE)) {
                desktop.browse(address)
                return true
            }
        }
        false
    }.getOrDefault(false)

    companion object {
        fun sharedHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
