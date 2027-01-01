package com.veyra.windows.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.iptv.ChannelHealthStore
import com.veyra.windows.data.iptv.ChannelMatching
import com.veyra.windows.data.iptv.IptvAccounts
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.LineRefused
import com.veyra.windows.data.iptv.Multiview
import com.veyra.windows.data.iptv.ProviderLine
import com.veyra.windows.playback.mpv.MpvController
import com.veyra.windows.playback.mpv.VideoFrameSink
import com.veyra.windows.ui.VideoFrameView
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.ProviderBusy
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Multiview: twee tot vier live-zenders naast elkaar, elk in een eigen libmpv-speler (Apple:
 * `MultiviewController`, Google TV: `Multiview.kt`). Alleen het actieve vak heeft geluid; de
 * pijltjestoetsen wisselen van vak, Escape stopt alle stromen en gaat terug naar Live tv.
 */
@Composable
fun MultiviewScreen(
    allChannels: List<IptvChannel>,
    initial: List<IptvChannel>,
    volume: Int,
    onClose: () -> Unit,
    /** Je favoriete zenders, in de volgorde van de kijker; de kiezer groepeert ze per aanbieder (Apple `f79e8b65`). */
    favorites: List<IptvChannel> = emptyList(),
    /** In een gewoon venster liggen de vensterknoppen en de sleepstrook boven de kop van dit scherm. */
    windowedChrome: Boolean = false,
) {
    val focusRequester = remember { FocusRequester() }
    val count = initial.size.coerceIn(Multiview.MIN, Multiview.MAX)
    // Alleen de eigen keuze of favorieten; een vak dat niet gevuld kan worden blijft leeg (Apple). Vullen met
    // willekeurige zenders opende verbindingen waar niemand om vroeg.
    var state by remember {
        mutableStateOf(
            Multiview.start(count, initial, emptyList()) { channel, picked ->
                IptvAccounts.shared.exceeded(channel.streamUrl, picked.map { it.streamUrl })
            },
        )
    }
    var pickForTile by remember { mutableStateOf<Int?>(null) }
    var pickerQuery by remember { mutableStateOf("") }
    // Leeg = alle zenders; anders de providerId waarvan de favorieten worden getoond.
    var pickerScope by remember { mutableStateOf<String?>(null) }
    val favoriteGroups = remember(favorites) {
        favorites.groupBy { it.providerId }.map { (id, rows) ->
            Triple(id, rows.first().providerName.ifBlank { "Aanbieder" }, rows)
        }
    }
    // Het maximum van de aanbieder waarop de laatste keuze strandde.
    var refusedLimit by remember { mutableStateOf<Int?>(null) }
    // Alle vakken samen zijn één kijkbeurt bij de aanbieder.
    val viewing = remember { ProviderLine.Viewing() }

    // Zolang er beeld loopt vraagt Veyra niets aan de aanbieders voor het bolletje in de gids.
    DisposableEffect(Unit) {
        ChannelHealthStore.shared.beginPlayback()
        onDispose {
            ChannelHealthStore.shared.endPlayback()
            ProviderLine.shared.end(viewing)
        }
    }

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04080D))
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                // Met de kiezer open sluit Escape alleen de kiezer; pijltjes horen bij het zoekveld, niet bij de vakken.
                if (pickForTile != null) {
                    if (event.key == Key.Escape) {
                        pickForTile = null
                        runCatching { focusRequester.requestFocus() }
                        return@onKeyEvent true
                    }
                    return@onKeyEvent false
                }
                when (event.key) {
                    Key.DirectionLeft -> {
                        state = state.copy(active = Multiview.move(state, -1, 0))
                        true
                    }
                    Key.DirectionRight -> {
                        state = state.copy(active = Multiview.move(state, 1, 0))
                        true
                    }
                    Key.DirectionUp -> {
                        state = state.copy(active = Multiview.move(state, 0, -1))
                        true
                    }
                    Key.DirectionDown -> {
                        state = state.copy(active = Multiview.move(state, 0, 1))
                        true
                    }
                    Key.Escape -> {
                        onClose()
                        true
                    }
                    else -> false
                }
            },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = if (windowedChrome) 48.dp else 12.dp,
                    bottom = 12.dp,
                ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Multiview", style = MaterialTheme.typography.h1, color = Color.White)
                    Text(
                        text = "Pijltjes wisselen het actieve vak · alleen het actieve vak heeft geluid · Escape gaat terug",
                        color = VeyraColors.secondary,
                        fontSize = 13.sp,
                    )
                }
                VeyraButton("← Terug naar Live", onClose)
            }
            Spacer(Modifier.height(14.dp))

            val current = state
            val tileCount = current.channels.size
            val cols = Multiview.columns(tileCount)
            val rows = Multiview.rows(tileCount)
            Column(Modifier.weight(1f).fillMaxWidth()) {
                for (row in 0 until rows) {
                    Row(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (col in 0 until cols) {
                            val index = row * cols + col
                            if (index < tileCount) {
                                MultiviewTile(
                                    channel = current.channels.getOrNull(index),
                                    viewing = viewing,
                                    refused = current.refused[index],
                                    active = current.active == index,
                                    volume = volume,
                                    onActivate = {
                                        state = Multiview.activate(state, index)
                                        runCatching { focusRequester.requestFocus() }
                                    },
                                    onPick = {
                                        pickerQuery = ""
                                        refusedLimit = null
                                        // Open op de favorieten van een aanbieder die nog vrij is, zoals Apple.
                                        val besides = current.channels
                                            .filterIndexed { tile, _ -> tile != index }
                                            .mapNotNull { it?.streamUrl }
                                        val free = favoriteGroups.firstOrNull { (_, _, rows) ->
                                            rows.firstOrNull()?.let { IptvAccounts.shared.exceeded(it.streamUrl, besides) } == null
                                        }
                                        pickerScope = free?.first
                                        pickForTile = index
                                    },
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            } else {
                                Spacer(Modifier.weight(1f).fillMaxHeight())
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Actief vak ${current.active + 1} van $tileCount · ${current.channels.getOrNull(current.active)?.let { ChannelMatching.displayName(ChannelMatching.baseName(it.name)) } ?: "leeg"}",
                color = VeyraColors.faint,
                fontSize = 12.sp,
            )
        }

        pickForTile?.let { index ->
            fun providerBusy(channel: IptvChannel): Boolean {
                val besides = state.channels
                    .filterIndexed { tile, _ -> tile != index }
                    .mapNotNull { it?.streamUrl }
                return IptvAccounts.shared.exceeded(channel.streamUrl, besides) != null
            }
            val query = pickerQuery.trim().lowercase(Locale.ROOT)
            val scoped = if (query.isEmpty()) {
                pickerScope?.let { scope -> favoriteGroups.firstOrNull { it.first == scope }?.third } ?: allChannels
            } else {
                // Zoeken kijkt altijd over alle zenders, ook als er een aanbiederfavorietenlijst open staat.
                allChannels
            }
            val matches = scoped.filter { channel ->
                query.isEmpty() ||
                    channel.name.lowercase(Locale.ROOT).contains(query) ||
                    (channel.group?.lowercase(Locale.ROOT)?.contains(query) == true)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF04080D).copy(alpha = 0.88f))
                    .clickable { pickForTile = null },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 620.dp)
                        .fillMaxWidth()
                        .padding(16.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF0B121B))
                        .border(1.dp, VeyraFrame.resting, RoundedCornerShape(18.dp))
                        .padding(18.dp),
                ) {
                    Text("Kies een zender voor vak ${index + 1}", style = MaterialTheme.typography.h4, color = Color.White)
                    Spacer(Modifier.height(10.dp))
                    VeyraTextField(
                        value = pickerQuery,
                        onValueChange = { pickerQuery = it },
                        placeholder = "Zoek een zender",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (favoriteGroups.isNotEmpty() && query.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VeyraChip(
                                text = "Alle zenders",
                                selected = pickerScope == null,
                                onClick = { pickerScope = null },
                            )
                            favoriteGroups.forEach { (providerId, providerName, rows) ->
                                val busy = rows.firstOrNull()?.let(::providerBusy) == true
                                val base = if (favoriteGroups.size > 1) "Favorieten van $providerName" else "Favorieten"
                                VeyraChip(
                                    text = if (busy) "$base · In gebruik" else base,
                                    selected = pickerScope == providerId,
                                    onClick = { pickerScope = providerId },
                                )
                            }
                        }
                    }
                    refusedLimit?.let { limit ->
                        Spacer(Modifier.height(8.dp))
                        Text("Deze provider laat er $limit tegelijk toe.", color = VeyraColors.red, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        matches.take(120).forEach { channel ->
                            val busy = providerBusy(channel)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = if (busy) 0.02f else 0.04f))
                                    .clickable {
                                        val besides = state.channels
                                            .filterIndexed { tile, _ -> tile != index }
                                            .mapNotNull { it?.streamUrl }
                                        val limit = IptvAccounts.shared.exceeded(channel.streamUrl, besides)
                                        refusedLimit = limit
                                        if (limit != null) ProviderBusy.showFull(limit)
                                        if (limit == null) {
                                            state = Multiview.set(state, index, channel)
                                            pickForTile = null
                                            runCatching { focusRequester.requestFocus() }
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                RemoteImage(
                                    url = channel.logoUrl,
                                    contentDescription = channel.name,
                                    modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = channel.name,
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = channel.group ?: channel.providerName,
                                        color = VeyraColors.faint,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (busy) {
                                    Text("In gebruik", color = VeyraColors.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        if (matches.isEmpty()) {
                            Text("Geen zender gevonden.", color = VeyraColors.secondary, fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    VeyraButton("Annuleren", onClick = { pickForTile = null })
                }
            }
        }
    }
}

@Composable
private fun MultiviewTile(
    channel: IptvChannel?,
    viewing: ProviderLine.Viewing,
    refused: Int?,
    active: Boolean,
    volume: Int,
    onActivate: () -> Unit,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var controller by remember { mutableStateOf<MpvController?>(null) }
    val frames = remember { VideoFrameSink(scope) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        val created = MpvController.create { message ->
            scope.launch(Dispatchers.Main) { error = message }
        }
        created?.viewing = ProviderLine.Viewing(within = viewing)
        controller = created
        created?.let { frames.attach(it) }
        created?.errorListener = { mpvError ->
            scope.launch(Dispatchers.Main) {
                error = mpvError.message
                loading = false
                if (mpvError.isLineBusy && mpvError.message != LineRefused.OVERTAKEN) ProviderBusy.show(mpvError.message)
            }
        }
        created?.endedListener = { _, _ ->
            scope.launch(Dispatchers.Main) { loading = false }
        }
        onDispose {
            created?.frameListener = null
            created?.errorListener = null
            created?.endedListener = null
            frames.clear()
            created?.close()
            controller = null
        }
    }

    LaunchedEffect(channel?.streamUrl, reloadTick) {
        val activeController = controller ?: return@LaunchedEffect
        error = null
        frames.clear()
        if (channel == null) {
            loading = false
            activeController.stop()
        } else {
            loading = true
            activeController.load(channel.streamUrl, mapOf("User-Agent" to "Veyra/1.0 (Windows)"), 0.0)
        }
    }

    LaunchedEffect(active, channel?.streamUrl, volume) {
        val activeController = controller ?: return@LaunchedEffect
        activeController.setMuted(!active)
        activeController.setVolume(volume.coerceIn(0, 130))
    }

    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color.Black)
            .border(if (active) 1.5.dp else 0.5.dp, if (active) VeyraColors.cyan else Color.White.copy(alpha = 0.12f), shape)
            .clickable(onClick = onActivate),
    ) {
        val videoFrame = frames.frame
        if (channel == null) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = refused?.let { "Deze provider laat er $it tegelijk toe." } ?: "Leeg vak",
                    color = VeyraColors.faint,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.height(8.dp))
                VeyraButton("Kies zender", onClick = onPick)
            }
        } else {
            if (videoFrame != null) {
                VideoFrameView(
                    frame = videoFrame,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = error ?: if (loading) "Laden…" else "",
                        color = if (error != null) VeyraColors.red else VeyraColors.secondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 18.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopStart).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (active) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(VeyraColors.cyan.copy(alpha = 0.24f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text("GELUID", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.weight(1f))
                // Een haperend vak opnieuw laden zonder eerst een andere zender te kiezen (Apple `73ad13db`).
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF04080D).copy(alpha = 0.72f))
                        .clickable {
                            error = null
                            loading = true
                            reloadTick += 1
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text("Opnieuw", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF04080D).copy(alpha = 0.72f))
                        .clickable(onClick = onPick)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text("Wissel", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    .background(Color(0xFF04080D).copy(alpha = 0.66f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = listOfNotNull(
                        channel.name,
                        channel.group,
                    ).joinToString(" · "),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
