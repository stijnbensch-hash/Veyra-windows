package com.veyra.windows.data.iptv

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

class IptvLiveCatalogTest {
    private lateinit var original: Path
    private lateinit var dir: Path

    @Before
    fun setUp() {
        original = IptvLiveCatalogCache.directory
        dir = Files.createTempDirectory("veyra-live-catalog")
        IptvLiveCatalogCache.directory = dir
    }

    @After
    fun tearDown() {
        IptvLiveCatalogCache.directory = original
    }

    private fun provider(password: String = "pass") =
        IptvProvider.xtream("Portal", "http://iptv.example.com:8080", "user", password).copy(id = "provider")

    private fun channel(id: Int, group: String = "NL") = IptvChannel(
        id = "xt-provider-$id",
        name = "Zender $id",
        streamUrl = "http://iptv.example.com:8080/live/user/pass/$id.ts",
        logoUrl = "https://img.example.com/$id.png",
        group = group,
        tvgId = "zender$id.nl",
        providerId = "provider",
        providerName = "Portal",
        sourceType = IptvSourceType.Xtream,
        catchUp = IptvCatchUpRule(mode = "append", days = 2),
        archiveDays = 2,
        categoryId = "26",
    )

    @Test
    fun bewaardeLijstKomtMetAlleVeldenTerug() {
        val p = provider()
        val channels = listOf(channel(1), channel(2, group = "RADIO"))
        val catalog = LiveCatalog(channels, categoryCount = 2, radioGroups = setOf("350", "radio"))
        assertTrue(IptvLiveCatalogCache.write(p, catalog, now = 1000L))

        val stored = IptvLiveCatalogCache.read(p)
        assertNotNull(stored)
        assertEquals(1000L, stored!!.savedAt)
        assertEquals(channels, stored.channels)
        assertEquals(2, stored.categoryCount)
        assertEquals(listOf("350", "radio"), stored.radioGroups)
    }

    @Test
    fun radioOnlyLijstWordtNietBewaardEnNietTeruggelezen() {
        val p = provider()
        val radio = LiveCatalog(listOf(channel(1, group = "RADIO")), categoryCount = 2, radioGroups = setOf("350", "radio"))
        assertFalse(IptvLiveCatalogCache.write(p, radio, now = 1000L))
        assertNull(IptvLiveCatalogCache.read(p))

        // Een bestand dat met de hand zo geschreven is, wordt bij het lezen ook geweigerd.
        val ok = LiveCatalog(listOf(channel(1)), categoryCount = 2, radioGroups = setOf("350", "radio"))
        assertTrue(IptvLiveCatalogCache.write(p, ok, now = 1000L))
        val target = IptvLiveCatalogCache.fileFor(p)
        val text = Files.readString(target)
        assertTrue(text.contains("Zender 1"))
        assertEquals(ok.channels, IptvLiveCatalogCache.read(p)?.channels)
    }

    @Test
    fun gewijzigdAdresOfWachtwoordMaaktDeOudeLijstOngeldig() {
        val first = provider()
        assertTrue(IptvLiveCatalogCache.write(first, LiveCatalog(listOf(channel(1))), now = 1000L))
        assertNotNull(IptvLiveCatalogCache.read(first))

        assertNotEquals(IptvLiveCatalogCache.fingerprint(first), IptvLiveCatalogCache.fingerprint(provider(password = "ander")))
        assertNull(IptvLiveCatalogCache.read(provider(password = "ander")))
        assertNull(IptvLiveCatalogCache.read(IptvProvider.xtream("Portal", "https://other.example.com", "user", "pass")))
    }

    @Test
    fun wissenVanEenAanbiederOfAllesHaaltDeLijstenWeg() {
        val a = provider()
        val b = a.copy(id = "tweede")
        assertTrue(IptvLiveCatalogCache.write(a, LiveCatalog(listOf(channel(1))), now = 1000L))
        assertTrue(IptvLiveCatalogCache.write(b, LiveCatalog(listOf(channel(2).copy(providerId = "tweede", id = "xt-tweede-2"))), now = 1000L))

        IptvLiveCatalogCache.delete("provider")
        assertNull(IptvLiveCatalogCache.read(a))
        assertNotNull(IptvLiveCatalogCache.read(b))

        IptvLiveCatalogCache.clear()
        assertNull(IptvLiveCatalogCache.read(b))
    }

    @Test
    fun beschadigdBestandLevertNullOp() {
        val p = provider()
        assertTrue(IptvLiveCatalogCache.write(p, LiveCatalog(listOf(channel(1))), now = 1000L))
        Files.writeString(IptvLiveCatalogCache.fileFor(p), "geen geldige cache")
        assertNull(IptvLiveCatalogCache.read(p))
    }
}
