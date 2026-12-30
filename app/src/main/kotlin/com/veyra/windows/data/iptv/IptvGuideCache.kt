package com.veyra.windows.data.iptv

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.IdentityHashMap
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * De bewaarde programmagids van een aanbieder (Apple: `IPTVDiskCache`). Een aanbieder maakt zijn gids
 * op het moment van de vraag en doet daar tot twee minuten over; zonder bewaarde gids stond er na elke
 * start zo lang niets en ging de hele gids telkens opnieuw over de lijn.
 *
 * Alleen de gelezen uitzendingen staan erin, per lijst één regel, zodat er nooit een hele gids als één
 * tekst in het geheugen komt. De bestandsnaam bevat een afdruk van de providergegevens: na een ander
 * adres of wachtwoord geldt de oude gids niet meer.
 */
internal object IptvGuideCache {
    private const val MARKER = "VEYRAGIDS1"

    class Stored(val savedAt: Long, val guide: IptvRepository.ProviderGuide)

    /** Overschrijfbaar in tests, zodat de echte cachemap van de gebruiker ongemoeid blijft. */
    @Volatile
    var directory: Path = AppPaths.cacheDir().resolve("iptv-guide")

    private val json = Json { ignoreUnknownKeys = true }

    private fun safeId(providerId: String): String =
        providerId.replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "provider" }

    private fun fileFor(provider: IptvProvider): Path =
        Files.createDirectories(directory).resolve("${safeId(provider.id)}-${IptvLiveCatalogCache.fingerprint(provider)}.gids")

    fun write(provider: IptvProvider, guide: IptvRepository.ProviderGuide, now: Long): Boolean = runCatching {
        // Dezelfde lijst hangt vaak onder meerdere zenders en sleutels; elke lijst staat er één keer in.
        val lists = ArrayList<List<IptvProgramme>>()
        val numbers = IdentityHashMap<List<IptvProgramme>, Int>()
        fun number(list: List<IptvProgramme>): Int = numbers.getOrPut(list) {
            lists += list
            lists.size - 1
        }
        val channels = guide.byChannel.mapValues { number(it.value) }
        val keys = guide.byKey.mapValues { number(it.value) }

        val target = fileFor(provider)
        val draft = target.resolveSibling("${target.fileName}.nieuw")
        GZIPOutputStream(Files.newOutputStream(draft)).bufferedWriter(StandardCharsets.UTF_8).use { writer ->
            writer.write("$MARKER $now ${lists.size}\n")
            for (list in lists) {
                writer.write(json.encodeToString<List<IptvProgramme>>(list))
                writer.write("\n")
            }
            writer.write(json.encodeToString<Map<String, Int>>(channels))
            writer.write("\n")
            writer.write(json.encodeToString<Map<String, Int>>(keys))
            writer.write("\n")
        }
        runCatching { Files.move(draft, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
            .getOrElse { Files.move(draft, target, StandardCopyOption.REPLACE_EXISTING) }
        true
    }.getOrDefault(false)

    /** De bewaarde gids, of `null` als hij er niet is of niet meer klopt. */
    fun read(provider: IptvProvider): Stored? = runCatching {
        val target = fileFor(provider)
        if (!Files.isRegularFile(target)) return null
        GZIPInputStream(Files.newInputStream(target)).bufferedReader(StandardCharsets.UTF_8).use { reader ->
            val header = reader.readLine()?.split(' ') ?: return null
            if (header.size != 3 || header[0] != MARKER) return null
            val savedAt = header[1].toLongOrNull() ?: return null
            val count = header[2].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val lists = ArrayList<List<IptvProgramme>>(count)
            repeat(count) { lists += json.decodeFromString<List<IptvProgramme>>(reader.readLine() ?: return null) }
            val channels = json.decodeFromString<Map<String, Int>>(reader.readLine() ?: return null)
            val keys = json.decodeFromString<Map<String, Int>>(reader.readLine() ?: return null)
            Stored(
                savedAt,
                IptvRepository.ProviderGuide(channels.mapValues { lists[it.value] }, keys.mapValues { lists[it.value] }),
            )
        }
    }.getOrNull()

    fun delete(providerId: String) {
        val prefix = "${safeId(providerId)}-"
        remove { it.startsWith(prefix) }
    }

    fun clear() = remove { true }

    private fun remove(matches: (String) -> Boolean) {
        runCatching {
            if (!Files.isDirectory(directory)) return
            Files.list(directory).use { stream ->
                stream.forEach { path -> if (matches(path.fileName.toString())) Files.deleteIfExists(path) }
            }
        }
    }
}
