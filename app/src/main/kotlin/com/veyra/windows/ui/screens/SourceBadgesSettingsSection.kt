package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.sources.BUILT_IN_SOURCE_BADGES
import com.veyra.windows.data.sources.SourceBadgeMode
import com.veyra.windows.data.sources.SourceBadgePreset
import com.veyra.windows.data.sources.SourceBadgePresets
import com.veyra.windows.data.sources.SourceBadgeStore
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.SourceBadgePreview
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.launch

/**
 * Instellingen > Bronverschijning > Badges (Apple: het badge-deel van `SourceAppearanceView`,
 * Google TV: `SourceBadgesScreen`): geen badges, Veyra's eigen set, een pakket van een eigen URL
 * of een van de 22 FR-Badges-stijlen. De vier geanimeerde stijlen spelen als bewegende WebP-badges.
 */
@Composable
fun SourceBadgesSettingsSection() {
    val state = SourceBadgeStore.state
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var showBuiltIn by remember { mutableStateOf(false) }
    var showPack by remember { mutableStateOf(false) }
    val activePack = (state.mode as? SourceBadgeMode.Pack)
        ?.let { mode -> state.packs.firstOrNull { it.id == mode.id } }

    LaunchedEffect(Unit) { runCatching { SourceBadgeStore.fetchMissing() } }

    fun choosePreset(preset: SourceBadgePreset) {
        if (loading) return
        loading = true
        error = null
        notice = null
        scope.launch {
            try {
                val failure = SourceBadgeStore.choosePreset(preset)
                if (failure != null) error = failure else notice = "Badgestijl “${preset.name}” is actief."
            } finally {
                loading = false
            }
        }
    }

    fun addAddress() {
        if (address.isBlank() || loading) return
        val asked = address
        loading = true
        error = null
        notice = null
        scope.launch {
            try {
                val failure = SourceBadgeStore.addPack(asked)
                if (failure != null) {
                    error = failure
                } else {
                    address = ""
                    notice = "Badgepakket toegevoegd."
                }
            } finally {
                loading = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Badges", style = MaterialTheme.typography.h4, color = Color.White)
        Text(
            text = "Badges verschijnen naast elke bron in Selecteer bron, op basis van trefwoorden in de bronnaam en de gegevens die je server meestuurt. FR-Badges is een open bron van badgepakketten (MIT); de vier geanimeerde stijlen spelen als bewegende WebP-badges.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )

        BadgeChoiceRow(
            title = "Geen badges",
            subtitle = "Verberg alle badges",
            selected = state.mode == SourceBadgeMode.Off,
        ) { SourceBadgeStore.setMode(SourceBadgeMode.Off) }
        BadgeChoiceRow(
            title = "Ingebouwd",
            subtitle = "Veyra's standaardbadges (${BUILT_IN_SOURCE_BADGES.size})",
            selected = state.mode == SourceBadgeMode.BuiltIn,
        ) { SourceBadgeStore.setMode(SourceBadgeMode.BuiltIn) }

        if (state.packs.isNotEmpty()) {
            Text(
                text = "EIGEN PAKKETTEN",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            state.packs.forEach { pack ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BadgeChoiceRow(
                        title = pack.name,
                        subtitle = "${pack.badges.size} badges",
                        selected = state.mode == SourceBadgeMode.Pack(pack.id),
                        modifier = Modifier.weight(1f),
                    ) { SourceBadgeStore.setMode(SourceBadgeMode.Pack(pack.id)) }
                    VeyraButton(
                        text = "Verwijderen",
                        onClick = {
                            SourceBadgeStore.removePack(pack.id)
                            notice = "Pakket “${pack.name}” is verwijderd."
                            error = null
                        },
                        prominent = false,
                        destructive = true,
                    )
                }
            }
        }

        Text(
            text = "FR-BADGES",
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
        SourceBadgePresets.frBadges.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { preset ->
                    val pack = state.packs.firstOrNull { it.address == preset.address }
                    BadgeChoiceRow(
                        title = preset.name,
                        subtitle = if (preset.animated) "FR-Badges · geanimeerd" else "FR-Badges",
                        selected = pack != null && state.mode == SourceBadgeMode.Pack(pack.id),
                        modifier = Modifier.weight(1f),
                    ) { choosePreset(preset) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        Text(
            text = "EIGEN PAKKET-URL",
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
        VeyraTextField(
            value = address,
            onValueChange = { address = it.take(2_000); error = null; notice = null },
            placeholder = "https://voorbeeld.app/badges.json",
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            onSubmit = { addAddress() },
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VeyraButton(
                text = "Pakket toevoegen",
                onClick = { addAddress() },
                enabled = address.isNotBlank() && !loading,
                prominent = false,
            )
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = VeyraColors.cyan,
                    strokeWidth = 2.dp,
                )
            }
        }
        error?.let { message ->
            Text(message, color = VeyraColors.red, fontSize = 12.sp)
        }
        notice?.let { message ->
            Text(message, color = VeyraColors.green, fontSize = 12.sp)
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VeyraButton(
                text = if (showBuiltIn) "Verberg ingebouwde badges" else "Bekijk ingebouwde badges",
                onClick = { showBuiltIn = !showBuiltIn },
                prominent = false,
            )
            if (activePack != null) {
                VeyraButton(
                    text = if (showPack) "Verberg pakketbadges" else "Bekijk pakketbadges",
                    onClick = { showPack = !showPack },
                    prominent = false,
                )
            }
        }
        if (showBuiltIn) SourceBadgePreview(BUILT_IN_SOURCE_BADGES)
        if (showPack && activePack != null) SourceBadgePreview(activePack.badges)

        Text(
            text = "Je badgekeuze en pakketten worden bewaard in %APPDATA%\\Veyra\\source-badges.json. Een pakket ophalen kan even duren; de badges blijven daarna lokaal staan.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun BadgeChoiceRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(11.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (selected) VeyraColors.cyan.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.045f),
                shape,
            )
            .border(
                1.dp,
                if (selected) VeyraColors.cyan else Color.White.copy(alpha = 0.10f),
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                )
            }
        }
        if (selected) {
            Text(
                text = "✓",
                color = VeyraColors.cyan,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
