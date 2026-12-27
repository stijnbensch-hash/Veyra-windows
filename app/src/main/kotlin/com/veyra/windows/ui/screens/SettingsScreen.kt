package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.AppSettings
import com.veyra.windows.data.iptv.IptvRepository
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.data.personal.PersonalBackupManager
import com.veyra.windows.data.servers.FormatFilters
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.data.servers.SourceOrderStore
import com.veyra.windows.data.sports.SportsStore
import com.veyra.windows.data.sports.SportsTeamDirectory
import com.veyra.windows.data.sports.TheSportsDbClient
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraScreenHeader
import com.veyra.windows.ui.VeyraTextField
import java.nio.file.Path

/**
 * Begin van Instellingen. Apple's Instellingen heeft tientallen secties; deze reeks opent met wat de
 * catalogus nodig heeft (TMDB-toegang, taal en regio) en de plek waar de app het bewaart. Latere
 * reeksen vullen de overige secties in dezelfde volgorde als Apple en Google TV.
 */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    settingsPath: String,
    serverStorePath: String,
    accounts: List<MediaServerAccount>,
    onAccountsChange: (List<MediaServerAccount>) -> Unit,
    formatFilters: FormatFilters,
    onFormatFiltersChange: (FormatFilters) -> Unit,
    sourceOrderStore: SourceOrderStore,
    iptvStore: IptvStore,
    iptvRepository: IptvRepository,
    sportsStore: SportsStore,
    sportsTeamDirectory: SportsTeamDirectory,
    sportsDb: TheSportsDbClient,
    backupManager: PersonalBackupManager,
    personalVersion: Int,
    onPersonalChange: () -> Unit,
    onSave: (AppSettings) -> Boolean,
    onBack: () -> Unit,
) {
    var token by remember(settings) { mutableStateOf(settings.tmdbReadAccessToken) }
    var language by remember(settings) { mutableStateOf(settings.language) }
    var region by remember(settings) { mutableStateOf(settings.region) }
    var saved by remember { mutableStateOf<Boolean?>(null) }
    var backupMessage by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var restorePath by remember { mutableStateOf("") }
    var confirmRestore by remember { mutableStateOf(false) }
    var backupTick by remember { mutableIntStateOf(0) }
    val backups = remember(backupTick, personalVersion, backupManager) { backupManager.backups() }
    val personalSummary = remember(backupTick, personalVersion, backupManager) { backupManager.snapshot().summary }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding),
    ) {
        Column(Modifier.widthIn(max = 760.dp)) {
            VeyraScreenHeader("Instellingen", "Algemeen · catalogus, mediaservers, bronnen en sport")
            Spacer(Modifier.height(18.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .veyraCard(radius = 18.dp)
                    .padding(20.dp),
            ) {
                Text("TMDB", style = MaterialTheme.typography.h4, color = Color.White)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Veyra haalt posters, achtergronden, titels en omschrijvingen uit TMDB. Een API Read Access Token (v4) maak je aan in een gratis TMDB-account. De sleutel blijft op deze pc staan; latere reeksen bewaren hem op Windows in de Windows Credential Manager.",
                    style = MaterialTheme.typography.body2,
                    color = VeyraColors.secondary,
                )
                Spacer(Modifier.height(14.dp))
                VeyraTextField(
                    value = token,
                    onValueChange = { token = it; saved = null },
                    placeholder = "TMDB API Read Access Token (v4)",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Leeg laten betekent: geen catalogus. Films en series lezen dan alleen uit eigen bronnen zodra die in reeks 2 zijn aangesloten.",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
            }

            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .veyraCard(radius = 18.dp)
                    .padding(20.dp),
            ) {
                Text("Taal en regio", style = MaterialTheme.typography.h4, color = Color.White)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Taal waarin TMDB titels en omschrijvingen geeft (bijv. nl-NL) en regio voor films (bijv. NL).",
                    style = MaterialTheme.typography.body2,
                    color = VeyraColors.secondary,
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Taal", color = VeyraColors.secondary, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        VeyraTextField(
                            value = language,
                            onValueChange = { language = it; saved = null },
                            placeholder = "nl-NL",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Regio", color = VeyraColors.secondary, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        VeyraTextField(
                            value = region,
                            onValueChange = { region = it; saved = null },
                            placeholder = "NL",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VeyraButton(
                    text = "Bewaren",
                    onClick = {
                        val cleaned = AppSettings(
                            tmdbReadAccessToken = token.trim(),
                            language = language.trim().ifEmpty { "nl-NL" },
                            region = region.trim().uppercase().ifEmpty { "NL" },
                        )
                        saved = onSave(cleaned)
                        if (saved == true) {
                            token = cleaned.tmdbReadAccessToken
                            language = cleaned.language
                            region = cleaned.region
                        }
                    },
                )
                VeyraButton(text = "Terug", onClick = onBack)
                when (saved) {
                    true -> Text("Bewaard in $settingsPath", color = VeyraColors.green, fontSize = 12.sp)
                    false -> Text("Bewaren lukte niet. Controleer of de schijf schrijfbaar is.", color = VeyraColors.red, fontSize = 12.sp)
                    null -> Unit
                }
            }

            Spacer(Modifier.height(22.dp))
            ServerSettingsSection(
                accounts = accounts,
                serverStorePath = serverStorePath,
                onAccountsChange = onAccountsChange,
                formatFilters = formatFilters,
                onFormatFiltersChange = onFormatFiltersChange,
                sourceOrderStore = sourceOrderStore,
            )

            Spacer(Modifier.height(22.dp))
            IptvSettingsSection(store = iptvStore, repository = iptvRepository)

            Spacer(Modifier.height(22.dp))
            SportsSettingsSection(
                store = sportsStore,
                directory = sportsTeamDirectory,
                sportsDb = sportsDb,
            )

            Spacer(Modifier.height(22.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .veyraCard(radius = 18.dp)
                    .padding(20.dp),
            ) {
                Text("Persoonlijk en back-up", style = MaterialTheme.typography.h4, color = Color.White)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Favorieten, kijklijst, cijfers, collecties, geschiedenis en herinneringen staan alleen op deze pc. Een back-up bewaart ze in één leesbaar JSON-bestand in de back-upmap. Instellingen, mediaservers, wachtwoorden en tokens zitten er bewust niet in.",
                    style = MaterialTheme.typography.body2,
                    color = VeyraColors.secondary,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Op dit apparaat: $personalSummary",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    VeyraButton(
                        text = "Maak back-up",
                        onClick = {
                            backupManager.createBackup().fold(
                                onSuccess = {
                                    backupMessage = "Bewaard als ${it.fileName}" to true
                                    backupTick += 1
                                },
                                onFailure = {
                                    backupMessage = (it.message ?: "Bewaren lukte niet.") to false
                                },
                            )
                            confirmRestore = false
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Back-upmap: ${backupManager.backupDir}",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(14.dp))
                if (backups.isEmpty()) {
                    Text(
                        text = "Er is nog geen back-up gemaakt.",
                        color = VeyraColors.faint,
                        fontSize = 12.sp,
                    )
                } else {
                    Text("Laatste back-ups", color = VeyraColors.secondary, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        backups.take(4).forEach { path ->
                            VeyraChip(
                                text = path.fileName.toString(),
                                selected = restorePath == path.toString(),
                                onClick = {
                                    restorePath = path.toString()
                                    confirmRestore = false
                                    backupMessage = null
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                VeyraTextField(
                    value = restorePath,
                    onValueChange = {
                        restorePath = it
                        confirmRestore = false
                        backupMessage = null
                    },
                    placeholder = "Of vul het pad naar een back-upbestand (.json) in",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                if (!confirmRestore) {
                    VeyraButton(
                        text = "Herstel uit back-up",
                        enabled = restorePath.isNotBlank(),
                        onClick = { confirmRestore = true },
                    )
                } else {
                    Text(
                        text = "Dit vervangt je huidige favorieten, kijklijst, cijfers, collecties, geschiedenis en herinneringen op deze pc.",
                        color = VeyraColors.amber,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        VeyraButton(
                            text = "Ja, herstel",
                            onClick = {
                                val result = runCatching {
                                    backupManager.restoreFromFile(Path.of(restorePath.trim())).getOrThrow()
                                }
                                result.fold(
                                    onSuccess = { restored ->
                                        backupMessage = "Hersteld: ${restored.text}" to true
                                        confirmRestore = false
                                        backupTick += 1
                                        onPersonalChange()
                                    },
                                    onFailure = { error ->
                                        backupMessage = (error.message ?: "Herstellen lukte niet.") to false
                                    },
                                )
                            },
                        )
                        VeyraButton(
                            text = "Annuleren",
                            onClick = {
                                confirmRestore = false
                                backupMessage = null
                            },
                        )
                    }
                }
                backupMessage?.let { (text, ok) ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = text,
                        color = if (ok) VeyraColors.green else VeyraColors.red,
                        fontSize = 12.sp,
                    )
                }
            }

            Spacer(Modifier.height(22.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .veyraCard(radius = 18.dp)
                    .padding(20.dp),
            ) {
                Text("Over deze reeks", style = MaterialTheme.typography.h4, color = Color.White)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Veyra voor Windows 0.6.0 (reeks 6). Fundament en catalogus (reeks 1), eigen mediaservers en bronkeuze (reeks 2), speler op libmpv met ondertitels (reeks 3), eigen favorieten, kijklijst, geschiedenis, cijfers, collecties, Veyra Now en back-up (reeks 4), Live tv met IPTV, gids, terugkijken en multiview (reeks 5), en nu Sport: wedstrijden per dag uit alle ESPN-competities, live en uitslagen, favoriete teams en competities, competitiedetail met programma, standen en AP-ranglijst, teampagina met seizoen, selectie en nieuws, wedstrijddetail met statistieken, opstellingen en highlights, en sportinstellingen met teamzoeker en spoilerbescherming. Kronix-sociaal, muziek, podcasts, Vraag Veyra, Verras me, private modus en verpakking volgen nog.",
                    style = MaterialTheme.typography.body2,
                    color = VeyraColors.secondary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Instellingenbestand: $settingsPath",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
            }
            Spacer(Modifier.height(ScreenPadding))
        }
    }
}
