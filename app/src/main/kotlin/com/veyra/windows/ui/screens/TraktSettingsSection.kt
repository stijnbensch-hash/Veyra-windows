package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.trakt.TraktLinkState
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.launch

/**
 * Instellingen > Trakt (Apple: Trakt-sectie in Instellingen, Google TV: `TraktViewModel`): de eigen
 * Trakt-app (client-id en geheim, gratis aan te maken op trakt.tv/oauth/applications), koppelen met
 * een code op auth.trakt.tv, de keuzen voor het synchroniseren van de kijkgeschiedenis en een knop
 * om nu te synchroniseren.
 */
@Composable
fun TraktSettingsSection(
    controller: TraktController,
    historyStore: WatchHistoryStore,
    onSyncDone: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var clientId by remember { mutableStateOf(controller.store.clientId()) }
    var clientSecret by remember { mutableStateOf(controller.store.clientSecret()) }
    var uploadHistory by remember { mutableStateOf(controller.uploadHistory) }
    var importHistory by remember { mutableStateOf(controller.importHistory) }
    var scrobbleEnabled by remember { mutableStateOf(controller.scrobbleEnabled) }
    val linkState = controller.linkState
    val message = controller.message

    LaunchedEffect(controller.linked) {
        if (controller.linked && !controller.library.loaded) controller.loadLibrary()
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = when {
                controller.linked -> "Gekoppeld met Trakt"
                linkState is TraktLinkState.Waiting -> "Wacht op goedkeuring"
                linkState is TraktLinkState.Unconfigured -> "Trakt is niet ingesteld"
                else -> "Niet gekoppeld"
            },
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Trakt is een vrijwillige koppeling. Maak op trakt.tv/oauth/applications een gratis app " +
                "aan (redirect-uri urn:ietf:wg:oauth:2.0:oob) en vul hier de client-id en het geheim in. " +
                "Die staan in de Windows Credential Manager, niet in trakt.json.",
            color = VeyraColors.secondary,
            fontSize = 12.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraTextField(
                value = clientId,
                onValueChange = { clientId = it.take(200) },
                placeholder = "Client-id",
                modifier = Modifier.weight(1f),
            )
            VeyraTextField(
                value = clientSecret,
                onValueChange = { clientSecret = it.take(200) },
                placeholder = "Client-geheim",
                modifier = Modifier.weight(1f),
                isSecret = true,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraButton(
                text = "Trakt-app bewaren",
                enabled = !controller.busy,
                onClick = {
                    controller.changeMessage(null)
                    controller.saveCredentials(clientId, clientSecret)
                },
            )
            if (!controller.linked) {
                VeyraButton(
                    text = "Koppelen met Trakt",
                    enabled = !controller.busy && controller.configured,
                    onClick = {
                        scope.launch {
                            controller.link()
                            if (controller.linked) {
                                controller.syncOnStart(historyStore)
                                onSyncDone()
                            }
                        }
                    },
                )
            }
        }
        if (linkState is TraktLinkState.Waiting) {
            val code = linkState.code
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Open ${code.activationUrl} en voer deze code in: ${code.userCode}",
                    color = VeyraColors.ice,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "De code verloopt over ${code.expiresIn / 60} minuten. Veyra controleert elke ${code.interval} seconden of hij is goedgekeurd.",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
                VeyraChip(text = "Annuleren", onClick = { controller.cancelLink() })
            }
        }
        if (controller.linked) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                VeyraChip(
                    text = if (uploadHistory) "' Kijkgeschiedenis uploaden" else "Kijkgeschiedenis uploaden",
                    selected = uploadHistory,
                    onClick = {
                        uploadHistory = !uploadHistory
                        controller.setUploadHistory(uploadHistory)
                    },
                )
                VeyraChip(
                    text = if (importHistory) "' Kijkgeschiedenis importeren" else "Kijkgeschiedenis importeren",
                    selected = importHistory,
                    onClick = {
                        importHistory = !importHistory
                        controller.setImportHistory(importHistory)
                    },
                )
                VeyraChip(
                    text = if (scrobbleEnabled) "Kijkvoortgang tijdens afspelen doorgeven: aan" else "Kijkvoortgang tijdens afspelen doorgeven: uit",
                    selected = scrobbleEnabled,
                    onClick = {
                        scrobbleEnabled = !scrobbleEnabled
                        controller.setScrobbleEnabled(scrobbleEnabled)
                    },
                )
            }
            val pending = controller.pendingOutbox
            if (pending > 0) {
                Text(
                    text = if (pending == 1) {
                        "1 kijkgebeurtenis wacht nog op Trakt en wordt vanzelf verstuurd."
                    } else {
                        "$pending kijkgebeurtenissen wachten nog op Trakt en worden vanzelf verstuurd."
                    },
                    color = VeyraColors.amber,
                    fontSize = 12.sp,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                VeyraButton(
                    text = if (controller.busy) "Bezig &" else "Nu synchroniseren",
                    enabled = !controller.busy,
                    onClick = {
                        scope.launch {
                            val summary = controller.syncHistory(historyStore)
                            if (summary.failure == null) {
                                controller.changeMessage("Gesynchroniseerd: ${summary.uploaded} geupload, ${summary.imported} geimporteerd.")
                            }
                            onSyncDone()
                        }
                    },
                )
                VeyraButton(
                    text = "Verbinding verbreken",
                    enabled = !controller.busy,
                    onClick = { scope.launch { controller.disconnect() } },
                )
            }
        }
        if (!message.isNullOrBlank()) {
            Text(text = message, color = VeyraColors.secondary, fontSize = 12.sp)
        }
        Spacer(Modifier.height(2.dp))
    }
}
