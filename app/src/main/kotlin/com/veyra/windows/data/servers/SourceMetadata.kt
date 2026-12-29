package com.veyra.windows.data.servers

/**
 * Gestructureerde gegevens van een bron, gelezen uit wat de server of hub meestuurt (port van Apple's
 * `SourceMetadata` en `ReleaseNameParser`). Alleen zichtbare gegevens: geen adressen of tokens.
 */
data class SourceMetadata(
    val resolution: String? = null,
    val videoCodec: String? = null,
    val dynamicRange: List<String> = emptyList(),
    val quality: String? = null,
    val size: String? = null,
    val bitrate: String? = null,
    val languages: List<String> = emptyList(),
    val audio: List<String> = emptyList(),
    val releaseName: String? = null,
    val providerName: String? = null,
)

/**
 * Leest kwaliteit, resolutie, geluid, talen, grootte, bestandsnaam en indexeerder uit de naam en
 * beschrijving van een bron (port van Apple's `ReleaseNameParser`).
 */
object ReleaseNameParser {
    private val parseCache = object : LinkedHashMap<String, SourceMetadata>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SourceMetadata>?): Boolean = size > 512
    }

    fun parse(name: String? = null, description: String? = null): SourceMetadata {
        val safeName = name.orEmpty()
        val safeDescription = description.orEmpty()
        val key = "$safeName\u001F$safeDescription"
        synchronized(parseCache) { parseCache[key] }?.let { return it }
        val parsed = compute(safeName, safeDescription)
        synchronized(parseCache) { parseCache[key] = parsed }
        return parsed
    }

    private fun compute(name: String, description: String): SourceMetadata {
        val combined = "$name\n$description"
        val uppercased = combined.uppercase()
        return SourceMetadata(
            resolution = resolution(uppercased),
            videoCodec = videoCodec(uppercased),
            dynamicRange = dynamicRange(uppercased),
            quality = quality(uppercased),
            size = regexFirstMatch("""(?i)\b\d+(?:\.\d+)?\s*(?:TB|GB|MB)\b""", description),
            bitrate = regexFirstMatch("""(?i)\b\d+(?:\.\d+)?\s*(?:Mbps|Kbps)\b""", description),
            languages = languages(description),
            audio = audio(description),
            releaseName = releaseName(description),
            providerName = providerName(description),
        )
    }

    private fun resolution(text: String): String? = when {
        text.contains("2160P") || text.contains("4K") -> "4K"
        text.contains("1080P") -> "1080P"
        text.contains("720P") -> "720P"
        text.contains("480P") -> "480P"
        else -> null
    }

    private fun videoCodec(text: String): String? = when {
        text.contains("HEVC") || text.contains("H.265") || text.contains("X265") -> "HEVC"
        text.contains("AVC") || text.contains("H.264") || text.contains("X264") -> "AVC"
        text.contains("AV1") -> "AV1"
        else -> null
    }

    private fun dynamicRange(text: String): List<String> {
        val values = ArrayList<String>()
        if (text.contains("DV") || text.contains("DOLBY VISION")) values += "DV"
        if (text.contains("HDR10+")) values += "HDR10+"
        else if (text.contains("HDR10")) values += "HDR10"
        else if (text.contains("HDR")) values += "HDR"
        return values
    }

    private fun quality(text: String): String? = when {
        text.contains("REMUX") -> "REMUX"
        text.contains("BLURAY") || text.contains("BLU-RAY") -> "BLURAY"
        text.contains("WEB-DL") || text.contains("WEBDL") -> "WEB-DL"
        text.contains("WEBRIP") || text.contains("WEB-RIP") -> "WEBRIP"
        else -> null
    }

    private fun languages(description: String): List<String> {
        val line = lineContaining("⚑", description) ?: return emptyList()
        return line.replace("⚑", "").replace("\\", "·")
            .split("·")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    private fun audio(description: String): List<String> {
        val known = listOf(
            "ATMOS", "TRUEHD", "DTS-HD MA", "DTS-HD", "DTS", "EAC3", "DD+", "AC3", "AAC",
        )
        val uppercased = description.uppercase()
        return known.filter { uppercased.contains(it) }
    }

    private fun releaseName(description: String): String? {
        val line = lineContaining("▸", description) ?: return null
        return line.replace("▸", "").trim().takeIf { it.isNotEmpty() }
    }

    private fun providerName(description: String): String? {
        val line = lineContaining("⌕", description) ?: return null
        return line.replace("⌕", "").trim().takeIf { it.isNotEmpty() }
    }

    private fun lineContaining(marker: String, text: String): String? =
        text.lines().firstOrNull { it.contains(marker) }

    private fun regexFirstMatch(pattern: String, text: String): String? =
        runCatching { Regex(pattern).find(text)?.value }.getOrNull()
}

/** Leesbare kopregel-terugval voor een bron (port van Apple's `PlayableSource.displayName`). */
val PlayableSource.displayName: String
    get() {
        val metadata = metadata ?: return name
        val parts = ArrayList<String>()
        metadata.resolution?.let { parts += it }
        parts += metadata.dynamicRange
        metadata.size?.let { parts += it }
        return if (parts.isEmpty()) name else parts.joinToString(" · ")
    }

/**
 * Haalt boodschappen van een bronleverancier uit een beschrijving en houdt de technische regels over
 * (port van Apple's `SourceProviderHint`).
 */
object SourceProviderHint {
    fun isInstruction(line: String): Boolean {
        val text = line.trim()
        if (text.length < 24) return false
        if (!readsAsSentence(text)) return false
        return !mentionsStreamFacts(text)
    }

    fun strip(from: String?): String? {
        val description = from ?: return null
        val kept = ArrayList<String>()
        for (line in description.lines()) {
            val trimmed = removingPeerCounts(line.trim())
            if (trimmed.isEmpty() || isInstruction(trimmed) || kept.contains(trimmed)) continue
            kept += trimmed
        }
        return if (kept.isEmpty()) null else kept.joinToString("\n")
    }

    fun removingPeerCounts(line: String): String {
        var text = line
        val patterns = listOf(
            """[👤👥]\s*\d+(?:[.,]\d+)?\s*k?""",
            """(?i)\b\d+(?:[.,]\d+)?\s*k?\s*(?:seeders?|peers?|leechers?)\b""",
            """(?i)\b(?:seeders?|peers?|leechers?)\s*[:=]?\s*\d+(?:[.,]\d+)?\s*k?""",
        )
        for (pattern in patterns) text = text.replace(Regex(pattern), "")
        return text.replace(Regex(" {2,}"), " ").trim()
    }

    private fun readsAsSentence(text: String): Boolean {
        if (text.endsWith(".") || text.endsWith("!") || text.endsWith("?")) return true
        return text.contains(". ") || text.contains("! ") || text.contains("? ")
    }

    private fun mentionsStreamFacts(text: String): Boolean {
        val technical = Regex(
            """(?i)\d+(?:[.,]\d+)?\s*(?:gb|gib|mb|mib|tb|tib|mbps|kbps|kb/s|fps)\b|\b\d{3,4}p\b""",
        )
        if (technical.containsMatchIn(text)) return true
        if (text.contains("▸") || text.contains("⛁") || text.contains("✦") || text.contains("✧")) return true
        return false
    }
}

/** De downloaddienst die een release al heeft (port van Apple's `SourceReadyService`). */
object SourceReadyService {
    private val brandWords = listOf("debrid", "torbox", "torrent", "stremio", "seedr", "seedbox")

    fun displayName(key: String): String = "Klaar om te spelen"

    fun visibleName(name: String?): String? {
        val trimmed = name?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        return if (brandWords.any { lower.contains(it) }) null else trimmed
    }
}
