package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.servers.LibraryItem
import com.veyra.windows.data.servers.LibraryService
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraPosterShape
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraPill
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed interface EpisodesLoad {
    object Loading : EpisodesLoad
    data class Ready(val episodes: List<LibraryItem>) : EpisodesLoad
    data class Failed(val message: String) : EpisodesLoad
}

/**
 * Een serie uit de eigen bibliotheek: kop, omschrijving en de afleveringen per seizoen. Een tik op een
 * aflevering opent "Selecteer bron" voor precies die aflevering (Apple: de seriepagina met de
 * afleveringen uit de eigen mediaserver).
 */
@Composable
fun SeriesEpisodesScreen(
    series: LibraryItem,
    account: MediaServerAccount,
    onBack: () -> Unit,
    onEpisode: (LibraryItem, LibraryItem) -> Unit,
    onEpisodes: (List<LibraryItem>) -> Unit = {},
) {
    var attempt by remember(series.id) { mutableIntStateOf(0) }
    var state by remember(series.id) { mutableStateOf<EpisodesLoad>(EpisodesLoad.Loading) }
    LaunchedEffect(series.id, account.id, attempt) {
        state = EpisodesLoad.Loading
        state = try {
            val episodes = withContext(Dispatchers.IO) { LibraryService.episodes(account, series.id) }
            onEpisodes(episodes)
            EpisodesLoad.Ready(episodes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            EpisodesLoad.Failed(error.message ?: "De afleveringen konden niet worden geladen.")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // Apple's `VeyraSeriesEpisodes`: `.padding(VeyraSeriesMetrics.spacing)`, buiten tvOS 8.
            .padding(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VeyraBackButton(onBack)
        }
        Spacer(Modifier.height(16.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(
                modifier = Modifier
                    .width(132.dp)
                    .aspectRatio(2f / 3f)
                    .clip(VeyraPosterShape)
                    .border(0.5.dp, androidx.compose.ui.graphics.SolidColor(VeyraColors.cyan.copy(alpha = 0.35f)), VeyraPosterShape),
            ) {
                RemoteImage(
                    url = series.imageUrl,
                    headers = series.imageHeaders,
                    contentDescription = series.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    VeyraPill(text = "SERIE", color = VeyraColors.cyan)
                    VeyraPill(text = account.kind.label.uppercase(), color = VeyraColors.amber)
                    series.year?.let { VeyraPill(text = it.toString(), color = Color.White.copy(alpha = 0.82f)) }
                }
                Spacer(Modifier.height(8.dp))
                Text(series.name, style = MaterialTheme.typography.h1, color = Color.White)
                Spacer(Modifier.height(4.dp))
                Text(account.name, color = VeyraColors.secondary, fontSize = 13.sp)
                if (series.overview.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = series.overview,
                        style = MaterialTheme.typography.body1,
                        color = Color.White.copy(alpha = 0.82f),
                        lineHeight = 21.sp,
                        modifier = Modifier.height(120.dp).verticalScroll(rememberScrollState()),
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        when (val current = state) {
            EpisodesLoad.Loading -> VeyraLoading("Afleveringen laden…")
            is EpisodesLoad.Failed -> VeyraEmptyState(
                title = "Afleveringen niet geladen",
                message = current.message,
            ) {
                VeyraButton("Opnieuw proberen", { attempt += 1 })
            }
            is EpisodesLoad.Ready -> {
                if (current.episodes.isEmpty()) {
                    VeyraEmptyState(
                        title = "Geen afleveringen",
                        message = "Deze serie staat in je bibliotheek, maar de server gaf geen afleveringen terug.",
                    )
                } else {
                    Text(
                        text = if (current.episodes.size == 1) "1 aflevering" else "${current.episodes.size} afleveringen",
                        style = MaterialTheme.typography.h4,
                        color = Color.White,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val seasons = current.episodes.groupBy { it.season ?: 0 }.toSortedMap()
                        seasons.forEach { (season, episodes) ->
                            item(key = "season-$season") {
                                Text(
                                    text = if (season > 0) "Seizoen $season" else "Overige afleveringen",
                                    color = VeyraColors.cyan,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.2.sp,
                                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                                )
                            }
                            items(episodes, key = { it.id }) { episode ->
                                EpisodeRow(episode = episode, onClick = { onEpisode(series, episode) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(episode: LibraryItem, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .veyraCard(active = hovered, radius = 14.dp)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val number = if (episode.season != null && episode.episode != null) {
            "S%02dE%02d".format(episode.season, episode.episode)
        } else {
            "—"
        }
        Text(
            text = number,
            color = VeyraColors.cyan,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = episode.name,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
            )
            if (episode.overview.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = episode.overview,
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                )
            }
        }
        Text(
            text = "Bronnen →",
            color = if (hovered) VeyraColors.ice else VeyraColors.secondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
