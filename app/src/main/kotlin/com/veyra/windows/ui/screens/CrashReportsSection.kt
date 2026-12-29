package com.veyra.windows.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.diagnostics.CrashReportStore
import com.veyra.windows.data.diagnostics.CrashReportUploader
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.VeyraButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * De crashrapporten die de Windows-app op deze pc bewaart (Apple: de crashrapportweergave in
 * Privacy). Je kunt het laatste rapport lezen, kopiëren en wissen; versturen gebeurt alleen met
 * de opt-in van de technische metingen aan.
 */
@Composable
fun CrashReportsContent(
    store: CrashReportStore = remember { CrashReportStore() },
    optedIn: Boolean = false,
) {
    var revision by remember { mutableIntStateOf(0) }
    val reports = remember(revision) { store.reports() }
    var show by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(optedIn, revision) {
        if (optedIn && reports.isNotEmpty()) {
            withContext(Dispatchers.IO) { runCatching { CrashReportUploader(store).sendPending(true) } }
        }
    }

    Text(
        text = "Als de app onverwacht stopt, bewaart Veyra hier het rapport: de uitzondering, de stapel en de versie. Alleen met de opt-in hierboven gaat dat bij de volgende start naar Cortex, zonder titel, adres of token. Je kunt het rapport altijd zelf bekijken, kopiëren of wissen.",
        style = MaterialTheme.typography.body2,
        color = VeyraColors.secondary,
    )
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        VeyraButton(
            text = if (show) "Rapport verbergen" else "Laatste rapport bekijken",
            prominent = false,
            enabled = reports.isNotEmpty(),
            onClick = { show = !show; copied = false },
        )
        VeyraButton(
            text = if (copied) "Gekopieerd" else "Kopiëren",
            prominent = false,
            enabled = reports.isNotEmpty(),
            onClick = {
                val text = reports.firstOrNull()?.text ?: return@VeyraButton
                runCatching {
                    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
                    copied = true
                }
            },
        )
        VeyraButton(
            text = "Crashrapporten wissen",
            prominent = false,
            enabled = reports.isNotEmpty(),
            onClick = {
                store.removeAll()
                show = false
                copied = false
                revision += 1
            },
        )
    }
    Spacer(Modifier.height(8.dp))
    if (reports.isEmpty()) {
        Text(
            text = "Geen crashrapporten bewaard.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
        return
    }
    val latest = reports.first()
    val time = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.forLanguageTag("nl-NL"))
        .format(Instant.ofEpochMilli(latest.receivedAt).atZone(ZoneId.systemDefault()))
    Text(
        text = "${reports.size} bewaard · laatste $time · ${latest.exceptionType}",
        color = VeyraColors.faint,
        fontSize = 12.sp,
    )
    if (show) {
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .border(1.dp, VeyraFrame.resting, RoundedCornerShape(10.dp))
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            Text(
                text = latest.text,
                color = VeyraColors.secondary,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}
