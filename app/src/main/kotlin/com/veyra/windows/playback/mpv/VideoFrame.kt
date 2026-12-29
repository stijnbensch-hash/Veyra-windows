package com.veyra.windows.playback.mpv

import org.jetbrains.skia.Image
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Eén videobeeld dat door de speler aan de UI wordt gegeven. Op Windows met Direct3D 11 is [image]
 * een zero-copy Skia-afbeelding die naar de door mpv gevulde GPU-textuur wijst; [close] geeft het
 * bijbehorende GPU-buffer vrij zodat de renderthread een volgend beeld kan tekenen.
 *
 * Altijd [close] aanroepen zodra het frame is vervangen of niet meer getoond wordt.
 */
class VideoFrame(
    val image: Image,
    val width: Int,
    val height: Int,
    private val release: (() -> Unit)? = null,
) : AutoCloseable {
    private val closed = AtomicBoolean(false)

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { image.close() }
        runCatching { release?.invoke() }
    }
}
