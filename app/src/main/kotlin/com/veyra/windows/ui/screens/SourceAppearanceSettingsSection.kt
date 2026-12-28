package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.servers.FormatFilters
import com.veyra.windows.data.servers.SourceOrderStore
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraTextField

/**
 * Instellingen > Bronverschijning (Apple: `SourceAppearanceView`): de formaatfilters en de
 * bronvolgorde bij "Selecteer bron". De mediaservers zelf staan op Mediaservers.
 */
@Composable
fun SourceAppearanceSettingsSection(
    formatFilters: FormatFilters,
    onFormatFiltersChange: (FormatFilters) -> Unit,
    sourceOrderStore: SourceOrderStore,
) {
    var orderRevision by remember { mutableStateOf(0) }
    var namesRevision by remember { mutableStateOf(0) }
    val knownOrigins = remember(orderRevision) { sourceOrderStore.known() }
    val labelNames = remember(namesRevision) { sourceOrderStore.labelNames() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Formaatfilters", style = MaterialTheme.typography.h4, color = Color.White)
        Text(
            text = "Verberg bronnen met een formaat dat je niet wilt zien. De zoekopdracht zelf blijft gelijk: een filter uitzetten toont de bron meteen weer, zonder opnieuw te zoeken.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FormatFilters.keys.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { (key, label) ->
                        val active = formatFilters.blocks(key)
                        val shape = RoundedCornerShape(10.dp)
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(shape)
                                .background(if (active) VeyraColors.cyan.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f), shape)
                                .border(1.dp, if (active) VeyraColors.cyan else Color.White.copy(alpha = 0.10f), shape)
                                .clickable { onFormatFiltersChange(formatFilters.toggle(key)) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(16.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (active) VeyraColors.cyan else Color.Transparent)
                                    .border(
                                        1.dp,
                                        if (active) VeyraColors.cyan else Color.White.copy(alpha = 0.35f),
                                        RoundedCornerShape(4.dp),
                                    ),
                            )
                            Text(
                                text = label,
                                color = if (active) Color.White else VeyraColors.secondary,
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        Text(
            text = "Een uitgezet filter verbergt de bijbehorende bron direct in Selecteer bron. De keuze wordt bewaard in %APPDATA%\\Veyra\\format-filters.json.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
    }

    Spacer(Modifier.height(14.dp))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Bronvolgorde", style = MaterialTheme.typography.h4, color = Color.White)
        Text(
            text = "Kies welke herkomst eerst komt in Selecteer bron. Alleen de volgorde verandert: geen bron wordt verwijderd. De volgorde bepaalt ook de filterknoppen boven de bronnenlijst.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )
        if (knownOrigins.isEmpty()) {
            Text(
                text = "Nog geen herkomsten gezien. Open een titel en zoek bronnen; daarna verschijnen de herkomsten hier.",
                color = VeyraColors.faint,
                fontSize = 13.sp,
            )
        } else {
            VeyraButton("Terug naar de standaardvolgorde", {
                sourceOrderStore.reset()
                orderRevision += 1
            })
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                knownOrigins.forEachIndexed { index, origin ->
                    val shape = RoundedCornerShape(11.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(Color.White.copy(alpha = 0.045f), shape)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        Text(
                            text = "${index + 1}",
                            color = VeyraColors.faint,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = origin,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        VeyraButton(
                            text = "Omhoog",
                            enabled = index > 0,
                            onClick = {
                                sourceOrderStore.move(origin, -1)
                                orderRevision += 1
                            },
                        )
                        VeyraButton(
                            text = "Omlaag",
                            enabled = index < knownOrigins.lastIndex,
                            onClick = {
                                sourceOrderStore.move(origin, 1)
                                orderRevision += 1
                            },
                        )
                    }
                }
            }
            Text(
                text = "Herkomsten die je nooit hebt verplaatst, blijven onderaan in de volgorde waarin Veyra ze voor het eerst zag. De keuze wordt bewaard in %APPDATA%\\Veyra\\source-order.json.",
                color = VeyraColors.faint,
                fontSize = 12.sp,
            )
        }
    }

    Spacer(Modifier.height(14.dp))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Bronnamen", style = MaterialTheme.typography.h4, color = Color.White)
        Text(
            text = "Geef de bronlabels die Veyra tegenkwam een eigen naam in Selecteer bron. Leeg laten zet het label terug naar zijn oorspronkelijke naam (Apple: Bronverschijning → Bronnamen).",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )
        val visibleOrigins = knownOrigins.filter { it.trim().lowercase() != "iptv" }
        if (visibleOrigins.isEmpty()) {
            Text(
                text = "Nog geen bronnen gezien. Open een film of serie; daarna verschijnen de labels hier.",
                style = MaterialTheme.typography.body2,
                color = VeyraColors.faint,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visibleOrigins.forEach { origin ->
                    val key = origin.trim().lowercase()
                    VeyraTextField(
                        value = labelNames[key].orEmpty(),
                        onValueChange = { value ->
                            sourceOrderStore.setLabelName(origin, value)
                            namesRevision += 1
                        },
                        placeholder = origin,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        Text(
            text = "Een label verschijnt hier zodra je het een keer als bron bent tegengekomen. De eigen naam wordt bewaard in %APPDATA%\\Veyra\\source-order.json.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
    }
}
