package com.veyra.windows.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.mdblist.MdbScores
import com.veyra.windows.data.settings.RatingSource
import com.veyra.windows.data.settings.RatingVisibility
import com.veyra.windows.theme.VeyraColors

/**
 * De cijferrij onder de clearlogo zoals Apple's `MetadataRatingsView`: voor elke bron het icoon
 * (hier een monogram, want Veyra Windows heeft geen merken-icons) en het cijfer in vette,
 * afgeronde cijfers. Volgorde en opmaak als Apple: IMDb, TMDB, Tomatometer, Metacritic, Trakt,
 * Popcornmeter, Letterboxd, MAL; percentages met "%", de rest met één decimaal.
 *
 * `maxItems` is Apple's `maxItems` in de hero (vijf op desktop, drie op iPhone); zonder limiet
 * (de detailpagina) staat alles er.
 */
@Composable
fun MetadataRatingsRow(
    scores: MdbScores?,
    fallbackTmdbRating: Double?,
    maxItems: Int? = null,
) {
    data class Entry(val monogram: String, val color: Color, val value: String)
    val all = buildList {
        if (RatingVisibility.shows(RatingSource.IMDb)) {
            scores?.imdb?.let { add(Entry("IM", Color(0xFFF5C518), MdbScores.rating(it))) }
        }
        if (RatingVisibility.shows(RatingSource.TMDB)) {
            (scores?.tmdb ?: fallbackTmdbRating)?.let { add(Entry("TM", Color(0xFF01B4E4), MdbScores.rating(it))) }
        }
        if (RatingVisibility.shows(RatingSource.Tomatometer)) {
            scores?.tomatometer?.let { add(Entry("RT", Color(0xFFFA320A), "$it%")) }
        }
        if (RatingVisibility.shows(RatingSource.Metacritic)) {
            scores?.metacritic?.let { add(Entry("MC", Color.White, "$it")) }
        }
        if (RatingVisibility.shows(RatingSource.Trakt)) {
            scores?.trakt?.let { add(Entry("TR", Color(0xFFED1C24), MdbScores.rating(it))) }
        }
        if (RatingVisibility.shows(RatingSource.Popcornmeter)) {
            scores?.popcornmeter?.let { add(Entry("PM", Color(0xFFFF8A00), "$it%")) }
        }
        if (RatingVisibility.shows(RatingSource.Letterboxd)) {
            scores?.letterboxd?.let { add(Entry("LB", Color(0xFF00E054), MdbScores.rating(it))) }
        }
        if (RatingVisibility.shows(RatingSource.Mal)) {
            scores?.mal?.let { add(Entry("MA", Color(0xFF2E51A2), MdbScores.rating(it))) }
        }
    }
    val entries = if (maxItems != null) all.take(maxItems) else all
    if (entries.isEmpty()) return
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        entries.forEach { entry ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(VeyraColors.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = entry.monogram,
                        color = entry.color,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = entry.value,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}
