package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.podcast.PodcastStore
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraTextField

/**
 * Instellingen > Podcasts (Apple: de podcastomgeving zelf, Google TV: `PodcastSettings`): op Windows
 * vult de gebruiker hier zijn eigen Podcast Index-sleutel en geheim in, want er is geen build met
 * meegeleverde sleutels. Zonder sleutel werkt alles behalve zoeken op naam. De sleutel en het
 * geheim staan in de Windows Credential Manager, niet in `podcasts.json`.
 */
@Composable
fun PodcastSettingsSection(store: PodcastStore) {
    val library by store.state.collectAsState()
    var key by remember { mutableStateOf(store.podcastIndexKey()) }
    var secret by remember { mutableStateOf(store.podcastIndexSecret()) }
    var configured by remember { mutableStateOf(store.indexConfigured) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = when {
                configured -> "Podcast Index is ingesteld: zoeken op naam en aanbevelingen staan aan."
                else -> "Podcast Index is niet ingesteld: je kunt podcasts toevoegen met een feedadres."
            },
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Maak op podcastindex.org een gratis Podcast Index-account en API-sleutel aan. Vul hier je sleutel en geheim in; die staan in de Windows Credential Manager. Alleen je " +
                "zoektermen en (voor aanbevelingen) onderwerpen, taal en land gaan naar Podcast Index. Feeds en " +
                "afleveringen komen rechtstreeks van de uitgever en blijven op dit toestel.",
            color = VeyraColors.secondary,
            fontSize = 12.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraTextField(
                value = key,
                onValueChange = { key = it.take(200); message = null },
                placeholder = "Podcast Index API-sleutel",
                modifier = Modifier.weight(1f),
            )
            VeyraTextField(
                value = secret,
                onValueChange = { secret = it.take(200); message = null },
                placeholder = "Podcast Index geheim",
                modifier = Modifier.weight(1f),
                isSecret = true,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraButton(
                text = "Podcast Index bewaren",
                onClick = {
                    store.savePodcastIndex(key, secret)
                    configured = store.indexConfigured
                    message = if (configured) "De sleutel staat in de Windows Credential Manager." else "Vul zowel de sleutel als het geheim in."
                },
            )
            if (configured) {
                VeyraButton(
                    text = "Wissen",
                    onClick = {
                        store.savePodcastIndex("", "")
                        key = ""
                        secret = ""
                        configured = false
                        message = "De sleutel is gewist."
                    },
                )
            }
        }
        if (message != null) {
            Text(message.orEmpty(), color = VeyraColors.ice, fontSize = 12.sp)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Op dit toestel: ${library.podcasts.size} podcast${if (library.podcasts.size == 1) "" else "s"} · " +
                "${library.progress.size} afleveringen met voortgang · ${library.queue.size} in de wachtrij",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
        Text(
            text = "Abonnementen, voortgang, wachtrij en volgorde staan in podcasts.json. Je kunt ze opzeggen op de " +
                "pagina van elke podcast; dan verdwijnt ook de luistervoortgang van die podcast.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
    }
}
