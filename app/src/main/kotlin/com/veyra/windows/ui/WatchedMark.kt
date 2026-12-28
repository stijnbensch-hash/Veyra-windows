package com.veyra.windows.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.personal.TitleKey
import com.veyra.windows.theme.VeyraColors

/**
 * De kijkstand van één titel zoals Apple's `VeyraWatchedCheckmark` die op een poster toont
 * (`Shared/Components/VeyraWatchedBadge.swift`): niets, een cyaan ✓ als de titel bekeken is, of
 * een amber merkteken met hoeveel er nog te gaan is. De poster-tekens van Apple staan rechtsboven
 * op de poster (`traktWatchedCheckmark`, marge 7).
 */
sealed interface WatchedState {
    data object None : WatchedState
    data object Watched : WatchedState
    data class Partial(val remaining: Int) : WatchedState
}

/**
 * De kijkstand van een titel in een raster, uit de bekeken sleutels van de eigen kijkgeschiedenis
 * (`WatchHistoryStore.watchedKeys()`: "tmdb:movie:123"). Alleen films: de geschiedenis merkt een
 * serie al na één aflevering als "gezien", dus een vinkje op een serie zou onwaar zijn zolang
 * Windows geen afleveringstelling per serie heeft (Apple haalt die uit Trakt of de seizoenen).
 */
fun CatalogItem.watchedState(watchedKeys: Set<String>): WatchedState {
    if (watchHistoryWatched(watchedKeys)) return WatchedState.Watched
    return WatchedState.None
}

/** True als deze film in `watchedKeys` staat (sleutel "tmdb:movie:<id>"). */
fun CatalogItem.watchHistoryWatched(watchedKeys: Set<String>): Boolean {
    if (kind != MediaKind.Movie || id <= 0) return false
    val contentId = TitleKey.make(tmdbId = id.toLong(), isMovie = true, title = title, imdbId = imdbId)
        .let(TitleKey::contentId)
    return contentId != null && contentId in watchedKeys
}

/**
 * Apple's `VeyraWatchedCheckmark.Mark` op de Mac: een cirkel van 26 met een rand van 2 in de
 * donkerste kleur van de app als zoom eromheen, een volstrekt dekkende schijf in `VeyraColors.surface`,
 * en daarbinnen een accentrand en het teken in het accent (11, vet). Hier: een cyaan ✓.
 */
@Composable
fun WatchedCheckMark(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(VeyraColors.background.copy(alpha = 0.92f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(VeyraColors.surface)
                .border(1.5.dp, VeyraColors.cyan, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Bekeken",
                tint = VeyraColors.cyan,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

/**
 * Apple's `VeyraRemainingBadge` buiten iOS (`VeyraPosterBadge`): een dekkende pil in
 * `VeyraColors.surface` met een amber rand op 78% (1,25), het halfgevulde cirkeltje in amber en
 * "N TE GAAN" in wit, 15, vet, met 0,7 tussen de letters, 11×7 marge en hoeken 9.
 */
@Composable
fun RemainingBadge(remaining: Int, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(9.dp)
    val label = if (remaining == 1) "1 te gaan" else "$remaining te gaan"
    Row(
        modifier = modifier
            .clip(shape)
            .background(VeyraColors.surface, shape)
            .border(1.25.dp, VeyraColors.amber.copy(alpha = 0.78f), shape)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Contrast,
            contentDescription = label,
            tint = VeyraColors.amber,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label.uppercase(),
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.7.sp,
            maxLines = 1,
        )
    }
}

/** Zet de kijkstand van [state] rechtsboven op een poster (Apple: `traktWatchedCheckmark`, marge 7). */
@Composable
fun PosterWatchedMark(state: WatchedState, modifier: Modifier = Modifier) {
    when (state) {
        WatchedState.None -> Unit
        WatchedState.Watched -> WatchedCheckMark(modifier = modifier)
        is WatchedState.Partial -> RemainingBadge(remaining = state.remaining, modifier = modifier)
    }
}
