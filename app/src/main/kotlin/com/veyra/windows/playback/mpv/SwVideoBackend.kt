package com.veyra.windows.playback.mpv

import com.sun.jna.Memory
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference

/**
 * De software-renderachterkant: mpv tekent in een `bgr0`-buffer die als BGRA naar de speler gaat.
 * Dit is de terugval als er geen OpenGL is. Geen HDR-toonmapping, maar wel altijd beschikbaar en
 * niet afhankelijk van een grafische context.
 */
class SwVideoBackend : VideoBackend {
    override val isGpu = false
    override val options = listOf("vo" to "libmpv")

    private var buffer: Memory? = null
    private var bufferWidth = 0
    private var bufferHeight = 0
    private var bufferStride = 0

    override fun createRenderContext(library: LibMpv, handle: Pointer): Pointer? {
        // mpv_render_context_create(&ctx, handle, params) met API-type "sw".
        val apiType = Memory(4)
        apiType.setByte(0, 's'.code.toByte())
        apiType.setByte(1, 'w'.code.toByte())
        apiType.setByte(2, 0)
        apiType.setByte(3, 0)
        val params = Memory(16L * 2)
        params.setInt(0, LibMpv.RENDER_PARAM_API_TYPE)
        params.setPointer(8, apiType)
        params.setInt(16, LibMpv.RENDER_PARAM_INVALID)
        params.setPointer(24, null)
        val context = PointerByReference()
        val result = library.mpv_render_context_create(context, handle, params)
        java.lang.ref.Reference.reachabilityFence(apiType)
        java.lang.ref.Reference.reachabilityFence(params)
        if (result < 0) return null
        return context.value
    }

    override fun setRenderSize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        if (width == bufferWidth && height == bufferHeight) return
        // Rijen op 64 bytes uitgelijnd (eis van mpv's software-renderer voor snelle paden).
        val stride = ((width * 4 + 63) / 64) * 64
        buffer = Memory((stride.toLong() * height).coerceAtLeast(64))
        bufferWidth = width
        bufferHeight = height
        bufferStride = stride
    }

    override fun render(library: LibMpv, context: Pointer, width: Int, height: Int, wantBytes: Boolean): RenderedFrame? {
        val pixels = buffer ?: return null
        if (width != bufferWidth || height != bufferHeight) return null
        val stride = bufferStride

        // mpv_render_param: { int type; void *data; } — 16 bytes per item op 64-bit, eindigt met INVALID.
        val params = Memory(16L * 6)
        val sizeMemory = Memory(8)
        sizeMemory.setInt(0, width)
        sizeMemory.setInt(4, height)
        val formatMemory = Memory(5)
        formatMemory.setByte(0, 'b'.code.toByte())
        formatMemory.setByte(1, 'g'.code.toByte())
        formatMemory.setByte(2, 'r'.code.toByte())
        formatMemory.setByte(3, '0'.code.toByte())
        formatMemory.setByte(4, 0)
        val strideMemory = Memory(8)
        strideMemory.setLong(0, stride.toLong())

        var offset = 0L
        fun param(type: Int, data: Pointer) {
            params.setInt(offset, type)
            params.setPointer(offset + 8, data)
            offset += 16
        }
        param(LibMpv.RENDER_PARAM_SW_SIZE, sizeMemory)
        param(LibMpv.RENDER_PARAM_SW_FORMAT, formatMemory)
        param(LibMpv.RENDER_PARAM_SW_STRIDE, strideMemory)
        param(LibMpv.RENDER_PARAM_SW_POINTER, pixels)
        params.setInt(offset, LibMpv.RENDER_PARAM_INVALID)
        params.setPointer(offset + 8, null)

        val result = library.mpv_render_context_render(context, params)
        // Houd de hulpbuffers bereikbaar tot na de native aanroep; JNA geeft het geheugen vrij
        // zodra de Java-objecten niet meer bereikbaar zijn.
        java.lang.ref.Reference.reachabilityFence(sizeMemory)
        java.lang.ref.Reference.reachabilityFence(formatMemory)
        java.lang.ref.Reference.reachabilityFence(strideMemory)
        java.lang.ref.Reference.reachabilityFence(params)
        if (result < 0) return null

        // Het beeldsysteem is "bgr0" (B,G,R,X); Skia's BGRA_8888 met OPAQUE gebruikt dezelfde
        // bytevolgorde en negeert de vierde byte.
        val byteCount = stride * height
        val bytes = ByteArray(byteCount)
        pixels.read(0, bytes, 0, byteCount)
        return RenderedFrame(bytes, width, height, stride)
    }

    override fun close() {
        buffer = null
    }
}
