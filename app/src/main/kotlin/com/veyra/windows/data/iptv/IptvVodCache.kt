package com.veyra.windows.data.iptv

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap

/**
 * Korte geheugencache voor film- en seriecatalogi van Xtream-aanbieders (Apple:
 * `IPTVVODCatalogCache`, commit `f81a1d9c`). Een volledige catalogus telt tienduizenden titels;
 * na drie minuten gaat hij echt uit het geheugen, met hoogstens twee catalogi per soort. De
 * schijfkopie hieronder houdt hem zes uur bruikbaar zonder opnieuw te downloaden.
 */
internal class IptvVodMemoryCache<V>(
    private val ttlMs: Long = IptvVodSourceProvider.MEMORY_LIFETIME_MS,
    private val maxEntries: Int = IptvVodSourceProvider.MAX_MEMORY_ENTRIES,
) {
    data class Entry<V>(val at: Long, val value: V)

    private val entries = ConcurrentHashMap<String, Entry<V>>()

    fun get(key: String, now: Long): Entry<V>? {
        val entry = entries[key] ?: return null
        if (now - entry.at >= ttlMs) {
            entries.remove(key, entry)
            return null
        }
        return entry
    }

    fun put(key: String, at: Long, value: V) {
        entries[key] = Entry(at, value)
        evictOldest()
    }

    fun removePrefix(prefix: String) {
        entries.keys.removeIf { it == prefix || it.startsWith("$prefix|") }
    }

    fun clear() = entries.clear()

    /** Gooit weg wat ouder is dan de levensduur; geeft of er daarna nog iets over is. */
    @Synchronized
    fun dropExpired(now: Long): Boolean {
        entries.entries.removeIf { now - it.value.at >= ttlMs }
        return entries.isNotEmpty()
    }

    fun size(): Int = entries.size

    private fun evictOldest() {
        if (entries.size <= maxEntries) return
        entries.entries.sortedBy { it.value.at }
            .take(entries.size - maxEntries)
            .forEach { entries.remove(it.key, it.value) }
    }
}

/**
 * Schijfkopie van een grote IPTV-lijst, regel voor regel in stukken van 1500 titels (Apple:
 * `IPTVDiskCache` + `IPTVVODSourceProvider`, commit `80d6b736`, 26 december 2026). Een film- of
 * serielijst is tientallen MB's; in één keer uitpakken bouwt een tussenstructuur van honderden
 * MB's op. Het bestand heeft de vorm `VEYRALIJST1 <tijdstip> <aantal>` met daarna per regel een
 * JSON-stuk. Schrijven gaat naar een bestand ernaast en wordt daarna in één keer verplaatst.
 */
object IptvVodDiskCache {
    const val MARKER = "VEYRALIJST1"
    const val CHUNK_SIZE = 1500

    /** Overschrijfbaar in tests, zodat de echte cachemap van de gebruiker ongemoeid blijft. */
    @Volatile
    var directory: Path = AppPaths.cacheDir().resolve("iptv-vod")

    data class Stored<T>(val value: T, val savedAt: Long)

    @PublishedApi
    internal val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @PublishedApi
    internal fun ensureDirectory(): Path = Files.createDirectories(directory)

    @PublishedApi
    internal fun fileFor(key: String): Path {
        val safe = key.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return ensureDirectory().resolve("$safe.json")
    }

    inline fun <reified T> write(
        key: String,
        values: List<T>,
        savedAt: Long = System.currentTimeMillis(),
    ): Boolean = try {
        val target = fileFor(key)
        val draft = target.resolveSibling("${target.fileName}.nieuw")
        Files.newBufferedWriter(draft, StandardCharsets.UTF_8).use { writer ->
            writer.write("$MARKER $savedAt ${values.size}")
            writer.newLine()
            var start = 0
            while (start < values.size) {
                val end = minOf(start + CHUNK_SIZE, values.size)
                writer.write(json.encodeToString(values.subList(start, end)))
                writer.newLine()
                start = end
            }
        }
        try {
            Files.move(draft, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(draft, target, StandardCopyOption.REPLACE_EXISTING)
        }
        true
    } catch (_: Exception) {
        false
    }

    /** `null` als er niets staat of het bestand niet leesbaar is; de aanroeper haalt het dan opnieuw op. */
    inline fun <reified T> read(key: String): Stored<List<T>>? {
        val target = fileFor(key)
        if (!Files.isRegularFile(target)) return null
        return try {
            Files.newBufferedReader(target, StandardCharsets.UTF_8).use { reader ->
                val header = reader.readLine()?.split(' ')
                if (header == null || header.size != 3 || header[0] != MARKER) return null
                val savedAt = header[1].toLongOrNull() ?: return null
                val count = header[2].toIntOrNull()?.takeIf { it >= 0 } ?: return null
                val values = ArrayList<T>(minOf(count, 500_000))
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    values += json.decodeFromString<List<T>>(line)
                }
                if (values.size != count) return null
                Stored(values, savedAt)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun modifyTime(key: String): Long? = runCatching {
        val target = fileFor(key)
        if (Files.isRegularFile(target)) Files.getLastModifiedTime(target).toMillis() else null
    }.getOrNull()

    fun delete(key: String) {
        runCatching { Files.deleteIfExists(fileFor(key)) }
    }

    fun clear() {
        runCatching {
            val dir = ensureDirectory()
            Files.list(dir).use { stream ->
                stream.forEach { path -> Files.deleteIfExists(path) }
            }
        }
    }
}
