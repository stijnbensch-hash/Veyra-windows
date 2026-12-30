package com.veyra.windows.data.iptv

import java.net.URI
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Seizoen en aflevering in een gids- of bestandsnaam (Apple: `VeyraEpisodeNumber`). */
object EpisodeNumbers {
    data class Numbers(val season: Int?, val episode: Int?) {
        val isComplete: Boolean get() = season != null && episode != null
    }

    private val pattern = Regex(
        "(?:s\\s*(\\d{1,2})\\s*[ .\\-]?\\s*e\\s*(\\d{1,3})|(?<![\\d])(\\d{1,2})\\s*[x×]\\s*(\\d{1,3})(?![\\d]))",
        RegexOption.IGNORE_CASE,
    )
    private const val TRIM = " -–—:.,;·|"
    private val spaces = Regex("\\s+")

    /** Vindt het nummer in een titel en geeft de titel zonder dat stuk terug. */
    fun parseInText(text: String): Pair<Numbers, String>? {
        val match = pattern.find(text) ?: return null
        val season = (match.groupValues[1].ifEmpty { match.groupValues[3] }).toIntOrNull()
        val episode = (match.groupValues[2].ifEmpty { match.groupValues[4] }).toIntOrNull()
        if (season == null || episode == null || season !in 1..200 || episode !in 1..2000) return null
        val cleaned = text.removeRange(match.range).trim().trim { it in TRIM }.let { spaces.replace(it, " ") }
        return Numbers(season, episode) to cleaned
    }

    /** `<episode-num system="xmltv_ns">1.5.0/2</episode-num>` wordt seizoen 2, aflevering 6 (0-based). */
    fun parseXmltvNs(value: String): Numbers? {
        val parts = value.substringBefore('/').split('.')
        fun zeroBased(part: String?): Int? {
            val text = part?.trim().orEmpty()
            if (text.isEmpty() || text.length > 4) return null
            val number = text.toIntOrNull() ?: return null
            if (number < 0 || number >= 1_000) return null
            return number + 1
        }
        val season = zeroBased(parts.getOrNull(0))
        val episode = zeroBased(parts.getOrNull(1))
        if (season == null && episode == null) return null
        return Numbers(season, episode)
    }

    /** `<episode-num system="onscreen">S02E06</episode-num>` (of "2x06"). */
    fun parseOnscreen(value: String): Numbers? = parseInText(value)?.first
}

/** Leest een gids-titel ("Film: The Equalizer", "The Equalizer (2014)") streng uit. */
data class ProgrammeTitle(
    val title: String,
    val year: Int?,
    val season: Int?,
    val episode: Int?,
    val normalized: String,
) {
    fun matches(libraryTitle: String, libraryYear: Int? = null): Boolean {
        val candidate = parse(libraryTitle) ?: return false
        if (candidate.normalized != normalized) return false
        val mine = year ?: return true
        val other = candidate.year ?: libraryYear ?: return true
        return kotlin.math.abs(mine - other) <= 1
    }

    companion object {
        private val labels = setOf(
            "film", "speelfilm", "tv film", "tv-film", "televisiefilm", "serie", "tv serie", "tv-serie",
            "dramaserie", "komedieserie", "misdaadserie", "documentaire", "docu", "kinderfilm",
            "familiefilm", "animatiefilm", "animatie", "movie", "film van de week",
        )

        fun parse(rawTitle: String, season: Int? = null, episode: Int? = null): ProgrammeTitle? {
            var text = rawTitle.trim()
            text = strippingLabel(text)
            text = strippingCategoryPrefix(text)
            val (cleaned, year) = extractingYear(text)
            var s = season
            var e = episode
            var stripped = cleaned
            EpisodeNumbers.parseInText(stripped)?.let { (numbers, rest) ->
                stripped = rest
                if (s == null) s = numbers.season
                if (e == null) e = numbers.episode
            }
            val title = stripped.trim().trim { it in " -–—:.,;·" }
            if (title.length < 2) return null
            val normalized = ChannelMatching.normalizedName(title)
            if (normalized.none { it.isLetter() }) return null
            return ProgrammeTitle(title, year, s, e, normalized)
        }

        private fun strippingLabel(text: String): String {
            for (separator in listOf(":", " – ", " - ", " — ")) {
                val at = text.indexOf(separator)
                if (at < 0) continue
                if (text.substring(0, at).trim().lowercase() !in labels) continue
                val rest = text.substring(at + separator.length).trim()
                if (rest.isNotEmpty()) return rest
            }
            return text
        }

        private fun strippingCategoryPrefix(text: String): String {
            for (separator in listOf("/", "|")) {
                val at = text.indexOf(separator)
                if (at < 0) continue
                if (text.substring(0, at).trim().lowercase() !in labels) continue
                val rest = text.substring(at + 1).trim()
                if (rest.isNotEmpty()) return rest
            }
            return text
        }

        private fun validYear(y: Int) = y.takeIf { it in 1900..2100 }

        private fun extractingYear(text: String): Pair<String, Int?> {
            if (text.endsWith(")")) {
                val open = text.lastIndexOf('(')
                if (open >= 0) {
                    val inside = text.substring(open + 1, text.length - 1).trim()
                    if (inside.length == 4) {
                        inside.toIntOrNull()?.let { y -> validYear(y)?.let { return text.substring(0, open) to it } }
                    }
                }
            }
            val trimmed = text.trim()
            if (trimmed.length >= 5) {
                val tail = trimmed.takeLast(4)
                val before = trimmed[trimmed.length - 5]
                if ((before == ' ' || before == ',') && tail.all { it.isDigit() }) {
                    tail.toIntOrNull()?.let { y ->
                        validYear(y)?.let { return trimmed.dropLast(4).trim { c -> c == ' ' || c == ',' } to it }
                    }
                }
            }
            return text to null
        }
    }
}

/** Is dit een herhaling? De gids zegt het met `<previously-shown/>` of "herhaling"/"rerun" in de tekst. */
object RepeatRule {
    private val markers = listOf("herhaling", "herh.", "rerun")
    private val titleMarker = Regex("""\s*[(\[]\s*(herhaling|herh\.?|rerun)\s*[)\]]|\s+-\s+herhaling\s*$""", RegexOption.IGNORE_CASE)

    fun cleanTitle(title: String): String = title.replace(titleMarker, "").trim().ifEmpty { title }

    fun isRepeat(flag: Boolean, title: String, subtitle: String, summary: String): Boolean {
        if (flag) return true
        val text = listOf(title, subtitle, summary.take(60)).joinToString(" ").lowercase()
        return markers.any { text.contains(it) }
    }
}

/** Zendernamen vergelijken voor de EPG-koppeling en "andere stream" (Apple: `ChannelMatching`). */
object ChannelMatching {
    private val suffixes = Regex("\\b(4k|uhd|fhd|hd|sd|hevc)\\b")
    private val accents = Regex("\\p{Mn}+")
    private val nonAlnum = Regex("[^a-z0-9]+")
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private const val NAME_CACHE_LIMIT = 60_000

    fun normalizedName(value: String): String {
        cache[value]?.let { return it }
        val folded = Normalizer.normalize(value, Normalizer.Form.NFD).replace(accents, "").lowercase()
        val result = nonAlnum.replace(suffixes.replace(folded, ""), "")
        if (cache.size >= NAME_CACHE_LIMIT) cache.clear()
        cache[value] = result
        return result
    }

    private val decorations = Regex("(┃[^┃]*┃|\\[[^\\]]*\\]|\\([^)]*\\)|\\{[^}]*\\})")
    private val guideSuffixes = Regex("\\b(8k|4k|uhd|fhd|hd|sd|hevc|h265|h264)\\b")

    /** `GuideName` voor de XMLTV-koppeling: zonder provider-versiering en kwaliteitslabels. */
    fun guideName(value: String): String {
        val folded = Normalizer.normalize(value, Normalizer.Form.NFD).replace(accents, "").lowercase()
        return nonAlnum.replace(guideSuffixes.replace(decorations.replace(folded, " "), " "), "")
    }

    /** De naam zonder een aangeplakt " · provider"-label. */
    fun baseName(name: String) = name.substringBefore(" · ")

    /** Geen landcode vooraan: "AU: Fox Sports 503" wordt "Fox Sports 503". */
    fun displayName(name: String): String {
        var rest = name
        repeat(2) {
            val stripped = withoutLeadingCode(rest) ?: return@repeat
            rest = stripped
        }
        return rest.trim().ifEmpty { name }
    }

    private val qualityCodes = setOf("HD", "SD", "FHD", "UHD", "4K", "HDR")

    private fun withoutLeadingCode(name: String): String? {
        val trimmed = name.trim()
        var index = 0
        val code = StringBuilder()
        while (index < trimmed.length && trimmed[index].isLetter() && code.length < 3) {
            code.append(trimmed[index])
            index++
        }
        if (code.length != 2 && code.length != 3) return null
        if (code.toString().uppercase() in qualityCodes) return null
        while (index < trimmed.length && trimmed[index] == ' ') index++
        if (index >= trimmed.length || (trimmed[index] != ':' && trimmed[index] != '|')) return null
        index++
        while (index < trimmed.length && trimmed[index] == ' ') index++
        val remainder = trimmed.substring(index)
        if (remainder.isEmpty()) return null
        return remainder
    }
}

/** De regels van de tv-gids: nu/straks, voortgang, tijdvenster en lege plekken (Apple: `VeyraEPGStore`, Google TV: `GuideLogic`). */
object GuideLogic {
    data class NowNext(val now: IptvProgramme?, val next: IptvProgramme?)

    fun nowNext(programmes: List<IptvProgramme>, at: Long): NowNext {
        val sorted = programmes.sortedBy { it.start }
        val current = sorted.firstOrNull { it.isOnAir(at) }
        val upcoming = sorted.firstOrNull { it.start >= (current?.end ?: at) && it.start > at }
        return NowNext(current, upcoming)
    }

    fun progress(programme: IptvProgramme, at: Long): Float {
        val length = (programme.end - programme.start).coerceAtLeast(1)
        return ((at - programme.start).toFloat() / length).coerceIn(0f, 1f)
    }

    /** Uitzendingen die [from, to) overlappen, voor de gidsrijen. */
    fun window(programmes: List<IptvProgramme>, from: Long, to: Long): List<IptvProgramme> =
        programmes.filter { it.end > from && it.start < to }.sortedBy { it.start }

    fun followKey(title: String) = ChannelMatching.normalizedName(title)

    fun followedAirings(
        guide: Map<String, List<IptvProgramme>>,
        followed: Set<String>,
        at: Long,
        limit: Int = 40,
    ): List<IptvProgramme> {
        if (followed.isEmpty()) return emptyList()
        return guide.values.asSequence().flatten()
            .filter { it.end > at && followKey(it.title) in followed }
            .sortedBy { it.start }
            .take(limit)
            .toList()
    }

    const val WINDOW_MS = 3 * 3_600_000L
    const val HALF_HOUR_MS = 30 * 60_000L

    /** Het venster begint een half uur vóór nu, met een half uur context. */
    fun currentWindowStart(now: Long): Long = (now / HALF_HOUR_MS) * HALF_HOUR_MS - HALF_HOUR_MS

    /** Hele uren verschuiven, begrensd van gisteren tot zeven dagen vooruit. */
    fun moveWindow(start: Long, hours: Int, dayStart: Long): Long =
        maxOf(dayStart - 86_400_000L, minOf(start + hours * 3_600_000L, dayStart + 7 * 86_400_000L))

    data class Slot(val start: Long, val end: Long, val programme: IptvProgramme?)

    /** Uitzendingen in het venster, met lege plekken ertussen. */
    fun slots(programmes: List<IptvProgramme>, from: Long, to: Long): List<Slot> {
        var cursor = from
        val result = ArrayList<Slot>()
        for (programme in programmes.sortedBy { it.start }) {
            if (programme.end <= from || programme.start >= to) continue
            val start = maxOf(cursor, programme.start)
            val end = minOf(to, programme.end)
            if (end <= start) continue
            if (start > cursor) result += Slot(cursor, start, null)
            result += Slot(start, end, programme)
            cursor = end
        }
        if (cursor < to) result += Slot(cursor, to, null)
        return result
    }
}

/**
 * Wanneer telt een live-uitzending als gezien (Apple: `VeyraLiveEpisodeRule.watchedEnough` /
 * `watchedEnoughLive`): 90% van de duur, nooit voor korte items (nieuws, reclame, trailers).
 */
object LiveEpisodeWatch {
    const val MIN_AIRING_SECONDS = 15 * 60L
    const val COMPLETED_RATIO = 0.9
    const val MIN_PARTIAL_SECONDS = 15 * 60L

    fun watchedEnough(watchedSeconds: Long, totalSeconds: Long): Boolean =
        totalSeconds >= MIN_AIRING_SECONDS && watchedSeconds >= (totalSeconds * COMPLETED_RATIO).toLong()

    /**
     * Voor een uitzending die nu loopt: je kunt alleen 90% van wat je kón zien bekijken. Vanaf het
     * moment dat je inschakelde tot het einde.
     */
    fun watchedEnoughLive(watchedSeconds: Long, joinedAt: Long, airing: IptvProgramme): Boolean {
        val available = (airing.end - maxOf(airing.start, joinedAt)) / 1000
        return available >= MIN_AIRING_SECONDS && watchedSeconds >= (available * COMPLETED_RATIO).toLong()
    }

    /** De sleutel waaronder een uitzending als gezien bewaard wordt. */
    fun airingKey(channelId: String, programme: IptvProgramme): String =
        "$channelId|${programme.start / 1000}|${programme.end / 1000}"

    fun isWatched(watched: Set<String>, channelId: String, programme: IptvProgramme): Boolean =
        airingKey(channelId, programme) in watched
}

/** Of en hoe een uitzending terug te kijken is bij deze zender (Apple: `VeyraEPGStore.canCatchUp`). */
object LiveCatchUp {
    /** Zo lang moet een uitzending al lopen voordat "kijk vanaf begin" zin heeft. */
    const val WATCH_FROM_START_MINIMUM_MS = 3 * 60_000L

    /**
     * Wat voor elke uitzending van één zender gelijk is bij de vraag "is dit terug te kijken?"
     * (Apple: `VeyraEPGStore.ArchiveCheck`): de vorm van het zenderadres, het archief van de
     * zender en de M3U-regel worden één keer per zender bepaald in plaats van voor elke uitzending
     * opnieuw een tijdsgebonden terugkijkadres te bouwen.
     */
    class ArchiveCheck internal constructor(
        private val channel: IptvChannel,
        private val now: Long,
        private val hasTimeshift: Boolean,
    ) {
        fun canCatchUp(programme: IptvProgramme): Boolean =
            programme.end <= now && isAvailable(programme)

        fun canWatchFromStart(programme: IptvProgramme): Boolean =
            programme.start <= now &&
                programme.end > now &&
                now - programme.start >= WATCH_FROM_START_MINIMUM_MS &&
                isAvailable(programme)

        private fun isAvailable(programme: IptvProgramme): Boolean {
            if (programme.start > now) return false
            // Een uitzending die net begonnen is, is gewoon live kijken.
            if (now - programme.start <= 15_000L) return false
            val rule = channel.catchUp
            if (rule != null) {
                return now - programme.start <= maxOf(rule.days, 1) * 86_400_000L
            }
            if (channel.sourceType != IptvSourceType.Xtream) return false
            // Een Xtream-zender zonder archief (tv_archive 0) heeft geen timeshift-pad.
            if (channel.archiveDays <= 0) return false
            if (now - programme.start > channel.archiveDays * 86_400_000L) return false
            return hasTimeshift
        }
    }

    /** Eén keer per zender de vaste gegevens bepalen; daarna keurt [ArchiveCheck] de uitzendingen. */
    fun archiveCheck(channel: IptvChannel, now: Long): ArchiveCheck =
        ArchiveCheck(channel, now, Timeshift.hasLiveArchiveAddress(channel.streamUrl))

    fun source(channel: IptvChannel, programme: IptvProgramme, now: Long): IptvCatchUpSource? {
        val archive = archiveCheck(channel, now)
        val available = if (programme.end > now) {
            archive.canWatchFromStart(programme)
        } else {
            archive.canCatchUp(programme)
        }
        if (!available) return null
        return Timeshift.catchUpFor(channel, programme, now)
    }

    /** Na [watchedSeconds] kijken telt een (afgelopen) uitzending als gezien: 90% van de duur. */
    fun countsAsWatched(programme: IptvProgramme, watchedSeconds: Long): Boolean =
        LiveEpisodeWatch.watchedEnough(watchedSeconds, (programme.end - programme.start) / 1000)
}

/** Bewaart en tekent terugkijkadressen van de provider (Apple: `IPTVTimeshift`, Google TV: `Timeshift`). */
object Timeshift {
    private val stamp = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd:HH-mm-ss", Locale.ROOT)

    private data class LiveAddress(
        val scheme: String,
        val authority: String,
        val prefix: String,
        val user: String,
        val pass: String,
        val streamId: String,
        val extension: String,
    )

    private fun liveAddress(liveUrl: String): LiveAddress? {
        val uri = runCatching { URI(liveUrl) }.getOrNull() ?: return null
        val scheme = uri.scheme ?: return null
        val authority = uri.rawAuthority ?: return null
        val parts = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        val marker = parts.indexOfFirst { it.equals("live", ignoreCase = true) }
        val viaMarker = marker >= 0 && marker + 3 < parts.size
        val liveIndex = when {
            viaMarker -> marker
            parts.size >= 3 && parts.last().substringBeforeLast('.').let { it.isNotEmpty() && it.all(Char::isDigit) } &&
                parts.none { it.lowercase(Locale.ROOT) in setOf("timeshift", "movie", "series") } -> parts.size - 4
            else -> return null
        }
        val user = parts[liveIndex + 1]
        val pass = parts[liveIndex + 2]
        val file = parts[liveIndex + 3]
        val streamId = file.substringBeforeLast('.', file)
        if (user.isEmpty() || pass.isEmpty() || streamId.isEmpty()) return null
        val extension = file.substringAfterLast('.', "")
        val prefix = parts.take(if (viaMarker) liveIndex else liveIndex + 1).joinToString("/")
        return LiveAddress(scheme, authority, prefix, user, pass, streamId, extension)
    }

    /**
     * Of dit zenderadres een terugkijkadres heeft (Apple: `IPTVTimeshift.hasTimeshiftAddress`).
     * Dat hangt alleen van de vorm van het adres af, niet van de uitzending.
     */
    fun hasLiveArchiveAddress(liveUrl: String): Boolean = liveAddress(liveUrl) != null

    /** Het archiefadres voor één uitzending, of null buiten de x/timeshift/{user}/{pass}/{minuten}/{start}/{id}.ts-vorm. */
    fun url(liveUrl: String, startMs: Long, minutes: Int, zone: ZoneId = ZoneId.systemDefault()): String? {
        val address = liveAddress(liveUrl) ?: return null
        val name = if (address.extension.isEmpty()) "${address.streamId}.ts" else "${address.streamId}.${address.extension}"
        val base = if (address.prefix.isEmpty()) "" else "/${address.prefix}"
        val start = stamp.format(Instant.ofEpochMilli(startMs).atZone(zone))
        val path = "$base/timeshift/${address.user}/${address.pass}/${minutes.coerceAtLeast(1)}/$start/$name"
        return "${address.scheme}://${address.authority}$path"
    }

    /** Hetzelfde archief met de andere bestandsextensie (`123.ts` ↔ `123`). */
    fun alternate(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val path = uri.rawPath.orEmpty()
        if (!path.contains("/timeshift/", ignoreCase = true)) return null
        val scheme = uri.scheme ?: return null
        val authority = uri.rawAuthority ?: return null
        val parts = path.split('/').toMutableList()
        val last = parts[parts.lastIndex]
        if (last.isEmpty()) return null
        val dot = last.lastIndexOf('.')
        val replacement = if (dot < 0) "$last.ts" else last.substring(0, dot)
        if (replacement.isEmpty() || replacement == last) return null
        parts[parts.lastIndex] = replacement
        return "$scheme://$authority${parts.joinToString("/")}"
    }

    /** Het oudere `streaming/timeshift.php?username=&password=&stream=&start=&duration=`-formulier. */
    fun php(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val scheme = uri.scheme ?: return null
        val authority = uri.rawAuthority ?: return null
        val parts = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        val marker = parts.indexOfFirst { it.equals("timeshift", ignoreCase = true) }
        if (marker < 0 || marker + 5 >= parts.size || !parts[marker + 3].all(Char::isDigit)) return null
        val user = parts[marker + 1]
        val pass = parts[marker + 2]
        val minutes = parts[marker + 3]
        val start = parts[marker + 4].take(16)
        val streamId = parts[marker + 5].substringBeforeLast('.', parts[marker + 5])
        if (user.isEmpty() || pass.isEmpty() || streamId.isEmpty() || start.length != 16) return null
        val prefix = parts.take(marker).joinToString("/")
        val base = if (prefix.isEmpty()) "" else "/$prefix"
        return "$scheme://$authority$base/streaming/timeshift.php?username=$user&password=$pass&stream=$streamId&start=$start&duration=$minutes"
    }

    /** Terug van `streaming/timeshift.php?...` naar `/timeshift/{user}/{pass}/{minutes}/{start}/{stream}.ts`. */
    fun fromPhp(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val scheme = uri.scheme ?: return null
        val authority = uri.rawAuthority ?: return null
        val path = uri.rawPath.orEmpty()
        if (!path.endsWith("/streaming/timeshift.php", ignoreCase = true)) return null
        val values = uri.rawQuery.orEmpty().split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        val wanted = listOf("username", "password", "duration", "start", "stream").map { values[it].orEmpty() }
        if (wanted.any { it.isEmpty() }) return null
        val (user, pass, minutes, start, stream) = wanted
        val prefix = path.dropLast("/streaming/timeshift.php".length)
        return "$scheme://$authority$prefix/timeshift/$user/$pass/$minutes/${if (start.length == 16) "$start-00" else start}/$stream.ts"
    }

    fun form(url: String): String? {
        val path = runCatching { URI(url) }.getOrNull()?.rawPath ?: return null
        if (path.endsWith("/timeshift.php", ignoreCase = true)) return "PHP"
        if (!path.contains("/timeshift/", ignoreCase = true)) return null
        return if ('.' in path.substringAfterLast('/')) "WITH_EXTENSION" else "BARE"
    }

    /** De andere vormen van hetzelfde archief, in volgorde van waarschijnlijkheid. */
    fun alternates(url: String): List<String> {
        val path = fromPhp(url)
        return if (path != null) listOfNotNull(path, alternate(path)) else listOfNotNull(alternate(url), php(url))
    }

    /** Het terugkijkadres dat een M3U-lijst zelf beschrijft (`catchup`, `catchup-source`, `catchup-days`). */
    fun m3uCatchUpUrl(
        liveUrl: String,
        rule: IptvCatchUpRule,
        startMs: Long,
        endMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String? {
        if (startMs + 15_000 >= nowMs) return null
        if (nowMs - startMs > maxOf(rule.days, 1) * 86_400_000L) return null
        fun epoch(ms: Long) = (ms / 1000).toString()
        fun stampAt(pattern: String): String =
            java.time.format.DateTimeFormatter.ofPattern(pattern, Locale.ROOT).format(
                Instant.ofEpochMilli(startMs).atZone(zone),
            )
        val minutes = maxOf(1, Math.round((endMs - startMs) / 60_000.0).toInt()).toString()
        val replacements = listOf(
            "{utc}" to epoch(startMs), "{timestamp}" to epoch(startMs), "{lutc}" to epoch(nowMs),
            "{end}" to epoch(endMs), "{start}" to stampAt("yyyyMMddHHmmss"),
            "{duration}" to minutes, "{offset}" to minutes,
            "{Y}" to stampAt("yyyy"), "{m}" to stampAt("MM"), "{d}" to stampAt("dd"),
            "{H}" to stampAt("HH"), "{M}" to stampAt("mm"), "{S}" to stampAt("ss"),
        )
        fun fill(text: String): String = replacements.fold(text) { value, pair -> value.replace(pair.first, pair.second) }
        val source = rule.source
        if (source.isNullOrBlank()) {
            val joiner = if (liveUrl.contains('?')) "&" else "?"
            return "$liveUrl$joiner" + "utc=${epoch(startMs)}&lutc=${epoch(nowMs)}"
        }
        val filled = fill(source)
        if (filled.startsWith("http://", ignoreCase = true) || filled.startsWith("https://", ignoreCase = true)) return filled
        val joiner = when {
            filled.startsWith("?") || filled.startsWith("&") -> if (liveUrl.contains('?')) "&" else "?"
            else -> ""
        }
        val tail = if (filled.startsWith("?") || filled.startsWith("&")) filled.drop(1) else filled
        return "$liveUrl$joiner$tail"
    }

    /**
     * Het terugkijkadres voor een Xtream/M3U-zender: eerst het timeshift-pad, met de alternatieven
     * die panelen ook kennen. Null als het adres geen herkenbaar live-adres is.
     */
    fun catchUpFor(channel: IptvChannel, programme: IptvProgramme, nowMs: Long = System.currentTimeMillis()): IptvCatchUpSource? {
        val rule = channel.catchUp
        if (rule != null) {
            val url = m3uCatchUpUrl(channel.streamUrl, rule, programme.start, programme.end, nowMs) ?: return null
            return IptvCatchUpSource(url)
        }
        // De klok van het paneel, of de handmatige tijdcorrectie (Apple: `IPTVProviderClock.adjustment`).
        // Begin en einde schuiven samen op, dus de duur blijft die van de uitzending.
        val (offsetMs, zone) = IptvAccounts.shared.adjustment(channel.streamUrl)
        val start = programme.start + offsetMs
        if (start + 15_000L >= nowMs) return null
        val minutes = maxOf(1, Math.ceil((programme.end - programme.start) / 60_000.0).toInt())
        val url = url(channel.streamUrl, start, minutes, zone) ?: return null
        return IptvCatchUpSource(url, alternates(url))
    }
}
