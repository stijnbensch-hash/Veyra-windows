package com.veyra.windows.data.diagnostics

import com.veyra.windows.data.kronix.KronixHealthReply
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TechnicalEventsTest {
    private val id = "0a1b2c3d-0000-4000-8000-000000000001"
    private val factory = TechnicalEventFactory(id, id, id, "0.4")
    private val events = ArrayList<JSONObject>()
    private var clock = 1_000L

    private fun meter() = PlaybackEventMeter(isLive = false, sourceKind = "usenet", factory = factory, sink = { events += it }, monotonic = { clock }, wall = { 0L })

    private fun PlaybackEventMeter.at(
        time: Long,
        loaded: Boolean = true,
        picture: Boolean = true,
        paused: Boolean = false,
        buffering: Boolean = false,
        ended: Boolean = false,
        failed: Boolean = false,
        seeking: Boolean = false,
    ) {
        clock = 1_000L + time
        observed(loaded, picture, paused, buffering, ended, failed, seeking)
    }

    private fun summary(): JSONObject = events.last { it.getString("type") == TechnicalEventContract.PLAYBACK_SUMMARY }.getJSONObject("payload")

    @Test
    fun aViewingCountsItsStartItsPlayingTimeAndItsHiccups() {
        val meter = meter()
        meter.at(0) // Nog het beeld van de vorige bron: telt niet.
        meter.opened()
        meter.at(100, loaded = false, picture = false)
        meter.at(2_000)
        meter.at(10_000, buffering = true)
        meter.at(13_000)
        meter.at(20_000, buffering = true, seeking = true)
        meter.at(21_000)
        clock = 1_000L + 31_000
        meter.finish()
        meter.finish()

        val payload = summary()
        assertEquals(1, events.count { it.getString("type") == TechnicalEventContract.PLAYBACK_SUMMARY })
        assertEquals(2_000, payload.getLong("startup_ms"))
        assertEquals(28_000, payload.getLong("active_playback_ms"))
        assertEquals(3_000, payload.getLong("rebuffer_ms"))
        assertEquals(1, payload.getInt("rebuffer_count"))
        assertEquals(1, payload.getInt("seek_count"))
        assertEquals("started", payload.getString("start_outcome"))
        assertEquals("user", payload.getString("stop_reason"))
        assertEquals("none", payload.getString("error_code"))
        // De ontvanger eist dat start en afspelen samen niet langer duren dan de hele beurt.
        assertTrue(payload.getLong("startup_ms") + payload.getLong("active_playback_ms") <= payload.getLong("duration_ms"))
        val states = events.filter { it.getString("type") == TechnicalEventContract.PLAYBACK_TRANSITION }.map { it.getJSONObject("payload").getString("to") }
        assertEquals(listOf("playing", "buffering", "playing", "seeking", "playing"), states)
        assertEquals(events.indices.toList(), events.map { it.getJSONObject("correlation").getInt("sequence") })
    }

    @Test
    fun aSourceThatNeverPlayedHasAReasonAndNoStartingTime() {
        val meter = meter()
        meter.opened()
        meter.failed(TechnicalEventContract.mpvErrorClass(-13, "https: HTTP error 403 Forbidden"))
        meter.at(900, loaded = false, picture = false, failed = true)
        meter.finish()
        val payload = summary()
        assertTrue(payload.isNull("startup_ms"))
        assertEquals("failed", payload.getString("start_outcome"))
        assertEquals("error", payload.getString("stop_reason"))
        assertEquals("http_auth", payload.getString("error_code"))
    }

    @Test
    fun aRetryThatWorkedIsNotAFailure() {
        val meter = meter()
        meter.opened()
        meter.failed("network")
        meter.at(500, loaded = false, picture = false, failed = true)
        meter.opened(PlaybackRestart.Unknown)
        meter.at(900, loaded = false, picture = false)
        meter.at(1_500)
        meter.at(9_000, ended = true)
        meter.finish()
        val payload = summary()
        assertEquals("ended", payload.getString("stop_reason"))
        assertEquals("system", payload.getString("stop_intent"))
        assertEquals(1, payload.getInt("restart_count"))
        assertEquals(1, payload.getInt("unknown_restart_count"))
        assertEquals("none", payload.getString("error_code"))
    }

    @Test
    fun aSearchTellsWhenTheFirstUsableSourceCame() {
        val search = SearchEventMeter(factory, { events += it }, monotonic = { clock }, wall = { 0L })
        clock += 300
        search.arrived(found = 0, visible = 0)
        clock += 700
        search.arrived(found = 4, visible = 0)
        clock += 1_000
        search.arrived(found = 9, visible = 5)
        clock += 500
        search.finish()
        val event = events.single()
        val payload = event.getJSONObject("payload")
        assertEquals("none", event.getJSONObject("producer").getString("player_backend"))
        assertEquals(1_000, payload.getLong("first_result_ms"))
        assertEquals(2_000, payload.getLong("first_usable_result_ms"))
        assertEquals(2_500, payload.getLong("duration_ms"))
        assertEquals("success", payload.getString("outcome"))
    }

    @Test
    fun theKindOfSourceIsNeverGuessed() {
        assertEquals("live", TechnicalEventContract.sourceKind(isLive = true, isIptv = true, group = null, hasServer = true))
        assertEquals("iptv", TechnicalEventContract.sourceKind(isLive = false, isIptv = true, group = null, hasServer = true))
        assertEquals("media_server", TechnicalEventContract.sourceKind(isLive = false, isIptv = false, group = null, hasServer = true))
        assertEquals("unknown", TechnicalEventContract.sourceKind(isLive = false, isIptv = false, group = null, hasServer = false))
        assertEquals("unknown", TechnicalEventContract.errorClass("een eigen woord"))
        assertEquals("0.4.0", TechnicalEventContract.versionLabel("0.4"))
    }

    @Test
    fun eventsWaitForAServerThatKnowsWindowsAndLeaveWithItsTenant() = runBlocking {
        val file = Files.createTempDirectory("veyra-events").resolve("events.json")
        val tenant = "0a1b2c3d-0000-4000-8000-0000000000ff"
        val sent = ArrayList<Pair<String, JSONObject>>()
        var versions = """["1.0.0","1.4.0"]"""
        val push: suspend (String, String, String, String) -> KronixHealthReply? = { path, body, _, method ->
            sent += "$method $path" to JSONObject(body)
            if (path == TechnicalEventContract.ENROLL_PATH) {
                KronixHealthReply(200, """{"tenant_id":"$tenant","contract_versions":$versions}""")
            } else {
                KronixHealthReply(200, """{"accepted":1}""")
            }
        }
        TechnicalEventCenter.configure(file, on = true, version = "0.4.0")
        assertNotNull(TechnicalEventCenter.beginSearch()).finish()
        TechnicalEventCenter.submitIfDue(push)
        assertEquals(1, TechnicalEventCenter.waiting())
        assertEquals(1, sent.size)

        versions = """["1.4.0","1.5.0"]"""
        TechnicalEventCenter.configure(file, on = true, version = "0.4.0")
        TechnicalEventCenter.submitIfDue(push)
        assertEquals(0, TechnicalEventCenter.waiting())
        val batch = sent.last().second
        assertEquals("1.5.0", batch.getString("contract_version"))
        assertEquals(tenant, batch.getJSONArray("events").getJSONObject(0).getString("tenant_id"))

        // Uitzetten wist wat wachtte en meldt dit toestel af, zonder toestemming mee te sturen.
        assertNotNull(TechnicalEventCenter.beginSearch()).finish()
        TechnicalEventCenter.configure(file, on = false, version = "0.4.0")
        assertEquals(0, TechnicalEventCenter.waiting())
        assertNull(TechnicalEventCenter.beginSearch())
        TechnicalEventCenter.submitIfDue(push)
        assertEquals("DELETE ${TechnicalEventContract.ENROLL_PATH}", sent.last().first)
        assertTrue(!sent.last().second.has("consent"))
        val calls = sent.size
        TechnicalEventCenter.submitIfDue(push)
        assertEquals(calls, sent.size)
    }
}
