package com.veyra.windows.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.veyra.windows.data.AppSettings
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.SettingsStore
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.theme.VeyraBackground
import com.veyra.windows.theme.VeyraTheme
import com.veyra.windows.ui.screens.CatalogScreen
import com.veyra.windows.ui.screens.DetailScreen
import com.veyra.windows.ui.screens.HomeScreen
import com.veyra.windows.ui.screens.PlaceholderScreen
import com.veyra.windows.ui.screens.SearchScreen
import com.veyra.windows.ui.screens.SettingsScreen

@Composable
fun VeyraRoot() {
    val settingsStore = remember { SettingsStore() }
    var settings by remember { mutableStateOf(settingsStore.load()) }
    var destination by remember { mutableStateOf(VeyraDestination.Home) }
    var detail by remember { mutableStateOf<CatalogItem?>(null) }
    val client = remember(settings.tmdbReadAccessToken, settings.language, settings.region) {
        TmdbClient(
            token = settings.tmdbReadAccessToken,
            language = settings.language,
            region = settings.region,
        )
    }
    val openItem: (CatalogItem) -> Unit = { detail = it }
    val openSettings: () -> Unit = {
        detail = null
        destination = VeyraDestination.Settings
    }

    VeyraTheme {
        Box(Modifier.fillMaxSize()) {
            VeyraBackground()
            Row(Modifier.fillMaxSize()) {
                VeyraSidebar(
                    destination = destination,
                    onSelect = { selected ->
                        destination = selected
                        detail = null
                    },
                )
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    val selectedItem = detail
                    if (selectedItem != null) {
                        DetailScreen(item = selectedItem, onBack = { detail = null })
                    } else {
                        when (destination) {
                            VeyraDestination.Home -> HomeScreen(
                                client = client,
                                onOpenSettings = openSettings,
                                onOpenItem = openItem,
                            )
                            VeyraDestination.Movies -> CatalogScreen(
                                kind = MediaKind.Movie,
                                client = client,
                                onOpenSettings = openSettings,
                                onOpenItem = openItem,
                            )
                            VeyraDestination.Series -> CatalogScreen(
                                kind = MediaKind.Series,
                                client = client,
                                onOpenSettings = openSettings,
                                onOpenItem = openItem,
                            )
                            VeyraDestination.Search -> SearchScreen(
                                client = client,
                                onOpenSettings = openSettings,
                                onOpenItem = openItem,
                            )
                            VeyraDestination.Settings -> SettingsScreen(
                                settings = settings,
                                settingsPath = settingsStore.path.toString(),
                                onSave = { updated: AppSettings ->
                                    val ok = runCatching { settingsStore.save(updated) }.isSuccess
                                    if (ok) settings = updated
                                    ok
                                },
                                onBack = { destination = VeyraDestination.Home },
                            )
                            else -> PlaceholderScreen(destination)
                        }
                    }
                }
            }
        }
    }
}
