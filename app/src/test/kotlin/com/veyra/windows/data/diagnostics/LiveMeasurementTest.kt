package com.veyra.windows.data.diagnostics

import com.veyra.windows.data.playback.LiveRefusal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveMeasurementTest {
    private fun record(marks: LiveMarks, at: Long = 1L) = LiveRecord.of(LiveMeasurement.measure(marks), "windows", at)

    private val opened = LiveMarks(
        kind = LiveSessionKind.Channel,
        choiceKnown = true,
        playRequestedAt = 400,
        firstFrameAt = 2_400,
        guideLoadMs = 900,
        guideChannels = 200,
        guideWithEpg = 150,
    )

    @Test
    fun theViewerWaitsFromTheChoiceAndThePlayerFromTheRequest() {
        val measured = LiveMeasurement.measure(opened)
        assertEquals(2_400, measured.zapMs)
        assertEquals(400, measured.beforePlayMs)
        assertEquals(2_000, measured.startupMs)
        assertEquals(0.75, measured.guideCoverage)
    }

    @Test
    fun withoutAPictureThereIsNoZapTimeButThereIsAReason() {
        val failed = record(
            LiveMarks(LiveSessionKind.Channel, choiceKnown = true, playRequestedAt = 100, failureClass = LiveFailureClass.SourceDead),
        )
        assertNull(failed.zapMs)
        assertEquals(LiveFailureClass.SourceDead, failed.failure)
        // Kwam er wel beeld, dan telt een eerdere weigering niet als mislukte start.
        assertEquals(LiveFailureClass.None, record(opened.copy(failureClass = LiveFailureClass.SourceDead)).failure)
    }

    @Test
    fun askingTheSameSourceAgainIsNoRecovery() {
        val again = opened.copy(fallbackKind = LiveFallbackKind.SameChannel, fallbackFirstFrameAt = 5_000)
        assertEquals(false, record(again).fallbackRecovered)
        assertEquals(true, record(again.copy(fallbackKind = LiveFallbackKind.OtherProvider)).fallbackRecovered)
    }

    @Test
    fun theSubmissionSaysWindowsAndOnlyNumbers() {
        val records = listOf(record(opened, 1), record(opened.copy(firstFrameAt = 1_400), 2))
        val send = assertIs<LiveUpload.Plan.Send>(LiveUpload.payload(records, LiveMeasurementCenter.PLATFORM))
        assertTrue(send.body.contains("\"platform\":\"windows\""))
        assertTrue(send.body.contains("{\"name\":\"zap_ms_median\",\"value\":1900}"))
        assertTrue(send.body.contains("{\"name\":\"no_frame\",\"value\":0}"))
        // Dezelfde kijkbeurten geven hetzelfde nummer, ook in een andere volgorde.
        assertEquals(send.batch, assertIs<LiveUpload.Plan.Send>(LiveUpload.payload(records.reversed(), "windows")).batch)
        assertEquals(LiveUpload.Skip.Empty, assertIs<LiveUpload.Plan.Skipped>(LiveUpload.payload(emptyList(), "windows")).skip)
    }

    @Test
    fun aRefusalBecomesTheWordOfTheHub() {
        assertEquals("channel_missing", LiveRefusal.Status(404).outcomeWord(archive = false))
        assertEquals("archive_missing", LiveRefusal.Status(404).outcomeWord(archive = true))
        assertEquals("provider_auth", LiveRefusal.Status(403).outcomeWord(archive = false))
        assertEquals("provider_throttled", LiveRefusal.Status(458).outcomeWord(archive = false))
        assertEquals("provider_unreachable", LiveRefusal.Status(502).outcomeWord(archive = false))
        assertEquals("archive_refused", LiveRefusal.Text.outcomeWord(archive = true))
        assertEquals("provider_throttled", LiveRefusal.Empty.outcomeWord(archive = false))
    }
}
