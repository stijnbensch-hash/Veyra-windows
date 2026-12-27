package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraLoading
import com.veyra.windows.ui.VeyraScreenHeader
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private sealed interface SearchLoad {
    object Idle : SearchLoad
    object Loading : SearchLoad
    data class Ready(val items: List<CatalogItem>) : SearchLoad
    data class Failed(val message: String) : SearchLoad
}

/**
 * Zoeken in TMDB (`search/multi`), de eerste zoekfunctie van de Windows-app. Zoeken in je eigen
 * bibliotheek, in je gevolgde programma's en in live kanalen volgt zodra die bronnen er zijn (reeks 2/5).
 */
@Composable
fun SearchScreen(
    client: TmdbClient,
    onOpenSettings: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    privacy: PrivacyGate? = null,
) {
    var query by remember { mutableStateOf("") }
    var state by remember(client) { mutableStateOf<SearchLoad>(SearchLoad.Idle) }

    LaunchedEffect(query, client) {
        val text = query.trim()
        if (!client.hasToken || text.length < 2) {
            state = SearchLoad.Idle
            return@LaunchedEffect
        }
        delay(350)
        state = SearchLoad.Loading
        state = try {
            SearchLoad.Ready(client.search(text))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            SearchLoad.Failed(error.message ?: "Zoeken lukte niet.")
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = ScreenPadding)) {
        Spacer(Modifier.height(ScreenPadding))
        VeyraScreenHeader("Zoeken", "Zoek films en series in TMDB.")
        Spacer(Modifier.height(16.dp))
        if (!client.hasToken) {
            VeyraEmptyState(
                title = "Verbind TMDB",
                message = "Zoeken in TMDB werkt zodra je je TMDB API Read Access Token in Instellingen hebt gezet.",
                modifier = Modifier.widthIn(max = 640.dp),
            ) {
                VeyraButton("Naar Instellingen", onOpenSettings)
            }
            return
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            VeyraTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Titel van een film of serie",
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
            )
            if (state is SearchLoad.Loading) {
                Text("Zoeken…", color = VeyraColors.secondary, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(18.dp))
        when (val current = state) {
            SearchLoad.Idle -> Text(
                text = "Typ minstens twee letters.",
                color = VeyraColors.secondary,
                fontSize = 14.sp,
            )
            SearchLoad.Loading -> VeyraLoading("Zoeken…")
            is SearchLoad.Failed -> VeyraEmptyState(
                title = "Zoeken lukte niet",
                message = current.message,
                modifier = Modifier.widthIn(max = 640.dp),
            )
            is SearchLoad.Ready -> {
                val visible = PrivacyFilter.visibleCatalog(current.items, privacy)
                if (visible.isEmpty()) {
                    Text(
                        text = "Geen titels gevonden voor “${query.trim()}”.",
                        color = VeyraColors.secondary,
                        fontSize = 14.sp,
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
