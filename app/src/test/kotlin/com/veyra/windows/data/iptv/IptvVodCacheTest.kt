package com.veyra.windows.data.iptv

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

class IptvVodCacheTest {
    private lateinit var temp: Path
    private lateinit var originalDirectory: Path

    @Before
    fun setUp() {
        originalDirectory = IptvVodDiskCache.directory
        temp = Files.createTempDirectory("veyra-vod-cache-")
        IptvVodDiskCache.directory = temp
    }

    @After
    fun tearDown() {
        IptvVodDiskCache.directory = originalDirectory
        Files.walk(temp).use { stream -> stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
    }

    private fun film(id: Int): IptvFilm = IptvFilm(
        id = id.toString(),
        providerId = "p",
        providerName = "P",
        title = "Film $id",
        poster = null,
        year = 2020,
        rating = null,
        added = 1L,
        streamUrl = "https://example.test/$id",
    )

    @Test
    fun `a large film list survives chunks in order with its timestamp`() {
        val films = (1..3200).map(::film)
        assertTrue(IptvVodDiskCache.write("vod-films-p", films, savedAt = 123456L))
        val stored = IptvVodDiskCache.read<IptvFilm>("vod-films-p")
        assertNotNull(stored)
        assertEquals(123456L, stored!!.savedAt)
        assertEquals(3200, stored.value.size)
        assertEquals("1", stored.value.first().id)
        assertEquals("3200", stored.value.last().id)
    }

    @Test
    fun `an unreadable or incomplete file is no cached list`() {
        IptvVodDiskCache.write("vod-films-p", listOf(film(1)), savedAt = 5L)
        val file = temp.resolve("vod-films-p.json")
        val text = Files.readString(file)
        Files.writeString(file, text.replace("VEYRALIJST1 5 1", "VEYRALIJST1 5 2"))
        assertNull(IptvVodDiskCache.read<IptvFilm>("vod-films-p"))
        Files.writeString(file, "geen lijst")
        assertNull(IptvVodDiskCache.read<IptvFilm>("vod-films-p"))
    }

    @Test
    fun `memory cache forgets a catalog after three minutes`() {
        val cache = IptvVodMemoryCache<List<String>>(ttlMs = 180_000L)
        cache.put("p", 1_000L, listOf("a"))
        assertEquals(listOf("a"), cache.get("p", 180_999L)?.value)
        assertNull(cache.get("p", 181_000L))
        assertEquals(0, cache.size())
    }

    @Test
    fun `memory cache keeps at most two catalogs and drops the oldest`() {
        val cache = IptvVodMemoryCache<List<String>>(maxEntries = 2)
        cache.put("oud", 1_000L, listOf("oud"))
        cache.put("midden", 2_000L, listOf("midden"))
        cache.put("nieuw", 3_000L, listOf("nieuw"))
        assertNull(cache.get("oud", 3_001L))
        assertNotNull(cache.get("midden", 3_001L))
        assertNotNull(cache.get("nieuw", 3_001L))
    }

    @Test
    fun `dropExpired removes stale entries and says whether anything remains`() {
        val cache = IptvVodMemoryCache<List<String>>()
        cache.put("oud", 0L, listOf("oud"))
        cache.put("nieuw", 200_000L, listOf("nieuw"))
        assertTrue(cache.dropExpired(300_000L))
        assertEquals(1, cache.size())
        assertFalse(cache.dropExpired(500_000L))
        assertEquals(0, cache.size())
    }
}
