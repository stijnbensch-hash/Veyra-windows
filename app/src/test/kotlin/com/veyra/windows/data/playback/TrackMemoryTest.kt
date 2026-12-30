package com.veyra.windows.data.playback

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackMemoryTest {
    private val fullSettings = PlaybackSettings().copy(
        subtitleMode = SubtitleMode.Full,
        subtitleLanguage = PlaybackLanguage.English,
        subtitleFallback = PlaybackLanguage.French,
    )

    @Test
    fun rememberedAudioGoesForAnEpisodeAndInheritsFromTheSeries() {
        val dir = Files.createTempDirectory("veyra-track-memory")
        var clock = 1_000L
        val store = TrackMemoryStore(dir.resolve("track-memory.json")) { clock }
        store.rememberAudio("tmdb:tv:100:1:2", "jpn")
        assertEquals("ja", store.audioLanguage("tmdb:tv:100:1:2"))
        assertEquals("ja", store.audioLanguage("tmdb:tv:100:2:1"))
        assertNull(store.audioLanguage("tmdb:movie:100"))

        // Een nieuwe store-instance leest hetzelfde bestand terug.
        clock = 2_000L
        val reopened = TrackMemoryStore(dir.resolve("track-memory.json")) { clock }
        assertEquals("ja", reopened.audioLanguage("tmdb:tv:100:3:1"))

        val tracks = listOf(
            TrackDescriptor("eng", isDefault = true),
            TrackDescriptor("jpn"),
        )
        assertEquals(
            1,
            PlaybackLanguages.audioTrackIndex(
                tracks,
                PlaybackSettings().copy(audioLanguage = PlaybackLanguage.English),
                rememberedLanguage = reopened.audioLanguage("tmdb:tv:100:3:1"),
            ),
        )
    }

    @Test
    fun rememberedSubtitleWinsAndOffStaysOff() {
        val tracks = listOf(
            TrackDescriptor("eng", title = "English"),
            TrackDescriptor("dut", title = "Nederlands"),
        )
        val dutch = PlaybackLanguages.subtitleChoice(
            tracks, TrackDescriptor("eng"), fullSettings, rememberedSubtitle = "nl",
        )
        assertEquals(1, dutch.trackIndex)
        assertFalse(dutch.disabled)

        val off = PlaybackLanguages.subtitleChoice(
            tracks, TrackDescriptor("eng"), fullSettings, rememberedSubtitle = SubtitleHabit.OFF,
        )
        assertNull(off.trackIndex)
        assertTrue(off.disabled)

        // Een onthouden taal die niet in het bestand ligt, valt terug op de gewone keuze.
        val fallback = PlaybackLanguages.subtitleChoice(
            tracks, TrackDescriptor("eng"), fullSettings, rememberedSubtitle = "zz",
        )
        assertEquals(0, fallback.trackIndex)
        assertFalse(fallback.disabled)
    }

    @Test
    fun subtitleHabitNeedsEnoughOwnChoices() {
        var habit = SubtitleHabit()
        repeat(3) { habit = habit.recorded("en", "nl") }
        assertNull(habit.suggestion("en"))
        habit = habit.recorded("en", "nl")
        assertEquals("nl", habit.suggestion("en"))
        assertNull(habit.suggestion("de"))

        // Samenvoegen houdt per keuze het hoogste gewicht en telt niet op.
        val merged = habit.merged(SubtitleHabit().recorded("en", SubtitleHabit.OFF))
        assertEquals(
            habit.table["en"]?.get("nl"),
            assertNotNull(merged.table["en"]).get("nl"),
        )
        assertNotNull(merged.table["en"]?.get(SubtitleHabit.OFF))
    }

    @Test
    fun subtitleHabitOverridesTheSettingsLanguageAndCanSayNone() {
        var habit = SubtitleHabit()
        repeat(4) { habit = habit.recorded("en", "nl") }
        val tracks = listOf(
            TrackDescriptor("eng", title = "English"),
            TrackDescriptor("dut", title = "Nederlands"),
        )
        // De instellingen vragen Engels, maar bij Engelse audio neem je gewoonlijk Nederlands.
        val picked = PlaybackLanguages.subtitleChoice(
            tracks, TrackDescriptor("eng"), fullSettings, habit = habit,
        )
        assertEquals(1, picked.trackIndex)
        assertFalse(picked.disabled)

        var offHabit = SubtitleHabit()
        repeat(4) { offHabit = offHabit.recorded("en", SubtitleHabit.OFF) }
        val off = PlaybackLanguages.subtitleChoice(
            tracks, TrackDescriptor("eng"), fullSettings, habit = offHabit,
        )
        assertNull(off.trackIndex)
        assertTrue(off.disabled)

        // Gewoonlijk geen ondertitel, maar met "Alleen verplichte ondertitels" blijven die mogelijk.
        val forcedTracks = listOf(
            TrackDescriptor("dut", title = "Nederlands", forced = true),
            TrackDescriptor("eng", title = "English"),
        )
        val forced = PlaybackLanguages.subtitleChoice(
            forcedTracks,
            TrackDescriptor("eng"),
            fullSettings.copy(
                subtitleMode = SubtitleMode.ForcedOnly,
                subtitleLanguage = PlaybackLanguage.Dutch,
            ),
            habit = offHabit,
        )
        assertEquals(0, forced.trackIndex)
        assertFalse(forced.disabled)
    }

    @Test
    fun storeRecordsSubtitleChoiceAndHabitFromOwnChoices() {
        val dir = Files.createTempDirectory("veyra-track-memory")
        val file = dir.resolve("track-memory.json")
        var clock = 1_000L
        val store = TrackMemoryStore(file) { clock }

        store.rememberSubtitle("tmdb:tv:100:1:2", "eng")
        assertEquals("en", store.subtitleChoice("tmdb:tv:100:1:2"))
        assertEquals("en", store.subtitleChoice("tmdb:tv:100:2:1"))
        assertNull(store.subtitleChoice("tmdb:movie:100"))

        // "Uit" wordt onthouden en telt als keuze in de gewoonte.
        clock = 2_000L
        store.recordSubtitleChosen("tmdb:tv:100:1:3", null, "eng")
        assertEquals(SubtitleHabit.OFF, store.subtitleChoice("tmdb:tv:100:1:3"))
        assertNotNull(store.habit().table["en"]?.get(SubtitleHabit.OFF))

        // Een spoor zonder taalaanduiding verandert niets.
        clock = 3_000L
        store.recordSubtitleChosen("tmdb:movie:55", "", "eng")
        assertNull(store.subtitleChoice("tmdb:movie:55"))
        assertEquals(1, store.habit().table["en"]?.size)
    }

    @Test
    fun audioChoiceInTheFirstFourSecondsIsNotRememberedButTheHabitLearns() {
        val dir = Files.createTempDirectory("veyra-track-memory")
        val store = TrackMemoryStore(dir.resolve("track-memory.json")) { 1_000L }
        store.recordAudioChosen(
            contentId = "tmdb:movie:55",
            language = "eng",
            subtitleLanguage = "dut",
            storeLanguage = false,
        )
        assertNull(store.audioLanguage("tmdb:movie:55"))
        assertNotNull(store.habit().table["en"]?.get("nl"))

        store.recordAudioChosen(
            contentId = "tmdb:movie:55",
            language = "eng",
            subtitleLanguage = "dut",
            storeLanguage = true,
        )
        assertEquals("en", store.audioLanguage("tmdb:movie:55"))
    }

    @Test
    fun overviewCountsHabitLinesAndForgetSeparately() {
        val dir = Files.createTempDirectory("veyra-track-memory")
        val store = TrackMemoryStore(dir.resolve("track-memory.json")) { 1_000L }
        store.rememberAudio("tmdb:movie:1", "eng")
        store.rememberSubtitle("tmdb:movie:1", "dut")
        // Vier eigen keuzes: de gewoonte is dan duidelijk genoeg voor een regel.
        store.recordHabit("eng", "dut")
        store.recordHabit("eng", "dut")
        store.recordHabit("eng", "dut")
        assertTrue(store.habitLines().isEmpty())
        store.recordHabit("eng", "dut")

        assertEquals(1, store.audioCount())
        assertEquals(1, store.subtitleCount())
        assertEquals(listOf("Engels audio: Nederlands ondertitels"), store.habitLines())

        // Apple's "Vergeet audiokeuzes" wist audio én ondertitel per titel; de gewoonte blijft.
        store.forgetAudio()
        assertEquals(0, store.audioCount())
        assertEquals(0, store.subtitleCount())
        assertNull(store.subtitleChoice("tmdb:movie:1"))
        assertEquals(listOf("Engels audio: Nederlands ondertitels"), store.habitLines())

        // "Vergeet ondertitelgewoonte" wist alleen de aangeleerde gewoonte; de keuze per titel blijft.
        store.rememberSubtitle("tmdb:movie:1", "dut")
        store.forgetSubtitleHabit()
        assertEquals(1, store.subtitleCount())
        assertTrue(store.habitLines().isEmpty())
        assertEquals("nl", store.subtitleChoice("tmdb:movie:1"))
    }

    @Test
    fun aSubtitleShiftGoesForTheSeriesAndNotForOtherTitles() {
        val store = TrackMemoryStore(Files.createTempDirectory("veyra-delay").resolve("track-memory.json")) { 1_000L }
        store.rememberSubtitleDelay("tmdb:tv:100:1:2", 1.5)
        assertEquals(1.5, store.subtitleDelay("tmdb:tv:100:1:3"))
        assertEquals(0.0, store.subtitleDelay("tmdb:movie:1"))
        store.rememberSubtitleDelay("tmdb:tv:100:1:3", 0.0)
        assertEquals(0.0, store.subtitleDelay("tmdb:tv:100:1:4"))
    }

    @Test
    fun seriesKeyOnlyAppliesToTmdbEpisodes() {
        assertEquals("tmdb:tv:100", TrackMemoryStore.seriesKey("tmdb:tv:100:1:2"))
        assertNull(TrackMemoryStore.seriesKey("tmdb:tv:100"))
        assertNull(TrackMemoryStore.seriesKey("tmdb:movie:100"))
        assertNull(TrackMemoryStore.seriesKey("local:abc"))
    }
}
