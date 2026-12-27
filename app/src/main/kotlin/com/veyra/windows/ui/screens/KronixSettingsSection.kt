package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.kronix.KronixController
import com.veyra.windows.data.kronix.KronixDeviceCode
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Instellingen > Kronix (Apple: `KronixView`, Google TV: `KronixScreen`): koppelen met een code op je
 * telefoon of computer, de stand van de synchronisatie en verbinding verbreken. De tokens staan in de
 * Windows Credential Manager en gaan nooit mee in een back-up of logregel.
 */
@Composable
fun KronixSettingsSection(controller: KronixController) {
    val scope = rememberCoroutineScope()
    val linked = controller.linked
    val pending = controller.pendingOutbox
    val code = controller.code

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
                VeyraButton(
                    text = if (controller.busy) "Code aanvragen…" else "Koppel met Kronix",
                    enabled = !controller.busy,
                    onClick = { scope.launch { controller.link() } },
                )
            }
            else -> {
                controller.profileName?.let { name ->
                    Text(
                        text = "Profiel: $name",
                        color = VeyraColors.secondary,
                        fontSize = 12.sp,
                    )
                }
                controller.lastSync?.let { at ->
                    Text(
                        text = "Laatst gesynchroniseerd: ${SimpleDateFormat("d MMM HH:mm", Locale.forLanguageTag("nl-NL")).format(Date(at))}",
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
                        text = "Verbinding verbreken",
                        enabled = !controller.busy,
                        onClick = { scope.launch { controller.disconnect() } },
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
        controller.message?.takeIf { it.isNotBlank() }?.let { text ->
            Text(text, color = VeyraColors.secondary, fontSize = 12.sp)
        }
        Spacer(Modifier.height(2.dp))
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
