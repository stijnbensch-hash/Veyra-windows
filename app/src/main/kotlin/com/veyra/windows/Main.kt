package com.veyra.windows

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import com.veyra.windows.data.lighting.HueLightStore
import com.veyra.windows.data.updater.SquirrelLifecycle
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import com.veyra.windows.theme.VeyraAppIcon
import com.veyra.windows.ui.LaunchAnimation
import com.veyra.windows.ui.VeyraRoot

fun main(args: Array<String>) {
    // Squirrel.Windows/Velopack start de app na installeren, bijwerken of verwijderen één keer met
    // een haakvlag; die handelt de verpakking af, daarna sluit de app netjes af. De eerste start
    // (--squirrel-firstrun) en een gewone start openen gewoon het venster.
    if (SquirrelLifecycle.shouldExit(args)) return

    application {
        val windowState = rememberWindowState(width = 1440.dp, height = 900.dp)
        var homeReady by remember { mutableStateOf(false) }
        // Zoals Apple's `GeneralSettingsDefaults.showsStartupAnimation()`: zonder openingsanimatie
        // toont de app meteen Home en bouwt ze geen verborgen animatielaag op.
        val showsStartupAnimation = remember { runCatching { SettingsStore().load().startupAnimation }.getOrDefault(true) }
        var splashDone by remember { mutableStateOf(!showsStartupAnimation) }
        // Philips Hue: bij sluiten de lampen van de gekozen ruimte uit zetten als de gebruiker "Lampen aan bij openen,
        // uit bij sluiten" aanzette. Kort begrensd: het venster mag niet lang blijven hangen op een trage bridge.
        val quit: () -> Unit = {
            runBlocking {
                withTimeoutOrNull(2_500) { runCatching { HueLightStore.lightsOffAtClose() } }
            }
            exitApplication()
        }
        Window(
            onCloseRequest = quit,
            title = AppInfo.NAME,
            icon = painterResource("icons/veyra-icon-256.png"),
            state = windowState,
        ) {
            LaunchedEffect(Unit) {
                VeyraAppIcon.applyToWindow(window)
                VeyraAppIcon.applyToTaskbar()
            }
            Box(Modifier.fillMaxSize()) {
                VeyraRoot(
                    onActivateWindow = {
                        window.toFront()
                        window.requestFocus()
                    },
                    onToggleFullscreen = {
                        windowState.placement = if (windowState.placement == WindowPlacement.Fullscreen) {
                            WindowPlacement.Floating
                        } else {
                            WindowPlacement.Fullscreen
                        }
                    },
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
