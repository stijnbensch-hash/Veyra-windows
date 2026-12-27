package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraPill
import com.veyra.windows.ui.formatRating

/**
 * Titelpagina zoals Apple's films/series-detail: achtergrond bovenaan, soort en cijfer, omschrijving.
 * Afleveringen, cast, bronnen kiezen en afspelen volgen in reeksen 2 en 3; deze pagina toont nu wat
 * de catalogus al weet zonder extra netwerkaanvraag.
 */
@Composable
fun DetailScreen(item: CatalogItem, onBack: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VeyraButton("← Terug", onBack)
        }
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .clip(shape)
                .border(0.5.dp, VeyraFrame.resting, shape),
        ) {
            RemoteImage(
                url = item.backdropUrl(),
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xFF070B11).copy(alpha = 0.88f)),
                    ),
                ),
            )
            Column(
                modifier = Modifier.align(Alignment.BottomStart).padding(24.dp).widthIn(max = 680.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VeyraPill(
                        text = if (item.kind == MediaKind.Movie) "FILM" else "SERIE",
                        color = VeyraColors.cyan,
                    )
                    item.rating?.let { rating ->
                        VeyraPill(text = "★ ${formatRating(rating)}", color = VeyraColors.amber)
                    }
                    item.year?.let { VeyraPill(text = it, color = Color.White.copy(alpha = 0.82f)) }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.h1,
                    color = Color.White,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        if (item.overview.isNotBlank()) {
            Text(
                text = item.overview,
                style = MaterialTheme.typography.body1,
                color = Color.White.copy(alpha = 0.86f),
                lineHeight = 22.sp,
            )
        } else {
            Text(
                text = "TMDB heeft nog geen omschrijving in deze taal.",
                style = MaterialTheme.typography.body1,
                color = VeyraColors.secondary,
            )
        }
        Spacer(Modifier.height(22.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .veyraCard(radius = 18.dp)
                .padding(20.dp),
        ) {
            Text(
                text = "Bronnen en afspelen",
                style = MaterialTheme.typography.h4,
                color = Color.White,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "In deze reeks staat de catalogus. Een bron kiezen (eigen server, IPTV of add-on), afleveringen en afspelen volgen in de reeksen 2 en 3.",
                style = MaterialTheme.typography.body1,
                color = VeyraColors.secondary,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "TMDB-id: ${item.id}",
                color = VeyraColors.faint,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(Modifier.height(ScreenPadding))
    }
}
