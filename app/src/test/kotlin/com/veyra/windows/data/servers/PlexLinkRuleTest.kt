package com.veyra.windows.data.servers

import kotlin.test.Test
import kotlin.test.assertEquals

class PlexLinkRuleTest {
    private fun connection(uri: String, local: Boolean = false, relay: Boolean = false) =
        PlexLinkRule.Connection(uri, local, relay)

    @Test
    fun localComesBeforeExternalAndRelayLast() {
        val ordered = PlexLinkRule.ordered(
            listOf(
                connection("https://relay.plex.direct:443", relay = true),
                connection("https://extern.example:32400", local = false),
                connection("http://192.168.1.10:32400", local = true),
            ),
        )
        assertEquals(
            listOf("http://192.168.1.10:32400", "https://extern.example:32400", "https://relay.plex.direct:443"),
            ordered.map { it.uri },
        )
    }

    @Test
    fun relayWinsLastEvenWhenMarkedLocal() {
        val ordered = PlexLinkRule.ordered(
            listOf(
                connection("https://relay.plex.direct:443", local = true, relay = true),
                connection("https://extern.example:32400"),
            ),
        )
        assertEquals(listOf("https://extern.example:32400", "https://relay.plex.direct:443"), ordered.map { it.uri })
    }

    @Test
    fun orderWithinSameRankIsKept() {
        val ordered = PlexLinkRule.ordered(
            listOf(
                connection("https://b.example:32400"),
                connection("https://a.example:32400"),
            ),
        )
        assertEquals(listOf("https://b.example:32400", "https://a.example:32400"), ordered.map { it.uri })
    }

    @Test
    fun accountTakesChosenServerAndUser() {
        val choice = PlexClient.ServerChoice("server-1", "Thuis", "http://192.168.1.10:32400", "token-123")
        val account = PlexLinkRule.account(choice, username = "stijn", userId = "42")
        assertEquals("Thuis", account.name)
        assertEquals(ServerKind.Plex, account.kind)
        assertEquals("http://192.168.1.10:32400", account.url)
        assertEquals("stijn", account.username)
        assertEquals("42", account.userId)
        assertEquals("token-123", account.secret)
    }
}
