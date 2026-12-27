package com.veyra.windows.data.musicvideo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MusicVideoShuffleTest {
    private fun clip(id: Int, artist: String = "A") =
        MusicVideo(contentId = MusicVideoIdentity.video(id), trackId = id, title = "Clip $id", artist = artist)

    @Test
    fun uitkomstTeltAlleenEchteKeuzes() {
        assertEquals(MusicVideoShuffleRule.Outcome.Ignored, MusicVideoShuffleRule.outcome(120_000, preview = true))
        assertEquals(MusicVideoShuffleRule.Outcome.Played, MusicVideoShuffleRule.outcome(20_000, preview = false))
        assertEquals(MusicVideoShuffleRule.Outcome.Skipped, MusicVideoShuffleRule.outcome(19_999, preview = false))
    }

    @Test
    fun gewichtDaaltBinnenDeWachttijdEnBlijftBovenDeBodem() {
        val now = 100 * MusicVideoShuffleRule.COOLDOWN_MS
        val fresh = MusicVideoShuffleRule.weight(MusicVideoMemory(lastPlayedAt = now), now, rank = 0)
        val freshNoRank = MusicVideoShuffleRule.weight(MusicVideoMemory(lastPlayedAt = now), now, rank = -1)
        val never = MusicVideoShuffleRule.weight(MusicVideoMemory(), now)
        assertEquals(MusicVideoShuffleRule.MIN_WEIGHT, fresh, 1e-9)
        assertEquals(MusicVideoShuffleRule.MIN_WEIGHT, freshNoRank, 1e-9)
        assertEquals(1.0, never, 1e-9)
        val old = MusicVideoShuffleRule.weight(MusicVideoMemory(lastPlayedAt = now - MusicVideoShuffleRule.COOLDOWN_MS), now, rank = 0)
        assertEquals(1.0, old, 1e-9)
    }

    @Test
    fun smaakTeltMeeMaarBlijftBinnenGrenzen() {
        val now = 100 * MusicVideoShuffleRule.COOLDOWN_MS
        val playedALot = MusicVideoShuffleRule.weight(MusicVideoMemory(plays = 9, lastPlayedAt = now - MusicVideoShuffleRule.COOLDOWN_MS), now)
        val skippedALot = MusicVideoShuffleRule.weight(MusicVideoMemory(skips = 20, lastPlayedAt = now - MusicVideoShuffleRule.COOLDOWN_MS), now)
        assertEquals(MusicVideoShuffleRule.MAX_TASTE, playedALot, 1e-9)
        assertEquals(MusicVideoShuffleRule.MIN_TASTE, skippedALot, 1e-9)
    }

    @Test
    fun tredeLooptVanNooitTotVersGehoord() {
        val now = 100 * MusicVideoShuffleRule.COOLDOWN_MS
        assertEquals(0, MusicVideoShuffleRule.tier(MusicVideoMemory(), now))
        assertEquals(0, MusicVideoShuffleRule.tier(MusicVideoMemory(lastPlayedAt = now - MusicVideoShuffleRule.COOLDOWN_MS), now, rank = 0))
        assertEquals(1, MusicVideoShuffleRule.tier(MusicVideoMemory(lastPlayedAt = now), now, rank = -1))
        assertTrue(MusicVideoShuffleRule.tier(MusicVideoMemory(lastPlayedAt = now), now, rank = 0) > 1)
    }

    @Test
    fun spreidenVanArtiestenRuiltDezelfdeArtiestWeg() {
        val videos = listOf(clip(1, "A"), clip(2, "A"), clip(3, "B"))
        assertEquals(listOf(0, 2, 1), MusicVideoShuffleRule.spreadArtists(listOf(0, 1, 2), videos))
        val allSame = listOf(clip(1, "A"), clip(2, "A"), clip(3, "A"))
        assertEquals(listOf(0, 1, 2), MusicVideoShuffleRule.spreadArtists(listOf(0, 1, 2), allSame))
        assertEquals(listOf(0, 1), MusicVideoShuffleRule.spreadArtists(listOf(0, 1), videos))
    }

    @Test
    fun volgordeIsDeterministischEnHoudtDeEersteVast() {
        val videos = (1..8).map { clip(it, if (it % 2 == 0) "A" else "B") }
        val taste = MusicVideoTaste()
        val first = MusicVideoShuffleRule.order(8, videos, taste, now = 1000, seed = 42)
        val again = MusicVideoShuffleRule.order(8, videos, taste, now = 1000, seed = 42)
        assertEquals(first, again)
        assertEquals((0..7).toSet(), first.toSet())
        val keeping = MusicVideoShuffleRule.order(8, videos, taste, now = 1000, seed = 42, keeping = 5)
        assertEquals(5, keeping.first())
        assertEquals(8, keeping.distinct().size)
        assertEquals(emptyList(), MusicVideoShuffleRule.order(0, videos, taste, 1000, 1))
    }

    @Test
    fun netGehoordeClipKomtNietVooraanTerug() {
        val videos = (1..10).map { clip(it, "Artiest $it") }
        var taste = MusicVideoTaste()
        val now = 50 * 7 * 24 * 60 * 60_000L
        // De laatste van de vorige ronde stond net gehoord.
        taste = MusicVideoShuffleRule.learn(taste, videos[0].id, MusicVideoShuffleRule.Outcome.Played, now)
        val fresh = MusicVideoShuffleRule.order(10, videos, taste, now, seed = 7)
        assertTrue(fresh.last() == 0, "de net gehoorde clip hoort achteraan, niet vooraan: $fresh")
    }

    @Test
    fun lerenEnOnthouden() {
        val now = 1000L
        val once = MusicVideoShuffleRule.learn(MusicVideoTaste(), "a", MusicVideoShuffleRule.Outcome.Played, now)
        assertEquals(1, once.clips["a"]?.plays)
        assertEquals(listOf("a"), once.recent)
        val twice = MusicVideoShuffleRule.learn(once, "a", MusicVideoShuffleRule.Outcome.Played, now + 1)
        assertEquals(2, twice.clips["a"]?.plays)
        assertEquals(listOf("a"), twice.recent)
        val three = MusicVideoShuffleRule.learn(twice, "b", MusicVideoShuffleRule.Outcome.Skipped, now + 2)
        assertEquals(listOf("b", "a"), three.recent)
        assertEquals(1, three.clips["b"]?.skips)
        assertEquals(three, MusicVideoShuffleRule.learn(three, "a", MusicVideoShuffleRule.Outcome.Ignored, now + 3))
        assertEquals(three, MusicVideoShuffleRule.learn(three, " ", MusicVideoShuffleRule.Outcome.Played, now + 4))

        val big = MusicVideoTaste(
            clips = (1..700).associate { ("c$it") to MusicVideoMemory(lastPlayedAt = it.toLong()) },
            recent = (1..400).map { "r$it" },
        )
        val trimmed = MusicVideoShuffleRule.trim(big)
        assertEquals(MusicVideoShuffleRule.RECENT_RANKS, trimmed.recent.size)
        assertEquals(MusicVideoShuffleRule.MAX_MEMORY, trimmed.clips.size)
        assertTrue(trimmed.clips.containsKey("c700"))
        assertFalse(trimmed.clips.containsKey("c1"))
    }
}
