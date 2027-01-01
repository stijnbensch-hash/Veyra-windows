package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.veyra.windows.data.iptv.IptvBufferDuration
import com.veyra.windows.data.iptv.IptvCacheRefreshInterval
import com.veyra.windows.data.iptv.IptvCatchUpOffsetMode
import com.veyra.windows.data.iptv.IptvGuideTheme
import com.veyra.windows.data.iptv.IptvPlayback
import com.veyra.windows.data.iptv.IptvPlaybackSettings
import com.veyra.windows.data.iptv.IptvRepository
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.data.iptv.IptvTeletextPage
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip

/**
 * Instellingen > Live TV instellingen (Apple: `IPTVPlaybackSettingsView`): de zendergids, de
 * kanaalcache en de spelerskeuzes voor live tv. De providers zelf staan op IPTV.
 */
@Composable
fun LiveTvSettingsSection(
    store: IptvStore,
    repository: IptvRepository,
) {
    var message by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Live TV instellingen", style = MaterialTheme.typography.h4, color = Color.White)
        Text(
            text = "De zenderlijst en de programmagids van je providers blijven in het geheugen met een vaste houdbaarheid: zenderlijsten een half uur, de gids een uur. Een eigen XMLTV-adres stel je per provider in bij IPTV.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Providers: ${store.state.providers.count { it.enabled }} actief van ${store.state.providers.size}. De live-speler gebruikt de eigen speler van Veyra.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(4.dp))
        val iptvSettings = IptvPlayback.settings
        val update: (IptvPlaybackSettings) -> Unit = { IptvPlayback.update(it) }
        Text("Zendergids", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text("Gidsthema", color = VeyraColors.faint, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            IptvGuideTheme.entries.forEach { theme ->
                VeyraChip(
                    text = theme.label,
                    selected = iptvSettings.guideTheme == theme,
                    onClick = { update(iptvSettings.copy(guideTheme = theme)) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            VeyraChip(
                text = "Landcode voor zendernaam verbergen",
                selected = iptvSettings.hideCountryPrefix,
                onClick = { update(iptvSettings.copy(hideCountryPrefix = !iptvSettings.hideCountryPrefix)) },
            )
        }
        Spacer(Modifier.height(6.dp))
        Text("Afspelen", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text("Buffering", color = VeyraColors.faint, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            IptvBufferDuration.entries.forEach { option ->
                VeyraChip(
                    text = option.label,
                    selected = iptvSettings.bufferDuration == option,
                    onClick = { update(iptvSettings.copy(bufferDuration = option)) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Een hogere stand houdt meer live beeld klaar en start trager.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )
        Spacer(Modifier.height(6.dp))
        VeyraChip(
            text = "Eén kijker per abonnement",
            selected = iptvSettings.oneViewer,
            onClick = { update(iptvSettings.copy(oneViewer = !iptvSettings.oneViewer)) },
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Eerst vragen of er al een ander toestel met je abonnement kijkt. Zo ja, dan start Veyra niet: veel aanbieders laten er maar één tegelijk toe en blokkeren je anders. Op dit toestel opent Veyra er nooit twee.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )
        Spacer(Modifier.height(6.dp))
        Text("Teletekstpagina", color = VeyraColors.faint, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            IptvTeletextPage.choices.forEach { page ->
                VeyraChip(
                    text = IptvTeletextPage.label(page),
                    selected = iptvSettings.teletextPage == page,
                    onClick = { update(iptvSettings.copy(teletextPage = page)) },
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Een eigen teletekstpagina overschrijft de pagina uit de zendertabel; automatisch houdt de zenderpagina. Geldt vanaf de volgende start van de zender.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )
        Spacer(Modifier.height(6.dp))
        Text("Catch-up-tijdcorrectie", color = VeyraColors.faint, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            IptvCatchUpOffsetMode.entries.forEach { mode ->
                VeyraChip(
                    text = mode.label,
                    selected = iptvSettings.catchUpOffsetMode == mode,
                    onClick = { update(iptvSettings.copy(catchUpOffsetMode = mode)) },
                )
            }
        }
        if (iptvSettings.catchUpOffsetMode == IptvCatchUpOffsetMode.Manual) {
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                VeyraChip(
                    text = "− 60 sec",
                    selected = false,
                    onClick = { update(iptvSettings.copy(catchUpOffsetManualSeconds = (iptvSettings.catchUpOffsetManualSeconds - 60).coerceIn(-3600, 3600))) },
                )
                Text("Correctie: ${iptvSettings.catchUpOffsetManualSeconds} sec", color = Color.White, fontSize = 12.sp)
                VeyraChip(
                    text = "+ 60 sec",
                    selected = false,
                    onClick = { update(iptvSettings.copy(catchUpOffsetManualSeconds = (iptvSettings.catchUpOffsetManualSeconds + 60).coerceIn(-3600, 3600))) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("Verversen", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text("Zenderlijst verversen", color = VeyraColors.faint, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            IptvCacheRefreshInterval.entries.forEach { interval ->
                VeyraChip(
                    text = interval.label,
                    selected = iptvSettings.refreshChannelsInterval == interval,
                    onClick = { update(iptvSettings.copy(refreshChannelsInterval = interval)) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("Programmagids verversen", color = VeyraColors.faint, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            IptvCacheRefreshInterval.entries.forEach { interval ->
                VeyraChip(
                    text = interval.label,
                    selected = iptvSettings.refreshEPGInterval == interval,
                    onClick = { update(iptvSettings.copy(refreshEPGInterval = interval)) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            VeyraChip(
                text = "Automatisch alles opnieuw laden",
                selected = iptvSettings.autoRefreshOnForeground,
                onClick = { update(iptvSettings.copy(autoRefreshOnForeground = !iptvSettings.autoRefreshOnForeground)) },
            )
        }
        Spacer(Modifier.height(10.dp))
        VeyraButton(
            text = "Zenderlijsten en gids opnieuw laden",
            onClick = {
                store.state.providers.forEach { repository.invalidate(it.id) }
                message = "De zenderlijsten en de gids worden opnieuw opgehaald als je Live opent."
            },
        )
        message?.let { text ->
            Text(text, color = VeyraColors.secondary, fontSize = 12.sp)
        }
    }
}
