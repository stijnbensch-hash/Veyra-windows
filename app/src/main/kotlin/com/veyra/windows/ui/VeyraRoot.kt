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
import com.veyra.windows.data.servers.FormatFilters
import com.veyra.windows.data.servers.FormatFiltersStore
import com.veyra.windows.data.servers.LibraryItem
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.data.servers.ServerStore
import com.veyra.windows.data.servers.SourceOrderStore
import com.veyra.windows.data.servers.SourceResolver
import com.veyra.windows.theme.VeyraBackground
import com.veyra.windows.theme.VeyraTheme
import com.veyra.windows.ui.screens.CatalogScreen
import com.veyra.windows.ui.screens.DetailScreen
import com.veyra.windows.ui.screens.HomeScreen
import com.veyra.windows.ui.screens.LibraryScreen
import com.veyra.windows.ui.screens.PlaceholderScreen
import com.veyra.windows.ui.screens.SearchScreen
import com.veyra.windows.ui.screens.SeriesEpisodesScreen
import com.veyra.windows.ui.screens.SettingsScreen
import com.veyra.windows.ui.screens.SourceSelectionScreen

@Composable
fun VeyraRoot() {
    val settingsStore = remember { SettingsStore() }
    val serverStore = remember { ServerStore() }
    val filterStore = remember { FormatFiltersStore() }
    val sourceOrderStore = remember { SourceOrderStore() }
    val sourceResolver = remember { SourceResolver() }
    var settings by remember { mutableStateOf(settingsStore.load()) }
    var accounts by remember { mutableStateOf(serverStore.load()) }
    var formatFilters by remember { mutableStateOf(filterStore.load()) }
    var destination by remember { mutableStateOf(VeyraDestination.Home) }
    var detail by remember { mutableStateOf<CatalogItem?>(null) }
    var selection by remember { mutableStateOf<PlaybackTarget?>(null) }
    var librarySeries by remember { mutableStateOf<Pair<LibraryItem, MediaServerAccount>?>(null) }
    val client = remember(settings.tmdbReadAccessToken, settings.language, settings.region) {
        TmdbClient(
            token = settings.tmdbReadAccessToken,
            language = settings.language,
            region = settings.region,
        )
    }
    val openItem: (CatalogItem) -> Unit = {
        librarySeries = null
        selection = null
        detail = it
    }
    val openSettings: () -> Unit = {
        detail = null
        selection = null
        librarySeries = null
        destination = VeyraDestination.Settings
    }
    val updateAccounts: (List<MediaServerAccount>) -> Unit = { updated ->
        if (runCatching { serverStore.save(updated) }.isSuccess) {
            accounts = updated
            sourceResolver.forgetAll()
        }
    }
    val updateFormatFilters: (FormatFilters) -> Unit = { updated ->
        runCatching { filterStore.save(updated) }
        formatFilters = updated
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
                        selection = null
                        librarySeries = null
                    },
                )
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    val selectedSource = selection
                    val selectedSeries = librarySeries
                    val selectedItem = detail
                    when {
                        selectedSource != null -> SourceSelectionScreen(
                            target = selectedSource,
                            accounts = accounts,
                            formatFilters = formatFilters,
                            sourceOrderStore = sourceOrderStore,
                            resolver = sourceResolver,
                            onBack = { selection = null },
                            onOpenSettings = openSettings,
                        )
                        selectedSeries != null -> SeriesEpisodesScreen(
                            series = selectedSeries.first,
                            account = selectedSeries.second,
                            onBack = { librarySeries = null },
                            onEpisode = { series, episode ->
                                selection = PlaybackTarget.libraryEpisode(series, episode)
                            },
                        )
                        selectedItem != null -> DetailScreen(
                            item = selectedItem,
                            accounts = accounts,
                            resolver = sourceResolver,
                            onBack = { detail = null },
                            onOpenSettings = openSettings,
                            onSelectSources = { item -> selection = PlaybackTarget.catalog(item) },
                            onSelectEpisode = { catalog, episode ->
                                selection = PlaybackTarget.catalogEpisode(catalog, episode)
                            },
                        )
                        else -> when (destination) {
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
                            VeyraDestination.Library -> LibraryScreen(
                                accounts = accounts,
                                onOpenSettings = openSettings,
                                onOpenMovie = { movie -> selection = PlaybackTarget.libraryMovie(movie) },
                                onOpenSeries = { series, account -> librarySeries = series to account },
                            )
                            VeyraDestination.Search -> SearchScreen(
                                client = client,
                                onOpenSettings = openSettings,
                                onOpenItem = openItem,
                            )
                            VeyraDestination.Settings -> SettingsScreen(
                                settings = settings,
                                settingsPath = settingsStore.path.toString(),
                                serverStorePath = serverStore.path.toString(),
                                accounts = accounts,
                                onAccountsChange = updateAccounts,
                                formatFilters = formatFilters,
                                onFormatFiltersChange = updateFormatFilters,
                                sourceOrderStore = sourceOrderStore,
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
