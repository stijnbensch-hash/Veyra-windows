package com.veyra.windows.data.search

import com.veyra.windows.data.SearchPerson

/**
 * De acteurs en makers in de zoekresultaten (Apple's `VeyraSearchService.people`, 26 december
 * 2026, commit 04b36130). Wie "tom hanks" typt zoekt zijn films, en die staan op zijn pagina;
 * de catalogus geeft op zo'n vraag alleen documentaires over hem. Alleen wie bij de vraag past
 * en een portret heeft telt, bekendste eerst, en de vraag gaat over iemand als de bekendste
 * passende persoon populairder is dan de bekendste passende titel.
 */
object SearchPeople {
    /** Onder deze populariteit is het bijna altijd een naamgenoot die niemand zoekt ("Aggy Dune" bij "dune"). */
    const val MINIMUM_POPULARITY: Double = 1.0
    const val LIMIT: Int = 12

    /** Eén persoon zoals TMDB hem in `search/multi` teruggaf, vertaald naar wat de selectie nodig heeft. */
    data class PersonCandidate(
        val id: Int,
        val name: String,
        val popularity: Double = 0.0,
        val profileUrl: String? = null,
        /** Titels uit `known_for`: waar je iemand van kent. */
        val knownForTitles: List<String> = emptyList(),
    )

    data class Selection(
        val people: List<SearchPerson> = emptyList(),
        val isAboutPerson: Boolean = false,
    )

    fun select(
        candidates: List<PersonCandidate>,
        plan: SearchRanking.Plan,
        bestTitlePopularity: Double = 0.0,
    ): Selection {
        val seen = HashSet<String>()
        val found = candidates
            .filter { it.profileUrl != null }
            .filter {
                SearchRanking.tier(SearchRanking.Candidate(position = 0, title = it.name), plan) < 4
            }
            .sortedByDescending { it.popularity }
            .filter { seen.add(SearchRanking.normalized(it.name)) }
        val isAboutPerson = (found.firstOrNull()?.popularity ?: 0.0) > bestTitlePopularity
        val people = found
            .filter { isAboutPerson || it.popularity >= MINIMUM_POPULARITY }
            .take(LIMIT)
            .map { person ->
                SearchPerson(
                    id = person.id,
                    name = person.name,
                    profileUrl = person.profileUrl,
                    knownFor = person.knownForTitles.take(2).joinToString(", "),
                )
            }
        return Selection(people = people, isAboutPerson = isAboutPerson)
    }
}
