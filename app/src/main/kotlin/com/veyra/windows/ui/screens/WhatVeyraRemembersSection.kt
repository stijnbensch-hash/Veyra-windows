package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.veyra.windows.data.home.CoWatchMatrix
import com.veyra.windows.data.home.CoWatchStore
import com.veyra.windows.data.home.RailLedger
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.personal.ExposureStore
import com.veyra.windows.data.personal.ProfileKind
import com.veyra.windows.data.personal.WatchProfilesState
import com.veyra.windows.data.personal.WatchProfilesStore
import com.veyra.windows.data.personal.NowLogic
import com.veyra.windows.data.personal.NowQueueStore
import com.veyra.windows.data.personal.NowRemindersStore
import com.veyra.windows.data.personal.PairwiseTasteStore
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.TasteChoices
import com.veyra.windows.data.personal.TitleRatingsStore
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.personal.WatchMemoryStore
import com.veyra.windows.data.playback.TrackMemoryStore
import com.veyra.windows.data.servers.SourceReliability
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import kotlin.math.roundToInt
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraTextField

/**
 * Instellingen > Data > "Wat Veyra onthoudt" (Apple: `VeyraWhatVeyraRemembersView`): één plek waar
 * je ziet wat Veyra op dit apparaat over je bewaart en wat je kunt vergeten. Alles blijft lokaal;
 * Trakt en Kronix raken de knoppen hier niet.
 */
@Composable
fun WhatVeyraRemembersSection(
    favorites: SavedTitlesStore?,
    watchlist: SavedTitlesStore?,
    ratings: TitleRatingsStore?,
    collections: CollectionsStore?,
    history: WatchHistoryStore,
    reminders: NowRemindersStore?,
    watchMemory: WatchMemoryStore?,
    /** Live tv: "Vergeet kijkgeheugen" wist ook de geziene uitzendingen (Apple: `VeyraSeenBroadcasts.clear`). */
    iptvStore: IptvStore? = null,
    nowQueue: NowQueueStore?,
    /** De keuzes uit "Leer Veyra kennen met zes keuzes" (Apple: `VeyraPairwiseTasteStore`). */
    pairwise: PairwiseTasteStore? = null,
    /** Hoe vaak een titel voorbij kwam zonder opening (Apple: `VeyraExposureStore`). */
    exposure: ExposureStore? = null,
    /** Welke manier van zaadjes kiezen werkt (Apple: `VeyraRailLedger`). */
    railLedger: RailLedger? = null,
    /** Bewaarde kijkpatronen (Apple: `VeyraCoWatchStore`). */
    coWatch: CoWatchStore? = null,
    /** Kijkprofielen en kinderprofielen (Apple: `VeyraWatchProfiles`). */
    profiles: WatchProfilesStore? = null,
    /** Onthouden audiotaal, ondertitel en ondertitelgewoonte (Apple: `VeyraWatchHistory.audio`/`subtitles` + `VeyraSubtitleMind`). */
    trackMemory: TrackMemoryStore? = null,
    chosenGenres: List<String>,
    onChosenGenresChange: (List<String>) -> Unit,
    personalVersion: Int,
    onPersonalChange: () -> Unit,
) {
    var confirm by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val favoriteTitles = remember(personalVersion) { favorites?.all().orEmpty() }
    val watchlistTitles = remember(personalVersion) { watchlist?.all().orEmpty() }
    val ratingsMap = remember(personalVersion) { ratings?.all().orEmpty() }
    val favoriteCount = favoriteTitles.size
    val watchlistCount = watchlistTitles.size
    val ratingCount = ratingsMap.size
    val pairwiseWeights = remember(personalVersion, pairwise) { pairwise?.weights().orEmpty() }
    val pairwiseGenres = remember(personalVersion, pairwiseWeights) { pairwise?.preferredGenres().orEmpty() }
    val pairwiseCount = remember(personalVersion, pairwise) { pairwise?.count() ?: 0 }
    val weights = remember(personalVersion, chosenGenres, favoriteTitles, watchlistTitles, ratingsMap, pairwiseWeights) {
        NowLogic.genreWeights(favoriteTitles, watchlistTitles, ratingsMap, chosenGenres, pairwiseWeights)
    }
    val collectionCount = remember(personalVersion) { collections?.all()?.size ?: 0 }
    val historyCount = remember(personalVersion) { history.count() }
    val reminderCount = remember(personalVersion) { reminders?.count() ?: 0 }
    val queueCount = remember(personalVersion) { nowQueue?.all()?.size ?: 0 }
    val memoryCount = remember(personalVersion) { watchMemory?.all()?.size ?: 0 }
    // De onthouden track-keuzes zijn geen aparte winkel met een versieteller: na vergeten telt
    // deze teller de stand opnieuw.
    var trackRevision by remember { mutableStateOf(0) }
    var sourceRevision by remember { mutableStateOf(0) }
    var orderingRevision by remember { mutableStateOf(0) }
    var profileRevision by remember { mutableStateOf(0) }
    var newProfileName by remember { mutableStateOf("") }
    val profileState = remember(personalVersion, profileRevision, profiles) {
        profiles?.snapshot() ?: WatchProfilesState()
    }
    val audioCount = remember(personalVersion, trackRevision, trackMemory) { trackMemory?.audioCount() ?: 0 }
    val subtitleCount = remember(personalVersion, trackRevision, trackMemory) { trackMemory?.subtitleCount() ?: 0 }
    val habitLines = remember(personalVersion, trackRevision, trackMemory) { trackMemory?.habitLines().orEmpty() }
    val sourceCount = remember(personalVersion, sourceRevision) { SourceReliability.learnedCount() }
    // Kijkpatronen en volgorderegels (Apple: `VeyraCoWatchStore`, `VeyraRailLedger`,
    // `VeyraExposureStore`). Ze horen bij elkaar: "Vergeet de volgorderegels" wist ze samen.
    val coWatchMatrix = remember(personalVersion, orderingRevision, coWatch) { coWatch?.matrix() ?: CoWatchMatrix() }
    val coWatchSessions = coWatchMatrix.sessions
    val coWatchLinks = coWatchMatrix.edges.values.sumOf { it.size }
    val railCounts = remember(personalVersion, orderingRevision, railLedger) { railLedger?.countsSnapshot().orEmpty() }
    val railShown = railCounts.values.sumOf { it.shown }
    val exposureCount = remember(personalVersion, orderingRevision, exposure) { exposure?.current?.entries?.size ?: 0 }
    val hasOrdering = coWatchSessions > 0 || railShown > 0 || exposureCount > 0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
    ) {
        Text("Wat Veyra onthoudt", style = MaterialTheme.typography.h4, color = Color.White)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Veyra bewaart je favorieten, kijklijst, cijfers, collecties, kijkgeschiedenis, herinneringen, mijn rij en kijkgeheugen alleen op deze pc. Hier zie je hoeveel het er zijn en kun je per onderdeel vergeten.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )

        if (profiles != null) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Kijkprofiel",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VeyraButton(
                    text = "Standaard",
                    prominent = profileState.resolvedActive.isEmpty(),
                    onClick = {
                        profiles.setActive("")
                        profileRevision += 1
                        message = "Je kijkt nu als Standaard."
                        onPersonalChange()
                    },
                )
                profileState.names.forEach { name ->
                    VeyraButton(
                        text = name,
                        prominent = profileState.resolvedActive == name,
                        onClick = {
                            profiles.setActive(name)
                            profileRevision += 1
                            message = "Je kijkt nu als $name."
                            onPersonalChange()
                        },
                    )
                }
            }
            if (profileState.names.size < WatchProfilesStore.MAX_PROFILES) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VeyraTextField(
                        value = newProfileName,
                        onValueChange = { newProfileName = it },
                        placeholder = "Nieuw profiel",
                        modifier = Modifier.weight(1f),
                        onSubmit = {
                            if (profiles.add(newProfileName)) {
                                newProfileName = ""
                                profileRevision += 1
                                onPersonalChange()
                            }
                        },
                    )
                    VeyraButton(
                        text = "Profiel toevoegen",
                        enabled = newProfileName.isNotBlank(),
                        onClick = {
                            if (profiles.add(newProfileName)) {
                                newProfileName = ""
                                profileRevision += 1
                                onPersonalChange()
                            }
                        },
                    )
                }
            }
            profileState.names.forEach { name ->
                Spacer(Modifier.height(6.dp))
                VeyraButton(
                    text = "Verwijder profiel $name",
                    prominent = false,
                    onClick = {
                        profiles.remove(name)
                        profileRevision += 1
                        message = "Profiel $name is verwijderd."
                        onPersonalChange()
                    },
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Voor een gedeelde pc: elk profiel leert zijn eigen smaak en reacties. Alleen op dit apparaat; Trakt en Kronix horen bij Standaard.",
                color = VeyraColors.faint,
                fontSize = 11.sp,
            )

            Spacer(Modifier.height(14.dp))
            Text(
                text = "Kinderprofiel",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            (listOf("") + profileState.names).forEach { name ->
                val label = name.ifEmpty { "Standaard" }
                val isKids = profileState.kindFor(name) == ProfileKind.KIDS
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VeyraButton(
                        text = "Kinderprofiel · $label${if (isKids) " · aan" else ""}",
                        prominent = isKids,
                        onClick = {
                            profiles.setKind(if (isKids) ProfileKind.STANDARD else ProfileKind.KIDS, name)
                            if (!isKids && profileState.ageLimitFor(name) == null) profiles.setAgeLimit(12, name)
                            profileRevision += 1
                            onPersonalChange()
                        },
                    )
                    if (isKids) {
                        listOf(6, 9, 12, 14, 16, 18).forEach { years ->
                            VeyraButton(
                                text = "$years jaar",
                                prominent = (profileState.ageLimitFor(name) ?: 12) == years,
                                onClick = {
                                    profiles.setAgeLimit(years, name)
                                    profileRevision += 1
                                    onPersonalChange()
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            Text(
                text = "Een kinderprofiel speelt geen live tv of terugkijken en houdt titels boven de gekozen leeftijdsgrens tegen. De grens komt uit de leeftijdsclassificatie van TMDB.",
                color = VeyraColors.faint,
                fontSize = 11.sp,
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CountRow("Favorieten", favoriteCount, Modifier.weight(1f))
            Spacer(Modifier.width(16.dp))
            CountRow("Kijklijst", watchlistCount, Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CountRow("Cijfers", ratingCount, Modifier.weight(1f))
            Spacer(Modifier.width(16.dp))
            CountRow("Collecties", collectionCount, Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CountRow("Kijkbeurten", historyCount, Modifier.weight(1f))
            Spacer(Modifier.width(16.dp))
            CountRow("Herinneringen", reminderCount, Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CountRow("Mijn rij", queueCount, Modifier.weight(1f))
            Spacer(Modifier.width(16.dp))
            CountRow("Kijkgeheugen", memoryCount, Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CountRow("Gekozen audiotalen", audioCount, Modifier.weight(1f))
            Spacer(Modifier.width(16.dp))
            CountRow("Ondertitelkeuzes", subtitleCount, Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        CountRow(
            "Bronvoorkeuren",
            sourceCount,
            Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        CountRow(
            "Gekozen genres",
            chosenGenres.size,
            Modifier.fillMaxWidth(),
            detail = chosenGenres.joinToString(", ") { TasteChoices.label(it) }.takeIf { it.isNotBlank() },
        )
        if (pairwiseCount > 0 || pairwiseGenres.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            CountRow(
                "Uit je keuzes",
                pairwiseCount,
                Modifier.fillMaxWidth(),
                detail = pairwiseGenres.joinToString(", ") { TasteChoices.label(it) }.takeIf { it.isNotBlank() },
            )
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = "Je smaak",
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        if (weights.isEmpty()) {
            Text(
                text = "Nog niets geleerd. Kijk een paar titels of bewaar ze, dan verschijnt hier wat je vaak kiest.",
                style = MaterialTheme.typography.body2,
                color = VeyraColors.secondary,
            )
        } else {
            weights.forEach { (slug, share) ->
                CountRow(
                    label = TasteChoices.label(slug),
                    count = (share * 100).roundToInt(),
                    countSuffix = "%",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Gebaseerd op je favorieten, kijklijst, hoge cijfers en je eigen genrekeuze. Hoger betekent dat je dit vaker kiest.",
                color = VeyraColors.faint,
                fontSize = 11.sp,
            )
        }
        // Apple's `VeyraSubtitleMind.lines`: waar je bij welke audiotaal gewoonlijk voor kiest.
        if (habitLines.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            habitLines.forEach { line ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Ondertitels", color = VeyraColors.secondary, fontSize = 13.sp)
                    Text(line, color = Color.White, fontSize = 13.sp)
                }
            }
        }

        if (hasOrdering) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Hoe de volgorde tot stand komt",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            CountRow("Kijkpatronen", coWatchSessions, Modifier.fillMaxWidth())
            if (coWatchLinks > 0) {
                Text(
                    text = "$coWatchLinks verbanden tussen titels die je achter elkaar keek",
                    color = VeyraColors.faint,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(2.dp))
            }
            if (railShown > 0) {
                CountRow("Gemeten railrondes", railShown, Modifier.fillMaxWidth())
            }
            if (exposureCount > 0) {
                CountRow("Voorbijkomen zonder opening", exposureCount, Modifier.fillMaxWidth())
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = "Vergeten",
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ForgetChip("Vergeet mijn cijfers", enabled = ratingCount > 0, confirm == "ratings") { confirm = "ratings" }
            ForgetChip("Vergeet mijn genres", enabled = chosenGenres.isNotEmpty(), confirm == "genres") { confirm = "genres" }
            ForgetChip("Vergeet herinneringen", enabled = reminderCount > 0, confirm == "reminders") { confirm = "reminders" }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ForgetChip("Vergeet kijkgeheugen", enabled = memoryCount > 0, confirm == "memory") { confirm = "memory" }
            ForgetChip("Maak mijn rij leeg", enabled = queueCount > 0, confirm == "queue") { confirm = "queue" }
            ForgetChip("Vergeet mijn keuzes", enabled = pairwiseCount > 0, confirm == "pairwise") { confirm = "pairwise" }
            if (hasOrdering) {
                ForgetChip("Vergeet de volgorderegels", enabled = true, confirm == "ordering") { confirm = "ordering" }
            }
        }
        if (audioCount > 0 || subtitleCount > 0 || habitLines.isNotEmpty() || pairwiseCount > 0 || sourceCount > 0) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ForgetChip(
                    "Vergeet audiokeuzes",
                    enabled = audioCount > 0 || subtitleCount > 0,
                    active = confirm == "audio",
                ) { confirm = "audio" }
                ForgetChip(
                    "Vergeet ondertitelgewoonte",
                    enabled = habitLines.isNotEmpty(),
                    active = confirm == "subtitles",
                ) { confirm = "subtitles" }
                ForgetChip(
                    "Vergeet wat Veyra heeft geleerd",
                    enabled = pairwiseCount > 0 || habitLines.isNotEmpty() || sourceCount > 0,
                    active = confirm == "mind",
                ) { confirm = "mind" }
            }
        }

        when (confirm) {
            "audio" -> Confirm(
                text = "Alle onthouden audiotalen en ondertitelkeuzes wissen? De speler kiest daarna weer volgens je instellingen.",
                onYes = {
                    trackMemory?.forgetAudio()
                    trackRevision += 1
                    confirm = null
                    message = "Je audiokeuzes zijn vergeten."
                    onPersonalChange()
                },
                onNo = { confirm = null },
            )
            "subtitles" -> Confirm(
                text = "De aangeleerde ondertitelgewoonte wissen? De speler kiest daarna weer volgens je instellingen; je keuzes per titel blijven staan.",
                onYes = {
                    trackMemory?.forgetSubtitleHabit()
                    trackRevision += 1
                    confirm = null
                    message = "Je ondertitelgewoonte is vergeten."
                    onPersonalChange()
                },
                onNo = { confirm = null },
            )
            "mind" -> Confirm(
                text = "Vergeet wat Veyra heeft geleerd: je beginstand uit \"Leer Veyra kennen\", de onthouden ondertitelgewoonte en je bronvoorkeuren. Je favorieten, cijfers en kijkgeschiedenis blijven staan.",
                onYes = {
                    pairwise?.reset()
                    trackMemory?.forgetSubtitleHabit()
                    SourceReliability.reset()
                    trackRevision += 1
                    sourceRevision += 1
                    confirm = null
                    message = "Wat Veyra heeft geleerd is vergeten."
                    onPersonalChange()
                },
                onNo = { confirm = null },
            )
            "ratings" -> Confirm(
                text = "Alle cijfers op dit apparaat wissen? Dit kan niet ongedaan worden gemaakt.",
                onYes = {
                    ratings?.clear()
                    confirm = null
                    message = "Je cijfers zijn vergeten."
                    onPersonalChange()
                },
                onNo = { confirm = null },
            )
            "genres" -> Confirm(
                text = "Je gekozen genres wissen? Veyra Now leert daarna alleen nog van je kijklijst en kijkgedrag.",
                onYes = {
                    onChosenGenresChange(emptyList())
                    confirm = null
                    message = "Je genres zijn vergeten."
                },
                onNo = { confirm = null },
            )
            "reminders" -> Confirm(
                text = "Alle herinneringen uit Veyra Now wissen? Dit kan niet ongedaan worden gemaakt.",
                onYes = {
                    reminders?.clear()
                    confirm = null
                    message = "Je herinneringen zijn vergeten."
                    onPersonalChange()
                },
                onNo = { confirm = null },
            )
            "memory" -> Confirm(
                text = "Het kijkgeheugen wissen? Veyra Now moet dan vanaf het begin weer leren wat je volgt en leuk vindt.",
                onYes = {
                    watchMemory?.clear()
                    iptvStore?.clearSeenBroadcasts()
                    confirm = null
                    message = "Het kijkgeheugen is gewist."
                    onPersonalChange()
                },
                onNo = { confirm = null },
            )
            "queue" -> Confirm(
                text = "Mijn rij leegmaken? Dit kan niet ongedaan worden gemaakt.",
                onYes = {
                    nowQueue?.clear()
                    confirm = null
                    message = "Mijn rij is leeggemaakt."
                    onPersonalChange()
                },
                onNo = { confirm = null },
            )
            "pairwise" -> Confirm(
                text = "Je keuzes uit \"Leer Veyra kennen\" wissen? De beginstand van je smaakprofiel verdwijnt; wat je kijkt en bewaart blijft staan.",
                onYes = {
                    pairwise?.reset()
                    confirm = null
                    message = "Je keuzes zijn vergeten."
                    onPersonalChange()
                },
                onNo = { confirm = null },
            )
            "ordering" -> Confirm(
                text = "De volgorderegels wissen: de geleerde kijkpatronen, de meting welke manier van kiezen werkt en welke titels je vaak voorbij liet gaan. Je smaak zelf, favorieten en kijkgeschiedenis blijven staan.",
                onYes = {
                    coWatch?.reset()
                    railLedger?.reset()
                    exposure?.reset()
                    orderingRevision += 1
                    confirm = null
                    message = "De volgorderegels zijn vergeten."
                    onPersonalChange()
                },
                onNo = { confirm = null },
            )
        }
        message?.let { text ->
            Spacer(Modifier.height(8.dp))
            Text(text, color = VeyraColors.green, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "De knoppen hier wissen alleen de lokale kopie; wat al naar Trakt of Kronix ging blijft daar staan.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun CountRow(
    label: String,
    count: Int,
    modifier: Modifier = Modifier,
    detail: String? = null,
    countSuffix: String = "",
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, color = VeyraColors.secondary, fontSize = 13.sp)
            Text(
                text = "$count$countSuffix",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (detail != null) {
            Spacer(Modifier.height(2.dp))
            Text(detail, color = VeyraColors.faint, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ForgetChip(text: String, enabled: Boolean, active: Boolean, onClick: () -> Unit) {
    VeyraButton(
        text = text,
        enabled = enabled,
        prominent = active,
        onClick = onClick,
    )
}

@Composable
private fun Confirm(text: String, onYes: () -> Unit, onNo: () -> Unit) {
    Spacer(Modifier.height(10.dp))
    Text(text, color = VeyraColors.secondary, fontSize = 12.sp)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        VeyraButton(text = "Ja, vergeten", onClick = onYes)
        VeyraButton(text = "Annuleren", prominent = false, onClick = onNo)
    }
}
