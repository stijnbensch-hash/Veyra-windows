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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.playback.HearingPreference
import com.veyra.windows.data.playback.PlaybackLanguage
import com.veyra.windows.data.playback.PlaybackSettings
import com.veyra.windows.data.playback.SkipSegmentType
import com.veyra.windows.data.playback.SubtitleMode
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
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
            PlaybackSettings.COUNTDOWNS.forEach { seconds ->
                VeyraChip(
                    text = "Aftelklok ${seconds} s",
                    selected = settings.countdown == seconds,
                    onClick = { onSettingsChange(settings.copy(countdownSeconds = seconds)) },
                )
            }
        }

        GroupLabel("Bronkeuze")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            VeyraChip(
                text = "Eerste bron automatisch selecteren",
                selected = settings.autoSelectFirstSource,
                onClick = { onSettingsChange(settings.copy(autoSelectFirstSource = !settings.autoSelectFirstSource)) },
            )
        }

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
