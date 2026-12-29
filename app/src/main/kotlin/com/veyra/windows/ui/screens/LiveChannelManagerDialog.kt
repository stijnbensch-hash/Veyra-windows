package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraTextField
import java.util.Locale

/**
 * Zenders verbergen en weer tonen (Apple: `IPTVLiveManagementView` / `IPTVProviderManagementView`
 * met `hiddenLiveChannelIDs`; de losse zenderkeuze is de Windows-vorm, omdat de app op een pc met
 * muis en toetsenbord werkt). Alleen de zenders die de gebruiker in de gids ziet doen mee; een
 * verborgen categorie verbergt haar zenders al via de categorieknop.
 */
@Composable
fun LiveChannelManagerDialog(
    store: IptvStore,
    channels: List<IptvChannel>,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var onlyHidden by remember { mutableStateOf(false) }
    var editingNameId by remember { mutableStateOf<String?>(null) }
    var editingLogoId by remember { mutableStateOf<String?>(null) }
    var nameDraft by remember { mutableStateOf("") }
    var logoDraft by remember { mutableStateOf("") }
    val hiddenIds = store.state.hiddenChannelIds.toSet()
    val hiddenCategories = store.state.hiddenCategories.toSet()
    val available = remember(channels, hiddenCategories) {
        channels.filter { channel ->
            val category = channel.categoryId?.let { "${channel.providerId}:$it" }
                ?: channel.group?.let { "${channel.providerId}:$it" }
            category == null || category !in hiddenCategories
        }
    }
    val shown = remember(available, hiddenIds, query, onlyHidden) {
        val needle = query.trim().lowercase(Locale.ROOT)
        available.asSequence()
            .filter { !onlyHidden || it.id in hiddenIds }
            .filter { channel ->
                needle.isEmpty() ||
                    channel.name.lowercase(Locale.ROOT).contains(needle) ||
                    (channel.group?.lowercase(Locale.ROOT)?.contains(needle) == true)
            }
            .take(MAX_ROWS)
            .toList()
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .veyraCard(radius = 20.dp)
                .padding(22.dp),
        ) {
            Text("Zenders beheren", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Verberg een zender uit de gids, de kanalenlijst en de tv-gids op Home, of geef hem een eigen naam of logo. Alles is hier terug te zetten.",
                style = MaterialTheme.typography.body2,
                color = VeyraColors.secondary,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                VeyraChip(
                    text = "Alle zenders",
                    selected = !onlyHidden,
                    onClick = { onlyHidden = false },
                )
                VeyraChip(
                    text = "Verborgen (${hiddenIds.size})",
                    selected = onlyHidden,
                    onClick = { onlyHidden = true },
                )
            }
            Spacer(Modifier.height(10.dp))
            VeyraTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Zoek een zender of groep",
                modifier = Modifier.fillMaxWidth(),
            )
            editingNameId?.let { id -> channels.firstOrNull { it.id == id } }?.let { channel ->
                Spacer(Modifier.height(10.dp))
                OverrideEditor(
                    title = "Eigen naam voor ${channel.name}",
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    placeholder = "Naam, bijvoorbeeld NPO 1",
                    onSave = {
                        store.setChannelName(channel.id, nameDraft)
                        editingNameId = null
                    },
                    canReset = store.state.channelNames.containsKey(channel.id),
                    onReset = {
                        store.clearChannelName(channel.id)
                        editingNameId = null
                    },
                    onCancel = { editingNameId = null },
                )
            }
            editingLogoId?.let { id -> channels.firstOrNull { it.id == id } }?.let { channel ->
                Spacer(Modifier.height(10.dp))
                OverrideEditor(
                    title = "Eigen logo voor ${channel.name}",
                    value = logoDraft,
                    onValueChange = { logoDraft = it },
                    placeholder = "Adres van een logo (https://…)",
                    onSave = {
                        store.setChannelLogo(channel.id, logoDraft)
                        editingLogoId = null
                    },
                    canReset = store.state.channelLogos.containsKey(channel.id),
                    onReset = {
                        store.clearChannelLogo(channel.id)
                        editingLogoId = null
                    },
                    onCancel = { editingLogoId = null },
                )
            }
            Spacer(Modifier.height(10.dp))
            if (shown.isEmpty()) {
                Text(
                    text = if (onlyHidden) "Er zijn geen verborgen zenders." else "Geen zender gevonden.",
                    color = VeyraColors.secondary,
                    fontSize = 13.sp,
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    shown.forEach { channel ->
                        val hidden = channel.id in hiddenIds
                        ChannelManagerRow(
                            channel = channel,
                            hidden = hidden,
                            editingName = editingNameId == channel.id,
                            editingLogo = editingLogoId == channel.id,
                            onEditName = {
                                editingLogoId = null
                                editingNameId = if (editingNameId == channel.id) null else channel.id
                                nameDraft = store.state.channelNames[channel.id] ?: channel.name
                            },
                            onEditLogo = {
                                editingNameId = null
                                editingLogoId = if (editingLogoId == channel.id) null else channel.id
                                logoDraft = store.state.channelLogos[channel.id].orEmpty()
                            },
                            onToggle = { store.setChannelHidden(channel.id, !hidden) },
                        )
                    }
                }
                if (available.count { it.id !in hiddenIds } > MAX_ROWS && query.isBlank() && !onlyHidden) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "De eerste $MAX_ROWS zenders staan hier. Typ om een andere zender te vinden.",
                        color = VeyraColors.faint,
                        fontSize = 11.sp,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VeyraButton(text = "Sluiten", prominent = false, onClick = onDismiss)
            }
        }
    }
}

@Composable
private fun OverrideEditor(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSave: () -> Unit,
    canReset: Boolean,
    onReset: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        VeyraTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraButton(text = "Bewaren", onClick = onSave)
            if (canReset) {
                VeyraButton(text = "Standaard", prominent = false, onClick = onReset)
            }
            VeyraButton(text = "Annuleren", prominent = false, onClick = onCancel)
        }
    }
}

@Composable
private fun ChannelManagerRow(
    channel: IptvChannel,
    hidden: Boolean,
    editingName: Boolean,
    editingLogo: Boolean,
    onEditName: () -> Unit,
    onEditLogo: () -> Unit,
    onToggle: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (hovered) Color.White.copy(alpha = 0.06f) else Color.Transparent)
            .hoverable(interaction)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = channel.name,
                color = if (hidden) VeyraColors.faint else Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = listOfNotNull(channel.group?.takeIf { it.isNotBlank() }, channel.providerName.takeIf { it.isNotBlank() })
                .joinToString(" · ")
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    color = VeyraColors.faint,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraChip(text = "Naam", selected = editingName, onClick = onEditName)
            VeyraChip(text = "Logo", selected = editingLogo, onClick = onEditLogo)
            VeyraChip(
                text = if (hidden) "Tonen" else "Verbergen",
                selected = hidden,
                onClick = onToggle,
            )
        }
    }
}

private const val MAX_ROWS = 80
