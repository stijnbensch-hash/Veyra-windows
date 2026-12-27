package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.lighting.HueAmbientProfile
import com.veyra.windows.data.lighting.HueDarkness
import com.veyra.windows.data.lighting.HueLevel
import com.veyra.windows.data.lighting.HueLightSession
import com.veyra.windows.data.lighting.HueLightStore
import com.veyra.windows.data.lighting.HuePauseBehavior
import com.veyra.windows.data.lighting.HueRestoreBehavior
import com.veyra.windows.data.lighting.HueTestPattern
import com.veyra.windows.data.lighting.HueWhenMode
import com.veyra.windows.data.lighting.activeProfile
import com.veyra.windows.data.lighting.apply
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.launch

/**
 * Instellingen > Verlichting (Apple: `VeyraLightSettingsView`, Google TV: `HueSettingsScreen`): Hue koppelen, een
 * ruimte kiezen en bepalen wat er gebeurt. De koppeling is vrijwillig en volledig te ontkoppelen. Er gaat geen beeld
 * van de pc af; de app praat rechtstreeks met de bridge op je eigen netwerk en stuurt alleen berekende lichtwaarden.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LightingSettingsSection() {
    val scope = rememberCoroutineScope()
    val credentials by HueLightStore.credentials.collectAsState()
    val settings by HueLightStore.settings.collectAsState()
    val configurations by HueLightStore.configurations.collectAsState()
    val lights by HueLightStore.lights.collectAsState()
    val scenes by HueLightStore.scenes.collectAsState()
    val busy by HueLightStore.isBusy.collectAsState()
    val storeError by HueLightStore.lastError.collectAsState()
    val found by HueLightStore.discovery.found.collectAsState()
    val searching by HueLightStore.discovery.isSearching.collectAsState()
    val phase by HueLightSession.phase.collectAsState()
    val sessionError by HueLightSession.lastError.collectAsState()
    val whenNote by HueLightSession.whenNote.collectAsState()
    val testDescription by HueLightSession.testDescription.collectAsState()
    val activeName by HueLightSession.activeConfigurationName.collectAsState()
    val fixed by HueLightSession.usesFixedColors.collectAsState()
    var healthNotice by remember { mutableStateOf(false) }
    var testRunning by remember { mutableStateOf(false) }
    var manualHost by remember { mutableStateOf("") }
    var leftoverTick by remember { mutableStateOf(0) }

    DisposableEffect(Unit) { onDispose { HueLightStore.discovery.stop() } }
    LaunchedEffect(credentials) {
        if (credentials != null && HueLightStore.configurations.value.isEmpty()) HueLightStore.refresh()
    }

    val selected = HueLightStore.selectedConfiguration
    val selectedLightIds = selected?.lightIds?.toSet().orEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (credentials == null) {
            SectionTitle("Philips Hue")
            Hint(
                "Veyra kan je Philips Hue-lampen rechtstreeks aansturen tijdens het kijken: bij films, series en live tv. " +
                    "De verbinding loopt via je eigen netwerk naar de bridge; er is geen Sync Box en geen externe dienst nodig.",
            )
            if (searching) Text("Zoeken op je netwerk…", color = Color.White, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                VeyraButton("Bridges zoeken", onClick = { HueLightStore.discovery.start() })
                if (busy) Text("Bezig…", color = VeyraColors.secondary, fontSize = 12.sp)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                found.forEach { bridge ->
                    VeyraChip(
                        text = "${bridge.name} (${bridge.host})",
                        selected = false,
                        onClick = { scope.launch { HueLightStore.pair(bridge.host) } },
                    )
                }
            }
            SectionTitle("Adres zelf invullen")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                VeyraTextField(
                    value = manualHost,
                    onValueChange = { manualHost = it.take(120) },
                    placeholder = "Bijvoorbeeld 192.168.1.20",
                    modifier = Modifier.weight(1f),
                )
                VeyraButton(
                    text = "Koppelen met dit adres",
                    onClick = {
                        val host = manualHost.trim()
                        if (host.isNotEmpty()) scope.launch { HueLightStore.pair(host) }
                    },
                )
            }
            storeError?.let { ErrorText(it) }
            Hint(
                "Druk op de ronde knop op de bridge zodra je op koppelen drukt. Veyra bewaart de sleutel in de Windows " +
                    "Credential Manager en gebruikt hem alleen voor jouw bridge.",
            )
        } else {
            SectionTitle("Bridge")
            val bridge = credentials
            Text("Gekoppeld met ${bridge?.host}", color = VeyraColors.cyan, fontSize = 13.sp)
            if (lights.isNotEmpty()) Text("${lights.size} lampen gevonden.", color = VeyraColors.secondary, fontSize = 12.sp)
            // Zonder kleur volgt alleen de helderheid, en dat is iets anders dan wat de rest van het scherm belooft; zeg dat eerlijk.
            val colorOk = selected == null || lights.any { it.id in selectedLightIds && it.supportsColor }
            if (!colorOk) {
                Hint("In deze ruimte zitten alleen lampen zonder kleur. Ze kunnen wel meekleuren in helderheid, niet in kleur.")
            }
            if (busy) Text("Bijwerken…", color = Color.White, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                VeyraButton("Lampen en ruimtes bijwerken", onClick = { scope.launch { HueLightStore.refresh() } })
                VeyraButton("Ontkoppelen", onClick = { HueLightStore.unpair() })
            }
            storeError?.let { ErrorText(it) }

            SectionTitle("Wat er meedoet")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                VeyraChip(
                    text = if (settings.isEnabled) "Automatisch starten bij afspelen: aan" else "Automatisch starten bij afspelen: uit",
                    selected = settings.isEnabled,
                    onClick = {
                        if (!settings.isEnabled && !settings.hasShownHealthNotice) healthNotice = true
                        else HueLightStore.update { it.copy(isEnabled = !it.isEnabled) }
                    },
                )
                VeyraChip(
                    text = "Lampen aan bij openen, uit bij sluiten",
                    selected = settings.turnsOnAtLaunch,
                    onClick = {
                        val next = !settings.turnsOnAtLaunch
                        HueLightStore.update { it.copy(turnsOnAtLaunch = next) }
                        // Meteen laten zien dat het werkt (Apple: lightUpAtLaunch na het aanzetten).
                        if (next) HueLightStore.lightUpAtLaunchAsync()
                    },
                )
            }
            if (healthNotice) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Licht kan ongemakkelijk zijn", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Hint(
                        "Sommige lichtpatronen kunnen hoofdpijn, migraine of bij gevoelige personen een epileptische reactie " +
                            "veroorzaken. Stop onmiddellijk met de functie als je je ongemakkelijk voelt. Veyra is geen product van Signify.",
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VeyraButton(
                            "Ik begrijp het",
                            onClick = {
                                HueLightStore.update { it.copy(hasShownHealthNotice = true, isEnabled = true) }
                                healthNotice = false
                            },
                        )
                        VeyraChip("Annuleren", onClick = { healthNotice = false })
                    }
                }
            }
            if (configurations.isEmpty()) {
                Hint("Deze bridge heeft nog geen entertainmentruimte. Maak er één in de Hue-app en kom hier terug.")
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    configurations.forEach { configuration ->
                        val detail = if (configuration.channels.isEmpty()) "Geen kanalen" else "${configuration.channels.size} kanalen"
                        VeyraChip(
                            text = "${configuration.name} · $detail",
                            selected = selected?.id == configuration.id,
                            onClick = { HueLightStore.update { it.copy(configurationId = configuration.id) } },
                        )
                    }
                }
            }
            Hint(
                "Alleen de lampen in deze ruimte worden overgenomen. Lampen daarbuiten blijven ongemoeid. Dit geldt voor films, " +
                    "series en live tv, ook als je van zender wisselt.",
            )

            SectionTitle("Kleuren")
            ChoiceRow(
                "Beeldkleuren volgen",
                selected = settings.followsPicture,
                onClick = { HueLightStore.update { it.copy(followsPicture = !it.followsPicture) } },
            )
            if (settings.followsPicture) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HueAmbientProfile.entries.forEach { profile ->
                        VeyraChip(
                            text = "${profile.title} · ${profile.detail}",
                            selected = settings.activeProfile == profile,
                            onClick = { HueLightStore.update { it.apply(profile) } },
                        )
                    }
                }
                Text("Intensiteit", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HueLevel.entries.forEach { level ->
                        VeyraChip(
                            text = level.title,
                            selected = HueLevel.nearest(settings.intensity) == level,
                            onClick = { HueLightStore.update { it.copy(intensity = level.value) } },
                        )
                    }
                }
                Text("Maximale helderheid", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HueLevel.entries.forEach { level ->
                        VeyraChip(
                            text = level.title,
                            selected = HueLevel.nearest(settings.maxBrightness) == level,
                            onClick = { HueLightStore.update { it.copy(maxBrightness = level.value) } },
                        )
                    }
                }
            } else {
                Hint("De lampen gaan naar een vaste, warme filmkleur zolang je kijkt.")
            }
            Hint("Zonder beeldanalyse blijft de lampstand vast. Op toestellen waar het beeld niet veilig te lezen is, gebruikt Veyra automatisch deze stand.")

            SectionTitle("Wanneer")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HueWhenMode.entries.forEach { mode ->
                    VeyraChip(
                        text = mode.title,
                        selected = settings.whenMode == mode,
                        onClick = { HueLightStore.update { it.copy(whenMode = mode) } },
                    )
                }
            }
            whenNote?.let { Hint(it) }
            Hint(
                "Als het donker is gebruikt de daglichtsensor van de bridge (de locatie uit de Hue-app). Lichtsensor in de kamer " +
                    "gebruikt de lichtsensor van een Hue-bewegingsmelder; die meet de kamer zelf. Heeft de bridge de gekozen sensor " +
                    "niet, dan geldt de andere sensor en daarna het tijdschema. Overdag blijven je lampen met rust.",
            )
            if (settings.whenMode != HueWhenMode.Always) {
                val range = "${HueDarkness.timeText(settings.scheduleStart)} tot ${HueDarkness.timeText(settings.scheduleEnd)}"
                Text(
                    if (settings.whenMode == HueWhenMode.Schedule) "De verlichting doet mee van $range."
                    else "Zonder sensor doet de verlichting mee van $range.",
                    color = VeyraColors.cyan,
                    fontSize = 13.sp,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VeyraChip(
                        "Vanaf: ${HueDarkness.timeText(settings.scheduleStart)} · uur",
                        onClick = { HueLightStore.update { it.copy(scheduleStart = HueDarkness.stepHour(it.scheduleStart)) } },
                    )
                    VeyraChip(
                        "Vanaf: ${HueDarkness.timeText(settings.scheduleStart)} · kwartier",
                        onClick = { HueLightStore.update { it.copy(scheduleStart = HueDarkness.stepQuarter(it.scheduleStart)) } },
                    )
                    VeyraChip(
                        "Tot: ${HueDarkness.timeText(settings.scheduleEnd)} · uur",
                        onClick = { HueLightStore.update { it.copy(scheduleEnd = HueDarkness.stepHour(it.scheduleEnd)) } },
                    )
                    VeyraChip(
                        "Tot: ${HueDarkness.timeText(settings.scheduleEnd)} · kwartier",
                        onClick = { HueLightStore.update { it.copy(scheduleEnd = HueDarkness.stepQuarter(it.scheduleEnd)) } },
                    )
                }
                Hint("Druk op uur of kwartier om de tijd stap voor stap te zetten.")
            }

            SectionTitle("Bij pauzeren")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HuePauseBehavior.entries.forEach { behavior ->
                    VeyraChip(
                        text = behavior.title,
                        selected = settings.pauseBehavior == behavior,
                        onClick = { HueLightStore.update { it.copy(pauseBehavior = behavior) } },
                    )
                }
            }

            SectionTitle("Na het kijken")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HueRestoreBehavior.entries.forEach { behavior ->
                    VeyraChip(
                        text = behavior.title,
                        selected = settings.restoreBehavior == behavior,
                        onClick = { HueLightStore.update { it.copy(restoreBehavior = behavior) } },
                    )
                }
            }
            if (settings.restoreBehavior == HueRestoreBehavior.Scene) {
                if (scenes.isEmpty()) Hint("Deze bridge heeft nog geen scènes.")
                else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        scenes.forEach { scene ->
                            VeyraChip(
                                text = scene.name,
                                selected = settings.restoreSceneId == scene.id,
                                onClick = { HueLightStore.update { it.copy(restoreSceneId = scene.id) } },
                            )
                        }
                    }
                }
            }
            if (settings.restoreBehavior == HueRestoreBehavior.Automation) {
                Hint(
                    "Veyra activeert de slimme scène van de Hue-app (zoals natuurlijk licht) die voor deze lampen actief was, zodat " +
                        "de automatisering weer overneemt. Was er geen, dan zet Veyra de oude verlichting terug.",
                )
            } else {
                Hint(
                    "Veyra zet de lampwaarden terug zoals ze stonden: aan of uit, helderheid en kleur of temperatuur. Een lopende " +
                        "Hue-automatisering of dynamische scène kan de bridge niet hervatten; kies daarvoor een scène die na het kijken wordt geactiveerd.",
                )
            }

            SectionTitle("Testen")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                VeyraButton(
                    text = "Lichtsynchronisatie testen (6 seconden)",
                    enabled = !testRunning,
                    onClick = {
                        if (!testRunning) {
                            testRunning = true
                            scope.launch {
                                HueLightSession.runDiagnostic(6)
                                testRunning = false
                            }
                        }
                    },
                )
                VeyraButton(
                    text = "Lampen één voor één controleren",
                    enabled = !testRunning,
                    onClick = {
                        if (!testRunning) {
                            testRunning = true
                            scope.launch {
                                HueLightSession.runDiagnostic(pattern = HueTestPattern.LampByLamp)
                                testRunning = false
                            }
                        }
                    },
                )
            }
            testDescription?.let { Text(it, color = VeyraColors.cyan, fontSize = 13.sp) }
            if (phase.isRunning) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    VeyraButton("Lichtsynchronisatie stoppen", onClick = { HueLightSession.stopByViewer() })
                    activeName?.let { Text("Bezig in $it", color = VeyraColors.cyan, fontSize = 12.sp) }
                }
                if (fixed) Hint("Vaste filmkleur: dit beeld is niet te lezen.")
            }
            sessionError?.let { ErrorText(it) }
            if (HueLightSession.hasLeftover || leftoverTick < 0) {
                VeyraButton(
                    text = "Vorige verlichting alsnog terugzetten",
                    onClick = {
                        scope.launch {
                            HueLightSession.restoreLeftover()
                            leftoverTick++
                        }
                    },
                )
            }
            Hint(
                "De test stuurt een paar seconden een rustige kleurwisseling naar de gekozen ruimte en zet daarna de oude toestand " +
                    "terug. Zo zie je meteen of de bridge meedoet, zonder een film te starten.",
            )
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun ChoiceRow(text: String, selected: Boolean, onClick: () -> Unit) {
    VeyraChip(text = if (selected) "$text: aan" else "$text: uit", selected = selected, onClick = onClick)
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Hint(text: String) {
    Text(text, color = VeyraColors.secondary, fontSize = 12.sp)
}

@Composable
private fun ErrorText(text: String) {
    Text(text, color = Color(0xFFFF6B6B), fontSize = 12.sp)
}
