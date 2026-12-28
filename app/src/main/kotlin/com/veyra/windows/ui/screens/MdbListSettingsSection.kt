@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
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
import com.veyra.windows.data.mdblist.MdbListController
import com.veyra.windows.data.mdblist.MdbScores
import com.veyra.windows.data.settings.RatingSource
import com.veyra.windows.data.settings.RatingVisibility
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraPill
import com.veyra.windows.ui.VeyraTextField
import com.veyra.windows.ui.formatRating
import kotlinx.coroutines.launch

/**
 * De cijferrij op de titelpagina (Apple: `MDBListScores` in de titelkop, Google TV:
 * `MdbScores`-chips): IMDb, Rotten Tomatoes, Popcornmeter, Metacritic, Letterboxd, Trakt, TMDB en
 * MAL. Zonder eigen MDBList-sleutel of zonder scores in MDBList blijft de rij weg; het TMDB-cijfer
 * in de kop staat er dan nog steeds.
 */
@Composable
fun MdbScoresRow(scores: MdbScores, fallbackTmdbRating: Double? = null) {
    val chips = buildList {
        if (RatingVisibility.shows(RatingSource.IMDb)) scores.imdb?.let { add("IMDb ${MdbScores.rating(it)}") }
        if (RatingVisibility.shows(RatingSource.Tomatometer)) scores.tomatometer?.let { add("RT $it%") }
        if (RatingVisibility.shows(RatingSource.Popcornmeter)) scores.popcornmeter?.let { add("Popcorn $it%") }
        if (RatingVisibility.shows(RatingSource.Metacritic)) scores.metacritic?.let { add("Metacritic $it") }
        if (RatingVisibility.shows(RatingSource.Letterboxd)) scores.letterboxd?.let { add("Letterboxd ${MdbScores.rating(it)}") }
        if (RatingVisibility.shows(RatingSource.Trakt)) scores.trakt?.let { add("Trakt ${MdbScores.rating(it)}") }
        if (RatingVisibility.shows(RatingSource.TMDB)) {
            scores.tmdb?.let { add("TMDB ${MdbScores.rating(it)}") }
            if (scores.tmdb == null && fallbackTmdbRating != null) add("TMDB ${formatRating(fallbackTmdbRating)}")
        }
        if (RatingVisibility.shows(RatingSource.Mal)) scores.mal?.let { add("MAL ${MdbScores.rating(it)}") }
    }
    if (chips.isEmpty()) return
    FlowRow(
        modifier = Modifier.widthIn(max = 820.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        chips.forEach { chip ->
            VeyraPill(text = chip, color = VeyraColors.amber)
        }
    }
}

/**
 * Instellingen > MDBList (Apple: `MDBListShelfSection`, Google TV: `MdbListScreen`): de eigen
 * MDBList-sleutel, en welke lijsten als planken op Home verschijnen. De sleutel blijft in de kluis;
 * alleen de gekozen lijsten staan in mdblist.json.
 */
@Composable
fun MdbListSettingsSection(controller: MdbListController) {
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Met je eigen MDBList-sleutel toont Veyra IMDb-, Rotten Tomatoes-, Metacritic- en Letterboxd-cijfers op " +
                "titelpagina's en kun je lijsten als planken op Home zetten. De sleutel staat in de Windows Credential Manager " +
                "en komt niet in settings.json of in een back-up. Je vindt je sleutel op mdblist.com onder Preferences.",
            color = VeyraColors.secondary,
            fontSize = 12.sp,
            modifier = Modifier.widthIn(max = 620.dp),
        )
        if (!controller.hasKey) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                VeyraTextField(
                    value = key,
                    onValueChange = { key = it.take(200) },
                    placeholder = "MDBList API-sleutel",
                    modifier = Modifier.widthIn(max = 420.dp).weight(1f),
                    isSecret = true,
                )
                VeyraButton(
                    text = if (controller.busy) "Controleren…" else "Verbinden",
                    enabled = !controller.busy && key.isNotBlank(),
                    onClick = {
                        val raw = key
                        key = ""
                        scope.launch { controller.saveKey(raw) }
                    },
                )
            }
        } else {
            val choices = controller.choices
            if (!choices.isNullOrEmpty()) {
                Text(controller.choicesTitle, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                choices.forEach { list ->
                    Row(
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.045f))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(list.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(list.detail.ifBlank { "Lijst" }, color = VeyraColors.faint, fontSize = 12.sp)
                        }
                        VeyraChip(text = "Toevoegen", onClick = { controller.add(list) })
                    }
                }
                VeyraButton(text = "Terug", onClick = { controller.closeChoices() })
            } else {
                if (choices != null) {
                    Text(controller.choicesTitle, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    if (choices.isEmpty()) {
                        Text(controller.message ?: "Geen lijsten gevonden.", color = VeyraColors.faint, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(2.dp))
                    VeyraButton(text = "Terug", onClick = { controller.closeChoices() })
                } else {
                    Text("Planken op Home", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    if (controller.lists.isEmpty()) {
                        Text("Nog geen lijsten gekozen.", color = VeyraColors.faint, fontSize = 12.sp)
                    }
                    controller.lists.forEach { list ->
                        Row(
                            modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.045f))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(list.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(list.detail.ifBlank { "Lijst" }, color = VeyraColors.faint, fontSize = 12.sp)
                            }
                            VeyraChip(text = "Verwijderen", onClick = { controller.remove(list.id) })
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Lijsten toevoegen", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                        VeyraButton(
                            text = "Mijn lijsten",
                            enabled = !controller.busy,
                            onClick = { scope.launch { controller.showMine() } },
                        )
                        VeyraButton(
                            text = "Populaire lijsten",
                            enabled = !controller.busy,
                            onClick = { scope.launch { controller.showTop() } },
                        )
                    }
                    Column(Modifier.widthIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            VeyraTextField(
                                value = query,
                                onValueChange = { query = it.take(80) },
                                placeholder = "Lijst zoeken op naam",
                                modifier = Modifier.weight(1f),
                            )
                            VeyraButton(
                                text = "Zoeken",
                                enabled = !controller.busy && query.isNotBlank(),
                                onClick = { scope.launch { controller.search(query) } },
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            VeyraTextField(
                                value = link,
                                onValueChange = { link = it.take(200) },
                                placeholder = "Lijst via mdblist.com-link of nummer",
                                modifier = Modifier.weight(1f),
                            )
                            VeyraButton(
                                text = "Toevoegen",
                                enabled = !controller.busy && link.isNotBlank(),
                                onClick = {
                                    val value = link
                                    link = ""
                                    scope.launch { controller.addByLink(value) }
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    VeyraButton(
                        text = "MDBList loskoppelen",
                        enabled = !controller.busy,
                        onClick = { controller.removeKey() },
                    )
                }
            }
        }
        if (!controller.message.isNullOrBlank()) {
            Text(controller.message.orEmpty(), color = VeyraColors.secondary, fontSize = 12.sp)
        }
    }
}
