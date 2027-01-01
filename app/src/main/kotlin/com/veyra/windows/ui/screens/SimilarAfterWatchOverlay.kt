package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.VeyraButton

/** Wat het venster "Vergelijkbaar" na het kijken toont (Apple: `VeyraSimilarAfterWatch.Suggestion`). */
data class AfterWatchSuggestion(
    val title: String,
    val picks: List<CatalogItem>,
)

/**
 * Het venster "Klaar met <titel>" na een uitgekeken film of laatste aflevering, met een rij
 * vergelijkbare titels (Apple: `VeyraSimilarAfterWatchPopup`). Een poster opent die titel; sluiten
 * gaat terug naar waar je was.
 */
@Composable
fun SimilarAfterWatchOverlay(
    suggestion: AfterWatchSuggestion,
    onOpen: (CatalogItem) -> Unit,
    onClose: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            // Een klik naast de kaart blijft op de donkere laag en gaat niet door naar de
            // pagina en de kop eronder (Apple: `fullScreenCover`).
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { change -> change.consume() }
                    }
                }
            }
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 960.dp)
                .clip(RoundedCornerShape(18.dp))
                .veyraCard(radius = 18.dp)
                .padding(20.dp),
        ) {
            Text(
                text = "Klaar met ${suggestion.title}",
                style = MaterialTheme.typography.h4,
                color = Color.White,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Misschien vind je deze ook leuk",
                color = VeyraColors.secondary,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(14.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                itemsIndexed(
                    items = suggestion.picks,
                    key = { index, item -> "afterwatch:${item.key}:$index" },
                ) { _, item ->
                    PosterCard(
                        item = item,
                        onClick = { onOpen(item) },
                        modifier = Modifier.width(150.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Spacer(Modifier.weight(1f))
                VeyraButton(
                    text = "Sluiten",
                    onClick = onClose,
                )
            }
        }
    }
}
