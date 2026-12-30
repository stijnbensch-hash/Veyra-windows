package com.veyra.windows.data.diagnostics

import org.json.JSONObject
import java.time.Instant
import java.util.UUID

// De technische gebeurtenissen van afspelen en zoeken, in de woorden van het contract (Apple: `VeyraTechnicalEvents`; Google TV:
// `TechnicalEventContract`). Dit bestand is het rekenwerk, zonder netwerk en zonder schijf; `TechnicalEventCenter` bewaart en verstuurt.
//
//  - Een half event gaat niet de deur uit: de server weigert een hele batch zodra één event buiten de vorm valt.
//  - Een adres verlaat de pc niet: alleen getallen, woorden uit een gesloten lijst en willekeurige nummers die hier zijn gemaakt.
//  - Eén bron is één samenvatting. Wisselt de speler van bron, dan krijgt elke bron haar eigen uitkomst.

object TechnicalEventContract {
    /** Windows en mpv bestaan pas sinds deze versie; een oudere ontvanger kent de woorden niet en krijgt dus nog niets. */
    const val VERSION = "1.5.0"
    const val ENROLL_VERSION = "1.0.0"
    const val COMPONENT = "veyra_app"
    const val PLATFORM = "windows"
    const val BACKEND = "mpv"

    /** mpv haalt het bestand zelf uit elkaar, decodeert het en tekent het; dat heet in het contract `software`. */
    const val ROUTE = "software"
    const val ADAPTER_VERSION = "1.0.0"
    const val CONSENT_PURPOSE = "technical_diagnostics"

    /** De versie van de tekst bij "Metingen delen" en bij de Kronix-koppeling. Verandert wat er gedeeld wordt, dan gaat dit omhoog. */
    const val CONSENT_TEXT_VERSION = "1.0.0"
    const val ENROLL_PATH = "v1/ai/app/enroll"
    const val EVENTS_PATH = "v1/ai/app/events"
    const val MAX_EVENT_BYTES = 16 * 1024
    const val MAX_BATCH_EVENTS = 100
    const val MAX_BATCH_BYTES = 900 * 1024

    /** Alleen wat er echt gemeten wordt; een belofte zonder meting is in Cortex een leeg paneel. */
    val capabilities = listOf("events.playback", "events.search")

    const val SEARCH_SUMMARY = "source.search_summary"
    const val PLAYBACK_SUMMARY = "playback.session_summary"
    const val PLAYBACK_TRANSITION = "playback.transition"

    /** Drie getallen; alles wat geen versie is wordt `0.0.0`. */
    fun versionLabel(raw: String?): String {
        val numbers = raw.orEmpty().split('.').mapNotNull { it.trim().toIntOrNull() }.take(3)
        if (numbers.isEmpty()) return "0.0.0"
        return (numbers + List(3 - numbers.size) { 0 }).joinToString(".") { it.coerceIn(0, 999).toString() }
    }

    /** Een foutklasse uit de gesloten lijst; al het andere wordt `unknown`. */
    fun errorClass(raw: String?): String = raw?.trim()?.lowercase()?.takeIf { it in errorClasses } ?: "unknown"

    private val errorClasses = setOf(
        "none", "network", "timeout", "http_auth", "http_rate_limited", "http_upstream", "decoder", "unsupported", "unknown",
    )

    /**
     * De fout van mpv in de woorden van het contract. [log] is de laatste foutregel van mpv: daar staat de status van de server in, en
     * die zegt meer dan "laden mislukt". De regel zelf gaat nergens heen.
     */
    fun mpvErrorClass(code: Int, log: String?): String {
        val status = httpStatus.find(log.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
        return when {
            status == 401 || status == 403 -> "http_auth"
            status == 429 -> "http_rate_limited"
            status != null -> "http_upstream"
            log != null && timedOut.containsMatchIn(log) -> "timeout"
            code == -13 -> "network"
            code == -15 -> "decoder"
            code == -16 || code == -18 || code == -19 -> "unsupported"
            else -> "unknown"
        }
    }

    private val httpStatus = Regex("""HTTP error (\d{3})""", RegexOption.IGNORE_CASE)
    private val timedOut = Regex("""timed out|timeout""", RegexOption.IGNORE_CASE)

    /** Het soort bron, voor zover de app het weet. Een zender is een zender, waar zijn stream ook vandaan komt. */
    fun sourceKind(isLive: Boolean, isIptv: Boolean, group: String?, hasServer: Boolean): String = when {
        isLive -> "live"
        isIptv -> "iptv"
        group == "usenet" -> "usenet"
        group == "debrid" -> "debrid"
        hasServer -> "media_server"
        else -> "unknown"
    }
}

/** Bouwt één event. De nummers zijn willekeurig en hangen niet aan een account, token of apparaatnummer. */
class TechnicalEventFactory(
    private val tenant: String,
    private val installation: String,
    private val device: String,
    private val appVersion: String,
) {
    /** `null` als het event groter is dan het contract toelaat. */
    fun event(
        type: String,
        payload: JSONObject,
        sessionId: String,
        traceId: String,
        clockId: String,
        sequence: Int,
        monotonicMs: Long,
        nowMs: Long,
        backend: String = TechnicalEventContract.BACKEND,
    ): JSONObject? {
        val event = JSONObject()
            .put("contract_version", TechnicalEventContract.VERSION)
            .put("event_id", newId())
            .put("type", type)
            .put("tenant_id", tenant)
            .put("installation_id", installation)
            .put("device_id", device)
            .put("occurred_at", Instant.ofEpochMilli(nowMs).toString())
            .put(
                "producer",
                JSONObject()
                    .put("component", TechnicalEventContract.COMPONENT)
                    .put("platform", TechnicalEventContract.PLATFORM)
                    .put("app_version", TechnicalEventContract.versionLabel(appVersion))
                    .put("build", TechnicalEventContract.versionLabel(appVersion))
                    .put("adapter_version", TechnicalEventContract.ADAPTER_VERSION)
                    .put("player_backend", backend),
            )
            .put(
                "consent",
                JSONObject()
                    .put("purpose", TechnicalEventContract.CONSENT_PURPOSE)
                    .put("state", "granted")
                    .put("version", TechnicalEventContract.CONSENT_TEXT_VERSION),
            )
            .put(
                "correlation",
                JSONObject()
                    .put("session_id", sessionId)
                    .put("trace_id", traceId)
                    .put("span_id", newId())
                    .put("clock_id", clockId)
                    .put("sequence", sequence.coerceAtLeast(0))
                    .put("monotonic_ms", monotonicMs.coerceAtLeast(0)),
            )
            .put("policy_version", JSONObject.NULL)
            .put("payload", payload)
        return event.takeIf { it.toString().toByteArray(Charsets.UTF_8).size <= TechnicalEventContract.MAX_EVENT_BYTES }
    }

    companion object {
        fun newId(): String = UUID.randomUUID().toString().lowercase()
    }
}

/** Een stand van de speler, zoals de meting hem kent. */
enum class PlaybackPhase { Loading, Playing, Paused, Seeking, Ended, Failed }

/**
 * De rekenregels van één kijkbeurt; de tijd komt van buiten.
 *
 *  - `active` is de tijd dat er na het eerste beeld gespeeld wordt, stilstand inbegrepen; pauze, zoeken en laden niet.
 *  - `rebuffer` is bufferen tijdens het spelen, na het eerste beeld.
 *  - Bufferen dat bij het eerste beeld nog liep, hoort bij het starten en is geen hapering.
 */
class PlaybackMeasure {
    var phase = PlaybackPhase.Loading
        private set
    var hasFrame = false
        private set
    var firstFrameMs: Long? = null
        private set
    var activeMs = 0L
        private set
    var rebufferMs = 0L
        private set
    var rebufferCount = 0
        private set
    var seekCount = 0
        private set
    private var buffering = false
    private var startupBuffering = false
    private var lastChangeMs = 0L

    private val stalled: Boolean get() = hasFrame && phase == PlaybackPhase.Playing && buffering && !startupBuffering

    fun advance(to: Long) {
        val delta = (to - lastChangeMs).coerceAtLeast(0)
        lastChangeMs = maxOf(lastChangeMs, to)
        if (!hasFrame || phase != PlaybackPhase.Playing) return
        activeMs += delta
        if (stalled) rebufferMs += delta
    }

    fun update(phase: PlaybackPhase, buffering: Boolean, hasFrame: Boolean, at: Long) {
        advance(at)
        if (phase == PlaybackPhase.Seeking && this.phase != PlaybackPhase.Seeking) seekCount += 1
        val wasStalled = stalled
        val first = hasFrame && !this.hasFrame
        if (first) firstFrameMs = at
        this.phase = phase
        this.buffering = buffering
        this.hasFrame = this.hasFrame || hasFrame
        if (first && buffering) startupBuffering = true
        if (!buffering) startupBuffering = false
        if (stalled && !wasStalled) rebufferCount += 1
    }
}

/** Waarom dezelfde bron opnieuw geopend werd. */
enum class PlaybackRestart { Unexpected, Unknown, ByDesign }

/**
 * Volgt één bron van openen tot loslaten: leest alleen wat de speler al meldt, schrijft een korte regel per toestandswissel en aan het
 * einde één samenvatting. Hij verandert niets aan het afspelen.
 */
class PlaybackEventMeter(
    private val isLive: Boolean,
    private val sourceKind: String,
    private val factory: TechnicalEventFactory,
    private val sink: (JSONObject) -> Unit,
    private val monotonic: () -> Long = { System.nanoTime() / 1_000_000L },
    private val wall: () -> Long = System::currentTimeMillis,
) {
    private val sessionId = TechnicalEventFactory.newId()
    private val traceId = TechnicalEventFactory.newId()
    private val clockId = TechnicalEventFactory.newId()
    private val origin = monotonic()
    private val measure = PlaybackMeasure()
    private var sequence = 0
    private var lastState = "preparing"
    private var opened = false
    private var finished = false
    private var restarts = 0
    private var unexpectedRestarts = 0
    private var unknownRestarts = 0
    private var failure: String? = null

    /** Een bron die heen en weer klapt, vult de wachtrij niet. */
    private var transitionsLeft = 100

    private fun now(): Long = (monotonic() - origin).coerceAtLeast(0)

    /**
     * De speler kreeg de opdracht de bron te openen. Pas vanaf hier hoort zijn stand bij deze bron: daarvoor staat er nog het beeld van
     * de vorige. Elke volgende keer is een herstart, en die wist een eerdere mislukking: de kijker keek daarna verder.
     */
    fun opened(kind: PlaybackRestart = PlaybackRestart.Unexpected) {
        if (finished) return
        if (!opened) {
            opened = true
            return
        }
        failure = null
        measure.update(PlaybackPhase.Loading, buffering = false, hasFrame = false, at = now())
        restarts += 1
        when (kind) {
            PlaybackRestart.Unexpected -> unexpectedRestarts += 1
            PlaybackRestart.Unknown -> unknownRestarts += 1
            PlaybackRestart.ByDesign -> Unit
        }
        val intent = if (kind == PlaybackRestart.ByDesign) "unknown" else "system"
        transition("preparing", "recovery", intent, restarts.coerceAtMost(1_000_000), "none")
    }

    /** Een nieuwe momentopname van de speler. */
    fun observed(
        loaded: Boolean,
        pictureShown: Boolean,
        paused: Boolean,
        buffering: Boolean,
        ended: Boolean,
        failed: Boolean,
        seeking: Boolean,
    ) {
        if (finished || !opened) return
        val phase = when {
            failed -> PlaybackPhase.Failed
            ended -> PlaybackPhase.Ended
            !loaded -> PlaybackPhase.Loading
            seeking && buffering -> PlaybackPhase.Seeking
            paused -> PlaybackPhase.Paused
            else -> PlaybackPhase.Playing
        }
        val waits = buffering && phase == PlaybackPhase.Playing
        measure.update(phase, waits, pictureShown, now())
        val state = when (phase) {
            PlaybackPhase.Loading -> "preparing"
            PlaybackPhase.Playing -> if (waits) "buffering" else "playing"
            PlaybackPhase.Paused -> "paused"
            PlaybackPhase.Seeking -> "seeking"
            PlaybackPhase.Ended -> "ended"
            PlaybackPhase.Failed -> "failed"
        }
        transition(state, "unknown", "unknown", 0, if (phase == PlaybackPhase.Failed) failure ?: "unknown" else "none")
    }

    /** Het beeld kwam niet verder terwijl de speler geen fout gaf. */
    fun stalled(code: String = "timeout") {
        if (!finished) transition("stalled", "network", "system", 0, known(code))
    }

    /** Deze bron deed het niet, met de klasse van de fout. De eerste oorzaak telt; een nieuwe poging wist haar weer. */
    fun failed(code: String) {
        if (!finished && failure == null) failure = known(code)
    }

    /** Sluit af met één samenvatting. Een tweede aanroep doet niets. */
    fun finish() {
        if (finished) return
        finished = true
        val end = now()
        measure.advance(end)
        val started = measure.hasFrame
        val lost = failure
        val (reason, intent, error) = when {
            lost != null -> Triple("error", "system", lost)
            started && measure.phase == PlaybackPhase.Ended -> Triple("ended", "system", "none")
            else -> Triple("user", "user", "none")
        }
        val payload = JSONObject()
            .put("media_kind", if (isLive) "live" else "vod")
            .put("player_route", TechnicalEventContract.ROUTE)
            .put("duration_ms", end)
            .put("startup_ms", measure.firstFrameMs ?: JSONObject.NULL)
            .put("active_playback_ms", if (started) measure.activeMs else 0L)
            .put("rebuffer_ms", if (started) measure.rebufferMs else 0L)
            .put("rebuffer_count", if (started) measure.rebufferCount else 0)
            .put("seek_count", measure.seekCount)
            .put("restart_count", restarts)
            .put("unexpected_restart_count", unexpectedRestarts)
            .put("unknown_restart_count", unknownRestarts)
            .put("start_outcome", if (started) "started" else if (lost != null) "failed" else "cancelled")
            .put("stop_reason", reason)
            .put("stop_intent", intent)
            .put("error_code", error)
            .put("source_kind", sourceKind)
        emit(TechnicalEventContract.PLAYBACK_SUMMARY, payload, end)
    }

    /** Bij een mislukking hoort altijd een oorzaak; "geen fout" is er geen. */
    private fun known(code: String): String = TechnicalEventContract.errorClass(code).takeIf { it != "none" } ?: "unknown"

    private fun transition(to: String, reason: String, intent: String, attempt: Int, error: String) {
        val from = lastState
        if (from == to) return
        lastState = to
        if (transitionsLeft <= 0) return
        transitionsLeft -= 1
        emit(
            TechnicalEventContract.PLAYBACK_TRANSITION,
            JSONObject()
                .put("media_kind", if (isLive) "live" else "vod")
                .put("player_route", TechnicalEventContract.ROUTE)
                .put("from", from)
                .put("to", to)
                .put("reason", reason)
                .put("intent", intent)
                .put("retry_attempt", attempt)
                .put("error_code", error),
            now(),
        )
    }

    private fun emit(type: String, payload: JSONObject, at: Long) {
        val event = factory.event(type, payload, sessionId, traceId, clockId, sequence, at, wall()) ?: return
        sequence += 1
        sink(event)
    }
}

/**
 * Meet één zoekactie van "Selecteer bron": hoe lang het duurde en hoeveel er bruikbaar was. Een server die niet antwoordt geeft hier een
 * lege lijst, dus "mislukt" wordt nooit gemeld: wat niet te onderscheiden is, wordt niet geraden.
 */
class SearchEventMeter(
    private val factory: TechnicalEventFactory,
    private val sink: (JSONObject) -> Unit,
    private val monotonic: () -> Long = { System.nanoTime() / 1_000_000L },
    private val wall: () -> Long = System::currentTimeMillis,
) {
    private val origin = monotonic()
    private var firstResultMs: Long? = null
    private var firstUsableMs: Long? = null
    private var results = 0
    private var usable = 0
    private var finished = false

    private fun now(): Long = (monotonic() - origin).coerceAtLeast(0)

    /** Er is een deel binnen: [found] bronnen in totaal, waarvan [visible] in de lijst staan. */
    fun arrived(found: Int, visible: Int) {
        if (finished) return
        usable = visible.coerceAtLeast(0)
        results = found.coerceAtLeast(usable)
        if (results > 0 && firstResultMs == null) firstResultMs = now()
        if (usable > 0 && firstUsableMs == null) firstUsableMs = now()
    }

    fun finish(cancelled: Boolean = false) {
        if (finished) return
        finished = true
        val duration = now()
        val payload = JSONObject()
            .put("measurement_boundary", "client_visible")
            .put("duration_ms", duration)
            .put("first_result_ms", firstResultMs?.takeIf { results > 0 }?.coerceAtMost(duration) ?: JSONObject.NULL)
            .put("first_usable_result_ms", firstUsableMs?.takeIf { usable > 0 }?.coerceAtMost(duration) ?: JSONObject.NULL)
            .put("result_count", results)
            .put("usable_result_count", usable)
            .put(
                "outcome",
                when {
                    cancelled -> "cancelled"
                    usable > 0 -> "success"
                    results == 0 -> "empty"
                    else -> "unusable"
                },
            )
            .put("error_code", "none")
        val event = factory.event(
            TechnicalEventContract.SEARCH_SUMMARY, payload,
            TechnicalEventFactory.newId(), TechnicalEventFactory.newId(), TechnicalEventFactory.newId(),
            sequence = 0, monotonicMs = duration, nowMs = wall(), backend = "none",
        ) ?: return
        sink(event)
    }
}
