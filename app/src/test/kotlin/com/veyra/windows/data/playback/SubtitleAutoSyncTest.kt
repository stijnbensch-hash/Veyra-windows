package com.veyra.windows.data.playback

import com.veyra.windows.playback.mpv.MpvTrack
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SubtitleAutoSyncTest {
    /** Regels met een onregelmatig ritme, zodat geen andere verschuiving toevallig even goed past. */
    private fun film(seed: Long, until: Double = 900.0): List<SubtitleSpan> {
        val random = java.util.Random(seed)
        val spans = ArrayList<SubtitleSpan>()
        var time = 3.0
        while (time < until) {
            val end = time + 1.5 + random.nextDouble() * 3.0
            spans.add(SubtitleSpan(time, end))
            time = end + 1.5 + random.nextDouble() * 7.0
        }
        return spans
    }

    private fun shifted(spans: List<SubtitleSpan>, seconds: Double) = spans.map { SubtitleSpan(it.start + seconds, it.end + seconds) }

    /** Speelt [reference] af en geeft elke stand die gezet werd, met de plek in de film. */
    private fun play(sync: SubtitleAutoSync, reference: List<SubtitleSpan>, until: Double, start: Double = 0.0): List<Pair<Double, Double>> {
        val changes = ArrayList<Pair<Double, Double>>()
        var current = start
        var position = 0.0
        while (position < until) {
            sync.playing(position)
            reference.filter { it.start <= position && it.start > position - 0.5 }.forEach(sync::heard)
            sync.measure(position, current)?.let { current = it; changes.add(position to it) }
            position += 0.5
        }
        return changes
    }

    @Test
    fun aSmallDifferenceIsPutRightSoon() {
        val reference = film(1)
        val changes = play(SubtitleAutoSync(shifted(reference, -1.2)), reference, until = 300.0)
        assertEquals(1.2, assertNotNull(changes.firstOrNull()).second, 0.11)
        assertEquals(1, changes.size)
    }

    @Test
    fun aBigJumpWaitsForASecondMeasurement() {
        val reference = film(2)
        val changes = play(SubtitleAutoSync(shifted(reference, 14.0)), reference, until = 400.0)
        val (position, offset) = assertNotNull(changes.firstOrNull())
        assertEquals(-14.0, offset, 0.11)
        assertEquals(true, position >= SubtitleAlign.MINIMUM_SECONDS + SubtitleAutoSync.FRESH_MATERIAL)
    }

    @Test
    fun aSubtitleOfSomethingElseIsLeftAlone() {
        assertEquals(emptyList(), play(SubtitleAutoSync(film(3)), film(4), until = 600.0))
    }

    @Test
    fun aSubtitleThatIsRightStaysPut() {
        val reference = film(5)
        assertEquals(emptyList(), play(SubtitleAutoSync(reference), reference, until = 400.0))
    }

    @Test
    fun anotherFrameRateIsNotCuredByShifting() {
        val reference = film(6)
        val drifting = reference.map { SubtitleSpan(it.start * 24 / 25, it.end * 24 / 25) }
        val changes = play(SubtitleAutoSync(drifting), reference, until = 200.0)
        assertEquals(true, changes.all { (_, offset) -> kotlin.math.abs(offset) < 10 })
    }

    @Test
    fun theOutcomeIsRememberedForTheSameReleases() {
        val store = SubtitleSyncStore(Files.createTempDirectory("veyra-sync").resolve("subtitle-sync.json")) { 1L }
        val pair = assertNotNull(SubtitleSyncStore.pair("Serie.S01E01.1080p.WEB.H264-NTb", "Serie.S01E01.720p.HDTV.x264-LOL"))
        val reference = film(7)
        play(SubtitleAutoSync(shifted(reference, -2.0), store, pair), reference, until = 300.0)
        assertEquals(2.0, assertNotNull(SubtitleAutoSync(reference, store, pair).remembered()), 0.11)
        store.forget(pair)
        assertNull(store.prior(pair))
        assertNull(SubtitleSyncStore.pair("Film zonder groep", "Serie-LOL"))
    }

    @Test
    fun theMeasureIsATextTrackFromTheFileItself() {
        val picture = MpvTrack(id = 1, type = "sub", language = "eng", codec = "hdmv_pgs_subtitle")
        val signs = MpvTrack(id = 2, type = "sub", language = "eng", forced = true, codec = "subrip")
        val french = MpvTrack(id = 3, type = "sub", language = "fre", codec = "subrip")
        val english = MpvTrack(id = 4, type = "sub", language = "eng", codec = "subrip")
        val download = MpvTrack(id = 5, type = "sub", language = "nld", external = true, codec = "subrip")
        assertEquals(4, SubtitleAutoSync.referenceTrack(listOf(picture, signs, french, english, download), "en")?.id)
        assertEquals(3, SubtitleAutoSync.referenceTrack(listOf(picture, french, download), "en")?.id)
        assertNull(SubtitleAutoSync.referenceTrack(listOf(picture, signs, download), "en"))
    }

    @Test
    fun theThreeKindsOfFilesAreRead() {
        assertEquals(
            listOf(SubtitleSpan(62.5, 64.0), SubtitleSpan(70.0, 71.0)),
            SubtitleFiles.spans("1\n00:01:02,500 --> 00:01:04,000\nHallo\n\n2\n01:10.0 --> 01:11.0 align:left\nDag"),
        )
        assertEquals(
            listOf(SubtitleSpan(62.5, 64.0)),
            SubtitleFiles.spans("Dialogue: 0,0:01:02.50,0:01:04.00,Default,,0,0,0,,Hallo, dag"),
        )
    }
}
