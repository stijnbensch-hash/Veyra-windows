package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.iptv.IptvCategory
import com.veyra.windows.data.iptv.IptvProvider
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.data.iptv.IptvVodKind
import com.veyra.windows.data.iptv.XtreamClient
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "VOD beheren" en "Series beheren" (Apple: `IPTVVODVisibilityView` en `IPTVSeriesVisibilityView`): welke categorieën van een
 * Xtream-aanbieder in de rijen op Home meedoen.
 */
@Composable
internal fun IptvCategoryDialog(store: IptvStore, provider: IptvProvider, kind: IptvVodKind, onDismiss: () -> Unit) {
    var categories by remember { mutableStateOf<List<IptvCategory>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        error = null
        categories = null
        try {
            categories = withContext(Dispatchers.IO) {
                when (kind) {
                    IptvVodKind.Films -> XtreamClient.vodCategories(provider)
                    IptvVodKind.Series -> XtreamClient.seriesCategories(provider)
                }
            }.distinctBy { it.id }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "Controleer de verbinding met je IPTV-provider en probeer opnieuw."
        }
    }
    val hidden = store.state.hiddenCategories(kind).toSet()
    val shown = categories.orEmpty()
    val allIds = shown.map { it.id }
    val visibleCount = allIds.count { "${provider.id}:$it" !in hidden }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).veyraCard(radius = 20.dp).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (kind == IptvVodKind.Films) "VOD beheren" else "Series beheren",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(provider.displayName, color = VeyraColors.secondary, fontSize = 13.sp)
            val failure = error
            when {
                failure != null -> {
                    Text(failure, color = VeyraColors.amber, fontSize = 14.sp)
                    VeyraButton(text = "Opnieuw proberen", prominent = false, onClick = { attempt += 1 })
                }
                categories == null -> Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = VeyraColors.cyan, modifier = Modifier.size(32.dp))
                }
                shown.isEmpty() -> Text(
                    text = if (kind == IptvVodKind.Films) "Geen VOD-categorieën gevonden." else "Geen series-categorieën gevonden.",
                    color = VeyraColors.secondary,
                    fontSize = 14.sp,
                )
                else -> {
                    Text("$visibleCount van ${allIds.size} categorieën zichtbaar", color = VeyraColors.secondary, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VeyraButton(text = "Alles zichtbaar maken", prominent = false, enabled = visibleCount < allIds.size, onClick = {
                            store.setCategoriesHidden(kind, provider.id, allIds, hidden = false)
                        })
                        VeyraButton(text = "Alles verbergen", prominent = false, enabled = visibleCount > 0, onClick = {
                            store.setCategoriesHidden(kind, provider.id, allIds, hidden = true)
                        })
                    }
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(shown, key = { it.id }) { category ->
                            val isHidden = "${provider.id}:${category.id}" in hidden
                            CategoryRow(category.name, isHidden) {
                                store.setCategoriesHidden(kind, provider.id, listOf(category.id), hidden = !isHidden)
                            }
                        }
                    }
                }
            }
            VeyraButton(text = "Gereed", onClick = onDismiss)
        }
    }
}

@Composable
private fun CategoryRow(name: String, hidden: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = if (hidden) 0.03f else 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = name,
            color = Color.White.copy(alpha = if (hidden) 0.5f else 1f),
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = if (hidden) "Verborgen" else "Zichtbaar",
            color = if (hidden) VeyraColors.faint else VeyraColors.cyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
