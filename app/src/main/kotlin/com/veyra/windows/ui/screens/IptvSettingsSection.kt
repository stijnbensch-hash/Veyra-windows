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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.veyra.windows.data.iptv.IptvProvider
import com.veyra.windows.data.iptv.IptvRepository
import com.veyra.windows.data.iptv.IptvSourceType
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.data.iptv.IptvVodKind
import com.veyra.windows.data.iptv.IptvVodSourceProvider
import com.veyra.windows.data.iptv.M3uParser
import com.veyra.windows.data.iptv.XtreamAddress
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Instellingen > IPTV: IPTV-providers toevoegen en beheren (Apple: `IPTVAccountsView`). Een
 * M3U-playlist of Xtream-portal; de inloggegevens staan alleen in `%APPDATA%\Veyra\iptv.json` en
 * komen nooit in een melding.
 */
@Composable
fun IptvSettingsSection(
    store: IptvStore,
    repository: IptvRepository,
) {
    val scope = rememberCoroutineScope()
    val state = store.state
    val providers = state.providers

    var kind by remember { mutableStateOf(IptvSourceType.M3u) }
    var name by remember { mutableStateOf("") }
    var playlistUrl by remember { mutableStateOf("") }
    var backupPlaylistUrl by remember { mutableStateOf("") }
    var guideUrl by remember { mutableStateOf("") }
    var serverUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var backupServerUrl by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var testing by remember { mutableStateOf(false) }
    var statuses by remember { mutableStateOf<Map<String, Pair<String, Boolean>>>(emptyMap()) }
    var confirmRemove by remember { mutableStateOf<String?>(null) }
    // "Bewerken": dan houdt het formulier het id van de bestaande aanbieder, zodat een ander
    // adres de favorieten, mappen en verborgen categorieën niet kwijtraakt (Apple's
    // `IPTVProviderSettingsCopy.carry`).
    var editingId by remember { mutableStateOf<String?>(null) }
    // "VOD beheren" of "Series beheren" van één aanbieder.
    var managing by remember { mutableStateOf<Pair<IptvProvider, IptvVodKind>?>(null) }

    fun draft(): IptvProvider? {
        val cleanName = name.trim()
        val editing = editingId?.let { id -> providers.firstOrNull { it.id == id } }
        val base = when (kind) {
            IptvSourceType.M3u -> {
                if (!M3uParser.isHttp(playlistUrl)) {
                    message = "Vul een geldig playlistadres in dat met http:// of https:// begint." to false
                    null
                } else {
                    IptvProvider.m3u(
                        name = cleanName.ifEmpty { "IPTV (M3U)" },
                        playlistUrl = playlistUrl,
                        backupPlaylistUrl = backupPlaylistUrl.takeIf { it.isNotBlank() },
                        guideUrl = guideUrl.takeIf { it.isNotBlank() && M3uParser.isHttp(it) },
                    )
                }
            }
            IptvSourceType.Xtream -> {
                if (XtreamAddress.parse(serverUrl) == null) {
                    message = "Vul een geldig portaladres in, bijvoorbeeld http://iptv.example.com:8080." to false
                    null
                } else if (username.trim().isEmpty()) {
                    message = "Vul je gebruikersnaam van de portal in." to false
                    null
                } else {
                    IptvProvider.xtream(
                        name = cleanName.ifEmpty { "IPTV (Xtream)" },
                        serverUrl = serverUrl,
                        username = username,
                        password = password,
                        backupServerUrl = backupServerUrl.takeIf { it.isNotBlank() },
                        guideUrl = guideUrl.takeIf { it.isNotBlank() && M3uParser.isHttp(it) },
                    )
                }
            }
        }
        return base?.let { if (editing != null) it.copy(id = editing.id, enabled = editing.enabled) else it }
    }

    fun clearForm() {
        editingId = null
        name = ""
        playlistUrl = ""
        backupPlaylistUrl = ""
        guideUrl = ""
        serverUrl = ""
        username = ""
        password = ""
        backupServerUrl = ""
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
    ) {
        Text("IPTV", style = MaterialTheme.typography.h4, color = Color.White)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Voeg een M3U-playlist of Xtream-portal toe voor live zenders en de tv-gids. De gids komt van xmltv.php (Xtream) of de url-tvg in de playlist; je kunt ook zelf een XMLTV-adres opgeven. Inloggegevens blijven op deze pc in iptv.json.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )
        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Soort", color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            VeyraChip(text = "M3U-playlist", selected = kind == IptvSourceType.M3u, onClick = { kind = IptvSourceType.M3u; message = null })
            VeyraChip(text = "Xtream-portal", selected = kind == IptvSourceType.Xtream, onClick = { kind = IptvSourceType.Xtream; message = null })
        }
        Spacer(Modifier.height(10.dp))
        VeyraTextField(name, { name = it; message = null }, "Naam (bijvoorbeeld Mijn provider)", Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        if (kind == IptvSourceType.M3u) {
            VeyraTextField(
                playlistUrl,
                { playlistUrl = it; message = null },
                "Playlistadres (http://… of https://…/playlist.m3u)",
                Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            VeyraTextField(
                backupPlaylistUrl,
                { backupPlaylistUrl = it; message = null },
                "Reserve-playlistadres (optioneel)",
                Modifier.fillMaxWidth(),
            )
        } else {
            VeyraTextField(
                serverUrl,
                { serverUrl = it; message = null },
                "Portaladres (http://iptv.example.com:8080)",
                Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            VeyraTextField(
                username,
                { username = it; message = null },
                "Gebruikersnaam",
                Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            VeyraTextField(
                password,
                { password = it; message = null },
                "Wachtwoord",
                Modifier.fillMaxWidth(),
                isSecret = true,
            )
            Spacer(Modifier.height(8.dp))
            VeyraTextField(
                backupServerUrl,
                { backupServerUrl = it; message = null },
                "Reserve-serveradres (optioneel)",
                Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(8.dp))
        VeyraTextField(
            guideUrl,
            { guideUrl = it; message = null },
            "Eigen XMLTV-gids (optioneel; anders xmltv.php of url-tvg)",
            Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraButton(
                text = if (testing) "Controleren…" else "Controleren",
                enabled = !testing,
                onClick = {
                    val provider = draft() ?: return@VeyraButton
                    testing = true
                    message = null
                    scope.launch {
                        try {
                            val found = withContext(Dispatchers.IO) { repository.channels(provider, force = true) }
                            message = ("Gevonden: ${found.size} ${if (found.size == 1) "zender" else "zenders"}.") to true
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            message = (failure.message ?: "De provider antwoordde niet.") to false
                        } finally {
                            testing = false
                        }
                    }
                },
            )
            VeyraButton(
                text = if (editingId != null) "Bijwerken" else "Toevoegen",
                enabled = !testing,
                onClick = {
                    val wasEditing = editingId != null
                    val provider = draft() ?: return@VeyraButton
                    runCatching { store.addProvider(provider) }
                        .onSuccess {
                            repository.invalidate(provider.id)
                            IptvVodSourceProvider.invalidate(provider.id)
                            message = if (wasEditing) {
                                "Bijgewerkt. Je favorieten en instellingen blijven staan." to true
                            } else {
                                "Toegevoegd. Open Live om de zenders te laden." to true
                            }
                            clearForm()
                        }
                        .onFailure { message = (it.message ?: "Opslaan lukte niet.") to false }
                },
            )
            if (editingId != null) {
                VeyraButton(text = "Annuleren", enabled = !testing, onClick = { clearForm(); message = null })
            }
        }
        message?.let { (text, ok) ->
            Spacer(Modifier.height(8.dp))
            Text(text, color = if (ok) VeyraColors.green else VeyraColors.red, fontSize = 12.sp)
        }

        if (providers.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Text("Je providers", color = VeyraColors.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                providers.forEach { provider ->
                    val status = statuses[provider.id]
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .veyraCard(radius = 14.dp)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(provider.displayName, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(
                                    text = if (provider.kind == IptvSourceType.Xtream) {
                                        val host = XtreamAddress.parse(provider.serverUrl)?.host ?: "portal"
                                        "Xtream · $host"
                                    } else {
                                        val host = runCatching { java.net.URI(provider.playlistUrl).host }.getOrNull() ?: "playlist"
                                        "M3U · $host"
                                    },
                                    color = VeyraColors.faint,
                                    fontSize = 11.sp,
                                )
                            }
                            VeyraChip(
                                text = if (provider.enabled) "Aan" else "Uit",
                                selected = provider.enabled,
                                onClick = {
                                    runCatching { store.setProviderEnabled(provider.id, !provider.enabled) }
                                    repository.invalidate(provider.id)
                                    IptvVodSourceProvider.invalidate(provider.id)
                                },
                            )
                            VeyraButton(
                                text = if (status?.first == "bezig") "Bezig…" else "Controleren",
                                enabled = status?.first != "bezig",
                                onClick = {
                                    statuses = statuses + (provider.id to ("bezig" to true))
                                    scope.launch {
                                        try {
                                            val found = withContext(Dispatchers.IO) { repository.channels(provider, force = true) }
                                            statuses = statuses + (provider.id to ("${found.size} ${if (found.size == 1) "zender" else "zenders"} gevonden." to true))
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            statuses = statuses + (provider.id to ((failure.message ?: "Niet bereikbaar.") to false))
                                        }
                                    }
                                },
                            )
                            if (confirmRemove == provider.id) {
                                VeyraButton(
                                    text = "Ja, verwijder",
                                    onClick = {
                                        runCatching { store.removeProvider(provider.id) }
                                        repository.invalidate(provider.id)
                                        IptvVodSourceProvider.invalidate(provider.id)
                                        confirmRemove = null
                                        statuses = statuses - provider.id
                                    },
                                )
                                VeyraButton(text = "Annuleren", onClick = { confirmRemove = null })
                            } else {
                                VeyraButton(
                                    text = "Bewerken",
                                    onClick = {
                                        kind = provider.kind
                                        name = provider.name
                                        playlistUrl = if (provider.kind == IptvSourceType.M3u) provider.playlistUrl else ""
                                        backupPlaylistUrl = provider.backupPlaylistUrl.orEmpty()
                                        guideUrl = provider.guideUrl.orEmpty()
                                        serverUrl = if (provider.kind == IptvSourceType.Xtream) provider.serverUrl else ""
                                        username = provider.username
                                        password = provider.password
                                        backupServerUrl = provider.backupServerUrl.orEmpty()
                                        editingId = provider.id
                                        message = null
                                    },
                                )
                                VeyraButton(
                                    text = "Dupliceren",
                                    onClick = {
                                        val copy = runCatching { store.duplicateProvider(provider.id) }.getOrNull()
                                        if (copy == null) {
                                            message = "Dupliceren lukte niet." to false
                                        } else {
                                            message = "Kopie toegevoegd: ${copy.displayName}" to true
                                        }
                                    },
                                )
                                VeyraButton(text = "Verwijderen", onClick = { confirmRemove = provider.id })
                            }
                        }
                        if (provider.kind == IptvSourceType.Xtream) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                VeyraButton(text = "VOD beheren", prominent = false, onClick = { managing = provider to IptvVodKind.Films })
                                VeyraButton(text = "Series beheren", prominent = false, onClick = { managing = provider to IptvVodKind.Series })
                            }
                        }
                        status?.let { (text, ok) ->
                            Spacer(Modifier.height(6.dp))
                            Text(text, color = if (ok) VeyraColors.green else VeyraColors.red, fontSize = 12.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                VeyraButton(
                    text = "Alles vernieuwen",
                    onClick = {
                        providers.forEach {
                            repository.invalidate(it.id)
                            IptvVodSourceProvider.invalidate(it.id)
                        }
                        message = "De zenderlijsten en de gids worden opnieuw opgehaald als je Live opent." to true
                    },
                )
            }
        }
    }
    managing?.let { (provider, vodKind) ->
        IptvCategoryDialog(store = store, provider = provider, kind = vodKind, onDismiss = { managing = null })
    }
}

/**
 * Instellingen > Home > Veyra Now > "Nieuwe series uit IPTV" (Apple: `VeyraNewVODSeriesStore` +
 * de categorieën in `VeyraNowSettingsView`): kies uit welke seriecategorieën van je Xtream-
 * providers Home "Nieuw in je gekozen series" toont. Zonder keuze toont die rij niets.
 */
@Composable
fun IptvSeriesCategorySettings(
    store: IptvStore,
    chosen: List<String>,
    onChosenChange: (List<String>) -> Unit,
) {
    val providers = store.state.providers
    val hidden = store.state.hiddenSeriesCategories.toSet()
    var categories by remember { mutableStateOf<List<IptvVodSourceProvider.IptvSeriesCategoryChoice>>(emptyList()) }
    val providersKey = remember(providers, hidden) {
        providers.joinToString("|") { "${it.id}:${it.kind}:${it.enabled}:${it.serverUrl}:${it.username}:${it.playlistUrl}" } +
            "#" + hidden.sorted().joinToString(",")
    }
    LaunchedEffect(providersKey) {
        categories = runCatching {
            withContext(Dispatchers.IO) { IptvVodSourceProvider.seriesCategoryChoices(providers, hidden) }
        }.getOrDefault(emptyList())
    }
    if (categories.isEmpty()) return
    Spacer(Modifier.height(12.dp))
    Text("Nieuwe series uit IPTV", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(4.dp))
    Text(
        text = "Kies uit welke zichtbare seriecategorieën Veyra toont wat de afgelopen twee weken is toegevoegd of bijgewerkt.",
        style = MaterialTheme.typography.body2,
        color = VeyraColors.secondary,
    )
    Spacer(Modifier.height(8.dp))
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        categories.forEach { category ->
            val selected = category.key in chosen
            VeyraChip(
                text = category.name,
                selected = selected,
                onClick = {
                    onChosenChange(
                        if (selected) chosen.filterNot { it == category.key } else chosen + category.key,
                    )
                },
            )
        }
    }
}
