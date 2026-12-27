package com.veyra.windows.data.kronix

import com.sun.net.httpserver.HttpServer
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KronixSocialRuleTest {
    private val jan = KronixPerson("jan", "Jan")
    private val els = KronixPerson("els", "Els")

    private fun activity(
        id: String,
        type: String = "watched",
        friend: KronixPerson = jan,
        at: Long = 1_000L,
        contentID: String = "tmdb:movie:603",
        title: String = "Titel",
        score: Int? = null,
    ) = KronixActivity(
        id = id,
        type = type,
        friend = friend,
        at = at,
        contentID = contentID,
        title = title,
        score = score,
    )

    @Test
    fun activiteitGroepeertPerVriendEnPerSerie() {
        val items = listOf(
            activity("1", contentID = "tmdb:tv:1396:1:1", title = "Breaking Bad"),
            activity("2", contentID = "tmdb:tv:1396:1:2", title = "Breaking Bad"),
            activity("3", type = "review", contentID = "tmdb:movie:603", title = "The Matrix", score = 8),
            activity("4", friend = els, contentID = "tmdb:movie:13", title = "Forrest Gump"),
            activity("5", friend = els, contentID = "tmdb:tv:1396:1:3", title = "Breaking Bad"),
        )
        val groups = KronixSocialRule.groupByFriend(items)
        assertEquals(listOf("jan", "els"), groups.map { it.friend.handle })
        assertEquals(2, groups[0].rows.size)
        // Twee afleveringen van dezelfde serie bij dezelfde vriend: één regel met beide afleveringen.
        assertEquals(setOf("tmdb:tv:1396:1:1", "tmdb:tv:1396:1:2"), groups[0].rows[0].episodes)
        assertTrue(groups[0].rows[1].episodes.isEmpty())
        // Elke vriend heeft zijn eigen regel voor dezelfde serie.
        assertEquals(setOf("tmdb:tv:1396:1:3"), groups[1].rows[1].episodes)
        assertEquals(2, groups[1].rows.size)
    }

    @Test
    fun afleveringVanSeriesWordtGeenEigenRegel() {
        val items = listOf(
            activity("1", contentID = "tmdb:tv:1396:1:1", title = "Breaking Bad"),
            activity("2", contentID = "tmdb:tv:1396:1:2", title = "Breaking Bad"),
            activity("3", contentID = "tmdb:tv:1396:1:3", title = "Breaking Bad"),
        )
        val rows = KronixSocialRule.groupByFriend(items).single().rows
        assertEquals(1, rows.size)
        assertEquals(3, rows.single().episodes.size)
    }

    @Test
    fun posterAdresKomtVanDeEigenServerOfIsAlVolledig() {
        assertEquals("https://kronix.test/art/abc.jpg", KronixSocialRule.posterUrl("/art/abc.jpg", "https://kronix.test"))
        assertEquals("https://kronix.test/art/abc.jpg", KronixSocialRule.posterUrl("art/abc.jpg", "https://kronix.test/"))
        assertEquals("https://image.tmdb.org/t/p/w500/x.jpg", KronixSocialRule.posterUrl("https://image.tmdb.org/t/p/w500/x.jpg"))
        assertNull(KronixSocialRule.posterUrl(null))
        assertNull(KronixSocialRule.posterUrl("  "))
    }

    @Test
    fun mediaItemMaaktFilmSerieEnAfleveringTotTitel() {
        val movie = KronixSocialRule.mediaItem("tmdb:movie:603", "The Matrix", "/art/m.jpg", "https://kronix.test")
        assertNotNull(movie)
        assertEquals(603, movie.id)
        assertEquals(MediaKind.Movie, movie.kind)
        assertEquals("The Matrix", movie.title)
        assertEquals("https://kronix.test/art/m.jpg", movie.posterUrl())

        val episode = KronixSocialRule.mediaItem("tmdb:tv:1396:1:2", "Pilot", "https://image.tmdb.org/t/p/w500/p.jpg")
        assertNotNull(episode)
        assertEquals(1396, episode.id)
        assertEquals(MediaKind.Series, episode.kind)

        assertNull(KronixSocialRule.mediaItem("musicvideo:itunes:1", "Clip", null))
        assertNull(KronixSocialRule.mediaItem("tmdb:person:5", "Persoon", null))
        assertNull(KronixSocialRule.mediaItem("tmdb:movie:0", "Nul", null))
    }

    @Test
    fun posterVanEenAndereHostWordtNietGebruikt() {
        val item = KronixSocialRule.mediaItem("tmdb:movie:603", "The Matrix", "https://kwaad.example/x.jpg", "https://kronix.test")
        assertNotNull(item)
        assertNull(item.posterUrl())
    }

    @Test
    fun contentIdVanTitelEnRegels() {
        val movie = CatalogItem(603, MediaKind.Movie, "The Matrix", "", null, null, null, null, null)
        assertEquals("tmdb:movie:603", KronixSocialRule.contentIDFor(movie))
        val series = CatalogItem(1396, MediaKind.Series, "Breaking Bad", "", null, null, null, null, null)
        assertEquals("tmdb:tv:1396", KronixSocialRule.contentIDFor(series))
        assertNull(KronixSocialRule.contentIDFor(CatalogItem(0, MediaKind.Movie, "Geen", "", null, null, null, null, null)))

        assertEquals("Beoordeeld met een 8", KronixSocialRule.activityLine(activity("1", type = "review", score = 8), 0))
        assertEquals("Recensie geschreven", KronixSocialRule.activityLine(activity("1", type = "review"), 0))
        assertEquals("Met je gedeeld", KronixSocialRule.activityLine(activity("1", type = "share"), 0))
        assertEquals("Gekeken", KronixSocialRule.activityLine(activity("1"), 1))
        assertEquals("3 afleveringen gekeken", KronixSocialRule.activityLine(activity("1"), 3))

        val share = KronixShare(
            id = "s1", owner = jan, with = els, kind = "list", key = "l1", name = "Horror",
            canEdit = true,
        )
        assertEquals("Van Jan · Lijst · Meewerken", KronixSocialRule.shareMeta("Van", share))
        assertEquals("Met Els · Lijst · Meewerken", KronixSocialRule.shareMeta("Met", share))
        assertEquals("Van Jan · Collectie", KronixSocialRule.shareMeta("Van", share.copy(kind = "collection", canEdit = false)))

        assertEquals("Vergelijken staat aan", KronixSocialRule.tasteStatus(true, true))
        assertEquals("Wacht tot je vriend het ook aanzet.", KronixSocialRule.tasteStatus(true, false))
        assertEquals("Je vriend heeft het al aangezet.", KronixSocialRule.tasteStatus(false, true))
        assertEquals("Uit", KronixSocialRule.tasteStatus(false, false))
    }

    @Test
    fun verwijderRegelKiestAanbevelingOfAlleenLokaal() {
        val recommendation = KronixRecommendation(
            id = "r1", from = jan, to = els, contentID = "tmdb:movie:603", title = "The Matrix",
        )
        assertEquals("r1", KronixSocialRule.recommendationIDFor("tmdb:movie:603", listOf(recommendation)))
        assertNull(KronixSocialRule.recommendationIDFor("tmdb:movie:13", listOf(recommendation)))
    }
}

class KronixSocialParsersTest {
    @Test
    fun leestVriendenAanbevelingenEnActiviteit() {
        val friends = KronixSocialParsers.friends(
            JSONObject(
                """{"friends":[{"handle":"jan","displayName":"Jan"},{"handle":"els"},{"displayName":"Zonder handle"}]}""",
            ),
        )
        assertEquals(listOf(KronixPerson("jan", "Jan"), KronixPerson("els", "els")), friends)

        val recommendations = KronixSocialParsers.recommendations(
            JSONObject(
                """{"items":[{"id":"r1","contentID":"tmdb:movie:603","from":{"handle":"jan","displayName":"Jan"},
                   "to":{"handle":"stijn","displayName":"Stijn"},"title":"The Matrix","poster":"/art/m.jpg",
                   "note":"Kijk dit","createdAt":"2026-12-20T20:00:00Z","read":false}]}""",
            ),
        )
        val rec = recommendations.single()
        assertEquals("r1", rec.id)
        assertEquals("Jan", rec.from.displayName)
        assertEquals("Kijk dit", rec.note)
        assertEquals("2026-12-20T20:00:00Z", KronixDates.format(rec.createdAt))
        assertFalse(rec.read)

        val activity = KronixSocialParsers.activities(
            JSONObject(
                """{"items":[{"type":"review","friend":{"handle":"jan","displayName":"Jan"},
                   "at":"2026-12-21T10:00:00Z","contentID":"tmdb:movie:603","title":"The Matrix","score":8,
                   "reviewID":"rev1"},{"type":"watched","friend":{"handle":"jan"},
                   "at":"2026-12-21T11:00:00Z","contentID":"tmdb:tv:1396:1:1","title":"Pilot"},
                   {"type":"watched","friend":{"handle":"jan"}}]}""",
            ),
        )
        assertEquals(2, activity.size)
        val review = activity[0]
        assertEquals("0-review-jan", review.id)
        assertEquals(8, review.score)
        assertEquals("rev1", review.reviewID)
        assertEquals("1-watched-jan", activity[1].id)
    }

    @Test
    fun leestGedeeldeLijstenMetHoesEnSmaak() {
        val shares = KronixSocialParsers.shares(
            JSONObject(
                """{"items":[{"id":"s1","owner":{"handle":"jan","displayName":"Jan"},"with":{"handle":"stijn","displayName":"Stijn"},
                   "kind":"list","key":"l1","name":"Horror","canEdit":true,"logo":"/art/logo.png","artwork":"/art/cover.jpg",
                   "artworkX":0.5,"artworkY":0.25,"artworkZoom":1.4,"listKind":"musicvideo","sort":"title"}]}""",
            ),
        )
        val share = shares.single()
        assertEquals("s1", share.id)
        assertTrue(share.canEdit)
        assertEquals("/art/logo.png", share.logo)
        assertEquals(0.5, share.artworkX)
        assertEquals(1.4, share.artworkZoom)
        assertTrue(share.isMusicVideoList)
        assertEquals("title", share.sort)

        val content = KronixSocialParsers.sharedContent(
            JSONObject(
                """{"share":{"owner":{"handle":"jan","displayName":"Jan"},"with":{"handle":"stijn","displayName":"Stijn"},
                   "kind":"list","key":"l1","name":"Horror"},"canEdit":true,
                   "entries":[{"contentID":"musicvideo:itunes:1","title":"Madball","artist":"Madball","year":2005,
                   "logo":"/art/logo.png","addedBy":"Jan","mine":true},
                   {"contentID":"tmdb:movie:603","title":"The Matrix","addedBy":"Jan","mine":false}]}""",
            ),
            "s1",
        )
        assertNotNull(content)
        assertEquals("s1", content.share.id)
        assertTrue(content.canEdit)
        assertEquals("Madball · 2005", content.entries[0].credits)
        assertEquals("/art/logo.png", content.entries[0].logo)
        assertTrue(content.entries[0].mine)
        assertEquals("", content.entries[1].credits)

        val consents = KronixSocialParsers.tasteConsents(
            JSONObject("""{"items":[{"friend":{"handle":"jan","displayName":"Jan"},"mine":true,"theirs":false}]}"""),
        )
        assertEquals(KronixTasteConsent(KronixPerson("jan", "Jan"), true, false), consents.single())

        val match = KronixSocialParsers.tasteMatch(
            JSONObject(
                """{"score":72,"genres":["Thriller","Sciencefiction"],
                   "watchlist":[{"contentID":"tmdb:movie:603","title":"The Matrix","poster":"/art/m.jpg"}],
                   "liked":[]}""",
            ),
        )
        assertEquals(72, match.score)
        assertEquals(listOf("Thriller", "Sciencefiction"), match.genres)
        assertEquals("tmdb:movie:603", match.watchlist.single().contentID)
        assertTrue(match.liked.isEmpty())
    }
}

class KronixSocialAlertsTest {
    private val jan = KronixPerson("jan", "Jan")
    private val els = KronixPerson("els", "Els")

    private fun rec(
        id: String,
        contentID: String = "tmdb:movie:603",
        title: String = "The Matrix",
        at: Long = 1_000L,
        read: Boolean = false,
        from: KronixPerson = jan,
        note: String = "",
    ) = KronixRecommendation(id, from, els, contentID, title, note = note, createdAt = at, read = read)

    @Test
    fun eersteRondeZetAlleenDeLat() {
        val plan = KronixSocialAlerts.plan(listOf(rec("r1", at = 500L)), baseline = null, knownIDs = emptySet())
        assertNotNull(plan)
        assertTrue(plan.items.isEmpty())
        assertEquals(500L, plan.since)
    }

    @Test
    fun nieuweAanbevelingWordtGemeldEnOnthouden() {
        val inbox = listOf(rec("r1", at = 500L), rec("r2", contentID = "tmdb:movie:13", title = "Forrest Gump", at = 2_000L, note = "Kijk dit"))
        val first = KronixSocialAlerts.plan(inbox, baseline = 500L, knownIDs = setOf("r1"))
        assertNotNull(first)
        val item = first.items.single()
        assertEquals("kronix-social-r2", item.key)
        assertEquals("Forrest Gump", item.title)
        assertEquals("Aanbevolen door Jan: Kijk dit", item.body)
        assertEquals(2_000L, first.since)
        assertTrue(first.knownIDs.contains("r2"))

        // Zelfde inbox een ronde later: niets nieuws.
        assertNull(KronixSocialAlerts.plan(inbox, baseline = first.since, knownIDs = first.knownIDs.toSet()))
        // Al gelezen aanbevelingen tellen niet mee.
        assertNull(
            KronixSocialAlerts.plan(
                listOf(rec("r3", at = 3_000L, read = true)),
                baseline = first.since,
                knownIDs = first.knownIDs.toSet(),
            ),
        )
    }

    @Test
    fun meerDanDrieOpEenAvondWordtEenSamenvatting() {
        val items = (1..4).map { index ->
            rec("r$index", contentID = "tmdb:movie:$index", title = "Titel $index", at = 2_000L + index)
        }
        val plan = KronixSocialAlerts.plan(items, baseline = 1_000L, knownIDs = emptySet())
        assertNotNull(plan)
        val item = plan.items.single()
        assertEquals("Jan beveelt je 4 titels aan", item.title)
        assertEquals("Tik om ze te bekijken.", item.body)
    }

    @Test
    fun privéGemarkeerdeTitelBlijftUitDeMelding() {
        val plan = KronixSocialAlerts.plan(
            listOf(rec("r1", title = "Geheime titel", at = 2_000L, note = "Kijk dit")),
            baseline = 1_000L,
            knownIDs = emptySet(),
            hidden = { it == "Geheime titel" },
        )
        assertNotNull(plan)
        val item = plan.items.single()
        assertEquals("Veyra", item.title)
        assertEquals("Er is een aanbeveling voor je.", item.body)
        assertFalse(item.body.contains("Geheime titel"))
        assertFalse(item.body.contains("Kijk dit"))
    }
}

class KronixSocialPrefsTest {
    @Test
    fun verborgenTitelsRegelsEnMeldingLatOverlevenEenHerstart() {
        val dir = Files.createTempDirectory("veyra-social-prefs")
        try {
            val file = dir.resolve("kronix-social.json")
            val prefs = KronixSocialPrefs(file)
            assertTrue(prefs.hiddenIDs().isEmpty())
            assertFalse(prefs.rulesAccepted())
            assertNull(prefs.alertSince("jan"))

            assertTrue(prefs.hide("tmdb:movie:603"))
            assertFalse(prefs.hide("tmdb:movie:603"))
            prefs.acceptRules()
            prefs.saveAlert("jan", 2_000L, listOf("r1", "r2"))

            val reopened = KronixSocialPrefs(file)
            assertEquals(setOf("tmdb:movie:603"), reopened.hiddenIDs())
            assertTrue(reopened.rulesAccepted())
            assertEquals(2_000L, reopened.alertSince("jan"))
            assertEquals(setOf("r1", "r2"), reopened.alertIDs("jan"))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}

private class FakeSocialApi : KronixSocialApi {
    var handle: String? = "stijn"
    var forbidden = false
    var forbiddenOn: String? = null
    var friendsList: List<KronixPerson> = listOf(KronixPerson("jan", "Jan"))
    var inboxList: List<KronixRecommendation> = emptyList()
    var sharedWithMeList: List<KronixShare> = emptyList()
    var sharedByMeList: List<KronixShare> = emptyList()
    var activityItems: List<KronixActivity> = emptyList()
    val contents = HashMap<String, KronixSharedContent>()
    val deleted = ArrayList<String>()
    val recommendationCalls = ArrayList<Triple<String, String, String>>()
    val readCalls = ArrayList<String>()
    val reports = ArrayList<Pair<String, String>>()
    val blocked = ArrayList<String>()
    val unshared = ArrayList<String>()
    val addedEntries = ArrayList<Pair<String, String>>()
    val removedEntries = ArrayList<Pair<String, String>>()
    val patchedLists = HashMap<String, JSONObject>()
    var addEntryConflict = false
    var consents: List<KronixTasteConsent> = emptyList()
    var match: KronixTasteMatch = KronixTasteMatch()
    val consentCalls = ArrayList<Pair<String, Boolean>>()
    var activityCalls = 0

    private fun gate() {
        if (forbidden || forbiddenOn == "all") throw KronixException("Geen rechten", status = 403, forbidden = true)
    }

    override suspend fun socialHandle(): String? {
        gate()
        return handle
    }

    override suspend fun friends(): List<KronixPerson> {
        gate()
        return friendsList
    }

    override suspend fun socialActivity(): List<KronixActivity> {
        gate()
        activityCalls += 1
        return activityItems
    }

    override suspend fun tasteConsents(): List<KronixTasteConsent> = consents

    override suspend fun setTasteConsent(handle: String, on: Boolean) {
        consentCalls += handle to on
    }

    override suspend fun tasteMatch(handle: String): KronixTasteMatch = match

    override suspend fun recommendations(sent: Boolean): List<KronixRecommendation> = if (sent) emptyList() else inboxList

    override suspend fun recommend(to: String, contentID: String, note: String) {
        gate()
        recommendationCalls += Triple(to, contentID, note)
    }

    override suspend fun markRecommendationRead(id: String) {
        readCalls += id
    }

    override suspend fun deleteRecommendation(id: String) {
        deleted += id
    }

    override suspend fun block(handle: String) {
        gate()
        blocked += handle
    }

    override suspend fun report(kind: String, ref: String) {
        gate()
        reports += kind to ref
    }

    override suspend fun shares(incoming: Boolean): List<KronixShare> = if (incoming) sharedWithMeList else sharedByMeList

    override suspend fun share(kind: String, key: String, with: String) {
        gate()
    }

    override suspend fun unshare(id: String) {
        unshared += id
    }

    override suspend fun sharedContent(id: String): KronixSharedContent =
        contents[id] ?: throw KronixException("Gedeelde lijst ontbreekt.", status = 422)

    override suspend fun addSharedEntry(
        id: String,
        contentID: String,
        title: String?,
        artist: String?,
        year: Int?,
        clearLogo: String?,
        artwork: String?,
        kind: String?,
    ) {
        if (addEntryConflict) throw KronixException("staat al", status = 409)
        addedEntries += id to contentID
    }

    override suspend fun editSharedList(id: String, patch: JSONObject) {
        patchedLists[id] = patch
    }

    override suspend fun removeSharedEntry(id: String, contentID: String) {
        removedEntries += id to contentID
    }
}

class KronixSocialControllerTest {
    private val jan = KronixPerson("jan", "Jan")
    private val els = KronixPerson("els", "Els")
    private val dir: Path = Files.createTempDirectory("veyra-social-controller")
    private val prefs by lazy { KronixSocialPrefs(dir.resolve("kronix-social.json")) }

    @AfterTest
    fun opruimen() {
        dir.toFile().deleteRecursively()
    }

    private fun controller(
        api: FakeSocialApi,
        active: () -> Boolean = { true },
        now: () -> Long = { 1_000L },
    ): KronixSocialController = KronixSocialController(api = api, active = active, prefs = prefs, now = now)

    private fun share(
        id: String,
        owner: KronixPerson = jan,
        with: KronixPerson = els,
        canEdit: Boolean = true,
    ) = KronixShare(id = id, owner = owner, with = with, kind = "list", key = "l$id", name = "Horror", canEdit = canEdit)

    @Test
    fun rondeVultStaatEnDePlankGedeeld() = runBlocking {
        val api = FakeSocialApi()
        api.inboxList = listOf(
            KronixRecommendation("r1", jan, els, "tmdb:movie:603", "The Matrix", "/art/m.jpg", createdAt = 500L),
        )
        val listShare = share("s1")
        api.sharedWithMeList = listOf(listShare)
        api.sharedByMeList = listOf(share("s2", owner = els, with = jan))
        api.contents["s1"] = KronixSharedContent(
            listShare,
            listOf(
                KronixSharedEntry("tmdb:movie:603", "The Matrix", "/art/m.jpg"),
                KronixSharedEntry("tmdb:movie:13", "Forrest Gump", "/art/f.jpg", addedBy = "Jan"),
            ),
            canEdit = true,
        )
        val controller = controller(api)
        controller.refresh()

        assertTrue(controller.loaded)
        assertEquals("stijn", controller.handle)
        assertEquals(listOf(jan), controller.friends)
        assertEquals(1, controller.unreadCount)
        assertEquals(1, controller.sharedWithMe.size)
        assertEquals(1, controller.sharedByMe.size)
        // Eerst de aanbeveling, dan de titel uit de lijst; dezelfde titel staat er maar één keer.
        assertEquals(listOf("tmdb:movie:603", "tmdb:movie:13"), controller.sharedItems.map { it.contentID })
        assertEquals("Jan", controller.sharedItems.first().from)
        assertTrue(controller.sharedItems.first().isNew)
        assertFalse(controller.sharedItems[1].isNew)

        controller.markRead(controller.inbox.single())
        assertEquals(1, api.readCalls.size)
        assertEquals("r1", api.readCalls.single())
        assertEquals(0, controller.unreadCount)
        assertFalse(controller.sharedItems.first().isNew)
    }

    @Test
    fun nieuweAanbevelingGaatDeDeurUitMaarNietDeEersteRonde() = runBlocking {
        val api = FakeSocialApi()
        api.inboxList = listOf(
            KronixRecommendation("r1", jan, els, "tmdb:movie:603", "The Matrix", createdAt = 1_000L),
        )
        val controller = controller(api)
        val sent = ArrayList<String>()
        controller.onNotify = { sent += it.title }
        controller.refresh()
        // De eerste ronde zet alleen de lat: wat er toen al stond is geen nieuws.
        assertTrue(sent.isEmpty())

        api.inboxList = api.inboxList + KronixRecommendation(
            id = "r2", from = jan, to = els, contentID = "tmdb:movie:13", title = "Forrest Gump",
            note = "Kijk dit", createdAt = 2_000L,
        )
        controller.refresh()
        assertEquals(listOf("Forrest Gump"), sent)
        controller.refresh()
        assertEquals(listOf("Forrest Gump"), sent)
    }

    @Test
    fun aanbevelingVerwijderenGaatNaarKronixEnTitellijstBlijftLokaal() = runBlocking {
        val api = FakeSocialApi()
        api.inboxList = listOf(
            KronixRecommendation("r1", jan, els, "tmdb:movie:603", "The Matrix", createdAt = 500L),
        )
        val listShare = share("s1")
        api.sharedWithMeList = listOf(listShare)
        api.contents["s1"] = KronixSharedContent(
            listShare,
            listOf(KronixSharedEntry("tmdb:movie:13", "Forrest Gump")),
            canEdit = false,
        )
        val controller = controller(api)
        controller.refresh()
        val recItem = controller.sharedItems.first { it.contentID == "tmdb:movie:603" }
        controller.hideSharedItem(recItem)
        assertEquals(listOf("r1"), api.deleted)
        assertTrue(controller.inbox.isEmpty())

        val listItem = controller.sharedItems.first { it.contentID == "tmdb:movie:13" }
        controller.hideSharedItem(listItem)
        // Een titel uit een lijst van een vriend gaat niet bij Kronix weg, alleen lokaal.
        assertEquals(listOf("r1"), api.deleted)
        assertTrue(controller.sharedItems.isEmpty())
        controller.refresh()
        assertTrue(controller.sharedItems.isEmpty())
        assertTrue("tmdb:movie:13" in prefs.hiddenIDs())
    }

    @Test
    fun meldenBlokkerenEnOpnieuwKoppelen() = runBlocking {
        val api = FakeSocialApi()
        api.inboxList = listOf(
            KronixRecommendation("r1", jan, els, "tmdb:movie:603", "The Matrix", createdAt = 500L),
        )
        api.sharedWithMeList = listOf(share("s1"))
        api.sharedByMeList = listOf(share("s2", owner = els, with = jan))
        api.activityItems = listOf(
            KronixActivity("a1", "watched", jan, 1_000L, "tmdb:movie:603", "The Matrix"),
        )
        val controller = controller(api)
        controller.refresh()
        controller.refreshActivity()

        assertEquals("Gemeld. De beheerder van je Kronix-server kijkt ernaar.", controller.report("recommendation", "r1"))
        assertEquals(listOf("recommendation" to "r1"), api.reports)

        assertNull(controller.block(jan))
        assertEquals(listOf("jan"), api.blocked)
        assertTrue(controller.friends.isEmpty())
        assertTrue(controller.inbox.isEmpty())
        assertTrue(controller.sharedWithMe.isEmpty())
        assertTrue(controller.sharedByMe.isEmpty())
        assertTrue(controller.activity.isEmpty())
        assertTrue(controller.sharedItems.isEmpty())

        api.forbidden = true
        assertNotNull(controller.recommend("tmdb:movie:603", els, ""))
        assertTrue(controller.needsRelink)
        controller.reset()
        assertNull(controller.handle)
        assertFalse(controller.loaded)
        assertFalse(controller.needsRelink)
    }

    @Test
    fun sociaalProfielUitEnGeenVerbindingGevenEenRustigeStand() = runBlocking {
        val api = FakeSocialApi()
        api.handle = null
        val controller = controller(api)
        controller.refresh()
        assertTrue(controller.loaded)
        assertFalse(controller.isEnabled)
        assertTrue(controller.sharedItems.isEmpty())

        var active = false
        val api2 = FakeSocialApi()
        val inactive = controller(api2, active = { active })
        inactive.refresh()
        assertFalse(inactive.loaded)
        active = true
        inactive.refresh()
        assertTrue(inactive.loaded)
        assertTrue(inactive.isEnabled)
    }

    @Test
    fun activiteitHoogstensEensPerVijfMinutenEnAltijdVersVoorHetScherm() = runBlocking {
        val api = FakeSocialApi()
        api.activityItems = listOf(KronixActivity("a1", "watched", jan, 1_000L, "tmdb:movie:603", "The Matrix"))
        var clock = 0L
        val controller = controller(api, now = { clock })
        controller.refreshActivity()
        assertEquals(1, api.activityCalls)
        clock = 60_000L
        controller.refreshActivity()
        assertEquals(1, api.activityCalls)
        clock = 300_001L
        controller.refreshActivity()
        assertEquals(2, api.activityCalls)

        controller.activityNow()
        assertEquals(3, api.activityCalls)
    }

    @Test
    fun gedeeldeLijstBewerkenToevoegenEnWeghalen() = runBlocking {
        val api = FakeSocialApi()
        val listShare = share("s1")
        api.sharedWithMeList = listOf(listShare, share("s3", canEdit = false))
        val controller = controller(api)
        controller.refresh()
        assertNull(controller.addEntry(listShare, "tmdb:movie:603"))
        assertEquals(listOf("s1" to "tmdb:movie:603"), api.addedEntries)
        api.addEntryConflict = true
        // Staat al op de lijst: geen fout voor de kijker.
        assertNull(controller.addEntry(listShare, "tmdb:movie:603"))
        assertNull(controller.removeEntry(listShare, "tmdb:movie:603"))
        assertEquals(listOf("s1" to "tmdb:movie:603"), api.removedEntries)
        assertNull(controller.editList(listShare, JSONObject().put("name", "Nieuwe naam")))
        assertEquals("Nieuwe naam", api.patchedLists["s1"]?.optString("name"))
        assertEquals(listOf("s1"), controller.editableShares.map { it.id })
    }

    @Test
    fun smaakVergelijkenGaatViaDeClient() = runBlocking {
        val api = FakeSocialApi()
        api.consents = listOf(KronixTasteConsent(jan, mine = false, theirs = true))
        api.match = KronixTasteMatch(score = 70, genres = listOf("Thriller"))
        val controller = controller(api)
        assertEquals(api.consents, controller.tasteConsents())
        controller.setTasteConsent("jan", true)
        assertEquals(listOf("jan" to true), api.consentCalls)
        assertEquals(70, controller.tasteMatch("jan").score)
    }
}

class KronixSocialClientTest {
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
    private val base: String get() = "http://127.0.0.1:${server.address.port}"
    private val calls = ArrayList<Triple<String, String, String>>()
    private val bodies = ArrayList<String>()
    private val auths = ArrayList<String?>()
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
            val query = exchange.requestURI.query.orEmpty()
            calls += Triple(exchange.requestMethod, path, query)
            bodies += body
            auths += exchange.requestHeaders.getFirst("Authorization")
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

    private fun client(dir: Path): KronixClient = KronixClient(
        storage = MemoryStorage(KronixTokens("A", "R", 1_000_000_000L, "p1", "Stijn")),
        device = KronixDevice(dir.resolve("device.json")),
        baseURL = base,
        clientID = "cid",
        clock = { 10_000L },
    )

    @Test
    fun socialeLeesroutesLeverenDeModellen() = runBlocking {
        val dir = Files.createTempDirectory("veyra-social-client")
        try {
            route { _, path, _ ->
                when (path) {
                    "/v1/dev/social/me" -> 200 to """{"enabled":true,"handle":"stijn"}"""
                    "/v1/dev/social/friends" -> 200 to """{"friends":[{"handle":"jan","displayName":"Jan"}]}"""
                    "/v1/dev/social/activity" -> 200 to """{"items":[{"type":"watched","friend":{"handle":"jan","displayName":"Jan"},"at":"2026-12-20T10:00:00Z","contentID":"tmdb:movie:603","title":"The Matrix"}]}"""
                    "/v1/dev/social/recommendations" -> 200 to """{"items":[{"id":"r1","contentID":"tmdb:movie:603","from":{"handle":"jan","displayName":"Jan"},"to":{"handle":"stijn","displayName":"Stijn"},"title":"The Matrix","createdAt":"2026-12-20T10:00:00Z"}]}"""
                    "/v1/dev/social/shares" -> 200 to """{"items":[{"id":"s1","owner":{"handle":"jan","displayName":"Jan"},"with":{"handle":"stijn","displayName":"Stijn"},"kind":"list","key":"l1","name":"Horror","canEdit":true}]}"""
                    "/v1/dev/social/shares/s1" -> 200 to """{"share":{"id":"s1","owner":{"handle":"jan","displayName":"Jan"},"with":{"handle":"stijn","displayName":"Stijn"},"kind":"list","key":"l1","name":"Horror"},"canEdit":true,"entries":[{"contentID":"tmdb:movie:603","title":"The Matrix","mine":true}]}"""
                    "/v1/dev/social/taste" -> 200 to """{"items":[{"friend":{"handle":"jan","displayName":"Jan"},"mine":true,"theirs":true}]}"""
                    "/v1/dev/social/taste/jan" -> 200 to """{"score":66,"genres":["Thriller"],"watchlist":[],"liked":[]}"""
                    else -> 404 to "{}"
                }
            }
            val client = client(dir)
            assertEquals("stijn", client.socialHandle())
            assertEquals("Jan", client.friends().single().displayName)
            assertEquals("The Matrix", client.socialActivity().single().title)
            assertEquals("r1", client.recommendations().single().id)
            assertEquals("Horror", client.shares(incoming = true).single().name)
            assertEquals("Horror", client.shares(incoming = false).single().name)
            assertEquals("The Matrix", client.sharedContent("s1").entries.single().title)
            assertTrue(client.tasteConsents().single().theirs)
            assertEquals(66, client.tasteMatch("jan").score)
            assertTrue(calls.any { it.first == "GET" && it.second == "/v1/dev/social/shares" && it.third == "box=out" })
            assertTrue(calls.any { it.first == "GET" && it.second == "/v1/dev/social/taste" && it.third.isEmpty() })
            assertTrue(auths.all { it == "Bearer A" })
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun socialeSchrijfKnoppenSturenDeJuisteMethodeEnBody() = runBlocking {
        val dir = Files.createTempDirectory("veyra-social-client")
        try {
            route { _, path, _ ->
                when (path) {
                    "/v1/dev/social/recommendations" -> 200 to "{}"
                    "/v1/dev/social/recommendations/r1/read" -> 200 to "{}"
                    "/v1/dev/social/recommendations/r1" -> 200 to "{}"
                    "/v1/dev/social/blocks" -> 200 to "{}"
                    "/v1/dev/social/reports" -> 200 to "{}"
                    "/v1/dev/social/shares" -> 200 to "{}"
                    "/v1/dev/social/shares/s1" -> 200 to "{}"
                    "/v1/dev/social/shares/s1/entries" -> 200 to "{}"
                    "/v1/dev/social/shares/s1/list" -> 200 to "{}"
                    "/v1/dev/social/taste/jan" -> 200 to "{}"
                    else -> 404 to "{}"
                }
            }
            val client = client(dir)
            client.recommend("jan", "tmdb:movie:603", "Kijk dit")
            client.markRecommendationRead("r1")
            client.deleteRecommendation("r1")
            client.block("jan")
            client.report("recommendation", "r1")
            client.share("list", "l1", "jan")
            client.unshare("s1")
            client.addSharedEntry(
                "s1", "musicvideo:itunes:1", title = "Madball", artist = "Madball", year = 2005,
                clearLogo = "/art/logo.png", artwork = "https://example.test/a.jpg", kind = "live",
            )
            client.editSharedList("s1", JSONObject().put("name", "Nieuwe naam"))
            client.removeSharedEntry("s1", "tmdb:movie:603")
            client.setTasteConsent("jan", true)
            client.setTasteConsent("jan", false)

            fun call(method: String, path: String): Triple<String, String, String> =
                calls.first { it.first == method && it.second == path }
            assertEquals("POST", call("POST", "/v1/dev/social/recommendations").first)
            assertTrue(bodies[calls.indexOf(call("POST", "/v1/dev/social/recommendations"))].contains("\"to\":\"jan\""))
            assertTrue(bodies[calls.indexOf(call("POST", "/v1/dev/social/recommendations"))].contains("\"key\":\"tmdb:movie:603\""))
            assertTrue(bodies[calls.indexOf(call("POST", "/v1/dev/social/recommendations"))].contains("\"note\":\"Kijk dit\""))
            assertEquals("DELETE", call("DELETE", "/v1/dev/social/recommendations/r1").first)
            assertEquals("DELETE", call("DELETE", "/v1/dev/social/shares/s1").first)
            val entryBody = bodies[calls.indexOfFirst { it.second == "/v1/dev/social/shares/s1/entries" && it.first == "POST" }]
            assertTrue(entryBody.contains("\"title\":\"Madball\""))
            assertTrue(entryBody.contains("\"artist\":\"Madball\""))
            assertTrue(entryBody.contains("\"year\":2005"))
            assertTrue(entryBody.contains("\"clearLogo\":\"/art/logo.png\""))
            assertTrue(entryBody.contains("\"kind\":\"live\""))
            val patchIndex = calls.indexOfFirst { it.first == "PATCH" && it.second == "/v1/dev/social/shares/s1/list" }
            assertTrue(patchIndex >= 0)
            assertTrue(bodies[patchIndex].contains("\"name\":\"Nieuwe naam\""))
            val deleteEntry = calls.indexOfFirst { it.first == "DELETE" && it.second == "/v1/dev/social/shares/s1/entries" }
            assertTrue(deleteEntry >= 0)
            assertTrue(bodies[deleteEntry].contains("\"contentID\":\"tmdb:movie:603\""))
            assertTrue(calls.any { it.first == "PUT" && it.second == "/v1/dev/social/taste/jan" })
            assertTrue(calls.any { it.first == "DELETE" && it.second == "/v1/dev/social/taste/jan" })
            assertTrue(calls.any { it.first == "POST" && it.second == "/v1/dev/social/reports" })
            assertTrue(calls.any { it.first == "POST" && it.second == "/v1/dev/social/blocks" })
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun sociaalProfielUitGeeftNullEnVerbodenRechtEenKronixFout() = runBlocking {
        val dir = Files.createTempDirectory("veyra-social-client")
        try {
            route { _, path, _ ->
                when (path) {
                    "/v1/dev/social/me" -> 200 to """{"enabled":false}"""
                    "/v1/dev/social/friends" -> 403 to """{"error":"forbidden"}"""
                    else -> 404 to "{}"
                }
            }
            val client = client(dir)
            assertNull(client.socialHandle())
            val error = runCatching { client.friends() }.exceptionOrNull()
            assertTrue(error is KronixException)
            assertTrue(error.forbidden)
            assertEquals(403, error.status)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
