package com.veyra.windows.data.lighting

/**
 * Wat de lichtsessie van de speler nodig heeft: een klein raster van het beeld, de vraag of het beeld beschermd is,
 * en loslaten (Apple: `HueFrameSource`, Google TV: `lighting/HueFrameTap.kt`). De sessie weet niets van mpv.
 */
interface HueFrameSource {
    /** Het laatst gelezen raster, of `null` als er (nog) geen leesbaar beeld is. */
    fun sample(): HueFrameGrid?

    /** Beveiligde inhoud (DRM) blijft buiten de verlichting: een voorwaarde van Hue én van de winkels. */
    val isProtectedContent: Boolean

    /**
     * Het beeld is versprongen: de kijker zocht, of sprong terug naar live (Apple: `pictureDidJump`). Wat een bron aan
     * beelden bewaart, hoort bij de oude plek in de uitzending.
     */
    fun pictureDidJump() {}

    /** Telt de sprongen van het beeld; de sessie gooit dan haar uitsnede, kleurtoonvak en beweging weg. */
    val jumpVersion: Long get() = 0L

    fun detach()

    /**
     * Hangt de bron weer aan nadat de kijker de verlichting tijdens het kijken zelf stopte en weer
     * aanzette (Apple: `VeyraLights.resumeAfterForeground`). Een bron die nooit losging hoeft niets te doen.
     */
    fun attach() {}
}

/**
 * Leest het beeld van de mpv-speler op Windows ([com.veyra.windows.playback.mpv.MpvController]).
 *
 * De speler geeft elk nieuw beeld als ruwe BGRA-bytes door (dezelfde buffer die ook naar het venster gaat). Hier
 * worden alleen 48×27 punten gesampled (3×3 per cel van het 16×9-raster, zoals Apple's super-sampling) en daarna per
 * cel gemiddeld: er gaat niets van de pc af en er is geen volledige kopie van het beeld in ons geheugen.
 *
 * Afwijking van Apple/Google TV: daar wordt het getoonde scherm met PixelCopy gelezen en is DRM te herkennen. Op
 * Windows speelt libmpv rechtstreeks de bron af zonder DRM-pad; beveiligde inhoud is hier dus niet aan de orde en
 * [isProtectedContent] is `false`. Wel is er eenzelfde verouderingstermijn: een raster dat ouder is dan 600 ms zegt
 * niets meer over het beeld van nu.
 */
class HueMpvFrameSource(
    private val itemProvider: () -> Any? = { null },
) : HueFrameSource {
    @Volatile
    private var latest: HueFrameGrid? = null

    @Volatile
    private var latestAt = 0L

    /** Het item waar [latest] bij hoort. Een andere titel of zender betekent dat het oude raster niets meer zegt. */
    @Volatile
    private var latestItem: Any? = null

    @Volatile
    private var detached = false

    /** Telt de sprongen van het beeld. Een raster van vóór de sprong wordt niet meer gebruikt. */
    @Volatile
    private var jumpToken = 0L

    override val jumpVersion: Long get() = jumpToken

    // Geen DRM-pad in de Windows-speler (libmpv speelt de bron rechtstreeks af).
    override val isProtectedContent: Boolean = false

    /**
     * Ontvangt één ruw beeld van de mpv-renderthread. `bytes` is BGRA_8888 (B,G,R,X), rijlengte `stride`.
     * Dit is de enige plek waar beeldpixels bekeken worden.
     */
    fun onFrame(bytes: ByteArray, width: Int, height: Int, stride: Int, item: Any?) {
        if (detached || width <= 0 || height <= 0) return
        if (latestItem != item) {
            latest = null
            latestAt = 0L
            latestItem = item
            return
        }
        val grid = runCatching { gridFromBgra(bytes, width, height, stride) }.getOrNull() ?: return
        val token = jumpToken
        // Een sprong tijdens het lezen: wat we net lazen is van vóór de sprong.
        if (token != jumpToken || detached) return
        latest = grid
        latestAt = System.nanoTime() / 1_000_000L
        latestItem = item
    }

    override fun sample(): HueFrameGrid? {
        if (detached) return null
        val item = itemProvider()
        if (item != latestItem) {
            latest = null
            latestAt = 0L
            latestItem = item
        }
        val grid = latest ?: return null
        val age = System.nanoTime() / 1_000_000L - latestAt
        return if (age < STALE_MILLIS) grid else null
    }

    override fun pictureDidJump() {
        jumpToken++
        latest = null
        latestAt = 0L
    }

    override fun detach() {
        detached = true
        latest = null
        latestItem = null
    }

    /** Na "Lampen loslaten" en weer "Lampen volgen" in dezelfde kijkbeurt: luister weer naar nieuwe beelden. */
    override fun attach() {
        detached = false
        latest = null
        latestAt = 0L
        latestItem = null
    }

    companion object {
        /** Hoe lang een gelezen raster nog als "het beeld van nu" geldt (gelijk aan Apple en Google TV). */
        const val STALE_MILLIS = 600L

        private const val SUPER_COLUMNS = HueFrameGrid.COLUMNS * HueFrameGrid.SAMPLES_PER_CELL
        private const val SUPER_ROWS = HueFrameGrid.ROWS * HueFrameGrid.SAMPLES_PER_CELL

        /**
         * Maakt het 48×27-raster uit een BGRA-beeld. Elk punt is het gemiddelde van een 3×3-blokje rond de plek in
         * het beeld, zodat een klein fel lampje niet één cel laat springen. De kleurberekening lineariseert de
         * waarden zelf; middelen in sRGB mag omdat het naburige beeldpunten zijn.
         */
        internal fun gridFromBgra(bytes: ByteArray, width: Int, height: Int, stride: Int): HueFrameGrid {
            val pixels = IntArray(SUPER_COLUMNS * SUPER_ROWS)
            for (ty in 0 until SUPER_ROWS) {
                val cy = ((ty + 0.5) / SUPER_ROWS * height).toInt().coerceIn(0, height - 1)
                for (tx in 0 until SUPER_COLUMNS) {
                    val cx = ((tx + 0.5) / SUPER_COLUMNS * width).toInt().coerceIn(0, width - 1)
                    var r = 0
                    var g = 0
                    var b = 0
                    var n = 0
                    for (dy in -1..1) {
                        val y = (cy + dy).coerceIn(0, height - 1)
                        val rowOffset = y * stride
                        for (dx in -1..1) {
                            val x = (cx + dx).coerceIn(0, width - 1)
                            val i = rowOffset + x * 4
                            if (i + 2 >= bytes.size) continue
                            b += bytes[i].toInt() and 0xFF
                            g += bytes[i + 1].toInt() and 0xFF
                            r += bytes[i + 2].toInt() and 0xFF
                            n++
                        }
                    }
                    if (n == 0) continue
                    pixels[ty * SUPER_COLUMNS + tx] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
                }
            }
            return HueFrameGrid.fromSuperSampled(pixels)
        }
    }
}
