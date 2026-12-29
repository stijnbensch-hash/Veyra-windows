package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.sports.SportCategory
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.data.sports.SportsStore
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.VeyraNowRailHeader

/**
 * De Home-rij "Sport" (Apple: `SportSection` op Home, `VeyraSportsHome`-secties): de kop
 * "Sport" met het aantal live en komende wedstrijden, en per rij de kaarten uit
 * `SportsMatchCard`: eerst "Favorieten" (je favoriete teams, live en daarna het eerstvolgende)
 * en dan één rij per aangezette sport. Een kaart opent de Sport-pagina; daar staan de
 * wedstrijddetails en samenvattingen. Een stand volgt "Uitslag verbergen tot tik".
 */
@Composable
fun HomeSportRow(
    events: List<SportsMatch>,
    now: Long,
    store: SportsStore,
    onOpenSports: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val favoriteTeams = store.state.favoriteTeams
    val favoriteIds = remember(favoriteTeams) { favoriteTeams.mapTo(HashSet()) { it.id } }
    val liveCount = events.count { it.phase == SportsMatch.Phase.Live }
    val comingCount = events.count { it.phase == SportsMatch.Phase.Scheduled && it.date >= now }
    val myTeams = remember(events, favoriteIds, now) {
        events
            .filter { it.home.id in favoriteIds || it.away.id in favoriteIds }
            .filter { it.phase == SportsMatch.Phase.Live || (it.phase == SportsMatch.Phase.Scheduled && it.date >= now) }
            .sortedWith(compareBy<SportsMatch> { if (it.phase == SportsMatch.Phase.Live) 0 else 1 }.thenBy { it.date })
            .take(10)
    }
    val sportRows = remember(events, now) {
        val windowEnd = now + 24 * 3600_000L
        val shown = events.filter {
            it.phase == SportsMatch.Phase.Live ||
                (it.phase == SportsMatch.Phase.Scheduled && it.date in now..windowEnd)
        }
        SportCategory.entries.mapNotNull { category ->
            val list = shown
                .filter { it.league.sport == category }
                .sortedWith(compareBy<SportsMatch> { if (it.phase == SportsMatch.Phase.Live) 0 else 1 }.thenBy { it.date })
                .take(8)
            if (list.isEmpty()) null else category.displayName to list
        }
    }
    val rows: List<Pair<String, List<SportsMatch>>> = buildList {
        if (myTeams.isNotEmpty()) add("Favorieten" to myTeams)
        addAll(sportRows)
    }
    if (rows.isEmpty()) return

    Column(modifier.padding(horizontal = 14.dp)) {
        // De kop van de Now-pagina (wit, hoofdletters, rustende lijn) met de "Alles"-capsule naar
        // Sport; de teller staat eronder. De cyaantitel met lopende lijn hoort bij de oude iPhone-Home.
        VeyraNowRailHeader(title = "Sport", onAction = onOpenSports)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "$liveCount live · $comingCount komende",
            color = VeyraColors.ice.copy(alpha = 0.62f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(10.dp))
        rows.forEachIndexed { index, (title, matches) ->
            if (index > 0) Spacer(Modifier.height(14.dp))
            Text(
                text = title.uppercase(),
                color = VeyraColors.cyan.copy(alpha = 0.85f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
            )
            Spacer(Modifier.height(6.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
            ) {
                itemsIndexed(
                    items = matches,
                    key = { itemIndex, match -> "home-sport:$title:${match.id}:$itemIndex" },
                ) { _, match ->
                    SportsMatchCard(
                        match = match,
                        now = now,
                        store = store,
                        onOpen = onOpenSports,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}
