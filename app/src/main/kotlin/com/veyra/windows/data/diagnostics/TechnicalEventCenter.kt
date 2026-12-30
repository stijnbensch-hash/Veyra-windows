package com.veyra.windows.data.diagnostics

import com.veyra.windows.data.kronix.KronixHealthReply
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.nio.file.Files
import java.nio.file.Path

/**
 * Bewaart de gebeurtenissen van afspelen en zoeken en brengt ze naar Cortex (Apple: `VeyraTechnicalEventBuffer`; Google TV:
 * `TechnicalEvents`, `TechnicalEventQueue`). Alles staat in `technische-gebeurtenissen.json` op deze pc: hoogstens vijfhonderd stuks,
 * één megabyte en zeven dagen.
 *
 *  - Alleen met "Metingen delen" aan en met een Kronix-koppeling. Wie de schakelaar uitzet, wist de wachtrij en meldt zich af.
 *  - De tenant komt van de server, uit het antwoord op de aanmelding; ook wat al wachtte krijgt die waarde pas bij het versturen.
 *  - Afspelen en zoeken wachten nooit op deze code: een storing laat alles staan voor de volgende ronde.
 */
object TechnicalEventCenter {
    private const val CAPACITY = 500
    private const val MAX_BYTES = 1024 * 1024
    private const val RETENTION_MS = 7L * 24 * 60 * 60 * 1000
    private const val UNSUPPORTED_WAIT_MS = 6L * 60 * 60 * 1000

    private class Entry(val at: Long, val data: String) {
        val bytes = data.toByteArray(Charsets.UTF_8).size
    }

    private var file: Path? = null
    private var enabled = false
    private var appVersion = ""
    private var installation = ""
    private var device = ""
    private var tenant: String? = null

    /** De kijker zette het delen uit; de afmelding wordt herhaald tot ze aankomt. */
    private var withdrawing = false
    private val entries = ArrayDeque<Entry>()
    private var waitUntil = 0L
    private var failures = 0

    @Synchronized
    fun configure(register: Path, on: Boolean, version: String) {
        if (file != register) {
            file = register
            load(register)
        }
        appVersion = version
        enabled = on
        if (on) {
            withdrawing = false
        } else {
            entries.clear()
            if (tenant != null) withdrawing = true
        }
        waitUntil = 0
        if (on || withdrawing || Files.exists(register)) save()
    }

    /** Begint een kijkbeurt van één bron; `null` als er niet gemeten wordt. */
    @Synchronized
    fun beginPlayback(isLive: Boolean, sourceKind: String): PlaybackEventMeter? =
        if (enabled) PlaybackEventMeter(isLive, sourceKind, factory(), ::append) else null

    @Synchronized
    fun beginSearch(): SearchEventMeter? = if (enabled) SearchEventMeter(factory(), ::append) else null

    @Synchronized
    fun waiting(): Int = entries.size

    // Tot de aanmelding is dit een los nummer; bij het versturen komt het nummer van de server ervoor in de plaats.
    private fun factory() = TechnicalEventFactory(tenant ?: installation, installation, device, appVersion)

    @Synchronized
    private fun append(event: JSONObject) {
        if (!enabled) return
        entries += Entry(System.currentTimeMillis(), event.toString())
        prune()
        // De regels ertussen gaan mee met de samenvatting die erna komt, of met de volgende verzendronde.
        if (event.optString("type") != TechnicalEventContract.PLAYBACK_TRANSITION) save()
    }

    private fun prune() {
        val oldest = System.currentTimeMillis() - RETENTION_MS
        while (entries.isNotEmpty() && entries.first().at < oldest) entries.removeFirst()
        var bytes = entries.sumOf { it.bytes }
        while (entries.size > CAPACITY || bytes > MAX_BYTES) bytes -= entries.removeFirst().bytes
    }

    /** Eén ronde: een openstaande afmelding, anders zo nodig aanmelden en één batch. */
    suspend fun submitIfDue(push: suspend (path: String, body: String, platform: String, method: String) -> KronixHealthReply?) {
        if (withdrawing) {
            val reply = send(push, TechnicalEventContract.ENROLL_PATH, enrollment(consent = false), "DELETE") ?: return
            // Ook een server die dit toestel niet (meer) kent, heeft niets meer om in te trekken.
            if (reply.status in 200..299 || reply.status in 400..499 && reply.status !in setOf(401, 429)) signedOff()
            return
        }
        if (!enabled || System.currentTimeMillis() < waitUntil || waiting() == 0) return
        val known = tenant ?: enroll(push) ?: return
        val batch = batch(known) ?: return
        val reply = send(push, TechnicalEventContract.EVENTS_PATH, batch.body, "POST") ?: return
        val code = codeOf(reply.body)
        when {
            reply.status in 200..299 -> settle(batch.entries, wait = 0)
            reply.status == 401 -> pause(5_000)
            // Een ander account, of een server die deze aanmelding niet meer kent: opnieuw aanmelden, niets weggooien.
            reply.status == 403 -> {
                forgetTenant()
                pause(60_000)
            }
            code == "unsupported_version" || reply.status in setOf(404, 405, 501) -> {
                forgetTenant()
                pause(UNSUPPORTED_WAIT_MS)
            }
            reply.status == 429 -> pause((reply.retryAfterSeconds ?: 30L).coerceIn(1L, 3600L) * 1000L)
            reply.status in 400..499 -> {
                // Nooit aangenomen: blijft dit staan, dan loopt elke volgende ronde erop vast.
                settle(batch.entries, wait = 1_000)
                AppHealthLog.warn("gebeurtenissen geweigerd: ${reply.status} ${code.take(40)}", "metingen")
            }
            else -> pause(backoff())
        }
    }

    private suspend fun enroll(push: suspend (String, String, String, String) -> KronixHealthReply?): String? {
        val reply = send(push, TechnicalEventContract.ENROLL_PATH, enrollment(consent = true), "POST") ?: return null
        if (reply.status !in 200..299) {
            pause(
                when (reply.status) {
                    401 -> 5_000L
                    429 -> (reply.retryAfterSeconds ?: 30L).coerceIn(1L, 3600L) * 1000L
                    // Een server van voor Windows weigert het platform. Dat is geen storing; later nog eens vragen is genoeg.
                    in 400..499, 501 -> UNSUPPORTED_WAIT_MS
                    else -> backoff()
                },
            )
            return null
        }
        val answer = runCatching { JSONObject(reply.body) }.getOrNull()
        val given = answer?.optString("tenant_id")?.lowercase()?.takeIf { uuid.matches(it) }
        val versions = answer?.optJSONArray("contract_versions")?.let { list -> (0 until list.length()).map { list.optString(it) } }.orEmpty()
        if (given == null || TechnicalEventContract.VERSION !in versions) {
            pause(UNSUPPORTED_WAIT_MS)
            return null
        }
        synchronized(this) {
            if (!enabled) return null
            tenant = given
            save()
        }
        return given
    }

    private suspend fun send(
        push: suspend (String, String, String, String) -> KronixHealthReply?,
        path: String,
        body: String,
        method: String,
    ): KronixHealthReply? = try {
        push(path, body, TechnicalEventContract.PLATFORM, method)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        KronixHealthReply(0)
    }

    @Synchronized
    private fun enrollment(consent: Boolean): String {
        val body = JSONObject()
            .put("enroll_version", TechnicalEventContract.ENROLL_VERSION)
            .put("component", TechnicalEventContract.COMPONENT)
            .put("installation_id", installation)
            .put("device_id", device)
            .put("platform", TechnicalEventContract.PLATFORM)
            .put("app_version", TechnicalEventContract.versionLabel(appVersion))
            .put("contract_versions", JSONArray(listOf(TechnicalEventContract.VERSION)))
            .put("capabilities", JSONArray(TechnicalEventContract.capabilities))
        if (consent) {
            body.put(
                "consent",
                JSONObject()
                    .put("purpose", TechnicalEventContract.CONSENT_PURPOSE)
                    .put("state", "granted")
                    .put("version", TechnicalEventContract.CONSENT_TEXT_VERSION),
            )
        }
        return body.toString()
    }

    private class Batch(val body: String, val entries: List<Entry>)

    /** De oudste gebeurtenissen die samen in één verzending passen, met de tenant van de server. */
    @Synchronized
    private fun batch(tenant: String): Batch? {
        prune()
        val events = JSONArray()
        val taken = ArrayList<Entry>()
        var bytes = 0
        for (entry in entries) {
            if (taken.size >= TechnicalEventContract.MAX_BATCH_EVENTS || bytes + entry.bytes > TechnicalEventContract.MAX_BATCH_BYTES) break
            taken += entry
            val event = runCatching { JSONObject(entry.data) }.getOrNull() ?: continue
            events.put(event.put("tenant_id", tenant))
            bytes += entry.bytes
        }
        if (events.length() == 0) return null
        return Batch(JSONObject().put("contract_version", TechnicalEventContract.VERSION).put("events", events).toString(), taken)
    }

    @Synchronized
    private fun settle(sent: List<Entry>, wait: Long) {
        entries.removeAll(sent.toSet())
        failures = 0
        waitUntil = System.currentTimeMillis() + wait
        save()
    }

    @Synchronized
    private fun pause(milliseconds: Long) {
        waitUntil = System.currentTimeMillis() + milliseconds
        save()
    }

    /** Een halve minuut, een minuut, twee, vijf, een kwartier en daarna elk uur. */
    private fun backoff(): Long {
        failures += 1
        return listOf(30L, 60L, 120L, 300L, 900L).getOrElse(failures - 1) { 3600L } * 1000L
    }

    @Synchronized
    private fun forgetTenant() {
        tenant = null
        save()
    }

    @Synchronized
    private fun signedOff() {
        withdrawing = false
        tenant = null
        save()
    }

    private fun codeOf(body: String): String = runCatching { JSONObject(body).optString("code") }.getOrDefault("")

    private val uuid = Regex("""[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}""")

    private fun load(from: Path) {
        entries.clear()
        val saved = runCatching { JSONObject(Files.readString(from)) }.getOrNull() ?: JSONObject()
        fun id(name: String): String? = saved.optString(name).takeIf { uuid.matches(it) }
        installation = id("installation") ?: TechnicalEventFactory.newId()
        device = id("device") ?: TechnicalEventFactory.newId()
        tenant = id("tenant")
        withdrawing = saved.optBoolean("withdrawing")
        val list = saved.optJSONArray("events") ?: JSONArray()
        for (index in 0 until list.length()) {
            val item = list.optJSONObject(index) ?: continue
            val event = item.optJSONObject("event") ?: continue
            entries += Entry(item.optLong("at"), event.toString())
        }
        prune()
    }

    private fun save() {
        val to = file ?: return
        val list = JSONArray()
        entries.forEach { entry -> runCatching { list.put(JSONObject().put("at", entry.at).put("event", JSONObject(entry.data))) } }
        val saved = JSONObject()
            .put("installation", installation)
            .put("device", device)
            .put("withdrawing", withdrawing)
            .put("events", list)
        tenant?.let { saved.put("tenant", it) }
        runCatching {
            to.parent?.let { Files.createDirectories(it) }
            Files.writeString(to, saved.toString())
        }
    }
}
