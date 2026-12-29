package com.veyra.windows.data.diagnostics

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TechnicalMeasurementStoreTest {
    @Test
    fun bewaartEnRuimtOudeMetingenOp() {
        val dir = Files.createTempDirectory("veyra-measurements")
        val file = dir.resolve("measurements.json")
        var now = 1_000_000_000_000L
        val store = TechnicalMeasurementStore(file, maxEntries = 3, retentionDays = 7, now = { now })
        store.record(PlaybackMeasurement(startedAt = now, kind = "film", firstFrameMs = 800))
        now += 1000
        store.record(PlaybackMeasurement(startedAt = now, kind = "serie", firstFrameMs = 1200, rebufferCount = 2))
        assertEquals(2, store.count())

        // Ouder dan de bewaartermijn valt weg uit all().
        now += 8L * 24 * 60 * 60 * 1000
        assertEquals(0, TechnicalMeasurementStore(file, now = { now }).count())

        // Meer dan maxEntries: alleen de laatsten blijven.
        val cappedNow = now
        val capped = TechnicalMeasurementStore(dir.resolve("capped.json"), maxEntries = 3, now = { cappedNow })
        repeat(5) { i -> capped.record(PlaybackMeasurement(startedAt = cappedNow + i, kind = "live")) }
        val stored = TechnicalMeasurementStore(dir.resolve("capped.json"), maxEntries = 3, now = { cappedNow }).all()
        assertEquals(3, stored.size)
        assertEquals(listOf("live", "live", "live"), stored.map { it.kind })
        assertTrue(stored.first().startedAt == cappedNow + 2)

        capped.clear()
        assertEquals(0, TechnicalMeasurementStore(dir.resolve("capped.json"), now = { cappedNow }).count())
    }

    @Test
    fun recorderTeltEersteBeeldEnBufferpauzes() {
        var now = 10_000L
        val recorder = PlaybackMeasurementRecorder(kind = "film", startedAt = now, clock = { now })
        // Eerste laden buffert nog: dat is geen bufferpauze.
        recorder.onSnapshot(loaded = false, buffering = true, positionSeconds = 0.0, durationSeconds = 0.0)
        now += 2_000
        recorder.onSnapshot(loaded = true, buffering = false, positionSeconds = 0.0, durationSeconds = 3600.0)
        now += 5_000
        recorder.onSnapshot(loaded = true, buffering = true, positionSeconds = 5.0, durationSeconds = 3600.0)
        now += 1_500
        recorder.onSnapshot(loaded = true, buffering = false, positionSeconds = 5.0, durationSeconds = 3600.0)
        now += 10_000
        recorder.noteEnd("stopped")
        val measurement = recorder.finish()
        assertEquals(2_000L, measurement.firstFrameMs)
        assertEquals(1, measurement.rebufferCount)
        assertEquals(1_500L, measurement.rebufferMs)
        assertEquals(16.5, measurement.watchedSeconds, 1e-6)
        assertEquals(3600.0, measurement.durationSeconds, 1e-6)
        assertEquals("Gestopt", measurement.endLabel)
        assertNotNull(measurement.kindLabel)

        // Nooit geladen: geen eerste beeld.
        val failed = PlaybackMeasurementRecorder("serie", 0L, clock = { 500L })
        failed.noteEnd("error")
        assertNull(failed.finish().firstFrameMs)
        assertEquals(0, failed.finish().rebufferCount)
    }

    @Test
    fun samenvattingEnLabels() {
        val entries = listOf(
            PlaybackMeasurement(startedAt = 1, kind = "film", firstFrameMs = 1000, rebufferCount = 1),
            PlaybackMeasurement(startedAt = 2, kind = "live", firstFrameMs = 3000, rebufferCount = 0),
        )
        val store = TechnicalMeasurementStore(Files.createTempDirectory("v").resolve("m.json"))
        val text = store.summary(entries)
        assertTrue(text.contains("2 metingen"))
        assertTrue(text.contains("2.0 s tot eerste beeld"))
        assertTrue(text.contains("1 bufferpauze"))
        assertEquals("Nog geen metingen.", store.summary(emptyList()))
        assertEquals("Live tv", entries[1].kindLabel)
        assertEquals("Uitgekeken", entries[0].copy(endReason = "eof").endLabel)
    }
}
