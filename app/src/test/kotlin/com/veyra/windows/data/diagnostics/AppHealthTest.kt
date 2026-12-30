package com.veyra.windows.data.diagnostics

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The rules that decide whether a submission is accepted live in `AppHealth` and are checked here
// without a window, a network or a clock -- the same checks Apple's `VeyraAppHealthLogic` and
// Google TV's `AppHealthTest` pass.
//
// Two of these are the reason the file exists at all: a measurement outside the server's range is
// clamped instead of costing the whole minute, and a line carrying an address or a secret does not
// leave at all.

class AppHealthTest {
    private val now = 1_764_345_600_000L // 2025-11-28T16:00:00Z, a fixed clock so a stamp can be compared

    @Test
    fun aCleanBatchBecomesTheShapeTheServerReads() {
        val batch = AppHealthBatch(
            id = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e"),
            samples = listOf(AppHealthSample(at = now, launchMs = 900, frames = 6_000, droppedFrames = 20, memoryMB = 210)),
            lines = listOf(AppHealthLine(at = now, level = "warn", area = "player", text = "het beeld stond stil")),
        )
        val body = AppHealth.body(batch, "windows", "0.1409.0", now)!!
        assertTrue(body.contains("\"contract\":\"app-health/3\""))
        assertTrue(body.contains("\"submission\":\"0f8fad5b-d9cb-469f-a165-70867728950e\""))
        assertTrue(body.contains("\"platform\":\"windows\""))
        assertTrue(body.contains("\"version\":\"0.1409.0\""))
        assertTrue(body.contains("\"launchMs\":900"))
        assertTrue(body.contains("\"frames\":6000"))
        assertTrue(body.contains("\"area\":\"player\""))
        assertTrue(body.contains("\"at\":\"2025-11-28T16:00:00Z\""))
    }

    @Test
    fun aMeasurementOutsideTheRangeIsClampedAndNotDropped() {
        val batch = AppHealthBatch(
            samples = listOf(
                AppHealthSample(
                    at = now,
                    launchMs = 90_000,
                    hangs = listOf(0, 450, 70_000) + List(19) { 600 },
                    frames = -5,
                    droppedFrames = 9_999,
                    memoryMB = 99_999,
                ),
            ),
        )
        val body = AppHealth.body(batch, "windows", "0.1409.0", now)!!
        assertTrue(body.contains("\"launchMs\":60000"))
        assertTrue(body.contains("\"frames\":0"))
        assertTrue(body.contains("\"droppedFrames\":0"))
        assertTrue(body.contains("\"memoryMB\":16384"))
        assertTrue(body.contains("\"hangs\":[450,")) // 0 and 70 000 are filtered, and at most twenty stay
        assertEquals(20, Regex("\"hangs\":\\[([^]]*)]").find(body)!!.groupValues[1].split(",").size)
    }

    @Test
    fun aLineWithAnAddressOrASecretDoesNotLeave() {
        assertNull(AppHealth.text("de speler opende http://192.168.1.4:8096/stream?x=1 niet"))
        assertNull(AppHealth.text("rtsp://example.local/live/1 speelt niet"))
        assertNull(AppHealth.text("aanmelden met token=abc123def mislukte"))
        assertNull(AppHealth.text("Bearer eyJhbGciOiJIUzI1NiJ9.abc.def werd geweigerd"))
        assertNull(AppHealth.text("het bestand Film.2024.1080p.mkv opende niet"))
    }

    @Test
    fun aTitleBetweenQuotesGoesOutButTheLineStays() {
        val line = AppHealth.line("error", "player", "de bron \"Daft Punk - One More Time\" opende niet")!!
        assertTrue(!line.text.contains("Daft Punk"))
        assertTrue(line.text.contains("opende niet"))
        assertTrue(line.text.contains("…"))
    }

    @Test
    fun aLongLineIsCutOnACharacterAndEndsWithAnEllipsis() {
        val long = "é".repeat(500)
        val text = AppHealth.text(long)!!
        assertTrue(text.endsWith("…"))
        assertTrue(text.toByteArray(Charsets.UTF_8).size <= AppHealth.maxLineBytes)
        assertTrue(text.dropLast(1).all { it == 'é' }) // no half character at the cut
    }

    @Test
    fun theVersionKeepsWhatTheRegisterWritesAndRefusesTheRest() {
        assertEquals("0.1409.0", AppHealth.version("0.1409.0"))
        assertEquals("0.0.0", AppHealth.version("0.1409/57"))
        assertEquals("0.0.0", AppHealth.version(""))
        assertEquals("0.0.0", AppHealth.version("x".repeat(33)))
    }

    @Test
    fun areaAndLevelAreWordsFromTheClosedList() {
        assertEquals("player", AppHealth.area("Player"))
        assertEquals("spelervasting", AppHealth.area("speler!vast/ing"))
        assertEquals("app", AppHealth.area("!!!"))
        assertEquals("warn", AppHealth.level("WARN"))
        assertEquals("info", AppHealth.level("dringend"))
    }

    @Test
    fun aStallIsOnlyAHangWhileTheAppIsOnScreenAndInsideTheThresholds() {
        assertEquals(300, AppHealth.hang(300, true))
        assertNull(AppHealth.hang(100, true))
        assertNull(AppHealth.hang(300, false))
        assertNull(AppHealth.hang(11_000, true))
    }

    @Test
    fun aStartThatBeganLateIsNoStartTimeAtAll() {
        assertEquals(900, AppHealth.launch(900))
        assertEquals(9_999, AppHealth.launch(9_999))
        assertEquals(0, AppHealth.launch(0))
        assertEquals(0, AppHealth.launch(10_001))
        assertEquals(0, AppHealth.launch(3_600_000))
    }

    @Test
    fun aStutterIsMeasuredBetweenAFrameAndAHang() {
        assertEquals(80, AppHealth.hitch(80, true))
        assertNull(AppHealth.hitch(40, true))
        assertNull(AppHealth.hitch(80, false))
        val body = AppHealth.body(
            AppHealthBatch(
                samples = listOf(
                    AppHealthSample(
                        at = now,
                        frames = 3_000,
                        worstFrameMs = 180,
                        hitches = listOf(80, 0, 180, 99_999),
                    ),
                ),
            ),
            "windows",
            "0.1409.0",
            now,
        )!!
        assertTrue(body.contains("\"worstFrameMs\":180"))
        assertTrue(body.contains("\"hitches\":[80,180]"))
    }

    @Test
    fun framesAreCountedAgainstTheRhythmOfTheScreenItself() {
        val step = 16_666_667L
        val steady = AppHealth.frameRun(List(61) { it * step })!!
        assertEquals(AppHealth.FrameRun(frames = 60, dropped = 0, worstMs = 16, hitches = emptyList()), steady)
        // One frame of six steps: five were skipped and the viewer saw a shock of a tenth of a second.
        val stamps = List(31) { it * step } + List(30) { (36 + it) * step }
        val shaken = AppHealth.frameRun(stamps)!!
        assertEquals(5, shaken.dropped)
        assertEquals(listOf(100), shaken.hitches)
        // A 144 Hz screen is not a screen that is too fast, and a few frames say nothing.
        assertEquals(0, AppHealth.frameRun(List(61) { it * 6_944_444L })!!.dropped)
        assertNull(AppHealth.frameRun(List(5) { it * step }))
    }

    @Test
    fun theSameLineTwiceIsOneLineWithACount() {
        val lines = List(5) { AppHealthLine(at = now, level = "error", area = "player", text = "de speler stopte") } +
            listOf(AppHealthLine(at = now, level = "info", area = "player", text = "weer opgebouwd"))
        val merged = AppHealth.collapsed(lines)
        assertEquals(2, merged.size)
        assertEquals(5, merged[0].repeatCount)
        assertEquals(1, merged[1].repeatCount)
        val body = AppHealth.body(
            AppHealthBatch(samples = listOf(AppHealthSample(at = now, frames = 1)), lines = merged),
            "windows",
            "0.1409.0",
            now,
        )!!
        assertTrue(body.contains("\"repeat\":5"))
        // One is the default and is not written out: it would only make every line bigger.
        assertEquals(1, Regex("\"repeat\":").findAll(body).count())
    }

    @Test
    fun whatDidNotFitIsCountedAndNotSilentlyMissing() {
        val body = AppHealth.body(
            AppHealthBatch(
                samples = listOf(AppHealthSample(at = now, frames = 1)),
                lines = listOf(AppHealthLine(at = now, level = "info", area = "app", text = "regel")),
                logDropped = 420,
            ),
            "windows",
            "0.1409.0",
            now,
        )!!
        assertTrue(body.contains("\"logDropped\":420"))
    }

    @Test
    fun theAnswerIsReadAsTheServerMeansIt() {
        assertTrue(AppHealth.classify(201, "{}", null) is AppHealth.Outcome.Accepted)
        assertEquals("bad_sample", (AppHealth.classify(422, "{\"error\":\"bad_sample\"}", null) as AppHealth.Outcome.Rejected).refusal)
        assertTrue(AppHealth.classify(400, "", null) is AppHealth.Outcome.Malformed)
        assertTrue(AppHealth.classify(401, "", null) is AppHealth.Outcome.Unauthorized)
        assertTrue(AppHealth.classify(404, "", null) is AppHealth.Outcome.Unsupported)
        assertEquals(3600L, (AppHealth.classify(429, "", 9_999) as AppHealth.Outcome.RetryAfter).seconds)
        assertTrue(AppHealth.classify(500, "", null) is AppHealth.Outcome.Unavailable)
    }

    @Test
    fun anUnknownPlatformWordOrAnEmptyBatchSendsNothing() {
        val batch = AppHealthBatch(samples = listOf(AppHealthSample(at = now, frames = 1)))
        assertNull(AppHealth.body(batch, "webos", "1.0.0", now))
        assertNull(AppHealth.body(AppHealthBatch(), "windows", "1.0.0", now))
        assertEquals("apple", AppHealth.platformFor("tvos"))
        assertEquals("google", AppHealth.platformFor("androidtv"))
        assertEquals("tizen", AppHealth.platformFor("samsung"))
        assertEquals("windows", AppHealth.platformFor("windows"))
    }
}
