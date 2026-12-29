package com.veyra.windows.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.privacy.PrivacyUnlockResult
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard

/** De smalle balk boven de inhoud zolang privé-inhoud verborgen is. */
@Composable
fun PrivacyBanner(gate: PrivacyGate, onUnlock: () -> Unit) {
    if (!gate.isLocked) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(VeyraColors.cyan.copy(alpha = 0.10f))
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (gate.hasPIN) "Privé-inhoud is verborgen." else "Privé-inhoud is verborgen. Stel een pincode in om te ontgrendelen.",
            color = VeyraColors.ice,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
        )
        VeyraButton(
            text = if (gate.hasPIN) "Ontgrendelen" else "Naar Privé-instellingen",
            onClick = onUnlock,
        )
    }
}

/** Het ontgrendelvenster: pincode invoeren, fout melden en bij te veel pogingen de wachttijd tonen. */
@Composable
fun PrivacyUnlockDialog(gate: PrivacyGate, onClose: () -> Unit, onOpenSettings: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .clip(RoundedCornerShape(18.dp))
                .veyraCard(radius = 18.dp)
                .padding(22.dp),
        ) {
            Text("Vergrendeld", style = MaterialTheme.typography.h4, color = Color.White)
            Spacer(Modifier.height(6.dp))
            if (!gate.hasPIN) {
                Text(
                    text = "Er zijn nog privé-markeringen, maar er is geen pincode ingesteld. Stel er een in bij Instellingen > Privé, of zet alles terug.",
                    color = VeyraColors.secondary,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    VeyraButton(text = "Naar Instellingen", onClick = onOpenSettings)
                    VeyraButton(text = "Annuleren", onClick = onClose)
                }
                return@Column
            }
            Text(
                text = "Voer je pincode in om privé-inhoud te zien. De ontgrendeling geldt tot je Veyra sluit.",
                color = VeyraColors.secondary,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(12.dp))
            VeyraTextField(
                value = pin,
                onValueChange = { pin = it.filter(Char::isDigit).take(8); message = null },
                placeholder = "Pincode",
                modifier = Modifier.fillMaxWidth(),
                isSecret = true,
                revealable = false,
            )
            message?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = VeyraColors.red, fontSize = 12.sp)
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VeyraButton(
                    text = "Ontgrendelen",
                    enabled = pin.isNotEmpty(),
                    onClick = {
                        when (val result = gate.unlock(pin)) {
                            PrivacyUnlockResult.Success -> onClose()
                            PrivacyUnlockResult.Wrong -> {
                                message = "Onjuiste pincode."
                                pin = ""
                            }
                            is PrivacyUnlockResult.TooManyAttempts -> {
                                message = "Te veel pogingen. Probeer het over ${result.seconds} seconden opnieuw."
                                pin = ""
                            }
                        }
                    },
                )
                VeyraButton(text = "Annuleren", onClick = onClose)
            }
        }
    }
}
