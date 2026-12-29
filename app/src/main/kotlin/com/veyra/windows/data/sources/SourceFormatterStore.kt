package com.veyra.windows.data.sources

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.ReleaseNameParser
import com.veyra.windows.data.servers.SourceProviderHint
import com.veyra.windows.data.servers.SourceReadyService
import com.veyra.windows.data.servers.displayName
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

    private val patterns = HashMap<String, Regex>()

    private fun regex(pattern: String): Regex =
        synchronized(patterns) { patterns.getOrPut(pattern) { Regex(pattern) } }

    fun values(
        source: PlayableSource,
        title: String,
        year: Int? = null,
        season: Int? = null,
        episode: Int? = null,
        addonName: String? = null,
    ): Map<String, SourceFormatterValue> {
        // Het teken staat alleen in de naam die de server stuurde. Draagt die het,
        // dan is deze release al binnen; haal het uit de tekst voordat de parser
        // de releasenaam leest, en laat een vinkje dat de bron zelf meestuurt
        // (een gezondheidsregel) met rust.
        val listed = source.name.trim().endsWith(libraryMark)
        val named = withoutLibraryMark(source.name)
        val described = if (listed) withoutLibraryMark(source.description) else source.description
        val raw = "$named\n$described"
        val parsed = ReleaseNameParser.parse(named, raw)
        val metadata = source.metadata ?: parsed
        val values = LinkedHashMap<String, SourceFormatterValue>()
        values["stream.title"] = SourceFormatterValue.Str(title)
        values["addon.name"] = SourceFormatterValue.Str(addonName?.takeIf { it.isNotBlank() } ?: source.originLabel)
        values["stream.type"] = SourceFormatterValue.Str(
            if (source.group.equals("IPTV", ignoreCase = true) || source.serverId.startsWith("iptv-")) "iptv" else "http",
        )
        values["stream.description"] = SourceFormatterValue.Str(described)
        values["stream.visualTags"] = SourceFormatterValue.Strings(
            if (metadata.dynamicRange.isEmpty()) parsed.dynamicRange else metadata.dynamicRange,
        )
        values["stream.audioTags"] = SourceFormatterValue.Strings(
            if (metadata.audio.isEmpty()) parsed.audio else metadata.audio,
        )
        values["stream.languages"] = SourceFormatterValue.Strings(
            if (metadata.languages.isEmpty()) parsed.languages else metadata.languages,
        )

        fun text(key: String, value: String?) {
            if (!value.isNullOrEmpty()) values[key] = SourceFormatterValue.Str(value)
        }

        fun match(pattern: String): String? {
            val found = regex(pattern).find(raw) ?: return null
            val group = if (found.groupValues.size > 1) found.groupValues[1] else found.value
            return group.trim().takeIf { it.isNotEmpty() }
        }

        text("stream.resolution", normalizedResolution(metadata.resolution ?: parsed.resolution))
        text("stream.quality", metadata.quality ?: parsed.quality)
        text("stream.encode", metadata.videoCodec ?: parsed.videoCodec)
        if (year != null && year > 0) values["stream.year"] = SourceFormatterValue.Str(year.toString())
        if (season != null && episode != null) {
            values["stream.seasonEpisode"] = SourceFormatterValue.Strings(listOf(season.toString(), episode.toString()))
            val isEpisodeRelease = regex("""(?i)\bS\d{1,3}\s?E\d{1,4}\b""").containsMatchIn(raw)
            val isPack = !isEpisodeRelease &&
                regex("""(?i)\b(S\d{1,3}(?![\dE])|season\s?\d+|complete|pack)\b""").containsMatchIn(raw)
            if (isPack) values["stream.seasonPack"] = SourceFormatterValue.Bool(true)
            values["stream.formattedSeasons"] = SourceFormatterValue.Str("S%02d".format(season))
            if (!isPack) values["stream.formattedEpisodes"] = SourceFormatterValue.Str("E%02d".format(episode))
        }
        if (metadata.languages.isEmpty()) {
            match("""(?m)🗣️?\s*([^\n]+)""")?.let { languages ->
                values["stream.languages"] = SourceFormatterValue.Strings(
                    languages.split(",").map { it.trim() },
                )
            }
        }
        (values["stream.languages"] as? SourceFormatterValue.Strings)?.value?.let { languages ->
            val codes = languages.mapNotNull { languageCode(it) }
            if (codes.isNotEmpty()) values["stream.languageCodes"] = SourceFormatterValue.Strings(codes)
        }
        match("""(?i)\b([257]\.1|[12]\.0)\b""")?.let {
            values["stream.audioChannels"] = SourceFormatterValue.Strings(listOf(it))
        }
        match("""(?m)💬\s*([^\n]+)""")?.let {
            values["stream.subtitles"] = SourceFormatterValue.Strings(it.split(","))
        }
        text("stream.bitrate", metadata.bitrate ?: parsed.bitrate)
        val size = metadata.size ?: parsed.size
        if (size != null) {
            val upper = size.uppercase()
            val part = regex("""[0-9.]+""").find(upper)?.value
            val number = part?.toDoubleOrNull()
            if (number != null) {
                val factor = when {
                    upper.contains("TB") -> 1e12
                    upper.contains("GB") -> 1e9
                    else -> 1e6
                }
                values["stream.size"] = SourceFormatterValue.Num(number * factor)
            }
        }
        text(
            "stream.filename",
            metadata.releaseName ?: parsed.releaseName ?: match("""(?m)(?:▶️|↳)\s*([^\n]+)"""),
        )
        text(
            "stream.indexer",
            SourceReadyService.visibleName(
                metadata.providerName ?: parsed.providerName ?: match("""(?m)(?:🔍|🌐)\s*([^\n|]+)"""),
            ),
        )
        text("stream.folderName", match("""(?m)🗂️?\s*([^\n]+)"""))
        text("stream.message", match("""(?m)ℹ️?\s*([^\n]+)"""))
        match("""👤\s*(\d+)""")?.toDoubleOrNull()?.let { values["stream.seeders"] = SourceFormatterValue.Num(it) }
        text("stream.age", match("""🗓️?\s*([^\n|]+)"""))
        text("stream.releaseGroup", match("""☠️?\s*([^\n|]+)"""))

        // Een release die de server al heeft: het teken staat in de naam die de server stuurde.
        if (listed) values["stream.library"] = SourceFormatterValue.Bool(true)
        // De downloaddienst die deze release al heeft (de server meldt het per stream).
        val ready = source.readyService
        if (!ready.isNullOrEmpty()) {
            values["stream.ready"] = SourceFormatterValue.Bool(true)
            values["stream.readyIn"] = SourceFormatterValue.Str(SourceReadyService.displayName(ready))
        }
        // Providers do not universally supply cache status, folder size, duration or scores.
        // They stay absent instead of being guessed or inferred from a playback URL.
        //
        // Het bibliotheekteken hoort bij de titel bovenaan. Staat het per ongeluk in de
        // tekst waar de releasenaam of het bestand uit komt, dan gaat het daar weg.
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
        )
        names[value.lowercase()]?.let { return it }
        return value.take(2).uppercase()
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
            "stream.subtitles" to SourceFormatterValue.Strings(listOf("Nederlands")),
            "stream.size" to SourceFormatterValue.Num(12_000_000_000.0),
            "stream.bitrate" to SourceFormatterValue.Num(18_000_000.0),
            "stream.type" to SourceFormatterValue.Str("http"),
            "stream.filename" to SourceFormatterValue.Str("Voorbeeldfilm.2026.2160p.mkv"),
            "stream.indexer" to SourceFormatterValue.Str("Voorbeeldbron"),
            "stream.library" to SourceFormatterValue.Bool(true),
            "stream.ready" to SourceFormatterValue.Bool(true),
            "stream.readyIn" to SourceFormatterValue.Str("Klaar om te spelen"),
        )
        val name = runCatching { SourceFormatterEngine.render(value.name, values) }.getOrNull() ?: return null
        val description = runCatching { SourceFormatterEngine.render(value.description, values) }.getOrNull() ?: return null
        return name to description
    }

    /**
     * Naam, beschrijving én bestandsgrootte van één bron (port van Apple's `presentation`).
     * Zonder technische gegevens blijft de naam van de bron staan en valt de beschrijving terug op
     * wat de bron zelf meegaf.
     */
    fun presentation(
        source: PlayableSource,
        title: String,
        year: Int? = null,
        season: Int? = null,
        episode: Int? = null,
        addonName: String? = null,
    ): SourcePresentation {
        val key = "${source.id}|$title|$year|$season|$episode|$addonName|${revision}|${template.hashCode()}"
        cache[key]?.let { return it }

        val values = SourceFormatterContext.values(source, title, year, season, episode, addonName)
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
        val heading = if (!usesCustom && !hasTechnicalDetails) source.displayName else renderedName
        // Een boodschap van een bronleverancier of server is geen broninformatie; zonder technische
        // gegevens blijft de regel onder de titel dan leeg in plaats van een instructie. Het
        // bibliotheekteken gaat er alleen af als de server deze release zelf gemarkeerd heeft.
        val markIsFromHub = values["stream.library"] == SourceFormatterValue.Bool(true)
        val rawDescription = source.description
        val fallback = SourceProviderHint.strip(
            if (markIsFromHub) SourceFormatterContext.withoutLibraryMark(rawDescription) else rawDescription,
        ).orEmpty()
        val description = if (!usesCustom && !hasTechnicalDetails && fallback.isNotEmpty()) {
            "$detail\n$fallback"
        } else {
            detail
        }
        var headingText = if (heading.isEmpty()) source.displayName else heading
        val resultDescription = if (description.isEmpty() && !usesCustom) fallback else description
        // Staat de release al in de archiefbibliotheek van de server, dan komt het teken achter de
        // titel -- ook bij een eigen sjabloon dat het veld niet noemt. Alleen bovenaan.
        if (values["stream.library"] == SourceFormatterValue.Bool(true) && !headingText.contains(SourceFormatterContext.libraryMark)) {
            headingText += " " + SourceFormatterContext.libraryMark
        }
        val sizeText = (values["stream.size"] as? SourceFormatterValue.Num)?.let {
            SourceFormatterEngine.fileSizeText(it.value)
        }
        val result = SourcePresentation(name = headingText, description = resultDescription, sizeText = sizeText)
        if (cache.size >= 400) cache.clear()
        cache[key] = result
        return result
    }
}
