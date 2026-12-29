package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowCircleUp
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Podcasts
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.ask.AskCatalog
import com.veyra.windows.data.ask.AskEngine
import com.veyra.windows.data.personal.AgeSuitability
import com.veyra.windows.data.personal.WatchProfilesStore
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
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.rememberPosterUrl
import com.veyra.windows.ui.VeyraButton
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

/** De rijstijl van Apple's `VeyraAskRowStyle`: cyaan naar rood verloop, 16 hoek, kader op hover. */
private fun askRowModifier(hovered: Boolean, shape: RoundedCornerShape): Modifier = Modifier
    .clip(shape)
    .background(
        Brush.linearGradient(
            if (hovered) listOf(VeyraColors.cyan.copy(alpha = 0.30f), VeyraColors.red.copy(alpha = 0.16f))
            else listOf(VeyraColors.cyan.copy(alpha = 0.12f), VeyraColors.cyan.copy(alpha = 0.04f)),
        ),
        shape,
    )
    .border(if (hovered) 3.dp else 1.dp, if (hovered) VeyraColors.cyan else Color.White.copy(alpha = 0.10f), shape)

/**
 * Vraag Veyra, gelijk aan Apple's `VeyraAskPanel`: typ wat je wilt zien. Het antwoord is een
 * lijstje titels en live tv, elk met de reden. Alles wordt op dit apparaat begrepen met Veyra's
 * eigen taalregels; er wordt niets naar een taalmodel verstuurd. Titels komen uit TMDB (zonder wat
 * je al zag), live tv uit je eigen gids.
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
    /** Een kinderprofiel houdt te oude titels en live tv uit de antwoorden (W1545). */
    profiles: WatchProfilesStore? = null,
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
    LaunchedEffect(iptvStore, privacyLocked, privacyState, profiles) {
        val providers = PrivacyFilter.visibleProviders(iptvStore.state.providers, privacy).filter { it.enabled }
        if (providers.isEmpty() || profiles?.isKidsProfile == true) {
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
            val suitability = profiles?.let { AgeSuitability.current(it) }
            val answer = AskEngine.answer(
                text = trimmed,
                live = if (profiles?.isKidsProfile == true) emptyList() else liveRows,
                memory = memory,
                catalog = catalog,
                isWatched = { item -> NowLogic.isSeen(item, seen) },
            )
            val filtered = if (suitability == null) {
                answer
            } else {
                val kept = suitability.fitting(answer.titles.map { it.item }, client).map { it.key }.toSet()
                answer.copy(
                    titles = answer.titles.filter { it.item.key in kept },
                    live = if (profiles.isKidsProfile) emptyList() else answer.live,
                )
            }
            result = filtered
            // Het gesprek loopt door: de vraag en de getoonde titels worden onthouden voor een vervolgvraag.
            memory = AskMemory(filtered.intent, memory.shown + filtered.titles.map { it.item.id })
            asking = false
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
    ) {
        Column(Modifier.widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    imageVector = Icons.Filled.Chat,
                    contentDescription = null,
                    tint = VeyraColors.cyan,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = "Vraag Veyra",
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(12.dp),
                ) {
                    if (text.isEmpty()) {
                        Text(
                            text = "Wat zin je in?",
                            color = Color.White.copy(alpha = 0.45f),
                            fontSize = 17.sp,
                            fontFamily = FontFamily.SansSerif,
                        )
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        enabled = !asking,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit(text) }),
                        textStyle = TextStyle(
                            color = Color.White,
                            fontSize = 17.sp,
                            fontFamily = FontFamily.SansSerif,
                        ),
                        cursorBrush = SolidColor(VeyraColors.cyan),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = !asking && text.isNotBlank()) { submit(text) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (asking) Icons.Filled.HourglassEmpty else Icons.Filled.ArrowCircleUp,
                        contentDescription = "Vraag",
                        tint = VeyraColors.cyan.copy(alpha = if (asking || text.isBlank()) 0.5f else 1f),
                        modifier = Modifier.size(32.dp),
                    )
                }
            }

            // Voorbeeldzinnen: een tik stelt de vraag meteen.
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                (if (result == null) questions else askFollowUps).forEach { sample ->
                    AskChip(text = sample) { submit(sample) }
                }
            }

            if (catalog == null) {
                Text(
                    "Stel je TMDB-token in bij Instellingen, dan zoekt Veyra ook films en series. Live tv werkt nu al.",
                    color = VeyraColors.secondary,
                    fontSize = 14.sp,
                )
            }

            if (asking) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = VeyraColors.cyan, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Text("Veyra zoekt…", color = Color.White.copy(alpha = 0.7f), fontSize = 17.sp)
                }
            }

            result?.let { answer ->
                if (answer.isEmpty && !asking) {
                    Text(
                        text = if (catalog == null) {
                            "Hier vond ik niets voor. Zet je TMDB-token in Instellingen voor titels, of vraag naar wat er nu op tv is."
                        } else {
                            "Hier vond ik niets voor. Probeer het iets ruimer, bijvoorbeeld zonder een genre of duur."
                        },
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 17.sp,
                    )
                    if (catalog == null) {
                        VeyraButton("Naar Instellingen", onOpenSettings)
                    }
                }
                if (answer.live.isNotEmpty()) {
                    Text("Nu op tv", color = VeyraColors.red, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        answer.live.forEach { row ->
                            AskLiveCard(row, onOpenLive)
                        }
                    }
                }
                if (answer.titles.isNotEmpty()) {
                    Text("Veyra stelt voor", color = VeyraColors.cyan, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        answer.titles.forEach { suggestion ->
                            AskTitleRow(suggestion.item, suggestion.reason, onOpenItem)
                        }
                    }
                }
                Text(
                    "Begrepen op dit apparaat met Veyra's eigen taalregels. Er wordt niets verstuurd.",
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun AskChip(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = askRowModifier(hovered, shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun AskLiveCard(row: com.veyra.windows.data.ask.AskLive, onOpenLive: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .hoverable(interaction)
            .then(askRowModifier(hovered, shape))
            .clickable(interactionSource = interaction, indication = null, onClick = onOpenLive)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.Podcasts,
            contentDescription = null,
            tint = VeyraColors.red,
            modifier = Modifier.size(22.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = row.title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = row.channel.name,
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = row.reason,
                color = VeyraColors.cyan,
                fontSize = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = VeyraColors.cyan.copy(alpha = 0.8f),
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun AskTitleRow(item: CatalogItem, reason: String, onOpenItem: (CatalogItem) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .hoverable(interaction)
            .then(askRowModifier(hovered, shape))
            .clickable(interactionSource = interaction, indication = null, onClick = { onOpenItem(item) })
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RemoteImage(
            url = rememberPosterUrl(item, 200),
            contentDescription = item.title,
            modifier = Modifier.width(56.dp).height(84.dp).clip(RoundedCornerShape(10.dp)),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = askMeta(item),
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = reason,
                color = VeyraColors.cyan,
                fontSize = 14.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = VeyraColors.cyan.copy(alpha = 0.8f),
            modifier = Modifier.size(22.dp),
        )
    }
}
