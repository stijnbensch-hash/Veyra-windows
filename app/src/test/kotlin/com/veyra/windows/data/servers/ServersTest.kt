package com.veyra.windows.data.servers

import com.veyra.windows.data.credential.FileSecretVault
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServersTest {
    @Test
    fun serverAddressNormalizesAndRejectsUnsafeInput() {
        assertEquals("http://nas:8096", ServerAddress.normalize("nas:8096"))
        assertEquals("https://example.com/emby", ServerAddress.normalize("https://example.com/emby/"))
        assertNull(ServerAddress.normalize(""))
        assertNull(ServerAddress.normalize("ftp://example.com"))
        assertNull(ServerAddress.normalize("http://user:pass@example.com"))
        assertNull(ServerAddress.normalize("http://example.com?x=1"))
        assertNull(ServerAddress.normalize("http://example.com#frag"))
    }

    @Test
    fun embyApiLivesUnderEmbyAndLocalHostsAreRecognised() {
        assertEquals("http://host:8096/emby", apiBaseUrl("http://host:8096", ServerKind.Emby))
        assertEquals("http://host:8096/emby", apiBaseUrl("http://host:8096/emby/", ServerKind.Emby))
        assertEquals("http://host:8096", apiBaseUrl("http://host:8096/", ServerKind.Jellyfin))
        assertTrue(ServerAddress.isLocalHost("192.168.1.10"))
        assertTrue(ServerAddress.isLocalHost("nas"))
        assertTrue(ServerAddress.isLocalHost("tv.local"))
        assertFalse(ServerAddress.isLocalHost("example.com"))
        assertFalse(ServerAddress.isLocalHost("8.8.8.8"))
    }

    @Test
    fun derivedJellyfinItemIdsMatchKnownVectors() {
        assertEquals(
            "a1110100000014fdb2ffffffff000000",
            DerivedItemId.jellyfin("imdb", "tt1375666", DerivedItemId.KIND_MOVIE, "movie"),
        )
        assertEquals(
            "a141020000000e6b3300010002000000",
            DerivedItemId.jellyfin("imdb", "tt0944947", DerivedItemId.KIND_EPISODE, "series", 1, 2),
        )
        assertEquals(
            "a11201000000006a45ffffffff000000",
            DerivedItemId.jellyfin("tmdb", "27205", DerivedItemId.KIND_MOVIE, "movie"),
        )
        assertEquals(
            "a1420200000000057700030004000000",
            DerivedItemId.jellyfin("tmdb", "1399", DerivedItemId.KIND_EPISODE, "series", 3, 4),
        )
        assertNull(DerivedItemId.jellyfin("imdb", "geen-nummer", DerivedItemId.KIND_MOVIE, "movie"))
        assertNull(DerivedItemId.jellyfin("tvdb", "123", DerivedItemId.KIND_MOVIE, "movie"))
    }

    @Test
    fun derivedTrellisItemIdsAreHexOfText() {
        val content = DerivedItemId.Trellis.contentId("tt1375666", 27205)
        assertEquals("tt1375666", content)
        assertEquals("6d7c7474313337353636367c6d6f766965", DerivedItemId.Trellis.movie(content!!))
        assertEquals(
            "65707c7474303934343934377c317c327c",
            DerivedItemId.Trellis.episode("tt0944947", 1, 2),
        )
        assertEquals("737c7474303934343934377c736572696573", DerivedItemId.Trellis.series("tt0944947"))
        assertEquals("tmdb:27205", DerivedItemId.Trellis.contentId(null, 27205))
        assertEquals("tmdb:27205", DerivedItemId.Trellis.contentId("geen-imdb", 27205))
        assertNull(DerivedItemId.Trellis.contentId(null, null))
        assertNull(DerivedItemId.Trellis.episode("tt0944947", -1, 2))
    }

    @Test
    fun plexGuidsAreReadAndMatched() {
        val guids = listOf("imdb://tt1375666?lang=nl", "tmdb://27205", "tvdb://12345")
        assertEquals("tt1375666", PlexGuid.imdbIdFrom(guids))
        assertEquals(27205L, PlexGuid.tmdbIdFrom(guids))
        assertTrue(PlexGuid.matches("imdb://tt1375666?lang=nl", "tt1375666", null))
        assertTrue(PlexGuid.matches("tmdb://27205", null, 27205L))
        assertTrue(PlexGuid.matches("com.plexapp.agents.themoviedb://27205", null, 27205L))
        assertFalse(PlexGuid.matches("imdb://tt0000000", "tt1375666", 27205L))
        assertEquals("inception", PlexGuid.normalized("Inception!"))
    }

    @Test
    fun mediaServerToStringHidesSecrets() {
        val account = MediaServerAccount(
            name = "Thuis",
            kind = ServerKind.Jellyfin,
            url = "https://nas.example.com:8096",
            username = "stijn",
            userId = "u1",
            secret = "super-geheim-token",
        )
        val text = account.toString()
        assertFalse(text.contains("super-geheim-token"))
        assertTrue(text.contains("nas.example.com"))
    }

    @Test
    fun serverStoreRoundTripsTogglesAndRemoves() {
        val dir = Files.createTempDirectory("veyra-servers")
        val file = dir.resolve("servers.json")
        val vaultFile = dir.resolve("secrets.json")
        val store = ServerStore(file, FileSecretVault(vaultFile))
        val one = MediaServerAccount(
            name = "Thuis",
            kind = ServerKind.Jellyfin,
            url = "http://192.168.1.10:8096",
            username = "stijn",
            userId = "u1",
            secret = "token-1",
        )
        val two = MediaServerAccount(
            name = "NAS",
            kind = ServerKind.WebDav,
            url = "https://nas.local:5006/video",
            username = "stijn",
            secret = "wachtwoord-2",
        )
        store.save(listOf(one, two))
        assertEquals(listOf(one, two), store.load())
        assertFalse(Files.readString(file).contains("token-1"))
        assertTrue(Files.readString(vaultFile).contains("token-1"))
        store.setEnabled(one.id, false)
        assertFalse(store.load().first { it.id == one.id }.enabled)
        store.remove(two.id)
        assertEquals(listOf(one.id), store.load().map { it.id })
        val many = (1..30).map { index ->
            MediaServerAccount(name = "S$index", kind = ServerKind.Jellyfin, url = "http://host$index:8096")
        }
        store.save(many)
        assertEquals(ServerStore.MAX_SERVERS, store.load().size)
        Files.deleteIfExists(file)
        Files.deleteIfExists(vaultFile)
        Files.deleteIfExists(dir)
    }

    @Test
    fun formatFiltersParseNamesAndRoundTrip() {
        val keys = FormatFilterRules.keysFor("Movie.2020.2160p.DV.Atmos.DDP5.1.mkv")
        assertTrue(FormatFilters.UHD in keys)
        assertTrue(FormatFilters.DOLBY_VISION in keys)
        assertTrue(FormatFilters.ATMOS in keys)
        assertTrue(FormatFilters.DD_PLUS in keys)
        assertFalse(FormatFilters.HDR in keys)

        val filters = FormatFilters().toggle(FormatFilters.ATMOS).toggle(FormatFilters.UHD)
        assertTrue(filters.blocks(FormatFilters.ATMOS))
        assertTrue(filters.blocks(FormatFilters.UHD))
        assertFalse(filters.copy(blocked = filters.blocked - FormatFilters.ATMOS).blocks(FormatFilters.ATMOS))

        val source = PlayableSource(
            id = "s1",
            serverId = "server",
            serverName = "Thuis",
            name = "Film 2020 2160p Atmos",
            description = "2160p · H265",
            url = "https://nas.example.com/stream",
        )
        assertTrue(FormatFilterRules.hiddenBy(source, FormatFilters().toggle(FormatFilters.ATMOS)))
        assertFalse(FormatFilterRules.hiddenBy(source, FormatFilters().toggle(FormatFilters.HDR)))

        val dir = Files.createTempDirectory("veyra-filters")
        val file = dir.resolve("format-filters.json")
        val store = FormatFiltersStore(file)
        assertEquals(filters, FormatFiltersStore(file).also { it.save(filters) }.load())
        Files.deleteIfExists(file)
        Files.deleteIfExists(dir)
    }

    @Test
    fun webDavNamesParseMoviesAndEpisodes() {
        val movie = WebDavNameParser.parse("Film.Naam.2019.1080p.BluRay.x264.mkv")
        assertEquals("Film Naam", movie.title)
        assertEquals(2019, movie.year)
        assertEquals("1080p", movie.resolution)
        assertEquals("X264", movie.codec)
        assertTrue(WebDavNameParser.matchesMovie("Film.Naam.2019.1080p.mkv", emptyList(), "Film Naam", 2019))
        assertTrue(WebDavNameParser.matchesMovie("film.mkv", listOf("Film Naam (2019)"), "Film Naam", 2019))
        assertFalse(WebDavNameParser.matchesMovie("Andere.Film.2019.mkv", emptyList(), "Film Naam", 2019))

        val episode = WebDavNameParser.parse("Serie Naam - S02E05 - Titel.mkv")
        assertEquals(2, episode.season)
        assertEquals(5, episode.episode)
        assertTrue(WebDavNameParser.matchesEpisode("Serie Naam - S02E05 - Titel.mkv", emptyList(), "Serie Naam", 2, 5))
        assertTrue(WebDavNameParser.matchesEpisode("S02E05.mkv", listOf("Serie Naam", "Season 2"), "Serie Naam", 2, 5))
        assertFalse(WebDavNameParser.matchesEpisode("S02E06.mkv", listOf("Serie Naam"), "Serie Naam", 2, 5))
        assertTrue(WebDavNameParser.isVideo("film.MKV"))
        assertFalse(WebDavNameParser.isVideo("poster.jpg"))
    }

    @Test
    fun webDavDigestAuthFollowsRfc2617Vector() {
        val challenge = assertNotNull(
            WebDavDigestAuth.parse(
                "Digest realm=\"testrealm@host.com\", qop=\"auth,auth-int\", nonce=\"dcd98b7102dd2f0e8b11d0f600bfb0c093\", opaque=\"5ccc069c403ebaf9f0171e9517f40e41\"",
            ),
        )
        assertEquals("testrealm@host.com", challenge.realm)
        assertEquals("MD5", challenge.algorithm)
        assertEquals(listOf("auth", "auth-int"), challenge.qops)
        assertFalse(challenge.stale)
        val header = assertNotNull(
            WebDavDigestAuth.authorization(
                challenge = challenge,
                method = "GET",
                uri = "/dir/index.html",
                username = "Mufasa",
                password = "Circle Of Life",
                body = null,
                cnonce = "0a4f113b",
                nonceCount = 1,
            ),
        )
        assertTrue(header.startsWith("Digest "))
        assertTrue(header.contains("response=\"6629fae49393a05397450978507c4ef1\""))
        assertTrue(header.contains("qop=auth"))
        assertTrue(header.contains("nc=00000001"))
        assertNull(WebDavDigestAuth.parse("Basic realm=\"x\""))
        assertNull(WebDavDigestAuth.parse("Digest realm=\"x\""))
    }

    @Test
    fun libraryServiceChoosesBrowseTypes() {
        assertEquals("Series", LibraryService.browseItemTypes(LibrarySection("1", "Series", "tvshows")))
        assertEquals("Movie", LibraryService.browseItemTypes(LibrarySection("2", "Films", "movies")))
        assertEquals("Movie,Series", LibraryService.browseItemTypes(LibrarySection("3", "Gemengd", "mixed")))
        assertEquals("Movie,Series", LibraryService.browseItemTypes(LibrarySection("4", "Onbekend", null)))
    }

    @Test
    fun catalogItemsBecomeTitleQueries() {
        val movie = CatalogItem(27205, MediaKind.Movie, "Inception", "", null, null, "2010", 8.4)
        val movieQuery = movie.toTitleQuery()
        assertEquals("Inception", movieQuery.title)
        assertEquals(2010, movieQuery.year)
        assertEquals(27205L, movieQuery.tmdbId)
        assertFalse(movieQuery.isEpisode)
        assertFalse(movieQuery.isSeries)

        val series = CatalogItem(1399, MediaKind.Series, "Game of Thrones", "", null, null, "2011", 8.4)
        val seriesQuery = series.toTitleQuery()
        assertEquals(1399L, seriesQuery.tmdbId)
        assertTrue(seriesQuery.isSeries)
        assertFalse(seriesQuery.isEpisode)
    }

    @Test
    fun sourceResolverWithoutEnabledServersDoesNothing() = runBlocking {
        val resolver = SourceResolver()
        val query = TitleQuery("Inception", 2010, tmdbId = 27205)
        val noAccounts = resolver.lookup(emptyList(), query)
        assertTrue(noAccounts.sources.isEmpty())
        assertTrue(noAccounts.diagnostics.isEmpty())
        val disabled = MediaServerAccount(
            name = "Thuis",
            kind = ServerKind.Jellyfin,
            url = "http://192.168.1.10:8096",
            enabled = false,
        )
        val result = resolver.lookup(listOf(disabled), query)
        assertTrue(result.sources.isEmpty())
        assertTrue(result.diagnostics.isEmpty())
        val episodes = resolver.episodes(listOf(disabled), TitleQuery("Serie", 2020, isSeries = true))
        assertTrue(episodes.episodes.isEmpty())
        assertTrue(episodes.diagnostics.isEmpty())
    }

    @Test
    fun sourceResolverCoalescesConcurrentLookupsAndKeepsPrefetchedAnswersTenMinutes() = runBlocking {
        val account = MediaServerAccount(name = "Thuis", kind = ServerKind.WebDav, url = "http://nas.local")
        val query = TitleQuery("Inception", 2010, tmdbId = 27205)
        val calls = AtomicInteger()
        var clock = 0L
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val resolver = SourceResolver(
            now = { clock },
            accountLookup = { _, _ ->
                calls.incrementAndGet()
                started.complete(Unit)
                release.await()
                Pair(
                    listOf(PlayableSource("bron", account.id, account.name, "Inception", "1080p", "http://nas.local/film.mkv")),
                    SourceDiagnostic(account.id, account.name, account.kind, DiagnosticState.Found, "1 bron gevonden."),
                )
            },
        )
        val first = async { resolver.lookup(listOf(account), query, keepingAnswer = true) }
        started.await()
        val second = async { resolver.lookup(listOf(account), query) }
        delay(50)
        release.complete(Unit)
        val answerOne = first.await()
        val answerTwo = second.await()
        assertEquals(1, calls.get())
        assertEquals(answerOne.sources, answerTwo.sources)
        // Ook na vijf minuten (langer dan de gewone drie) ligt het antwoord van het voorwerk nog klaar.
        clock = 5 * 60_000L
        resolver.lookup(listOf(account), query)
        assertEquals(1, calls.get())
    }

    @Test
    fun sourceResolverForgetsRegularAnswersAfterThreeMinutes() = runBlocking {
        var clock = 0L
        val calls = AtomicInteger()
        val account = MediaServerAccount(id = "thuis", name = "Thuis", kind = ServerKind.WebDav, url = "http://nas.local")
        val resolver = SourceResolver(
            now = { clock },
            accountLookup = { _, _ ->
                calls.incrementAndGet()
                Pair(
                    listOf(PlayableSource("bron", account.id, account.name, "Inception", "1080p", "http://nas.local/film.mkv")),
                    SourceDiagnostic(account.id, account.name, account.kind, DiagnosticState.Found, "1 bron gevonden."),
                )
            },
        )
        val query = TitleQuery("Inception", 2010, tmdbId = 27205)
        resolver.lookup(listOf(account), query)
        clock = 5 * 60_000L
        resolver.lookup(listOf(account), query)
        assertEquals(2, calls.get())
    }

    @Test
    fun sourceOrderStoreRemembersAndMovesOrigins() {
        val dir = Files.createTempDirectory("veyra-source-order")
        val file = dir.resolve("source-order.json")
        val store = SourceOrderStore(file)
        assertTrue(store.known().isEmpty())

        store.register(listOf("Usenet", "Thuis", "Direct"))
        assertEquals(listOf("Usenet", "Thuis", "Direct"), store.known())
        // Nog een keer registreren voegt niets dubbel toe en verandert de volgorde niet.
        store.register(listOf("usenet", "Kantoor"))
        assertEquals(listOf("Usenet", "Thuis", "Direct", "Kantoor"), store.known())

        store.move("Direct", -2)
        assertEquals(listOf("Direct", "Usenet", "Thuis", "Kantoor"), store.known())
        assertEquals(0, store.rank("direct"))
        assertEquals(Int.MAX_VALUE, store.rank("Onbekend"))

        val sources = listOf(
            PlayableSource("a", "s1", "Thuis", "A", "", "https://a.example/1"),
            PlayableSource("b", "s2", "Kantoor", "B", "", "https://b.example/2"),
            PlayableSource("c", "s3", "Usenet", "C", "", "https://c.example/3"),
            PlayableSource("d", "s4", "Nieuw", "D", "", "https://d.example/4"),
        )
        assertEquals(listOf("c", "a", "b", "d"), store.sortSources(sources).map { it.id })
        assertEquals(listOf("Direct", "Usenet", "Kantoor"), store.sortOrigins(listOf("Usenet", "Kantoor", "Direct")))

        // Een nieuwe store op hetzelfde bestand leest dezelfde volgorde.
        assertEquals(listOf("Direct", "Usenet", "Thuis", "Kantoor"), SourceOrderStore(file).known())

        store.reset()
        assertEquals(emptyList<String>(), store.load().order)
        assertEquals(listOf("a", "b", "c", "d"), store.sortSources(sources).map { it.id })

        // Eigen bronnamen (Apple: SourceLabelNames): instellen, leeg laten zet terug, bewaard op schijf.
        store.setLabelName("Thuis", "  Mijn server  ")
        assertEquals("Mijn server", store.displayName("Thuis"))
        assertEquals("Usenet", store.displayName("Usenet"))
        assertEquals("Mijn server", SourceOrderStore(file).displayName("Thuis"))
        store.setLabelName("Thuis", "   ")
        assertEquals("Thuis", store.displayName("Thuis"))
        Files.deleteIfExists(file)
        Files.deleteIfExists(dir)
    }
}
