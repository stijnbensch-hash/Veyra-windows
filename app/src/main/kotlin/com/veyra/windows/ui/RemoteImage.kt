package com.veyra.windows.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.veyra.windows.data.ImageStore
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ImageInfo
import kotlin.math.roundToInt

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
    /** "Logo's in wit tonen" (Apple: `veyraWhiteLogoIfEnabled`): de afbeelding wordt wit op haar dekking. */
    white: Boolean = false,
) {
    val bitmap = rememberRemoteBitmap(url, headers)
    val shown = if (white && bitmap != null) rememberWhiteLogo(bitmap) else bitmap
    if (shown != null) {
        Image(
            bitmap = shown,
            contentDescription = contentDescription,
            modifier = modifier,
            alignment = alignment,
            contentScale = contentScale,
        )
    } else {
        Box(modifier.background(Color.White.copy(alpha = 0.045f)))
    }
}

/**
 * De witte weergave van een logo, zoals Apple's `VeyraWhiteLogoModifier` (`.saturation(0).contrast(1.6)
 * .luminanceToAlpha().colorInvert()`): grijswaarde met contrast 1,6 wordt de dekking, de kleur is wit.
 * De doorzichtigheid van het logo zelf blijft behouden; een doorzichtig deel wordt dus niet wit.
 * Eén keer per compositie berekend en onthouden zolang hetzelfde beeld gebruikt wordt.
 */
@Composable
private fun rememberWhiteLogo(source: ImageBitmap): ImageBitmap? {
    return remember(source) { runCatching { whiteLogoBitmap(source) }.getOrNull() } ?: source
}

private fun whiteLogoBitmap(source: ImageBitmap): ImageBitmap {
    val width = source.width
    val height = source.height
    if (width <= 0 || height <= 0) return source
    val info = ImageInfo.makeN32Premul(width, height)
    val rowBytes = info.minRowBytes
    val pixels = source.asSkiaBitmap().readPixels(info) ?: return source
    val output = ByteArray(pixels.size)
    var i = 0
    while (i + 3 < pixels.size) {
        val b = pixels[i].toInt() and 0xFF
        val g = pixels[i + 1].toInt() and 0xFF
        val r = pixels[i + 2].toInt() and 0xFF
        val a = pixels[i + 3].toInt() and 0xFF
        var alpha = 0
        if (a > 0) {
            // N32 is voorvermenigvuldigd: delen door de dekking geeft de kleur terug (0..1).
            val luminance = (
                0.2126 * (r.toDouble() / a) +
                    0.7152 * (g.toDouble() / a) +
                    0.0722 * (b.toDouble() / a)
                ).coerceIn(0.0, 1.0)
            val contrasted = ((luminance - 0.5) * 1.6 + 0.5).coerceIn(0.0, 1.0)
            alpha = (contrasted * a).roundToInt().coerceIn(0, 255)
        }
        output[i] = alpha.toByte()
        output[i + 1] = alpha.toByte()
        output[i + 2] = alpha.toByte()
        output[i + 3] = alpha.toByte()
        i += 4
    }
    val result = Bitmap().apply {
        allocPixels(info)
        installPixels(info, output, rowBytes)
    }
    return result.asComposeImageBitmap()
}

/** De standaardmaat van een posterkaart op desktop: 2:3, zoals Apple's `VeyraPosterCard`. */
val PosterCardWidth = 148.dp
val PosterCardHeight = 222.dp
