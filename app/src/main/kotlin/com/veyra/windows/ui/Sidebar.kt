package com.veyra.windows.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.veyra.windows.theme.VeyraFrame

/**
 * Dezelfde indeling en volgorde als Apple's macOS-zijbalk (`MacContentView.sidebarSections`):
 * Home, Films, Series, Favorieten, Geschiedenis, Sport, Live TV, Zoeken en Instellingen, met
 * onderaan de acties Muziek, Podcasts, Vraag Veyra en Verras me. De extra Windows-pagina's
 * (Veyra Now, Kijklijst, Bibliotheek, Collecties, Trakt, Simkl en Sociaal) staan in een eigen
 * groep eronder zodat ze bereikbaar blijven.
 */
private val AppleSidebarDestinations = listOf(
    VeyraDestination.Home,
    VeyraDestination.Movies,
    VeyraDestination.Series,
    VeyraDestination.Favorites,
    VeyraDestination.History,
    VeyraDestination.Sports,
    VeyraDestination.Live,
    VeyraDestination.Search,
    VeyraDestination.Settings,
)

private val ExtraDestinations = listOf(
    VeyraDestination.Now,
    VeyraDestination.Watchlist,
    VeyraDestination.Library,
    VeyraDestination.Collections,
    VeyraDestination.Trakt,
    VeyraDestination.Simkl,
    VeyraDestination.Social,
)

private val ActionDestinations = listOf(
    VeyraDestination.Music,
    VeyraDestination.Podcasts,
    VeyraDestination.Ask,
    VeyraDestination.Surprise,
)

@Composable
fun VeyraSidebar(
    destination: VeyraDestination,
    onSelect: (VeyraDestination) -> Unit,
    modifier: Modifier = Modifier,
    privacyLocked: Boolean = false,
    hasPrivacyPin: Boolean = false,
    onPrivacyAction: () -> Unit = {},
) {
    // Geen eigen achtergrond: de VeyraBackground van het venster schijnt erdoorheen, net als
    // in Apple's zijbalk (`List` met `.scrollContentBackground(.hidden)` boven `VeyraBackground`).
    // Alleen de dunne scheidslijn rechts (Apple: `Divider().opacity(0.4)`) blijft over.
    Column(
        modifier = modifier
            .width(220.dp)
            .fillMaxHeight()
            .drawBehind {
                drawRect(
                    color = Color.White.copy(alpha = 0.07f),
                    topLeft = Offset(size.width - 1.dp.toPx(), 0f),
                    size = Size(1.dp.toPx(), size.height),
                )
            },
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            AppleSidebarDestinations.forEach { item ->
                VeyraNavItem(
                    icon = item.icon,
                    label = item.title,
                    selected = destination == item,
                    onClick = { onSelect(item) },
                )
            }
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.08f)),
            )
            Spacer(Modifier.height(10.dp))
            ExtraDestinations.forEach { item ->
                VeyraNavItem(
                    icon = item.icon,
                    label = item.title,
                    selected = destination == item,
                    onClick = { onSelect(item) },
                )
            }
        }
        Column(
            modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (hasPrivacyPin || privacyLocked) {
                VeyraChip(
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 6.dp),
                    text = when {
                        privacyLocked && hasPrivacyPin -> "Ontgrendelen"
                        privacyLocked -> "Privé"
                        else -> "Vergrendelen"
                    },
                    selected = privacyLocked,
                    onClick = onPrivacyAction,
                )
            }
            ActionDestinations.forEach { item ->
                VeyraNavItem(
                    icon = item.icon,
                    label = item.title,
                    selected = destination == item,
                    onClick = { onSelect(item) },
                )
            }
        }
    }
}
