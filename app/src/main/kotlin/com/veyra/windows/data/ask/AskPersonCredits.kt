package com.veyra.windows.data.ask

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.PersonCredit

/**
 * De series uit iemands filmografie voor "Vraag Veyra" (Apple: `TMDBPersonCredit.isSeriesRole` en
 * `VeyraSearchService.seriesQuietly(personID:)`, commit `f8213cd7`).
 *
 * TMDB's `discover/tv` met `with_people` geeft bij een acteur ook praatprogramma's, nieuws en
 * realityseries waarin hij te gast was; dan stond "Saturday Night Live" bovenaan. De filmografie
 * (`combined_credits`) weet welke rol het was en in hoeveel afleveringen. Een gastrol in een
 * praatprogramma of het nieuws telt niet: minstens twee afleveringen en geen "Self"/"Himself".
 */
object AskPersonCredits {
    /** Nieuws, reality en praatprogramma's: daar is iemand te gast, geen rol. */
    private val talkAndNewsGenres = setOf(10763, 10764, 10767)
    private val selfRoles = listOf("self", "himself", "herself", "zichzelf", "narrator")
    private const val LIMIT = 20

    fun isSeriesRole(credit: PersonCredit): Boolean {
        if (credit.isMovie) return false
        if (credit.genreIds.any { it in talkAndNewsGenres }) return false
        val character = credit.character?.trim().orEmpty()
        if (character.isNotEmpty()) {
            val role = character.lowercase()
            if (selfRoles.any { role.startsWith(it) }) return false
            return (credit.episodeCount ?: 0) >= 2
        }
        return credit.job != null
    }

    fun seriesFromCredits(credits: List<PersonCredit>, filter: AskFilter = AskFilter()): List<CatalogItem> {
        return credits
            .filter { credit ->
                isSeriesRole(credit) &&
                    (credit.voteCount ?: 0) >= 50 &&
                    filter.allows(credit.genreIds.mapNotNull { AskFilter.slugForGenreId(it, false) }, isMovie = false)
            }
            .sortedByDescending { it.voteCount ?: 0 }
            .take(LIMIT)
            .map { it.toCatalogItem() }
    }
}
