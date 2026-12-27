package com.veyra.windows.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.AppInfo
import com.veyra.windows.theme.VeyraBrandMark
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame

private val MainDestinations = listOf(
    VeyraDestination.Home,
    VeyraDestination.Now,
    VeyraDestination.Movies,
    VeyraDestination.Series,
    VeyraDestination.Library,
    VeyraDestination.Collections,
    VeyraDestination.Trakt,
    VeyraDestination.Simkl,
    VeyraDestination.Social,
    VeyraDestination.Favorites,
    VeyraDestination.History,
    VeyraDestination.Watchlist,
    VeyraDestination.Search,
    VeyraDestination.Live,
    VeyraDestination.Sports,
    VeyraDestination.Settings,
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
    Column(
        modifier = modifier
            .width(228.dp)
            .fillMaxHeight()
            .background(Color(0xFF060B12).copy(alpha = 0.78f))
            .drawBehind {
                drawRect(
                    color = Color.White.copy(alpha = 0.07f),
                    topLeft = Offset(size.width - 1.dp.toPx(), 0f),
                    size = Size(1.dp.toPx(), size.height),
                )
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 22.dp, end = 16.dp, top = 24.dp, bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VeyraBrandMark(length = 34.dp, thickness = 4.dp)
            Text(
                text = "VEYRA",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                letterSpacing = 2.6.sp,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            MainDestinations.forEach { item ->
                VeyraNavItem(
                    icon = item.icon,
                    label = item.title,
                    selected = destination == item,
                    onClick = { onSelect(item) },
                )
            }
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(VeyraFrame.quiet),
            )
            Spacer(Modifier.height(12.dp))
            ActionDestinations.forEach { item ->
                VeyraNavItem(
                    icon = item.icon,
                    label = item.title,
                    selected = destination == item,
                    onClick = { onSelect(item) },
                )
            }
        }
        Column(Modifier.padding(start = 22.dp, end = 16.dp, top = 12.dp, bottom = 18.dp)) {
            if (hasPrivacyPin || privacyLocked) {
                VeyraChip(
                    text = when {
                        privacyLocked && hasPrivacyPin -> "Ontgrendelen"
                        privacyLocked -> "Privé"
                        else -> "Vergrendelen"
                    },
                    selected = privacyLocked,
                    onClick = onPrivacyAction,
                )
                Spacer(Modifier.height(10.dp))
            }
            Text(
                text = "Reeks ${AppInfo.SERIES} · ${AppInfo.VERSION}",
                color = VeyraColors.faint,
                fontSize = 11.sp,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Windows · Compose Desktop",
                color = VeyraColors.faint,
                fontSize = 11.sp,
            )
        }
    }
}
