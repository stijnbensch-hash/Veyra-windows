package com.veyra.windows.data.kronix

import com.veyra.windows.data.credential.FileSecretVault
import com.veyra.windows.data.personal.JournalLogic
import com.veyra.windows.data.personal.JournalNote
import com.veyra.windows.data.personal.JournalStore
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
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Het kijkdagboek via Kronix (Apple: `KronixJournalSync` + `VeyraJournal.merge`). */
class KronixJournalSyncTest {
    private val dir: Path = Files.createTempDirectory("veyra-kronix-journal")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val vault = FileSecretVault(dir.resolve("vault.json"))
    private val store = KronixStore(dir.resolve("kronix.json"), vault)
    private val journal = JournalStore(dir.resolve("journal.json")) { 9_000L }
    private val api = JournalSyncFakeApi()

    @AfterTest
    fun opruimen() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        dir.toFile().deleteRecursively()
    }

    private fun controller(): KronixController = KronixController(
        store = store,
        historyStore = WatchHistoryStore(dir.resolve("history.json")),
        progressStore = WatchProgressStore(dir.resolve("progress.json")),
        favorites = SavedTitlesStore(dir.resolve("favorites.json")),
        watchlist = SavedTitlesStore(dir.resolve("watchlist.json")),
        ratings = TitleRatingsStore(dir.resolve("ratings.json")),
        api = api,
        clock = { 9_000L },
        scope = scope,
        journal = journal,
    )

    private fun bookTokens() {
        store.saveTokens(KronixTokens("A", "R", 1_000_000_000L, "p1", "Stijn"))
        api.isAuthenticated = true
    }

    @Test
    fun notitieVanKronixKomtHierEnNieuwereEigenNotitieGaatEraan() = runBlocking {
        bookTokens()
        api.libraryRowsByKind["note"] = listOf(
            KronixLibraryRow(
                kind = "note",
                contentID = "tmdb:movie:603",
                title = "The Matrix",
                score = null,
                updatedAt = 4_000L,
                poster = null,
                key = "tmdb:movie:603",
                valueJSON = """{"text":"Van de website"}""",
            ),
        )
        val c = controller()
        journal.onChanged = { key, title, _ -> c.onJournalChanged(key, title) }
        c.sync(full = true)

        assertEquals("Van de website", journal.note("tmdb:movie:603")?.text)
        assertEquals("p1", journal.note("tmdb:movie:603")?.syncedWith)

        // Een nieuwere eigen notitie gaat de deur uit.
        journal.set("tmdb:movie:603", "Mijn nieuwe notitie", "The Matrix")
        c.flushPending()
        val pushed = api.pushedLibrary.last { it.kind == "note" }
        assertEquals("tmdb:movie:603", pushed.contentID)
        assertEquals("Mijn nieuwe notitie", JSONObject(pushed.valueJSON!!).getString("text"))

        // Leegmaken stuurt een wissing.
        journal.set("tmdb:movie:603", "", "The Matrix")
        c.flushPending()
        assertTrue(api.pushedLibrary.last { it.kind == "note" }.deleted)
    }

    @Test
    fun eldersGewistVerdwijntEnOnveiligeTitelBlijftLokaal() = runBlocking {
        bookTokens()
        api.libraryRowsByKind["note"] = listOf(
            KronixLibraryRow("note", "tmdb:tv:1396", "Breaking Bad", null, 4_000L, null, "tmdb:tv:1396", """{"text":"Eerder gesynct"}"""),
        )
        val c = controller()
        c.sync(full = true)
        assertEquals("Eerder gesynct", journal.note("tmdb:tv:1396")?.text)

        api.libraryRowsByKind["note"] = emptyList()
        c.sync(full = true)
        assertEquals(null, journal.note("tmdb:tv:1396"))

        // Een notitie met een adres gaat niet naar Kronix en blijft staan.
        journal.set("tmdb:movie:604", "Kijk op https://example.com", "The Matrix Reloaded")
        c.flushPending()
        assertTrue(api.pushedLibrary.none { it.kind == "note" && it.contentID == "tmdb:movie:604" })
        assertEquals("Kijk op https://example.com", journal.note("tmdb:movie:604")?.text)
    }
}

class JournalMergeTest {
    @Test
    fun nieuwsteWintEnOnderwegBlijftMetRust() {
        val local = mapOf(
            "tmdb:movie:1" to JournalNote("lokaal nieuwer", 5_000L, "Een"),
            "tmdb:movie:2" to JournalNote("onderweg", 1_000L, "Twee", syncedWith = "p1"),
            "tmdb:movie:3" to JournalNote("oud lokaal", 1_000L, "Drie"),
        )
        val remote = mapOf(
            "tmdb:movie:1" to JournalNote("website ouder", 2_000L, "Een"),
            "tmdb:movie:2" to JournalNote("website", 9_000L, "Twee"),
            "tmdb:movie:3" to JournalNote("website nieuwer", 6_000L, "Drie"),
        )
        val result = JournalLogic.merge(local, remote, setOf("tmdb:movie:2"), "p1")
        assertEquals("lokaal nieuwer", result.notes["tmdb:movie:1"]?.text)
        assertTrue("tmdb:movie:1" in result.upload)
        // Wat nog onderweg is blijft met rust: de lokale notitie blijft staan tot de wachtrij leeg is.
        assertEquals("onderweg", result.notes["tmdb:movie:2"]?.text)
        assertEquals("website nieuwer", result.notes["tmdb:movie:3"]?.text)
        assertEquals("p1", result.notes["tmdb:movie:3"]?.syncedWith)
    }

    @Test
    fun notitieDieHierAlGesynctWasVerdwijntAlsKronixHemNietMeerHeeft() {
        val local = mapOf("tmdb:tv:1" to JournalNote("weg", 2_000L, "Serie", syncedWith = "p1"))
        val result = JournalLogic.merge(local, emptyMap(), emptySet(), "p1")
        assertEquals(null, result.notes["tmdb:tv:1"])
        assertTrue(result.upload.isEmpty())
    }
}

private class JournalSyncFakeApi : KronixApi {
    override val isConfigured: Boolean = true
    override var isAuthenticated: Boolean = false
    val pushedLibrary = ArrayList<KronixLibraryChange>()
    val libraryRowsByKind = HashMap<String, List<KronixLibraryRow>>()

    override fun signOut() {
        isAuthenticated = false
    }

    override suspend fun deviceCode(): KronixDeviceCode = error("geen code")
    override suspend fun pollDeviceToken(code: KronixDeviceCode): KronixTokens? = null
    override suspend fun pushEvents(events: List<WatchEvent>): KronixPushResult = KronixPushResult(events.size, 0)
    override suspend fun scrobblePause(contentID: String, title: String, percent: Double) = Unit
    override suspend fun removeFromHistory(contentID: String, at: Long) = Unit
    override suspend fun pushLibrary(changes: List<KronixLibraryChange>) {
        pushedLibrary += changes
    }

    override suspend fun libraryRows(kind: String): List<KronixLibraryRow> = libraryRowsByKind[kind].orEmpty()
    override suspend fun history(before: String?, limit: Int): Pair<List<KronixHistoryItem>, String?> = emptyList<KronixHistoryItem>() to null
    override suspend fun progress(maxRows: Int): List<KronixProgressRow> = emptyList()
    override suspend fun changes(after: Long?, limit: Int, wait: Int): KronixChangePage = KronixChangePage(emptyList(), 1L, false)
}
