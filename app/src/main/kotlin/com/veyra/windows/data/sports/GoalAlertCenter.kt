package com.veyra.windows.data.sports

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.diagnostics.SportMeasurementCenter
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.headerGlass
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll

/** Eén melding bovenin beeld bij een wedstrijd van een favoriet team (Apple: `VeyraGoalAlertCenter.Toast`). */
data class GoalAlert(
    val id: Long,
    val title: String,
    val subtitle: String,
    val matchId: String = "",
    val goal: Boolean = false,
    /** Loopt de wedstrijd op het moment van melden? Dan krijgt de balk op het glas de rode rand (W1618). */
    val live: Boolean = false,
)

/** De zuivere regel die uit twee opeenvolgende scorestanden een melding maakt. */
object GoalAlertDetector {
    /** [scored] is hoeveel de favoriet sinds de vorige ronde scoorde; nul bij een begin, einde of aftrapmelding. */
    data class Draft(val title: String, val subtitle: String, val scored: Int = 0)

    fun scoreLine(match: SportsMatch, home: Int, away: Int, hideScores: Boolean): String =
        if (hideScores) "${match.home.name} – ${match.away.name}"
        else "${match.home.name} $home – $away ${match.away.name}"

    /**
     * Wat er sinds de vorige ronde gebeurde. `prevPhase`/`prevScore` zijn `null` bij de eerste
     * waarneming van een wedstrijd: dan wordt alleen de stand onthouden en komt er geen melding.
     */
    fun detect(
        match: SportsMatch,
        favoriteIds: Set<String>,
        prevPhase: SportsMatch.Phase?,
        prevScore: Pair<Int, Int>?,
        hideScores: Boolean,
        startAlerts: Boolean = true,
        endAlerts: Boolean = true,
    ): Draft? {
        val homeFav = match.home.id in favoriteIds
        val awayFav = match.away.id in favoriteIds
        if (!homeFav && !awayFav) return null
        if (prevPhase == null) return null
        val home = match.homeScore?.trim()?.toIntOrNull()
        val away = match.awayScore?.trim()?.toIntOrNull()
        if (prevPhase == SportsMatch.Phase.Scheduled && match.phase == SportsMatch.Phase.Live) {
            return if (startAlerts) Draft("Begint nu", match.rankedTitle) else null
        }
        if (prevScore != null && home != null && away != null && match.phase == SportsMatch.Phase.Live) {
            val homeDelta = home - prevScore.first
            val awayDelta = away - prevScore.second
            if (homeDelta > 0 && homeFav) return goal(match, match.home, homeDelta, home, away, hideScores)
            if (awayDelta > 0 && awayFav) return goal(match, match.away, awayDelta, home, away, hideScores)
        }
        if (prevPhase == SportsMatch.Phase.Live && match.phase == SportsMatch.Phase.Finished) {
            if (!endAlerts) return null
            val subtitle = if (home != null && away != null) scoreLine(match, home, away, hideScores) else match.rankedTitle
            return Draft("Eindstand", subtitle)
        }
        return null
    }

    /**
     * Een wedstrijd die over [leadMinutes] begint: een aftrapmelding vooraf (Apple:
     * `SportsMatchNoticePlanner` met `settings.reminderLead`). Alleen een programma dat nog
     * niet begonnen is en niet al gemeld is.
     */
    fun kickoff(
        match: SportsMatch,
        favoriteIds: Set<String>,
        nowMillis: Long,
        leadMinutes: Int,
        alreadyShown: Set<String>,
    ): Draft? {
        if (match.phase != SportsMatch.Phase.Scheduled) return null
        if (match.home.id !in favoriteIds && match.away.id !in favoriteIds) return null
        if (match.id in alreadyShown) return null
        val lead = leadMinutes.coerceIn(1, 120) * 60_000L
        val delta = match.date - nowMillis
        if (delta <= 0L || delta > lead) return null
        val minutes = ((delta + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
        val whenText = if (minutes == 1) "over 1 minuut" else "over $minutes minuten"
        return Draft("Begint $whenText", match.rankedTitle)
    }

    private fun goal(
        match: SportsMatch,
        team: SportsTeam,
        delta: Int,
        home: Int,
        away: Int,
        hideScores: Boolean,
    ): Draft {
        val title = when (match.league.sport) {
            SportCategory.Football -> "Doelpunt voor ${team.name}"
            SportCategory.AmericanFootball ->
                if (delta >= 6) "Touchdown voor ${team.name}" else "Field goal voor ${team.name}"
            SportCategory.Basketball -> "Score voor ${team.name}"
        }
        return Draft(title, scoreLine(match, home, away, hideScores), scored = delta)
    }
}

/**
 * Volgt tijdens het gebruik de wedstrijden van favoriete teams en meldt een doelpunt, touchdown,
 * begin of eindstand (Apple: `VeyraGoalAlertCenter`). Alleen gewone ESPN-scoreverzoeken; niets
 * anders gaat de deur uit. De balk staat op de app-root, dus ook boven de speler.
 */
class GoalAlertCenter(private val client: EspnSportsClient) {
    var alert: GoalAlert? by mutableStateOf(null)
        private set

    private var nextId = 1L
    private val lastPhases = HashMap<String, SportsMatch.Phase>()
    private val lastScores = HashMap<String, Pair<Int, Int>>()
    private val shownKickoffs = HashSet<String>()

    /** Wat in dezelfde ronde gebeurde en nog niet in beeld kwam; elke melding krijgt haar eigen beurt. */
    private val waiting = ArrayDeque<GoalAlert>()

    fun dismiss(id: Long) {
        if (alert?.id == id) alert = waiting.removeFirstOrNull()
    }

    private fun show(match: SportsMatch, draft: GoalAlertDetector.Draft) {
        val next = GoalAlert(
            nextId++, draft.title, draft.subtitle, match.id,
            goal = draft.scored > 0,
            live = match.phase == SportsMatch.Phase.Live,
        )
        if (alert == null) {
            alert = next
        } else {
            waiting += next
            while (waiting.size > 5) waiting.removeFirst()
        }
    }

    suspend fun run(
        store: SportsStore,
        leadMinutes: () -> Int = { 5 },
        startAlerts: () -> Boolean = { true },
        endAlerts: () -> Boolean = { true },
        bannerAlerts: () -> Boolean = { true },
    ) {
        while (true) {
            val state = store.state
            if (!state.goalAlerts) {
                delay(60_000)
                continue
            }
            val favorites = state.favoriteTeams
            if (favorites.isEmpty()) {
                delay(120_000)
                continue
            }
            runCatching {
                poll(
                    store, state, favorites, leadMinutes(),
                    startAlerts = startAlerts(), endAlerts = endAlerts(), bannerAlerts = bannerAlerts(),
                )
            }
            delay(45_000)
        }
    }

    private suspend fun poll(
        store: SportsStore,
        state: SportsPersistedState,
        favorites: List<StoredFavoriteTeam>,
        leadMinutes: Int,
        startAlerts: Boolean,
        endAlerts: Boolean,
        bannerAlerts: Boolean,
    ) {
        val favoriteIds = favorites.mapTo(HashSet()) { it.id }
        val knownLeagues = favorites.mapNotNull { it.leagueId }.toSet()
        val namespaces = favorites.mapTo(HashSet()) { it.id.substringBeforeLast(':', missingDelimiterValue = "") }
        val leagues = store.enabledLeagues().filter { league ->
            league.id in knownLeagues ||
                (knownLeagues.isEmpty() && SportsLeague.teamNamespace(league.path) in namespaces)
        }
        if (leagues.isEmpty()) return
        val now = System.currentTimeMillis()
        val results = coroutineScope {
            leagues.map { league -> async { runCatching { client.scoreboard(league, now) }.getOrNull() } }.awaitAll()
        }
        val matches = SportsLogic.visibleFixtures(results.filterNotNull().flatten())
            .filter { it.home.id in favoriteIds || it.away.id in favoriteIds }
        for (match in matches) {
            if (startAlerts) {
                if (bannerAlerts && match.phase == SportsMatch.Phase.Scheduled) {
                    SportMeasurementCenter.reminderPlanned(match.id, match.date, leadMinutes.coerceIn(1, 120) * 60_000L)
                }
                GoalAlertDetector.kickoff(match, favoriteIds, now, leadMinutes, shownKickoffs)?.let { draft ->
                    shownKickoffs += match.id
                    if (bannerAlerts) {
                        show(match, draft)
                        SportMeasurementCenter.reminderShown(match.id)
                    }
                }
            }
            val phase = lastPhases[match.id]
            val score = lastScores[match.id]
            val current = match.homeScore?.trim()?.toIntOrNull()?.let { h ->
                match.awayScore?.trim()?.toIntOrNull()?.let { a -> h to a }
            }
            GoalAlertDetector.detect(
                match, favoriteIds, phase, score, state.hideScores,
                startAlerts = startAlerts, endAlerts = endAlerts,
            )?.let { draft ->
                if (bannerAlerts) {
                    if (draft.scored > 0) SportMeasurementCenter.goalDetected(match, draft.scored)
                    show(match, draft)
                }
            }
            lastPhases[match.id] = match.phase
            if (current != null) lastScores[match.id] = current
        }
    }
}

/** De meldingsbalk bovenin (Apple: `veyraGoalAlertOverlay`). Verdwijnt na zes seconden. */
@Composable
fun GoalAlertOverlay(center: GoalAlertCenter) {
    val current = center.alert ?: return
    LaunchedEffect(current.id) {
        if (current.goal) SportMeasurementCenter.goalShown(current.matchId)
        delay(6_000)
        center.dismiss(current.id)
    }
    Box(
        modifier = Modifier.fillMaxSize().padding(top = 26.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        val shape = RoundedCornerShape(16.dp)
        Column(
            modifier = Modifier
                // Hetzelfde glas als de kop, met een donkere laag eronder: de balk ligt vaak over een licht beeld.
                .clip(shape)
                .background(Color.Black.copy(alpha = 0.40f), shape)
                .headerGlass(shape)
                .then(
                    if (current.live) {
                        Modifier.border(1.5.dp, VeyraColors.red.copy(alpha = 0.85f), shape)
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 22.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(current.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(current.subtitle, color = VeyraColors.cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
