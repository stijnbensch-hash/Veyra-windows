package com.veyra.windows.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.ViewStream
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.mdblist.MdbScores
import com.veyra.windows.data.settings.MetadataRatingIconCatalog
import com.veyra.windows.data.settings.RatingSource
import com.veyra.windows.data.settings.RatingVisibility

/**
 * De cijferrij onder de clearlogo zoals Apple's `MetadataRatingsView`: per bron een wit symbool
 * (of een eigen symbool uit [MetadataRatingIconCatalog]) zonder achtergrondvak en het cijfer in
 * vette, afgeronde cijfers. Apple gebruikt SF Symbols (`MetadataRatingIcon`); op Windows staan
 * de dichtstbijzijnde Material-symbolen: ster (IMDb), filmcollectie (TMDB), cirkel (Tomatometer),
 * rondje-in-cirkel (Metacritic), vinkje in vierkant (Trakt), popcorn (Popcornmeter), drie balken
 * (Letterboxd) en tekstveld (MAL). Volgorde en opmaak als Apple: IMDb, TMDB, Tomatometer,
 * Metacritic, Trakt, Popcornmeter, Letterboxd, MAL; percentages met "%", de rest met één decimaal.
 *
 * `maxItems` is Apple's `maxItems` in de hero (vijf op desktop, drie op iPhone); zonder limiet
 * (de detailpagina) staat alles er.
 */
@Composable
fun MetadataRatingsRow(
    scores: MdbScores?,
    fallbackTmdbRating: Double?,
    maxItems: Int? = null,
    /** In het midden van de pagina onder het logo (Apple: `alignment: .center` in `VeyraDetailHero`). */
    center: Boolean = false,
) {
    data class Entry(val source: RatingSource, val value: String)
    val all = buildList {
        if (RatingVisibility.shows(RatingSource.IMDb)) {
            scores?.imdb?.let { add(Entry(RatingSource.IMDb, MdbScores.rating(it))) }
        }
        if (RatingVisibility.shows(RatingSource.TMDB)) {
            (scores?.tmdb ?: fallbackTmdbRating)?.let { add(Entry(RatingSource.TMDB, MdbScores.rating(it))) }
        }
        if (RatingVisibility.shows(RatingSource.Tomatometer)) {
            scores?.tomatometer?.let { add(Entry(RatingSource.Tomatometer, "$it%")) }
        }
        if (RatingVisibility.shows(RatingSource.Metacritic)) {
            scores?.metacritic?.let { add(Entry(RatingSource.Metacritic, "$it")) }
        }
        if (RatingVisibility.shows(RatingSource.Trakt)) {
            scores?.trakt?.let { add(Entry(RatingSource.Trakt, MdbScores.rating(it))) }
        }
        if (RatingVisibility.shows(RatingSource.Popcornmeter)) {
            scores?.popcornmeter?.let { add(Entry(RatingSource.Popcornmeter, "$it%")) }
        }
        if (RatingVisibility.shows(RatingSource.Letterboxd)) {
            scores?.letterboxd?.let { add(Entry(RatingSource.Letterboxd, MdbScores.rating(it))) }
        }
        if (RatingVisibility.shows(RatingSource.Mal)) {
            scores?.mal?.let { add(Entry(RatingSource.Mal, MdbScores.rating(it))) }
        }
    }
    val entries = if (maxItems != null) all.take(maxItems) else all
    if (entries.isEmpty()) return
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (center) Alignment.Center else Alignment.CenterStart,
    ) {
        Row(
            modifier = if (center) Modifier else Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            entries.forEach { entry ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RatingSymbol(source = entry.source, side = 32)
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
}

/** Het symbool naast één score: eigen beeld uit de catalogus, anders het witte standaardicoon. */
@Composable
private fun RatingSymbol(source: RatingSource, side: Int) {
    val customUrl = MetadataRatingIconCatalog.urls[source.key]
    Box(modifier = Modifier.size(side.dp), contentAlignment = Alignment.Center) {
        if (customUrl != null) {
            RemoteImage(
                url = customUrl,
                contentDescription = null,
                modifier = Modifier.size(side.dp),
                contentScale = ContentScale.Fit,
            )
        } else {
            Icon(
                imageVector = source.symbolIcon(),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size((side * 0.72f).dp),
            )
        }
    }
}

/** De dichtstbijzijnde Material-tegenhanger van Apple's SF Symbol per beoordelingsbron. */
private fun RatingSource.symbolIcon(): ImageVector = when (this) {
    RatingSource.IMDb -> Icons.Filled.Star
    RatingSource.TMDB -> Icons.Filled.VideoLibrary
    RatingSource.Tomatometer -> Icons.Filled.Circle
    RatingSource.Metacritic -> Icons.Filled.RadioButtonChecked
    RatingSource.Trakt -> Icons.Filled.CheckBox
    RatingSource.Popcornmeter -> Icons.Filled.Fastfood
    RatingSource.Letterboxd -> Icons.Filled.ViewStream
    RatingSource.Mal -> Icons.Filled.TextFields
}
