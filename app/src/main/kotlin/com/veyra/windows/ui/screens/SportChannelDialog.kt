package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.data.sports.SportChannelMatch
import com.veyra.windows.data.sports.SportChannelSearchResult
import com.veyra.windows.data.sports.SportsFormat
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import java.time.ZoneId

/**
 * Zenderkeuze voor een sportwedstrijd (Apple: `SportChannelPickerView`): toont de zenders uit de
 * IPTV-lijst die de wedstrijd uitzenden, met de zekerheid erbij ("Ploegnamen", "Vermoeden") en
 * een melding als er niets is gevonden.
 */
@Composable
fun SportChannelDialog(
    match: SportsMatch,
    loading: Boolean,
    result: SportChannelSearchResult?,
    failed: Boolean,
    onPlay: (IptvChannel, IptvProgramme?) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .clip(RoundedCornerShape(20.dp))
                .veyraCard(radius = 20.dp)
                .padding(22.dp),
        ) {
            Text("Kijk op zender", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${match.rankedTitle} · ${match.league.name}",
                color = VeyraColors.secondary,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(14.dp))
            when {
                loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = VeyraColors.cyan, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Text("Zenders zoeken in je IPTV-lijst en gids…", color = VeyraColors.secondary, fontSize = 13.sp)
                }
                failed -> Text(
                    "De IPTV-zenderlijst of gids kon niet geladen worden.",
                    color = VeyraColors.amber,
                    fontSize = 13.sp,
                )
                result != null && result.matches.isEmpty() -> {
                    Text(
                        "Geen zender gevonden die deze wedstrijd uitzendt.",
                        color = VeyraColors.secondary,
                        fontSize = 13.sp,
                    )
                    // Apple's `exclusionsLine`: één regel met het aantal afgewezen zenders en de vier
                    // gronden (timeshift, archief, verkeerde datum, andere sport), ook als de telling
                    // van de zenderserver komt.
                    if (result.totalExcluded > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${result.totalExcluded} zenders afgewezen: " +
                                "${result.excludedTimeshift} timeshift, " +
                                "${result.excludedArchive} archief, " +
                                "${result.excludedWrongDate} met een verkeerde datum, " +
                                "${result.excludedAnotherSport} met een andere sport.",
                            color = VeyraColors.faint,
                            fontSize = 12.sp,
                        )
                    }
                }
                result != null -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (pick in result.matches) {
                        SportChannelRow(pick = pick, onPlay = { onPlay(pick.channel, pick.programme) })
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VeyraButton(text = "Sluiten", prominent = false, onClick = onDismiss)
            }
        }
    }
}

@Composable
private fun SportChannelRow(pick: SportChannelMatch, onPlay: () -> Unit) {
    val zone = rememberZone()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .clickable(onClick = onPlay)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = pick.channel.name,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(VeyraColors.cyan.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = if (pick.isLive) "LIVE · ${pick.confidence.label}" else pick.confidence.label,
                    color = VeyraColors.cyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        val detail = listOfNotNull(
            pick.programmeTitle.takeIf { it.isNotBlank() && it != pick.channel.name },
            pick.channel.providerName.takeIf { it.isNotBlank() },
            "${SportsFormat.time(pick.start, zone)}–${SportsFormat.time(pick.end, zone)}",
        ).joinToString(" · ")
        if (detail.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(detail, color = VeyraColors.secondary, fontSize = 12.sp)
        }
        // Beeldkwaliteit en de gemeten starttijd van de stream, zoals de zenderserver ze gaf
        // (Apple's `serverDetails`). Bij een lokale match uit de gids zijn die er niet.
        val serverDetails = listOfNotNull(
            pick.qualityLabel?.takeIf { it.isNotBlank() },
            pick.latencyMs?.takeIf { it > 0 }?.let { "$it ms" },
        ).joinToString(" · ")
        if (serverDetails.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = serverDetails,
                color = VeyraColors.cyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun rememberZone(): ZoneId = androidx.compose.runtime.remember { ZoneId.systemDefault() }
