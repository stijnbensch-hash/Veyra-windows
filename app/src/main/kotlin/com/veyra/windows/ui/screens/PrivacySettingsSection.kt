package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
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
import com.veyra.windows.data.iptv.IptvProvider
import com.veyra.windows.data.iptv.IptvRepository
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.privacy.PrivacyItemKind
import com.veyra.windows.data.privacy.PrivacyUnlockResult
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface CategoryLoad {
    object Idle : CategoryLoad
    object Loading : CategoryLoad
    data class Ready(val providerId: String, val entries: List<CategoryEntry>) : CategoryLoad
    data class Failed(val message: String) : CategoryLoad
}

private data class CategoryEntry(val key: String, val name: String)

/**
 * Instellingen > Privé (Apple: `VeyraPrivacySettingsView`): pincode instellen of ontgrendelen, en
 * mediaservers, IPTV-providers, IPTV-categorieën, collecties en titels als privé markeren. Alles
 * blijft op deze pc; de pincode staat als hash met zout in de Credential Manager.
 */
@Composable
fun PrivacySettingsSection(
    gate: PrivacyGate,
    accounts: List<MediaServerAccount>,
    iptvProviders: List<IptvProvider>,
    iptvRepository: IptvRepository,
    collectionsStore: CollectionsStore,
    personalVersion: Int,
) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var pinRepeat by remember { mutableStateOf("") }
    var unlockPin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var categories by remember { mutableStateOf<CategoryLoad>(CategoryLoad.Idle) }
    var revision by remember { mutableStateOf(0) }

    val collections = remember(personalVersion, revision) { collectionsStore.all() }
    val titles = remember(revision) { gate.markedTitles() }
    val hasPIN = gate.hasPIN
    val unlocked = gate.unlocked
    val isLocked = gate.isLocked

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
    ) {
        Text("Privé", style = MaterialTheme.typography.h4, color = Color.White)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Verberg wat niet voor huisgenoten bedoeld is. Privé-inhoud blijft weg uit Home, zoeken, Veyra Now, bibliotheek en Live tv zolang Veyra vergrendeld is. De ontgrendeling geldt tot je de app sluit; naar de achtergrond gaan vergrendelt niet.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )

        when {
            !hasPIN -> {
                Label("Pincode instellen")
                Text(
                    text = "Met een pincode kun je bronnen, categorieën, collecties en titels als privé markeren. De pincode staat als hash met zout in de Credential Manager.",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                VeyraTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(8); message = null },
                    placeholder = "Nieuwe pincode (4 tot 8 cijfers)",
                    modifier = Modifier.fillMaxWidth(),
                    isSecret = true,
                    revealable = false,
                )
                Spacer(Modifier.height(8.dp))
                VeyraTextField(
                    value = pinRepeat,
                    onValueChange = { pinRepeat = it.filter(Char::isDigit).take(8); message = null },
                    placeholder = "Herhaal pincode",
                    modifier = Modifier.fillMaxWidth(),
                    isSecret = true,
                    revealable = false,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    VeyraButton(
                        text = "Pincode instellen",
                        onClick = {
                            when {
                                !pin.matches(Regex("\\d{4,8}")) -> message = "Gebruik 4 tot 8 cijfers." to false
                                pin != pinRepeat -> message = "De pincodes komen niet overeen." to false
                                gate.setPIN(pin) -> {
                                    pin = ""
                                    pinRepeat = ""
                                    message = "Pincode ingesteld." to true
                                    revision += 1
                                }
                                else -> message = "De pincode kon niet worden bewaard." to false
                            }
                        },
                    )
                }
                if (isLocked) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Er staan nog privé-markeringen verborgen. Stel een pincode in om ze te ontgrendelen, of zet alles terug.",
                        color = VeyraColors.amber,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    ResetControl(confirmReset, { confirmReset = it }) {
                        gate.resetEverything()
                        confirmReset = false
                        revision += 1
                        message = null
                    }
                }
            }

            !unlocked -> {
                Label("Vergrendeld")
                Text(
                    text = "Privé-inhoud is verborgen. Na het ontgrendelen blijft Veyra open tot je de app sluit.",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                VeyraTextField(
                    value = unlockPin,
                    onValueChange = { unlockPin = it.filter(Char::isDigit).take(8); message = null },
                    placeholder = "Pincode",
                    modifier = Modifier.fillMaxWidth(),
                    isSecret = true,
                    revealable = false,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    VeyraButton(
                        text = "Ontgrendelen",
                        onClick = {
                            when (val result = gate.unlock(unlockPin)) {
                                PrivacyUnlockResult.Success -> {
                                    unlockPin = ""
                                    message = null
                                    revision += 1
                                }
                                PrivacyUnlockResult.Wrong -> message = "Onjuiste pincode." to false
                                is PrivacyUnlockResult.TooManyAttempts ->
                                    message = "Te veel pogingen. Probeer het over ${result.seconds} seconden opnieuw." to false
                            }
                            unlockPin = ""
                        },
                    )
                }
                Spacer(Modifier.height(14.dp))
                ResetControl(confirmReset, { confirmReset = it }) {
                    gate.resetEverything()
                    confirmReset = false
                    revision += 1
                    message = null
                }
            }

            else -> {
                Label("Ontgrendeld")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    VeyraButton(
                        text = "Nu vergrendelen",
                        onClick = {
                            gate.lockNow()
                            revision += 1
                            message = null
                        },
                    )
                }
                Text(
                    text = "Veyra vergrendelt zichzelf als je de app sluit; naar de achtergrond gaan vergrendelt niet.",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )

                if (accounts.isNotEmpty()) {
                    Label("Mediaservers")
                    Text(
                        text = "Een privé-server is helemaal verborgen: bibliotheek, bronnen en zoeken.",
                        color = VeyraColors.faint,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        accounts.forEach { account ->
                            VeyraChip(
                                text = account.name,
                                selected = gate.isServerMarked(account.id),
                                onClick = {
                                    gate.setServer(account.id, !gate.isServerMarked(account.id))
                                    revision += 1
                                },
                            )
                        }
                    }
                }

                if (iptvProviders.isNotEmpty()) {
                    Label("IPTV-providers")
                    Text(
                        text = "Markeer een hele provider als privé, of kies hieronder alleen bepaalde categorieën.",
                        color = VeyraColors.faint,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        iptvProviders.forEach { provider ->
                            VeyraChip(
                                text = provider.displayName,
                                selected = gate.isProviderMarked(provider.id),
                                onClick = {
                                    gate.setProvider(provider.id, !gate.isProviderMarked(provider.id))
                                    revision += 1
                                },
                            )
                            VeyraChip(
                                text = "Categorieën van ${provider.displayName}",
                                selected = (categories as? CategoryLoad.Ready)?.providerId == provider.id,
                                onClick = {
                                    categories = CategoryLoad.Loading
                                    scope.launch {
                                        categories = try {
                                            val channels = withContext(Dispatchers.IO) { iptvRepository.channels(provider) }
                                            val entries = channels.mapNotNull { channel ->
                                                val key = channel.categoryId ?: channel.group ?: return@mapNotNull null
                                                if (key.isBlank()) return@mapNotNull null
                                                CategoryEntry(key, channel.group?.takeIf { it.isNotBlank() } ?: key)
                                            }.distinctBy { it.key }.sortedBy { it.name.lowercase() }
                                            CategoryLoad.Ready(provider.id, entries)
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            CategoryLoad.Failed(failure.message ?: "De categorieën konden niet worden geladen.")
                                        }
                                    }
                                },
                            )
                        }
                    }
                    when (val loaded = categories) {
                        CategoryLoad.Idle -> Unit
                        CategoryLoad.Loading -> {
                            Spacer(Modifier.height(8.dp))
                            Text("Categorieën laden…", color = VeyraColors.secondary, fontSize = 12.sp)
                        }
                        is CategoryLoad.Failed -> {
                            Spacer(Modifier.height(8.dp))
                            Text(loaded.message, color = VeyraColors.red, fontSize = 12.sp)
                        }
                        is CategoryLoad.Ready -> {
                            Spacer(Modifier.height(8.dp))
                            if (loaded.entries.isEmpty()) {
                                Text("Deze provider heeft geen categorieën teruggegeven.", color = VeyraColors.faint, fontSize = 12.sp)
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    loaded.entries.chunked(4).forEach { row ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            row.forEach { entry ->
                                                VeyraChip(
                                                    text = entry.name,
                                                    selected = gate.isItemMarked(loaded.providerId, PrivacyItemKind.LiveCategory, entry.key),
                                                    onClick = {
                                                        val marked = gate.isItemMarked(loaded.providerId, PrivacyItemKind.LiveCategory, entry.key)
                                                        gate.setItem(loaded.providerId, PrivacyItemKind.LiveCategory, entry.key, !marked)
                                                        revision += 1
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (collections.isNotEmpty()) {
                    Label("Collecties")
                    Text(
                        text = "Een privé-collectie is verborgen in de lijst en op Home zolang Veyra vergrendeld is.",
                        color = VeyraColors.faint,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        collections.forEach { collection ->
                            VeyraChip(
                                text = collection.name,
                                selected = gate.isCollectionMarked(collection.id),
                                onClick = {
                                    gate.setCollection(collection.id, !gate.isCollectionMarked(collection.id))
                                    revision += 1
                                },
                            )
                        }
                    }
                }

                Label("Privé-titels")
                Text(
                    text = "Open een film of serie en kies \"Maak privé\" om hem hier toe te voegen. Een verborgen titel verschijnt niet in zoeken, lijsten of Veyra Now.",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(8.dp))
                if (titles.isEmpty()) {
                    Text("Er zijn nog geen privé-titels.", color = VeyraColors.faint, fontSize = 12.sp)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        titles.forEach { entry ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(entry.title, color = Color.White, fontSize = 13.sp)
                                VeyraChip(
                                    text = "Niet meer privé",
                                    onClick = {
                                        gate.setTitle(entry.title, false)
                                        revision += 1
                                    },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    VeyraButton(
                        text = "Pincode verwijderen",
                        onClick = {
                            gate.removePIN()
                            revision += 1
                            message = null
                        },
                    )
                }
                Text(
                    text = "Na het verwijderen van de pincode blijft privé-inhoud verborgen tot je een nieuwe pincode instelt of \"Pincode vergeten\" kiest.",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
            }
        }

        message?.let { (text, ok) ->
            Spacer(Modifier.height(10.dp))
            Text(text, color = if (ok) VeyraColors.green else VeyraColors.red, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Label(text: String) {
    Spacer(Modifier.height(16.dp))
    Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun ResetControl(confirmReset: Boolean, onConfirmChange: (Boolean) -> Unit, onReset: () -> Unit) {
    if (!confirmReset) {
        VeyraButton(text = "Pincode vergeten", onClick = { onConfirmChange(true) })
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Zet de pincode en alle markeringen terug. Je bronnen zelf blijven bestaan.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
    } else {
        Text(
            text = "De pincode en alle privé-markeringen worden gewist. Alles is daarna weer zichtbaar.",
            color = VeyraColors.amber,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            VeyraButton(text = "Ja, alles terugzetten", onClick = onReset)
            VeyraButton(text = "Annuleren", onClick = { onConfirmChange(false) })
        }
    }
}
