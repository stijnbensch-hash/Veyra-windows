package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Tv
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.data.simkl.SimklController
import com.veyra.windows.data.simkl.SimklDeviceCode
import com.veyra.windows.data.simkl.SimklEntry
import com.veyra.windows.data.simkl.SimklTitles
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.launch

private enum class SimklTab(val title: String) {
    Watching("Aan het kijken"),
    PlanToWatch("Wil ik kijken"),
}

/**
 * Simkl (Apple: `SimklLibraryView`, Google TV: `SimklListScreen`): je kijklijsten en statussen uit
 * Simkl als gewone titels. Een titel opent de gewone detailpagina; bronnen komen uit je eigen
 * mediaserver. Koppelen en de schakelaar voor kijkvoortgang staan in Instellingen > Simkl.
 */
@Composable
fun SimklScreen(
    controller: SimklController,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenSettings: () -> Unit,
    privacy: PrivacyGate? = null,
) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(SimklTab.Watching) }
    var filter by remember { mutableStateOf("") }

    LaunchedEffect(controller.connected) {
        if (controller.connected) controller.refreshIfNeeded()
    }

    // Apple's lijstpagina's (`VeyraList`): 16 langs de randen, 16 boven en onder.
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(16.dp))
        VeyraSectionTitle(
            text = "Simkl",
            subtitle = when {
                !controller.configured -> "Vul eerst je eigen Simkl-app in bij Instellingen > Simkl"
                !controller.connected -> "Koppel je Simkl-account om je kijklijsten en statussen te zien"
                else -> "Je kijklijsten en statussen uit Simkl"
            },
        )
        Spacer(Modifier.height(14.dp))
        when {
            !controller.configured -> {
                VeyraEmptyState(
                    title = "Simkl is niet ingesteld",
                    message = "Simkl is een vrijwillige koppeling met je eigen account en levert geen films of series. Maak een Simkl-app aan en vul de client-id in bij Instellingen > Simkl.",
                    modifier = Modifier.widthIn(max = 640.dp),
                    action = { VeyraButton(text = "Naar Instellingen > Simkl", onClick = onOpenSettings) },
                )
            }
            !controller.connected && controller.code != null -> {
                val pending = controller.code
                if (pending != null) SimklCodeCard(pending, onCancel = { controller.cancelLink() })
            }
            !controller.connected -> {
                VeyraEmptyState(
                    title = "Simkl is niet gekoppeld",
                    message = "Koppel je account met een code op simkl.com/pin. Zonder koppeling werkt Veyra hetzelfde; Simkl levert geen streams, alleen titels en statussen.",
                    modifier = Modifier.widthIn(max = 640.dp),
                    action = {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            VeyraButton(
                                text = if (controller.busy) "Code aanvragen…" else "Koppel met Simkl",
                                enabled = !controller.busy,
                                onClick = { scope.launch { controller.link() } },
                            )
                            VeyraButton(text = "Naar Instellingen > Simkl", onClick = onOpenSettings)
                        }
                    },
                )
            }
            else -> {
                val all = when (tab) {
                    SimklTab.Watching -> controller.watching
                    SimklTab.PlanToWatch -> controller.planToWatch
                }
                val visible = all.filterNot { privacy?.isTitleHidden(it.displayTitle) == true }
                val query = filter.trim()
                val shown = if (query.isEmpty()) {
                    visible
                } else {
                    visible.filter {
                        it.displayTitle.contains(query, ignoreCase = true) || it.media?.year?.toString() == query
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    SimklTab.entries.forEach { entry ->
                        VeyraChip(
                            text = when (entry) {
                                SimklTab.Watching -> "${entry.title} (${controller.watching.size})"
                                SimklTab.PlanToWatch -> "${entry.title} (${controller.planToWatch.size})"
                            },
                            selected = tab == entry,
                            onClick = { tab = entry },
                        )
                    }
                    VeyraChip(
                        text = if (controller.syncing) "Verversen…" else "Verversen",
                        onClick = { if (!controller.syncing) scope.launch { controller.refresh(force = true) } },
                    )
                    VeyraChip(text = "Instellingen", onClick = onOpenSettings)
                }
                Spacer(Modifier.height(10.dp))
                VeyraTextField(
                    value = filter,
                    onValueChange = { filter = it.take(80) },
                    placeholder = "Zoek in deze lijst",
                    modifier = Modifier.widthIn(max = 360.dp),
                )
                if (!controller.message.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(controller.message.orEmpty(), color = VeyraColors.secondary, fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                when {
                    controller.syncing && visible.isEmpty() -> VeyraLoading("Simkl-gegevens laden…")
                    visible.isEmpty() -> VeyraEmptyState(
                        title = "Simkl heeft hier nog geen titels",
                        message = if (tab == SimklTab.Watching) {
                            "Series en films waarmee je op Simkl bezig bent, staan hier."
                        } else {
                            "Wat je op Simkl nog wilt zien, staat hier."
                        },
                        modifier = Modifier.widthIn(max = 640.dp),
                    )
                    shown.isEmpty() -> VeyraEmptyState(
                        title = "Geen treffers",
                        message = "Geen titel in deze lijst past bij \"$filter\".",
                        modifier = Modifier.widthIn(max = 640.dp),
                    )
                    else -> SimklRowsList(entries = shown, tab = tab, onOpenItem = onOpenItem)
                }
            }
        }
    }
}

@Composable
private fun SimklRowsList(
    entries: List<SimklEntry>,
    tab: SimklTab,
    onOpenItem: (CatalogItem) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        entries.forEach { entry ->
            val item = SimklTitles.item(entry)
            // Apple's `SimklEntryLabel` in een `VeyraList`: een kale lijstregel met 24 tussen
            // het icoon en de tekst en 10 boven/onder, zonder kaartvlak.
            Row(
                modifier = Modifier.fillMaxWidth().widthIn(max = 820.dp)
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                // Apple's `SimklEntryLabel`: film- of televisie-icoon links naast de titel.
                Icon(
                    imageVector = if (entry.isMovie) Icons.Filled.Movie else Icons.Filled.Tv,
                    contentDescription = null,
                    tint = VeyraColors.secondary,
                    modifier = Modifier.size(20.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(entry.displayTitle, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    // Apple's `SimklEntryLabel`: jaar als grijze onderregel, en bij "Aan het kijken" daaronder
                    // in cyaan "Volgende: <aflevering>".
                    entry.media?.year?.let { year ->
                        Text(year.toString(), color = VeyraColors.secondary, fontSize = 12.sp)
                    }
                    entry.nextToWatch?.takeIf { entry.status == "watching" && tab == SimklTab.Watching }?.let { next ->
                        Text("Volgende: $next", color = VeyraColors.cyan, fontSize = 12.sp)
                    }
                }
                if (item != null) {
                    VeyraChip(text = "Openen", onClick = { onOpenItem(item) })
                } else {
                    Text("Geen TMDB-id", color = VeyraColors.faint, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun SimklCodeCard(code: SimklDeviceCode, onCancel: () -> Unit) {
    Column(
        modifier = Modifier.widthIn(max = 640.dp).clip(RoundedCornerShape(18.dp)).veyraCard(radius = 18.dp).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Koppelen met Simkl", style = MaterialTheme.typography.h4, color = Color.White)
        Text("Open simkl.com/pin op je telefoon of computer en voer deze code in:", color = VeyraColors.secondary, fontSize = 13.sp)
        Text(
            text = code.userCode,
            color = VeyraColors.ice,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 6.sp,
        )
        Text(
            text = code.activationUrl,
            color = VeyraColors.cyan,
            fontSize = 12.sp,
        )
        Text(
            text = "Wachten op jouw toestemming… De code verloopt over ${(code.expiresIn / 60).coerceAtLeast(1)} minuten.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
        VeyraChip(text = "Annuleren", onClick = onCancel)
    }
}

/**
 * Instellingen > Simkl (Apple: `SimklView`, Google TV: `SimklScreen`): een vrijwillige koppeling via
 * een code op simkl.com/pin, een expliciete keuze voor het delen van kijkvoortgang, de lijsten en
 * privacy. Simkl levert geen streams, dus dit scherm belooft nooit dat er iets afgespeeld kan worden.
 */
@Composable
fun SimklSettingsSection(controller: SimklController) {
    val scope = rememberCoroutineScope()
    var clientId by remember { mutableStateOf(controller.store.clientId()) }

    LaunchedEffect(controller.connected) {
        if (controller.connected) controller.refreshIfNeeded()
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = when {
                controller.connected -> "Verbonden met ${controller.userName ?: "Simkl"}"
                controller.code != null -> "Wacht op goedkeuring"
                controller.configured -> "Niet gekoppeld"
                else -> "Simkl is niet ingesteld"
            },
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Simkl is een vrijwillige koppeling voor je kijklijsten en statussen. Maak op simkl.com/oauth/applications " +
                "een gratis app aan van het type \"TV, devices & command line\". Er is geen geheim nodig: de client-id is openbaar " +
                "en staat in de Windows Credential Manager. Simkl levert geen films of series; afspelen gaat altijd via je eigen mediaserver.",
            color = VeyraColors.secondary,
            fontSize = 12.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            VeyraTextField(
                value = clientId,
                onValueChange = { clientId = it.filterNot(Char::isWhitespace).take(200) },
                placeholder = "Client-id van je Simkl-app",
                modifier = Modifier.weight(1f),
            )
            VeyraButton(
                text = "Simkl-app bewaren",
                enabled = !controller.busy,
                onClick = {
                    controller.changeMessage(null)
                    controller.saveClientId(clientId)
                },
            )
        }
        when {
            controller.code != null -> {
                val pending = controller.code
                if (pending != null) SimklCodeCard(pending, onCancel = { controller.cancelLink() })
            }
            !controller.connected -> {
                Text(
                    text = "Koppelen is vrijwillig en je kunt het altijd weer ontkoppelen; zonder koppeling werkt Veyra hetzelfde. " +
                        "Automatisch delen van kijkvoortgang staat uit en zet je pas na het koppelen zelf aan.",
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                )
                VeyraButton(
                    text = if (controller.busy) "Code aanvragen…" else "Koppel met Simkl",
                    enabled = !controller.busy && controller.configured,
                    onClick = { scope.launch { controller.link() } },
                )
            }
            else -> {
                if (controller.canWrite) {
                    VeyraChip(
                        text = if (controller.scrobbling) {
                            "Kijkvoortgang automatisch delen: aan"
                        } else {
                            "Kijkvoortgang automatisch delen: uit"
                        },
                        selected = controller.scrobbling,
                        onClick = { controller.setScrobbleEnabled(!controller.scrobbling) },
                    )
                    Text(
                        text = "Deelt film of aflevering en het bekeken percentage bij starten, pauzeren en stoppen. Nooit een streamadres.",
                        color = VeyraColors.faint,
                        fontSize = 12.sp,
                    )
                } else {
                    Text(
                        text = "Simkl gaf deze koppeling alleen leesrechten, dus kijkvoortgang delen staat niet aan. " +
                            "Ontkoppel en koppel opnieuw om toestemming voor delen te geven.",
                        color = VeyraColors.secondary,
                        fontSize = 12.sp,
                    )
                }
                Text(
                    text = "Aan het kijken: ${controller.watching.size} · Wil ik kijken: ${controller.planToWatch.size}",
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    VeyraButton(
                        text = if (controller.syncing) "Synchroniseren…" else "Nu synchroniseren",
                        enabled = !controller.syncing,
                        onClick = {
                            scope.launch {
                                controller.refresh(force = true)
                                if (controller.message.isNullOrBlank()) controller.changeMessage("Simkl-lijsten bijgewerkt.")
                            }
                        },
                    )
                    VeyraButton(
                        text = "Verbinding verbreken",
                        enabled = !controller.busy,
                        onClick = { scope.launch { controller.disconnect() } },
                    )
                }
                controller.lastSync?.let { at ->
                    Text(
                        text = "Laatst bijgewerkt: ${java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.forLanguageTag("nl-NL")).format(java.util.Date(at))}",
                        color = VeyraColors.faint,
                        fontSize = 12.sp,
                    )
                }
                Text(
                    text = "Privacy en Simkl: Veyra leest je Simkl-profiel, kijklijsten en statussen om ze op dit toestel te tonen. " +
                        "Delen van de afgespeelde titel en het percentage gebeurt alleen als je dat zelf inschakelt; Veyra stuurt " +
                        "daarbij de titel, het seizoen, het afleveringsnummer en het percentage, nooit een streamadres. " +
                        "De tokens staan versleuteld in de Windows Credential Manager, gaan niet mee in een back-up en de geladen " +
                        "Simkl-gegevens blijven in het geheugen. Ontkoppelen wist de tokens en probeert de toegang bij Simkl in te trekken; " +
                        "je lijsten en geschiedenis bij Simkl blijven bestaan. Simkl-privacybeleid: https://simkl.com/privacy",
                    color = VeyraColors.faint,
                    fontSize = 12.sp,
                )
            }
        }
        if (!controller.message.isNullOrBlank()) {
            Text(controller.message.orEmpty(), color = VeyraColors.secondary, fontSize = 12.sp)
        }
    }
}
