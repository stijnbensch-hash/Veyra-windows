package com.veyra.windows.data.iptv

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermission
import java.security.MessageDigest
import java.util.Locale

/** Eén opgehaalde zenderlijst met de gegevens waarmee de volledigheid te toetsen is. */
data class LiveCatalog(
    val channels: List<IptvChannel>,
    val categoryCount: Int = 0,
    val radioGroups: Set<String> = emptySet(),
)

/**
 * De bewaarde live-zenderlijst van een aanbieder (Apple: `VeyraEPGStore` + `IPTVDiskCache`).
 * Bij het opstarten staat de lijst er meteen uit de schijfcache, ook als hij intussen ouder is;
 * een lijst die alleen radiostreams bevat of bij het lezen niet meer bij de huidige provider past,
 * wordt niet gebruikt en de app haalt dan gewoon opnieuw op. De sleutel in de bestandsnaam is een
 * hash van de providergegevens, zodat een gewijzigd adres of wachtwoord de oude lijst niet meer
 * laat kloppen en oude streamadressen niet worden gebruikt.
 */
@Serializable
data class StoredLiveCatalog(
    val savedAt: Long,
    val categoryCount: Int = 0,
    val radioGroups: List<String> = emptyList(),
    val channels: List<IptvChannel> = emptyList(),
)

object IptvLiveCatalogCache {
    const val MARKER = "VEYRALIVE1"

    /** Overschrijfbaar in tests, zodat de echte cachemap van de gebruiker ongemoeid blijft. */
    @Volatile
    var directory: Path = AppPaths.cacheDir().resolve("iptv-live")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun safeId(providerId: String): String =
        providerId.replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "provider" }

    /** Een korte hash van alles wat de opgeslagen zenders en streamadressen bepaalt. */
    fun fingerprint(provider: IptvProvider): String {
        val parts = listOf(
            provider.kind.name,
            provider.displayName,
            provider.playlistUrl,
            provider.backupPlaylistUrl.orEmpty(),
            provider.serverUrl,
            provider.portalUrl,
            provider.username,
            provider.password,
            provider.backupServerUrl.orEmpty(),
            provider.ownGuideUrl.orEmpty(),
        )
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(parts.joinToString("\u0000").toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { String.format(Locale.ROOT, "%02x", it) }.take(20)
    }

    fun fileFor(provider: IptvProvider): Path =
        Files.createDirectories(directory).resolve("${safeId(provider.id)}-${fingerprint(provider)}.cache")

    /**
     * Bewaart de lijst als hij niet leeg is en niet alleen uit radiostreams bestaat. Geeft terug
     * of het bestand geschreven is; een schijffout mag het kijken nooit tegenhouden.
     */
    fun write(
        provider: IptvProvider,
        catalog: LiveCatalog,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!IptvCatalogGuard.looksComplete(catalog.channels, catalog.categoryCount, catalog.radioGroups)) return false
        return try {
            val target = fileFor(provider)
            val draft = target.resolveSibling("${target.fileName}.nieuw")
            val stored = StoredLiveCatalog(
                savedAt = now,
                categoryCount = catalog.categoryCount,
                radioGroups = catalog.radioGroups.sorted(),
                channels = catalog.channels,
            )
            Files.newBufferedWriter(draft, StandardCharsets.UTF_8).use { writer ->
                writer.write("$MARKER $now ${stored.channels.size}")
                writer.newLine()
                writer.write(json.encodeToString(stored))
            }
            restrictPermissions(draft)
            try {
                Files.move(draft, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(draft, target, StandardCopyOption.REPLACE_EXISTING)
            }
            restrictPermissions(target)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Leest de lijst terug als hij bij deze provider hoort en volledig is. Een beschadigd bestand,
     * een oude sleutel (ander adres of wachtwoord) of een radio-only lijst levert `null` op.
     */
    fun read(provider: IptvProvider): StoredLiveCatalog? {
        val target = runCatching { fileFor(provider) }.getOrNull() ?: return null
        if (!Files.isRegularFile(target)) return null
        return try {
            val lines = Files.newBufferedReader(target, StandardCharsets.UTF_8).use { reader ->
                val header = reader.readLine()?.split(' ')
                if (header == null || header.size != 3 || header[0] != MARKER) return null
                val count = header[2].toIntOrNull()?.takeIf { it >= 0 } ?: return null
                val body = reader.readText()
                val stored = json.decodeFromString<StoredLiveCatalog>(body)
                if (stored.channels.size != count) return null
                stored
            }
            val stored = lines
            if (!IptvCatalogGuard.looksComplete(stored.channels, stored.categoryCount, stored.radioGroups.toSet())) return null
            if (stored.channels.any { it.providerId != provider.id }) return null
            stored
        } catch (_: Exception) {
            null
        }
    }

    /** Wist alle bewaarde lijsten van één aanbieder (bijvoorbeeld na verwijderen of wijzigen). */
    fun delete(providerId: String) {
        runCatching {
            if (!Files.isDirectory(directory)) return
            val prefix = "${safeId(providerId)}-"
            Files.list(directory).use { stream ->
                stream.forEach { path ->
                    if (path.fileName.toString().startsWith(prefix)) Files.deleteIfExists(path)
                }
            }
        }
    }

    /** Wist alle bewaarde live-zenderlijsten ("Cache legen"). */
    fun clear() {
        runCatching {
            if (!Files.isDirectory(directory)) return
            Files.list(directory).use { stream ->
                stream.forEach { path -> Files.deleteIfExists(path) }
            }
        }
    }

    private fun restrictPermissions(path: Path) {
        runCatching {
            if (Files.getFileStore(path).supportsFileAttributeView(java.nio.file.attribute.PosixFileAttributeView::class.java)) {
                Files.setPosixFilePermissions(path, setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE))
            }
        }
    }
}
