package com.veyra.windows.data.podcast

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PodcastModelsTest {
    private fun ep(id: String, published: Long? = null, duration: Long? = null, video: Boolean = false) =
        PodcastEpisode(id = id, title = "Titel $id", published = published, duration = duration, mediaUrl = "https://cdn/$id.mp3", isVideo = video)

    private fun progress(feed: String, id: String, position: Long, duration: Long = 100, completed: Boolean = false, updatedAt: Long = 1L) =
        PodcastProgress(feed, ep(id), position, duration, completed, updatedAt)

    @Test
    fun afgelopenDrempel() {
        assertTrue(PodcastRules.isCompleted(3540, 3600))
        assertFalse(PodcastRules.isCompleted(3500, 3600))
        assertTrue(PodcastRules.isCompleted(90, 100))
        assertFalse(PodcastRules.isCompleted(80, 100))
        assertFalse(PodcastRules.isCompleted(100, 0))
    }

    @Test
    fun verderLuisterenFiltertEnSorteert() {
        val entries = listOf(
            progress("a", "1", 5, updatedAt = 10),
            progress("a", "2", 20, updatedAt = 30),
            progress("a", "3", 95, updatedAt = 40),
            progress("b", "4", 40, updatedAt = 50),
            progress("a", "5", 100, completed = true, updatedAt = 60),
        )
        assertEquals(listOf("3", "2"), PodcastRules.continueListening(entries, setOf("a")).map { it.episode.id })
    }

    @Test
    fun voortgangWordtBeperktTotNieuwste() {
        val entries = (1..200).map { progress("a", "$it", 20, updatedAt = it.toLong()) }
        val trimmed = PodcastRules.trimmed(entries)
        assertEquals(PodcastRules.PROGRESS_LIMIT, trimmed.size)
        assertEquals((200 downTo 51).map { it.toString() }, trimmed.map { it.episode.id })
    }

    @Test
    fun merktekenGaatVoorOpOudeVoortgang() {
        val mark = PodcastHeardMark(through = 1000, setAt = 5000)
        assertTrue(PodcastRules.isHeard(900, progress("a", "1", 50, updatedAt = 4000), mark))
        assertFalse(PodcastRules.isHeard(900, progress("a", "1", 50, updatedAt = 6000), mark))
        assertTrue(PodcastRules.isHeard(900, progress("a", "1", 100, completed = true, updatedAt = 6000), mark))
        assertFalse(PodcastRules.isHeard(1100, progress("a", "1", 50, updatedAt = 100), mark))
        assertTrue(PodcastRules.isHeard(1100, progress("a", "1", 100, completed = true, updatedAt = 100), mark))
        assertFalse(PodcastRules.isHeard(null, null, mark))
        assertTrue(PodcastRules.isHeard(null, progress("a", "1", 100, completed = true), mark))
    }

    @Test
    fun volgendeAfleveringInNieuwsteEerst() {
        val list = listOf(ep("4", 4), ep("3", 3), ep("2", 2), ep("1", 1))
        assertEquals("2", PodcastRules.following("1", list) { false }?.id)
        assertEquals("3", PodcastRules.following("1", list) { it.id == "2" }?.id)
        assertNull(PodcastRules.following("1", list) { true })
        assertNull(PodcastRules.following("4", list) { false })
        assertNull(PodcastRules.following("bestaat-niet", list) { false })
    }

    @Test
    fun volgordeVanAfleveringen() {
        val list = listOf(ep("3"), ep("2"), ep("1"))
        val heard = setOf("2")
        fun isHeard(e: PodcastEpisode) = e.id in heard
        assertEquals(listOf("3", "2", "1"), PodcastRules.sorted(list, PodcastOrder.Newest, ::isHeard).map { it.id })
        assertEquals(listOf("1", "2", "3"), PodcastRules.sorted(list, PodcastOrder.Oldest, ::isHeard).map { it.id })
        assertEquals(listOf("3", "1", "2"), PodcastRules.sorted(list, PodcastOrder.Unheard, ::isHeard).map { it.id })
    }

    @Test
    fun watNuSpelen() {
        val list = listOf(ep("3"), ep("2"), ep("1"))
        val heard = setOf("3")
        fun isHeard(e: PodcastEpisode) = e.id in heard
        assertEquals("2", PodcastRules.nextToPlay("3", list, PodcastOrder.Newest, ::isHeard)?.id)
        assertNull(PodcastRules.nextToPlay(null, list, PodcastOrder.Newest) { true }?.id)
        assertEquals("2", PodcastRules.nextToPlay(null, list, PodcastOrder.Newest, ::isHeard)?.id)
        assertEquals("1", PodcastRules.nextToPlay(null, list, PodcastOrder.Oldest, ::isHeard)?.id)
    }

    @Test
    fun nieuwigheidBinnenTweeWeken() {
        val now = 1_000_000_000_000L
        val dag = 86_400_000L
        val entries = listOf(
            PodcastQueueEntry("a", ep("oud", now - 15 * dag)),
            PodcastQueueEntry("a", ep("net", now - 14 * dag)),
            PodcastQueueEntry("a", ep("vandaag", now)),
            PodcastQueueEntry("a", ep("morgen", now + dag)),
            PodcastQueueEntry("a", ep("tever", now + 2 * dag)),
            PodcastQueueEntry("a", ep("zonder", null)),
            PodcastQueueEntry("a", ep("gehoord", now - dag)),
        )
        val fresh = PodcastRules.fresh(entries, now) { it.episode.id == "gehoord" }
        assertEquals(listOf("morgen", "vandaag", "net"), fresh.map { it.episode.id })
    }

    @Test
    fun volgordeVanMijnPodcasts() {
        val now = 1_000_000_000_000L
        val dag = 86_400_000L
        val ids = listOf("a", "b", "c", "d")
        val latest = mapOf("b" to now - dag, "c" to now - 30 * dag, "d" to now - 2 * dag)
        val share = mapOf("c" to 0.8, "d" to 0.1, "b" to 0.2)
        val ordered = PodcastRules.libraryOrder(ids, "a", latest, share, now)
        // a eerst (laatst beluisterd), dan wat recent uitkwam (b nieuwer dan d), dan de rest op gehoord deel.
        assertEquals(listOf("a", "b", "d", "c"), ordered)
    }

    @Test
    fun onderwerpenEnAanbiedersVanFeedadres() {
        val podcasts = listOf(
            Podcast("a", "A", categories = listOf("Nieuws", "Cultuur")),
            Podcast("b", "B", categories = listOf("Nieuws", "Sport")),
            Podcast("c", "C", categories = listOf("Nieuws", "Cultuur")),
        )
        assertEquals(listOf("Nieuws", "Cultuur", "Sport"), PodcastRules.topCategories(podcasts))
        assertEquals("https://example.com/feed", PodcastRules.feedUrl("feed://example.com/feed"))
        assertEquals("https://example.com/feed", PodcastRules.feedUrl("  example.com/feed "))
        assertEquals("http://example.com/feed", PodcastRules.feedUrl("http://example.com/feed"))
        assertEquals("https://example.com/feed", PodcastRules.feedUrl("podcast://example.com/feed"))
        assertEquals("https://example.com/feed", PodcastRules.feedUrl("itpc://example.com/feed"))
        assertNull(PodcastRules.feedUrl(""))
        assertNull(PodcastRules.feedUrl("ftp://example.com/feed"))
        assertNull(PodcastRules.feedUrl("https://localhost/feed"))
        assertNull(PodcastRules.feedUrl("geen adres met spaties"))
    }

    @Test
    fun klokEnRegelOnderAflevering() {
        assertEquals("0:00", PodcastRules.clock(0))
        assertEquals("4:07", PodcastRules.clock(247))
        assertEquals("1:02:05", PodcastRules.clock(3725))
        assertEquals("0:00", PodcastRules.clock(-5))
        val episode = ep("x", duration = 120)
        assertEquals("2:00", PodcastRules.details(episode, null))
        assertEquals("2:00  ·  expliciet", PodcastRules.details(episode.copy(isExplicit = true), null))
        val partially = progress("f", "x", 30, duration = 120)
        assertEquals("nog 1:30", PodcastRules.details(episode, partially))
        assertEquals("2:00", PodcastRules.details(episode, progress("f", "x", 110, duration = 120, completed = true)))
    }
}
