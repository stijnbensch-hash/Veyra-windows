package com.veyra.windows.data.playback

import java.util.Locale

/**
 * Welk ondertitelbestand bij de release past die speelt, en welke van een gemengde lijst bovenaan komt
 * (Apple: `VeyraSubtitleMatch` + `VeyraSubtitleRanking`, Google TV: `SubtitleMatch`).
 *
 * Wat iets zegt over de pas: de bestandshash van de bron (deze ondertitel hoort bij precies dit bestand),
 * de releasegroep en het releasesoort, hoe de ondertitel tot stand kwam (een machine- of AI-vertaling
 * loopt eerder uit de pas), SDH- en forced-vlaggen, vertrouwen en downloads van de bron, en als laatste
 * de beeldsnelheid. Alleen tekstscore, geen netwerk.
 */
object SubtitleMatch {
    private val sources = listOf("web-dl", "webdl", "webrip", "web", "bluray", "blu-ray", "brrip", "bdrip", "hdtv", "dvdrip", "remux", "hdrip")
    private val codecs = listOf("x265", "hevc", "h265", "x264", "h264", "avc", "av1", "xvid")
    private val noise = setOf("the", "a", "an", "of", "and", "de", "het", "een", "en", "van", "mkv", "mp4", "avi", "srt", "nl", "en", "fr", "de", "sub", "subs", "subtitle", "ondertitel")

    private fun tokens(text: String): Set<String> = text.lowercase(Locale.ROOT)
        .replace(Regex("[._\\-\\[\\]()]+"), " ")
        .split(Regex("\\s+"))
        .filter { it.length > 1 && it !in noise }
        .toSet()

    private fun group(text: String): String? =
        Regex("-([A-Za-z0-9]{2,12})(?:\\.[a-z0-9]{2,4})?$").find(text.trim())?.groupValues?.get(1)?.lowercase(Locale.ROOT)

    private fun resolution(text: String) =
        Regex("(2160p|1080p|720p|480p|4k)", RegexOption.IGNORE_CASE).find(text)?.value?.lowercase(Locale.ROOT)

    private fun source(text: String): String? {
        val t = text.lowercase(Locale.ROOT)
        return sources.firstOrNull { t.contains(it) }?.replace("-", "")?.let {
            when (it) {
                "webdl", "web" -> "web"
                "bluray", "brrip", "bdrip" -> "bluray"
                else -> it
            }
        }
    }

    private fun codec(text: String): String? {
        val t = text.lowercase(Locale.ROOT)
        return codecs.firstOrNull { t.contains(it) }?.let {
            when (it) {
                "hevc", "h265", "x265" -> "hevc"
                "x264", "h264", "avc" -> "avc"
                else -> it
            }
        }
    }

    /** 0..100. De releasegroep weegt zwaarst (zelfde groep = zelfde encodetiming), dan bron, resolutie, codec en woorden. */
    fun score(candidate: String, release: String?): Int {
        if (release.isNullOrBlank() || candidate.isBlank()) return 0
        var points = 0
        val g1 = group(candidate)
        val g2 = group(release)
        if (g1 != null && g1 == g2) points += 40
        val s1 = source(candidate)
        val s2 = source(release)
        if (s1 != null && s1 == s2) points += 20
        val r1 = resolution(candidate)
        val r2 = resolution(release)
        if (r1 != null && r1 == r2) points += 10
        val c1 = codec(candidate)
        val c2 = codec(release)
        if (c1 != null && c1 == c2) points += 10
        val a = tokens(candidate)
        val b = tokens(release)
        if (a.isNotEmpty() && b.isNotEmpty()) points += (20.0 * a.intersect(b).size / minOf(a.size, b.size)).toInt()
        return points.coerceIn(0, 100)
    }

    const val GOOD = 50
    fun isGood(candidate: String, release: String?) = score(candidate, release) >= GOOD

    /** Beste treffer eerst; gelijke scores houden de oorspronkelijke volgorde (stabiel). */
    fun sorted(results: List<SubtitleResult>, release: String?): List<SubtitleResult> =
        if (release.isNullOrBlank()) results else results.sortedByDescending { score(it.name, release) }

    /**
     * De beeldsnelheid die een releasenaam noemt, als hij er een noemt. Een getal met "fps" erachter of een van
     * de ondubbelzinnige NTSC-waarden; een kale "24" of "2024" is een jaartal of iets anders.
     */
    fun frameRate(release: String?): Double? {
        if (release.isNullOrBlank()) return null
        Regex("(?i)\\b(\\d{2}(?:[.,]\\d{1,3})?)\\s*fps\\b").find(release)?.groupValues?.get(1)
            ?.let { canonicalFrameRate(it) }?.let { return it }
        Regex("(?i)\\b(23[.,]976|29[.,]97|59[.,]94)\\b").find(release)?.groupValues?.get(1)
            ?.let { canonicalFrameRate(it) }?.let { return it }
        return null
    }

    private val frameRates = listOf(23.976, 24.0, 25.0, 29.97, 30.0, 48.0, 50.0, 59.94, 60.0)
    private fun canonicalFrameRate(text: String): Double? {
        val value = text.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
        return frameRates.firstOrNull { kotlin.math.abs(it - value) < 0.05 }
    }

    /** Of het einde van de ondertitel bij de lengte van de film past. Een andere versie eindigt veel eerder of later. */
    fun isPlausible(lastCueEnd: Double, duration: Double): Boolean {
        if (!duration.isFinite() || duration <= 600 || !lastCueEnd.isFinite() || lastCueEnd <= 0) return true
        return lastCueEnd >= duration * 0.55 && lastCueEnd <= duration * 1.03 + 120
    }

    /** Seizoen en aflevering in een release- of bestandsnaam, als hij ze noemt: "S01E02", "1x02", "S01E02E03". */
    fun episode(name: String?): Pair<Int, Int>? {
        if (name.isNullOrBlank()) return null
        val text = name.replace('_', '.')
        val seasonEpisode = Regex("(?i)s(\\d{1,2})[\\s.\\-]?e(\\d{1,3})(?:[\\s.\\-]?e\\d{1,3})?").find(text)
        if (seasonEpisode != null) {
            val season = seasonEpisode.groupValues[1].toIntOrNull()
            val episode = seasonEpisode.groupValues[2].toIntOrNull()
            if (season != null && episode != null) return season to episode
        }
        val nXm = Regex("(?i)(?<!\\d)(\\d{1,2})x(\\d{1,3})(?!\\d)").find(text)
        if (nXm != null) {
            val season = nXm.groupValues[1].toIntOrNull()
            val episode = nXm.groupValues[2].toIntOrNull()
            if (season != null && episode != null) return season to episode
        }
        return null
    }

    fun isDifferentEpisode(subtitleRelease: String?, sourceRelease: String?): Boolean {
        val subtitle = episode(subtitleRelease) ?: return false
        val source = episode(sourceRelease) ?: return false
        return subtitle != source
    }

    fun isSameEpisode(subtitleRelease: String?, sourceRelease: String?): Boolean {
        val subtitle = episode(subtitleRelease) ?: return false
        val source = episode(sourceRelease) ?: return false
        return subtitle == source
    }

    /** De score van één ondertitel tegen wat speelt; hoger is beter. Alleen om te vergelijken. */
    fun score(
        value: SubtitleResult,
        release: String?,
        videoFps: Double? = null,
        fullTrack: Boolean = true,
        prefersHearing: Boolean = false,
    ): Double {
        var points = 0.0
        if (value.hashMatch) points += 1_000
        points += if (fullTrack) (if (value.forced) -400 else 0) else (if (value.forced) 400 else -400)
        points += score(value.name, release).toDouble()
        if (isDifferentEpisode(value.name, release)) points -= 800
        else if (isSameEpisode(value.name, release)) points += 150
        if (value.machineTranslated) points -= 300 else if (value.aiTranslated) points -= 150
        if (value.hearingImpaired) points += if (prefersHearing) 25 else -15
        else if (prefersHearing) points -= 5
        if (value.fullSeason) points -= 60
        if (value.trusted) points += 25
        if (value.votes >= 3) points += value.rating.coerceIn(0.0, 10.0) * 3
        points += normalizedDownloads(value) * 24
        if (videoFps != null) value.fps?.let { if (it > 0 && kotlin.math.abs(videoFps - it) > 0.5) points -= 40 }
        return points
    }

    private fun normalizedDownloads(value: SubtitleResult): Double {
        if (value.downloadCount <= 0) return 0.0
        val ceiling = when (value.provider) {
            SubtitleProvider.OpenSubtitles -> 20_000.0
            SubtitleProvider.SubDL -> 1_000.0
            SubtitleProvider.SubSource -> 1_000.0
        }
        return (kotlin.math.log10(value.downloadCount + 1.0) / kotlin.math.log10(ceiling + 1.0)).coerceIn(0.0, 1.0)
    }

    /** Dezelfde ondertitel van meerdere bronnen is er één; binnen één bron blijven twee uploads twee keuzes. */
    fun deduplicated(values: List<SubtitleResult>): List<SubtitleResult> {
        val providers = values.groupBy { it.duplicateKey }.mapValues { entry -> entry.value.map { it.provider }.toSet() }
        val kept = mutableListOf<SubtitleResult>()
        val emitted = mutableSetOf<String>()
        for (value in values) {
            val key = value.duplicateKey
            if ((providers[key]?.size ?: 0) <= 1) {
                kept.add(value)
                continue
            }
            if (emitted.add(key)) kept.add(value)
        }
        return kept
    }

    /** OpenSubtitles is de hoofdbron; SubDL en SubSource zijn reserve (Apple: `VeyraSubtitleRanking.isBackup`). */
    fun isBackup(provider: SubtitleProvider) = provider != SubtitleProvider.OpenSubtitles

    /**
     * De bestanden die de automatische keuze op volgorde probeert (Apple: `SubtitleService` probeert
     * hoogstens drie van de hoofdbron en twee van de achtervang). De achtervang hoort er altijd bij:
     * zonder deze grens stonden vijf OpenSubtitles-uitkomsten vooraan en viel SubDL of SubSource buiten
     * de boot als de hoofdbron weigerde (`3036c665`, 27 december 2026).
     */
    fun downloadQueue(ordered: List<SubtitleResult>): List<SubtitleResult> {
        val primary = ordered.filter { !isBackup(it.provider) }.take(3)
        val backup = ordered.filter { isBackup(it.provider) }.take(2)
        return primary + backup
    }

    /** Eerst elke uitkomst van OpenSubtitles, dan de reserve; binnen elke groep beste eerst, bij gelijk de bronvolgorde. */
    fun ranked(
        values: List<SubtitleResult>,
        release: String?,
        videoFps: Double? = null,
        fullTrack: Boolean = true,
        prefersHearing: Boolean = false,
    ): List<SubtitleResult> {
        val scored = values.mapIndexed { index, value -> Triple(index, value, score(value, release, videoFps, fullTrack, prefersHearing)) }
        return deduplicated(
            scored.sortedWith(
                compareBy<Triple<Int, SubtitleResult, Double>> { isBackup(it.second.provider) }
                    .thenByDescending { it.third }
                    .thenBy { it.first },
            ).map { it.second },
        )
    }
}
