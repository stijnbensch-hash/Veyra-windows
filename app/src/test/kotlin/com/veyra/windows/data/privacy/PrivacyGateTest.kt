package com.veyra.windows.data.privacy

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.credential.FileSecretVault
import com.veyra.windows.data.credential.SecretKeys
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProvider
import com.veyra.windows.data.iptv.IptvSourceType
import com.veyra.windows.data.personal.NowReminder
import com.veyra.windows.data.personal.SavedTitle
import com.veyra.windows.data.personal.WatchEvent
import com.veyra.windows.data.playback.WatchProgressEntry
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.data.servers.ServerKind
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PrivacyGateTest {
    private class Fixture {
        val dir: Path = Files.createTempDirectory("veyra-privacy")
        var now = 1_000_000L
        val vault = FileSecretVault(dir.resolve("secrets.json"))
        val store = PrivacyStore(dir.resolve("privacy.json"))
        val gate = PrivacyGate(store = store, vault = vault, clock = { now })
        fun close() {
            Files.deleteIfExists(store.path)
            Files.deleteIfExists(dir.resolve("secrets.json"))
            Files.deleteIfExists(dir)
        }
    }

    @Test
    fun titleKeyNegeertAccentenHoofdlettersEnLeestekens() {
        assertEquals("thematrix", PrivacyGate.titleKey("The Matrix"))
        assertEquals("thematrix", PrivacyGate.titleKey("  THE MATRIX!  "))
        assertEquals("amelielefabuleuxdestin", PrivacyGate.titleKey("Amélie – Le Fabuleux Destin"))
        assertEquals("", PrivacyGate.titleKey(" — ! "))
    }

    @Test
    fun pincodeStaatAlsHashMetZoutInDeKluis() {
        val fixture = Fixture()
        try {
            assertFalse(fixture.gate.setPIN("12"))
            assertFalse(fixture.gate.setPIN("123456789"))
            assertTrue(fixture.gate.hasPIN == false)

            assertTrue(fixture.gate.setPIN("4821"))
            assertTrue(fixture.gate.hasPIN)
            assertTrue(fixture.gate.unlocked)
            val record = fixture.vault.get(SecretKeys.PRIVACY_PIN)
            assertTrue(record != null)
            assertNotEquals("4821", record)
            val parts = record!!.split(":")
            assertEquals(2, parts.size)
            assertEquals(32, parts[0].length)
            assertEquals(64, parts[1].length)

            // Een nieuwe sessie begint vergrendeld; de pincode overleeft de herstart via de kluis.
            val restarted = PrivacyGate(
                store = PrivacyStore(fixture.dir.resolve("privacy.json")),
                vault = fixture.vault,
                clock = { fixture.now },
            )
            assertTrue(restarted.hasPIN)
            assertFalse(restarted.unlocked)
            val wrong = restarted.unlock("0000")
            assertIs<PrivacyUnlockResult.Wrong>(wrong)
            assertIs<PrivacyUnlockResult.Success>(restarted.unlock("4821"))
            assertTrue(restarted.unlocked)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun vijfFoutePogingenVergrendelenDertigSeconden() {
        val fixture = Fixture()
        try {
            fixture.gate.setPIN("2468")
            fixture.gate.lockNow()
            repeat(PrivacyGate.MAX_ATTEMPTS) { index ->
                val result = fixture.gate.unlock("1111")
                if (index == PrivacyGate.MAX_ATTEMPTS - 1) {
                    assertIs<PrivacyUnlockResult.Wrong>(result)
                } else {
                    assertIs<PrivacyUnlockResult.Wrong>(result)
                }
            }
            val blocked = fixture.gate.unlock("2468")
            assertIs<PrivacyUnlockResult.TooManyAttempts>(blocked)
            assertTrue(blocked.seconds in 1..30)
            assertEquals(30, fixture.gate.blockedSeconds())

            fixture.now += 10_000L
            val stillBlocked = fixture.gate.unlock("2468")
            assertIs<PrivacyUnlockResult.TooManyAttempts>(stillBlocked)
            assertTrue(stillBlocked.seconds in 1..20)

            fixture.now += PrivacyGate.BLOCK_MS
            assertEquals(0, fixture.gate.blockedSeconds())
            assertIs<PrivacyUnlockResult.Success>(fixture.gate.unlock("2468"))
        } finally {
            fixture.close()
        }
    }

    @Test
    fun markeringenZijnAlleenVerborgenAlsVeyraVergrendeldIs() {
        val fixture = Fixture()
        try {
            val gate = fixture.gate
            assertEquals(false, gate.isLocked)
            gate.setTitle("The Matrix", true)
            // Zonder pincode zijn markeringen wel aanwezig maar niet ontgrendelbaar: alles blijft verborgen.
            assertTrue(gate.isLocked)
            assertTrue(gate.isTitleHidden("The Matrix"))

            gate.setPIN("1234")
            assertFalse(gate.isLocked)
            assertFalse(gate.isTitleHidden("The Matrix"))

            gate.lockNow()
            assertTrue(gate.isLocked)
            assertTrue(gate.isTitleHidden("THE MATRIX!"))
            assertFalse(gate.isTitleHidden("Dune"))

            assertIs<PrivacyUnlockResult.Success>(gate.unlock("1234"))
            assertFalse(gate.isTitleHidden("The Matrix"))
        } finally {
            fixture.close()
        }
    }

    @Test
    fun pincodeVerwijderenLaatMarkeringenVerborgenTotReset() {
        val fixture = Fixture()
        try {
            val gate = fixture.gate
            gate.setPIN("1111")
            gate.setServer("s1", true)
            gate.removePIN()
            assertFalse(gate.hasPIN)
            assertTrue(gate.isLocked)
            assertTrue(gate.isServerHidden("s1"))

            gate.setPIN("1111")
            assertFalse(gate.isLocked)
            assertFalse(gate.isServerHidden("s1"))

            gate.resetEverything()
            assertFalse(gate.hasPIN)
            assertFalse(gate.hasAnyMarker)
            assertFalse(gate.isLocked)
            assertNull(fixture.vault.get(SecretKeys.PRIVACY_PIN))
            assertFalse(gate.isServerHidden("s1"))
        } finally {
            fixture.close()
        }
    }

    @Test
    fun filterVerbergtBronnenProvidersZendersCollectiesTitelsEnMeldingen() {
        val fixture = Fixture()
        try {
            val gate = fixture.gate
            gate.setPIN("1234")
            gate.setServer("s1", true)
            gate.setProvider("p1", true)
            gate.setItem("p2", PrivacyItemKind.LiveCategory, "nieuws", true)
            gate.setCollection("c1", true)
            gate.setTitle("The Matrix", true)

            val accounts = listOf(
                MediaServerAccount(id = "s1", name = "Thuis", kind = ServerKind.Jellyfin, url = "https://nas.example.com"),
                MediaServerAccount(id = "s2", name = "NAS", kind = ServerKind.WebDav, url = "https://nas2.example.com"),
            )
            val providers = listOf(
                IptvProvider(id = "p1", kind = IptvSourceType.M3u, name = "Privé"),
                IptvProvider(id = "p2", kind = IptvSourceType.M3u, name = "Open"),
            )
            val channels = listOf(
                IptvChannel(id = "c1", name = "NPO 1", streamUrl = "http://x/1", providerId = "p1", group = "Nederlands"),
                IptvChannel(id = "c2", name = "Journaal 24", streamUrl = "http://x/2", providerId = "p2", group = "Nieuws", categoryId = "nieuws"),
                IptvChannel(id = "c3", name = "Sport 1", streamUrl = "http://x/3", providerId = "p2", group = "Sport", categoryId = "sport"),
            )
            val catalog = listOf(
                catalogItem(603, "The Matrix"),
                catalogItem(438631, "Dune"),
            )
            val saved = listOf(
                SavedTitle(id = "t1", title = "The Matrix", isMovie = true),
                SavedTitle(id = "t2", title = "Dune", isMovie = true),
            )
            val events = listOf(
                WatchEvent(id = "e1", contentId = "x", title = "The Matrix", kind = "movie"),
                WatchEvent(id = "e2", contentId = "y", title = "Aflevering 1", seriesTitle = "The Matrix", kind = "episode"),
                WatchEvent(id = "e3", contentId = "z", title = "Dune", kind = "movie"),
            )
            val progress = listOf(
                WatchProgressEntry(contentId = "p1", title = "The Matrix", queryTitle = "The Matrix"),
                WatchProgressEntry(contentId = "p2", title = "Dune", queryTitle = "Dune"),
            )
            val reminders = listOf(
                NowReminder(titleKey = "m", title = "The Matrix", isMovie = true, airDate = "2026-12-27"),
                NowReminder(titleKey = "d", title = "Dune", isMovie = true, airDate = "2026-12-27"),
            )

            // Ontgrendeld: alles zichtbaar, ook wat als privé gemarkeerd is.
            assertEquals(accounts, PrivacyFilter.visibleAccounts(accounts, gate))
            assertEquals(providers, PrivacyFilter.visibleProviders(providers, gate))
            assertEquals(channels, PrivacyFilter.visibleChannels(channels, gate))
            assertEquals(catalog, PrivacyFilter.visibleCatalog(catalog, gate))
            assertEquals(saved, PrivacyFilter.visibleSaved(saved, gate))
            assertEquals(events, PrivacyFilter.visibleEvents(events, gate))
            assertEquals(progress, PrivacyFilter.visibleProgress(progress, gate))
            assertEquals(reminders, PrivacyFilter.visibleReminders(reminders, gate))
            assertFalse(gate.isCollectionHidden("c1"))

            gate.lockNow()
            assertEquals(listOf("s2"), PrivacyFilter.visibleAccounts(accounts, gate).map { it.id })
            assertEquals(listOf("p2"), PrivacyFilter.visibleProviders(providers, gate).map { it.id })
            assertEquals(listOf("c3"), PrivacyFilter.visibleChannels(channels, gate).map { it.id })
            assertEquals(listOf(438631), PrivacyFilter.visibleCatalog(catalog, gate).map { it.id })
            assertEquals(listOf("t2"), PrivacyFilter.visibleSaved(saved, gate).map { it.id })
            assertEquals(listOf("e3"), PrivacyFilter.visibleEvents(events, gate).map { it.id })
            assertEquals(listOf("p2"), PrivacyFilter.visibleProgress(progress, gate).map { it.contentId })
            assertEquals(listOf("d"), PrivacyFilter.visibleReminders(reminders, gate).map { it.titleKey })
            assertTrue(gate.isCollectionHidden("c1"))
            assertFalse(gate.isCollectionHidden("c2"))
        } finally {
            fixture.close()
        }
    }

    @Test
    fun zonderGateWordtNietsGefilterd() {
        val item = listOf(catalogItem(1, "The Matrix"))
        assertEquals(item, PrivacyFilter.visibleCatalog(item, null))
    }

    private fun catalogItem(id: Int, title: String): CatalogItem = CatalogItem(
        id = id,
        kind = MediaKind.Movie,
        title = title,
        overview = "",
        posterPath = null,
        backdropPath = null,
        year = null,
        rating = null,
    )
}
