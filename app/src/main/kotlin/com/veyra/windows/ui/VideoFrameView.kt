package com.veyra.windows.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.veyra.windows.playback.mpv.VideoFrame
import org.jetbrains.skia.Rect as SkiaRect
import org.jetbrains.skia.SamplingMode as SkiaSamplingMode

/**
 * Tekent het huidige videobeeld als GPU-afbeelding (zero-copy op Direct3D 11) of rasterafbeelding
 * (terugvalpaden), passend binnen de beschikbare ruimte met zwarte randen.
 */
@Composable
fun VideoFrameView(frame: VideoFrame?, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val current = frame ?: return@Canvas
        val image = current.image
        val imageWidth = current.width.toFloat()
        val imageHeight = current.height.toFloat()
        if (imageWidth <= 0f || imageHeight <= 0f) return@Canvas
        val canvasWidth = size.width
        val canvasHeight = size.height
        if (canvasWidth <= 0f || canvasHeight <= 0f) return@Canvas
        val scale = minOf(canvasWidth / imageWidth, canvasHeight / imageHeight)
        val dstWidth = imageWidth * scale
        val dstHeight = imageHeight * scale
        val left = (canvasWidth - dstWidth) / 2f
        val top = (canvasHeight - dstHeight) / 2f
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawImageRect(
                image,
                SkiaRect.makeWH(imageWidth, imageHeight),
                SkiaRect.makeXYWH(left, top, dstWidth, dstHeight),
                SkiaSamplingMode.LINEAR,
                null,
                true,
            )
        }
        // Nu dit beeld echt in het frame getekend wordt, weet mpv dat het getoond is; zo wacht de
        // renderer op de weergave en loopt het beeld niet voor of achter op het geluid.
        current.markPresented()
    }
}
