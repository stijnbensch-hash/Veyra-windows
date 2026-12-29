package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.data.servers.MediaServerConnector
import com.veyra.windows.data.servers.PlexClient
import com.veyra.windows.data.servers.PlexLinkRule
import com.veyra.windows.data.servers.ServerAddress
import com.veyra.windows.data.servers.ServerKind
import com.veyra.windows.data.servers.ServerStore
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraPill
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class PingState { Checking, Online, Offline }

/** De stappen van Plex koppelen met een code op plex.tv/link (Apple: `PlexLinkFlow.Phase`). */
private sealed interface PlexLinkPhase {
    data object Idle : PlexLinkPhase
    data class Waiting(val code: String) : PlexLinkPhase
    data object LoadingServers : PlexLinkPhase
    data class Choose(val servers: List<PlexClient.ServerChoice>) : PlexLinkPhase
    data class Failed(val message: String) : PlexLinkPhase
}

private const val PLEX_LINK_URL = "https://plex.tv/link"
private const val PLEX_LINK_POLL_MS = 2_000L
private const val PLEX_LINK_DEADLINE_MS = 15 * 60 * 1000L

/**
 * Instellingen → Mediaservers (Apple: `MediaServersSettingsView`). Toevoegen test de verbinding
 * echt via [MediaServerConnector.authenticate]: een verkeerd adres of wachtwoord komt niet in de
 * lijst. Elke vijftien seconden controleert Veyra of de servers nog antwoorden en of het token nog
 * geldig is.
 */
@Composable
fun ServerSettingsSection(
    accounts: List<MediaServerAccount>,
    serverStorePath: String,
    onAccountsChange: (List<MediaServerAccount>) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var pings by remember { mutableStateOf<Map<String, PingState>>(emptyMap()) }
    var pingRound by remember { mutableIntStateOf(0) }
    val accountsKey = accounts.joinToString("|") { "${it.id}:${it.enabled}:${it.url}:${it.secret.length}" }
    LaunchedEffect(accountsKey, pingRound) {
        while (true) {
            val enabled = accounts.filter { it.enabled }
            if (enabled.isNotEmpty()) {
                val results = coroutineScope {
                    enabled.map { account ->
                        async(Dispatchers.IO) {
                            account.id to if (MediaServerConnector.ping(account)) PingState.Online else PingState.Offline
                        }
                    }.awaitAll()
                }
                pings = pings + results.toMap()
            }
            delay(15_000)
        }
    }

    var chooseKind by remember { mutableStateOf<ServerKind?>(null) }
    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }
    var formMessage by remember { mutableStateOf<String?>(null) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    var plexPhase by remember { mutableStateOf<PlexLinkPhase>(PlexLinkPhase.Idle) }
    var plexUsername by remember { mutableStateOf("Plex") }
    var plexUserId by remember { mutableStateOf("plex") }
    var plexJob by remember { mutableStateOf<Job?>(null) }

    fun stopPlexLink() {
        plexJob?.cancel()
        plexJob = null
        plexPhase = PlexLinkPhase.Idle
    }

    fun resetForm() {
        chooseKind = null
        name = ""
        address = ""
        username = ""
        password = ""
        formError = null
        stopPlexLink()
    }

    fun startPlexLink() {
        plexJob?.cancel()
        plexPhase = PlexLinkPhase.Idle
        plexJob = scope.launch {
            try {
                val pin = PlexClient.requestPin()
                plexPhase = PlexLinkPhase.Waiting(pin.code)
                val deadline = System.currentTimeMillis() + PLEX_LINK_DEADLINE_MS
                var token: String? = null
                while (token == null && System.currentTimeMillis() < deadline) {
                    delay(PLEX_LINK_POLL_MS)
                    token = PlexClient.checkPin(pin)
                }
                val approved = token ?: run {
                    plexPhase = PlexLinkPhase.Failed("De code is verlopen. Vraag een nieuwe aan.")
                    return@launch
                }
                plexPhase = PlexLinkPhase.LoadingServers
                val (userId, accountName) = PlexClient.account(approved)
                val servers = PlexClient.servers(approved)
                plexUserId = userId
                plexUsername = accountName
                plexPhase = if (servers.isEmpty()) {
                    PlexLinkPhase.Failed("Geen bereikbare Plex-server gevonden voor dit account. Staat je server aan en is hij bereikbaar?")
                } else {
                    PlexLinkPhase.Choose(servers)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                plexPhase = PlexLinkPhase.Failed(failure.message ?: "Koppelen lukte niet.")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Mediaservers", style = MaterialTheme.typography.h4, color = Color.White)
        Text(
            text = "Koppel je eigen mediaserver, zoals Jellyfin, Emby, Plex of een WebDAV-map. Hun titels verschijnen als bron bij een film of aflevering, en je bladert via Bibliotheek door je films en series.",
            style = MaterialTheme.typography.body2,
            color = VeyraColors.secondary,
        )

        if (accounts.isEmpty()) {
            Text("Nog geen servers gekoppeld.", color = VeyraColors.faint, fontSize = 13.sp)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                accounts.forEach { account ->
                    val shape = RoundedCornerShape(14.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(Color.White.copy(alpha = 0.045f), shape)
                            .border(0.5.dp, Color.White.copy(alpha = 0.10f), shape)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = account.name,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                modifier = Modifier.weight(1f),
                            )
                            VeyraPill(text = account.kind.label.uppercase(), color = VeyraColors.cyan)
                            PingBadge(enabled = account.enabled, ping = pings[account.id] ?: PingState.Checking)
                        }
                        Text(
                            text = listOfNotNull(
                                account.displayAddress,
                                account.username.takeIf { it.isNotBlank() },
                            ).joinToString(" · "),
                            color = VeyraColors.secondary,
                            fontSize = 12.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            VeyraButton(
                                text = if (account.enabled) "Uitzetten" else "Aanzetten",
                                onClick = {
                                    onAccountsChange(
                                        accounts.map { if (it.id == account.id) it.copy(enabled = !account.enabled) else it },
                                    )
                                },
                            )
                            VeyraButton(
                                text = "Verwijderen",
                                onClick = { pendingDeleteId = if (pendingDeleteId == account.id) null else account.id },
                            )
                        }
                        if (pendingDeleteId == account.id) {
                            Text(
                                text = "${account.name} wordt uit Veyra verwijderd. De titels en bronnen van deze server zijn daarna niet meer bereikbaar.",
                                color = VeyraColors.amber,
                                fontSize = 12.sp,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                VeyraButton(
                                    text = "Ja, verwijderen",
                                    onClick = {
                                        pendingDeleteId = null
                                        pings = pings - account.id
                                        onAccountsChange(accounts.filterNot { it.id == account.id })
                                    },
                                )
                                VeyraButton(text = "Annuleren", onClick = { pendingDeleteId = null })
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        formMessage?.let {
            Text(it, color = VeyraColors.green, fontSize = 12.sp)
        }

        val selectedKind = chooseKind
        if (selectedKind == null) {
            Text("Server toevoegen", style = MaterialTheme.typography.h4, color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ServerKind.selectable.forEach { kind ->
                    VeyraButton(
                        text = kind.label,
                        enabled = !busy,
                        onClick = {
                            stopPlexLink()
                            chooseKind = kind
                            name = ""
                            address = ""
                            username = ""
                            password = ""
                            formError = null
                            formMessage = null
                        },
                    )
                }
            }
            Text(
                text = "Trellis is geen keuze: vul het adres in, kies Jellyfin, en Veyra herkent Trellis aan het antwoord van de server. Inloggegevens blijven op deze pc in servers.json staan en gaan alleen naar je eigen server.",
                color = VeyraColors.faint,
                fontSize = 12.sp,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("${selectedKind.label} toevoegen", style = MaterialTheme.typography.h4, color = Color.White)
                if (selectedKind != ServerKind.Plex) {
                    Text(selectedKind.placeholder, color = VeyraColors.faint, fontSize = 12.sp)
                }
            }
            if (selectedKind == ServerKind.Plex) {
                PlexLinkPanel(
                    phase = plexPhase,
                    atLimit = accounts.size >= ServerStore.MAX_SERVERS,
                    onStart = { startPlexLink() },
                    // Apple's `PlexLinkSection`: "Annuleren" tijdens het wachten vraagt meteen een
                    // nieuwe code aan in plaats van terug te keren naar de startknop.
                    onCancel = { startPlexLink() },
                    onChoose = { choice ->
                        val account = PlexLinkRule.account(choice, plexUsername, plexUserId)
                        onAccountsChange(accounts.filterNot { it.id == account.id } + account)
                        resetForm()
                        formMessage = "${choice.name} is gekoppeld."
                    },
                )
                formError?.let {
                    Text(it, color = VeyraColors.red, fontSize = 12.sp)
                }
                VeyraButton(
                    text = "Annuleren",
                    enabled = !busy,
                    onClick = { resetForm() },
                )
            } else {
            VeyraTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "Naam (optioneel)",
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
            )
            VeyraTextField(
                value = address,
                onValueChange = { address = it },
                placeholder = "Serveradres, bv. ${selectedKind.placeholder}",
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
            )
            VeyraTextField(
                value = username,
                onValueChange = { username = it },
                placeholder = if (selectedKind.requiresLogin) "Gebruikersnaam" else "Gebruikersnaam (optioneel)",
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
            )
            VeyraTextField(
                value = password,
                onValueChange = { password = it },
                placeholder = "Wachtwoord",
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
                isSecret = true,
            )
            formError?.let {
                Text(it, color = VeyraColors.red, fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val ready = !busy && address.isNotBlank() && (!selectedKind.requiresLogin || username.isNotBlank())
                VeyraButton(
                    text = if (busy) "Bezig…" else "Koppelen",
                    enabled = ready,
                    onClick = {
                        if (accounts.size >= ServerStore.MAX_SERVERS) {
                            formError = "Je kunt maximaal ${ServerStore.MAX_SERVERS} mediaservers koppelen."
                        } else {
                            busy = true
                            formError = null
                            formMessage = null
                            val kind = selectedKind
                            val enteredName = name.trim()
                            val enteredAddress = address.trim()
                            val enteredUser = username.trim()
                            val enteredPassword = password
                            scope.launch {
                                try {
                                    val result = MediaServerConnector.authenticate(kind, enteredAddress, enteredUser, enteredPassword)
                                    val finalName = enteredName.ifEmpty {
                                        result.serverName?.takeIf { it.isNotBlank() } ?: result.kind.label
                                    }
                                    val normalized = ServerAddress.normalize(enteredAddress) ?: enteredAddress
                                    val account = MediaServerAccount(
                                        name = finalName,
                                        kind = result.kind,
                                        url = normalized,
                                        username = result.username,
                                        userId = result.userId,
                                        secret = result.token,
                                    )
                                    onAccountsChange(accounts.filterNot { it.id == account.id } + account)
                                    val message = if (result.kind == ServerKind.Trellis && kind != ServerKind.Trellis) {
                                        "Trellis herkend; $finalName is gekoppeld als Trellis."
                                    } else {
                                        "$finalName is gekoppeld."
                                    }
                                    resetForm()
                                    formMessage = message
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    formError = failure.message ?: "Koppelen lukte niet."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    },
                )
                VeyraButton(
                    text = "Annuleren",
                    enabled = !busy,
                    onClick = { resetForm() },
                )
            }
            }
        }

        Spacer(Modifier.height(2.dp))
        Text(
            text = "Servers bewaard in $serverStorePath",
            color = VeyraColors.faint,
            fontSize = 11.sp,
        )
    }

}

/**
 * Koppelt Plex met een code op plex.tv/link (Apple: `PlexLinkSection`): de code werkt ook met
 * tweestapsverificatie, Google- en Apple-aanmelding, zonder wachtwoord of serveradres hier in te typen.
 */
@Composable
private fun PlexLinkPanel(
    phase: PlexLinkPhase,
    atLimit: Boolean,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onChoose: (PlexClient.ServerChoice) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (phase) {
            PlexLinkPhase.Idle -> {
                Text(
                    text = "Koppel Plex met een code, zonder wachtwoord of serveradres in te typen.",
                    color = VeyraColors.secondary,
                    fontSize = 13.sp,
                )
                if (atLimit) {
                    Text(
                        text = "Je kunt maximaal ${ServerStore.MAX_SERVERS} mediaservers koppelen.",
                        color = VeyraColors.red,
                        fontSize = 12.sp,
                    )
                } else {
                    VeyraButton(text = "Aanmelden met Plex", onClick = onStart)
                }
            }
            is PlexLinkPhase.Waiting -> {
                Text(
                    text = "Ga op je telefoon of computer naar plex.tv/link en voer deze code in:",
                    color = VeyraColors.secondary,
                    fontSize = 13.sp,
                )
                Text(
                    text = phase.code,
                    color = VeyraColors.cyan,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = VeyraColors.cyan, strokeWidth = 2.dp)
                    Text("Wachten op goedkeuring…", color = VeyraColors.faint, fontSize = 12.sp)
                }
                Text(
                    text = "plex.tv/link openen",
                    color = VeyraColors.cyan,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { uriHandler.openUri(PLEX_LINK_URL) },
                )
                VeyraButton(text = "Annuleren", onClick = onCancel)
            }
            PlexLinkPhase.LoadingServers -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = VeyraColors.cyan, strokeWidth = 2.dp)
                    Text("Je Plex-servers zoeken…", color = VeyraColors.faint, fontSize = 12.sp)
                }
            }
            is PlexLinkPhase.Choose -> {
                Text(
                    text = if (phase.servers.size == 1) "Server gevonden:" else "Kies een server:",
                    color = VeyraColors.secondary,
                    fontSize = 13.sp,
                )
                phase.servers.forEach { server ->
                    VeyraButton(text = server.name, onClick = { onChoose(server) })
                }
            }
            is PlexLinkPhase.Failed -> {
                Text(phase.message, color = VeyraColors.red, fontSize = 12.sp)
                VeyraButton(text = "Opnieuw proberen", onClick = onStart)
            }
        }
    }
}

@Composable
private fun PingBadge(enabled: Boolean, ping: PingState) {
    val (label, color) = when {
        !enabled -> "Uit" to VeyraColors.faint
        ping == PingState.Online -> "Online" to VeyraColors.green
        ping == PingState.Offline -> "Niet bereikbaar" to VeyraColors.red
        else -> "Controleren…" to VeyraColors.secondary
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(7.dp).background(color, CircleShape))
        Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}
