package com.veyra.windows.data.servers

import java.util.Locale

/**
 * Haalt titel, jaar, seizoen en aflevering uit bestands- en mapnamen zoals
 * "Film.Naam.2019.1080p.BluRay.x264.mkv" of "Serie Naam - S02E05 - Titel.mkv".
 * Port van Apple's `WebDAVNameParser.swift`; puur rekenwerk, zonder netwerk.
 */
object WebDavNameParser {
    data class Parsed(
        val title: String,
        val year: Int?,
        val season: Int?,
        val episode: Int?,
        val resolution: String?,
        val codec: String?,
    )

    val videoExtensions: Set<String> =
        setOf("mkv", "mp4", "m4v", "mov", "avi", "ts", "m2ts", "webm", "wmv", "mpg", "mpeg")

    fun isVideo(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext.isNotEmpty() && ext in videoExtensions
    }

    /** Alleen letters en cijfers, kleine letters: voor het vergelijken van titels. */
    fun normalized(text: String): String =
        text.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    private val episodePatterns = listOf(
        Regex("[sS](\\d{1,2})[ ._-]?[eE](\\d{1,3})"),
        Regex("(?<![0-9])(\\d{1,2})x(\\d{2,3})(?![0-9])"),
    )
    private val yearPattern = Regex("(?<![0-9])(19|20)\\d{2}(?![0-9])")
    private val seasonFolder = Regex("(?i)(season|seizoen|saison|staffel)[ ._-]*(\\d{1,2})|^s(\\d{1,2})$")
    private val junkWords = setOf(
        "1080p", "720p", "2160p", "480p", "4k", "uhd", "hdr", "hdr10", "dv", "bluray", "bdrip", "brrip",
        "webrip", "webdl", "web", "hdtv", "dvdrip", "x264", "x265", "h264", "h265", "hevc", "avc",
        "remux", "proper", "repack", "extended", "imax", "dts", "ac3", "aac", "atmos", "multi", "dubbed",
        "nl", "subbed",
    )

    fun parse(rawName: String): Parsed {
        var name = rawName.trim()
        if (isVideo(name)) name = name.substringBeforeLast('.')
        val cleaned = name.replace('.', ' ').replace('_', ' ')

        var season: Int? = null
        var episode: Int? = null
        var cut = cleaned.length
        for (pattern in episodePatterns) {
            val match = pattern.find(cleaned) ?: continue
            season = match.groupValues[1].toIntOrNull()
            episode = match.groupValues[2].toIntOrNull()
            cut = minOf(cut, match.range.first)
            break
        }
        var year: Int? = null
        val yearMatch = yearPattern.find(cleaned)
        if (yearMatch != null) {
            year = yearMatch.value.toIntOrNull()
            // Staat het jaar voor een aflevering (bv. "Show 2019 S01E01"), dan hoort het bij de titel.
            if (season == null || yearMatch.range.first > cut) cut = minOf(cut, yearMatch.range.first)
        }

        var titlePart = cleaned.substring(0, cut.coerceIn(0, cleaned.length))
        // Zonder jaar of aflevering: knip bij het eerste kwaliteitswoord.
        if (cut >= cleaned.length) {
            val words = ArrayList<String>()
            for (word in cleaned.split(Regex("\\s+"))) {
                if (word.isEmpty()) continue
                if (word.lowercase(Locale.ROOT) in junkWords) break
                words += word
            }
            titlePart = words.joinToString(" ")
        }
        titlePart = titlePart.trim { it == ' ' || it in "-([{" }

        val lower = cleaned.lowercase(Locale.ROOT)
        val resolution = listOf("2160p", "4k", "1080p", "720p", "480p")
            .firstOrNull { lower.contains(it) }
            ?.let { if (it == "4k") "4K" else it }
        val codec = listOf("x265", "hevc", "h265", "x264", "h264", "avc")
            .firstOrNull { lower.contains(it) }
            ?.uppercase(Locale.ROOT)
        return Parsed(titlePart, year, season, episode, resolution, codec)
    }

    /** Past dit bestand (met zijn mappen erboven) bij een film? */
    fun matchesMovie(fileName: String, folders: List<String>, title: String, year: Int?): Boolean {
        val wanted = normalized(title)
        if (wanted.isEmpty()) return false
        fun yearOk(candidate: Int?): Boolean {
            if (year == null || candidate == null) return true
            return kotlin.math.abs(candidate - year) <= 1
        }
        val file = parse(fileName)
        if (normalized(file.title) == wanted && yearOk(file.year)) return true
        // Bestandsnaam zegt niets (bv. "movie.mkv"): kijk naar de mappen erboven, de dichtstbijzijnde eerst.
        for (folder in folders.reversed().take(2)) {
            val parsed = parse(folder)
            if (normalized(parsed.title) == wanted && yearOk(parsed.year)) return true
        }
        return false
    }

    /** Past dit bestand bij aflevering `episode` van seizoen `season` van de serie `title`? */
    fun matchesEpisode(fileName: String, folders: List<String>, title: String, season: Int, episode: Int): Boolean {
        val wanted = normalized(title)
        if (wanted.isEmpty()) return false
        val file = parse(fileName)
        if (file.season != season || file.episode != episode) return false
        if (normalized(file.title) == wanted) return true
        // De serienaam staat vaak alleen in een map ("Serie/Season 1/S01E02.mkv").
        for (folder in folders) {
            val parsed = parse(seasonFree(folder))
            if (normalized(parsed.title) == wanted) return true
        }
        return false
    }

    /** "Serie Naam Season 2" -> "Serie Naam"; een map die alleen "Season 2" heet geeft een lege titel. */
    private fun seasonFree(folder: String): String {
        val match = seasonFolder.find(folder) ?: return folder
        return folder.substring(0, match.range.first).trim { it in " -._" }
    }
}
