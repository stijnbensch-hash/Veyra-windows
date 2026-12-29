package com.veyra.windows.data.sports

import com.sun.net.httpserver.HttpServer
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProvider
import com.veyra.windows.data.iptv.IptvSourceType
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger

class SportChannelsClientTest {

    private val xtream = IptvProvider.xtream("Test", "https://portal.example", "user", "pass")

    @Test
    fun portalBaseVolgtXtreamEnPortalM3u() {
        assertEquals("https://portal.example", SportChannelsClient.portalBase(xtream))

        val getPhp = IptvProvider.m3u("M3U", "https://portal.example/get.php?username=u&password=p&type=m3u_plus")
        assertEquals("https://portal.example", SportChannelsClient.portalBase(getPhp))

        val nested = IptvProvider.m3u("M3U", "https://hub.example/iptv/src/token/player_api.php?username=u")
        assertEquals("https://hub.example/iptv/src/token", SportChannelsClient.portalBase(nested))

        val plain = IptvProvider.m3u("Lijst", "https://lijst.example/lijst.m3u8")
        assertNull(SportChannelsClient.portalBase(plain))
    }

    @Test
    fun verzoekBouwtDeQueryZoalsApple() {
        val start = Instant.parse("2026-12-29T19:00:00Z").toEpochMilli()
        val end = Instant.parse("2026-12-29T21:00:00Z").toEpochMilli()
        val request = SportChannelsRequest(
            teams = listOf(" Arsenal ", "Chelsea"),
            start = start,
            end = end,
            title = "Arsenal – Chelsea",
            competition = "Premier League",
            broadcast = "Sky Sports",
            abbreviations = listOf("ARS", null),
        )
        val url = (request.url("https://portal.example") ?: error("geen url")).toHttpUrlOrNull() ?: error("geen url")
        assertEquals("/sports/channels", url.encodedPath)
        assertEquals("Arsenal", url.queryParameter("home"))
        assertEquals("Chelsea", url.queryParameter("away"))
        assertEquals("Arsenal,Chelsea", url.queryParameter("teams"))
        assertEquals("Arsenal – Chelsea", url.queryParameter("title"))
        assertEquals("2026-12-29T19:00:00Z", url.queryParameter("start"))
        assertEquals("2026-12-29T21:00:00Z", url.queryParameter("end"))
        assertEquals("Premier League", url.queryParameter("competition"))
        assertEquals("Sky Sports", url.queryParameter("broadcast"))
        assertEquals("ARS,", url.queryParameter("abbreviations"))
    }

    @Test
    fun verzoekZonderTweedePloegOfEindLaatDieWeg() {
        val start = Instant.parse("2026-12-29T19:00:00Z").toEpochMilli()
        val url = SportChannelsRequest(
            teams = listOf("Arsenal", " "),
            start = start,
            end = start - 1_000L,
            title = "  ",
            abbreviations = listOf(" ", null),
        ).url("https://portal.example")?.toHttpUrlOrNull() ?: error("geen url")
        assertNull(url.queryParameter("home"))
        assertNull(url.queryParameter("away"))
        assertEquals("Arsenal", url.queryParameter("teams"))
        assertNull(url.queryParameter("title"))
        assertNull(url.queryParameter("end"))
        assertNull(url.queryParameter("abbreviations"))
    }

    @Test
    fun datumsMetWillekeurigeFractieEnTijdzone() {
        val expected = Instant.parse("2026-12-29T20:00:00.123Z").toEpochMilli()
        assertEquals(expected, SportChannelsDates.parse("2026-12-29T20:00:00.123456789Z"))
        assertEquals(Instant.parse("2026-12-29T20:00:00Z").toEpochMilli(), SportChannelsDates.parse("2026-12-29T20:00:00Z"))
        assertEquals(Instant.parse("2026-12-29T20:00:00Z").toEpochMilli(), SportChannelsDates.parse("2026-12-29T21:00:00+01:00"))
        assertNull(SportChannelsDates.parse(""))
        assertNull(SportChannelsDates.parse("geen datum"))
        assertEquals("2026-12-29T19:00:00Z", SportChannelsDates.iso(Instant.parse("2026-12-29T19:00:00.987Z").toEpochMilli()))
    }

    @Test
    fun antwoordLeestVeldenEnUitsluitingen() {
        val response = parseSportChannelsResponse(
            """
            {
              "source": "hub",
              "generatedAt": "2026-12-29T12:00:00.5Z",
              "start": "2026-12-29T19:00:00Z",
              "matches": [
                {
                  "channelID": "tvg-1",
                  "streamID": "12345",
                  "channelName": "Sky Sports Main Event",
                  "logo": "https://logo.example/sky.png",
                  "programmeTitle": "Arsenal vs Chelsea",
                  "programmeSubTitle": "Premier League",
                  "start": "2026-12-29T19:00:00.123456789Z",
                  "end": "2026-12-29T21:00:00Z",
                  "confidence": "named",
                  "score": 120,
                  "live": true,
                  "quality": 3,
                  "qualityLabel": "FHD",
                  "latencyMs": 850,
                  "catchUp": true
                }
              ],
              "excluded": { "timeshift": 1, "archive": 2, "wrongDate": 3, "anotherSport": 4 }
            }
            """.trimIndent(),
        )
        assertNotNull(response)
        assertEquals("hub", response!!.source)
        assertEquals(1, response.matches.size)
        val match = response.matches.first()
        assertEquals("tvg-1", match.channelId)
        assertEquals("12345", match.streamId)
        assertEquals("Sky Sports Main Event", match.channelName)
        assertEquals("FHD", match.qualityLabel)
        assertEquals(850, match.latencyMs)
        assertTrue(match.catchUp)
        assertEquals("Premier League", match.programmeSubTitle)
        assertEquals(Instant.parse("2026-12-29T19:00:00.123Z").toEpochMilli(), match.start)
        assertEquals(1, response.excluded.timeshift)
        assertEquals(2, response.excluded.archived)
        assertEquals(3, response.excluded.wrongDate)
        assertEquals(4, response.excluded.anotherSport)
    }

    @Test
    fun geenJsonObjectIsGeenAntwoord() {
        assertNull(parseSportChannelsResponse("<html>404</html>"))
        assertNull(parseSportChannelsResponse("[1,2,3]"))
        val empty = parseSportChannelsResponse("{}")
        assertNotNull(empty)
        assertTrue(empty!!.matches.isEmpty())
    }

    @Test
    fun mapperKoppeltAanEigenZendersEnBewaartServervolgorde() {
        val providerId = "p1"
        val first = IptvChannel(
            id = "xt-$providerId-12345",
            name = "Eigen Sky",
            streamUrl = "https://portal.example/live/u/p/12345.ts",
            providerId = providerId,
            sourceType = IptvSourceType.Xtream,
        )
        val second = IptvChannel(
            id = "m3u-99",
            name = "Ziggo Sport",
            streamUrl = "https://portal.example/live/u/p/99.ts",
            tvgId = "tvg-99",
            logoUrl = "https://logo.example/ziggo.png",
            providerId = providerId,
            sourceType = IptvSourceType.M3u,
        )
        val third = IptvChannel(
            id = "m3u-7",
            name = "ESPN",
            streamUrl = "https://portal.example/live/u/p/7.ts",
            providerId = providerId,
        )
        val start = Instant.parse("2026-12-29T19:00:00Z").toEpochMilli()
        val response = SportChannelsRemoteResponse(
            matches = listOf(
                SportChannelsRemoteMatch(
                    channelId = "tvg-onbekend",
                    streamId = "12345",
                    channelName = "Server Sky",
                    logo = "https://logo.example/server.png",
                    programmeTitle = "Arsenal vs Chelsea",
                    programmeSubTitle = "Premier League",
                    start = start,
                    end = start + 7_200_000L,
                    confidence = "named",
                    score = 120,
                    qualityLabel = "4K",
                    latencyMs = 300,
                    catchUp = true,
                ),
                SportChannelsRemoteMatch(
                    channelId = "tvg-99",
                    streamId = "onbekend",
                    channelName = "Ziggo Sport",
                    start = start + 60_000L,
                    confidence = "broadcaster",
                    score = 50,
                ),
                SportChannelsRemoteMatch(
                    channelId = "",
                    streamId = "7",
                    channelName = "espn",
                    programmeTitle = "ESPN",
                    start = start + 120_000L,
                    confidence = "competition",
                    score = 20,
                ),
                SportChannelsRemoteMatch(
                    channelId = "",
                    streamId = "404",
                    channelName = "Bestaat niet",
                    start = start,
                ),
            ),
            excluded = SportChannelsRemoteExcluded(timeshift = 1, archived = 2, wrongDate = 3, anotherSport = 4),
        )

        val found = SportChannelsRemoteMapper.search(response, listOf(first, second, third))
        assertEquals(listOf(first.id, second.id, third.id), found.matches.map { it.channel.id })
        val mappedFirst = found.matches.first()
        assertEquals(SportChannelConfidence.Named, mappedFirst.confidence)
        assertEquals("4K", mappedFirst.qualityLabel)
        assertEquals(300, mappedFirst.latencyMs)
        assertTrue(mappedFirst.supportsCatchUp)
        assertEquals("Arsenal vs Chelsea", mappedFirst.programmeTitle)
        assertEquals("https://logo.example/server.png", mappedFirst.channel.logoUrl)
        assertEquals("server|${first.id}|12345|Arsenal vs Chelsea", mappedFirst.id)
        assertEquals(start + 7_200_000L, mappedFirst.programme?.end)
        assertEquals("Arsenal vs Chelsea", mappedFirst.programme?.title)

        val mappedSecond = found.matches[1]
        assertEquals(SportChannelConfidence.Broadcaster, mappedSecond.confidence)
        assertNull(mappedSecond.qualityLabel)
        assertNull(mappedSecond.latencyMs)
        assertEquals(start + 60_000L + 2 * 60 * 60 * 1000L, mappedSecond.end)

        val mappedThird = found.matches[2]
        assertEquals(SportChannelConfidence.Competition, mappedThird.confidence)
        assertEquals("ESPN", mappedThird.programmeTitle)

        assertEquals(1, found.excludedTimeshift)
        assertEquals(2, found.excludedArchive)
        assertEquals(3, found.excludedWrongDate)
        assertEquals(4, found.excludedAnotherSport)
        assertEquals(10, found.totalExcluded)
    }

    @Test
    fun mapperKoppeltPinnedEnValtTerugOpDeZendernaam() {
        val channel = IptvChannel(
            id = "c1",
            name = "Sport: Arsenal at Chelsea",
            streamUrl = "https://portal.example/stream/555.ts",
            providerId = "p1",
        )
        val response = SportChannelsRemoteResponse(
            matches = listOf(
                SportChannelsRemoteMatch(
                    channelId = "",
                    streamId = "555",
                    channelName = "Andere naam",
                    start = 1_800_000_000_000L,
                    confidence = "pinned",
                ),
            ),
        )
        val found = SportChannelsRemoteMapper.search(response, listOf(channel))
        assertEquals(1, found.matches.size)
        assertEquals(SportChannelConfidence.Pinned, found.matches.first().confidence)
        assertEquals(1_800_000_000_000L, found.matches.first().start)
    }

    @Test
    fun streamIdKomtUitKanaalIdEnAdres() {
        assertEquals(
            "12345",
            SportChannelsRemoteMapper.streamIdOf(
                IptvChannel(
                    id = "xt-prov-12345",
                    name = "Sky",
                    streamUrl = "https://portal.example/live/u/p/12345.ts",
                    providerId = "prov",
                    sourceType = IptvSourceType.Xtream,
                ),
            ),
        )
        assertEquals(
            "12345",
            SportChannelsRemoteMapper.streamIdOf(
                IptvChannel(
                    id = "xtream-live-12345",
                    name = "Sky",
                    streamUrl = "https://portal.example/live/u/p/12345.ts",
                ),
            ),
        )
        assertEquals(
            "777",
            SportChannelsRemoteMapper.streamIdOf(
                IptvChannel(id = "m3u-1", name = "Sky", streamUrl = "https://portal.example/live/u/p/777.ts?token=x"),
            ),
        )
        assertNull(SportChannelsRemoteMapper.streamIdOf(IptvChannel(id = "m3u-2", name = "Sky", streamUrl = "https://portal.example/")))
    }

    @Test
    fun antwoordWordtEenMinuutBewaard() = runBlocking {
        val hits = AtomicInteger()
        val server = serve(200, """{"matches":[]}""", hits)
        try {
            SportChannelsClient.resetCaches()
            val base = "http://127.0.0.1:${server.address.port}"
            val provider = IptvProvider.xtream("Lokaal", base, "u", "p")
            val request = SportChannelsRequest(teams = listOf("A", "B"), start = 1_800_000_000_000L)
            val now = 1_000_000L

            val first = SportChannelsClient.response(provider, request, now)
            assertNotNull(first)
            val second = SportChannelsClient.response(provider, request, now + 59_000L)
            assertNotNull(second)
            assertEquals(1, hits.get())

            val third = SportChannelsClient.response(provider, request, now + 61_000L)
            assertNotNull(third)
            assertEquals(2, hits.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun onbekendeRouteWordtEenKwartierNietOpnieuwGevraagd() = runBlocking {
        val hits = AtomicInteger()
        val server = serve(404, "niet gevonden", hits)
        try {
            SportChannelsClient.resetCaches()
            val base = "http://127.0.0.1:${server.address.port}"
            val provider = IptvProvider.xtream("Lokaal", base, "u", "p")
            val request = SportChannelsRequest(teams = listOf("A", "B"), start = 1_800_000_000_000L)
            val now = 1_000_000L

            assertNull(SportChannelsClient.response(provider, request, now))
            assertEquals(1, hits.get())
            assertNull(SportChannelsClient.response(provider, request, now + 14 * 60_000L))
            assertEquals(1, hits.get())
            assertNull(SportChannelsClient.response(provider, request, now + 15 * 60_000L + 1))
            assertEquals(2, hits.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun geenJsonOpStatus200GeldtOokAlsOnbekendeRoute() = runBlocking {
        val hits = AtomicInteger()
        val server = serve(200, "<html>portaal</html>", hits)
        try {
            SportChannelsClient.resetCaches()
            val base = "http://127.0.0.1:${server.address.port}"
            val provider = IptvProvider.xtream("Lokaal", base, "u", "p")
            val request = SportChannelsRequest(teams = listOf("A", "B"), start = 1_800_000_000_000L)
            val now = 1_000_000L

            assertNull(SportChannelsClient.response(provider, request, now))
            assertEquals(1, hits.get())
            assertNull(SportChannelsClient.response(provider, request, now + 5 * 60_000L))
            assertEquals(1, hits.get())
        } finally {
            server.stop(0)
        }
    }

    private fun serve(status: Int, body: String, hits: AtomicInteger): HttpServer {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/sports/channels") { exchange ->
            hits.incrementAndGet()
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        return server
    }
}
