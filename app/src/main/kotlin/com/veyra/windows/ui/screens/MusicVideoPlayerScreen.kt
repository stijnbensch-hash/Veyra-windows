package com.veyra.windows.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.musicvideo.MusicVideoMtvRule
import com.veyra.windows.data.musicvideo.MusicVideoPlayer
import com.veyra.windows.data.musicvideo.MusicVideoQueueState
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.VideoFrameView
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraPill

/**
 * Het volledige scherm van de muziekvideospeler: het beeld van mpv over het hele venster, met de bediening
 * eroverheen. Een clip die geen bron vindt blijft staan met de reden en de knop voor het fragment van dertig
 * seconden; de MTV-kaart met titel en artiest staat in de eerste seconden en aan het einde van een hele clip.
 */
@Composable
fun MusicVideoPlayerOverlay(
    player: MusicVideoPlayer,
    modifier: Modifier = Modifier,
    /** In een gewoon venster liggen de vensterknoppen en de sleepstrook boven dit scherm. */
    windowedChrome: Boolean = false,
) {
    val state = player.state
    if (!state.open) return
    val current = state.current ?: return
    var queueOpen by remember { mutableStateOf(false) }
    var dragging by remember(state.current?.id) { mutableStateOf(false) }
    var draftSeconds by remember(state.current?.id) { mutableStateOf(0f) }

    val duration = state.durationSeconds
    val positionSeconds = if (dragging) draftSeconds.toDouble() else state.positionSeconds
    val playedMs = (positionSeconds * 1000).toLong()
    val durationMs = (duration * 1000).toLong()
    val showCard = MusicVideoMtvRule.shows(
        playedMs = playedMs,
        durationMs = durationMs,
        hasClip = !state.preview,
        screenFree = !queueOpen,
        preview = state.preview,
    )

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            // De speler ligt over de gewone pagina heen; een klik op het beeld zelf mag de
            // knoppen en kaarten daaronder niet bedienen.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { change -> change.consume() }
                    }
                }
            },
    ) {
        // Het filmbeeld (of, zolang mpv nog geen frame geeft, de hoes van de clip).
        val frame = player.frame
        if (frame != null) {
            VideoFrameView(
                frame = frame,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            RemoteImage(
                url = current.artworkUrl,
                contentDescription = current.title,
                headers = current.artworkHeaders,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f)),
            )
        }

        // Bovenbalk: sluiten en de soort clip.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 24.dp,
                    end = 24.dp,
                    top = if (windowedChrome) 48.dp else 18.dp,
                    bottom = 18.dp,
                )
                .align(Alignment.TopStart),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VeyraButton("✕ Sluiten", onClick = { player.close() })
            if (state.shuffled) {
                VeyraPill(text = "Shuffle", color = VeyraColors.cyan)
            }
            if (state.preview) {
                VeyraPill(text = "Fragment van 30 sec", color = VeyraColors.cyan)
            }
        }
        Box(
            modifier = Modifier.align(Alignment.TopEnd).padding(
                start = 24.dp,
                end = 24.dp,
                top = if (windowedChrome) 48.dp else 18.dp,
                bottom = 18.dp,
            ),
        ) {
            VeyraButton(
                text = if (queueOpen) "Verberg wachtrij" else "Wachtrij (${state.videos.size})",
                onClick = { queueOpen = !queueOpen },
            )
        }

        // De MTV-kaart: titel en artiest linksonder bij het begin en het einde van een clip.
        if (showCard) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 32.dp, bottom = 128.dp)
                    .width(420.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
                    .padding(18.dp),
            ) {
                Text("NU SPEELT", color = VeyraColors.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = current.title,
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = listOfNotNull(current.artist.takeIf { it.isNotBlank() }, current.year?.toString()).joinToString(" · "),
                    color = Color.White.copy(alpha = 0.80f),
                    fontSize = 15.sp,
                )
            }
        }

        // De wachtrij als rechterpaneel.
        if (queueOpen) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(360.dp)
                    .background(Color(0xF00A1018))
                    .border(1.dp, Color.White.copy(alpha = 0.08f))
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = if (windowedChrome) 48.dp else 16.dp,
                        bottom = 16.dp,
                    ),
            ) {
                Text("Wachtrij", style = MaterialTheme.typography.h4, color = Color.White)
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(state.ordered) { position, video ->
                        val playing = position == state.position
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (playing) VeyraColors.cyan.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { player.jumpTo(position) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    video.title,
                                    color = if (playing) VeyraColors.cyan else Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (video.artist.isNotBlank()) {
                                    Text(
                                        video.artist,
                                        color = VeyraColors.secondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { player.remove(video) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text("✕", color = VeyraColors.faint, fontSize = 12.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                VeyraButton("Alles wissen", onClick = {
                    queueOpen = false
                    player.clear()
                })
            }
        }

        // Onderaan: foutmelding of bediening.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))))
                .padding(horizontal = 24.dp, vertical = 18.dp),
        ) {
            Text(
                text = current.title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = listOfNotNull(
                current.artist.takeIf { it.isNotBlank() },
                current.year?.toString(),
                current.durationText,
            ).joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(sub, color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))

            val error = state.error
            if (error != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = error,
                        color = Color(0xFFFFB4B4),
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    VeyraButton("Opnieuw zoeken", onClick = { player.research() })
                    if (current.hasPreview) {
                        VeyraButton("Bekijk fragment", onClick = { player.playPreview() })
                    }
                }
            } else {
                if (duration > 1.0) {
                    val shown = positionSeconds.coerceIn(0.0, duration).toFloat()
                    Slider(
                        value = shown,
                        onValueChange = {
                            dragging = true
                            draftSeconds = it
                        },
                        onValueChangeFinished = {
                            player.seekTo(draftSeconds.toDouble())
                            dragging = false
                        },
                        valueRange = 0f..duration.toFloat(),
                        modifier = Modifier.fillMaxWidth(),
                        colors = SliderDefaults.colors(
                            thumbColor = VeyraColors.cyan,
                            activeTrackColor = VeyraColors.cyan,
                            inactiveTrackColor = Color.White.copy(alpha = 0.20f),
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(formatSeconds(positionSeconds), color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
                        Text(formatSeconds(duration), color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VeyraButton(
                        text = "⏮ Vorige",
                        onClick = { player.previous() },
                        enabled = state.hasPrevious,
                    )
                    VeyraButton(
                        text = if (state.playing) "❚❚ Pauze" else "▶ Speel",
                        onClick = { player.togglePlayPause() },
                    )
                    VeyraButton(
                        text = "Volgende ⏭",
                        onClick = { player.next() },
                        enabled = state.hasNext,
                    )
                    VeyraButton(
                        text = if (state.shuffled) "Shuffle uit" else "Shuffle aan",
                        onClick = { player.toggleShuffle() },
                    )
                    Spacer(Modifier.weight(1f))
                    if (state.loading) {
                        Text("Laden…", color = VeyraColors.secondary, fontSize = 12.sp)
                    }
                    if (state.hasNext) {
                        val next = state.next
                        if (next != null) {
                            Text(
                                text = "Hierna: ${next.title}",
                                color = VeyraColors.secondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatSeconds(value: Double): String {
    val total = value.coerceAtLeast(0.0).toInt()
    return "%d:%02d".format(total / 60, total % 60)
}
