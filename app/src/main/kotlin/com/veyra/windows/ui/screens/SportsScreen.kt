package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.sports.EspnSportsClient
import com.veyra.windows.data.sports.SportsBadgeStore
import com.veyra.windows.data.sports.SportsFormat
import com.veyra.windows.data.sports.SportsHighlight
import com.veyra.windows.data.sports.SportsLeague
import com.veyra.windows.data.sports.SportsLogic
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.data.sports.SportsStore
import com.veyra.windows.data.sports.SportsTeam
import com.veyra.windows.data.sports.TheSportsDbClient
import com.veyra.windows.data.sports.theSportsDbSport
import com.veyra.windows.data.sports.toStored
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.data.sports.SportChannelSearchResult
import java.time.ZoneId

/**
 * De Sport-pagina van Veyra voor Windows, gelijk aan Apple's `VeyraSportsHome` (iOS/macOS):
 * dezelfde identity header, "Jouw teams", "Jouw competities", "Live voor jou" (grote stage met
 * chips), "Vandaag" (tijdlijn), "Binnenkort" (per dag), "Afgelopen" (uitslagen) en "Ontdek meer".
 * De wedstrijden komen uit dezelfde ESPN-bronnen als Apple: één venster van vier uur terug tot
 * 21 dagen vooruit (`ESPNScoresClient.matches(league:from:to:)`), elke minuut bijgewerkt.
 */
@Composable
fun SportsScreen(
    store: SportsStore,
    client: EspnSportsClient,
    sportsDb: TheSportsDbClient,
    badgeStore: SportsBadgeStore,
    onPlayHighlight: (SportsHighlight, SportsMatch) -> Unit,
    onOpenSettings: () -> Unit,
    chooseChannelOnTap: Boolean = true,
    searchChannels: (suspend (SportsMatch) -> SportChannelSearchResult)? = null,
    onPlayChannel: ((IptvChannel, IptvProgramme?) -> Unit)? = null,
    /** Vanaf Home aangeklikt livebalkje (Apple: `VeyraHomeLiveMatchCard` → `onPlay(event, .live)`). */
    autoPlayMatch: SportsMatch? = null,
    /** In plaats van meteen afspelen: de zenderkeuze openen (Apple: `onPlay(event, .chooseChannel)`). */
    autoPlayChooseChannel: Boolean = false,
    onAutoPlayConsumed: (() -> Unit)? = null,
) {
    val zone = remember { ZoneId.systemDefault() }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var matches by remember { mutableStateOf<List<SportsMatch>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var hasLoaded by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var lastFetchAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var badges by remember { mutableStateOf(badgeStore.all()) }

    var openLeague by remember { mutableStateOf<SportsLeague?>(null) }
    var openTeam by remember { mutableStateOf<com.veyra.windows.data.sports.StoredFavoriteTeam?>(null) }
    var openMatch by remember { mutableStateOf<SportsMatch?>(null) }

    val storeState = store.state
    val enabledLeagues = remember(storeState.enabledCategories, storeState.enabledLeagueIds) {
        store.enabledLeagues()
    }
    val enabledKey = remember(enabledLeagues) { enabledLeagues.joinToString(",") { it.id } }

    // Het wedstrijdvenster van Apple: vier uur terug tot 21 dagen vooruit, per aangezette competitie.
    LaunchedEffect(enabledKey, reloadKey) {
        val leagues = enabledLeagues
        lastFetchAt = System.currentTimeMillis()
        if (leagues.isEmpty()) {
            matches = emptyList()
            loading = false
            hasLoaded = true
            return@LaunchedEffect
        }
        if (!hasLoaded) loading = true
        val from = System.currentTimeMillis() - 4 * 3600_000L
        val to = System.currentTimeMillis() + 21 * 24 * 3600_000L
        val results = coroutineScope {
            leagues.map { league ->
                async { league.id to runCatching { client.scoreboardRange(league, from, to) }.getOrNull() }
            }.awaitAll()
        }
        var next = matches.filter { match -> leagues.any { it.id == match.league.id } }
        for ((leagueId, fresh) in results) {
            val kept = matches.filter { it.league.id == leagueId }
            val replacement = fresh ?: kept
            next = next.filterNot { it.league.id == leagueId } + replacement
        }
        matches = next
            .filter { store.isLeagueEnabled(it.league.id) }
            .distinctBy { it.id }
            .sortedWith(compareBy<SportsMatch> { it.date }.thenBy { it.id })
        hasLoaded = true
        loading = false
    }

    // Elke minuut de klok bijwerken; met een live wedstrijd meteen verversen, anders elke vijf minuten.
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            now = System.currentTimeMillis()
            val liveNow = matches.any { it.phase == SportsMatch.Phase.Live }
            if (liveNow || now - lastFetchAt >= 300_000L) reloadKey += 1
        }
    }

    // Teams zonder ESPN-logo één voor één een TheSportsDB-badge geven (alleen als dat aanstaat).
    // Een naam die deze sessie al geprobeerd is (ook zonder resultaat), wordt niet opnieuw gevraagd.
    val attemptedBadges = remember { mutableSetOf<String>() }
    LaunchedEffect(matches, storeState.extraTeamBadges) {
        if (!storeState.extraTeamBadges) return@LaunchedEffect
        val missing = matches
            .flatMap { listOf(it.home to it.league, it.away to it.league) }
            .filter { (team, _) -> team.logoUrl.isNullOrBlank() }
            .distinctBy { (team, _) -> team.name.lowercase() }
            .filter { (team, _) ->
                badgeStore.get(team.name) == null && attemptedBadges.add(team.name.lowercase())
            }
            .take(4)
        if (missing.isEmpty()) return@LaunchedEffect
        for ((team, league) in missing) {
            val url = badgeStore.lookup(team.name, league.sport.theSportsDbSport(), sportsDb) ?: continue
            badges = badges + (team.name.lowercase() to url)
            delay(2_300L)
        }
    }

    // Alle wedstrijden met badges, voor de tegels per competitie; wat "Vandaag", "Binnenkort",
    // "Jouw teams" en de rijen tonen valt samen tot één regel per wedstrijd (Apple:
    // `VeyraSportFixtureList.split`, 27 december 2026).
    val allMatches = remember(matches, badges) {
        if (badges.isEmpty()) matches else SportsLogic.withBadges(matches, badges)
    }
    val shownMatches = remember(allMatches) { SportsLogic.visibleFixtures(allMatches) }
    val favoriteTeams = storeState.favoriteTeams
    val favoriteIds = remember(favoriteTeams) { favoriteTeams.mapTo(HashSet()) { it.id } }
    val favoriteLeagueNames = remember(enabledLeagues) { enabledLeagues.mapTo(HashSet()) { it.name } }
    val hasPersonalContent = favoriteTeams.isNotEmpty() || enabledLeagues.isNotEmpty()
    val hideScores = store.hideScores()

    val scope = rememberCoroutineScope()
    var channelQuery by remember { mutableStateOf<SportsMatch?>(null) }
    var channelLoading by remember { mutableStateOf(false) }
    var channelResult by remember { mutableStateOf<SportChannelSearchResult?>(null) }
    var channelFailed by remember { mutableStateOf(false) }

    fun chooseChannels(match: SportsMatch, forceDialog: Boolean = false) {
        val search = searchChannels ?: return
        val play = onPlayChannel ?: return
        channelQuery = match
        channelResult = null
        channelFailed = false
        channelLoading = true
        scope.launch {
            val found = runCatching { search(match) }.getOrNull()
            if (found == null) {
                channelFailed = true
                channelLoading = false
                return@launch
            }
            if (!forceDialog && !chooseChannelOnTap) {
                // Apple: zonder "Zender kiezen bij tik" speelt een zekere match meteen; een
                // wedstrijd die alleen op de competitie lijkt blijft een keuze voor de kijker.
                val pick = found.matches.firstOrNull { it.confidence.certain && it.isLive }
                    ?: found.matches.firstOrNull { it.confidence.certain }
                if (pick != null) {
                    channelLoading = false
                    channelQuery = null
                    play(pick.channel, pick.programme)
                    return@launch
                }
            }
            channelResult = found
            channelLoading = false
        }
    }

    // Een tik op een livebalkje op Home start meteen de zenderzoektocht van die wedstrijd, zoals
    // Apple's `onPlay(event, .live)`; zonder vaste zender opent dan de zenderkeuze.
    val autoPlay = autoPlayMatch
    LaunchedEffect(autoPlay?.id, autoPlayChooseChannel) {
        if (autoPlay != null) {
            onAutoPlayConsumed?.invoke()
            chooseChannels(autoPlay, forceDialog = autoPlayChooseChannel)
        }
    }

    val matchScreen = openMatch
    val leagueScreen = openLeague
    val teamScreen = openTeam
    when {
        matchScreen != null -> SportsMatchDetailScreen(
            match = matchScreen,
            store = store,
            client = client,
            onBack = { openMatch = null },
            onPlayHighlight = onPlayHighlight,
            onChooseChannel = if (searchChannels != null && onPlayChannel != null) {
                { chooseChannels(matchScreen) }
            } else null,
        )
        leagueScreen != null -> SportsLeagueDetailScreen(
            league = leagueScreen,
            store = store,
            client = client,
            onBack = { openLeague = null },
            onOpenTeam = { team, league ->
                openTeam = store.favoriteTeams().firstOrNull { it.id == team.id } ?: team.toStored(league)
            },
            onOpenMatch = { openMatch = it },
        )
        teamScreen != null -> SportsTeamDetailScreen(
            team = teamScreen,
            store = store,
            client = client,
            onBack = { openTeam = null },
            onOpenMatch = { openMatch = it },
            onOpenLeague = { openLeague = it },
        )
        else -> {
            val todayStart = SportsFormat.startOfDay(now, zone)
            val tomorrowStart = SportsFormat.shiftDay(todayStart, 1, zone)
            fun rank(match: SportsMatch): Int = when {
                match.home.id in favoriteIds || match.away.id in favoriteIds -> 0
                match.league.name in favoriteLeagueNames -> 1
                else -> 2
            }
            val liveForYou = shownMatches
                .filter { it.phase == SportsMatch.Phase.Live }
                .sortedWith(compareBy<SportsMatch> { rank(it) }.thenBy { it.date })
            val todayEvents = shownMatches
                .filter { it.date >= todayStart && it.date < tomorrowStart }
                .sortedWith(compareBy<SportsMatch> { it.date }.thenBy { rank(it) })
            val upcomingEvents = shownMatches
                .filter { it.date >= tomorrowStart && (
                    it.home.id in favoriteIds || it.away.id in favoriteIds || it.league.name in favoriteLeagueNames
                    ) }
                .sortedBy { it.date }
                .take(30)
            val results = shownMatches
                .filter {
                    it.phase == SportsMatch.Phase.Finished && it.date < todayStart && (
                        it.home.id in favoriteIds || it.away.id in favoriteIds || it.league.name in favoriteLeagueNames
                        )
                }
                .sortedByDescending { it.date }
                .take(8)
            val personalIds = remember(liveForYou, todayEvents, upcomingEvents, results) {
                (liveForYou + todayEvents + upcomingEvents + results).mapTo(HashSet()) { it.id }
            }
            val discover = fixtures(shownMatches, now, todayStart, 16).filter { it.id !in personalIds }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(32.dp),
            ) {
                // Kop met het cyaan streepje onder "Sport", zoals Apple's identity header.
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(VeyraColors.cyan))
                        Text(
                            text = "VEYRA SPORT",
                            color = VeyraColors.cyan.copy(alpha = 0.9f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                        )
                    }
                    Text(
                        text = "Sport",
                        color = Color.White,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Box(
                        Modifier
                            .width(40.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(VeyraColors.cyan.copy(alpha = 0.7f)),
                    )
                }

                if (loading && matches.isEmpty()) {
                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                        VeyraLoading("Wedstrijden laden…")
                    }
                    return@Column
                }

                if (hasPersonalContent) {
                    // "Jouw teams": favoriete teams met hun live of eerstvolgende wedstrijd.
                    if (favoriteTeams.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            SportsSectionLabel("Jouw teams")
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                for (stored in favoriteTeams) {
                                    val team = SportsTeam(
                                        id = stored.id,
                                        name = stored.name,
                                        abbreviation = stored.abbreviation,
                                        logoUrl = stored.logoUrl,
                                    )
                                    val next = myTeamEvents(shownMatches, setOf(stored.id), now, todayStart, 1).firstOrNull()
                                    val live = next?.phase == SportsMatch.Phase.Live
                                    val liveScore = if (next != null && live) matchScoreText(next, hideScores) else null
                                    val meta = when {
                                        next == null -> null
                                        live -> liveScore ?: "Live"
                                        else -> SportsFormat.whenLabel(next.date, now, zone)
                                    }
                                    SportsTeamTile(
                                        team = team,
                                        live = live,
                                        metaLine = meta,
                                        onOpen = { openTeam = stored },
                                        metaSpoiler = liveScore != null,
                                    )
                                }
                            }
                        }
                    }

                    // "Jouw competities": alle aangezette competities, gesorteerd op live en eerstvolgende.
                    if (enabledLeagues.isNotEmpty()) {
                        val tileMatches = remember(allMatches) { allMatches.distinctBy { it.id } }
                        val sortedLeagues = enabledLeagues.sortedWith(
                            compareByDescending<SportsLeague> { league ->
                                tileMatches.count { it.league.id == league.id && it.phase == SportsMatch.Phase.Live }
                            }.thenBy { league ->
                                tileMatches.filter { it.league.id == league.id && it.date > now }
                                    .minOfOrNull { it.date } ?: Long.MAX_VALUE
                            },
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            SportsSectionLabel("Jouw competities")
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                for (league in sortedLeagues) {
                                    SportsLeagueTile(league = league, onOpen = { openLeague = league })
                                }
                            }
                        }
                    }

                    SportsLiveStage(
                        events = liveForYou,
                        now = now,
                        store = store,
                        onOpen = { openMatch = it },
                    )
                    SportsTodayTimeline(
                        events = todayEvents,
                        now = now,
                        favorites = favoriteIds,
                        store = store,
                        onOpen = { openMatch = it },
                    )
                    SportsUpcomingSection(
                        events = upcomingEvents,
                        now = now,
                        store = store,
                        onOpen = { openMatch = it },
                    )
                    SportsResultsSection(
                        events = results,
                        now = now,
                        store = store,
                        onOpen = { openMatch = it },
                    )
                } else {
                    VeyraEmptyState(
                        title = "Geen favoriete teams of competities",
                        message = "Kies je sporten en competities in Instellingen.",
                        action = { VeyraButton(text = "Open instellingen", onClick = onOpenSettings) },
                    )
                }

                SportsDiscoverSection(
                    events = discover,
                    now = now,
                    store = store,
                    onOpen = { openMatch = it },
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    val asking = channelQuery
    if (asking != null) {
        SportChannelDialog(
            match = asking,
            loading = channelLoading,
            result = channelResult,
            failed = channelFailed,
            onPlay = { channel, programme ->
                channelQuery = null
                onPlayChannel?.invoke(channel, programme)
            },
            onDismiss = { channelQuery = null },
        )
    }
}

/**
 * Apple's `VeyraSportViewModel.fixtures(at:limit:)`: live en komende 24 uur eerst, anders de
 * eerstvolgende wedstrijden binnen het venster, en pas daarna de laatste uitslagen.
 */
private fun fixtures(
    matches: List<SportsMatch>,
    now: Long,
    todayStart: Long,
    limit: Int,
): List<SportsMatch> {
    val windowEnd = todayStart + 8 * 24 * 3600_000L
    val pool = matches.filter { (it.date >= todayStart && it.date < windowEnd) || it.phase == SportsMatch.Phase.Live }
    val live = pool.filter { it.phase == SportsMatch.Phase.Live }
    val soon = pool.filter { it.phase == SportsMatch.Phase.Scheduled && it.date > now && it.date < now + 24 * 3600_000L }
    val coming = (live + soon).take(limit)
    if (coming.isNotEmpty()) return coming
    val later = pool.filter { it.phase == SportsMatch.Phase.Scheduled && it.date > now }.take(limit)
    if (later.isNotEmpty()) return later
    return pool.filter { it.phase == SportsMatch.Phase.Finished }.sortedByDescending { it.date }.take(limit)
}

/**
 * Apple's `VeyraSportViewModel.myTeamEvents`: live wedstrijden van het team eerst, dan de
 * eerstvolgende binnen het venster, en anders de laatste afgelopen wedstrijd.
 */
private fun myTeamEvents(
    matches: List<SportsMatch>,
    teamIds: Set<String>,
    now: Long,
    todayStart: Long,
    limit: Int,
): List<SportsMatch> {
    if (teamIds.isEmpty()) return emptyList()
    val windowEnd = todayStart + 8 * 24 * 3600_000L
    val mine = matches.filter { event ->
        (event.home.id in teamIds || event.away.id in teamIds) &&
            ((event.date >= todayStart && event.date < windowEnd) || event.phase == SportsMatch.Phase.Live)
    }
    val live = mine.filter { it.phase == SportsMatch.Phase.Live }
    val soon = mine.filter { it.phase == SportsMatch.Phase.Scheduled && it.date > now }.sortedBy { it.date }
    val coming = (live + soon).take(limit)
    if (coming.isNotEmpty()) return coming
    return mine.filter { it.phase == SportsMatch.Phase.Finished }.sortedByDescending { it.date }.take(limit)
}
