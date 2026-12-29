package com.veyra.windows.playback.mpv

import org.jetbrains.skia.Image
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Eén videobeeld dat door de speler aan de UI wordt gegeven. Op Windows met Direct3D 11 is [image]
 * een zero-copy Skia-afbeelding die naar de door mpv gevulde GPU-textuur wijst; [close] geeft het
 * bijbehorende GPU-buffer vrij zodat de renderthread een volgend beeld kan tekenen.
 *
 * [onPresented] meldt mpv dat dit beeld echt getoond is (Apple/mpv's `report_swap`). Daarmee wacht
 * mpv op de weergave in plaats van meteen een volgend beeld klaar te zetten, zodat beeld en geluid
 * aan elkaar blijven hangen. Wordt een beeld weggegooid zonder dat het getekend is, dan meldt
 * [close] het eveneens als afgehandeld; anders blijft mpv's renderthread op zijn beurt wachten.
 *
 * Altijd [close] aanroepen zodra het frame is vervangen of niet meer getoond wordt.
 */
class VideoFrame(
    val image: Image,
    val width: Int,
    val height: Int,
    private val release: (() -> Unit)? = null,
    private val onPresented: (() -> Unit)? = null,
) : AutoCloseable {
    private val closed = AtomicBoolean(false)
    private val presented = AtomicBoolean(false)

    /** Meldt dat dit beeld op het scherm staat; hooguit één keer per frame. */
    fun markPresented() {
        if (presented.compareAndSet(false, true)) {
            runCatching { onPresented?.invoke() }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        // Een frame dat vervangen of weggegooid wordt voordat het getekend is, moet mpv ook van zijn
        // wachtlus afhalen; anders valt mpv na 200 ms terug op een time-out en hapert het beeld.
        markPresented()
        runCatching { image.close() }
        runCatching { release?.invoke() }
    }
}
