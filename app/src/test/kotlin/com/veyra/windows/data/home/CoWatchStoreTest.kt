package com.veyra.windows.data.home

import com.veyra.windows.data.personal.WatchEvent
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoWatchStoreTest {
    private val hour = 3_600_000L
    private val t0 = 1_800_000_000_000L

    private fun event(contentId: String, at: Long) = WatchEvent(
        id = "$contentId@$at",
        contentId = contentId,
        title = "Titel $contentId",
        kind = if (contentId.contains(":tv:")) "episode" else "movie",
        startedAt = at,
    )

    private fun tempFile() = Files.createTempDirectory("veyra-cowatch-test").resolve(CoWatchStore.FILE_NAME)

    @Test
    fun dezelfdeGeschiedenisBouwtNietOpnieuwEnOverleeftEenHerstart() {
        val file = tempFile()
        val events = listOf(event("tmdb:movie:1", t0), event("tmdb:movie:2", t0 + hour))
        val fingerprint = CoWatchStore.fingerprint(events)
        var builds = 0
        val store = CoWatchStore(file)
        val first = store.matrix(fingerprint) { builds += 1; CoWatchMatrix.build(events) }
        assertEquals(1, builds)
        assertEquals(1, first.sessions)

        // Tweede keer in dezelfde sessie: geen nieuwe opbouw.
        val second = store.matrix(fingerprint) { builds += 1; CoWatchMatrix.build(events) }
        assertEquals(first, second)
        assertEquals(1, builds)
        assertTrue(Files.exists(file))

        // Nieuwe store (herstart): leest het bestand en bouwt evenmin opnieuw.
        val again = CoWatchStore(file).matrix(fingerprint) { builds += 1; CoWatchMatrix.build(events) }
        assertEquals(first, again)
        assertEquals(1, builds)
    }

    @Test
    fun andereGeschiedenisOfBeschadigdBestandBouwtOpnieuw() {
        val file = tempFile()
        val events = listOf(event("tmdb:movie:1", t0), event("tmdb:movie:2", t0 + hour))
        val store = CoWatchStore(file)
        store.matrix(CoWatchStore.fingerprint(events)) { CoWatchMatrix.build(events) }

        // Een nieuwe titel erbij: andere vingerafdruk, dus opnieuw bouwen.
        val changed = events + event("tmdb:movie:3", t0 + 2 * hour)
        var builds = 0
        val rebuilt = store.matrix(CoWatchStore.fingerprint(changed)) {
            builds += 1
            CoWatchMatrix.build(changed)
        }
        assertEquals(1, builds)
        assertEquals(setOf("movie:1", "movie:2", "movie:3"), rebuilt.entries.keys)

        // Beschadigd bestand: geen fout, gewoon opnieuw bouwen.
        Files.writeString(file, "geen json")
        var rebuiltAfterDamage = 0
        val fresh = CoWatchStore(file).matrix(CoWatchStore.fingerprint(events)) {
            rebuiltAfterDamage += 1
            CoWatchMatrix.build(events)
        }
        assertEquals(1, rebuiltAfterDamage)
        assertEquals(1, fresh.sessions)
    }

    @Test
    fun resetWistHetBestandEnDeVolgendeRondeBouwtWeer() {
        val file = tempFile()
        val events = listOf(event("tmdb:movie:1", t0), event("tmdb:movie:2", t0 + hour))
        val fingerprint = CoWatchStore.fingerprint(events)
        val store = CoWatchStore(file)
        store.matrix(fingerprint) { CoWatchMatrix.build(events) }
        assertTrue(Files.exists(file))

        store.reset()
        assertFalse(Files.exists(file))
        assertTrue(store.matrix().entries.isEmpty())
        var builds = 0
        store.matrix(fingerprint) { builds += 1; CoWatchMatrix.build(events) }
        assertEquals(1, builds)
        assertTrue(Files.exists(file))
    }

    @Test
    fun vingerafdrukKentAlleenTmdbTitelsEnHunKijktijd() {
        val same = listOf(event("tmdb:movie:1", t0), event("tmdb:movie:2", t0 + hour))
        val reversed = same.reversed()
        assertEquals(CoWatchStore.fingerprint(same), CoWatchStore.fingerprint(reversed))
        val otherMoment = listOf(event("tmdb:movie:1", t0 + 1), event("tmdb:movie:2", t0 + hour))
        assertTrue(CoWatchStore.fingerprint(same) != CoWatchStore.fingerprint(otherMoment))
        // Een kijkregel zonder tmdb-titel verandert de matrix niet en dus ook de vingerafdruk niet.
        val withTrakt = same + event("trakt:movie:9", t0 + 5 * hour)
        assertEquals(CoWatchStore.fingerprint(same), CoWatchStore.fingerprint(withTrakt))
    }
}
