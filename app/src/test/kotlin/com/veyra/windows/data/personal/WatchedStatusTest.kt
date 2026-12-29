package com.veyra.windows.data.personal

import com.veyra.windows.data.trakt.WatchedShowDetails
import kotlin.test.Test
import kotlin.test.assertEquals

class WatchedStatusTest {
    @Test
    fun continueProgressCountsWatchedAndCurrentEpisodeAgainstAired() {
        val status = buildWatchedStatus(
            events = emptyList(),
            traktShows = WatchedShowDetails(
                counts = mapOf(1399L to 3),
                episodes = emptySet(),
                totals = mapOf(1399L to 10),
            ),
        )
        // (3 gezien + 0,5 van de lopende aflevering) / 10 uitgezonden = 0,35.
        assertEquals(0.35f, status.continueProgress(1399L, 0.5f), 0.0001f)
        // Zonder bekende aantallen blijft de voortgang in de lopende aflevering staan.
        assertEquals(0.4f, status.continueProgress(42L, 0.4f), 0.0001f)
        assertEquals(0.4f, status.continueProgress(null, 0.4f), 0.0001f)
    }
}
