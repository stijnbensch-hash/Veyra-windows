package com.veyra.windows.data.diagnostics

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest

// De rekenregels van de live-tv-metingen (Apple: `VeyraLiveMeasurement`, `VeyraLiveUpload`; Google TV: `LiveMeasurement`), zonder venster,
// netwerk of klok. Drie dingen worden bewust niet samengeteld:
//  - **Zaptijd is ruimer dan de start.** De kijker wacht vanaf de keuze van de zender; `beforePlay` is het deel voor het afspeelverzoek.
//  - **Niet gemeten is geen nul.** Zonder beeld is er geen zaptijd, en een gids die nooit kwam is geen snelle gids.
//  - **Een stil herhaald beeld is geen buffering.** De speler zegt "speelt"; de herhaling is een eigen feit.

/** What kind of live session this is. The archive is not a live broadcast but belongs to live tv (its own start time and
 *  its own failure modes). On the wire it stays a live session; here it is its own measurement. */
enum class LiveSessionKind(val wire: String) { Channel("channel"), Archive("archive") }

/** Which route a fallback took. */
enum class LiveFallbackKind(val wire: String) {
    None("none"),
    /** The same channel via the backup address of the same playlist. */
    BackupHost("backup_host"),
    /** The same channel at another configured playlist. */
    OtherProvider("other_provider"),
    /** The same source at the same address again: a retry, not a recovery. */
    SameChannel("same_channel")
}

/** What the repeat guard did. */
enum class LiveRepeatAction(val wire: String) { None("none"), SoftReload("soft_reload"), Reconnect("reconnect") }

/**
 * The six failure classes the Kern receives, plus "no class".
 *
 * The six are the groups with a different recovery rule: the provider does not answer, the credentials are wrong, this
 * source is dead, the archive is refused, this device cannot decode it, or it cannot be recognised. The other hub
 * outcomes (`guide_missing`, `stream_repeating` and friends) have their own counter and are deliberately `None` here: a
 * guide that is missing is not a failed start, and counting it twice would make the failure-share rule fire falsely.
 * Apple: `VeyraLiveSourceOutcome.counterName`.
 */
enum class LiveFailureClass(val counter: String?) {
    None(null),
    ProviderUnreachable("failure_provider_unreachable"),
    Credentials("failure_credentials"),
    SourceDead("failure_source_dead"),
    ArchiveRefused("failure_archive_refused"),
    Undecodable("failure_undecodable"),
    Unknown("failure_unknown");

    companion object {
        /** The counter for one outcome word of the hub (`livesource.Outcome`). */
        fun ofOutcome(word: String?): LiveFailureClass = when(word?.trim()?.lowercase()) {
            "provider_unreachable", "provider_throttled" -> ProviderUnreachable
            "provider_auth" -> Credentials
            "channel_dead", "channel_missing" -> SourceDead
            "archive_refused", "archive_missing" -> ArchiveRefused
            "not_decodable" -> Undecodable
            "unknown" -> Unknown
            // `guide_missing`, `guide_stale`, `guide_partial` and `stream_repeating` have their own counter.
            else -> None
        }
    }
}

/**
 * The moments of one live session, in milliseconds on one monotone clock. 0 is the channel choice when the app saw it
 * (`choiceKnown`), otherwise the play request.
 */
data class LiveMarks(
    val kind: LiveSessionKind,
    val choiceKnown: Boolean = false,
    val playRequestedAt: Long? = null,
    val firstFrameAt: Long? = null,
    /** A load time that fell outside this session (the guide loaded before the channel was chosen). */
    val guideLoadMs: Long? = null,
    val guideChannels: Int = 0,
    val guideWithEpg: Int = 0,
    val fallbackKind: LiveFallbackKind = LiveFallbackKind.None,
    val fallbackStartedAt: Long? = null,
    val fallbackFirstFrameAt: Long? = null,
    val repeatAction: LiveRepeatAction = LiveRepeatAction.None,
    val repeatDetectedAt: Long? = null,
    val repeatRecoveredAt: Long? = null,
    val endedAt: Long = 0L,
    /** The hub's failure word of the source (`none` when there was none). Never free text. */
    val errorCode: String = "none",
    val failureClass: LiveFailureClass = LiveFailureClass.None
)

/** The five figures of F17-T01 for one session, plus what could not be measured. */
data class LiveMeasurement(
    val kind: LiveSessionKind,
    /** From channel choice to first frame: only for a channel, only with a frame and only when the choice is known. */
    val zapMs: Long?,
    /** The part before the play request (menu, guide, source choice). Null without a channel choice. */
    val beforePlayMs: Long?,
    /** From play request to first frame: the contract figure, also for the archive. */
    val startupMs: Long?,
    /** The start of the archive playback: only for an archive session with a frame. */
    val archiveStartMs: Long?,
    val guideMs: Long?,
    val guideCoverage: Double?,
    val guideChannels: Int,
    val guideWithEpg: Int,
    val fallbackKind: LiveFallbackKind,
    val fallbackRecovered: Boolean,
    val repeatCount: Int,
    val repeatRecovered: Int,
    val hadFrame: Boolean,
    val errorCode: String,
    val failureClass: LiveFailureClass
) {
    companion object {
        fun measure(marks: LiveMarks): LiveMeasurement {
            val hadFrame = marks.firstFrameAt != null
            val startup = if(hadFrame && marks.playRequestedAt != null) maxOf(0L, marks.firstFrameAt!! - marks.playRequestedAt!!) else null
            var zap: Long? = null
            var beforePlay: Long? = null
            var archiveStart: Long? = null
            when(marks.kind) {
                LiveSessionKind.Channel -> if(hadFrame && marks.choiceKnown) {
                    zap = maxOf(0L, marks.firstFrameAt!!)
                    marks.playRequestedAt?.let {play -> beforePlay = minOf(play,marks.firstFrameAt!!)}
                }
                LiveSessionKind.Archive -> if(hadFrame) archiveStart = startup ?: marks.firstFrameAt
            }
            // The guide is measured apart from the start: it says nothing about the channel that was played.
            val guideMs = marks.guideLoadMs?.let {maxOf(0L,it)}
            val coverage = if(marks.guideChannels > 0) marks.guideWithEpg.toDouble()/marks.guideChannels.toDouble() else null
            // A retry at the same address is not a recovery, even when a picture happened to come.
            val fallbackRecovered = marks.fallbackKind != LiveFallbackKind.None &&
                marks.fallbackKind != LiveFallbackKind.SameChannel && marks.fallbackFirstFrameAt != null
            val repeatDetected = marks.repeatDetectedAt != null
            return LiveMeasurement(
                kind=marks.kind,
                zapMs=zap,
                beforePlayMs=beforePlay,
                startupMs=startup,
                archiveStartMs=archiveStart,
                guideMs=guideMs,
                guideCoverage=coverage,
                guideChannels=marks.guideChannels,
                guideWithEpg=marks.guideWithEpg,
                fallbackKind=marks.fallbackKind,
                fallbackRecovered=fallbackRecovered,
                repeatCount=if(repeatDetected) 1 else 0,
                repeatRecovered=if(repeatDetected && marks.repeatRecoveredAt != null) 1 else 0,
                hadFrame=hadFrame,
                errorCode=marks.errorCode,
                failureClass=marks.failureClass
            )
        }
    }
}

/**
 * One line in the local register: only figures and enum values.
 *
 * What never goes in here: a channel name, a provider, an address, a programme title, or a viewing duration that can be
 * tied to a person. A provider would identify the viewer (there are few), so it is not in here.
 */
@Serializable
data class LiveRecord(
    val kind: LiveSessionKind,
    /** The same words as the contract: "androidtv", "android". */
    val platform: String,
    val zapMs: Long?,
    val startupMs: Long?,
    val archiveStartMs: Long?,
    val guideMs: Long?,
    val guideCoverage: Double?,
    val guideChannels: Int,
    val guideWithEpg: Int,
    val fallbackKind: LiveFallbackKind,
    val fallbackRecovered: Boolean,
    val repeatCount: Int,
    val repeatRecovered: Int,
    val hadFrame: Boolean,
    val errorCode: String,
    val measuredAt: Long,
    /**
        * Whether this viewing named a specific episode while it should not have (F17-T04, `LiveClaim`).
        * `null` means: this app version did not judge it. That is not the same as `false`, and the difference travels to the
        * Kern, because "we did not check" must never be read as "nothing was wrong".
        */
    val wrongEpisodeMark: Boolean? = null,
    /**
        * Why a start without a picture ended (F17-T02). `None` means: no diagnosis, or the session did show a picture. The
        * word travels to the Kern and is counted there in one of six failure classes.
        */
    val failure: LiveFailureClass
) {
    companion object {
        fun of(measurement: LiveMeasurement,platform: String,at: Long,wrongEpisodeMark: Boolean? = null): LiveRecord = LiveRecord(
            kind=measurement.kind,
            platform=platform,
            zapMs=measurement.zapMs,
            startupMs=measurement.startupMs,
            archiveStartMs=measurement.archiveStartMs,
            guideMs=measurement.guideMs,
            guideCoverage=measurement.guideCoverage,
            guideChannels=measurement.guideChannels,
            guideWithEpg=measurement.guideWithEpg,
            fallbackKind=measurement.fallbackKind,
            fallbackRecovered=measurement.fallbackRecovered,
            repeatCount=measurement.repeatCount,
            repeatRecovered=measurement.repeatRecovered,
            hadFrame=measurement.hadFrame,
            errorCode=measurement.errorCode,
            measuredAt=at,
            wrongEpisodeMark=wrongEpisodeMark,
            // A diagnosis without a consequence is not a failed start: with a picture the class does not count. That way the sum
            // of the classes can never rise above `no_frame`, the invariant the Kern's gate checks.
            failure=if(measurement.hadFrame) LiveFailureClass.None else measurement.failureClass
        )
    }
}

/**
 * The local register: a bounded row of records and the summary that follows from it.
 *
 * The bound is not about disk space but about meaning: forty sessions is what a viewer does in a few weeks, and a
 * register that lasts a year becomes a viewing history with a technical label.
 */
object LiveRegister {
    const val limit = 40

    /** The newest first, at most [limit] rows. */
    fun appending(record: LiveRecord,records: List<LiveRecord>): List<LiveRecord> =
        (listOf(record)+records).take(limit)

    fun median(values: List<Long>): Long? {
        if(values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size/2
        return if(sorted.size%2==1) sorted[middle] else (sorted[middle-1]+sorted[middle])/2
    }

    fun p90(values: List<Long>): Long? {
        if(values.isEmpty()) return null
        val sorted = values.sorted()
        return sorted[minOf(sorted.size-1,sorted.size*9/10)]
    }
}

/**
 * Whether a report may leave, what the bytes are, and what an answer means. Nothing here touches Android or the network.
 *
 * Apple: `VeyraLiveUploadLogic` (counters, gate, classify) and `VeyraLiveReportLogic` (the batch number).
 */
object LiveUpload {
    /** The route under the server's address. The same as in the Kern (`livelearn`). */
    const val path = "v1/ai/live/metrics"

    /** The submission shape. A Kern that does not know this version refuses the submission instead of guessing. */
    const val contract = "1.2.0"

    /**
        * The floor of one **submission**: one session is enough to send (W334).
        *
        * This was five, and that was the floor of the **verdict** sitting at the door: a device held its measurement back until
        * it had chosen five channels, and a household that watches one evening never delivered anything. Calibration needs
        * data, the verdict needs enough data, and those are two questions. The Kern still counts the sessions in its window and
        * says `undecided` below five; here it is only about an honest measurement being allowed out.
        */
    const val minimumSessions = 1

    /** The namespace of the batch number: a changed derivation changes this line too. */
    const val namespace = "veyra.live.submission.v1"

    /** The six failure classes in the order they stand on the wire (the same names as `livemetrics.AllowedCounters`). */
    val failureCounters = listOf(
        "failure_provider_unreachable","failure_credentials","failure_source_dead",
        "failure_archive_refused","failure_undecodable","failure_unknown"
    )

    /** Names that may travel: the closed list of `livemetrics.AllowedCounters`. Written here by hand and not derived from
        *  the record fields, so a new field in [LiveRecord] does not silently become a new counter. */
    val counterNames = listOf(
        "sessions","zap_ms_median","zap_ms_p90","guide_ms_median","guide_coverage_mean",
        "repeats","repeats_recovered","no_frame","fallback_attempts","fallback_recovered"
    )+failureCounters+listOf("wrong_episode_marks","wrong_episode_checked")

    /** Why nothing leaves. A closed list, so a log and a screen count the same words. */
    enum class Skip(val wire: String) {
        TooFewSessions("too_few_sessions"),
        Empty("empty"),
        /** Only archive sessions: there is no zap time and no guide, so nothing can be learned about live tv. */
        NoLiveSessions("no_live_sessions"),
        /** A platform word the Kern does not know: sending it would be refused at the door, so it does not go out. */
        PlatformUnknown("platform_unknown")
    }

    data class Counter(val name: String,val value: Double)

    sealed class Aggregate {
        data class Ready(val counters: List<Counter>): Aggregate()
        data class Skipped(val skip: Skip): Aggregate()
    }

    sealed class Plan {
        data class Send(val body: String,val batch: String): Plan()
        data class Skipped(val skip: Skip): Plan()
    }

    /** The platform as the server knows it, from the word this device uses. `null` means: none of the three. */
    fun platformFor(word: String): String? = when(word.lowercase()) {
        "tvos","ios","ipados","macos","appletv" -> "apple"
        "android","androidtv","googletv" -> "google"
        "tizen","samsung" -> "tizen"
        "windows" -> "windows"
        else -> null
    }

    /**
        * The aggregate of a register as the counters the Kern may receive, or the reason there are none.
        *
        * The arithmetic is the same as `livemetrics.Aggregate` on the server: a zap median over the measured sessions only,
        * the mean of the guide coverage over the sessions that saw a guide, and the repeats and failed starts as counts. A
        * missing figure drops out and never becomes a zero.
        */
    fun aggregate(records: List<LiveRecord>): Aggregate {
        if(records.isEmpty()) return Aggregate.Skipped(Skip.Empty)
        if(records.size < minimumSessions) return Aggregate.Skipped(Skip.TooFewSessions)
        if(records.none {it.kind==LiveSessionKind.Channel}) return Aggregate.Skipped(Skip.NoLiveSessions)
        val out = ArrayList<Counter>()
        out += Counter("sessions",records.size.toDouble())
        // A zap time only from sessions with a picture: a session without a frame has no zap time, even if a number found its
        // way into the record.
        val zaps = records.filter {it.hadFrame}.mapNotNull {it.zapMs}
        LiveRegister.median(zaps)?.let {out += Counter("zap_ms_median",it.toDouble())}
        LiveRegister.p90(zaps)?.let {out += Counter("zap_ms_p90",it.toDouble())}
        LiveRegister.median(records.mapNotNull {it.guideMs})?.let {out += Counter("guide_ms_median",it.toDouble())}
        val coverages = records.mapNotNull {it.guideCoverage}.filter {it in 0.0..1.0}
        if(coverages.isNotEmpty()) out += Counter("guide_coverage_mean",coverages.sum()/coverages.size)
        out += Counter("repeats",records.sumOf {it.repeatCount}.toDouble())
        out += Counter("repeats_recovered",records.sumOf {it.repeatRecovered}.toDouble())
        out += Counter("no_frame",records.count {!it.hadFrame}.toDouble())
        // The fallback of F17-T03, always and also at zero: unlike the episode mark this is a measured zero, and the fallback
        // rule of F17-T06 needs that zero to be able to say that a fallback does not help.
        out += Counter("fallback_attempts",records.count {it.fallbackKind!=LiveFallbackKind.None}.toDouble())
        out += Counter("fallback_recovered",records.count {it.fallbackRecovered}.toDouble())
        // The failure classes, always all six and also at zero: their sum can never rise above `no_frame` (a record with a
        // picture carries no class), and the Kern's gate checks that.
        for(name in failureCounters) out += Counter(name,records.count {it.failure.counter==name}.toDouble())
        // The episode claim (F17-T04) only as a pair, and only when this device judged somewhere: a number of mistakes without
        // the number of checks cannot be read, and a check without verdict is half an answer.
        val judged = records.mapNotNull {it.wrongEpisodeMark}
        if(judged.isNotEmpty()) {
            out += Counter("wrong_episode_marks",judged.count {it}.toDouble())
            out += Counter("wrong_episode_checked",judged.size.toDouble())
        }
        return Aggregate.Ready(out)
    }

    /**
        * The batch number of these sessions: the same register always gives the same number, on any device, and one changed
        * counter gives a different one. UUID version 8 (own derivation) with the RFC variant, so every reader sees a UUID.
        */
    fun batch(records: List<LiveRecord>,platformWord: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(namespace.toByteArray())
        digest.update(byteArrayOf(0))
        // The platform word and not the platform: two devices that call themselves differently are two submissions.
        digest.update(platformWord.toByteArray())
        // Sorted, so the order of the register is not part of the number: the same sessions in another order are the same
        // submission. The line carries every field that travels, so a changed figure is a different number.
        val lines = records.map {canonical(it)}.sorted()
        for(line in lines) {
            digest.update(byteArrayOf(0))
            digest.update(line.toByteArray())
        }
        val bytes = digest.digest().copyOf(16)
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x80).toByte() // version 8
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte() // RFC 4122 variant
        val hex = bytes.joinToString("") {"%02x".format(it)}
        return "${hex.substring(0,8)}-${hex.substring(8,12)}-${hex.substring(12,16)}-${hex.substring(16,20)}-${hex.substring(20,32)}"
    }

    /** One record as one line without ambiguity: the separator is not in any value. */
    private fun canonical(record: LiveRecord): String = listOf(
        record.kind.wire,record.platform,
        record.zapMs?.toString() ?: "-",record.startupMs?.toString() ?: "-",record.archiveStartMs?.toString() ?: "-",
        record.guideMs?.toString() ?: "-",record.guideCoverage?.let {BigDecimal(it).setScale(6,RoundingMode.HALF_UP).toPlainString()} ?: "-",
        record.guideChannels.toString(),record.guideWithEpg.toString(),
        record.fallbackKind.wire,record.fallbackRecovered.toString(),
        record.repeatCount.toString(),record.repeatRecovered.toString(),
        record.hadFrame.toString(),record.errorCode,
        record.measuredAt.toString(),
        record.wrongEpisodeMark?.toString() ?: "-",
        record.failure.counter ?: "-"
    ).joinToString("|")

    /** The bytes of a submission, or the reason there are none. The keys are in alphabetical order, the order Apple's
        *  `.sortedKeys` writes, so the same sessions give the same shape on both platforms. */
    fun payload(records: List<LiveRecord>,platformWord: String): Plan {
        // The gate only checks that the word is one the Kern knows; the body carries the word of the device and not the
        // platform. `livelearn.Submit` translates it (`androidtv` → `google`), and the header says the same word. Apple's
        // `VeyraLiveMeter.platform` does exactly this with `tvos`.
        if(platformFor(platformWord)==null) return Plan.Skipped(Skip.PlatformUnknown)
        val counters = when(val aggregate = aggregate(records)) {
            is Aggregate.Skipped -> return Plan.Skipped(aggregate.skip)
            is Aggregate.Ready -> aggregate.counters
        }
        val batch = batch(records,platformWord)
        val body = buildString {
            append('{')
            append("\"contract\":\"$contract\"");append(',')
            append("\"counters\":[")
            counters.forEachIndexed {index,counter ->
                if(index>0) append(',')
                append("{\"name\":\"${counter.name}\",\"value\":${number(counter.value)}}")
            }
            append(']');append(',')
            // Devices is unknown here and not invented: one is the honest lower bound (this device), and the server takes the
            // highest number over the submissions rather than the sum, so one does not lie.
            append("\"devices\":1");append(',')
            append("\"platform\":\"$platformWord\"");append(',')
            append("\"sessions\":${records.size}");append(',')
            append("\"submission\":\"$batch\"")
            append('}')
        }
        return Plan.Send(body,batch)
    }

    /** A figure on the wire: an integer without a decimal point, otherwise at most three decimals. */
    private fun number(value: Double): String {
        if(value == Math.floor(value) && !value.isInfinite()) return value.toLong().toString()
        return BigDecimal(value).setScale(3,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }

    /** What an answer of the server means. */
    sealed class Outcome {
        /** 201: accepted and new. The register may go. */
        data object Accepted: Outcome()
        /** 200 with `duplicate: true`: the server had this submission already. No error and no new measurement. */
        data object Duplicate: Outcome()
        /** 422: the shape is fine and the content is not. Never again. */
        data class Rejected(val refusal: String,val field: String): Outcome()
        /** 400: not a submission. Never again. */
        data object Malformed: Outcome()
        /** 401 or 403: the session does not work. Wait; the register stays. */
        data object Unauthorized: Outcome()
        /** 404, 405 or 501: this server has no such route. Wait long. */
        data object Unsupported: Outcome()
        /** 429: too busy, with the wait the server named. */
        data class RetryAfter(val seconds: Long): Outcome()
        /** Failure or unreachable. */
        data object Unavailable: Outcome()
    }

    /** The outcome, from the status and the body. `duplicate` comes from the body. */
    fun classify(status: Int,body: String?,retryAfterSeconds: Long?): Outcome = when(status) {
        201 -> Outcome.Accepted
        200 -> if(isDuplicate(body)) Outcome.Duplicate else Outcome.Accepted
        400 -> Outcome.Malformed
        422 -> Outcome.Rejected(refusal(body),refusalField(body))
        401,403 -> Outcome.Unauthorized
        404,405,501 -> Outcome.Unsupported
        429 -> Outcome.RetryAfter((retryAfterSeconds ?: 30).coerceIn(1,3600))
        else -> Outcome.Unavailable
    }

    /** Whether the outcome means the register may go: the server saw these sessions, right or wrong. */
    fun settled(outcome: Outcome): Boolean = when(outcome) {
        is Outcome.Accepted,is Outcome.Duplicate,is Outcome.Malformed -> true
        // `too_few_sessions` is the old floor of a Kern that is not updated yet (W291). That is a version difference and not a
        // verdict on these sessions, so the register stays.
        is Outcome.Rejected -> outcome.refusal!=SERVER_FLOOR_REASON
        is Outcome.Unauthorized,is Outcome.Unsupported,is Outcome.RetryAfter,is Outcome.Unavailable -> false
    }

    /** Pause after an outcome. The server's wait is a decision, not a suggestion. */
    fun wait(after: Outcome): Long = when(after) {
        is Outcome.Accepted,is Outcome.Duplicate,is Outcome.Malformed -> 1_000L
        is Outcome.Rejected -> if(after.refusal==SERVER_FLOOR_REASON) 3_600_000L else 1_000L
        is Outcome.Unauthorized -> 300_000L
        is Outcome.Unsupported -> 6*3_600_000L
        is Outcome.RetryAfter -> after.seconds*1_000L
        is Outcome.Unavailable -> 600_000L
    }

    /** The reason with which a Kern that still holds the old floor refuses a small batch. */
    const val SERVER_FLOOR_REASON = "too_few_sessions"

    /** The refusal from `{"refusal": "...", "field": "..."}`, or `unknown`. */
    fun refusal(body: String?): String = runCatching {
        org.json.JSONObject(body.orEmpty()).optString("refusal").takeIf {it.isNotEmpty()}
    }.getOrNull() ?: "unknown"

    /** The field of the refusal, or empty. A refusal without a field makes the sender guess. */
    fun refusalField(body: String?): String = runCatching {
        org.json.JSONObject(body.orEmpty()).optString("field")
    }.getOrDefault("")

    fun isDuplicate(body: String?): Boolean = runCatching {
        org.json.JSONObject(body.orEmpty()).optBoolean("duplicate",false)
    }.getOrDefault(false)
}
