package com.veyra.windows.data.trakt

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class TVmazeAirTimesTest {
    @Test
    fun leestShowIdEnAirstampUitTvmaze() {
        assertEquals(42, TVmazeParse.showId("""{"id":42,"name":"Serie"}"""))
        assertNull(TVmazeParse.showId("""{"name":"Zonder id"}"""))
        assertNull(TVmazeParse.showId("geen json"))

        val stamp = "2027-01-05T20:00:00+00:00"
        val raw = """{"airtime":"20:00","airstamp":"$stamp"}"""
        assertEquals(Instant.parse("2027-01-05T20:00:00Z").toEpochMilli(), TVmazeParse.episodeAirTime(raw))
        // Zonder uur geeft TVmaze een lege airtime: dan is er niets nauwkeurigers dan de datum.
        assertNull(TVmazeParse.episodeAirTime("""{"airtime":"","airstamp":"$stamp"}"""))
        assertNull(TVmazeParse.episodeAirTime("""{"airtime":null,"airstamp":"$stamp"}"""))
    }

    @Test
    fun haaltDeEchteTijdOpEnBewaartDieEenDag() = runBlocking {
        val zone = ZoneId.of("Europe/Amsterdam")
        val placeholder = TraktParse.calendarShows(
            """[{"first_aired":"2027-01-06T00:00:00.000Z","episode":{"season":2,"number":3,"title":"De aflevering"},"show":{"title":"Serie","ids":{"tmdb":5,"trakt":99,"imdb":"tt1234567"}}}]""",
            zone,
        ).single()
        assertTrue(placeholder.isDateOnly)
        assertEquals("tt1234567", placeholder.imdbId)

        var now = 1_000_000L
        val requests = ArrayList<String>()
        val airTimes = TVmazeAirTimes(
            get = { url: HttpUrl ->
                requests += url.toString()
                when (url.encodedPath) {
                    "/lookup/shows" -> """{"id":77}"""
                    "/shows/77/episodebynumber" -> """{"airtime":"21:30","airstamp":"2027-01-06T20:30:00.000Z"}"""
                    else -> null
                }
            },
            clock = { now },
        )
        val exact = Instant.parse("2027-01-06T20:30:00Z").toEpochMilli()
        val corrected = airTimes.applyToCalendar(listOf(placeholder)).single()
        assertFalse(corrected.isDateOnly)
        assertEquals(exact, corrected.airAt)
        assertEquals(2, requests.size)
        assertTrue(requests[0].contains("imdb=tt1234567"))
        assertTrue(requests[1].contains("season=2") && requests[1].contains("number=3"))

        // Binnen de cachetijd geen nieuwe verzoeken, ook niet voor een andere datum in de buurt.
        now += 60_000L
        assertEquals(exact, airTimes.airDate("tt1234567", 2, 3, placeholder.airAt))
        assertEquals(2, requests.size)
        // Na een dag wel opnieuw; het show-id blijft bewaard, dus alleen de aflevering wordt gevraagd.
        now += TVmazeAirTimes.CACHE_LIFE_MS
        assertEquals(exact, airTimes.airDate("tt1234567", 2, 3, placeholder.airAt))
        assertEquals(3, requests.size)
    }

    @Test
    fun accepteertAlleenEenTijdBinnenAnderhalveDagVanDeDatum() = runBlocking {
        val airTimes = TVmazeAirTimes(
            get = { url: HttpUrl ->
                when (url.encodedPath) {
                    "/lookup/shows" -> """{"id":77}"""
                    else -> """{"airtime":"20:00","airstamp":"2027-02-10T20:00:00.000Z"}"""
                }
            },
        )
        val near = Instant.parse("2027-01-06T00:00:00Z").toEpochMilli()
        assertNull(airTimes.airDate("tt1234567", 1, 1, near))
        // Geen IMDb-id of ongeldige invoer: nooit een verzoek.
        assertNull(airTimes.airDate(null, 1, 1, near))
        assertNull(airTimes.airDate("nm0000001", 1, 1, near))
        assertNull(airTimes.airDate("tt1234567", 0, 1, near))
    }

    @Test
    fun laatFilmsEnEchteTijdenStaanEnVraagtNietsZonderKoppeling() = runBlocking {
        val zone = ZoneId.of("Europe/Amsterdam")
        var calls = 0
        val airTimes = TVmazeAirTimes(get = { _ -> calls++; null })
        val entries = TraktParse.calendarShows(
            """[
              {"first_aired":"2027-01-06T21:00:00.000Z","episode":{"season":1,"number":1,"title":"Echt"},"show":{"title":"Timed","ids":{"tmdb":1,"imdb":"tt1111111"}}},
              {"first_aired":"2027-01-06T00:00:00.000Z","episode":{"season":1,"number":2,"title":"Datum"},"show":{"title":"Placeholder","ids":{"tmdb":2}}}
            ]""",
            zone,
        )
        val movies = TraktParse.calendarMovies(
            """[{"released":"2027-01-07","movie":{"title":"Film","ids":{"tmdb":3}}}]""",
            zone,
        )
        val result = airTimes.applyToCalendar(entries + movies)
        assertEquals(entries + movies, result)
        assertEquals(0, calls)
    }
}
