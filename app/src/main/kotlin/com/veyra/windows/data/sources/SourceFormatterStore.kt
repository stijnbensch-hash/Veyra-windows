package com.veyra.windows.data.sources

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.formatSizeBytes
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/**
 * Bouwt de formatterwaarden uit wat een bron echt meestuurt (port van Apple's
 * `SourceFormatterContext`). Alleen zichtbare gegevens: streamadressen, tokens en aanmeldgegevens
 * komen er nooit in. Wat een bron niet meldt, blijft leeg in plaats van geraden.
 */
object SourceFormatterContext {
    /** Het teken dat de server achter een titel zet als de release al in zijn bibliotheek staat. */
    const val libraryMark = "✅"

    fun withoutLibraryMark(text: String): String {
        var value = text.trim()
        while (value.endsWith(libraryMark)) {
            value = value.dropLast(libraryMark.length).trim()
        }
        return value
    }

    fun values(
        source: PlayableSource,
        title: String,
        year: Int? = null,
        season: Int? = null,
        episode: Int? = null,
    ): Map<String, SourceFormatterValue> {
        val listed = source.name.trimEnd().endsWith(libraryMark)
        val named = withoutLibraryMark(source.name)
        val described = if (listed) withoutLibraryMark(source.description) else source.description
        val raw = listOfNotNull(named, described, source.releaseName?.takeIf { it.isNotBlank() }).joinToString("\n")
        val values = LinkedHashMap<String, SourceFormatterValue>()

        fun text(key: String, value: String?) {
            if (!value.isNullOrEmpty()) values[key] = SourceFormatterValue.Str(value)
        }

        fun match(pattern: String): String? {
            val found = Regex(pattern).find(raw) ?: return null
            val group = if (found.groupValues.size > 1) found.groupValues[1] else found.value
            return group.trim().takeIf { it.isNotEmpty() }
        }

        values["stream.title"] = SourceFormatterValue.Str(title)
        values["addon.name"] = SourceFormatterValue.Str(source.originLabel)
        values["stream.type"] = SourceFormatterValue.Str(
            if (source.group.equals("IPTV", ignoreCase = true) || source.serverId.startsWith("iptv-")) "iptv" else "http",
        )
        values["stream.description"] = SourceFormatterValue.Str(described)

        val resolution = match("(?i)\\b(2160p|4k|uhd|1080p|fhd|1080i|720p|576p|480p|360p)\\b")
        normalizedResolution(resolution)?.let { values["stream.resolution"] = SourceFormatterValue.Str(it) }

        val qualityRaw = match("(?i)\\b(remux|bluray|blu-ray|web-dl|webrip|web|hdtv|dvdrip|dvd|hdrip)\\b")
        val quality = when (qualityRaw?.lowercase()) {
            "remux" -> "Remux"
            "bluray", "blu-ray" -> "BluRay"
            "web-dl" -> "WEB-DL"
            "webrip" -> "WEBRip"
            "web" -> "Web"
            "hdtv" -> "HDTV"
            "dvdrip", "dvd" -> "DVD"
            "hdrip" -> "HDRip"
            else -> null
        }
        text("stream.quality", quality)

        val encode = when {
            match("(?i)\\b(hevc|x265|h\\.?265)\\b") != null -> "HEVC"
            match("(?i)\\b(avc|x264|h\\.?264)\\b") != null -> "H.264"
            match("(?i)\\bav1\\b") != null -> "AV1"
            match("(?i)\\b(vp9)\\b") != null -> "VP9"
            else -> null
        }
        text("stream.encode", encode)

        val visualTags = LinkedHashSet<String>()
        if (match("(?i)\\b(dolby[ .-]?vision|dovi|dv)\\b") != null) visualTags.add("DV")
        if (match("(?i)\\bhdr10\\+") != null) visualTags.add("HDR10+")
        if (match("(?i)\\b(hdr10|hdr)\\b") != null) visualTags.add("HDR")
        if (match("(?i)\\bhlg\\b") != null) visualTags.add("HLG")
        if (visualTags.isNotEmpty()) {
            values["stream.visualTags"] = SourceFormatterValue.Strings(visualTags.toList())
        }

        val audioTags = LinkedHashSet<String>()
        if (match("(?i)\\batmos\\b") != null) audioTags.add("Atmos")
        if (match("(?i)\\btruehd\\b") != null) audioTags.add("TrueHD")
        if (match("(?i)\\bdts[ .:_-]?x\\b") != null) audioTags.add("DTS:X")
        else if (match("(?i)\\bdts[ .:_-]?hd\\b") != null) audioTags.add("DTS-HD")
        else if (match("(?i)\\bdts\\b") != null) audioTags.add("DTS")
        if (match("(?i)\\b(ddp\\d*|eac3|dd\\+)\\b") != null) audioTags.add("DD+")
        else if (match("(?i)\\b(ac3|dd|dolby digital)\\b") != null) audioTags.add("DD")
        if (match("(?i)\\bflac\\b") != null) audioTags.add("FLAC")
        if (match("(?i)\\bopus\\b") != null) audioTags.add("Opus")
        if (match("(?i)\\b(aac)\\b") != null) audioTags.add("AAC")
        if (audioTags.isNotEmpty()) {
            values["stream.audioTags"] = SourceFormatterValue.Strings(audioTags.toList())
        }
        match("(?i)(?<![0-9.])([257]\\.[01]|[12]\\.0)\\b")?.let {
            values["stream.audioChannels"] = SourceFormatterValue.Strings(listOf(it))
        }

        val languages = source.audioLanguages.takeIf { it.isNotEmpty() }
            ?: match("(?m)🗣️?\\s*([^\\n]+)")?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
        if (!languages.isNullOrEmpty()) {
            values["stream.languages"] = SourceFormatterValue.Strings(languages)
            val codes = languages.mapNotNull { languageCode(it) }
            if (codes.isNotEmpty()) values["stream.languageCodes"] = SourceFormatterValue.Strings(codes)
        }
        match("(?m)💬\\s*([^\\n]+)")?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.let {
            values["stream.subtitles"] = SourceFormatterValue.Strings(it)
        }

        match("(?i)\\b(\\d+(?:\\.\\d+)?\\s*(?:Mbps|kbps))\\b")?.let { bitrateText ->
            val number = Regex("\\d+(?:\\.\\d+)?").find(bitrateText)?.value?.toDoubleOrNull()
            val unit = if (bitrateText.contains("Mbps", ignoreCase = true)) 1_000_000.0 else 1_000.0
            if (number != null) values["stream.bitrate"] = SourceFormatterValue.Num(number * unit)
        }

        val sizeBytes = source.sizeBytes?.takeIf { it > 0 } ?: parseSize(raw)
        if (sizeBytes != null) values["stream.size"] = SourceFormatterValue.Num(sizeBytes.toDouble())

        if (year != null && year > 0) values["stream.year"] = SourceFormatterValue.Str(year.toString())
        if (season != null && episode != null) {
            values["stream.seasonEpisode"] = SourceFormatterValue.Strings(listOf(season.toString(), episode.toString()))
            val isEpisodeRelease = Regex("(?i)\\bS\\d{1,3}\\s?E\\d{1,4}\\b").containsMatchIn(raw)
            val isPack = !isEpisodeRelease && Regex("(?i)\\b(S\\d{1,3}(?![\\dE])|season\\s?\\d+|complete|pack)\\b").containsMatchIn(raw)
            if (isPack) values["stream.seasonPack"] = SourceFormatterValue.Bool(true)
            values["stream.formattedSeasons"] = SourceFormatterValue.Str("S%02d".format(season))
            if (!isPack) values["stream.formattedEpisodes"] = SourceFormatterValue.Str("E%02d".format(episode))
        }

        text("stream.filename", source.releaseName?.takeIf { it.isNotBlank() } ?: match("(?m)(?:▶️|↳)\\s*([^\\n]+)"))
        text("stream.indexer", source.group?.takeIf { it.isNotBlank() && it != source.serverName && !it.equals("IPTV", ignoreCase = true) })
        text("stream.folderName", match("(?m)🗂️?\\s*([^\\n]+)"))
        text("stream.message", match("(?m)ℹ️?\\s*([^\\n]+)"))
        match("👤\\s*(\\d+)")?.toDoubleOrNull()?.let { values["stream.seeders"] = SourceFormatterValue.Num(it) }
        text("stream.age", match("(?m)🗓️?\\s*([^\\n|]+)"))
        text("stream.releaseGroup", match("(?m)☠️?\\s*([^\\n|]+)"))

        if (listed) values["stream.library"] = SourceFormatterValue.Bool(true)
        if (listed) {
            for (key in listOf("stream.description", "stream.filename", "stream.folderName")) {
                val current = values[key]
                if (current is SourceFormatterValue.Str) {
                    val cleaned = withoutLibraryMark(current.value)
                    if (cleaned != current.value) values[key] = SourceFormatterValue.Str(cleaned)
                }
            }
        }
        return values
    }

    /** Zet resolutienamen om naar de vaste schrijfwijze (2160p, 1080p, ...). */
    private fun normalizedResolution(raw: String?): String? {
        if (raw.isNullOrEmpty()) return raw
        return when (raw.uppercase()) {
            "4K", "UHD", "2160P" -> "2160p"
            "FHD", "1080P" -> "1080p"
            "HD", "720P" -> "720p"
            else -> raw.lowercase()
        }
    }

    /** Tweeletterige taalcode uit een code of taalnaam ("English" -> "EN"). */
    private fun languageCode(raw: String): String? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        if (value.length == 2) return value.uppercase()
        val names = mapOf(
            "english" to "EN", "dutch" to "NL", "french" to "FR", "german" to "DE", "spanish" to "ES",
            "italian" to "IT", "portuguese" to "PT", "japanese" to "JA", "korean" to "KO",
            "russian" to "RU", "chinese" to "ZH", "turkish" to "TR", "polish" to "PL",
            "swedish" to "SV", "norwegian" to "NO", "danish" to "DA", "finnish" to "FI",
            "arabic" to "AR", "hindi" to "HI",
            "nederlands" to "NL", "engels" to "EN", "frans" to "FR", "duits" to "DE",
            "spaans" to "ES", "italiaans" to "IT", "portugees" to "PT", "japans" to "JA",
            "koreaans" to "KO", "russisch" to "RU", "chinees" to "ZH", "turks" to "TR",
            "pools" to "PL", "zweeds" to "SV", "noors" to "NO", "deens" to "DA",
            "fins" to "FI", "arabisch" to "AR",
        )
        names[value.lowercase()]?.let { return it }
        return value.take(2).uppercase()
    }

    private fun parseSize(raw: String): Long? {
        val found = Regex("(?i)\\b(\\d+(?:[.,]\\d+)?)\\s*(TB|GB|MB)\\b").find(raw) ?: return null
        val number = found.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val factor = when (found.groupValues[2].uppercase()) {
            "TB" -> 1_000_000_000_000.0
            "GB" -> 1_000_000_000.0
            else -> 1_000_000.0
        }
        return (number * factor).toLong()
    }
}

/** Wat één bronrij toont na het toepassen van de formatter. */
data class SourcePresentation(val name: String, val description: String, val sizeText: String?)

/**
 * De bronformatter (port van Apple's `SourceFormatterStore`): standaard de Veyra-formatter, of een
 * eigen sjabloon dat in `source-formatter.json` naast de app-gegevens staat. Het formatteren van
 * één rij kost twee template-renders; de uitkomst blijft in de cache tot de formatter wijzigt.
 */
object SourceFormatterStore {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    var template by mutableStateOf(SourceFormatterTemplate.standard)
        private set
    var usesCustom by mutableStateOf(false)
        private set
    /** Telt op bij elke wijziging; de bronlijst gebruikt dit als sleutel voor zijn cache. */
    var revision by mutableStateOf(0)
        private set

    private var loaded = false
    private var file: Path? = null
    private var cache = HashMap<String, SourcePresentation>()

    fun configure(path: Path = AppPaths.dataDir().resolve("source-formatter.json")) {
        if (loaded && file == path) return
        file = path
        loaded = true
        load()
    }

    private fun load() {
        val path = file ?: return
        val stored = runCatching {
            if (!Files.exists(path)) return@runCatching null
            if (Files.size(path) > 65_536) return@runCatching null
            val value = json.decodeFromString<SourceFormatterTemplate>(Files.readString(path))
            value.validate()
            value
        }.getOrNull()
        when {
            stored == null -> {
                template = SourceFormatterTemplate.standard
                usesCustom = false
            }
            stored == SourceFormatterTemplate.previousStandard -> {
                runCatching { Files.deleteIfExists(path) }
                template = SourceFormatterTemplate.standard
                usesCustom = false
            }
            else -> {
                template = stored
                usesCustom = true
            }
        }
        revision += 1
        cache.clear()
    }

    /** Bewaart een eigen formatter. Ongeldige tekst wordt niet bewaard; de vorige keuze blijft. */
    fun save(value: SourceFormatterTemplate) {
        value.validate()
        val path = file ?: AppPaths.dataDir().resolve("source-formatter.json").also { file = it }
        runCatching {
            Files.createDirectories(path.parent)
            Files.writeString(path, json.encodeToString(value))
        }.getOrThrow()
        template = value
        usesCustom = true
        revision += 1
        cache.clear()
    }

    /** Terug naar de Veyra-standaard. */
    fun reset() {
        val path = file ?: AppPaths.dataDir().resolve("source-formatter.json")
        runCatching { Files.deleteIfExists(path) }
        template = SourceFormatterTemplate.standard
        usesCustom = false
        revision += 1
        cache.clear()
    }

    /** Leest een JSON-bestand met `name` en `description` (maximaal 64 KB) en controleert het. */
    fun decode(jsonText: String): SourceFormatterTemplate {
        if (jsonText.toByteArray(Charsets.UTF_8).size > 65_536) {
            throw SourceFormatterError("Gebruik een JSON-bestand van maximaal 64 KB.")
        }
        val value = try {
            json.decodeFromString<SourceFormatterTemplate>(jsonText)
        } catch (_: Exception) {
            throw SourceFormatterError("De JSON moet de tekstvelden name en description bevatten.")
        }
        value.validate()
        return value
    }

    /** Het voorbeeld in de instellingen (Apple: `SourceFormatterSettingsView.preview`). */
    fun preview(value: SourceFormatterTemplate): Pair<String, String>? {
        if (runCatching { value.validate() }.isFailure) return null
        val values: Map<String, SourceFormatterValue> = mapOf(
            "addon.name" to SourceFormatterValue.Str("Voorbeeldbron"),
            "stream.resolution" to SourceFormatterValue.Str("4K"),
            "stream.title" to SourceFormatterValue.Str("Voorbeeldfilm"),
            "stream.year" to SourceFormatterValue.Str("2026"),
            "stream.quality" to SourceFormatterValue.Str("WEB-DL"),
            "stream.encode" to SourceFormatterValue.Str("HEVC"),
            "stream.visualTags" to SourceFormatterValue.Strings(listOf("HDR10")),
            "stream.audioTags" to SourceFormatterValue.Strings(listOf("DD+")),
            "stream.audioChannels" to SourceFormatterValue.Strings(listOf("5.1")),
            "stream.languages" to SourceFormatterValue.Strings(listOf("Nederlands", "Engels")),
            "stream.languageCodes" to SourceFormatterValue.Strings(listOf("NL", "EN")),
            "stream.subtitles" to SourceFormatterValue.Strings(listOf("Nederlands")),
            "stream.size" to SourceFormatterValue.Num(12_000_000_000.0),
            "stream.bitrate" to SourceFormatterValue.Num(18_000_000.0),
            "stream.type" to SourceFormatterValue.Str("http"),
            "stream.filename" to SourceFormatterValue.Str("Voorbeeldfilm.2026.2160p.mkv"),
            "stream.indexer" to SourceFormatterValue.Str("Voorbeeldbron"),
            "stream.library" to SourceFormatterValue.Bool(true),
        )
        val name = runCatching { SourceFormatterEngine.render(value.name, values) }.getOrNull() ?: return null
        val description = runCatching { SourceFormatterEngine.render(value.description, values) }.getOrNull() ?: return null
        return name to description
    }

    /**
     * Naam en beschrijving van één bron. Zonder technische gegevens (IPTV, mediaserver zonder
     * releasenaam) blijft de naam van de bron staan, net als in Apple's `presentation`.
     */
    fun presentation(
        source: PlayableSource,
        title: String,
        year: Int? = null,
        season: Int? = null,
        episode: Int? = null,
    ): SourcePresentation {
        val key = "${source.id}|$title|$year|$season|$episode|${revision}|${template.hashCode()}"
        cache[key]?.let { return it }

        val values = SourceFormatterContext.values(source, title, year, season, episode)
        val renderedName = runCatching { SourceFormatterEngine.render(template.name, values) }.getOrNull().orEmpty()
        val renderedDetail = runCatching { SourceFormatterEngine.render(template.description, values) }.getOrNull().orEmpty()
        val detail = if (usesCustom) {
            renderedDetail
        } else {
            renderedDetail.lines().joinToString("\n") { line ->
                var trimmed = line
                for (prefix in listOf("| ", "· ", "/ ")) {
                    if (trimmed.startsWith(prefix)) trimmed = trimmed.drop(prefix.length)
                }
                trimmed
            }
        }
        val hasTechnicalDetails = values.containsKey("stream.resolution") ||
            values.containsKey("stream.quality") ||
            values.containsKey("stream.size")
        val displayName = source.name.ifBlank { source.serverName }
        var heading = if (!usesCustom && !hasTechnicalDetails) displayName else renderedName.ifEmpty { displayName }
        val fallback = source.description
        val description = when {
            !usesCustom && !hasTechnicalDetails && fallback.isNotBlank() ->
                listOf(detail, fallback).filter { it.isNotBlank() }.joinToString("\n")
            detail.isEmpty() && !usesCustom -> fallback
            else -> detail
        }
        if (values["stream.library"] == SourceFormatterValue.Bool(true) && !heading.contains(SourceFormatterContext.libraryMark)) {
            heading += " " + SourceFormatterContext.libraryMark
        }
        val sizeText = source.sizeBytes?.takeIf { it > 0 }?.let { formatSizeBytes(it) }
        val result = SourcePresentation(name = heading, description = description, sizeText = sizeText)
        if (cache.size >= 400) cache.clear()
        cache[key] = result
        return result
    }
}
