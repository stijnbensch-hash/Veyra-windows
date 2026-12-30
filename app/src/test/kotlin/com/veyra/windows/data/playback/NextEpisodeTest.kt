package com.veyra.windows.data.playback

import com.veyra.windows.data.SeriesEpisode
import com.veyra.windows.data.servers.LibraryItem
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.SourceMetadata
import com.veyra.windows.data.servers.TitleQuery
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class NextEpisodeTest {
    private val today = LocalDate.of(2026, 12, 30)
    private val query = TitleQuery(title = "Voorbeeld", isEpisode = true, season = 1, episode = 2)

    private fun source(
        id: String,
        server: String = "thuis",
        group: String? = null,
        release: String? = null,
        resolution: String? = null,
        languages: List<String> = emptyList(),
    ) = PlayableSource(
        id = id,
        serverId = server,
        serverName = server,
        name = release ?: "Voorbeeld",
        description = "",
        url = "https://voorbeeld.test/$id",
        releaseName = release,
        group = group,
        metadata = SourceMetadata(resolution = resolution, languages = languages),
    )

    private fun episode(season: Int, number: Int, airDate: String? = "2026-01-01") = SeriesEpisode(
        id = season * 100 + number,
        season = season,
        number = number,
        name = "Aflevering $number",
        overview = "",
        airDate = airDate,
        stillUrl = null,
        runtime = null,
        rating = null,
    )

    @Test
    fun theButtonAppearsInTheLastFivePercent() {
        assertFalse(NextEpisode.nearEnd(900.0, 1_000.0))
        assertTrue(NextEpisode.nearEnd(950.0, 1_000.0))
        // Vlak na het laden kloppen de tijden nog niet.
        assertFalse(NextEpisode.nearEnd(9.0, 9.0))
        assertFalse(NextEpisode.nearEnd(0.0, 0.0))
    }

    @Test
    fun theListContinuesIntoTheNextSeason() {
        fun item(season: Int, number: Int) =
            LibraryItem(id = "$season-$number", serverId = "thuis", type = "Episode", name = "", season = season, episode = number)
        val list = listOf(item(2, 1), item(1, 2), item(1, 1))
        assertEquals("1-2", NextEpisode.after(1, 1, list)?.id)
        assertEquals("2-1", NextEpisode.after(1, 2, list)?.id)
        assertNull(NextEpisode.after(2, 1, list))
        assertNull(NextEpisode.after(5, 1, list))
    }

    @Test
    fun anEpisodeThatHasNotAiredIsNotNext() = runBlocking {
        val seasons = mapOf(1 to listOf(episode(1, 1), episode(1, 2)), 2 to listOf(episode(2, 1, airDate = "2027-01-15")))
        val within = NextEpisode.following(1, 1, today) { seasons[it].orEmpty() }
        assertEquals(1 to 2, within?.let { it.season to it.number })
        assertNull(NextEpisode.following(1, 2, today) { seasons[it].orEmpty() })
        val aired = NextEpisode.following(1, 2, LocalDate.of(2027, 1, 15)) { seasons[it].orEmpty() }
        assertEquals(2 to 1, aired?.let { it.season to it.number })
    }

    @Test
    fun theSameReleaseGroupWins() {
        val current = source("nu", release = "Voorbeeld.S01E01.1080p.WEB-DL.H264-NTb", resolution = "1080p")
        val other = source("a", release = "Voorbeeld.S01E02.1080p.WEB-DL.H264-FLUX", resolution = "1080p")
        val same = source("b", release = "Voorbeeld.S01E02.1080p.WEB-DL.H264-NTb", resolution = "1080p")
        assertEquals("b", NextEpisode.pickSource(current, listOf(other, same), query, checkTitles = false)?.id)
    }

    @Test
    fun anotherServerResolutionLanguageOrTheSameAddressIsNoMatch() {
        val current = source("nu", resolution = "2160p", languages = listOf("EN"))
        val candidates = listOf(
            current,
            source("elders", server = "ander", resolution = "2160p", languages = listOf("EN")),
            source("lager", resolution = "1080p", languages = listOf("EN")),
            source("taal", resolution = "2160p", languages = listOf("DE")),
        )
        assertNull(NextEpisode.pickSource(current, candidates, query, checkTitles = false))
    }

    @Test
    fun aQualityWordIsNotAReleaseGroup() {
        assertEquals("ntb", NextEpisode.releaseGroup("Voorbeeld.S01E01.1080p.WEB-DL.H264-NTb.mkv"))
        assertEquals("subsplease", NextEpisode.releaseGroup("[SubsPlease] Voorbeeld - 01 (1080p)"))
        assertNull(NextEpisode.releaseGroup("Voorbeeld.S01E01.WEB-DL"))
        assertNull(NextEpisode.releaseGroup(null))
    }
}
