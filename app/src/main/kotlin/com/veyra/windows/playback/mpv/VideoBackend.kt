package com.veyra.windows.playback.mpv

import com.sun.jna.Pointer

/**
 * Een door het rendersysteem geproduceerd beeld als BGRA-bytes (B,G,R,X) met de rijlengte in
 * bytes. Zowel de software- als de GPU-achterkant levert dit formaat, zodat de rest van de speler
 * (Skia-bitmap, Philips Hue) hetzelfde pad blijft gebruiken.
 */
class RenderedFrame(
    val bytes: ByteArray?,
    val width: Int,
    val height: Int,
    val stride: Int = 0,
    /** Een al op de GPU klaargezette Skia-afbeelding (D3D11-pad); mag null zijn voor CPU-achterkanten. */
    val image: org.jetbrains.skia.Image? = null,
    /** Wordt aangeroepen zodra de afnemer klaar is met dit frame (geeft een GPU-slot vrij). */
    val release: (() -> Unit)? = null,
)

/**
 * De renderaankant van de speler. Er zijn twee uitvoeringen:
 *
 *  - [SwVideoBackend]: mpv's software-renderer (`bgr0`-buffer). Snel te starten en overal
 *    beschikbaar, maar doet geen HDR-toonmapping — een HDR-titel komt er flets en verkeerd uit.
 *  - [GlVideoBackend]: mpv's GPU-renderer (`vo=gpu` op OpenGL). Doet wél HDR-toonmapping, zodat
 *    HDR-titels er hetzelfde uitzien als bij Apple en Strand. Vereist een OpenGL-context.
 *
 * De speler probeert eerst de GPU-achterkant en valt terug op software als er geen OpenGL is
 * (bijvoorbeeld een headless-sessie of een VM zonder versnelling).
 */
interface VideoBackend {
    val isGpu: Boolean

    /** Extra mpv-opties, waaronder `vo`; deze worden vóór `mpv_initialize` gezet. */
    val options: List<Pair<String, String>>

    /** Maakt de mpv-rendercontext met het juiste API-type. Geeft null als dat niet lukt. */
    fun createRenderContext(library: LibMpv, handle: Pointer): Pointer?

    /** Richt de achterkant in op een nieuwe uitvoermaat (pixels). */
    fun setRenderSize(width: Int, height: Int)

    /**
     * Tekent het huidige beeld. Geeft null als er (nog) geen beeld is of het tekenen mislukt.
     * [wantBytes] vraagt om ruwe BGRA-bytes (alleen nodig voor de Hue-verlichting).
     */
    fun render(library: LibMpv, context: Pointer, width: Int, height: Int, wantBytes: Boolean = false): RenderedFrame?

    /** Geeft alle middelen vrij. Veilig om meer dan één keer aan te roepen. */
    fun close()
}
