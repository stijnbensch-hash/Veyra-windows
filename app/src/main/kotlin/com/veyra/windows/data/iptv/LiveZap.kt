package com.veyra.windows.data.iptv

/**
 * De zenders waar de kijker vanuit de speler doorheen kan met "Vorige zender" en "Volgende zender" (Apple:
 * `changeLiveChannel` in `PlayerSubtitleControls.swift`). Het is de lijst waaruit de zender gestart is: de gekozen
 * categorie of map in de gids, of de gids op Home. De lijst blijft gelijk zolang er gekeken wordt, ook als "Recent"
 * intussen van volgorde verandert.
 */
class LiveZapList(
    private val channels: List<IptvChannel>,
    private val open: (IptvChannel, LiveZapList) -> Unit,
) {
    /** De zender [offset] plaatsen verder dan [currentId]; aan het einde weer vooraan, net als op Apple. */
    fun neighbour(currentId: String, offset: Int): IptvChannel? {
        if (channels.size < 2) return null
        val index = channels.indexOfFirst { it.id == currentId }
        if (index < 0) return if (offset < 0) channels.last() else channels.first()
        return channels[Math.floorMod(index + offset, channels.size)].takeIf { it.id != currentId }
    }

    /** Opent de buurzender. `false` als er geen andere zender is. */
    fun step(currentId: String, offset: Int): Boolean {
        val next = neighbour(currentId, offset) ?: return false
        open(next, this)
        return true
    }

    companion object {
        private const val CONTENT_PREFIX = "live:"

        /** De zender achter een afspeelverzoek; `null` bij terugkijken, want dat is een opname. */
        fun channelId(contentId: String): String? =
            contentId.takeIf { it.startsWith(CONTENT_PREFIX) }?.removePrefix(CONTENT_PREFIX)
    }
}
