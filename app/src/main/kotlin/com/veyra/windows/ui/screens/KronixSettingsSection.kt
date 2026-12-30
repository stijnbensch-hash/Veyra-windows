package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.kronix.KronixConfiguration
import com.veyra.windows.data.kronix.KronixController
import com.veyra.windows.data.kronix.KronixDeviceCode
import com.veyra.windows.data.settings.VeyraClock
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun openExternal(url: String) {
    runCatching {
        if (java.awt.Desktop.isDesktopSupported()) {
            val desktop = java.awt.Desktop.getDesktop()
            if (desktop.isSupported(java.awt.Desktop.Action.BROWSE)) desktop.browse(java.net.URI(url))
        }
    }
}

/**
 * Instellingen > Kronix (Apple: `KronixView`, Google TV: `KronixScreen`): koppelen met een code op je
 * telefoon of computer, de stand van de synchronisatie en de verbinding verbreken. De tokens staan in de
 * Windows Credential Manager en gaan nooit mee in een back-up of logregel.
 */
@Composable
fun KronixSettingsSection(controller: KronixController, measurementSharing: Boolean = false) {
    val scope = rememberCoroutineScope()
    val linked = controller.linked
    val pending = controller.pendingOutbox
    val code = controller.code
    var confirmDisconnect by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = when {
                linked -> "Gekoppeld met Kronix"
                code != null -> "Wacht op goedkeuring"
                controller.configured -> "Niet gekoppeld"
                else -> "Kronix is niet ingesteld"
            },
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Kronix houdt je kijkgeschiedenis, hervatpunten, favorieten, kijklijst en cijfers gelijk " +
                "over je telefoon, tablet, tv en deze pc. Koppelen is vrijwillig; zonder koppeling werkt " +
                "Veyra hetzelfde en blijft alles lokaal.",
            color = VeyraColors.secondary,
            fontSize = 12.sp,
        )
        when {
            !controller.configured -> {
                Text(
                    text = "Deze bouw van Veyra heeft geen Kronix-client-id. Koppelen kan pas als Kronix in de " +
                        "bouw is ingesteld (KronixBuildConfig).",
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                )
            }
            code != null -> {
                KronixCodeCard(code, onCancel = { controller.cancelLink() })
            }
            !linked -> {
                Text(
                    text = "Open de Kronix-koppelpagina op je telefoon of computer en voer de code in die " +
                        "hier straks verschijnt. Daarna vraagt Veyra een koppelcode aan.",
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                )
                // Koppelen is ook het moment waarop dit toestel zich aanmeldt om metingen te delen; dat hoort hier te staan.
                if (measurementSharing) {
                    Text(
                        text = "Na het koppelen deelt Veyra ook hoe snel zoeken en afspelen gaan en wat er misging. Nooit een titel, " +
                            "bron of adres. Uitzetten kan bij Instellingen, Data, bij Metingen delen met Veyra.",
                        color = VeyraColors.faint,
                        fontSize = 12.sp,
                    )
                }
                VeyraButton(
                    text = if (controller.busy) "Code aanvragen…" else "Koppel met Kronix",
                    enabled = !controller.busy,
                    onClick = { scope.launch { controller.link() } },
                )
                KronixLink(
                    text = "Nog geen account? Maak er een aan op Kronix",
                    onClick = { openExternal(KronixConfiguration.baseURL) },
                )
            }
            else -> {
                controller.profileName?.let { name ->
                    Text(
                        text = "Verbonden als: $name",
                        color = VeyraColors.secondary,
                        fontSize = 12.sp,
                    )
                }
                controller.lastSync?.let { at ->
                    val nl = Locale.forLanguageTag("nl-NL")
                    val stamp = java.time.Instant.ofEpochMilli(at)
                        .atZone(java.time.ZoneId.systemDefault())
                        .format(java.time.format.DateTimeFormatter.ofPattern("d MMM ${VeyraClock.pattern(nl)}", nl))
                    Text(
                        text = "Laatst gesynchroniseerd: $stamp",
                        color = VeyraColors.faint,
                        fontSize = 12.sp,
                    )
                }
                if (pending > 0) {
                    Text(
                        text = if (pending == 1) {
                            "1 wijziging wacht nog op Kronix en wordt vanzelf verstuurd."
                        } else {
                            "$pending wijzigingen wachten nog op Kronix en worden vanzelf verstuurd."
                        },
                        color = VeyraColors.amber,
                        fontSize = 12.sp,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VeyraButton(
                        text = if (controller.syncing) "Synchroniseren…" else "Nu synchroniseren",
                        enabled = !controller.syncing,
                        onClick = { scope.launch { controller.sync(full = true) } },
                    )
                    VeyraButton(
                        text = "Ontkoppelen",
                        enabled = !controller.busy,
                        destructive = true,
                        onClick = { confirmDisconnect = true },
                    )
                }
                Text(
                    text = "Veyra stuurt kijkgebeurtenissen (titel, seizoen, aflevering, percentage en tijd), " +
                        "favorieten, kijklijst en cijfers. Nooit een streamadres, wachtwoord of mediaservertoken. " +
                        "Wijzigingen van andere toestellen verschijnen binnen enkele seconden via de live feed. " +
                        "Ontkoppelen wist de tokens bij Kronix en in de Windows Credential Manager; de " +
                        "geschiedenis en lijsten op deze pc blijven staan, en op Kronix blijven ze ook bestaan.",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
                controller.social?.let { social ->
                    if (social.needsRelink) {
                        Text(
                            text = "Om aanbevelingen en gedeelde lijsten te zien moet je Kronix eenmalig opnieuw " +
                                "koppelen: verbreek de verbinding en koppel opnieuw, zodat Veyra het recht " +
                                "'delen' krijgt.",
                            color = VeyraColors.amber,
                            fontSize = 12.sp,
                        )
                    } else {
                        Text(
                            text = "Delen met vrienden (aanbevelingen, activiteit, gedeelde lijsten en Taste Match) " +
                                "staat onder Sociaal in de zijbalk.",
                            color = VeyraColors.secondary,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
        if (controller.configured) {
            Spacer(Modifier.height(2.dp))
            KronixLink(
                text = "Kronix-account verwijderen",
                destructive = true,
                onClick = { openExternal(KronixConfiguration.accountDeletionURL) },
            )
            Text(
                text = "Opent de Kronix-website. Kies daar onder Gegevens en account “Account verwijderen”: je " +
                    "account en alles wat Kronix van je bewaart worden gewist. Alleen ontkoppelen verwijdert " +
                    "niets bij Kronix.",
                color = VeyraColors.faint,
                fontSize = 12.sp,
            )
        }
        controller.message?.takeIf { it.isNotBlank() }?.let { text ->
            Text(text, color = VeyraColors.secondary, fontSize = 12.sp)
        }
        Spacer(Modifier.height(2.dp))
    }

    if (confirmDisconnect) {
        KronixDisconnectDialog(
            onConfirm = {
                confirmDisconnect = false
                scope.launch { controller.disconnect() }
            },
            onCancel = { confirmDisconnect = false },
        )
    }
}

@Composable
private fun KronixLink(text: String, destructive: Boolean = false, onClick: () -> Unit) {
    Text(
        text = text,
        color = if (destructive) VeyraColors.red else VeyraColors.cyan,
        fontSize = 12.sp,
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun KronixDisconnectDialog(onConfirm: () -> Unit, onCancel: () -> Unit) {
    Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(VeyraFrame.panelFill)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Kronix ontkoppelen?",
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "De koppeling wordt van dit toestel verwijderd. Je kijkgeschiedenis blijft bij Kronix staan; " +
                    "dit toestel gebruikt daarna weer zijn eigen lokale geschiedenis. In Kronix kun je de app " +
                    "onder Apps ook zelf intrekken.",
                color = VeyraColors.secondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraButton(
                    text = "Ontkoppelen",
                    onClick = onConfirm,
                    destructive = true,
                )
                VeyraButton(
                    text = "Annuleren",
                    onClick = onCancel,
                )
            }
        }
    }
}

@Composable
private fun KronixCodeCard(code: KronixDeviceCode, onCancel: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Open ${code.address()} en voer deze code in:",
            color = VeyraColors.secondary,
            fontSize = 13.sp,
        )
        Text(
            text = code.userCode,
            color = VeyraColors.ice,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 6.sp,
        )
        Text(
            text = code.addressWithCode(),
            color = VeyraColors.cyan,
            fontSize = 12.sp,
            modifier = Modifier.clickable { openExternal(code.addressWithCode()) },
        )
        Text(
            text = "Open de koppelpagina in de browser",
            color = VeyraColors.cyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable { openExternal(code.addressWithCode()) },
        )
        Text(
            text = "Wachten op jouw toestemming… De code verloopt over ${(code.expiresIn / 60).coerceAtLeast(1)} minuten. " +
                "Veyra controleert elke ${code.interval.coerceAtLeast(2)} seconden of hij is goedgekeurd.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
        VeyraChip(text = "Annuleren", onClick = onCancel)
    }
}
