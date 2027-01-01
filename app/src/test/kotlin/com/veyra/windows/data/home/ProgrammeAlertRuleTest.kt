package com.veyra.windows.data.home

import com.veyra.windows.data.iptv.IptvProgramme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** "Dit programma begint": vijf minuten vooraf, één keer per uitzending en niet twee keer op twee zenders. */
class ProgrammeAlertRuleTest {
    private val now = 1_798_740_000_000L
    private val lead = 5 * 60_000L
    private val minute = 60_000L

    private fun airing(
        title: String = "familie",
        channel: String = "vtm",
        inMinutes: Long,
        lengthMinutes: Long = 30,
        season: Int? = null,
        episode: Int? = null,
        favorite: Boolean = true,
        pinned: Boolean = true,
    ): ProgrammeStart {
        val start = now + inMinutes * minute
        return ProgrammeStart(
            id = "$channel|${start / 1000}|$title",
            key = title,
            title = title,
            channelId = channel,
            channelName = channel,
            start = start,
            end = start + lengthMinutes * minute,
            season = season,
            episode = episode,
            isFavorite = favorite,
            isPinned = pinned,
        )
    }

    @Test
    fun vijfMinutenVooraf() {
        val starts = listOf(airing(inMinutes = 5))
        assertNotNull(ProgrammeAlertRule.due(starts, now, lead, emptySet()))
        assertNull(ProgrammeAlertRule.due(starts, now - 10_000L, lead, emptySet()))
    }

    @Test
    fun deWekkerStaatOpHetBeginMinDeVoorsprong() {
        val starts = listOf(airing(inMinutes = 90), airing("journaal", inMinutes = 40))
        assertEquals(now + 35 * minute, ProgrammeAlertRule.nextFire(starts, now, lead, emptySet()))
    }

    @Test
    fun nietLangNaHetBegin() {
        val starts = listOf(airing(inMinutes = 0))
        assertNotNull(ProgrammeAlertRule.due(starts, now + 50_000L, lead, emptySet()))
        assertNull(ProgrammeAlertRule.due(starts, now + 120_000L, lead, emptySet()))
    }

    @Test
    fun eenKeerPerUitzending() {
        val start = airing(inMinutes = 5)
        assertNull(ProgrammeAlertRule.due(listOf(start), now, lead, setOf(start.alertId)))
        assertNull(ProgrammeAlertRule.nextFire(listOf(start), now - 10 * minute, lead, setOf(start.alertId)))
    }

    @Test
    fun watJeZelfVolgtGaatVoor() {
        val learned = airing("quiz", channel = "een", inMinutes = 3, pinned = false)
        val pinned = airing(inMinutes = 5)
        assertEquals("familie", ProgrammeAlertRule.due(listOf(learned, pinned), now, lead, emptySet())?.title)
    }

    @Test
    fun deMinutenKloppenOpHetMomentVanTonen() {
        val start = now + 5 * minute
        assertEquals(5, ProgrammeAlertRule.minutes(start, now))
        assertEquals(3, ProgrammeAlertRule.minutes(start, now + 130_000L))
        assertEquals(0, ProgrammeAlertRule.minutes(start, now + 310_000L))
    }

    @Test
    fun dezelfdeUitzendingOpEenTweedeZenderTeltNiet() {
        val starts = ProgrammeAlertRule.upcoming(
            listOf(
                airing(channel = "vtm hd", inMinutes = 20, favorite = false),
                airing(channel = "vtm", inMinutes = 20),
                airing(channel = "vtm +1", inMinutes = 80, favorite = false),
            ),
            now,
        )
        assertEquals(listOf("vtm"), starts.map { it.channelId })
    }

    @Test
    fun eenAndereAfleveringOpEenAndereZenderTeltWel() {
        val starts = ProgrammeAlertRule.upcoming(
            listOf(
                airing(channel = "a", inMinutes = 20, season = 1, episode = 1),
                airing(channel = "b", inMinutes = 90, season = 1, episode = 5),
            ),
            now,
        )
        assertEquals(2, starts.size)
    }

    @Test
    fun dubbeleAfleveringMeldtMaarEenKeer() {
        val starts = ProgrammeAlertRule.upcoming(
            listOf(airing(inMinutes = 10, lengthMinutes = 30), airing(inMinutes = 40, lengthMinutes = 30)),
            now,
        )
        assertEquals(1, starts.size)
    }

    @Test
    fun tweeJournaalsOpEenAvondMeldenAllebei() {
        val starts = ProgrammeAlertRule.upcoming(
            listOf(
                airing("journaal", inMinutes = 10, lengthMinutes = 30),
                airing("journaal", inMinutes = 180, lengthMinutes = 30),
            ),
            now,
        )
        assertEquals(2, starts.size)
    }

    @Test
    fun collectNeemtDeHerhalingstekstMeeEnSlaatGatenOver() {
        val start = now + 20 * minute
        val channel = ProgrammeAlertChannel(
            id = "vtm",
            name = "VTM",
            logoUrl = "https://beeld/logo.png",
            isFavorite = true,
            isSports = false,
            programmes = listOf(
                IptvProgramme("vtm", "Familie (herhaling)", start = start, end = start + 30 * minute),
                IptvProgramme("vtm", "Geen uitzending", start = start + 60 * minute, end = start + 90 * minute),
            ),
        )
        val wanted = mapOf("familie" to ProgrammeAlertRule.Wanted(isPinned = true))
        val starts = ProgrammeAlertRule.collect(listOf(channel), wanted, now)
        assertEquals(listOf("Familie (herhaling)"), starts.map { it.title })
        assertEquals("https://beeld/logo.png", starts.single().channelLogoUrl)
    }
}
