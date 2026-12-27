package com.veyra.windows.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.veyra.windows.data.ImageStore

@Composable
fun rememberRemoteBitmap(url: String?, headers: Map<String, String> = emptyMap()): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(
        initialValue = url?.let { ImageStore.peek(it, headers) },
        key1 = url,
        key2 = headers,
    ) {
        value = if (url.isNullOrBlank()) null else ImageStore.load(url, headers)
    }
    return bitmap
}

/**
 * Een beeld van TMDB (of een eigen server later) met een rustige plaatshouder tot het binnen is.
 * In een kaart is dat een donker glasveld in plaats van een lege witte doos.
 */
@Composable
fun RemoteImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    headers: Map<String, String> = emptyMap(),
) {
    val bitmap = rememberRemoteBitmap(url, headers)
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            modifier = modifier,
            alignment = alignment,
            contentScale = contentScale,
        )
    } else {
        Box(modifier.background(Color.White.copy(alpha = 0.045f)))
    }
}

/** De standaardmaat van een posterkaart op desktop: 2:3, zoals Apple's `VeyraPosterCard`. */
val PosterCardWidth = 148.dp
val PosterCardHeight = 222.dp
