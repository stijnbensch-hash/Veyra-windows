package com.veyra.windows.data.iptv

/**
 * Bewaakt of een opgehaalde Xtream-zenderlijst volledig genoeg is om de bestaande lijst te
 * vervangen, een op een naast Apple's `VeyraEPGStore.liveCatalogLooksComplete` en
 * `liveCatalogIsPartial` (29 december 2026, `e9fb455b`).
 *
 * Een portal kan onder belasting een afgekapt antwoord geven: alleen radiostreams (TiviOne gaf
 * 399 in plaats van 26.585 zenders) of plotseling veel minder zenders. Zo'n lijst mag niet in de
 * plaats van de goede komen.
 */
class IptvIncompleteCatalog(message: String) : Exception(message)

object IptvCatalogGuard {
    /**
     * Niet leeg, en niet alleen radiostreams terwijl de portal meer dan één categorie heeft.
     * [radioGroups] bevat de kleine-letter-id's en namen van de radiocategorieën.
     */
    fun looksComplete(channels: List<IptvChannel>, categoryCount: Int, radioGroups: Set<String>): Boolean {
        if (channels.isEmpty()) return false
        if (categoryCount <= 1) return true
        if (radioGroups.isEmpty()) return true
        return channels.any { channel ->
            val group = channel.group
            group.isNullOrEmpty() || group.lowercase() !in radioGroups
        }
    }

    /** Alleen radiostreams, of een plotselinge krimp van meer dan driekwart ten opzichte van de vorige lijst. */
    fun isPartial(
        channels: List<IptvChannel>,
        categoryCount: Int,
        radioGroups: Set<String>,
        previousCount: Int?,
    ): Boolean {
        if (!looksComplete(channels, categoryCount, radioGroups)) return true
        if (previousCount != null && previousCount >= 20 && channels.size * 4 < previousCount) return true
        return false
    }

    /** De kleine-letter-id's en namen van categorieën die "radio" in hun naam hebben. */
    fun radioGroups(categories: List<IptvCategory>): Set<String> =
        categories.filter { it.name.contains("radio", ignoreCase = true) }
            .flatMap { listOf(it.id.lowercase(), it.name.lowercase()) }
            .toSet()
}
