package com.veyra.windows.data.trakt

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TraktOutboxTest {
    private val tempDir: Path = Files.createTempDirectory("veyra-traktoutbox-test")

    @AfterTest
    fun opruimen() {
        tempDir.toFile().deleteRecursively()
    }

    private fun outbox(): TraktOutbox = TraktOutbox(tempDir.resolve("trakt-outbox.json"))

    private fun movie(id: String = "m1", tmdb: Long = 603, watchedAt: Long = 1_000L, action: String = "add", progress: Double? = null) =
        TraktOutboxItem(id = id, kind = "movie", tmdbId = tmdb, title = "The Matrix", watchedAt = watchedAt, action = action, progressPercent = progress)

    @Test
    fun wachtrijBewarenEnComplete() {
        val box = outbox()
        assertTrue(box.enqueue(movie()))
        assertEquals(1, box.pendingCount())
        // Zelfde id nog een keer telt niet.
        assertFalse(box.enqueue(movie()))
        val due = box.due(now = 2_000L)
        assertEquals(listOf("m1"), due.map { it.id })
        box.complete(due.first())
        assertEquals(0, box.pendingCount())
        // Wat verstuurd is, staat ook na een nieuwe start niet meer in het bestand.
        assertEquals(0, outbox().pendingCount())
    }

    @Test
    fun wachttijdLooptOpEnRetryAfterGaatVoor() {
        assertEquals(0L, TraktOutbox.delayAfterAttempts(0))
        assertEquals(30_000L, TraktOutbox.delayAfterAttempts(1))
        assertEquals(120_000L, TraktOutbox.delayAfterAttempts(2))
        assertEquals(600_000L, TraktOutbox.delayAfterAttempts(3))
        assertEquals(3_600_000L, TraktOutbox.delayAfterAttempts(4))
        assertEquals(21_600_000L, TraktOutbox.delayAfterAttempts(5))
        assertEquals(86_400_000L, TraktOutbox.delayAfterAttempts(9))

        val box = outbox()
        box.enqueue(movie(watchedAt = 1_000L))
        assertTrue(box.fail("m1", now = 10_000L, retryAfterMs = 120_000L))
        // 429: Retry-After wint van de eigen 30 s.
        assertEquals(130_000L, box.all().single().nextAttemptAt)
        assertTrue(box.due(now = 129_999L).isEmpty())
        assertEquals(1, box.due(now = 130_000L).size)
        // Tweede mislukking: 2 minuten wachten.
        assertTrue(box.fail("m1", now = 130_000L))
        assertEquals(130_000L + 120_000L, box.all().single().nextAttemptAt)
        // Te oud na zeven dagen: opgegeven en weg.
        assertFalse(box.fail("m1", now = 1_000L + TraktOutbox.MAX_AGE_MS + 1))
        assertEquals(0, box.pendingCount())
    }

    @Test
    fun hervatpuntWordtVervangenEnHoudtPogingen() {
        val box = outbox()
        val first = movie(id = "progress:movie:603:0:0", action = "progress", progress = 25.0, watchedAt = 1_000L)
        assertTrue(box.upsert(first))
        box.fail(first.id, now = 1_500L)
        val second = first.copy(watchedAt = 5_000L, progressPercent = 40.0)
        assertFalse(box.upsert(second))
        val stored = box.all().single()
        assertEquals(40.0, stored.progressPercent)
        assertEquals(5_000L, stored.watchedAt)
        assertEquals(1, stored.attempts)
        assertEquals(1_500L + 30_000L, stored.nextAttemptAt)
    }

    @Test
    fun latereGebeurtenisWachtOpOudereVanDezelfdeTitel() {
        val box = outbox()
        box.enqueue(movie(id = "oud", tmdb = 603, watchedAt = 1_000L))
        box.enqueue(movie(id = "nieuw", tmdb = 603, watchedAt = 2_000L))
        box.enqueue(movie(id = "andere", tmdb = 604, watchedAt = 1_500L))
        box.fail("oud", now = 10_000L)
        // "nieuw" is jonger dan een wachtende gebeurtenis van dezelfde titel: nog even wachten.
        assertEquals(listOf("andere"), box.due(now = 11_000L).map { it.id })
        assertEquals(listOf("oud", "andere", "nieuw"), box.due(now = 40_000L).map { it.id })
    }

    @Test
    fun rechtsreeksOntvangenGebeurtenisHaaltAchterhaaldeItemsWeg() {
        val box = outbox()
        box.enqueue(movie(id = "p", tmdb = 603, watchedAt = 1_000L, action = "progress", progress = 30.0))
        box.enqueue(movie(id = "r", tmdb = 603, watchedAt = 1_500L, action = "remove"))
        box.enqueue(movie(id = "later", tmdb = 603, watchedAt = 9_000L, action = "progress", progress = 50.0))
        box.supersede(movie(id = "x", tmdb = 603, watchedAt = 5_000L), setOf("progress", "remove"))
        // Ouder dan 5 s weg; de latere stand van 9 s blijft staan.
        assertEquals(listOf("later"), box.all().map { it.id })
    }

    @Test
    fun beschadigdBestandWordtApartGelegd() {
        val path = tempDir.resolve("trakt-outbox.json")
        Files.writeString(path, "geen json")
        val box = outbox()
        assertEquals(0, box.pendingCount())
        assertTrue(Files.exists(tempDir.resolve("trakt-outbox.json.beschadigd")))
        assertTrue(box.enqueue(movie()))
        assertEquals(1, outbox().pendingCount())
    }
}
