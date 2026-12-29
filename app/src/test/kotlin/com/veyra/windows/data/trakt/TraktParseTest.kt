package com.veyra.windows.data.trakt

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TraktParseTest {
    @Test
    fun leestKijklijstMetFilmEnAflevering() {
        val items = TraktParse.watchlist(
            """[
              {"listed_at":"2026-10-01T10:00:00.000Z","type":"movie","movie":{"title":"Film","year":2024,"ids":{"tmdb":10}}},
              {"listed_at":"2026-10-02T10:00:00.000Z","type":"episode","episode":{"season":2,"number":3,"title":"De aflevering"},"show":{"title":"Serie","year":2020,"ids":{"tmdb":5,"trakt":99}}}
            ]""",
        )
        assertEquals(2, items.size)
        assertEquals("movie", items[0].kind)
        assertEquals("tmdb:movie:10", items[0].catalogContentId)
        val ep = items[1]
        assertEquals("episode", ep.kind)
        assertEquals("tmdb:tv:5", ep.catalogContentId)
        assertEquals("S02E03", ep.code)
        assertEquals(99L, ep.showTraktId)
        assertEquals("S02E03 · De aflevering", TraktContinue.episodeLine(ep))
    }

    @Test
    fun leestBeoordelingenEnAfspeelpunten() {
        val ratings = TraktParse.ratings(
            """[{"rated_at":"2026-10-03T10:00:00.000Z","rating":8,"type":"movie","movie":{"title":"Film","ids":{"tmdb":7}}}]""",
        )
        assertEquals(8, ratings.single().rating)
        assertEquals(7L, ratings.single().tmdbId)

        val playback = TraktParse.playback(
            """[{"id":42,"paused_at":"2026-10-04T10:00:00.000Z","progress":55.5,"type":"movie","movie":{"title":"Film","ids":{"tmdb":7}}}]""",
        )
        assertEquals(42L, playback.single().playbackId)
        assertEquals(55.5, playback.single().progress)
        assertEquals(1, TraktParse.continueWatching(playback).size)
        val finished = playback.map { it.copy(progress = 96.0) }
        assertTrue(TraktParse.continueWatching(finished).isEmpty())
    }

    @Test
    fun leestVolgendeAfleveringEnGezienAantal() {
        val upNext = TraktParse.upNext(
            """[{"last_watched_at":"2026-10-01T00:00:00.000Z","show":{"title":"Serie","year":2020,"ids":{"tmdb":5,"trakt":9}},
                 "progress":{"aired":10,"completed":7,"last_watched_at":"2026-10-02T00:00:00.000Z",
                   "next_episode":{"season":1,"number":8,"title":"Volgende","first_aired":"2026-10-10T00:00:00.000Z"}}}]""",
        )
        val next = upNext.single()
        assertEquals(8, next.number)
        assertEquals(10, next.aired)
        assertEquals(7, next.completed)
        assertEquals(5L, next.showTmdbId)

        val counts = TraktParse.watchedIds("""[{"movie":{"ids":{"tmdb":3}}},{"movie":{"ids":{"imdb":"tt1"}}}]""", "movie")
        assertEquals(setOf(3L), counts)
    }

    @Test
    fun syncBodyGroeperenOpSoort() {
        val body = TraktParse.syncBody(
            listOf(
                TraktTitle("movie", "Film", null, 1),
                TraktTitle("show", "Serie", null, 2),
                TraktTitle("episode", "Serie", null, 3, showTmdbId = 2, season = 1, number = 1),
            ),
        )
        assertEquals(1L, body.getJSONArray("movies").getJSONObject(0).getJSONObject("ids").getLong("tmdb"))
        assertEquals(1, body.getJSONArray("shows").length())
        assertEquals(3L, body.getJSONArray("episodes").getJSONObject(0).getJSONObject("ids").getLong("tmdb"))
        val rated = TraktParse.syncBody(listOf(TraktTitle("movie", "Film", null, 1))) { put("rating", 9) }
        assertEquals(9, rated.getJSONArray("movies").getJSONObject(0).getInt("rating"))
    }

    @Test
    fun gezienDetailsTeltAfleveringenPerSerie() {
        val details = WatchedDetails.parse(
            """[{"show":{"title":"Serie","aired_episodes":12,"ids":{"tmdb":5}},
                 "seasons":[{"number":0,"episodes":[{"number":1,"plays":1}]},
                            {"number":1,"episodes":[{"number":1,"plays":1},{"number":2,"plays":0},{"number":3,"plays":2}]}]}]""",
        )
        assertEquals(2, details.counts[5L])
        assertEquals(12, details.totals[5L])
        assertTrue(WatchedEpisode(5, 1, 3) in details.episodes)
        assertTrue(WatchedEpisode(5, 1, 2) !in details.episodes)
    }

    @Test
    fun verderKijkenVoegtUitgezondenVolgendeAfleveringToe() {
        val now = 1_800_000_000_000L
        val playback = listOf(
            TraktTitle("movie", "Film", null, 10, at = "2026-10-01T10:00:00.000Z", progress = 40.0),
        )
        val upNext = listOf(
            TraktTitle(
                "episode", "Serie", null, 21, showTmdbId = 20, season = 1, number = 2, showTraktId = 55L,
                aired = 10, completed = 1, firstAired = "2026-10-05T10:00:00.000Z", at = "2026-10-02T10:00:00.000Z",
            ),
            TraktTitle(
                "episode", "Toekomst", null, 31, showTmdbId = 30, season = 1, number = 1, showTraktId = 56L,
                aired = 10, completed = 1, firstAired = "2027-10-05T10:00:00.000Z",
            ),
        )
        val merged = TraktContinue.merge(playback, upNext, now = now)
        assertEquals(listOf("Serie", "Film"), merged.map { it.title })
    }

    @Test
    fun openbareLijstenOrdenenEnFilteren() {
        val lists = TraktPublicParse.lists(
            """[
              {"name":"Klein","item_count":3,"likes":99,"privacy":"public","ids":{"trakt":1}},
              {"name":"Groot","item_count":25,"likes":5,"privacy":"public","ids":{"trakt":2}},
              {"name":"Beter","description":"Een mooie lijst","item_count":20,"likes":50,"privacy":"public","ids":{"trakt":3}},
              {"name":"Privé","item_count":40,"likes":90,"privacy":"private","ids":{"trakt":4}},
              {"name":"Zonder id","item_count":20,"likes":80,"privacy":"public"}
            ]""",
        )
        val ranked = TraktListRanking.all(lists)
        assertEquals(listOf("Beter", "Groot"), ranked.map { it.name })
        assertNotNull(lists.first { it.name == "Beter" }.summary)
        assertNull(lists.first { it.name == "Zonder id" }.itemsPath)
    }

    @Test
    fun kalenderLeestExacteUitzendtijdEnPlaatsvervanger() {
        val zone = ZoneId.of("Europe/Amsterdam")
        val shows = TraktParse.calendarShows(
            """[
              {"first_aired":"2026-12-30T20:00:00.000Z","episode":{"season":2,"number":3,"title":"De aflevering"},"show":{"title":"Serie","ids":{"tmdb":5,"trakt":99}}},
              {"first_aired":"2026-12-31T00:00:00.000Z","episode":{"season":1,"number":1,"title":"Pilot"},"show":{"title":"Middernacht","ids":{"tmdb":6,"imdb":"tt0068646"}}},
              {"first_aired":"2026-12-31T20:00:00.000Z","episode":{"season":0,"number":1,"title":"Specials"},"show":{"title":"Specials","ids":{"tmdb":7}}}
            ]""",
            zone,
        )
        assertEquals(2, shows.size)
        val timed = shows[0]
        assertEquals("Serie", timed.title)
        assertEquals(5L, timed.tmdbId)
        assertEquals(99L, timed.traktId)
        assertEquals("S02E03", timed.code)
        assertEquals("De aflevering", timed.episodeTitle)
        assertFalse(timed.isDateOnly)
        assertEquals(Instant.parse("2026-12-30T20:00:00Z").toEpochMilli(), timed.airAt)
        // Middernacht UTC is een plaatsvervanger: alleen de dag, op middernacht in de eigen tijdzone.
        val placeholder = shows[1]
        assertTrue(placeholder.isDateOnly)
        assertEquals("tt0068646", placeholder.imdbId)
        assertEquals(LocalDate.of(2026, 12, 31).atStartOfDay(zone).toInstant().toEpochMilli(), placeholder.airAt)
    }

    @Test
    fun kalenderFilmsHebbenAlleenEenDatum() {
        val zone = ZoneId.of("Europe/Amsterdam")
        val movies = TraktParse.calendarMovies(
            """[
              {"released":"2027-01-15","movie":{"title":"Film","ids":{"tmdb":10,"trakt":20}}},
              {"released":null,"movie":{"title":"Onbekend","ids":{"tmdb":11}}}
            ]""",
            zone,
        )
        val movie = movies.single()
        assertTrue(movie.isMovie)
        assertTrue(movie.isDateOnly)
        assertEquals(10L, movie.tmdbId)
        assertEquals(20L, movie.traktId)
        assertEquals(LocalDate.of(2027, 1, 15).atStartOfDay(zone).toInstant().toEpochMilli(), movie.airAt)
    }
}
