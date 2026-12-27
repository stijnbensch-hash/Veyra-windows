package com.veyra.windows.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.AppInfo
import com.veyra.windows.data.updater.UpdateController
import com.veyra.windows.data.updater.UpdateUiState
import com.veyra.windows.data.updater.UpdaterLogic
import com.veyra.windows.theme.VeyraColors
import kotlinx.coroutines.launch

/** De smalle balk boven de inhoud als er een nieuwe versie klaarstaat (weg te klikken met Overslaan). */
@Composable
fun UpdateBanner(version: String, onOpen: () -> Unit, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(VeyraColors.cyan.copy(alpha = 0.10f))
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Nieuwe versie $version van Veyra is beschikbaar.",
            color = VeyraColors.ice,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
        )
        VeyraButton(text = "Bekijken", onClick = onOpen)
        VeyraChip(text = "Overslaan", onClick = onDismiss)
    }
}

/**
 * Het updategedeelte van Instellingen > Over: huidige versie, controleren bij GitHub Releases,
 * downloaden en stil bijwerken (zoals Strand voor Windows).
 */
@Composable
fun UpdaterSection(controller: UpdateController, onQuit: () -> Unit) {
    val state = controller.state
    val scope = rememberCoroutineScope()
    val busy = state is UpdateUiState.Checking || state is UpdateUiState.Downloading
    val version = controller.currentVersion

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Huidige versie: $version",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Reeks ${AppInfo.SERIES}",
                color = VeyraColors.faint,
                fontSize = 12.sp,
            )
        }

        Text(
            text = when (state) {
                UpdateUiState.Idle -> "Nog niet op een nieuwe versie gecontroleerd."
                UpdateUiState.Checking -> "Controleren op een nieuwe versie…"
                is UpdateUiState.UpToDate -> "Je hebt de nieuwste versie ($version)."
                is UpdateUiState.Available -> if (state.skipped) {
                    "Versie ${state.release.version} is beschikbaar (eerder overgeslagen)."
                } else {
                    "Versie ${state.release.version} is beschikbaar."
                }
                is UpdateUiState.NoInstaller -> "Versie ${state.release.version} staat klaar, maar er hangt nog geen Windows-installateur aan de release."
                is UpdateUiState.Downloading -> if (state.totalBytes > 0) {
                    "Installateur downloaden… ${UpdaterLogic.formatBytes(state.receivedBytes)} van ${UpdaterLogic.formatBytes(state.totalBytes)}"
                } else {
                    "Installateur downloaden… ${UpdaterLogic.formatBytes(state.receivedBytes)}"
                }
                is UpdateUiState.ReadyToInstall -> if (controller.canInstall) {
                    "De installateur (${state.installer.name}) is gedownload. De app sluit, installeert stil en start opnieuw op."
                } else {
                    "De installateur staat klaar in ${state.installer.parent}. Bijwerken kan alleen op Windows."
                }
                is UpdateUiState.Failed -> state.message
            },
            color = if (state is UpdateUiState.Failed) VeyraColors.red else VeyraColors.secondary,
            fontSize = 13.sp,
        )

        if (state is UpdateUiState.Downloading) {
            val fraction = if (state.totalBytes > 0) {
                (state.receivedBytes.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.10f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .background(VeyraColors.cyan),
                )
            }
        }

        if (state is UpdateUiState.Available) {
            Text(
                text = "Installateur: ${state.asset.name}" +
                    (state.asset.sizeBytes?.let { " (${UpdaterLogic.formatBytes(it)})" } ?: "") +
                    " · controlegetal " + if (state.asset.sha256 != null) "wordt gecontroleerd" else "niet meegeleverd",
                color = VeyraColors.faint,
                fontSize = 12.sp,
            )
            if (state.release.notes.isNotBlank()) {
                Text(
                    text = state.release.notes,
                    color = VeyraColors.secondary,
                    fontSize = 12.sp,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (state) {
                is UpdateUiState.Available -> {
                    VeyraButton(
                        text = "Bijwerken",
                        onClick = {
                            scope.launch {
                                controller.download()
                                if (controller.state is UpdateUiState.ReadyToInstall) {
                                    controller.installAndQuit(onQuit)
                                }
                            }
                        },
                    )
                    VeyraButton(text = "Releasepagina openen", onClick = { controller.openReleasePage(state.release) })
                    if (!state.skipped) {
                        VeyraChip(text = "Deze versie overslaan", onClick = { controller.skip(state.release) })
                    }
                }
                is UpdateUiState.ReadyToInstall -> {
                    VeyraButton(
                        text = "Installeren en opnieuw starten",
                        enabled = controller.canInstall,
                        onClick = { controller.installAndQuit(onQuit) },
                    )
                    VeyraButton(text = "Releasepagina openen", onClick = { controller.openReleasePage(state.release) })
                }
                is UpdateUiState.NoInstaller -> {
                    VeyraButton(text = "Releasepagina openen", onClick = { controller.openReleasePage(state.release) })
                    VeyraButton(
                        text = "Opnieuw controleren",
                        enabled = !busy,
                        onClick = { scope.launch { controller.check(manual = true) } },
                    )
                }
                else -> {
                    VeyraButton(
                        text = if (state is UpdateUiState.Checking) "Controleren…" else "Controleren op updates",
                        enabled = !busy,
                        onClick = { scope.launch { controller.check(manual = true) } },
                    )
                    if (state is UpdateUiState.Failed) {
                        VeyraButton(text = "Releasepagina openen", onClick = { controller.openReleasePage(null) })
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VeyraChip(
                text = if (controller.autoCheck) {
                    "Bij opstarten automatisch controleren: aan"
                } else {
                    "Bij opstarten automatisch controleren: uit"
                },
                selected = controller.autoCheck,
                onClick = { controller.changeAutoCheck(!controller.autoCheck) },
            )
            if (controller.skippedVersion != null) {
                VeyraChip(
                    text = "Overgeslagen versie (${controller.skippedVersion}) weer melden",
                    onClick = { controller.clearSkipped() },
                )
            }
        }

        Text(
            text = "De controle vraagt alleen de nieuwste uitgave op bij GitHub (${AppInfo.REPOSITORY}); er gaat niets naar een server van Veyra. Bijwerken downloadt de installateur, controleert het SHA-256-controlegetal en installeert stil met /qn /norestart.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
    }
}
