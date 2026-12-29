package com.veyra.windows.data.notify

import com.veyra.windows.data.personal.NowReminder
import java.nio.file.Files
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppNotifierTest {
    private val testDay = LocalDate.of(2026, 12, 27)

    private fun reminder(
        title: String,
        date: String?,
        isMovie: Boolean = false,
        episodeCode: String? = null,
        note: String? = null,
    ) = NowReminder(
        titleKey = "tmdb-$title",
        title = title,
        isMovie = isMovie,
        airDate = date,
        episodeCode = episodeCode,
        note = note,
    )

    @Test
    fun alleenHerinneringenVanVandaagVerdienenEenMelding() {
        val reminders = listOf(
            reminder("Dune", "2026-12-27", isMovie = true),
            reminder("Morgen", "2026-12-28", isMovie = true),
            reminder("Gisteren", "2026-12-26", isMovie = true),
            reminder("Zonder datum", null, isMovie = true),
        )
        val due = NotificationPlanner.dueReminders(reminders, testDay, emptySet())
        assertEquals(listOf("Dune"), due.map { it.title })
        assertEquals("Vandaag verschenen", due.single().body)
    }

    @Test
    fun afleveringKrijgtCodeNaamOfOpmerkingAlsTekst() {
        val due = NotificationPlanner.dueReminders(
            listOf(
                reminder("Serie A", "2026-12-27", episodeCode = "S02E05", note = "Op stream"),
                reminder("Serie B", "2026-12-27"),
            ),
            testDay,
            emptySet(),
        )
        assertEquals("S02E05 · Op stream", due[0].body)
        assertEquals("Vandaag een nieuwe aflevering", due[1].body)
    }

    @Test
    fun eenHerinneringMeldtMaarEenKeerPerDag() {
        val item = reminder("Dune", "2026-12-27", isMovie = true)
        val first = NotificationPlanner.dueReminders(listOf(item), testDay, emptySet())
        assertEquals(1, first.size)
        val key = first.single().key
        assertTrue(NotificationPlanner.dueReminders(listOf(item), testDay, setOf(key)).isEmpty())
        assertTrue(NotificationPlanner.dueReminders(listOf(item), testDay.plusDays(1), setOf(key)).isEmpty())
    }

    @Test
    fun priveTitelsWordenNietGemeld() {
        val reminders = listOf(
            reminder("The Matrix", "2026-12-27", isMovie = true),
            reminder("Dune", "2026-12-27", isMovie = true),
        )
        val due = NotificationPlanner.dueReminders(reminders, testDay, emptySet()) { it == "The Matrix" }
        assertEquals(listOf("Dune"), due.map { it.title })
    }

    @Test
    fun testmeldingHeeftDeTekstVanApple() {
        val item = NotificationPlanner.testNotification()
        assertEquals("Veyra", item.title)
        assertEquals("Meldingen werken. Je krijgt bericht als er iets nieuws is.", item.body)
        assertEquals("test", item.key)
    }

    @Test
    fun logBewaartGemeldeSleutelsOverEenHerstart() {
        val dir = Files.createTempDirectory("veyra-notify")
        val file = dir.resolve("notifications.json")
        val log = NotificationLogStore(file)
        log.mark("reminder:a:2026-12-27")
        log.mark("reminder:b:2026-12-27")
        log.mark("reminder:a:2026-12-27")
        assertEquals(2, log.all().size)
        val reloaded = NotificationLogStore(file)
        assertTrue("reminder:a:2026-12-27" in reloaded.all())
        assertTrue("reminder:b:2026-12-27" in reloaded.all())
        Files.deleteIfExists(file)
        Files.deleteIfExists(dir)
    }

    @Test
    fun runnerMeldtAlleenNieuweHerinneringenEnOnthoudtZe() {
        val dir = Files.createTempDirectory("veyra-notify-runner")
        val log = NotificationLogStore(dir.resolve("notifications.json"))
        var ticks = 0
        val reminders = listOf(reminder("Dune", "2026-12-27", isMovie = true))
        val runner = NotificationRunner(
            reminders = { reminders },
            log = log,
            notifier = { null },
            today = TodayProvider { testDay },
        )
        val first = runner.tick()
        assertEquals(1, first.size)
        ticks += first.size
        assertTrue(runner.tick().isEmpty())
        assertEquals(1, ticks)
        Files.deleteIfExists(dir.resolve("notifications.json"))
        Files.deleteIfExists(dir)
    }
}
