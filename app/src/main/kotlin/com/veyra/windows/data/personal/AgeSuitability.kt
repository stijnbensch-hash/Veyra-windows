package com.veyra.windows.data.personal

/**
 * Wat een kinderprofiel voorgesteld krijgt (Apple: `VeyraAgeSuitability`). De speler houdt een
 * te oude titel al tegen; hiermee doen "Voor jou", "Vraag Veyra" en de rest dat ook.
 * Een gewoon profiel merkt hier niets van.
 */
data class AgeSuitability(val limit: Int) {
    fun allows(genres: Collection<String>): Boolean {
        if (limit >= 16) return true
        return genres.none { it.lowercase() in HEAVY }
    }

    fun allows(certification: String?, genres: Collection<String>): Boolean {
        if (!allows(genres)) return false
        val age = certification?.takeIf { it.isNotBlank() }?.let { WatchProfilesStore.minimumAge(it) }
            ?: return limit >= 16 || genres.any { it.lowercase() in FAMILY }
        return age <= limit
    }

    companion object {
        const val KIDS_DEFAULT = 12

        /** Genres die onder de zestien niet voorgesteld worden, ook niet als de kijkwijzer milder is. */
        val HEAVY: Set<String> = setOf("horror", "thriller", "crime", "war")

        /** Zonder kijkwijzer blijven alleen titels staan die duidelijk voor het gezin zijn. */
        val FAMILY: Set<String> = setOf("family", "animation", "kids")

        /** De grens van het actieve profiel, of null als het geen kinderprofiel is. */
        fun current(profiles: WatchProfilesStore): AgeSuitability? {
            if (!profiles.isKidsProfile) return null
            return AgeSuitability(profiles.activeAgeLimit ?: KIDS_DEFAULT)
        }
    }
}
