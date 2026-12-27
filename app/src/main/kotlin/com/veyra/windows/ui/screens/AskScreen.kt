package com.veyra.windows.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.ask.AskCatalog
import com.veyra.windows.data.ask.AskEngine
import com.veyra.windows.data.ask.AskFilter
import com.veyra.windows.data.ask.AskLiveRow
import com.veyra.windows.data.ask.AskMemory
import com.veyra.windows.data.ask.AskResult
import com.veyra.windows.data.ask.TmdbAskCatalog
import com.veyra.windows.data.iptv.IptvRepository
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.data.personal.NowLogic
import com.veyra.windows.data.personal.SavedTitlesStore
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraScreenHeader
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.VeyraTextField
import com.veyra.windows.ui.formatRating
import kotlinx.coroutines.launch

private val askExamples = listOf(
    "Iets korts en spannends",
    "Wat is er nu live op tv?",
    "Een komedie zonder horror",
    "Een serie om te bingen",
    "Voetbal vandaag",
)

private val askFollowUps = listOf(
    "Iets anders",
    "Korter",
    "Liever een film",
    "Liever een serie",
)

private fun askMeta(item: CatalogItem): String {
    val genre = item.genreIds.firstOrNull()?.let { id ->
        AskFilter.slugForGenreId(id, item.kind == MediaKind.Movie)
    }
    return listOfNotNull(
        if (item.kind == MediaKind.Movie) "Film" else "Serie",
        genre?.let { AskEngine.genreLabel(it) },
        item.year,
        item.rating?.let { "★ ${formatRating(it)}" },
    ).joinToString(" · ")
}

/**
 * Vraag Veyra (Apple: `VeyraAskPanel`, Google TV: `AskScreen`): typ wat je wilt zien. Het antwoord
 * is een lijstje titels en live tv, elk met de reden. Alles wordt op dit toestel begrepen met Veyra's
 * eigen taalregels; er wordt niets naar een taalmodel verstuurd. Titels komen uit TMDB (zonder wat je
 * al zag), live tv uit je eigen gids.
 */
@Composable
fun AskScreen(
    client: TmdbClient,
    favorites: SavedTitlesStore,
    watchlist: SavedTitlesStore,
    history: WatchHistoryStore,
    iptvStore: IptvStore,
    iptvRepository: IptvRepository,
    version: Int,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenLive: () -> Unit,
    onOpenSettings: () -> Unit,
    privacy: PrivacyGate? = null,
) {
    val catalog: AskCatalog? = remember(client) { if (client.hasToken) TmdbAskCatalog(client) else null }
    val privacyLocked = privacy?.isLocked
    val privacyState = privacy?.store?.state
    val seed = remember(version, privacyLocked, privacyState) {
        val fav = PrivacyFilter.visibleSaved(favorites.all(), privacy)
        val wl = PrivacyFilter.visibleSaved(watchlist.all(), privacy)
        val ev = PrivacyFilter.visibleEvents(history.all(), privacy)
        NowLogic.seeds(fav, wl, ev, limit = 1).firstOrNull()?.title
    }
    val questions = remember(seed) { listOfNotNull(seed?.let { "Iets zoals $it" }) + askExamples }

    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<AskResult?>(null) }
    var memory by remember { mutableStateOf(AskMemory()) }
    var asking by remember { mutableStateOf(false) }
    var liveRows by remember { mutableStateOf<List<AskLiveRow>>(emptyList()) }

    // Wat er nu op tv is, uit je eigen zenders en gids; zonder IPTV blijft het stil.
    LaunchedEffect(iptvStore, privacyLocked, privacyState) {
        val providers = PrivacyFilter.visibleProviders(iptvStore.state.providers, privacy).filter { it.enabled }
        if (providers.isEmpty()) {
            liveRows = emptyList()
            return@LaunchedEffect
        }
        liveRows = runCatching {
            val channels = PrivacyFilter.visibleChannels(iptvRepository.allChannels(providers).channels, privacy)
            val guide = iptvRepository.guide(providers, channels)
            val at = System.currentTimeMillis()
            channels.mapNotNull { channel ->
                guide.programmes[channel.id].orEmpty().firstOrNull { it.isOnAir(at) }?.let { programme ->
                    AskLiveRow(channel, programme.title, programme.start, programme.end)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun submit(question: String) {
        val trimmed = question.trim()
        if (trimmed.isEmpty() || asking) return
        text = trimmed
        asking = true
        scope.launch {
            val fav = PrivacyFilter.visibleSaved(favorites.all(), privacy)
            val wl = PrivacyFilter.visibleSaved(watchlist.all(), privacy)
            val ev = PrivacyFilter.visibleEvents(history.all(), privacy)
            val seen = NowLogic.seenIds(fav, wl, ev)
            val answer = AskEngine.answer(
                text = trimmed,
                live = liveRows,
                memory = memory,
                catalog = catalog,
                isWatched = { item -> NowLogic.isSeen(item, seen) },
            )
            result = answer
            // Het gesprek loopt door: de vraag en de getoonde titels worden onthouden voor een vervolgvraag.
            memory = AskMemory(answer.intent, memory.shown + answer.titles.map { it.item.id })
            asking = false
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ScreenPadding, vertical = ScreenPadding),
    ) {
        Column(Modifier.widthIn(max = 860.dp)) {
            VeyraScreenHeader(
                "Vraag Veyra",
                "Typ wat je wilt zien. Het antwoord is een lijstje titels en live tv, elk met de reden. " +
                    "Alles wordt op dit apparaat begrepen; er wordt niets verstuurd.",
            )
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VeyraTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = "Wat zin je in?",
                    modifier = Modifier.weight(1f),
                    enabled = !asking,
                    onSubmit = { submit(text) },
                )
                VeyraButton(
                    text = if (asking) "Veyra zoekt…" else "Vraag",
                    onClick = { submit(text) },
                    enabled = !asking && text.isNotBlank(),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (if (result == null) questions else askFollowUps).forEach { sample ->
                    VeyraChip(text = sample, onClick = { submit(sample) }, enabled = !asking)
                }
            }
            if (catalog == null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Stel je TMDB-token in bij Instellingen, dan zoekt Veyra ook films en series. Live tv werkt nu al.",
                    color = VeyraColors.secondary,
                    fontSize = 13.sp,
                )
            }
            Spacer(Modifier.height(18.dp))
            if (asking) {
                Text("Veyra zoekt…", color = VeyraColors.secondary, fontSize = 14.sp)
            }
            result?.let { answer ->
                if (answer.isEmpty && !asking) {
                    Text(
                        text = if (catalog == null) {
                            "Hier vond ik niets voor. Zet je TMDB-token in Instellingen voor titels, of vraag naar wat er nu op tv is."
                        } else {
                            "Hier vond ik niets voor. Probeer het iets ruimer, bijvoorbeeld zonder een genre of duur."
                        },
                        color = VeyraColors.secondary,
                        fontSize = 14.sp,
                    )
                    if (catalog == null) {
                        Spacer(Modifier.height(10.dp))
                        VeyraButton("Naar Instellingen", onOpenSettings)
                    }
                }
                if (answer.live.isNotEmpty()) {
                    Text("Nu op tv", color = VeyraColors.red, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        answer.live.forEach { row ->
                            AskLiveCard(row, onOpenLive)
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                }
                if (answer.titles.isNotEmpty()) {
                    VeyraSectionTitle("Veyra stelt voor")
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        answer.titles.forEach { suggestion ->
                            AskTitleRow(suggestion.item, suggestion.reason, onOpenItem)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                Text(
                    "Begrepen op dit apparaat met Veyra's eigen taalregels. Er wordt niets verstuurd.",
                    color = VeyraColors.faint,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun AskLiveCard(row: com.veyra.windows.data.ask.AskLive, onOpenLive: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .hoverable(interaction)
            .clip(RoundedCornerShape(14.dp))
            .veyraCard(active = hovered, radius = 14.dp)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpenLive)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RemoteImage(
            url = row.channel.logoUrl,
            contentDescription = row.channel.name,
            modifier = Modifier.width(56.dp).height(40.dp).clip(RoundedCornerShape(6.dp)),
            contentScale = ContentScale.Fit,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = row.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = row.channel.name,
                color = VeyraColors.secondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(text = row.reason, color = VeyraColors.cyan, fontSize = 12.sp)
        }
    }
}

@Composable
private fun AskTitleRow(item: CatalogItem, reason: String, onOpenItem: (CatalogItem) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .hoverable(interaction)
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, if (hovered) VeyraFrame.active else VeyraFrame.resting, RoundedCornerShape(14.dp))
            .veyraCard(active = hovered, radius = 14.dp)
            .clickable(interactionSource = interaction, indication = null, onClick = { onOpenItem(item) })
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RemoteImage(
            url = item.posterUrl(200),
            contentDescription = item.title,
            modifier = Modifier.width(52.dp).height(78.dp).clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = askMeta(item),
                color = VeyraColors.secondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = reason,
                color = VeyraColors.cyan,
                fontSize = 12.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
