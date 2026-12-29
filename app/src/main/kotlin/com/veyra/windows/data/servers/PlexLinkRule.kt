package com.veyra.windows.data.servers

/**
 * Regels van de Plex-koppelroute met een code (Apple: `PlexLinkFlow` en `PlexClient.servers`, W1471).
 * Een account kan meerdere servers hebben, elk met een lijst verbindingen. We proberen het eerste
 * bereikbare adres in de volgorde lokaal, extern, relay; de relay is traag en beperkt en komt dus
 * altijd als laatste. Een keuze valt terug op het gebruikerstoken als de server geen eigen token gaf.
 */
object PlexLinkRule {
    data class Connection(val uri: String, val local: Boolean, val relay: Boolean)

    fun rank(connection: Connection): Int = when {
        connection.relay -> 2
        connection.local -> 0
        else -> 1
    }

    /** Bewaart de volgorde binnen dezelfde rang (de lijst van Plex is dan de voorkeursvolgorde). */
    fun ordered(connections: List<Connection>): List<Connection> =
        connections.withIndex()
            .sortedWith(compareBy({ rank(it.value) }, { it.index }))
            .map { it.value }

    fun account(
        choice: PlexClient.ServerChoice,
        username: String,
        userId: String,
        kind: ServerKind = ServerKind.Plex,
    ): MediaServerAccount = MediaServerAccount(
        name = choice.name,
        kind = kind,
        url = choice.url,
        username = username,
        userId = userId,
        secret = choice.token,
    )
}
