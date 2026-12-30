package com.veyra.windows.data.playback

import com.veyra.windows.data.servers.PlayableSource
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaybackLogicTest {
    private fun request(id: String = "tmdb:tv:100:1:2") = PlaybackRequest(
        source = PlayableSource(
            id = "bron-1",
            serverId = "server-1",
            serverName = "Eigen server",
            name = "Show.S01E02.1080p.WEB-DL.x264-GROEP.mkv",
            description = "",
            url = "https://example.invalid/stream",
        ),
        title = "De aflevering",
        subtitle = "De serie · S01E02",
        seriesTitle = "De serie",
        queryTitle = "De serie",
        year = 2024,
        season = 1,
        episode = 2,
        tmdbId = 100,
        contentId = id,
    )

    @Test
    fun contentIdPrefersTmdbAndFallsBackToLocal() {
        assertEquals("tmdb:tv:100:1:2", PlaybackRequest.contentId(100, true, 1, 2, null))
        assertEquals("tmdb:movie:55", PlaybackRequest.contentId(55, false, null, null, null))
        assertEquals("local:abc", PlaybackRequest.contentId(null, false, null, null, "ABC"))
        assertEquals("local:local", PlaybackRequest.contentId(0, false, null, null, null))
    }

    @Test
    fun resumeRuleRewindsByElapsedTime() {
        assertEquals(0.0, ResumeRule.rewindSeconds(0))
        assertEquals(0.0, ResumeRule.rewindSeconds(299))
        assertEquals(5.0, ResumeRule.rewindSeconds(300))
        assertEquals(10.0, ResumeRule.rewindSeconds(3_600))
        assertEquals(15.0, ResumeRule.rewindSeconds(86_400))
        assertEquals(25.0, ResumeRule.rewindSeconds(7 * 86_400))
    }

    @Test
    fun resumeRuleSkipsEndingAndEarlyStart() {
        val now = 1_000_000_000L
        val fresh = WatchProgressEntry(
            contentId = "x",
            title = "Film",
            queryTitle = "Film",
            positionSeconds = 300.0,
            durationSeconds = 6000.0,
            updatedAt = now,
        )
        assertEquals(300.0, ResumeRule.startPosition(fresh, now), 0.001)
        assertEquals(0.0, ResumeRule.startPosition(fresh.copy(positionSeconds = 30.0), now), 0.001)
        assertEquals(0.0, ResumeRule.startPosition(fresh.copy(positionSeconds = 5900.0), now), 0.001)
        assertEquals(0.0, ResumeRule.startPosition(fresh.copy(finished = true), now), 0.001)
        val old = fresh.copy(positionSeconds = 1200.0, updatedAt = now - 2 * 86_400_000L)
        assertEquals(1185.0, ResumeRule.startPosition(old, now), 0.001)
    }

    @Test
    fun progressStoreRecordsResumesAndContinues() {
        val dir = Files.createTempDirectory("veyra-progress")
        val file = dir.resolve("progress.json")
        var clock = 1_000L
        val store = WatchProgressStore(file, now = { clock })
        val episode = request()

        store.record(episode, 600.0, 3000.0)
        assertFalse(store.isWatched(episode.contentId))
        assertEquals(600.0, store.entry(episode.contentId)?.positionSeconds ?: -1.0)
        assertEquals("episode", store.entry(episode.contentId)?.kind)

        clock = 2_000L
        store.record(episode, 2850.0, 3000.0)
        assertTrue(store.isWatched(episode.contentId))
        assertTrue(store.continueWatching().isEmpty())

        clock = 3_000L
        val movie = request(id = "tmdb:movie:7").copy(seriesTitle = null, season = null, episode = null)
        store.record(movie, 900.0, 6000.0)
        val list = store.continueWatching()
        assertEquals(1, list.size)
        assertEquals("tmdb:movie:7", list.first().contentId)

        // Dezelfde stand na een herstart: het bestand is de bron.
        val reopened = WatchProgressStore(file, now = { clock })
        assertEquals(900.0, reopened.entry("tmdb:movie:7")?.positionSeconds ?: -1.0)
        assertEquals(list.size, reopened.continueWatching().size)

        reopened.forget("tmdb:movie:7")
        assertNull(reopened.entry("tmdb:movie:7"))
        Files.deleteIfExists(file)
        Files.deleteIfExists(dir)
    }

    @Test
    fun progressSnapshotStaysTheSameUntilSomethingChanges() {
        val dir = Files.createTempDirectory("veyra-progress-snapshot")
        val file = dir.resolve("progress.json")
        var clock = 1_000L
        val store = WatchProgressStore(file, now = { clock })
        val before = store.all()
        assertTrue(before === store.all())
        clock = 2_000L
        store.record(request(), 600.0, 3000.0)
        val after = store.all()
        assertFalse(before === after)
        assertEquals(1, after.size)
        assertTrue(after === store.all())
        store.forget(request().contentId)
        assertTrue(store.all().isEmpty())
        Files.deleteIfExists(file)
        Files.deleteIfExists(dir)
    }

    @Test
    fun subtitleMatchingScoresReleaseAndRanks() {
        val release = "Show.S01E02.1080p.WEB-DL.x264-GROEP.mkv"
        val same = SubtitleResult(
            id = "1", fileID = 1, language = "nl", displayLanguage = "Nederlands",
            name = "Show.S01E02.1080p.WEB-DL.x264-GROEP.srt",
            hearingImpaired = false, forced = false,
        )
        val other = SubtitleResult(
            id = "2", fileID = 2, language = "nl", displayLanguage = "Nederlands",
            name = "Show.S01E02.720p.HDTV.x265-ANDER.srt",
            hearingImpaired = false, forced = false,
        )
        val hash = same.copy(id = "3", fileID = 3, name = "willekeurig.srt", hashMatch = true)
        assertTrue(SubtitleMatch.score(same.name, release) >= SubtitleMatch.GOOD)
        assertTrue(SubtitleMatch.score(same.name, release) > SubtitleMatch.score(other.name, release))
        assertTrue(SubtitleMatch.isSameEpisode(same.name, release))
        assertFalse(SubtitleMatch.isDifferentEpisode(other.name, release))
        assertTrue(SubtitleMatch.isDifferentEpisode("Show.S01E03.1080p.WEB-DL.x264-GROEP.srt", release))

        val ranked = SubtitleMatch.ranked(listOf(other, same, hash), release)
        assertEquals("3", ranked.first().id)
        assertEquals("1", ranked[1].id)

        val dedupeA = same.copy(provider = SubtitleProvider.OpenSubtitles)
        val dedupeB = same.copy(id = "4", fileID = 4, provider = SubtitleProvider.SubDL)
        assertEquals(1, SubtitleMatch.deduplicated(listOf(dedupeA, dedupeB)).size)
        // De achtervang (SubDL/SubSource) valt niet buiten de boot als OpenSubtitles veel uitkomsten geeft.
        val open = (1..5).map { other.copy(id = "open$it", provider = SubtitleProvider.OpenSubtitles) }
        val backup = listOf(
            other.copy(id = "subdl", provider = SubtitleProvider.SubDL),
            other.copy(id = "subsource", provider = SubtitleProvider.SubSource),
        )
        val queue = SubtitleMatch.downloadQueue(open + backup)
        assertEquals(listOf("open1", "open2", "open3", "subdl", "subsource"), queue.map { it.id })
    }

    @Test
    fun subtitleMatchingReadsEpisodeFrameRateAndLength() {
        assertEquals(1 to 2, SubtitleMatch.episode("Show.S01E02.1080p.mkv"))
        assertEquals(2 to 5, SubtitleMatch.episode("Show 2x05"))
        assertNull(SubtitleMatch.episode("Show.2024.mkv"))
        assertEquals(23.976, SubtitleMatch.frameRate("Movie.2019.23.976fps.mkv"))
        assertNull(SubtitleMatch.frameRate("Movie.2024.1080p.mkv"))
        assertTrue(SubtitleMatch.isPlausible(5900.0, 6000.0))
        assertFalse(SubtitleMatch.isPlausible(1500.0, 6000.0))
        assertTrue(SubtitleMatch.isPlausible(100.0, 300.0))
    }

    @Test
    fun playbackLanguagesChooseAudioAndForcedSubtitle() {
        val settings = PlaybackSettings()
        val audio = listOf(TrackDescriptor("eng"), TrackDescriptor("dut"))
        // Standaard "Oorspronkelijke taal": de bron bepaalt het zelf.
        assertNull(PlaybackLanguages.audioTrackIndex(audio, settings))
        assertEquals(1, PlaybackLanguages.audioTrackIndex(audio, settings.copy(audioLanguage = PlaybackLanguage.Dutch)))
        assertEquals(0, PlaybackLanguages.audioTrackIndex(audio, settings, rememberedLanguage = "en"))
        assertEquals(0, PlaybackLanguages.audioTrackIndex(audio, settings.copy(audioLanguage = PlaybackLanguage.French).copy(audioFallback = PlaybackLanguage.English)))

        val subs = listOf(
            TrackDescriptor("eng", forced = false),
            TrackDescriptor("dut", forced = true),
            TrackDescriptor("eng", forced = true),
        )
        val choice = PlaybackLanguages.subtitleChoice(subs, audio.first(), settings)
        assertEquals(1, choice.trackIndex)
        assertFalse(choice.disabled)
        val none = PlaybackLanguages.subtitleChoice(subs, audio.first(), settings.copy(subtitleMode = SubtitleMode.Off))
        assertTrue(none.disabled)
        // Automatisch bij vreemde taal: ondertitel uit als de audio al de gewenste taal is.
        val matchAudio = settings.copy(subtitleMode = SubtitleMode.MatchAudio, subtitleLanguage = PlaybackLanguage.English)
        assertTrue(PlaybackLanguages.subtitleChoice(subs, TrackDescriptor("eng"), matchAudio).disabled)
        assertFalse(PlaybackLanguages.subtitleChoice(subs, TrackDescriptor("jpn"), matchAudio).disabled)
    }

    @Test
    fun playbackLanguagesChooseTheTitleOriginalLanguage() {
        val settings = PlaybackSettings()
        val tracks = listOf(
            TrackDescriptor("eng", isDefault = true),
            TrackDescriptor("swe", channels = 6),
            TrackDescriptor("eng", title = "Director Commentary", isDefault = true),
        )
        // "Oorspronkelijke taal" is de taal van de titel (TMDB), niet het standaardspoor van het bestand.
        assertEquals(1, PlaybackLanguages.audioTrackIndex(tracks, settings, originalLanguage = "sv"))
        // Onbekend of niet in het bestand: de bron bepaalt het zelf.
        assertNull(PlaybackLanguages.audioTrackIndex(tracks, settings, originalLanguage = null))
        assertNull(PlaybackLanguages.audioTrackIndex(tracks, settings, originalLanguage = "ja"))
        // Commentaar gaat niet voor, en standaard (meerkanaals naar stereo) wint het stereospoor.
        val english = listOf(
            TrackDescriptor("eng", title = "Audio Description"),
            TrackDescriptor("eng", channels = 6),
            TrackDescriptor("eng", channels = 2, isDefault = true),
        )
        assertEquals(
            2,
            PlaybackLanguages.audioTrackIndex(
                english,
                settings.copy(audioLanguage = PlaybackLanguage.English),
            ),
        )
        assertEquals(
            1,
            PlaybackLanguages.audioTrackIndex(
                english,
                settings.copy(audioLanguage = PlaybackLanguage.English, downmixStereo = false),
            ),
        )
    }

    @Test
    fun forcedSubtitlesDoNotBlockAFullSubtitle() {
        val tracks = listOf(
            TrackDescriptor("dut", forced = true),
            TrackDescriptor("eng", forced = false),
        )
        val full = PlaybackSettings().copy(subtitleMode = SubtitleMode.Full)
        assertEquals(1, PlaybackLanguages.subtitleChoice(tracks, TrackDescriptor("eng"), full).trackIndex)
        val forcedOnly = full.copy(subtitleMode = SubtitleMode.ForcedOnly)
        assertEquals(0, PlaybackLanguages.subtitleChoice(tracks, TrackDescriptor("eng"), forcedOnly).trackIndex)
    }

    @Test
    fun rememberedSubtitleSkipsCommentaryAndForcedTracks() {
        val settings = PlaybackSettings().copy(subtitleMode = SubtitleMode.Full)
        val tracks = listOf(
            TrackDescriptor("dut", title = "Dutch commentary"),
            TrackDescriptor("dut", title = "Nederlands (geforceerd)", forced = true),
            TrackDescriptor("dut", title = "Nederlands SDH", hearingImpaired = true),
            TrackDescriptor("dut", title = "Nederlands"),
            TrackDescriptor("eng", title = "English"),
        )
        assertEquals(
            3,
            PlaybackLanguages.subtitleChoice(
                tracks,
                TrackDescriptor("eng"),
                settings,
                rememberedSubtitle = "dut",
            ).trackIndex,
        )
        // Alleen een verplicht spoor in de onthouden taal: dan is er geen volledige ondertitel om te zetten.
        val onlyForced = listOf(
            TrackDescriptor("dut", forced = true),
            TrackDescriptor("eng", title = "English"),
        )
        assertEquals(
            1,
            PlaybackLanguages.subtitleChoice(
                onlyForced,
                TrackDescriptor("eng"),
                settings,
                rememberedSubtitle = "dut",
            ).trackIndex,
        )
    }

    @Test
    fun cleanSubtitleGoesBeforeAnSdhTrackInTheSameLanguage() {
        val settings = PlaybackSettings().copy(
            subtitleMode = SubtitleMode.Full,
            subtitleLanguage = PlaybackLanguage.Dutch,
            subtitleFallback = PlaybackLanguage.English,
        )
        val tracks = listOf(
            TrackDescriptor("dut", title = "Dutch SDH", hearingImpaired = true),
            TrackDescriptor("dut", title = "Dutch"),
            TrackDescriptor("eng", title = "English"),
        )
        assertEquals(1, PlaybackLanguages.subtitleChoice(tracks, TrackDescriptor("eng"), settings).trackIndex)
        // Alleen SDH in je taal: SDH in je taal gaat voor een schoon spoor in de terugvaltaal.
        val onlySdh = listOf(
            TrackDescriptor("dut", title = "Dutch SDH", hearingImpaired = true),
            TrackDescriptor("eng", title = "English"),
        )
        assertEquals(0, PlaybackLanguages.subtitleChoice(onlySdh, TrackDescriptor("eng"), settings).trackIndex)
    }

    @Test
    fun subtitleNamesTellForcedAndSdhTracksApart() {
        assertTrue(SubtitleName.isHearingImpaired("English SDH"))
        assertTrue(SubtitleName.isHearingImpaired("Nederlands CC"))
        assertTrue(SubtitleName.isHearingImpaired("English hard of hearing"))
        assertFalse(SubtitleName.isHearingImpaired("English non-SDH"))
        assertFalse(SubtitleName.isHearingImpaired("Hindi"))
        assertFalse(SubtitleName.isHearingImpaired("Nederlands"))
        assertTrue(SubtitleName.isForced(false, "English Forced"))
        assertTrue(SubtitleName.isForced(true, null))
        assertFalse(SubtitleName.isForced(false, "English"))
    }

    @Test
    fun threeLetterLanguageCodesMatchTheirTwoLetterOriginalLanguage() {
        val settings = PlaybackSettings()
        // Noors: het bestand noemt "nob", TMDB zegt "no" (Apple's VeyraLanguageCode, 27 december 2026).
        val norwegian = listOf(TrackDescriptor("eng", isDefault = true), TrackDescriptor("nob"))
        assertEquals(1, PlaybackLanguages.audioTrackIndex(norwegian, settings, originalLanguage = "no"))
        assertEquals(1, PlaybackLanguages.audioTrackIndex(norwegian, settings, originalLanguage = "nb"))
        val czech = listOf(TrackDescriptor("ces"))
        assertEquals(0, PlaybackLanguages.audioTrackIndex(czech, settings, originalLanguage = "cs"))
        val chinese = listOf(TrackDescriptor("yue"))
        assertEquals(0, PlaybackLanguages.audioTrackIndex(chinese, settings, originalLanguage = "zh"))
        val welsh = listOf(TrackDescriptor("wel"))
        assertEquals(0, PlaybackLanguages.audioTrackIndex(welsh, settings, originalLanguage = "cy"))
    }

    @Test
    fun openSubtitles406IsTheDayQuota() {
        val quota = SubtitleError.HttpError(406, "OpenSubtitles")
        assertTrue(quota.isDayQuota)
        assertEquals("OpenSubtitles heeft het dagquotum bereikt.", quota.message)
        assertFalse(SubtitleError.HttpError(406, "SubDL").isDayQuota)
        assertFalse(SubtitleError.HttpError(429, "OpenSubtitles").isDayQuota)
    }

    @Test
    fun skipSegmentsPickActiveAndMarkers() {
        val segments = listOf(
            SkipSegment(SkipSegmentType.Intro, 5.0, 70.0),
            SkipSegment(SkipSegmentType.Credits, 2400.0, null),
        )
        val settings = PlaybackSettings(autoSkip = setOf("Intro"))
        val intro = assertNotNull(SkipSegmentLogic.activeSegment(segments, 30.0, settings))
        assertEquals(SkipSegmentType.Intro, intro.type)
        assertTrue(SkipSegmentLogic.shouldAutoSkip(intro, settings))
        assertNull(SkipSegmentLogic.activeSegment(segments, 90.0, settings))
        assertEquals(2, SkipSegmentLogic.markers(segments, 3000.0, settings).size)
        assertEquals(1, SkipSegmentLogic.markers(segments, 3000.0, settings.copy(hiddenSkipButtons = setOf("Credits"))).size)
    }

    @Test
    fun timeFormattingAndSubtitleDecode() {
        assertEquals("0:00", formatPlaybackTime(-4.0))
        assertEquals("1:05", formatPlaybackTime(65.0))
        assertEquals("1:01:05", formatPlaybackTime(3665.0))
        val utf8 = SubtitleFiles.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "één".toByteArray(Charsets.UTF_8))
        assertEquals("één", utf8)
        val cp1252 = SubtitleFiles.decode(byteArrayOf(0xE9.toByte()))
        assertEquals("é", cp1252)
    }
}
