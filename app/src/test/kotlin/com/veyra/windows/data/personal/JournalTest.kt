package com.veyra.windows.data.personal

import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JournalTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private fun event(
        id: String,
        contentId: String,
        title: String,
        kind: String,
        date: LocalDate,
        hour: Int = 20,
        seriesTitle: String? = null,
    ) = WatchEvent(
        id = id,
        contentId = contentId,
        title = title,
        kind = kind,
        seriesTitle = seriesTitle,
        startedAt = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli(),
        completed = true,
    )

    @Test
    fun storeSavesReadsTrimsAndClears() {
        val dir = Files.createTempDirectory("veyra-journal-test")
        val file = dir.resolve("journal.json")
        var clock = 1_000L
        val store = JournalStore(file) { clock }

        assertTrue(store.set("tmdb:movie:603", "  Mooie film  ", "Taxi Driver"))
        assertEquals("Mooie film", store.note("tmdb:movie:603")?.text)
        assertEquals("Taxi Driver", store.note("tmdb:movie:603")?.title)
        assertEquals(1_000L, store.note("tmdb:movie:603")?.updatedAt)
        assertEquals(1, store.notes().size)

        clock = 2_000L
        // Zonder titel opnieuw bewaren houdt de oude titel.
        assertTrue(store.set("tmdb:movie:603", "Nog mooier"))
        assertEquals("Nog mooier", store.note("tmdb:movie:603")?.text)
        assertEquals("Taxi Driver", store.note("tmdb:movie:603")?.title)
        assertEquals(2_000L, store.note("tmdb:movie:603")?.updatedAt)

        val again = JournalStore(file)
        assertEquals("Nog mooier", again.note("tmdb:movie:603")?.text)

        assertTrue(store.set("tmdb:movie:603", "   "))
        assertNull(store.note("tmdb:movie:603"))
        assertEquals(emptyMap<String, JournalNote>(), JournalStore(file).notes())
    }

    @Test
    fun storeCapsLengthAndCount() {
        val dir = Files.createTempDirectory("veyra-journal-caps")
        val file = dir.resolve("journal.json")
        var clock = 0L
        val store = JournalStore(file) { ++clock }
        val long = "x".repeat(JournalStore.MAX_LENGTH + 50)
        assertTrue(store.set("tmdb:movie:1", long))
        assertEquals(JournalStore.MAX_LENGTH, store.note("tmdb:movie:1")?.text?.length)

        for (i in 2..JournalStore.MAX_NOTES + 5) {
            assertTrue(store.set("tmdb:movie:$i", "notitie $i", "Titel $i"))
        }
        assertEquals(JournalStore.MAX_NOTES, store.notes().size)
        assertNull(store.note("tmdb:movie:1"))
        assertTrue(store.note("tmdb:movie:${JournalStore.MAX_NOTES + 5}") != null)
    }

    @Test
    fun storeReportsFailureWhenTheFileCannotBeWritten() {
        val dir = Files.createTempDirectory("veyra-journal-fail")
        val blocker = dir.resolve("blocker")
        Files.writeString(blocker, "x")
        val store = JournalStore(blocker.resolve("journal.json"))
        assertFalse(store.set("tmdb:movie:1", "Kan niet"))
        assertTrue(store.notes().isEmpty())
    }

    @Test
    fun replaceAllCleansBlanksAndKeepsOrderOfOthers() {
        val dir = Files.createTempDirectory("veyra-journal-replace")
        val store = JournalStore(dir.resolve("journal.json"))
        assertTrue(
            store.replaceAll(
                mapOf(
                    "tmdb:movie:1" to JournalNote("  Een  ", 10L, "Een"),
                    "tmdb:movie:2" to JournalNote("   ", 20L, "Twee"),
                    "" to JournalNote("leeg", 30L),
                ),
            ),
        )
        assertEquals(mapOf("tmdb:movie:1" to JournalNote("Een", 10L, "Een")), store.notes())
    }

    @Test
    fun entriesAreDistinctNewestFirstAndKeepNotedTitlesPastTheLimit() {
        val day = LocalDate.of(2026, 6, 1)
        val events = listOf(
            event("a", "tmdb:tv:10:s1e2", "Afl 2", "episode", day, hour = 21, seriesTitle = "Serie Tien"),
            event("b", "tmdb:tv:10:s1e1", "Afl 1", "episode", day, hour = 20, seriesTitle = "Serie Tien"),
            event("c", "tmdb:movie:5", "Film Vijf", "movie", day.minusDays(1)),
            event("d", "live:zender", "Live", "programme", day.minusDays(2)),
        )
        val entries = JournalLogic.entries(events, emptyMap())
        assertEquals(
            listOf(
                JournalEntry("tmdb:tv:10", "Serie Tien"),
                JournalEntry("tmdb:movie:5", "Film Vijf"),
            ),
            entries,
        )

        val many = (1..JournalLogic.LIMIT + 3).map { i ->
            event("e$i", "tmdb:movie:$i", "Film $i", "movie", day.minusDays(i.toLong()))
        }
        val notes = mapOf("tmdb:movie:${JournalLogic.LIMIT + 3}" to JournalNote("Bewaard", 1L))
        val capped = JournalLogic.entries(many, notes)
        assertEquals(JournalLogic.LIMIT + 1, capped.size)
        assertEquals("Film 1", capped.first().title)
        assertEquals("Film ${JournalLogic.LIMIT + 3}", capped.last().title)
    }
}
