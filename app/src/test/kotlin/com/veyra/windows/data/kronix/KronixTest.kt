package com.veyra.windows.data.kronix

import com.sun.net.httpserver.HttpServer
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.credential.FileSecretVault
import com.veyra.windows.data.personal.HiddenTitlesStore
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.TitleRatingsStore
import com.veyra.windows.data.personal.WatchEvent
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.playback.WatchProgressStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KronixRulesTest {
    @Test
    fun contentIdsHeenEnTerug() {
        assertEquals("tmdb:tv:1399:2:5", KronixContentIds.toLocal("tmdb:tv:1399:s2e5"))
        assertEquals("tmdb:tv:1399:s2e5", KronixContentIds.toKronix("tmdb:tv:1399:2:5"))
        assertEquals("tmdb:movie:603", KronixContentIds.toKronix("tmdb:movie:603"))
        assertEquals(KronixRef(1399, false), kronixParseContentId("tmdb:tv:1399:2:5"))
        assertEquals(KronixRef(603, true), kronixParseContentId("tmdb:movie:603"))
        assertNull(kronixParseContentId("local:abc"))
        assertEquals(KronixRef(1399, false), kronixRefOfKey("tmdb-t-1399"))
        assertEquals(KronixRef(603, true), kronixRefOfKey("tmdb-m-603"))
        assertNull(kronixRefOfKey("imdb-tt1"))
    }

    @Test
    fun kijkbeurtIdWordtEenVasteUuidVoorKronix() {
        val local = "tmdb:movie:603@1700000000000-3"
        val first = KronixEventRules.serverId(local)
        assertEquals(first, KronixEventRules.serverId(local))
        assertTrue(Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$").matches(first), first)
        assertNotEquals(local, first)
        assertNotEquals(first, KronixEventRules.serverId("tmdb:movie:603@1700000000001-4"))
        // Een id dat al een UUID is blijft staan (bijvoorbeeld van Kronix of Trakt).
        val uuid = "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEE0001"
        assertEquals(uuid.lowercase(), KronixEventRules.serverId(uuid))
    }

    @Test
    fun alleenEigenBekendeKijkbeurtenGaanNaarKronix() {
        val movie = WatchEvent(
            id = "e1", contentId = "tmdb:movie:603", title = "The Matrix", kind = "movie",
            startedAt = 1_000L, source = WatchEvent.SOURCE_LOCAL,
        )
        assertTrue(KronixEventRules.shouldSend(movie))
        assertTrue(KronixEventRules.shouldSend(movie.copy(source = null)))
        assertFalse(KronixEventRules.shouldSend(movie.copy(source = WatchEvent.SOURCE_TRAKT)))
        assertFalse(KronixEventRules.shouldSend(movie.copy(source = WatchEvent.SOURCE_KRONIX)))
        assertFalse(KronixEventRules.shouldSend(movie.copy(contentId = "local:abc")))
        assertFalse(KronixEventRules.shouldSend(movie.copy(kind = "episode", contentId = "tmdb:tv:1399")))
        val episode = movie.copy(kind = "episode", contentId = "tmdb:tv:1399:2:5")
        assertTrue(KronixEventRules.shouldSend(episode))
        assertEquals(603L, KronixEventRules.tmdbOf("tmdb:movie:603"))
        assertEquals(1399L, KronixEventRules.tmdbOf("tmdb:tv:1399:2:5"))
        assertNull(KronixEventRules.tmdbOf("local:abc"))
        assertEquals(2 to 5, KronixEventRules.seasonEpisode("tmdb:tv:1399:2:5"))
        assertNull(KronixEventRules.seasonEpisode("tmdb:movie:603"))
    }

    @Test
    fun datumsEnAdressen() {
        val parsed = KronixDates.parse("2026-12-27T18:00:00Z")
        assertNotNull(parsed)
        assertEquals("2026-12-27T18:00:00Z", KronixDates.format(parsed))
        assertEquals(parsed, KronixDates.parse(KronixDates.format(parsed)))
        assertNull(KronixDates.parse("geen datum"))
        val code = KronixDeviceCode("d", "ABCD", "/device", 600, 5, "/device?code=ABCD")
        assertEquals("https://stijn-cloud.duckdns.org/device", code.address())
        assertEquals("https://stijn-cloud.duckdns.org/device?code=ABCD", code.addressWithCode())
        val absolute = code.copy(verificationUri = "https://kronix.test/device", verificationUriComplete = null)
        assertEquals("https://kronix.test/device", absolute.addressWithCode())
    }

    @Test
    fun lezersMakenKijkbeurtenEnRijen() {
        val history = JSONObject()
            .put("id", "H1")
            .put("contentID", "tmdb:tv:1399:2:5")
            .put("title", "Pilot")
            .put("kind", "episode")
            .put("startedAt", "2026-12-27T18:00:00Z")
            .put("endedAt", "2026-12-27T18:45:00Z")
            .put("completed", true)
        val item = KronixParsers.historyItem(history)
        assertNotNull(item)
        val event = kronixEventFromHistory(item)
        assertNotNull(event)
        assertEquals("tmdb:tv:1399:2:5", event.contentId)
        assertEquals(2, event.season)
        assertEquals(5, event.episode)
        assertEquals(WatchEvent.SOURCE_KRONIX, event.source)
        assertTrue(event.completed)

        val progress = JSONObject(
            """{"contentID":"tmdb:movie:603","poster":"/art/w342/matrix.jpg","backdrop":"/art/b780/matrix.jpg","value":{"title":"The Matrix","percent":42.5,"completed":false},"updatedAt":"2026-12-27T18:00:00Z"}""",
        )
        val row = KronixParsers.progressRow(progress)
        assertNotNull(row)
        assertEquals(42.5, row.percent)
        assertEquals("The Matrix", row.title)
        assertTrue(row.completed.not())
        assertEquals("/art/w342/matrix.jpg", row.poster)
        assertEquals("/art/b780/matrix.jpg", row.backdrop)

        val library = JSONObject(
            """{"kind":"favorite","key":"tmdb:movie:603","value":{"title":"The Matrix","year":1999,"poster":"https://image.tmdb.org/p.jpg"},"updatedAt":"2026-12-27T18:00:00Z"}""",
        )
        val fav = KronixParsers.libraryRow("favorite", library, 1_000L)
        assertNotNull(fav)
        assertEquals("tmdb:movie:603", fav.contentID)
        assertEquals("The Matrix", fav.title)
        assertNull(KronixParsers.libraryRow("favorite", JSONObject("""{"contentID":"tmdb:movie:603","deleted":true}""")))
    }

    @Test
    fun lezerMaaktHomeRailsMetSeizoensmerken() {
        val body = JSONObject(
            """{"continue":[{"contentID":"tmdb:tv:1399:2:1","title":"House of the Dragon","kind":"episode","season":2,"episode":1,"episodeTitle":"A Son for a Son","percent":42.5,"remainingSeconds":3120,"episodesLeft":7,"seasonMark":"finale","updatedAt":"2026-12-27T18:00:00Z"}],"next":[{"contentID":"tmdb:movie:603","title":"The Matrix","kind":"movie","seasonMark":"premiere"}]}""",
        )
        val rails = KronixParsers.homeRails(body, 5_000L)
        val item = rails.continueItems.single()
        assertEquals("tmdb:tv:1399:2:1", item.contentID)
        assertEquals("House of the Dragon", item.title)
        assertEquals(2, item.season)
        assertEquals(1, item.episode)
        assertEquals("A Son for a Son", item.episodeTitle)
        assertEquals(42.5, item.percent)
        assertEquals(3120.0, item.remainingSeconds)
        assertEquals(7, item.episodesLeft)
        assertEquals("finale", item.seasonMark)
        assertEquals(KronixDates.parse("2026-12-27T18:00:00Z"), item.updatedAt)
        assertEquals("premiere", rails.next.single().seasonMark)
        // Het merkteken hangt aan de titel, niet aan de aflevering: een episode-id valt op "tmdb:tv:1399".
        assertEquals(
            mapOf("tmdb:tv:1399" to "finale", "tmdb:movie:603" to "premiere"),
            rails.seasonMarks(),
        )
        assertNull(KronixHomeRails.titleKey("local:abc"))
        assertNull(KronixHomeRails.titleKey("tmdb:person:5"))
        assertTrue(KronixParsers.homeRails(JSONObject("{}"), 1_000L).continueItems.isEmpty())
    }

    @Test
    fun toestelIdBlijftGelijkNaHerstart() {
        val dir = Files.createTempDirectory("veyra-kronix-device")
        try {
            val file = dir.resolve("kronix-device.json")
            val first = KronixDevice(file).id()
            val second = KronixDevice(file).id()
            assertEquals(first, second)
            assertTrue(first.isNotBlank())
            val headers = KronixDevice(file).headers()
            assertEquals(first, headers["X-Veyra-Device"])
            assertEquals("windows", headers["X-Veyra-Platform"])
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}

class KronixStoreTest {
    private val dir: Path = Files.createTempDirectory("veyra-kronix-store")

    @AfterTest
    fun opruimen() {
        dir.toFile().deleteRecursively()
    }

    @Test
    fun voorkeurenEnTokensBewaren() {
        val vault = FileSecretVault(dir.resolve("vault.json"))
        val store = KronixStore(dir.resolve("kronix.json"), vault)
        assertFalse(store.isLinked)
        assertFalse(store.librarySeeded())
        store.saveCursor(42L)
        store.saveLastSync(9_000L)
        store.setLibrarySeeded(true)
        assertEquals(42L, KronixStore(dir.resolve("kronix.json"), vault).cursor())
        assertEquals(9_000L, store.lastSync())
        assertTrue(store.librarySeeded())

        val tokens = KronixTokens("A", "R", 123_456L, "p1", "default")
        store.saveTokens(tokens)
        assertTrue(store.isLinked)
        assertTrue(store.tokenStorage.read() != null)
        val raw = vault.get("kronix.tokens")
        assertNotNull(raw)
        assertTrue(raw.contains("\"p1\""))
        assertFalse(Files.readString(dir.resolve("kronix.json")).contains("A"))
        store.clearTokens()
        assertFalse(store.isLinked)
        assertNull(store.readTokens())
        assertEquals("Mijn Veyra", store.displayName("default"))
        assertNull(store.displayName(null))
    }

    @Test
    fun wachtrijBewaartEnOntdubbelt() {
        val path = dir.resolve("kronix-outbox.json")
        val box = KronixOutbox(path)
        val event = WatchEvent(
            id = "e1", contentId = "tmdb:movie:603", title = "The Matrix", kind = "movie",
            startedAt = 1_000L, source = WatchEvent.SOURCE_LOCAL,
        )
        box.addEvents(listOf(event))
        box.addEvents(listOf(event))
        assertEquals(1, box.pendingCount())
        box.addRemoval("tmdb:movie:603", 2_000L)
        box.addLibrary(
            listOf(
                KronixLibraryChange("favorite", "tmdb:movie:603", "The Matrix", null, 1_000L, deleted = false),
                KronixLibraryChange("favorite", "tmdb:movie:603", "The Matrix", null, 3_000L, deleted = true),
            ),
        )
        val library = box.pendingLibrary()
        assertEquals(1, library.size)
        assertTrue(library.single().deleted)
        assertEquals(3, box.pendingCount())

        val reopened = KronixOutbox(path)
        assertEquals(1, reopened.pendingEvents().size)
        assertEquals(1, reopened.pendingRemovals().size)
        assertEquals(1, reopened.pendingLibrary().size)
        reopened.removeEvents(setOf("e1"))
        reopened.removeRemovals(reopened.pendingRemovals())
        reopened.removeLibrary(reopened.pendingLibrary())
        assertEquals(0, reopened.pendingCount())
        assertFalse(Files.exists(path))

        // Een wissing van de hele geschiedenis vervangt losse wissingen.
        reopened.addRemoval("tmdb:movie:603", 1_000L)
        reopened.addRemoval("*", 2_000L)
        assertEquals(listOf("*"), reopened.pendingRemovals().map { it.contentID })
        reopened.clear()
        assertEquals(0, reopened.pendingCount())
    }
}

class KronixClientTest {
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
    private val base: String get() = "http://127.0.0.1:${server.address.port}"
    private val paths = ArrayList<String>()
    private val queries = ArrayList<String>()
    private val bodies = ArrayList<String>()
    private val auths = ArrayList<String?>()
    private val devices = ArrayList<String?>()
    private var routed = false

    @AfterTest
    fun opruimen() {
        server.stop(0)
    }

    private fun route(handler: (method: String, path: String, body: String) -> Pair<Int, String>) {
        if (routed) server.removeContext("/")
        routed = true
        server.createContext("/") { exchange ->
            val body = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            val path = exchange.requestURI.path
            paths += path
            queries += exchange.requestURI.query.orEmpty()
            bodies += body
            auths += exchange.requestHeaders.getFirst("Authorization")
            devices += exchange.requestHeaders.getFirst("X-Veyra-Device")
            val (code, text) = handler(exchange.requestMethod, path, body)
            val bytes = text.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private class MemoryStorage(var tokens: KronixTokens?) : KronixTokenStorage {
        override fun read(): KronixTokens? = tokens
        override fun save(tokens: KronixTokens) {
            this.tokens = tokens
        }
        override fun clear() {
            tokens = null
        }
    }

    private fun device(dir: Path): KronixDevice = KronixDevice(dir.resolve("device.json"))

    private fun freshTokens(now: Long = 10_000L) = KronixTokens("A", "R", now + 3_600_000L, "p1", "Stijn")

    @Test
    fun koppelenMetCodeEnProfiel() {
        val dir = Files.createTempDirectory("veyra-kronix-client")
        try {
            val storage = MemoryStorage(null)
            val client = KronixClient(storage, device(dir), base, "cid", clock = { 10_000L })
            route { _, path, _ ->
                when (path) {
                    "/v1/oauth/device/code" -> 200 to """{"device_code":"dc","user_code":"ABCD-EFGH","verification_uri":"/device","verification_uri_complete":"/device?code=ABCD-EFGH","expires_in":600,"interval":5}"""
                    "/v1/oauth/device/token" -> 200 to """{"access_token":"A","refresh_token":"R","expires_in":3600}"""
                    "/v1/dev/me" -> 200 to """{"profiles":[{"id":"p1","name":"Stijn"}]}"""
                    else -> 404 to "{}"
                }
            }
            val code = runBlocking { client.deviceCode() }
            assertEquals("ABCD-EFGH", code.userCode)
            assertEquals("/device", code.verificationUri)
            assertTrue(bodies[0].contains("\"client_id\":\"cid\""))
            assertTrue(bodies[0].contains("profile:read"))
            val tokens = runBlocking { client.pollDeviceToken(code) }
            assertNotNull(tokens)
            assertEquals("p1", tokens.profileID)
            assertEquals("Stijn", tokens.profileName)
            assertTrue(auths.contains("Bearer A"))
            assertNotNull(devices.last())
            assertTrue(bodies[1].contains("\"device_code\":\"dc\""))
            client.signOut()
            assertNull(storage.tokens)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun verlopenTokenVernieuwtEn401ProbeertOpnieuw() {
        val dir = Files.createTempDirectory("veyra-kronix-client")
        try {
            val storage = MemoryStorage(KronixTokens("oud", "R", 0L, "p1", "Stijn"))
            val client = KronixClient(storage, device(dir), base, "cid", clock = { 10_000L })
            var calls = 0
            route { _, path, _ ->
                when (path) {
                    "/v1/oauth/token" -> 200 to """{"access_token":"nieuw","refresh_token":"R2","expires_in":3600}"""
                    "/v1/dev/profiles/p1/library" -> {
                        calls += 1
                        if (auths.last() == "Bearer oud2") 401 to "{}" else 200 to """{"items":[]}"""
                    }
                    else -> 404 to "{}"
                }
            }
            // Een oud token: eerst vernieuwen, dan lezen.
            assertEquals(0, runBlocking { client.libraryRows("favorite").size })
            assertEquals("nieuw", storage.tokens?.accessToken)
            assertEquals("R2", storage.tokens?.refreshToken)
            assertTrue(auths.contains("Bearer nieuw"))

            // Een vers token dat toch 401 krijgt: nog een keer vernieuwen en opnieuw proberen.
            storage.tokens = KronixTokens("oud2", "R2", 1_000_000L, "p1", "Stijn")
            assertEquals(0, runBlocking { client.libraryRows("favorite").size })
            assertEquals(3, calls)
            assertEquals("nieuw", storage.tokens?.accessToken)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun kijkbeurtBevatContractVeldenEnZetAfleveringOm() {
        val dir = Files.createTempDirectory("veyra-kronix-client")
        try {
            val storage = MemoryStorage(freshTokens())
            val client = KronixClient(storage, device(dir), base, "cid", clock = { 10_000L })
            route { _, path, _ ->
                when (path) {
                    "/v1/dev/profiles/p1/events" -> 200 to """{"accepted":1,"duplicates":0}"""
                    else -> 404 to "{}"
                }
            }
            val event = WatchEvent(
                id = "ABC-123", contentId = "tmdb:tv:1399:2:5", title = "Pilot", kind = "episode",
                startedAt = 1_000L, positionSeconds = 120.0, durationSeconds = 600.0,
                source = WatchEvent.SOURCE_LOCAL, completed = false,
            )
            val result = runBlocking { client.pushEvents(listOf(event)) }
            assertEquals(1, result.accepted)
            assertTrue(paths.last().endsWith("/events"))
            val text = bodies.last()
            assertTrue(text.contains("\"tmdb:tv:1399:s2e5\""), text)
            // De server eist een UUID als kijkbeurt-id; de leesbare lokale id wordt vast omgezet.
            assertTrue(text.contains("\"id\":\"${KronixEventRules.serverId("ABC-123")}\""), text)
            assertTrue(text.contains("\"kind\":\"episode\""))
            assertTrue(text.contains("\"origin\":\"local\""))
            assertTrue(text.contains("\"progressPercent\":20"))
            assertEquals("Bearer A", auths.last())
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun gebrekkigePortieGeeftDeSlechteIndexenTerug() {
        val dir = Files.createTempDirectory("veyra-kronix-client")
        try {
            val storage = MemoryStorage(freshTokens())
            val client = KronixClient(storage, device(dir), base, "cid", clock = { 10_000L })
            route { _, _, _ -> 422 to """{"invalid":[{"index":1,"reason":"bad contentID"}]}""" }
            val event = WatchEvent(
                id = "e1", contentId = "tmdb:movie:603", title = "The Matrix", kind = "movie",
                startedAt = 1_000L, source = WatchEvent.SOURCE_LOCAL,
            )
            val error = assertFailsWith<KronixException> { runBlocking { client.pushEvents(listOf(event)) } }
            assertEquals(422, error.status)
            assertEquals(listOf(1), error.invalidIndexes)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun bibliotheekPagineertEnLeestRijen() {
        val dir = Files.createTempDirectory("veyra-kronix-client")
        try {
            val storage = MemoryStorage(freshTokens())
            val client = KronixClient(storage, device(dir), base, "cid", clock = { 10_000L })
            route { _, _, body ->
                if (body.contains("pagina2") || queries.last().contains("after=pagina2")) {
                    200 to """{"items":[{"key":"tmdb:movie:604","value":{"title":"Dune"},"updatedAt":"2026-12-27T18:00:00Z"}]}"""
                } else {
                    200 to """{"items":[{"key":"tmdb:tv:1399:s2e5","value":{"title":"Pilot"},"updatedAt":"2026-12-27T18:00:00Z"}],"next":"pagina2"}"""
                }
            }
            val rows = runBlocking { client.libraryRows("favorite") }
            assertEquals(2, rows.size)
            assertEquals("tmdb:tv:1399:2:5", rows[0].contentID)
            assertEquals("Dune", rows[1].title)
            assertTrue(queries.any { it.contains("kind=favorite") })
            assertTrue(queries.any { it.contains("after=pagina2") })
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun overigeEindpuntenEnLiveFeed() {
        val dir = Files.createTempDirectory("veyra-kronix-client")
        try {
            val storage = MemoryStorage(freshTokens())
            val client = KronixClient(storage, device(dir), base, "cid", clock = { 10_000L })
            route { _, path, _ ->
                when {
                    path.endsWith("/scrobble") -> 200 to "{}"
                    path.endsWith("/removals") -> 200 to "{}"
                    path.endsWith("/library") -> 200 to "{}"
                    path.endsWith("/history") -> 200 to """{"items":[{"id":"H1","contentID":"tmdb:movie:603","title":"The Matrix","kind":"movie","startedAt":"2026-12-27T18:00:00Z","completed":true}],"next":"p2"}"""
                    path.endsWith("/changes") -> 200 to """{"changes":[{"seq":7,"event":{"id":"E1","contentID":"tmdb:tv:1399:s2e5","title":"Pilot","kind":"episode","startedAt":"2026-12-27T18:00:00Z","positionSeconds":10,"durationSeconds":100,"completed":false}},{"seq":8,"removal":{"contentID":"tmdb:movie:603","removedAt":"2026-12-27T18:05:00Z"}}],"nextCursor":8,"hasMore":false}"""
                    else -> 404 to "{}"
                }
            }
            runBlocking {
                client.scrobblePause("tmdb:tv:1399:2:5", "Pilot", 50.0)
                client.removeFromHistory("tmdb:movie:603", 5_000L)
                client.pushLibrary(
                    listOf(
                        KronixLibraryChange(
                            "favorite", "tmdb:movie:603", "The Matrix", null, 5_000L, deleted = false,
                            valueJSON = """{"title":"The Matrix","type":"movie","poster":"https://image.tmdb.org/p.jpg"}""",
                        ),
                        KronixLibraryChange("rating", "tmdb:movie:603", "The Matrix", 8, 5_000L, deleted = false),
                    ),
                )
                val (history, next) = client.history(null, 500)
                assertEquals("p2", next)
                assertEquals("tmdb:movie:603", history.single().contentID)
                val page = client.changes(null, 200, 25)
                assertEquals(8L, page.nextCursor)
                assertEquals(2, page.changes.size)
                assertEquals("tmdb:tv:1399:2:5", page.changes[0].event?.contentID)
                assertEquals("tmdb:movie:603", page.changes[1].removalContentID)
            }
            val scrobble = bodies[0]
            assertTrue(scrobble.contains("tmdb:tv:1399:s2e5"), scrobble)
            assertTrue(scrobble.contains("\"action\":\"pause\""))
            val removal = bodies[1]
            assertTrue(removal.contains("2026-12-27T18:00:00Z") || removal.contains("removedAt"))
            // De bibliotheek draagt alleen de titel en het cijfer: een posteradres in de waarde wordt
            // door de Kronix-server geweigerd (422).
            val library = bodies[2]
            assertTrue(library.contains("\"title\":\"The Matrix\""), library)
            assertTrue(library.contains("\"score\":8"), library)
            assertFalse(library.contains("poster"), library)
            assertFalse(library.contains("://"), library)
            assertEquals("cursor=latest&limit=200&wait=25", queries.last())
            assertTrue(queries.any { it.contains("limit=500") && it.contains("art=0") })
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}

private class FakeKronixApi : KronixApi {
    override val isConfigured: Boolean = true
    override var isAuthenticated: Boolean = false
    var signedOut = false
    var code: KronixDeviceCode? = KronixDeviceCode("dc", "ABCD", "https://kronix.test/device", 600, 5)
    var pollResult: KronixTokens? = KronixTokens("A", "R", 1_000_000_000L, "p1", "Stijn")
    var pollCalls = 0
    val pushedEvents = ArrayList<WatchEvent>()
    val pushedLibrary = ArrayList<KronixLibraryChange>()
    val scrobbles = ArrayList<Triple<String, String, Double>>()
    val removals = ArrayList<String>()
    var historyItems: List<KronixHistoryItem> = emptyList()
    var historyNext: String? = null
    var progressRows: List<KronixProgressRow> = emptyList()
    val libraryRowsByKind = HashMap<String, List<KronixLibraryRow>>()
    var headCursor = 42L
    var feedPage: KronixChangePage? = null
    var feedCursorSeen = ArrayList<Long>()

    override fun signOut() {
        signedOut = true
        isAuthenticated = false
    }

    override suspend fun deviceCode(): KronixDeviceCode = code ?: error("geen code")
    override suspend fun pollDeviceToken(code: KronixDeviceCode): KronixTokens? {
        pollCalls += 1
        return pollResult
    }

    override suspend fun pushEvents(events: List<WatchEvent>): KronixPushResult {
        pushedEvents += events
        return KronixPushResult(events.size, 0)
    }

    override suspend fun scrobblePause(contentID: String, title: String, percent: Double) {
        scrobbles += Triple(contentID, title, percent)
    }

    override suspend fun removeFromHistory(contentID: String, at: Long) {
        removals += contentID
    }

    override suspend fun pushLibrary(changes: List<KronixLibraryChange>) {
        pushedLibrary += changes
    }

    override suspend fun libraryRows(kind: String): List<KronixLibraryRow> = libraryRowsByKind[kind].orEmpty()
    override suspend fun history(before: String?, limit: Int): Pair<List<KronixHistoryItem>, String?> = historyItems to historyNext
    override suspend fun progress(maxRows: Int): List<KronixProgressRow> = progressRows
    override suspend fun changes(after: Long?, limit: Int, wait: Int): KronixChangePage {
        if (after == null) return KronixChangePage(emptyList(), headCursor, false)
        feedCursorSeen += after
        return feedPage ?: KronixChangePage(emptyList(), after, false)
    }
}

class KronixControllerTest {
    private val dir: Path = Files.createTempDirectory("veyra-kronix-controller")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val vault = FileSecretVault(dir.resolve("vault.json"))
    private val store = KronixStore(dir.resolve("kronix.json"), vault)
    private val historyStore = WatchHistoryStore(dir.resolve("history.json"))
    private val progressStore = WatchProgressStore(dir.resolve("progress.json"))
    private val favorites = SavedTitlesStore(dir.resolve("favorites.json"))
    private val watchlist = SavedTitlesStore(dir.resolve("watchlist.json"))
    private val ratings = TitleRatingsStore(dir.resolve("ratings.json"))
    private val hiddenTitles = HiddenTitlesStore(dir.resolve("hidden-titles.json"))
    private val api = FakeKronixApi()

    private fun controller(): KronixController = KronixController(
        store = store,
        historyStore = historyStore,
        progressStore = progressStore,
        favorites = favorites,
        watchlist = watchlist,
        ratings = ratings,
        hiddenTitles = hiddenTitles,
        api = api,
        clock = { 5_000_000L },
        scope = scope,
    )

    @AfterTest
    fun opruimen() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        dir.toFile().deleteRecursively()
    }

    private fun movie(id: Int, title: String) = CatalogItem(
        id = id, kind = MediaKind.Movie, title = title, overview = "", posterPath = null,
        backdropPath = null, year = "1999", rating = 8.0, imdbId = null,
    )

    private fun bookTokens() {
        store.saveTokens(KronixTokens("A", "R", 1_000_000_000L, "p1", "Stijn"))
        api.isAuthenticated = true
    }

    @Test
    fun verborgenTitelsGaanHeenEnWeerNaarKronix() = runBlocking {
        bookTokens()
        hiddenTitles.hide("tmdb:movie:603", "The Matrix")
        api.libraryRowsByKind["hidden"] = listOf(
            KronixLibraryRow("hidden", "tmdb:tv:1399", "Dark", null, 4_000L, null, "tmdb:tv:1399", ""),
        )
        val c = controller()
        hiddenTitles.onLocalChange = { key, title, hidden ->
            if (hidden) c.onHidden(key, title) else c.onUnhidden(key)
        }
        c.sync(full = true)
        // De lokale verberging gaat eenmalig mee en wat Kronix verbergt staat er ook.
        assertTrue(api.pushedLibrary.any { it.kind == "hidden" && it.contentID == "tmdb:movie:603" && !it.deleted })
        assertTrue(hiddenTitles.isHidden(603, isMovie = true))
        assertTrue(hiddenTitles.isHidden(1399, isMovie = false))

        hiddenTitles.unhide("tmdb:movie:603")
        c.flushPending()
        assertTrue(api.pushedLibrary.any { it.kind == "hidden" && it.contentID == "tmdb:movie:603" && it.deleted })
        assertFalse(hiddenTitles.isHidden(603, isMovie = true))
        assertTrue(hiddenTitles.isHidden(1399, isMovie = false))
        c.close()
    }

    @Test
    fun verborgenTitelZonderKoppelingBlijftOnverzondenTotKronixHemHeeft() = runBlocking {
        // Zonder koppeling verbergt de kijker een titel: de keuze blijft lokaal en wordt als
        // onverzonden bewaard, zodat een Kronix-ronde haar niet meteen wist.
        val c = controller()
        hiddenTitles.onLocalChange = { key, title, hidden ->
            if (hidden) c.onHidden(key, title) else c.onUnhidden(key)
        }
        hiddenTitles.hide("tmdb:movie:603", "The Matrix")
        assertEquals(listOf("tmdb:movie:603"), hiddenTitles.load().unsent)
        hiddenTitles.replaceFromKronix(setOf("tmdb:tv:1399"))
        assertTrue(hiddenTitles.isHidden(603, isMovie = true))

        // Na het koppelen gaat de rij mee met de eerste ronde; zodra Kronix hem aanneemt is hij
        // niet langer onverzonden.
        bookTokens()
        c.sync(full = true)
        assertTrue(api.pushedLibrary.any { it.kind == "hidden" && it.contentID == "tmdb:movie:603" })
        assertTrue(hiddenTitles.load().unsent.isEmpty())
        assertTrue(hiddenTitles.isHidden(603, isMovie = true))
        c.close()
    }

    @Test
    fun koppelenBewaartTokensEnDoetMeteenEenRonde() = runBlocking {
        val c = controller()
        c.link()
        assertTrue(store.isLinked)
        assertTrue(c.linked)
        assertEquals(1, api.pollCalls)
        assertEquals("Gekoppeld met Kronix.", c.message)
        assertEquals(42L, store.cursor())
        assertEquals("Stijn", c.profileName)
        api.pollResult = null
        c.close()
    }

    @Test
    fun rondeVerstuurtEigenKijkbeurtEnHaaltDeRestOp() = runBlocking {
        bookTokens()
        val localEvent = WatchEvent(
            id = "lokaal-1", contentId = "tmdb:movie:603", title = "The Matrix", kind = "movie",
            startedAt = 1_000L, positionSeconds = 300.0, durationSeconds = 600.0,
            source = WatchEvent.SOURCE_LOCAL,
        )
        historyStore.merge(listOf(localEvent))
        historyStore.merge(
            listOf(
                WatchEvent(
                    id = "outdated", contentId = "local:abc", title = "Lokaal", kind = "movie",
                    startedAt = 2_000L, source = WatchEvent.SOURCE_LOCAL,
                ),
            ),
        )
        favorites.add(movie(603, "The Matrix"))
        ratings.setRating(movie(603, "The Matrix"), 9)
        api.historyItems = listOf(
            KronixHistoryItem("remote-1", "tmdb:tv:1399:2:5", "Pilot", "episode", 3_000L, 3_600L, true, null),
        )
        api.progressRows = listOf(
            KronixProgressRow(
                "tmdb:movie:605", "Dune", 42.0, false, 4_000L,
                poster = "/art/w342/dune.jpg", backdrop = "/art/b780/dune.jpg",
            ),
        )
        api.libraryRowsByKind["favorite"] = listOf(
            KronixLibraryRow("favorite", "tmdb:movie:604", "Dune", null, 4_000L, "https://image.tmdb.org/p.jpg", "tmdb:movie:604", """{"title":"Dune","year":2021}"""),
        )
        api.libraryRowsByKind["watchlist"] = listOf(
            KronixLibraryRow("watchlist", "tmdb:tv:1399", "Dark", null, 4_000L, null, "tmdb:tv:1399", """{"title":"Dark","year":2017}"""),
        )
        api.libraryRowsByKind["rating"] = listOf(
            KronixLibraryRow("rating", "tmdb:movie:604", "Dune", 8, 4_000L, null, "tmdb:movie:604", """{"title":"Dune","score":8}"""),
        )

        val c = controller()
        var changed = 0
        c.onDataChanged = { changed += 1 }
        c.sync(full = true)

        // Lokale kijkbeurt is verstuurd, de lokale zonder TMDB-id is als afgehandeld gemarkeerd.
        assertEquals(listOf("lokaal-1"), api.pushedEvents.map { it.id })
        assertTrue(historyStore.all().first { it.id == "lokaal-1" }.syncedToKronix)
        assertTrue(historyStore.all().first { it.id == "outdated" }.syncedToKronix)
        // Wat Kronix wist staat er nu ook.
        assertTrue(historyStore.all().any { it.id == "remote-1" && it.source == WatchEvent.SOURCE_KRONIX })
        // De poster en achtergrond die Kronix meegeeft komen op de regel terecht, zodat "Verder kijken" beeld heeft.
        val remoteProgress = progressStore.entry("tmdb:movie:605")
        assertNotNull(remoteProgress)
        assertEquals(KronixConfiguration.baseURL + "/art/w342/dune.jpg", remoteProgress.posterUrl)
        assertEquals(KronixConfiguration.baseURL + "/art/b780/dune.jpg", remoteProgress.backdropUrl)
        // Favorieten: de lokale uit de zaadronde en de Titels uit Kronix.
        assertTrue(favorites.all().any { it.title == "The Matrix" })
        assertTrue(favorites.all().any { it.title == "Dune" })
        assertTrue(watchlist.all().any { it.title == "Dark" })
        assertEquals(8, ratings.ratingById("tmdb-m-604"))
        assertEquals(9, ratings.ratingById("tmdb-m-603"))
        // De eerste ronde stuurt de bestaande lokale lijsten eenmalig mee.
        assertTrue(api.pushedLibrary.any { it.kind == "favorite" && it.contentID == "tmdb:movie:603" && !it.deleted })
        assertTrue(api.pushedLibrary.any { it.kind == "rating" && it.contentID == "tmdb:movie:603" && it.score == 9 })
        assertEquals(0, c.pendingOutbox)
        assertEquals(42L, store.cursor())
        assertEquals(5_000_000L, store.lastSync())
        assertTrue(changed >= 1)
        assertTrue(store.librarySeeded())
    }

    @Test
    fun wijzigingenVanDitToestelGaanNaarDeWachtrijEnKronix() = runBlocking {
        bookTokens()
        val c = controller()
        val film = movie(603, "The Matrix")
        c.onFavorite(film, true)
        c.onWatchlist(film, true)
        c.onRating(film, 8)
        assertEquals(3, c.pendingOutbox)
        c.flushPending()
        assertEquals(0, c.pendingOutbox)
        assertEquals(setOf("favorite", "watchlist", "rating"), api.pushedLibrary.map { it.kind }.toSet())
        assertTrue(api.pushedLibrary.any { it.kind == "favorite" && it.contentID == "tmdb:movie:603" && !it.deleted })
        c.onRating(film, null)
        c.flushPending()
        assertTrue(api.pushedLibrary.any { it.kind == "rating" && it.deleted })
    }

    @Test
    fun geschiedenisWissenGaatAlsWissingNaarKronix() = runBlocking {
        bookTokens()
        val c = controller()
        c.onHistoryCleared()
        assertEquals(1, c.pendingOutbox)
        c.flushPending()
        assertEquals(listOf("*"), api.removals)
        assertEquals(0, c.pendingOutbox)
    }

    @Test
    fun nietBekekenMarkerenGeeftEenWissingPerAfleveringAanKronix() = runBlocking {
        bookTokens()
        val c = controller()
        // Een seizoen "niet bekeken": één wachtrij met de afleveringen die weg moesten.
        c.onUnwatched(listOf("tmdb:tv:1399:1:1", "tmdb:tv:1399:1:2"))
        assertEquals(2, c.pendingOutbox)
        c.flushPending()
        assertEquals(setOf("tmdb:tv:1399:1:1", "tmdb:tv:1399:1:2"), api.removals.toSet())
        assertEquals(0, c.pendingOutbox)
    }

    @Test
    fun pauzeplekAlleenVoorEchteTitelsEnMetDrempels() = runBlocking {
        bookTokens()
        val c = controller()
        c.publishPosition("local:abc", "Lokaal", 50.0)
        c.publishPosition("tmdb:movie:603", "The Matrix", 1.0)
        c.publishPosition("tmdb:movie:603", "The Matrix", 95.0)
        Thread.sleep(100)
        assertTrue(api.scrobbles.isEmpty())
        c.publishPosition("tmdb:movie:603", "The Matrix", 50.0)
        val deadline = System.currentTimeMillis() + 2_000L
        while (api.scrobbles.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertEquals(1, api.scrobbles.size)
        assertEquals("tmdb:movie:603", api.scrobbles.single().first)
        assertEquals(50.0, api.scrobbles.single().third)
        // Te snel opnieuw: geen tweede verzoek.
        c.publishPosition("tmdb:movie:603", "The Matrix", 55.0)
        Thread.sleep(100)
        assertEquals(1, api.scrobbles.size)
    }

    @Test
    fun liveFeedPastKijkbeurtWissingEnBibliotheekToe() = runBlocking {
        bookTokens()
        val c = controller()
        store.setLibrarySeeded(true)
        historyStore.merge(
            listOf(
                WatchEvent(
                    id = "remote-1", contentId = "tmdb:movie:603", title = "The Matrix", kind = "movie",
                    startedAt = 1_000L, source = WatchEvent.SOURCE_KRONIX, syncedToKronix = true,
                ),
                WatchEvent(
                    id = "remote-2", contentId = "tmdb:movie:604", title = "Dune", kind = "movie",
                    startedAt = 2_000L, source = WatchEvent.SOURCE_KRONIX, syncedToKronix = true,
                ),
            ),
        )
        favorites.add(movie(603, "The Matrix"))
        api.libraryRowsByKind["favorite"] = listOf(
            KronixLibraryRow("favorite", "tmdb:movie:605", "Arrival", null, 5_000L, null, "tmdb:movie:605", """{"title":"Arrival"}"""),
        )
        c.applyChanges(
            listOf(
                KronixChange(
                    seq = 1,
                    event = KronixFeedEvent(
                        id = "remote-1", contentID = "tmdb:movie:603", title = "The Matrix", kind = "movie",
                        startedAt = 1_000L, endedAt = 1_000L, positionSeconds = 0.0, durationSeconds = 0.0,
                        completed = true,
                    ),
                    hidden = true,
                ),
                KronixChange(seq = 2, removalContentID = "tmdb:movie:604", removalAt = 3_000L),
                KronixChange(
                    seq = 3,
                    library = KronixLibraryChangedRow(
                        kind = "progress", key = "tmdb:movie:604", contentID = "tmdb:movie:604",
                        deleted = false, percent = 33.0, completed = false, title = "Dune", updatedAt = 6_000L,
                    ),
                ),
                KronixChange(
                    seq = 4,
                    library = KronixLibraryChangedRow(
                        kind = "favorite", key = "tmdb:movie:605", contentID = "tmdb:movie:605",
                        deleted = false, percent = null, completed = false, title = "Arrival", updatedAt = 5_000L,
                    ),
                ),
            ),
        )
        assertNull(historyStore.all().firstOrNull { it.id == "remote-1" })
        assertNull(historyStore.all().firstOrNull { it.id == "remote-2" })
        assertNotNull(progressStore.entry("tmdb:movie:604"))
        assertTrue(favorites.all().any { it.title == "Arrival" })
        assertFalse(favorites.all().any { it.title == "The Matrix" })

        c.applyChanges(
            listOf(
                KronixChange(seq = 5, removalContentID = "*", removalAt = 7_000L),
            ),
        )
        assertTrue(historyStore.all().none { it.source == WatchEvent.SOURCE_KRONIX })
    }

    @Test
    fun verbindingVerbrekenBewaartLokaleGegevensEnWistWachtrij() = runBlocking {
        bookTokens()
        val c = controller()
        favorites.add(movie(603, "The Matrix"))
        historyStore.merge(
            listOf(
                WatchEvent(
                    id = "e1", contentId = "tmdb:movie:603", title = "The Matrix", kind = "movie",
                    startedAt = 1_000L, source = WatchEvent.SOURCE_LOCAL,
                ),
            ),
        )
        c.onFavorite(movie(604, "Dune"), true)
        c.disconnect()
        assertTrue(api.signedOut)
        assertFalse(c.linked)
        assertFalse(store.isLinked)
        assertEquals(0, c.pendingOutbox)
        assertEquals(1, favorites.all().size)
        assertEquals(1, historyStore.all().size)
        assertEquals("Kronix is ontkoppeld.", c.message)
    }

    @Test
    fun favorietenKrijgenHunRelatieveKronixPoster() = runBlocking {
        bookTokens()
        store.setLibrarySeeded(true)
        api.libraryRowsByKind["favorite"] = listOf(
            KronixLibraryRow(
                kind = "favorite", contentID = "tmdb:movie:604", title = "Dune", score = null, updatedAt = 4_000L,
                poster = "/art/w342/abc.jpg", key = "tmdb:movie:604", valueJSON = """{"title":"Dune"}""",
            ),
        )
        val c = controller()
        c.sync(full = false)
        val dune = favorites.all().single { it.title == "Dune" }
        assertTrue(dune.posterUrl?.startsWith(KronixConfiguration.baseURL + "/art/") == true, dune.posterUrl)
        c.close()
    }

    @Test
    fun eigenFavorietHoudtZijnPosterInDeWachtrij() = runBlocking {
        bookTokens()
        store.setLibrarySeeded(true)
        val film = movie(603, "The Matrix").copy(posterUrlOverride = "https://image.tmdb.org/p.jpg")
        favorites.add(film)
        val c = controller()
        c.onFavorite(film, true)
        c.applyChanges(
            listOf(
                KronixChange(
                    seq = 1,
                    library = KronixLibraryChangedRow(
                        kind = "favorite", key = "tmdb:movie:603", contentID = "tmdb:movie:603",
                        deleted = false, percent = null, completed = false, title = "The Matrix", updatedAt = 6_000L,
                    ),
                ),
            ),
        )
        assertEquals(
            "https://image.tmdb.org/p.jpg",
            favorites.all().single { it.title == "The Matrix" }.posterUrl,
        )
        assertEquals(0, c.pendingOutbox)
        c.close()
    }
}
