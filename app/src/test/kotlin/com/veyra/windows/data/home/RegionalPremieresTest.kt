package com.veyra.windows.data.home

import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RegionalPremieresTest {
    private val hour = 3_600_000L
    private val now = 1_800_000_000_000L
    private fun programme(
        channelId: String,
        title: String,
        start: Long,
        minutes: Long = 60,
        season: Int? = 1,
        episode: Int? = 1,
        repeat: Boolean = false,
    ) = IptvProgramme(
        channelId = channelId,
        title = title,
        start = start,
        end = start + minutes * 60_000L,
        season = season,
        episode = episode,
        isRepeat = repeat,
    )

    @Test
    fun gidsTitelsHoudenAlleenEchteEersteAfleveringenOver() {
        val channel = IptvChannel(id = "c1", name = "Canvas", streamUrl = "https://example/stream")
        val line = listOf(
            programme("c1", "Fargo (herhaling)", now + hour),
            programme("c1", "Fargo", now + 2 * hour),
            programme("c1", "Tweede Seizoen", now + 3 * hour, season = 2, episode = 1),
            programme("c1", "Latere Aflevering", now + 4 * hour, season = 1, episode = 2),
            programme("c1", "Herhaling", now + 5 * hour, repeat = true),
            programme("c1", "Te Kort", now + 6 * hour, minutes = 10),
            programme("c1", "Geen uitzending", now + 7 * hour),
            programme("c1", "Te Ver Weg", now + 40 * hour),
            programme("c1", "Voorbij", now - hour),
        )
        val titles = RegionalPremieres.guideTitles(listOf(channel to line), now)
        assertEquals(listOf("Fargo"), titles)
    }

    @Test
    fun tvmazeSchemaKiestSeizoenpremieresVanSerietypes() {
        val body = """
            [
              {"season":1,"number":1,"show":{"type":"Scripted","externals":{"imdb":"tt100"}}},
              {"season":1,"number":1,"show":{"type":"Scripted","externals":{"imdb":"tt100"}}},
              {"season":2,"number":1,"show":{"type":"Scripted","externals":{"imdb":"tt200"}}},
              {"season":1,"number":2,"show":{"type":"Scripted","externals":{"imdb":"tt300"}}},
              {"season":1,"number":1,"show":{"type":"News","externals":{"imdb":"tt400"}}},
              {"season":1,"number":1,"show":{"type":"Reality","externals":{"imdb":"tt500"}}},
              {"season":1,"number":1,"show":{"type":"Animation","externals":{}}},
              {"season":1,"number":1,"show":{"type":"Documentary","externals":{"imdb":"tt600"}}}
            ]
        """.trimIndent()
        assertEquals(listOf("tt100", "tt500", "tt600"), RegionalPremieres.scheduleImdbIds(body))
        assertTrue(RegionalPremieres.scheduleImdbIds("geen json").isEmpty())
    }

    @Test
    fun schemaVraagtVierDagenEenVoorEenOp() = runBlocking {
        val urls = ArrayList<String>()
        val body = """[{"season":1,"number":1,"show":{"type":"Scripted","externals":{"imdb":"tt9"}}}]"""
        val ids = RegionalPremieres.scheduleImdbIds(
            country = "be",
            today = LocalDate.of(2026, 12, 29),
            fetch = { url -> urls.add(url); body },
            pauseMs = 0L,
        )
        assertEquals(listOf("tt9"), ids)
        assertEquals(4, urls.size)
        assertTrue(urls.all { it.startsWith("https://api.tvmaze.com/schedule?country=BE&date=") })
        assertEquals("https://api.tvmaze.com/schedule?country=BE&date=2026-12-29", urls.first())
        assertEquals("https://api.tvmaze.com/schedule?country=BE&date=2027-01-01", urls.last())
        assertTrue(RegionalPremieres.scheduleImdbIds("NL", LocalDate.of(2026, 12, 29), fetch = { null }, pauseMs = 0L).isEmpty())
    }

    @Test
    fun titelsVergelijkenZoalsApple() {
        assertEquals("fargo", RegionalPremieres.normalizedTitle("  Fårgo (2024) "))
        assertEquals("spiderman no way home", RegionalPremieres.normalizedTitle("Spider-Man: No Way Home"))
        assertEquals("law order", RegionalPremieres.normalizedTitle("Law & Order"))
        assertEquals("", RegionalPremieres.normalizedTitle("()"))
    }
}
