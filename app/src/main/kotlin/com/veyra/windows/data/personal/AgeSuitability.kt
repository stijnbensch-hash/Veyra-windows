package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.ask.AskFilter
import com.veyra.windows.data.poster.PosterEnrichmentRules
import com.veyra.windows.data.poster.PosterEnrichmentStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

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

    /**
     * Of de speler deze titel mag starten. De genres mogen geen zwaar genre zijn en een bekende
     * kijkwijzer moet binnen de grens passen; een ontbrekende kijkwijzer houdt niets tegen
     * (Apple: `VeyraWatchProfiles.allows` in `VeyraPlaybackModel`).
     */
    fun allowsPlayback(genres: Collection<String>, certification: String?): Boolean {
        if (!allows(genres)) return false
        return certification.isNullOrBlank() || WatchProfilesStore.allows(certification, limit)
    }

    /** De genreslugs van een catalogustitel, voor de kijkwijzerregels. */
    fun genresOf(item: CatalogItem): List<String> {
        val isMovie = item.kind == MediaKind.Movie
        return item.genreIds.mapNotNull { AskFilter.slugForGenreId(it, isMovie) }.distinct()
    }

    /**
     * Houdt de titels over die binnen de grens passen (Apple: `VeyraAgeSuitability.fitting`).
     * Zonder bekende kijkwijzer wordt die bij de client opgevraagd in groepjes van acht en
     * onthouden in `PosterEnrichmentStore`, zodat een volgende ronde hem niet opnieuw vraagt.
     */
    suspend fun fitting(
        items: List<CatalogItem>,
        client: TmdbClient? = null,
    ): List<CatalogItem> = coroutineScope {
        val kept = mutableListOf<CatalogItem>()
        val rest = items.filter { allows(genresOf(it)) }.toMutableList()
        while (rest.isNotEmpty()) {
            val group = rest.take(8)
            repeat(group.size) { rest.removeAt(0) }
            val verdicts = group.map { item ->
                async {
                    val slugs = genresOf(item)
                    var cert = PosterEnrichmentStore.certification(item.kind, item.id)
                    if (cert == null && client != null && item.id > 0) {
                        cert = runCatching {
                            if (item.kind == MediaKind.Movie) {
                                client.releaseDates(item.id)?.let { PosterEnrichmentRules.certification(it) }
                            } else {
                                client.contentRating(item.id)
                            }
                        }.getOrNull()
                        if (cert != null) PosterEnrichmentStore.rememberCertification(item.kind, item.id, cert)
                    }
                    item.takeIf { allows(cert, slugs) }
                }
            }.awaitAll()
            kept += verdicts.filterNotNull()
        }
        kept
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
