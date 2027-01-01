package com.veyra.windows.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * De pop-up als er al een verbinding met een IPTV-aanbieder loopt (Apple: `VeyraProviderBusy`). Een tweede verbinding gaat nooit
 * open; dat regelt `ProviderLine`. Hier krijgt de kijker te zien waarom.
 */
object ProviderBusy {
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun show(message: String) {
        _message.value = message
    }

    /** Zoveel tegelijk laat deze aanbieder toe, en die plaatsen zijn in Multiview al bezet. */
    fun showFull(limit: Int) = show(
        if (limit == 1) {
            "Deze IPTV-aanbieder laat maar één verbinding tegelijk toe, en die is al bezig. Kies een zender van een andere aanbieder, of sluit eerst het andere vak."
        } else {
            "Deze IPTV-aanbieder laat $limit verbindingen tegelijk toe, en die zijn al bezig. Kies een zender van een andere aanbieder, of sluit eerst een ander vak."
        },
    )

    fun dismiss() {
        _message.value = null
    }
}

@Composable
fun ProviderBusyDialog() {
    val message by ProviderBusy.message.collectAsState()
    val text = message ?: return
    Dialog(onDismissRequest = ProviderBusy::dismiss) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).veyraCard(radius = 20.dp).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Er is al een verbinding bezig", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(text, color = VeyraColors.secondary, fontSize = 14.sp, textAlign = TextAlign.Center)
            VeyraButton(text = "OK", onClick = ProviderBusy::dismiss)
        }
    }
}
