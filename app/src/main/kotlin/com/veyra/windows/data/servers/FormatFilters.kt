package com.veyra.windows.data.servers

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/**
 * Formaten die de kijker niet in de bronnenlijst wil zien (Apple/Google TV: `FormatFilters`).
 * Een releasenaam zegt wat erin zit ("2160p DV Atmos"); zo'n bron wordt uit de lijst verborgen in plaats
 * van onderaan gezet. De zoekopdracht zelf blijft ongewijzigd: een filter uitzetten toont de bron weer
 * zonder opnieuw te zoeken. Bewaard in `%APPDATA%\Veyra\format-filters.json`.
 */
@kotlinx.serialization.Serializable
data class FormatFilters(
    val blocked: Set<String> = emptySet(),
) {
    fun blocks(key: String): Boolean = key in blocked

    fun toggle(key: String): FormatFilters =
        copy(blocked = if (key in blocked) blocked - key else blocked + key)

    companion object {
        const val ATMOS = "atmos"
        const val TRUEHD = "truehd"
        const val DTS_HD = "dts_hd"
        const val DD_PLUS = "dd_plus"
        const val HDR = "hdr"
        const val DOLBY_VISION = "dolby_vision"
        const val UHD = "uhd"

        /** Elke sleutel met de naam die Instellingen toont, in dezelfde volgorde als Google TV. */
        val keys: List<Pair<String, String>> = listOf(
            ATMOS to "Dolby Atmos",
            TRUEHD to "Dolby TrueHD",
            DTS_HD to "DTS-HD en DTS:X",
            DD_PLUS to "Dolby Digital Plus (DD+)",
            HDR to "HDR10 en HLG",
            DOLBY_VISION to "Dolby Vision",
            UHD to "4K (2160p)",
        )

        val known: Set<String> = keys.map { it.first }.toSet()

        fun label(key: String): String = keys.firstOrNull { it.first == key }?.second ?: key

        fun short(key: String): String = when (key) {
            ATMOS -> "Atmos"
            TRUEHD -> "TrueHD"
            DTS_HD -> "DTS-HD"
            DD_PLUS -> "DD+"
            HDR -> "HDR"
            DOLBY_VISION -> "Dolby Vision"
            UHD -> "4K"
            else -> label(key)
        }
    }
}

object FormatFilterRules {
    /** Welke formaten een releasenaam of omschrijving noemt; dezelfde regels als Google TV's `FormatFilters.kt`. */
    fun keysFor(text: String): Set<String> {
        val lower = text.lowercase(Locale.ROOT)
        return buildSet {
            if (Regex("\\batmos\\b").containsMatchIn(lower)) add(FormatFilters.ATMOS)
            if (Regex("\\btruehd\\b").containsMatchIn(lower)) add(FormatFilters.TRUEHD)
            if (Regex("\\bdts[ .:_-]?(hd|x|ma)\\b").containsMatchIn(lower)) add(FormatFilters.DTS_HD)
            if (Regex("\\b(ddp\\d*|eac3|dd\\+)(?![a-z])").containsMatchIn(lower)) add(FormatFilters.DD_PLUS)
            if (Regex("\\b(dolby[ .-]?vision|dovi|dv)\\b").containsMatchIn(lower)) add(FormatFilters.DOLBY_VISION)
            if (Regex("\\b(hdr10\\+?|hdr|hlg)\\b").containsMatchIn(lower)) add(FormatFilters.HDR)
            if (Regex("\\b(2160p|4k|uhd)\\b").containsMatchIn(lower)) add(FormatFilters.UHD)
        }
    }

    /** De formaten van deze bron, gelezen uit naam, omschrijving en releasenaam. */
    fun keysFor(source: PlayableSource): Set<String> =
        keysFor(listOfNotNull(source.name, source.description, source.releaseName).joinToString(" "))

    fun hiddenBy(source: PlayableSource, filters: FormatFilters): Boolean =
        keysFor(source).any { filters.blocks(it) }
}

class FormatFiltersStore(val path: Path = AppPaths.dataDir().resolve("format-filters.json")) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun load(): FormatFilters = runCatching {
        if (!Files.exists(path)) FormatFilters()
        else {
            val stored = json.decodeFromString<FormatFilters>(Files.readString(path))
            FormatFilters(stored.blocked.filter { it in FormatFilters.known }.toSet())
        }
    }.getOrElse { FormatFilters() }

    fun save(filters: FormatFilters) {
        runCatching {
            Files.createDirectories(path.parent)
            Files.writeString(path, json.encodeToString(FormatFilters(filters.blocked.filter { it in FormatFilters.known }.toSet())))
        }
    }
}
