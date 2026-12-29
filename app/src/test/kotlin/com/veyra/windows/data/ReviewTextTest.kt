package com.veyra.windows.data

import kotlin.test.Test
import kotlin.test.assertEquals

/** Port van Apple's ReviewTextTests (W1472): TMDB-recensies komen in Markdown binnen. */
class ReviewTextTest {
    private fun plain(content: String) = Review.plainText(content)

    @Test
    fun markdownBecomesPlainText() {
        assertEquals("Terug\nDe Avengers zijn niet helemaal", plain("## Terug\nDe Avengers zijn **niet** helemaal"))
        assertEquals(
            "Met Avengers: Doomsday. En meer",
            plain("Met **[Avengers: Doomsday](https://example.com/film)**. En _meer_"),
        )
        assertEquals("Citaat en nadruk", plain("> <em>Citaat</em> en *nadruk*"))
    }

    @Test
    fun ordinaryTextStaysAsItIs() {
        val text = "Een 7 * 8 rekensom, een snake_case_naam en een score van #1."
        assertEquals(text, plain(text))
    }
}
