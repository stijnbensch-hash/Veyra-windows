package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.CastPerson
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.home.HomeGuideRow
import com.veyra.windows.data.iptv.GuideLogic
import com.veyra.windows.data.mdblist.MdbListController
import com.veyra.windows.data.mdblist.MdbScores
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.MetadataRatingsRow
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.VeyraButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Het venster van de speler: donker vlak, dunne rand, en elke beweging telt als "er wordt nog gekeken". */
@Composable
private fun PlayerDialog(width: Int, onActivity: () -> Unit, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(width.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF0B1119))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                .pointerInput(onActivity) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            onActivity()
                        }
                    }
                }
                .onPreviewKeyEvent {
                    onActivity()
                    false
                }
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

/** Wat het infovenster van een film of aflevering toont. */
private data class PlayerTitleInfo(
    val overview: String?,
    val cast: List<CastPerson>,
    val scores: MdbScores?,
    val rating: Double?,
)

/**
 * "Info" in het menu "Meer" (Apple: `VeyraLensSheet`): bij een zender wat er nu en hierna is, anders de poster, de
 * beschrijving, de cast en de cijfers van de titel.
 */
@Composable
internal fun PlayerInfoDialog(
    request: PlaybackRequest,
    client: TmdbClient?,
    mdbList: MdbListController?,
    onActivity: () -> Unit,
    onDismiss: () -> Unit,
) {
    var info by remember(request.contentId) { mutableStateOf<PlayerTitleInfo?>(null) }
    LaunchedEffect(request.contentId) {
        if (!request.isLive) info = loadTitleInfo(request, client, mdbList)
    }
    PlayerDialog(width = 620, onActivity = onActivity, onDismiss = onDismiss) {
        Text("Info", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (request.isLive) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(16.dp),
                ) {
                    LiveEpgTimeline(request.epgProgrammes)
                }
            } else {
                TitleInfo(request, info)
            }
        }
        VeyraButton(text = "Sluiten", onClick = onDismiss, prominent = false)
    }
}

@Composable
private fun TitleInfo(request: PlaybackRequest, info: PlayerTitleInfo?) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        RemoteImage(
            url = request.posterUrl,
            contentDescription = null,
            modifier = Modifier.size(width = 110.dp, height = 165.dp).clip(RoundedCornerShape(12.dp)).background(VeyraColors.surface),
            contentScale = ContentScale.Crop,
            headers = request.imageHeaders,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = request.seriesTitle ?: request.title,
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f, fill = false),
                )
                request.episodeCode?.let {
                    Text(it, color = VeyraColors.cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            val line = if (request.isEpisode) request.title else request.year?.toString()
            line?.let {
                Text(it, color = Color.White.copy(alpha = 0.55f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    if (info == null) {
        CircularProgressIndicator(color = VeyraColors.cyan, modifier = Modifier.size(28.dp))
        return
    }
    Text(
        text = info.overview ?: "Geen Nederlandse beschrijving beschikbaar.",
        color = Color.White.copy(alpha = if (info.overview == null) 0.55f else 0.8f),
        fontSize = 15.sp,
        lineHeight = 21.sp,
    )
    if (info.cast.isEmpty()) {
        Text("Geen castgegevens beschikbaar.", color = Color.White.copy(alpha = 0.55f), fontSize = 14.sp)
    } else {
        Text("CAST", color = VeyraColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            info.cast.take(12).forEach { person ->
                Column(
                    modifier = Modifier.width(92.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CastPortrait(person)
                    Text(
                        text = person.name,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    person.role?.takeIf { it.isNotBlank() }?.let {
                        Text(it, color = VeyraColors.secondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    MetadataRatingsRow(scores = info.scores, fallbackTmdbRating = info.rating)
}

private suspend fun loadTitleInfo(request: PlaybackRequest, client: TmdbClient?, mdbList: MdbListController?): PlayerTitleInfo {
    val id = request.tmdbId?.toInt()?.takeIf { it > 0 }
    val own = request.overview.trim().ifEmpty { null }
    if (id == null || client == null) return PlayerTitleInfo(own, emptyList(), null, null)
    val kind = if (request.isEpisode) MediaKind.Series else MediaKind.Movie
    val season = request.season
    // Bij een aflevering hoort de tekst van de aflevering, niet die van de hele serie.
    val episodeText = if (request.isEpisode && season != null) {
        orNull { client.seasonEpisodes(id, season).firstOrNull { it.number == request.episode }?.overview?.trim()?.ifEmpty { null } }
    } else {
        null
    }
    val details = orNull { client.details(kind, id) }
    return PlayerTitleInfo(
        overview = episodeText ?: own ?: details?.overview?.trim()?.ifEmpty { null },
        cast = orNull { client.credits(kind, id) }.orEmpty(),
        scores = if (mdbList?.hasKey == true) orNull { mdbList.scores(id.toLong(), kind == MediaKind.Movie) } else null,
        rating = details?.rating,
    )
}

private suspend fun <T> orNull(work: suspend () -> T?): T? = try {
    work()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

/**
 * De favoriete zenders vanuit de speler van een film of aflevering (Apple: `VeyraFavoriteGuideSheet`). Een zender kiezen
 * verlaat de titel; de kijkplek blijft bewaard.
 */
@Composable
internal fun FavoriteGuideDialog(
    load: suspend () -> List<HomeGuideRow>,
    onActivity: () -> Unit,
    onPick: (HomeGuideRow, List<HomeGuideRow>) -> Unit,
    onDismiss: () -> Unit,
) {
    var rows by remember { mutableStateOf<List<HomeGuideRow>?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { rows = orNull(load).orEmpty() }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    PlayerDialog(width = 560, onActivity = onActivity, onDismiss = onDismiss) {
        Text("Favoriete zenders", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        val shown = rows
        when {
            shown == null -> Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = VeyraColors.cyan, modifier = Modifier.size(32.dp))
            }
            shown.isEmpty() -> Text(
                text = "Geen favoriete zenders. Voeg in Live TV een ster toe.",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(shown, key = { it.channel.id }) { row -> FavoriteGuideLine(row, now) { onPick(row, shown) } }
            }
        }
        VeyraButton(text = "Sluiten", onClick = onDismiss, prominent = false)
    }
}

@Composable
private fun FavoriteGuideLine(row: HomeGuideRow, now: Long, onClick: () -> Unit) {
    val current = GuideLogic.nowNext(row.programmes, now).now
    val next = row.programmes.filter { it.start >= (current?.end ?: now) }.minByOrNull { it.start }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        RemoteImage(
            url = row.channel.logoUrl,
            contentDescription = null,
            modifier = Modifier.size(width = 56.dp, height = 36.dp),
            contentScale = ContentScale.Fit,
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(row.channel.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = current?.title ?: "Geen programmainformatie",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            next?.let {
                Text("Hierna: ${it.title}", color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
