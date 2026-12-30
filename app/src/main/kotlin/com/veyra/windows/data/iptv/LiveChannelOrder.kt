package com.veyra.windows.data.iptv

/** De volgorde van favorieten, recente zenders en eigen mappen (Apple: `VeyraEPGStore.favoriteRows` en `moveFavorites`). */
object LiveChannelOrder {
    /** De zenders uit [ids], in die volgorde; wat niet bestaat valt weg. */
    fun arranged(channels: List<IptvChannel>, ids: List<String>): List<IptvChannel> {
        val byId = channels.associateBy { it.id }
        return ids.distinct().mapNotNull { byId[it] }
    }

    /**
     * Verplaatst [id] één plek binnen wat de kijker ziet. Favorieten die nu niet getoond worden (verborgen of van een
     * aanbieder die uit staat) houden hun plaats.
     */
    fun moved(ids: List<String>, shown: List<String>, id: String, offset: Int): List<String> {
        val target = shown.getOrNull(shown.indexOf(id).takeIf { it >= 0 }?.plus(offset) ?: return ids) ?: return ids
        val next = ids.toMutableList()
        val from = next.indexOf(id)
        val to = next.indexOf(target)
        if (from < 0 || to < 0) return ids
        next.removeAt(from)
        next.add(to, id)
        return next
    }
}
