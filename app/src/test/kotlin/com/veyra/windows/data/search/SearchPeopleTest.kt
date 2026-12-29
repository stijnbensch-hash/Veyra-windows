package com.veyra.windows.data.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPeopleTest {
    private fun person(
        id: Int,
        name: String,
        popularity: Double,
        knownFor: List<String> = emptyList(),
        profileUrl: String? = "https://image.tmdb.org/t/p/w185/p$id.jpg",
    ) = SearchPeople.PersonCandidate(
        id = id,
        name = name,
        popularity = popularity,
        profileUrl = profileUrl,
        knownForTitles = knownFor,
    )

    @Test
    fun peopleMustFitTheQueryAndHaveAPortrait() {
        val plan = SearchRanking.plan("tom hanks")
        val selection = SearchPeople.select(
            listOf(
                person(1, "Tom Hanks", 10.0),
                person(2, "Colin Hanks", 4.0),
                person(3, "Tom Hanks Jr.", 2.0),
                person(4, "Tom Holland", 30.0),
                person(5, "Tom Hanks", 8.0, profileUrl = null),
            ),
            plan,
            bestTitlePopularity = 0.0,
        )
        assertTrue(selection.isAboutPerson)
        assertEquals(listOf(1, 3), selection.people.map { it.id })
    }

    @Test
    fun aNameIsTheSubjectWhenThePersonBeatsEveryMatchingTitle() {
        val plan = SearchRanking.plan("tom hanks")
        val person = person(1, "Tom Hanks", 10.0)
        assertTrue(SearchPeople.select(listOf(person), plan, bestTitlePopularity = 5.0).isAboutPerson)
        assertFalse(SearchPeople.select(listOf(person), plan, bestTitlePopularity = 10.0).isAboutPerson)
        assertFalse(SearchPeople.select(emptyList(), plan, bestTitlePopularity = 5.0).isAboutPerson)
    }

    @Test
    fun knownForJoinsTheFirstTwoTitles() {
        val plan = SearchRanking.plan("tom hanks")
        val selection = SearchPeople.select(
            listOf(person(1, "Tom Hanks", 10.0, knownFor = listOf("Forrest Gump", "Cast Away", "Toy Story"))),
            plan,
            bestTitlePopularity = 1.0,
        )
        assertEquals("Forrest Gump, Cast Away", selection.people.single().knownFor)
    }

    @Test
    fun sameNameTwiceKeepsTheMostPopularPerson() {
        val plan = SearchRanking.plan("tom hanks")
        val selection = SearchPeople.select(
            listOf(
                person(1, "Tom  Hanks", 5.0),
                person(2, "Tom Hanks", 10.0),
            ),
            plan,
            bestTitlePopularity = 0.0,
        )
        assertEquals(listOf(2), selection.people.map { it.id })
    }

    @Test
    fun outsideAQuestionAboutAPersonUnknownNamesAreDroppedAndTwelveRemain() {
        val plan = SearchRanking.plan("hanks")
        val noise = person(1, "Hanks Nobody", 0.4)
        val low = person(2, "Hanks One", 1.0)
        val many = (1..11).map { person(100 + it, "Hanks Star $it", 30.0 - it) }
        val selection = SearchPeople.select(listOf(noise, low) + many, plan, bestTitlePopularity = 100.0)
        assertFalse(selection.isAboutPerson)
        assertFalse(selection.people.any { it.id == 1 })
        assertTrue(selection.people.any { it.id == 2 })
        assertEquals(SearchPeople.LIMIT, selection.people.size)
        assertEquals("Hanks Star 1", selection.people.first().name)
    }
}
