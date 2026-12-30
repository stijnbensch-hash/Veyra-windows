package com.veyra.windows.data.diagnostics

import com.veyra.windows.data.kronix.KronixHealthReply
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/**
 * Meet hoe een zender opent (Apple: `VeyraLiveMeter`, `VeyraLiveUpload`; Google TV: `LiveMeasurementCenter`): de tijd van keuze tot beeld,
 * de gids, een terugval, een beeld dat blijft staan en waarom een start mislukte. Eén regel per kijkbeurt, hoogstens veertig, in
 * `live-metingen.json`; nooit een zender, aanbieder, programma of adres.
 *
 * Versturen kan alleen met "Metingen delen" aan en met een Kronix-koppeling, want deze route kent geen inzending zonder account.
 */
object LiveMeasurementCenter {
    private class Session(val kind: LiveSessionKind, val origin: Long, var contentId: String) {
        var playRequestedAt: Long? = null
        var firstFrameAt: Long? = null
        var guide: GuideLoad? = null
        var fallbackKind = LiveFallbackKind.None
        var fallbackStartedAt: Long? = null
        var fallbackFirstFrameAt: Long? = null
        var awaitsFallback = false
        var repeatAction = LiveRepeatAction.None
        var repeatDetectedAt: Long? = null
        var repeatRecoveredAt: Long? = null
        var errorCode = "none"
        var failure = LiveFailureClass.None
    }

    private data class GuideLoad(val loadMs: Long, val channels: Int, val withEpg: Int, val at: Long)

    /** Het woord waarmee deze app zich meldt; hetzelfde als bij de appgezondheid. */
    const val PLATFORM = "windows"

    /** Een gids van langer geleden zegt niets over deze kijkbeurt. */
    private const val GUIDE_FRESH_MS = 30 * 60_000L

    private val json = Json { ignoreUnknownKeys = true }
    private var file: Path? = null
    private var enabled = false
    private var session: Session? = null
    private var lastGuide: GuideLoad? = null
    private var guideStart: Long? = null
    private var waitUntil = 0L

    private fun clock(): Long = System.nanoTime() / 1_000_000L

    /** Zet het meten aan of uit. Uit gooit weg wat nog niet verstuurd was. */
    @Synchronized
    fun configure(register: Path, on: Boolean) {
        file = register
        enabled = on
        if (!on) {
            session = null
            lastGuide = null
            runCatching { Files.deleteIfExists(register) }
        }
    }

    /**
     * De kijker koos een zender of een programma uit het archief; dat is het nulpunt van de klok. Een terugval op een andere bron opent
     * dezelfde kijkbeurt opnieuw en telt hier dus niet als een nieuwe keuze.
     */
    @Synchronized
    fun begin(contentId: String, archive: Boolean) {
        if (session?.contentId == contentId) return
        finish()
        if (!enabled) return
        session = Session(if (archive) LiveSessionKind.Archive else LiveSessionKind.Channel, clock(), contentId).apply {
            guide = lastGuide?.takeIf { System.currentTimeMillis() - it.at <= GUIDE_FRESH_MS }
        }
    }

    /** Het eerste afspeelverzoek; een nieuwe poging hoort bij dezelfde kijkbeurt. */
    @Synchronized
    fun playRequested() = withSession { now -> if (playRequestedAt == null) playRequestedAt = now }

    /** Er staat beeld. Na een terugval of een herhaling is dit het bewijs dat die hielp. */
    @Synchronized
    fun firstFrame() = withSession { now ->
        if (firstFrameAt == null) firstFrameAt = now
        if (awaitsFallback) {
            fallbackFirstFrameAt = now
            awaitsFallback = false
        }
        if (repeatDetectedAt != null && repeatRecoveredAt == null) repeatRecoveredAt = now
    }

    /** Een nieuwe poging of een andere bron. Nog eens dezelfde bron telt niet als herstel, ook niet als er dan beeld komt. */
    @Synchronized
    fun fallback(kind: LiveFallbackKind, nextContentId: String? = null) = withSession { now ->
        fallbackKind = kind
        fallbackStartedAt = now
        awaitsFallback = kind != LiveFallbackKind.SameChannel
        nextContentId?.let { contentId = it }
    }

    /** Het beeld bleef staan of speelde steeds hetzelfde stuk. */
    @Synchronized
    fun repeated() = withSession { now ->
        if (repeatDetectedAt == null) {
            repeatDetectedAt = now
            repeatAction = LiveRepeatAction.Reconnect
        }
    }

    /** Waarom de start mislukte, in de woorden van de hub. Alleen de eerste oorzaak telt. */
    @Synchronized
    fun failed(outcome: String) = withSession {
        if (failure == LiveFailureClass.None) {
            errorCode = outcome
            failure = LiveFailureClass.ofOutcome(outcome)
        }
    }

    @Synchronized
    fun guideRequested() {
        guideStart = clock()
    }

    /** De gids staat er; [withEpg] is hoeveel van de zenders er programma's hebben. */
    @Synchronized
    fun guideShown(channels: Int, withEpg: Int) {
        val started = guideStart ?: return
        guideStart = null
        if (!enabled) return
        lastGuide = GuideLoad((clock() - started).coerceAtLeast(0), channels, withEpg, System.currentTimeMillis())
    }

    private inline fun withSession(change: Session.(now: Long) -> Unit) {
        val open = session ?: return
        open.change((clock() - open.origin).coerceAtLeast(0))
    }

    /** Sluit de kijkbeurt en schrijft één regel in het register. */
    @Synchronized
    fun finish() {
        val open = session ?: return
        session = null
        if (!enabled) return
        val measurement = LiveMeasurement.measure(
            LiveMarks(
                kind = open.kind,
                choiceKnown = true,
                playRequestedAt = open.playRequestedAt,
                firstFrameAt = open.firstFrameAt,
                guideLoadMs = open.guide?.loadMs,
                guideChannels = open.guide?.channels ?: 0,
                guideWithEpg = open.guide?.withEpg ?: 0,
                fallbackKind = open.fallbackKind,
                fallbackStartedAt = open.fallbackStartedAt,
                fallbackFirstFrameAt = open.fallbackFirstFrameAt,
                repeatAction = open.repeatAction,
                repeatDetectedAt = open.repeatDetectedAt,
                repeatRecoveredAt = open.repeatRecoveredAt,
                endedAt = clock() - open.origin,
                errorCode = open.errorCode,
                failureClass = open.failure,
            ),
        )
        write(LiveRegister.appending(LiveRecord.of(measurement, PLATFORM, System.currentTimeMillis()), records()))
    }

    @Synchronized
    fun records(): List<LiveRecord> = runCatching {
        val from = file?.takeIf { Files.exists(it) } ?: return emptyList()
        json.decodeFromString<List<LiveRecord>>(Files.readString(from))
    }.getOrDefault(emptyList())

    private fun write(records: List<LiveRecord>) {
        val to = file ?: return
        runCatching {
            to.parent?.let { Files.createDirectories(it) }
            Files.writeString(to, json.encodeToString(records))
        }
    }

    /** Verstuurt het register als dat mag en er iets te zeggen valt. Wat de server zag gaat eruit; bij een storing blijft het staan. */
    suspend fun submitIfDue(push: suspend (path: String, body: String, platform: String) -> KronixHealthReply?) {
        val now = System.currentTimeMillis()
        if (!enabled || now < waitUntil) return
        val records = records()
        val send = LiveUpload.payload(records, PLATFORM) as? LiveUpload.Plan.Send ?: return
        val answer = try {
            push(LiveUpload.path, send.body, PLATFORM)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            KronixHealthReply(0)
        }
        val reply = answer ?: return
        val outcome = LiveUpload.classify(reply.status, reply.body, reply.retryAfterSeconds)
        waitUntil = now + LiveUpload.wait(outcome)
        if (LiveUpload.settled(outcome)) synchronized(this) { write(records().filterNot { it in records }) }
        if (outcome is LiveUpload.Outcome.Rejected) AppHealthLog.warn("live-meting geweigerd: ${outcome.refusal} ${outcome.field}", "live")
    }
}
