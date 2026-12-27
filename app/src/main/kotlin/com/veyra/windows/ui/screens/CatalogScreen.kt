package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraScreenHeader
import kotlinx.coroutines.CancellationException

private sealed interface CatalogLoad {
    object Loading : CatalogLoad
    data class Ready(val items: List<CatalogItem>) : CatalogLoad
    data class Failed(val message: String) : CatalogLoad
}

/**
 * Films of Series: hetzelfde raster als Apple's catalogus (posters, 2:3), gevuld uit TMDB's
 * `popular`-lijst. Meer laden, filters per streamingdienst/genre en sortering volgen in reeks 2.
 */
@Composable
fun CatalogScreen(
    kind: MediaKind,
    client: TmdbClient,
    onOpenSettings: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    privacy: PrivacyGate? = null,
) {
    val title = if (kind == MediaKind.Movie) "Films" else "Series"
    val subtitle = if (kind == MediaKind.Movie) {
        "Populaire films uit TMDB."
    } else {
        "Populaire series uit TMDB."
    }

    if (!client.hasToken) {
        Box(Modifier.fillMaxSize().padding(ScreenPadding)) {
            Column(Modifier.widthIn(max = 640.dp)) {
                VeyraScreenHeader(title, subtitle)
                Spacer(Modifier.height(18.dp))
                VeyraEmptyState(
                    title = "Verbind TMDB",
                    message = "Deze catalogus leest uit TMDB. Stel eerst je TMDB API Read Access Token in.",
                ) {
                    VeyraButton("Naar Instellingen", onOpenSettings)
                }
            }
        }
        return
    }

    var attempt by remember(kind, client) { mutableIntStateOf(0) }
    var state by remember(kind, client) { mutableStateOf<CatalogLoad>(CatalogLoad.Loading) }
    LaunchedEffect(kind, client, attempt) {
        state = CatalogLoad.Loading
        state = try {
            val items = if (kind == MediaKind.Movie) client.popularMovies() else client.popularSeries()
            CatalogLoad.Ready(items)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            CatalogLoad.Failed(error.message ?: "De catalogus kon niet worden geladen.")
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = ScreenPadding)) {
        Spacer(Modifier.height(ScreenPadding))
        VeyraScreenHeader(title, subtitle)
        Spacer(Modifier.height(18.dp))
        when (val current = state) {
            CatalogLoad.Loading -> VeyraLoading("Catalogus laden…")
            is CatalogLoad.Failed -> VeyraEmptyState(
                title = "Geen verbinding",
                message = current.message,
                modifier = Modifier.widthIn(max = 640.dp),
            ) {
                VeyraButton("Opnieuw proberen", { attempt += 1 })
            }
            is CatalogLoad.Ready -> {
                val visible = PrivacyFilter.visibleCatalog(current.items, privacy)
                if (visible.isEmpty()) {
                    VeyraEmptyState(
                        title = "Nog niets te zien",
                        message = "TMDB gaf voor deze lijst geen titels terug.",
                        modifier = Modifier.widthIn(max = 640.dp),
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 148.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = ScreenPadding),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        items(items = visible, key = { it.key }) { item ->
                            PosterCard(item = item, onClick = { onOpenItem(item) })
                        }
                    }
                }
            }
        }
    }
}
