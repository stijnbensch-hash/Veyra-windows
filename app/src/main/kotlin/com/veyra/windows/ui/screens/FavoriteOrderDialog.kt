package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.data.iptv.LiveChannelOrder
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.theme.veyraCard

/** "Favorieten ordenen" (Apple: `LiveTVFavoritesOrderView`); de volgorde geldt ook op Home en in de speler. */
@Composable
internal fun FavoriteOrderDialog(store: IptvStore, channels: List<IptvChannel>, onDismiss: () -> Unit) {
    val ids = store.state.favoriteChannelIds
    val shown = LiveChannelOrder.arranged(channels, ids)
    val shownIds = shown.map { it.id }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).veyraCard(radius = 20.dp).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Favorieten ordenen", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            if (shown.isEmpty()) {
                Text("Geen favorieten. Voeg eerst zenders toe aan je favorieten.", color = VeyraColors.secondary, fontSize = 14.sp)
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(shown, key = { _, channel -> channel.id }) { index, channel ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        RemoteImage(
                            url = channel.logoUrl,
                            contentDescription = null,
                            modifier = Modifier.size(width = 52.dp, height = 34.dp),
                            contentScale = ContentScale.Fit,
                        )
                        Text(
                            text = channel.name,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        VeyraButton(text = "↑", enabled = index > 0, prominent = false, onClick = {
                            store.setFavoriteChannels(LiveChannelOrder.moved(ids, shownIds, channel.id, -1))
                        })
                        VeyraButton(text = "↓", enabled = index < shown.lastIndex, prominent = false, onClick = {
                            store.setFavoriteChannels(LiveChannelOrder.moved(ids, shownIds, channel.id, 1))
                        })
                    }
                }
            }
            VeyraButton(text = "Gereed", onClick = onDismiss)
        }
    }
}
