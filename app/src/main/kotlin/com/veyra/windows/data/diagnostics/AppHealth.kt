package com.veyra.windows.data.diagnostics

import java.time.Instant
import java.util.UUID
import kotlin.math.roundToInt

// Port of Shared/Core/Diagnostics/VeyraAppHealth.swift and Google TV's health/AppHealth.kt to Windows
// (F23-T07, W565). This file is the **pure half**: which words the contract knows, which value a field
// may hold, and what the body looks like. It runs without a window, a network or a clock;
// `AppHealthWatcher.kt` is the wiring that measures and sends.
//
// Why this exists. A crash report says why an app stopped, not how it ran. A start of four seconds,
// a picture that stands still for half a second and a log full of errors are no crash and still the
// reason an app feels rotten. Apple's app sends this since W551 and Cortex reads it since W549
// (`POST /v1/ai/app/health`, `veyra-ai/apphealth`); Windows was silent, which is why the Apps page of
// the console showed an empty card next to Apple's real numbers.
//
// Four rules that live here and not in the caller:
//
// 1. **The server reads no half sentence.** `apphealth.Submit` refuses the whole submission as soon as
//    one measurement or one line falls outside the shape (422). One hang of 70 seconds would then
//    throw away a whole minute of measurements. So this side clamps every value inside the range the
//    server names, instead of hoping the measurement is always tidy.
// 2. **An address does not leave the device.** The server strips scheme addresses and tokens from
//    every line (`apphealth.Redact`), but that is the second fence and not the first: a line carrying
//    an address does not go along from here at all. What never leaves needs no cleaning.
// 3. **`area` and `level` are words from a closed list.** A log line may explain what went wrong, not
//    who the viewer was or what they watched; a free key would turn that into a second free text.
// 4. **One minute is one measurement, and the start time belongs to the first.** `launchMs` is filled
//    only in the first minute; a second measurement with the same start time would fill the server's
//    p95 with a repeat and make the start look slower than it was.

/** One minute of one app on one device, as the app measures it. The fields are one for one those of
 *  `apphealth.Sample`; a name that differs here is a silent zero on the server. */
data class AppHealthSample(
    val at: Long = System.currentTimeMillis(),
    val launchMs: Int = 0,
    val hangs: List<Int> = emptyList(),
    val frames: Int = 0,
    val droppedFrames: Int = 0,
    val memoryMB: Int = 0,
    /** The longest frame time of the minute (contract 2, W567): the stutter a viewer saw while the picture did not freeze. */
    val worstFrameMs: Int = 0,
    /** The frame times above the stutter threshold, in the order they happened. */
    val hitches: List<Int> = emptyList(),
)

/** One line from the app's log: the same line the console would show after a build, but from the viewer's PC. `area`
 *  is a small word (`engine`, `launch`, `hang`, `player`), not a path and not a title. */
data class AppHealthLine(
    val at: Long = System.currentTimeMillis(),
    val level: String,
    val area: String,
    val text: String,
    /** How often this line was literally the same in the minute (contract 2, W567). One line that runs a hundred times
     *  is one line with `repeatCount` 100: the same evidence, and the rest of the log stays in the submission. */
    val repeatCount: Int = 1,
)

/** One submission: a number the app makes itself, and what happened in the minutes since the previous submission. The
 *  number is the reason a retry after a lost answer is not a second minute (`apphealth.Request.submission`). */
data class AppHealthBatch(
    val id: UUID = UUID.randomUUID(),
    val samples: List<AppHealthSample> = emptyList(),
    val lines: List<AppHealthLine> = emptyList(),
    /** How many lines did not fit in the submission this minute (contract 2, W567). Without it a shortened log on the
     *  server cannot be told apart from a silent minute. */
    val logDropped: Int = 0,
)

object AppHealth {
    /** The shape this build speaks. Equal to `apphealth.ContractV3` (W917): the same fields as contract 2, with the
     *  meaning that this build knows the viewer's own choice for log lines (the opt-in, on by default). The server
     *  accepts contracts 1, 2 and 3: an older build keeps counting with its numbers, but its log lines are refused at
     *  the door. */
    const val contract = "app-health/3"
    /** The route under Kronix's address. */
    const val path = "v1/ai/app/health"

    /** The server's limits (`apphealth`), repeated here because the client has to know them instead of guessing. They
     *  are not stricter: what falls inside the clamp here falls inside the door there. */
    const val maxSamples = 40
    /** Three hundred and not eighty: this build can send the app's whole log instead of only the lines that look like a
     *  problem, so a busy minute no longer fits in eighty lines. What does not fit is counted and goes as `logDropped`. */
    const val maxLogLines = 300
    const val maxLineBytes = 400
    const val maxHangsPerSample = 20
    const val maxHitchesPerSample = 20
    const val maxRepeat = 10_000
    const val maxFrameMs = 60_000
    const val maxLaunchMs = 60_000
    const val maxFrames = 200_000
    const val maxMemoryMB = 16_384

    /** Where a stall starts being called a hang. Below 250 ms nobody sees it; the verdict's threshold (400 ms) sits
     *  higher and lives on the server, where it can change without a new app. */
    const val hangFloorMs = 250
    /** Above this it is no longer a hang but an interruption: a PC that slept, the app in the background, the system
     *  that stopped drawing. Such a number would make the verdict about the app lie. */
    const val hangCeilingMs = 10_000
    /** Where a frame counts as a stutter (contract 2). Fifty milliseconds is three frames at 60 Hz: below it nobody
     *  sees it, above it is the shock a viewer calls "stuttering" and that is not a hang. */
    const val hitchFloorMs = 50

    /** Four levels and nothing else: the server refuses a line with another word and would refuse the whole submission
     *  with it. */
    val levels = listOf("debug", "info", "warn", "error")

    /** Where a start time earns a warning in the log. Not the verdict (that is 2500 ms on the server) but the point
     *  where a person wants to know. */
    const val slowLaunchMs = 1_500

    /** How long after the process began a measured age still says something about the start of the app. The measurement
     *  begins at the first screen; when it begins later, the process age is no start time any more but a lower bound.
     *  Well above the warning threshold, so a genuinely slow start is still measured. */
    const val launchWindowMs = 10_000

    /** The start time the measurement may report. `0` means: this session did not begin with the start of the app (the
     *  process was already in memory, for instance because the viewer switched the measurement on later), so there is
     *  nothing to say about the start. */
    fun launch(processAgeMs: Int): Int {
        if (processAgeMs <= 0 || processAgeMs > launchWindowMs) return 0
        return minOf(processAgeMs, maxLaunchMs)
    }

    /** The words a device says about itself, to the platform the server stores them under
     *  (`livemetrics.PlatformForAppWord`). `null` means: this word is unknown to the server, and then there is nothing
     *  to send. */
    fun platformFor(word: String): String? = when (word.lowercase()) {
        "tvos", "ios", "ipados", "macos", "appletv" -> "apple"
        "android", "androidtv", "googletv" -> "google"
        "tizen", "samsung" -> "tizen"
        "windows" -> "windows"
        else -> null
    }

    /** The version as the server accepts it: `^[0-9A-Za-z._()+ -]{1,32}$`. What does not fit becomes `0.0.0` and is
     *  not left out, because an empty version is a refusal and `0.0.0` is an honest "I don't know". */
    fun version(raw: String?): String {
        val trimmed = (raw ?: "").trim()
        if (trimmed.isEmpty() || trimmed.length > 32) return "0.0.0"
        val allowed = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz._()+ -".toSet()
        return if (trimmed.all { it in allowed }) trimmed else "0.0.0"
    }

    /** An `area` in the shape the server knows (`^[a-z0-9._-]{1,24}$`). Anything else becomes `app`: a line without a
     *  source is better than a submission refused at the door. */
    fun area(raw: String): String {
        val allowed = "abcdefghijklmnopqrstuvwxyz0123456789._-".toSet()
        val cleaned = raw.lowercase().filter { it in allowed }.take(24)
        return cleaned.ifEmpty { "app" }
    }

    /** A level from the closed list; unknown becomes `info`. */
    fun level(raw: String): String {
        val word = raw.lowercase()
        return if (word in levels) word else "info"
    }

    /** Does this text carry an address with a scheme? `http(s)`, `rtsp`, `rtmp`, `hls`, `dash`, `file` and `udp` are
     *  the shapes a player sees; the server knows the same list (`apphealth.streamAddress`). A double slash without a
     *  scheme is no address (`//` occurs in ordinary text) and stays. */
    fun carriesAddress(text: String): Boolean {
        val lower = text.lowercase()
        var index = 0
        while (true) {
            val at = lower.indexOf("://", index)
            if (at < 0) return false
            // Look back: the letters before `://` are the scheme. More than ten letters is no scheme but a word that
            // happens to end like one.
            var cursor = at - 1
            var scheme = ""
            while (cursor >= 0 && lower[cursor].isLetter() && scheme.length <= 10) {
                scheme = lower[cursor] + scheme
                cursor--
            }
            if (scheme in addressSchemes) return true
            index = at + 3
        }
    }

    private val addressSchemes = setOf("http", "https", "rtsp", "rtsps", "rtmp", "rtmps", "rtp", "udp", "hls", "dash", "file")

    /** Does this text carry something that points at a secret, a file or a folder? Then the whole line stays behind. */
    fun carriesSecret(text: String): Boolean = secretPatterns.any { it.containsMatchIn(text) }

    private val secretPatterns = listOf(
        // token=…, api_key: …, password=…
        Regex("""(?i)(token|api[_-]?key|apikey|passw(or)?d|passwd|secret|signature|authorization|cookie|session(id)?)\s*[=:]\s*\S"""),
        Regex("""(?i)[?&](key|auth|sig|u|p)=[^&\s]"""),
        Regex("""(?i)\bbearer\s+\S{6,}"""),
        // A JWT, also without a prefix.
        Regex("""eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{4,}"""),
        // Media and subtitle file names often carry the title.
        Regex("""(?i)\.(mkv|mp4|m4v|avi|mov|ts|m2ts|m3u8?|mpd|iso|srt|ass|ssa|vtt|mp3|m4a|flac)\b"""),
        // Folders on the device or a server.
        Regex("""(?i)(/Users/|/var/|/private/|/volume\d*/|/mnt/|/media/|[A-Z]:\\)"""),
    )

    /** Text between quotation marks is often a title or a name in a log line: that content goes out. */
    fun withoutQuoted(text: String): String = text.replace(quotedPattern, "\"…\"")

    private val quotedPattern = Regex(""""([^"]*)"|“[^”]*”|‘[^’]*’|(?<![A-Za-z])'[^']*'(?![A-Za-z])""")

    /** The text of one line, or `null` if nothing is left. Cut at `maxLineBytes` bytes and never in the middle of a
     *  character: half a character makes the rest of a stack trace unreadable. */
    fun text(raw: String): String? {
        val whole = raw.trim()
        if (whole.isEmpty()) return null
        if (carriesAddress(whole) || carriesSecret(whole)) return null
        val trimmed = withoutQuoted(whole)
        if (trimmed.toByteArray(Charsets.UTF_8).size <= maxLineBytes) return trimmed
        var bytes = 0
        var cut = 0
        for (char in trimmed) {
            val width = char.toString().toByteArray(Charsets.UTF_8).size
            if (bytes + width + 3 > maxLineBytes) break
            bytes += width
            cut += 1
        }
        return trimmed.take(cut) + "…"
    }

    /** One line as it goes out the door, or `null` if there is nothing to keep. */
    fun line(level: String, area: String, message: String, at: Long = System.currentTimeMillis()): AppHealthLine? {
        val body = text(message) ?: return null
        return AppHealthLine(at = at, level = this.level(level), area = this.area(area), text = body)
    }

    /** Is this stall a hang? Only when the app was on screen at that moment and the duration falls between the
     *  thresholds. */
    fun hang(milliseconds: Int, appActive: Boolean): Int? {
        if (!appActive) return null
        if (milliseconds < hangFloorMs || milliseconds > hangCeilingMs) return null
        return milliseconds
    }

    /** Is this frame time a stutter? The same question as with a hang, with a lower threshold: 50 ms of standing still
     *  is not a frozen app but it is a shock, and exactly that was missing from the measurement. */
    fun hitch(milliseconds: Int, appActive: Boolean): Int? {
        if (!appActive) return null
        if (milliseconds < hitchFloorMs || milliseconds > hangCeilingMs) return null
        return milliseconds
    }

    /** What one run of frame times says. */
    data class FrameRun(val frames: Int, val dropped: Int, val worstMs: Int, val hitches: List<Int>)

    /** Reads a run of frame stamps (nanoseconds). The normal frame time is the median of the run; an interruption of more than two seconds
     *  (a sleeping PC) is no frame. `null` when there are too few frames to know the rhythm. */
    fun frameRun(stamps: List<Long>): FrameRun? {
        val steps = stamps.zipWithNext { a, b -> b - a }.filter { it in 1..2_000_000_000L }
        if (steps.size < 10) return null
        val normal = steps.sorted()[steps.size / 2].toDouble()
        val times = steps.map { (it / 1_000_000L).toInt() }
        return FrameRun(
            frames = steps.size,
            dropped = steps.sumOf { ((it / normal).roundToInt() - 1).coerceIn(0, 30) },
            worstMs = times.max(),
            hitches = times.mapNotNull { hitch(it, appActive = true) },
        )
    }

    /** Joins consecutive identical lines into one line with a count (contract 2). A loop that writes the same line for a
     *  minute does not push the rest of the log out of the submission this way -- and the count stays evidence that it
     *  happened. */
    fun collapsed(lines: List<AppHealthLine>): List<AppHealthLine> {
        val out = ArrayList<AppHealthLine>(lines.size)
        for (line in lines) {
            val repeats = line.repeatCount.coerceIn(1, maxRepeat)
            val last = out.lastOrNull()
            if (last != null && last.level == line.level && last.area == line.area && last.text == line.text) {
                out[out.size - 1] = last.copy(repeatCount = (last.repeatCount + repeats).coerceAtMost(maxRepeat))
                continue
            }
            out += line.copy(repeatCount = repeats)
        }
        return out
    }

    /** The body of one submission, or `null` if there is nothing to send. Everything is clamped here (rule 1 above), so
     *  a measurement outside the range does not cost a minute of measurements. */
    fun body(batch: AppHealthBatch, platformWord: String, rawVersion: String?, now: Long = System.currentTimeMillis()): String? {
        val platform = platformFor(platformWord) ?: return null
        val samples = batch.samples.take(maxSamples).map { sample(it, now) }
        val log = batch.lines.take(maxLogLines).mapNotNull { entry ->
            val body = text(entry.text) ?: return@mapNotNull null
            LogBody(
                stamp(clamped(entry.at, now)),
                level(entry.level),
                area(entry.area),
                body,
                entry.repeatCount.coerceIn(1, maxRepeat),
            )
        }
        if (samples.isEmpty() && log.isEmpty()) return null
        return buildString {
            append('{')
            append("\"contract\":\"").append(contract).append('"').append(',')
            append("\"submission\":\"").append(batch.id.toString().lowercase()).append('"').append(',')
            append("\"platform\":\"").append(platform).append('"').append(',')
            append("\"version\":\"").append(escape(version(rawVersion))).append('"')
            if (samples.isNotEmpty()) {
                append(",\"samples\":[")
                samples.forEachIndexed { index, sample ->
                    if (index > 0) append(',')
                    append("{\"at\":\"").append(sample.at).append('"')
                    append(",\"launchMs\":").append(sample.launchMs)
                    append(",\"hangs\":[").append(sample.hangs.joinToString(",")).append(']')
                    append(",\"frames\":").append(sample.frames)
                    append(",\"droppedFrames\":").append(sample.droppedFrames)
                    append(",\"memoryMB\":").append(sample.memoryMB)
                    if (sample.worstFrameMs > 0) append(",\"worstFrameMs\":").append(sample.worstFrameMs)
                    if (sample.hitches.isNotEmpty()) append(",\"hitches\":[").append(sample.hitches.joinToString(",")).append(']')
                    append('}')
                }
                append(']')
            }
            if (log.isNotEmpty()) {
                append(",\"log\":[")
                log.forEachIndexed { index, line ->
                    if (index > 0) append(',')
                    append("{\"at\":\"").append(line.at).append('"')
                    append(",\"level\":\"").append(line.level).append('"')
                    append(",\"area\":\"").append(line.area).append('"')
                    append(",\"text\":\"").append(escape(line.text)).append('"')
                    // Only when there is more than one: a repeat of 1 is the default and would make every line bigger
                    // without saying anything.
                    if (line.repeat > 1) append(",\"repeat\":").append(line.repeat)
                    append('}')
                }
                append(']')
            }
            if (batch.logDropped > 0) {
                append(",\"logDropped\":").append(batch.logDropped.coerceAtMost(100_000))
            }
            append('}')
        }
    }

    private data class LogBody(val at: String, val level: String, val area: String, val text: String, val repeat: Int)

    /** One measurement with its fields already on the wire: the moment is a stamp and every number sits inside the
     *  limit. */
    private data class SampleBody(
        val at: String,
        val launchMs: Int,
        val hangs: List<Int>,
        val frames: Int,
        val droppedFrames: Int,
        val memoryMB: Int,
        val worstFrameMs: Int,
        val hitches: List<Int>,
    )

    /** One measurement inside the server's limits. `droppedFrames` can never exceed `frames`: the server refuses that,
     *  and a count that drifted is not worth throwing a minute away for. */
    private fun sample(sample: AppHealthSample, now: Long): SampleBody {
        val frames = sample.frames.coerceIn(0, maxFrames)
        return SampleBody(
            at = stamp(clamped(sample.at, now)),
            launchMs = sample.launchMs.coerceIn(0, maxLaunchMs),
            // A hang of 0 would be refused by the server (`h <= 0`) and cost the whole minute; they are filtered out
            // instead of being set to 1, because a hang of 1 ms is no measurement.
            hangs = sample.hangs.filter { it > 0 && it <= maxLaunchMs }.take(maxHangsPerSample),
            frames = frames,
            droppedFrames = sample.droppedFrames.coerceIn(0, frames),
            memoryMB = sample.memoryMB.coerceIn(0, maxMemoryMB),
            worstFrameMs = sample.worstFrameMs.coerceIn(0, maxFrameMs),
            hitches = sample.hitches.filter { it > 0 && it <= maxFrameMs }.take(maxHitchesPerSample),
        )
    }

    /** A moment inside the window the server accepts: not older than a day and not more than a quarter of an hour
     *  ahead. A device with a crooked clock may not fill a future; a caught-up row may go along. */
    fun clamped(at: Long, now: Long): Long = when {
        at < now - 24 * 3_600_000L -> now
        at > now + 15 * 60_000L -> now
        else -> at
    }

    /** The moment in the shape Go reads (RFC 3339), without fractions: the server keeps seconds, and a fraction would
     *  only put two shapes next to each other. */
    fun stamp(at: Long): String = Instant.ofEpochSecond(at / 1000).toString()

    private fun escape(text: String): String {
        val out = StringBuilder(text.length + 8)
        for (char in text) {
            when (char) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (char < ' ') out.append("\\u%04x".format(char.code)) else out.append(char)
            }
        }
        return out.toString()
    }

    /** What an answer means. `rejected` and `malformed` are never repeated: those bytes will never get through. */
    sealed class Outcome {
        data object Accepted : Outcome()
        data class Rejected(val refusal: String) : Outcome()
        data object Malformed : Outcome()
        data object Unauthorized : Outcome()
        data object Unsupported : Outcome()
        data class RetryAfter(val seconds: Long) : Outcome()
        data object Unavailable : Outcome()
    }

    fun classify(status: Int, body: String?, retryAfterSeconds: Long?): Outcome = when (status) {
        200, 201 -> Outcome.Accepted
        400 -> Outcome.Malformed
        422 -> Outcome.Rejected(refusal(body))
        401, 403 -> Outcome.Unauthorized
        404, 405, 501 -> Outcome.Unsupported
        429 -> Outcome.RetryAfter((retryAfterSeconds ?: 30).coerceIn(1, 3600))
        else -> Outcome.Unavailable
    }

    /** The refusal word from the answer (`no_version`, `bad_sample`, `platform_mismatch`), for the log. Unknown stays
     *  unknown: no sentence is invented. */
    fun refusal(body: String?): String {
        val at = body?.indexOf("\"error\"") ?: -1
        if (body == null || at < 0) return "unknown"
        val colon = body.indexOf(':', at)
        if (colon < 0) return "unknown"
        val start = body.indexOf('"', colon)
        if (start < 0) return "unknown"
        val end = body.indexOf('"', start + 1)
        if (end < 0) return "unknown"
        return body.substring(start + 1, end).take(64).ifEmpty { "unknown" }
    }

    /** Whether this outcome means the queue may go: the server saw these bytes, right or wrong. */
    fun settled(outcome: Outcome): Boolean = when (outcome) {
        is Outcome.Accepted, is Outcome.Malformed -> true
        is Outcome.Rejected -> true
        is Outcome.Unauthorized, is Outcome.Unsupported, is Outcome.RetryAfter, is Outcome.Unavailable -> false
    }
}
