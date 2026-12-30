package com.veyra.windows.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.veyra.windows.data.playback.LoadedSubtitle
import com.veyra.windows.data.playback.SubtitleAlign
import com.veyra.windows.data.playback.SubtitleAutoSync
import com.veyra.windows.data.playback.SubtitleFiles
import com.veyra.windows.data.playback.SubtitleSyncStore
import com.veyra.windows.playback.mpv.MpvController
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** De verschuiving die Veyra zelf bij een gedownloade ondertitel zet, bovenop die van de kijker. */
@Stable
internal class SubtitleAutoDelayState {
    var seconds by mutableStateOf(0.0)
}

/**
 * Houdt [automatic] bij zolang een gedownloade ondertitel aan staat. Nul zolang er niets te meten valt: een spoor uit het
 * bestand zelf loopt al gelijk, en zonder zo'n spoor is er geen maat.
 */
@Composable
internal fun SubtitleAutoDelayEffect(
    automatic: SubtitleAutoDelayState,
    controller: MpvController?,
    loaded: LoadedSubtitle?,
    enabled: Boolean,
    sourceRelease: String?,
    manualDelay: Double,
    memory: SubtitleSyncStore?,
) {
    val manual by rememberUpdatedState(manualDelay)
    LaunchedEffect(controller, loaded?.path, enabled) {
        automatic.seconds = 0.0
        val active = controller ?: return@LaunchedEffect
        val subtitle = loaded ?: return@LaunchedEffect
        if (!enabled) return@LaunchedEffect
        val lines = withContext(Dispatchers.IO) {
            runCatching { SubtitleFiles.spans(SubtitleFiles.decode(File(subtitle.path).readBytes())) }.getOrDefault(emptyList())
        }
        if (lines.size < SubtitleAutoSync.MINIMUM_LINES) return@LaunchedEffect
        val sync = SubtitleAutoSync(lines, memory, SubtitleSyncStore.pair(sourceRelease, subtitle.result?.name))
        // Nooit over een verschuiving heen die de kijker zelf koos.
        var applied = if (abs(manual) < 0.05) sync.remembered() ?: 0.0 else 0.0
        automatic.seconds = applied

        val start = active.state.value
        val spoken = start.audioTracks.firstOrNull { it.id == start.selectedAudioId }?.language
        val reference = SubtitleAutoSync.referenceTrack(start.subtitleTracks, spoken) ?: return@LaunchedEffect
        try {
            var seenManual = manual
            var lastPosition = start.positionSeconds
            while (true) {
                delay(500)
                val now = active.state.value
                val position = now.positionSeconds
                active.takeReferenceLines().forEach(sync::heard)
                if (position < lastPosition - 1 || position > lastPosition + 10) sync.jumped()
                lastPosition = position
                val chosen = now.subtitleTracks.firstOrNull { it.id == now.selectedSubtitleId }
                if (chosen?.external != true) {
                    active.followReferenceSubtitle(null)
                    sync.jumped()
                    continue
                }
                // Koos de kijker zelf een tweede ondertitel, dan is die plek bezet en wordt er niet gemeten.
                if (now.secondarySubtitleId != null) {
                    sync.jumped()
                    continue
                }
                active.followReferenceSubtitle(reference.id)
                if (abs(manual - seenManual) >= 0.05) {
                    seenManual = manual
                    sync.adoptManual(position, wasAutomatic = applied != 0.0)
                    applied = automatic.seconds
                    continue
                }
                if (now.paused || now.buffering || !now.loaded) continue
                sync.playing(position)
                val current = manual + automatic.seconds
                val next = withContext(Dispatchers.Default) { sync.measure(position, current) } ?: continue
                // Tijdens het rekenen kan de kijker zelf geschoven hebben; dan is deze uitkomst van daarvoor.
                if (abs(manual - seenManual) >= 0.05) continue
                applied = (next - manual).coerceIn(-SubtitleAlign.MAX_SHIFT, SubtitleAlign.MAX_SHIFT)
                automatic.seconds = applied
            }
        } finally {
            active.followReferenceSubtitle(null)
        }
    }
}
