package com.veyra.windows.data.iptv

import java.nio.file.Files
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class IptvAccountsTest {
    private val provider = IptvProvider(
        kind = IptvSourceType.Xtream,
        serverUrl = "http://iptv.example.com:8080",
        username = "gebruiker",
        password = "wachtwoord",
        backupServerUrl = "https://reserve.example.com",
    )
    private val answer = """
        {"user_info":{"auth":1,"status":"Active","max_connections":"1","active_cons":"0","exp_date":"1800000000"},
         "server_info":{"timezone":"Europe/London","timestamp_now":1767100000}}
    """.trimIndent()

    @Test
    fun leestHetAccountEnDeKlok() {
        val info = assertNotNull(XtreamClient.parseAccount(answer))
        assertEquals(1, info.maxConnections)
        assertEquals("Europe/London", info.timeZoneId)
        assertEquals(1_767_100_000_000L, info.serverTimeMs)
        assertNull(XtreamClient.parseAccount("""{"user_info":{"auth":0}}"""))
        assertNull(XtreamClient.parseAccount("geen json"))
    }

    @Test
    fun hetMaximumGeldtPerAccountOokOpHetReserveadres() {
        val accounts = IptvAccounts(path = null)
        accounts.remember(provider, assertNotNull(XtreamClient.parseAccount(answer)))
        val playing = "http://iptv.example.com:8080/live/gebruiker/wachtwoord/1.ts"
        val film = "http://iptv.example.com:8080/movie/gebruiker/wachtwoord/7.mkv"

        assertNull(accounts.exceeded(playing, emptyList()))
        assertEquals(1, accounts.exceeded("http://iptv.example.com:8080/live/gebruiker/wachtwoord/2.ts", listOf(playing)))
        assertEquals(1, accounts.exceeded(film, listOf(playing)))
        // Een ander account, of een onbekend adres, telt niet mee.
        assertNull(accounts.exceeded("http://iptv.example.com:8080/live/ander/wachtwoord/2.ts", listOf(playing)))
        assertNull(accounts.exceeded("https://elders.example.com/zender.m3u8", listOf(playing)))
        assertEquals(1, accounts.exceeded("https://reserve.example.com/live/gebruiker/wachtwoord/2.ts", listOf("https://reserve.example.com/live/gebruiker/wachtwoord/1.ts")))
    }

    @Test
    fun eenOnbekendMaximumTeltAlsEen() {
        val accounts = IptvAccounts(path = null)
        val playing = "http://iptv.example.com:8080/live/gebruiker/wachtwoord/1.ts"
        val second = "http://iptv.example.com:8080/live/gebruiker/wachtwoord/2.ts"
        assertNull(accounts.exceeded(playing, emptyList()))
        assertEquals(1, accounts.exceeded(second, listOf(playing)))
        // Dezelfde gegevens op een ander adres zijn voor de aanbieder één abonnement; andere gegevens niet.
        assertEquals(1, accounts.exceeded(second, listOf("http://elders.example.com/live/gebruiker/wachtwoord/1.ts")))
        assertNull(accounts.exceeded(second, listOf("http://elders.example.com/live/gebruiker/iets-anders/1.ts")))

        // Een afspeellijst zonder account: de server telt.
        val list = "https://lijst.example.com/een.m3u8"
        assertEquals(1, accounts.exceeded("https://lijst.example.com:443/twee.m3u8", listOf(list)))
        // De eigen mediaserver stuurt alleen door.
        accounts.linkServers(listOf("https://lijst.example.com/"))
        assertNull(accounts.exceeded("https://lijst.example.com/twee.m3u8", listOf(list)))
    }

    @Test
    fun deKlokSchuiftHetTerugkijkadresPasBovenEenHalveMinuut() {
        val live = "http://iptv.example.com:8080/live/gebruiker/wachtwoord/1.ts"
        val info = assertNotNull(XtreamClient.parseAccount(answer))

        val gelijk = IptvAccounts(path = null, clock = { 1_767_100_000_000L - 10_000L })
        gelijk.remember(provider, info)
        assertEquals(0L to ZoneId.of("Europe/London"), gelijk.adjustment(live))

        val voor = IptvAccounts(path = null, clock = { 1_767_100_000_000L - 120_000L })
        voor.remember(provider, info)
        assertEquals(120_000L, voor.adjustment(live).first)
        assertEquals(0L to ZoneId.systemDefault(), voor.adjustment("http://elders.example.com/live/a/b/1.ts"))
    }

    @Test
    fun blijftBewaardZonderAdresOfGebruikersnaam() {
        val folder = Files.createTempDirectory("iptv-accounts")
        val file = folder.resolve("iptv-accounts.json")
        try {
            IptvAccounts(path = file).remember(provider, assertNotNull(XtreamClient.parseAccount(answer)))
            val stored = Files.readString(file)
            assertFalse(stored.contains("example.com"))
            assertFalse(stored.contains("gebruiker"))
            val playing = "http://iptv.example.com:8080/live/gebruiker/wachtwoord/1.ts"
            assertEquals(1, IptvAccounts(path = file).exceeded(playing, listOf(playing)))
        } finally {
            Files.deleteIfExists(file)
            Files.deleteIfExists(folder)
        }
    }
}
