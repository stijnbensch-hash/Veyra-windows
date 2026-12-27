package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.kronix.KronixSocialController
import com.veyra.windows.data.kronix.KronixSocialRule
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.launch

/**
 * "Delen" op de titelpagina (Apple: `KronixShareTitleSheet`): een titel aanbevelen aan een vriend of
 * toevoegen aan een gedeelde lijst waar je aan mag meewerken. Eerst de regels voor delen, dan pas
 * de namen van je vrienden.
 */
@Composable
fun KronixShareDialog(
    item: CatalogItem,
    controller: KronixSocialController,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val contentID = KronixSocialRule.contentIDFor(item)
    var rulesAccepted by remember { mutableStateOf(controller.rulesAccepted()) }
    var note by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var sentTo by remember { mutableStateOf(setOf<String>()) }
    var addedTo by remember { mutableStateOf(setOf<String>()) }

    LaunchedEffect(Unit) { controller.refresh() }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(VeyraFrame.panelFill)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                .padding(22.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(item.title, style = MaterialTheme.typography.h4, color = Color.White)
            when {
                controller.needsRelink -> ShareHint(
                    "Koppel Kronix opnieuw om te kunnen delen: ontkoppel in de Kronix-instellingen en koppel opnieuw.",
                )
                controller.loaded && !controller.isEnabled -> ShareHint(
                    "Zet in Kronix eerst je sociale profiel aan (onder Sociaal) om te delen met vrienden.",
                )
                controller.errorMessage != null -> ShareHint(controller.errorMessage!!)
            }
            message?.let { ShareHint(it) }

            if (contentID == null) {
                ShareHint("Deze titel heeft geen TMDB-id en kan niet met Kronix gedeeld worden.")
            } else if (!rulesAccepted) {
                Text("Regels voor delen", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(KronixSocialRule.SHARING_RULES, color = VeyraColors.secondary, fontSize = 13.sp)
                VeyraButton("Ik ga akkoord", onClick = {
                    controller.acceptRules()
                    rulesAccepted = true
                })
            } else {
                VeyraTextField(
                    value = note,
                    onValueChange = { note = it.take(280) },
                    placeholder = "Bericht (optioneel)",
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Delen met een vriend", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                if (controller.friends.isEmpty()) {
                    ShareHint(
                        "Vrienden voeg je toe bij Sociaal in Kronix (via je Kronix-account). Zodra iemand " +
                            "erbij staat, kies je hier de naam.",
                    )
                } else {
                    controller.friends.forEach { friend ->
                        SharePickRow(
                            title = friend.displayName,
                            subtitle = null,
                            checked = friend.handle in sentTo,
                            onClick = {
                                scope.launch {
                                    val error = controller.recommend(contentID, friend, note)
                                    if (error != null) {
                                        message = error
                                    } else {
                                        message = null
                                        sentTo = sentTo + friend.handle
                                    }
                                }
                            },
                        )
                    }
                    Text(
                        "De titel gaat als aanbeveling naar de gekozen vriend; die ziet hem bij Aanbevelingen in Kronix.",
                        color = VeyraColors.faint,
                        fontSize = 12.sp,
                    )
                }
                val editable = controller.editableShares
                if (editable.isNotEmpty()) {
                    Text("Toevoegen aan gedeelde lijst", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    editable.forEach { share ->
                        SharePickRow(
                            title = KronixSocialRule.displayTitle(share.name, share.key),
                            subtitle = "van ${share.owner.displayName}",
                            checked = share.id in addedTo,
                            onClick = {
                                scope.launch {
                                    val error = controller.addEntry(share, contentID)
                                    if (error != null) {
                                        message = error
                                    } else {
                                        message = null
                                        addedTo = addedTo + share.id
                                    }
                                }
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VeyraButton("Sluiten", onClick = onDismiss)
            }
        }
    }
}

@Composable
private fun ShareHint(text: String) {
    Text(text, color = VeyraColors.secondary, fontSize = 13.sp)
}

@Composable
private fun SharePickRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.055f))
            .border(1.dp, VeyraFrame.resting, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = VeyraColors.secondary, fontSize = 12.sp)
            }
        }
        if (checked) Text("✓", color = VeyraColors.cyan, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}
