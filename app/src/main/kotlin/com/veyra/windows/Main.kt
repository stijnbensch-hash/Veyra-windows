package com.veyra.windows

import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitCancellation
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.veyra.windows.data.AppInfo
import com.veyra.windows.data.SettingsStore
import com.veyra.windows.data.diagnostics.CrashReportStore
import com.veyra.windows.data.diagnostics.CrashReportUploader
import com.veyra.windows.data.diagnostics.CrashReporter
import com.veyra.windows.data.home.UserActivity
import com.veyra.windows.data.lighting.HueLightStore
import com.veyra.windows.data.updater.SquirrelLifecycle
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import com.veyra.windows.theme.VeyraAppIcon
import com.veyra.windows.ui.LaunchAnimation
import com.veyra.windows.ui.VeyraRoot

fun main(args: Array<String>) {
    // Squirrel.Windows/Velopack start de app na installeren, bijwerken of verwijderen één keer met
    // een haakvlag; die handelt de verpakking af, daarna sluit de app netjes af. De eerste start
    // (--squirrel-firstrun) en een gewone start openen gewoon het venster.
    if (SquirrelLifecycle.shouldExit(args)) return

    // Crashrapportage (Apple: `VeyraCrashCapture` + `VeyraCrashUploader`, W872): vang een
    // onafgevangen uitzondering, bewaar het rapport op deze pc en werk bij de volgende start de
    // rapporten af die nog niet aankwamen, alleen met de opt-in van de technische metingen aan.
    CrashReportStore().let { store ->
        CrashReporter.install(store)
        Thread({
            runCatching {
                val optedIn = SettingsStore().load().technicalMeasurements
                CrashReportUploader(store).sendPending(optedIn)
            }
        }, "veyra-crash-upload").apply {
            isDaemon = true
            start()
        }
    }

    application {
        val windowState = rememberWindowState(width = 1440.dp, height = 900.dp)
        var homeReady by remember { mutableStateOf(false) }
        // Zoals Apple's `GeneralSettingsDefaults.showsStartupAnimation()`: zonder openingsanimatie
        // toont de app meteen Home en bouwt ze geen verborgen animatielaag op.
        val showsStartupAnimation = remember { runCatching { SettingsStore().load().startupAnimation }.getOrDefault(true) }
        var splashDone by remember { mutableStateOf(!showsStartupAnimation) }
        // De speler moet weten of het venster écht systeem-volledig scherm staat (op de tv of monitor
        // waar het venster staat), niet alleen of de knop is ingedrukt; zo kan één toets F11/Esc het
        // volledige scherm weer verlaten in plaats van de film te sluiten.
        var isFullscreen by remember { mutableStateOf(false) }
        LaunchedEffect(windowState.placement) {
            isFullscreen = windowState.placement == WindowPlacement.Fullscreen
        }
        // Het kleine speelvenster ("Beeld in beeld" op de Mac): dezelfde speler, klein en altijd bovenop.
        var floating by remember { mutableStateOf(false) }
        // Philips Hue: bij sluiten de lampen van de gekozen ruimte uit zetten als de gebruiker "Lampen aan bij openen,
        // uit bij sluiten" aanzette. Kort begrensd: het venster mag niet lang blijven hangen op een trage bridge.
        val quit: () -> Unit = {
            runBlocking {
                withTimeoutOrNull(2_500) { runCatching { HueLightStore.lightsOffAtClose() } }
            }
            exitApplication()
        }
        // Geen systeemwerkbalk meer: net als de Mac-app (`MacWindowChrome` verbergt de titelbalk) tekent
        // Veyra zelf de knoppenrij bovenaan (`VeyraChromeBar`), met de drie vensterknoppen, de menuknop
        // en de terugknop. Compose 1.12 laat zo'n onversierde vensterrand vanaf de randen verslepen en
        // vergroten; slepen aan de knoppenrij doet `VeyraRoot` via `onMoveWindow`.
        Window(
            onCloseRequest = quit,
            title = AppInfo.NAME,
            icon = painterResource("icons/veyra-icon-256.png"),
            state = windowState,
            undecorated = true,
            alwaysOnTop = floating,
        ) {
            LaunchedEffect(Unit) {
                VeyraAppIcon.applyToWindow(window)
                VeyraAppIcon.applyToTaskbar()
                window.minimumSize = MAIN_WINDOW_MINIMUM
            }
            LaunchedEffect(floating) {
                if (!floating) return@LaunchedEffect
                val placement = windowState.placement
                if (placement != WindowPlacement.Floating) {
                    windowState.placement = WindowPlacement.Floating
                    // Windows zet eerst de oude maat terug; pas daarna mag het venster klein worden.
                    delay(200)
                }
                val size = windowState.size
                val position = windowState.position
                try {
                    window.minimumSize = java.awt.Dimension(320, 180)
                    windowState.size = DpSize(480.dp, 270.dp)
                    windowState.position = WindowPosition(Alignment.BottomEnd)
                    awaitCancellation()
                } finally {
                    windowState.size = size
                    windowState.position = position
                    window.minimumSize = MAIN_WINDOW_MINIMUM
                    windowState.placement = placement
                }
            }
            // Terug uit de achtergrond begint de hero opnieuw met alleen het beeld, zoals Apple bij
            // `didEnterBackground`/`willEnterForeground` (`VeyraHeroStageStore.reopened`): anders
            // staat de knop er bij het terugkomen nog en vloeit hij dan pas weg.
            DisposableEffect(window) {
                val listener = object : WindowAdapter() {
                    override fun windowLostFocus(e: WindowEvent?) = UserActivity.reopened()
                    override fun windowGainedFocus(e: WindowEvent?) = UserActivity.reopened()
                }
                window.addWindowFocusListener(listener)
                onDispose { window.removeWindowFocusListener(listener) }
            }
            Box(Modifier.fillMaxSize()) {
                VeyraRoot(
                    onActivateWindow = {
                        window.toFront()
                        window.requestFocus()
                    },
                    isFullscreen = isFullscreen,
                    isFloating = floating,
                    onFloatingChange = { floating = it },
                    onToggleFullscreen = {
                        windowState.placement = if (windowState.placement == WindowPlacement.Fullscreen) {
                            WindowPlacement.Floating
                        } else {
                            WindowPlacement.Fullscreen
                        }
                    },
                    onMoveWindow = { dx, dy ->
                        if (windowState.placement == WindowPlacement.Floating) {
                            window.setLocation(window.x + dx.toInt(), window.y + dy.toInt())
                        }
                    },
                    onMinimizeWindow = { window.isMinimized = true },
                    onToggleMaximizeWindow = {
                        windowState.placement = if (windowState.placement == WindowPlacement.Maximized) {
                            WindowPlacement.Floating
                        } else {
                            WindowPlacement.Maximized
                        }
                    },
                    windowMaximized = windowState.placement == WindowPlacement.Maximized,
                    windowVisible = !windowState.isMinimized,
                    onQuitApplication = quit,
                    onHomeReady = { homeReady = true },
                )
                if (!splashDone) {
                    LaunchAnimation(
                        isHomeReady = homeReady,
                        onFinished = { splashDone = true },
                    )
                }
            }
        }
    }
}

/** Kleinste maat van Apple's Mac-venster (`VeyraMacApp.swift`: minWidth 1000, minHeight 650). */
private val MAIN_WINDOW_MINIMUM = java.awt.Dimension(1000, 650)
