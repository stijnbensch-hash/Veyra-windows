package com.veyra.windows.data.kronix

import com.veyra.windows.data.playback.WatchProgressEntry
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KronixHomeTest {
    private fun rail(contentID: String, title: String, kind: String, season: Int? = null, episode: Int? = null,
                     percent: Double? = null, updatedAt: Long = 1_000L) = KronixHomeItem(
        contentID = contentID, title = title, kind = kind, season = season, episode = episode,
        episodeTitle = if (kind == "episode") "Pilot" else null, percent = percent, episodesLeft = if (kind == "episode") 5 else null,
        backdrop = "/art/w780/back.jpg", logo = "/art/w500/logo.png", updatedAt = updatedAt,
    )

    private fun local(contentID: String, title: String, tmdbId: Long, updatedAt: Long, kind: String = "movie") =
        WatchProgressEntry(
            contentId = contentID, kind = kind, title = title, queryTitle = title, tmdbId = tmdbId, updatedAt = updatedAt,
        )

    @Test
    fun verderKijkenNeemtKronixRailsOverEnVultAanMetLokaal() {
        val rails = KronixHomeRails(
            continueItems = listOf(rail("tmdb:tv:1399:2:1", "House of the Dragon", "episode", 2, 1, percent = 42.0, updatedAt = 2_000L)),
            next = listOf(rail("tmdb:movie:603", "The Matrix", "movie", updatedAt = 3_000L)),
        )
        val merged = KronixHomeRule.continueEntries(
            rails,
            local = listOf(
                // Zelfde titel, nieuwer: de lokale wint.
                local("tmdb:tv:1399:2:1", "House of the Dragon", 1399, 4_000L, "episode"),
                // Alleen deze pc kent deze film.
                local("tmdb:movie:550", "Fight Club", 550, 2_500L),
            ),
        )
        assertEquals(listOf("tmdb:tv:1399:2:1", "tmdb:movie:603", "tmdb:movie:550"), merged.map { it.contentId })
        val show = merged.first()
        assertEquals(2, show.season)
        assertEquals(1, show.episode)
        assertEquals("Pilot", show.subtitle)
        assertEquals(5, show.episodesLeft)
        assertEquals(KronixConfiguration.baseURL.trimEnd('/') + "/art/w780/back.jpg", show.backdropUrl)
        assertTrue(show.logoUrl?.endsWith("/art/w500/logo.png") == true)
        // "next" is een volgende aflevering: geen voortgangsbalk en isUpNext voor de kijkbalk.
        assertNull(merged[1].remotePercent)
        assertTrue(merged[1].isUpNext)
        assertTrue(!show.isUpNext)
    }

    @Test
    fun ruweTmdbSleutelAlsTitelBlijftLeegOpDeKaart() {
        // Kronix geeft soms de content-id als titel mee ("tmdb:tv:1399:2:1"); die hoort niet op een kaart.
        val entry = KronixHomeRule.railEntry(
            rail("tmdb:tv:1399:2:1", "tmdb:tv:1399:2:1", "episode", 2, 1, percent = 10.0),
            upNext = false,
        )
        assertEquals("", entry?.title)
        assertEquals("", entry?.seriesTitle)
        assertEquals("", entry?.queryTitle)
    }

    @Test
    fun agendaWordtBinnenkortZonderBekekenTitels() {
        val rows = KronixParsers.calendar(
            JSONObject(
                """{"items":[{"kind":"episode","tmdbID":"1399","title":"House of the Dragon","season":2,"episode":1,"name":"A Son for a Son","date":"2026-12-29","watched":false,"backdrop":"/art/w780/b.jpg","logo":"/art/w500/l.png","seasonMark":"premiere"},{"kind":"movie","tmdbID":"603","title":"The Matrix","season":0,"episode":0,"name":"","date":"2027-01-02","watched":true}]}""",
            ),
        )
        assertEquals(2, rows.size)
        val reminders = KronixHomeRule.reminders(rows)
        val reminder = reminders.single()
        assertEquals("House of the Dragon", reminder.title)
        assertEquals("tmdb:tv:1399", reminder.titleKey)
        assertEquals("2026-12-29", reminder.airDate)
        assertEquals("S02E01", reminder.episodeCode)
        assertEquals("A Son for a Son", reminder.episodeName)
        assertEquals("premiere", reminder.seasonMark)
        assertTrue(KronixHomeRule.calendarLogos(rows).containsKey("tmdb:tv:1399"))
        // Een film op datum zonder seizoen of aflevering houdt geen afleveringscode.
        val movie = KronixHomeRule.reminders(rows + rows.map { it.copy(watched = false, kind = "movie", tmdbID = 603, title = "The Matrix", date = "2027-01-02") }.drop(1)).last()
        assertNull(movie.episodeCode)
    }
}
