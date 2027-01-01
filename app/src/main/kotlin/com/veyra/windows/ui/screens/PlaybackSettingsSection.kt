package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.playback.HearingPreference
import com.veyra.windows.data.playback.MaxBitrateOption
import com.veyra.windows.data.playback.PlaybackLanguage
import com.veyra.windows.data.playback.PlaybackSettings
import com.veyra.windows.data.playback.SkipSegmentType
import com.veyra.windows.data.playback.SubtitleBackground
import com.veyra.windows.data.playback.SubtitleMode
import com.veyra.windows.data.playback.SubtitlePosition
import com.veyra.windows.data.playback.SubtitleSize
import com.veyra.windows.data.playback.formatDelay
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraTextField

/**
 * Instellingen > Afspelen (Apple: `PlaybackSettingsView`): alle spelerkeuzes op één plek, blijvend
 * bewaard in `playback-settings.json`. Het spelerpaneel tijdens het kijken heeft geen eigen
 * instellingenvenster meer; daar staan alleen de sporen, ondertitels en de ondertitelvertraging.
 * De sleutels van OpenSubtitles, SubDL, SubSource en TheIntroDB gaan naar de
 * [com.veyra.windows.data.credential.SecretVault] (Windows Credential Manager) en staan niet in het bestand.
 */
@Composable
fun PlaybackSettingsSection(
    settings: PlaybackSettings,
    onSettingsChange: (PlaybackSettings) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
    ) {
        Text("Afspelen", style = MaterialTheme.typography.h4, color = Color.White)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Volgende aflevering, overslaan, talen en ondertitelbronnen. Deze keuzes gelden voor de speler; de spelerbalk toont de sporen en de ondertitelvertraging.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )

        GroupLabel("Volgende aflevering")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            VeyraChip(
                text = "Automatisch afspelen",
                selected = settings.autoNext,
                onClick = { onSettingsChange(settings.copy(autoNext = !settings.autoNext)) },
            )
            VeyraChip(
                text = "Aftelling voor volgende aflevering",
                selected = settings.nextEpisodeCountdown,
                onClick = { onSettingsChange(settings.copy(nextEpisodeCountdown = !settings.nextEpisodeCountdown)) },
            )
            PlaybackSettings.COUNTDOWNS.forEach { seconds ->
                VeyraChip(
                    text = "Aftelklok ${seconds} s",
                    selected = settings.countdown == seconds,
                    onClick = { onSettingsChange(settings.copy(countdownSeconds = seconds)) },
                )
            }
        }

        GroupLabel("Afspeelsnelheid")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            PlaybackSettings.DEFAULT_RATES.forEach { rate ->
                val label = if (rate == 1f) "Normaal" else "${rate.toString().replace('.', ',')}×"
                VeyraChip(
                    text = label,
                    selected = settings.effectiveDefaultRate == rate,
                    onClick = { onSettingsChange(settings.copy(defaultRate = rate)) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Elke film en aflevering begint op deze snelheid, ook na een wissel van bron of volgende aflevering. Onderweg kiezen in de speler geldt alleen voor die keer; een zender houdt zijn eigen tempo.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )

        GroupLabel("Bronkeuze")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            VeyraChip(
                text = "Eerste bron automatisch selecteren",
                selected = settings.autoSelectFirstSource,
                onClick = { onSettingsChange(settings.copy(autoSelectFirstSource = !settings.autoSelectFirstSource)) },
            )
            VeyraChip(
                text = "Details overslaan bij verdergaan",
                selected = settings.skipContinueWatchingDetails,
                onClick = { onSettingsChange(settings.copy(skipContinueWatchingDetails = !settings.skipContinueWatchingDetails)) },
            )
            VeyraChip(
                text = "Vergelijkbaar tonen na het kijken",
                selected = settings.similarAfterWatch,
                onClick = { onSettingsChange(settings.copy(similarAfterWatch = !settings.similarAfterWatch)) },
            )
            VeyraChip(
                text = "Intro-kaart voor het afspelen",
                selected = settings.introCard,
                onClick = { onSettingsChange(settings.copy(introCard = !settings.introCard)) },
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            VeyraChip(
                text = "Onbetrouwbare bronnen lager zetten",
                selected = settings.sourceReliability,
                onClick = { onSettingsChange(settings.copy(sourceReliability = !settings.sourceReliability)) },
            )
            VeyraChip(
                text = "Bronnen met een andere titel markeren",
                selected = settings.sourceTitleCheck,
                onClick = { onSettingsChange(settings.copy(sourceTitleCheck = !settings.sourceTitleCheck)) },
            )
        }
        Spacer(Modifier.height(8.dp))
        var reliabilityCleared by remember { mutableStateOf(false) }
        VeyraButton(
            text = "Betrouwbaarheidsgeschiedenis wissen",
            prominent = false,
            onClick = {
                com.veyra.windows.data.servers.SourceReliability.reset()
                reliabilityCleared = true
            },
        )
        if (reliabilityCleared) {
            Spacer(Modifier.height(6.dp))
            Text("Betrouwbaarheidsgeschiedenis gewist.", color = VeyraColors.green, fontSize = 12.sp)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Veyra onthoudt op dit apparaat per herkomst hoe vaak afspelen lukte en hoe snel het startte. Er wordt niets verstuurd.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )

        GroupLabel("Overslaan")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            VeyraChip(
                text = "Skipknoppen tonen",
                selected = settings.showSkipButtons,
                onClick = { onSettingsChange(settings.copy(showSkipButtons = !settings.showSkipButtons)) },
            )
            VeyraChip(
                text = "Skipmarkers online ophalen",
                selected = settings.onlineSkipMarkers,
                onClick = { onSettingsChange(settings.copy(onlineSkipMarkers = !settings.onlineSkipMarkers)) },
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            SkipSegmentType.entries.forEach { type ->
                VeyraChip(
                    text = "${type.label} stil overslaan",
                    selected = type.name in settings.autoSkip,
                    onClick = { onSettingsChange(settings.togglingAutoSkip(type)) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        // Apple's per-segment "Knop '… overslaan' tonen" (PlaybackSettingsView > Oversla-segmenten).
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            SkipSegmentType.entries.forEach { type ->
                VeyraChip(
                    text = "Knop '${type.label} overslaan' tonen",
                    selected = type.name !in settings.hiddenSkipButtons,
                    onClick = { onSettingsChange(settings.togglingSkipButton(type)) },
                )
            }
        }

        GroupLabel("Audiotaal")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            PlaybackLanguage.entries.forEach { language ->
                VeyraChip(
                    text = language.label,
                    selected = settings.audioLanguage == language,
                    onClick = { onSettingsChange(settings.copy(audioLanguage = language)) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Audiotaal (terugval)", color = VeyraColors.faint, fontSize = 12.sp)
            PlaybackLanguage.entries.forEach { language ->
                VeyraChip(
                    text = language.label,
                    selected = settings.audioFallback == language,
                    onClick = { onSettingsChange(settings.copy(audioFallback = language)) },
                )
            }
        }

        GroupLabel("Ondertiteltaal")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            PlaybackLanguage.entries.forEach { language ->
                VeyraChip(
                    text = language.label,
                    selected = settings.subtitleLanguage == language,
                    onClick = { onSettingsChange(settings.copy(subtitleLanguage = language)) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Ondertiteltaal (terugval)", color = VeyraColors.faint, fontSize = 12.sp)
            PlaybackLanguage.entries.forEach { language ->
                VeyraChip(
                    text = language.label,
                    selected = settings.subtitleFallback == language,
                    onClick = { onSettingsChange(settings.copy(subtitleFallback = language)) },
                )
            }
        }

        GroupLabel("Mediaserver")
        Text(
            text = "Bitrateplafond",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            MaxBitrateOption.entries.forEach { option ->
                VeyraChip(
                    text = option.label,
                    selected = settings.maxStreamingBitrate == option,
                    onClick = { onSettingsChange(settings.copy(maxStreamingBitrate = option)) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Plex- en Jellyfin-bronnen boven deze grens laat Veyra door de server transcoderen naar een kleinere stroom. Een bron buiten de server blijft direct. Standaard uit.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )

        GroupLabel("Volume")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            listOf(50, 75, 100).forEach { percent ->
                VeyraChip(
                    text = "$percent%",
                    selected = settings.volume == percent,
                    onClick = { onSettingsChange(settings.copy(volume = percent)) },
                )
            }
        }

        GroupLabel("Intro- en aftitelinggegevens")
        Text(
            text = "De sleutel staat in de Windows Credential Manager en komt niet in playback-settings.json.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(8.dp))
        VeyraTextField(
            value = settings.introDbApiKey,
            onValueChange = { onSettingsChange(settings.copy(introDbApiKey = it.trim())) },
            placeholder = "TheIntroDB API-sleutel (optioneel)",
            modifier = Modifier.fillMaxWidth(),
            isSecret = true,
        )
    }
}

/**
 * Instellingen > Ondertitels (Apple: `SubtitlePreferencesView`): standaardtaal, slechthorenden en
 * de online bronnen. De sleutels staan in de Windows Credential Manager en komen niet in
 * playback-settings.json.
 */
@Composable
fun SubtitlesSettingsSection(
    settings: PlaybackSettings,
    onSettingsChange: (PlaybackSettings) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
    ) {
        Text("Ondertitels", style = MaterialTheme.typography.h4, color = Color.White)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Taal, slechthorenden en de online bronnen. Deze keuzes gelden voor de speler; de spelerbalk toont de sporen en de ondertitelvertraging.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )

        GroupLabel("Ondertitelmodus")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            SubtitleMode.entries.forEach { mode ->
                VeyraChip(
                    text = mode.label,
                    selected = settings.subtitleMode == mode,
                    onClick = { onSettingsChange(settings.copy(subtitleMode = mode)) },
                )
            }
        }

        GroupLabel("Weergave")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Tekstgrootte", color = VeyraColors.faint, fontSize = 12.sp)
            SubtitleSize.entries.forEach { size ->
                VeyraChip(
                    text = size.label,
                    selected = settings.subtitleSize == size,
                    onClick = { onSettingsChange(settings.copy(subtitleSize = size)) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Plaatsing", color = VeyraColors.faint, fontSize = 12.sp)
            SubtitlePosition.entries.forEach { position ->
                VeyraChip(
                    text = position.label,
                    selected = settings.subtitlePosition == position,
                    onClick = { onSettingsChange(settings.copy(subtitlePosition = position)) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Achtergrond", color = VeyraColors.faint, fontSize = 12.sp)
            SubtitleBackground.entries.forEach { background ->
                VeyraChip(
                    text = background.label,
                    selected = settings.subtitleBackground == background,
                    onClick = { onSettingsChange(settings.copy(subtitleBackground = background)) },
                )
            }
            VeyraChip(
                text = "Schaduw",
                selected = settings.subtitleShadow,
                onClick = { onSettingsChange(settings.copy(subtitleShadow = !settings.subtitleShadow)) },
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Geldt voor tekstondertitels in de speler (Apple: Ondertitelweergave).",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )

        GroupLabel("Synchronisatie")
        VeyraChip(
            text = "Automatisch gelijkzetten",
            selected = settings.subtitleAutoSync,
            onClick = { onSettingsChange(settings.copy(subtitleAutoSync = !settings.subtitleAutoSync)) },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Veyra vergelijkt een gedownloade ondertitel met de ondertitels in het bestand zelf en zet een verschil recht. " +
                "Alleen bij een duidelijke uitkomst, alleen voor films en series, en alles op dit toestel.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            VeyraChip(
                text = "10 sec vroeger",
                selected = false,
                onClick = {
                    val next = ((settings.subtitleDelaySeconds - 10.0).coerceIn(-60.0, 60.0) * 10).toInt() / 10.0
                    onSettingsChange(settings.copy(subtitleDelaySeconds = next))
                },
            )
            VeyraChip(
                text = "0,1 sec vroeger",
                selected = false,
                onClick = {
                    val next = ((settings.subtitleDelaySeconds - 0.1).coerceIn(-60.0, 60.0) * 10).toInt() / 10.0
                    onSettingsChange(settings.copy(subtitleDelaySeconds = next))
                },
            )
            VeyraChip(
                text = "0,1 sec later",
                selected = false,
                onClick = {
                    val next = ((settings.subtitleDelaySeconds + 0.1).coerceIn(-60.0, 60.0) * 10).toInt() / 10.0
                    onSettingsChange(settings.copy(subtitleDelaySeconds = next))
                },
            )
            VeyraChip(
                text = "10 sec later",
                selected = false,
                onClick = {
                    val next = ((settings.subtitleDelaySeconds + 10.0).coerceIn(-60.0, 60.0) * 10).toInt() / 10.0
                    onSettingsChange(settings.copy(subtitleDelaySeconds = next))
                },
            )
            if (settings.subtitleDelaySeconds != 0.0) {
                VeyraChip(
                    text = "Terugzetten naar 0,0s",
                    selected = false,
                    onClick = { onSettingsChange(settings.copy(subtitleDelaySeconds = 0.0)) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (settings.subtitleDelaySeconds == 0.0) {
                "Ondertitels lopen gelijk met het geluid."
            } else {
                "Huidige verschuiving: ${formatDelay(settings.subtitleDelaySeconds)}. Schuift het moment waarop tekstondertitels verschijnen."
            },
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )

        GroupLabel("Ondertiteltaal")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            PlaybackLanguage.entries.forEach { language ->
                VeyraChip(
                    text = language.label,
                    selected = settings.subtitleLanguage == language,
                    onClick = { onSettingsChange(settings.copy(subtitleLanguage = language)) },
                )
            }
        }

        GroupLabel("Slechthorenden")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            HearingPreference.entries.forEach { preference ->
                VeyraChip(
                    text = preference.label,
                    selected = settings.subtitleHearing == preference,
                    onClick = { onSettingsChange(settings.copy(subtitleHearing = preference)) },
                )
            }
        }

        GroupLabel("Ondertitelbronnen")
        Text(
            text = "Sleutels staan in de Windows Credential Manager en komen niet in playback-settings.json.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(8.dp))
        VeyraTextField(
            value = settings.openSubtitlesApiKey,
            onValueChange = { onSettingsChange(settings.copy(openSubtitlesApiKey = it.trim())) },
            placeholder = "OpenSubtitles API-sleutel",
            modifier = Modifier.fillMaxWidth(),
            isSecret = true,
        )
        Spacer(Modifier.height(8.dp))
        VeyraTextField(
            value = settings.subDLKey,
            onValueChange = { onSettingsChange(settings.copy(subDLKey = it.trim())) },
            placeholder = "SubDL API-sleutel",
            modifier = Modifier.fillMaxWidth(),
            isSecret = true,
        )
        Spacer(Modifier.height(8.dp))
        VeyraTextField(
            value = settings.subSourceKey,
            onValueChange = { onSettingsChange(settings.copy(subSourceKey = it.trim())) },
            placeholder = "SubSource API-sleutel",
            modifier = Modifier.fillMaxWidth(),
            isSecret = true,
        )
    }
}

@Composable
private fun GroupLabel(text: String) {
    Spacer(Modifier.height(16.dp))
    Text(text, color = VeyraColors.faint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(6.dp))
}
