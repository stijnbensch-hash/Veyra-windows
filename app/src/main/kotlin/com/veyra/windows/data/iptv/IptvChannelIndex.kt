package com.veyra.windows.data.iptv

/**
 * Een index op zender-id en op de eerste zender van elke groep (Apple's
 * `VeyraEPGStore.visibleChannel(id:)` / `anyChannel(id:)`, commit `76062fd1` en `f00a02d3`):
 * met tienduizenden zenders stond een scherm anders seconden stil terwijl het voor elke
 * laatst bekeken zender of elke groep de hele lijst afliep. Bij een dubbele id wint de eerste,
 * net als bij zoeken van voren naar achteren.
 */
class IptvChannelIndex(channels: List<IptvChannel>) {
    private val byId: Map<String, IptvChannel>
    private val firstByGroup: Map<String, IptvChannel>

    init {
        val ids = LinkedHashMap<String, IptvChannel>(channels.size)
        val groups = LinkedHashMap<String, IptvChannel>()
        for (channel in channels) {
            ids.putIfAbsent(channel.id, channel)
            val group = channel.group
            if (!group.isNullOrBlank()) groups.putIfAbsent(group, channel)
        }
        byId = ids
        firstByGroup = groups
    }

    /** Een zender op id, of `null` als die niet in de lijst staat. */
    fun channel(id: String): IptvChannel? = byId[id]

    /** Staat er een zender met dit id in de lijst? */
    fun contains(id: String): Boolean = byId.containsKey(id)

    /** De eerste zender van een categorie/groep, voor de verbergsleutel en het filter. */
    fun firstInGroup(group: String): IptvChannel? = firstByGroup[group]
}
