package com.veyra.windows.data.playback

import com.veyra.windows.data.AppPaths
import okhttp3.OkHttpClient
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/** Gedeelde HTTP-client voor de ondertitelbronnen; volgt wel redirects (downloadlinks wijzen door). */
object SubtitleHttp {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}

/**
 * Bestandsbewerkingen voor ondertitels, zoals Android's `SubtitleFile` en Apple's `SubtitleUnpack`:
 * archieven uitpakken met de eigen soort behouden (`.ass` blijft `.ass`), tekst decoderen (UTF-8 met of
 * zonder BOM, anders Windows-1252), en het laatste tijdstip van een ondertitel lezen.
 */
object SubtitleFiles {
    private val subtitleExtensions = listOf(".srt", ".ass", ".ssa", ".vtt", ".sub")
    private val archiveExtensions = listOf(".zip", ".gzip", ".gz", ".rar", ".7z")

    fun isArchive(bytes: ByteArray): Boolean = bytes.size >= 4 && bytes[0] == 'P'.code.toByte() &&
        bytes[1] == 'K'.code.toByte() && (bytes[2].toInt() == 3 || bytes[2].toInt() == 5 || bytes[2].toInt() == 7)

    /** Het eerste ondertitelbestand in een zip: (naam, inhoud), of null als er geen leesbare ondertitel in zit. */
    fun firstSubtitle(archive: ByteArray): Pair<String, ByteArray>? {
        if (!isArchive(archive)) return null
        return runCatching {
            ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    val lower = name.lowercase()
                    if (!entry.isDirectory && subtitleExtensions.any { lower.endsWith(it) }) {
                        val content = zip.readBytes()
                        if (content.isNotEmpty()) return@runCatching name to content
                    }
                    entry = zip.nextEntry
                }
                null
            }
        }.getOrNull()
    }

    /** Schrijft een ondertitel als los tijdelijk bestand met de eigen extensie, zodat mpv de soort herkent. */
    fun temp(prefix: String, content: ByteArray, suggestedName: String?): File {
        val extension = suggestedName?.lowercase()?.let { name ->
            subtitleExtensions.firstOrNull { name.endsWith(it) }
        } ?: ".srt"
        val dir = AppPaths.cacheDir().resolve("subtitles")
        Files.createDirectories(dir)
        val unique = "${prefix}${System.nanoTime()}$extension"
        val file = dir.resolve(unique).toFile()
        file.writeBytes(content)
        return file
    }

    fun archiveKindFor(path: String): Boolean =
        archiveExtensions.any { path.lowercase().endsWith(it) }

    /** Ondertiteltekst met de juiste tekenset: BOM, anders streng UTF-8, anders Windows-1252. */
    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val strictUtf8 = runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        }.getOrNull()
        if (strictUtf8 != null) return strictUtf8
        return runCatching { String(bytes, Charset.forName("windows-1252")) }.getOrDefault(String(bytes, Charsets.UTF_8))
    }

    /**
     * Het laatste tijdstip (in seconden) van een ondertitelbestand, of null als er geen tijd in staat.
     * Herkent SubRip ("00:01:02,345 --> ..."), WebVTT ("00:01:02.345 --> ...") en ASS ("Dialogue: ...,0:01:02.34,...").
     */
    fun lastCueEnd(text: String): Double? = spans(text).maxOfOrNull { it.end }

    private val clock = Regex("""(?:(\d{1,2}):)?(\d{1,2}):(\d{2})[,.](\d{1,3})""")

    /**
     * Wanneer er tekst staat, op volgorde; regels die elkaar raken of overlappen worden één stuk. Leest SubRip, WebVTT en ASS.
     */
    fun spans(text: String): List<SubtitleSpan> {
        val found = ArrayList<SubtitleSpan>()
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            val times = when {
                trimmed.contains("-->") -> trimmed.split("-->", limit = 2)
                trimmed.startsWith("Dialogue:", ignoreCase = true) -> trimmed.split(',', limit = 4).drop(1).take(2)
                else -> continue
            }
            val start = seconds(times.getOrNull(0)) ?: continue
            val end = seconds(times.getOrNull(1)) ?: continue
            if (end > start && end - start < 600) found += SubtitleSpan(start, end)
            if (found.size >= MAXIMUM_CUES) break
        }
        val merged = ArrayList<SubtitleSpan>()
        for (span in found.sortedBy { it.start }) {
            val last = merged.lastOrNull()
            if (last != null && span.start <= last.end + 0.05) {
                merged[merged.lastIndex] = SubtitleSpan(last.start, maxOf(last.end, span.end))
            } else {
                merged += span
            }
        }
        return merged
    }

    private const val MAXIMUM_CUES = 20_000

    /** "00:01:02,345", "01:02.345" of "0:01:02.34"; "5" na de komma is vijf tienden. */
    private fun seconds(raw: String?): Double? {
        val (hours, minutes, whole, fraction) = clock.find(raw ?: return null)?.destructured ?: return null
        return (hours.toDoubleOrNull() ?: 0.0) * 3600 + minutes.toDouble() * 60 + whole.toDouble() + "0.$fraction".toDouble()
    }

    /** Ruim oude geladen ondertitels uit de cachemap op, zodat die niet blijft groeien. */
    fun pruneOldSubtitles(maxAgeDays: Long = 14) {
        val dir = AppPaths.cacheDir().resolve("subtitles")
        if (!Files.isDirectory(dir)) return
        val cutoff = LocalDate.now().minusDays(maxAgeDays)
        runCatching {
            Files.list(dir).use { stream ->
                stream.forEach { path: Path ->
                    val modified = runCatching { Files.getLastModifiedTime(path) }.getOrNull()?.toInstant()?.atZone(java.time.ZoneId.systemDefault())?.toLocalDate()
                    if (modified != null && modified.isBefore(cutoff)) runCatching { Files.deleteIfExists(path) }
                }
            }
        }
    }
}
