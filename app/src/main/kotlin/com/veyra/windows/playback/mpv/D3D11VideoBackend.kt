package com.veyra.windows.playback.mpv

import com.sun.jna.Function
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import org.jetbrains.skia.BackendRenderTarget
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.Surface
import org.jetbrains.skia.SurfaceColorFormat
import org.jetbrains.skia.SurfaceOrigin
import java.lang.ref.Reference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * De snelste GPU-renderachterkant op Windows: mpv tekent met `vo=gpu` direct via Direct3D 11 in een
 * eigen D3D11-textuur (hardwaredecodering `d3d11va` blijft op de GPU, zonder `glReadPixels` of
 * CPU-kopie). Die textuur wordt met een gedeelde NT-handle (zero-copy) aan Skia's Direct3D 12-
 * apparaat aangeboden, zodat Compose het beeld als gewone Skia-afbeelding kan tekenen.
 *
 * Alleen als de Hue-verlichting ruwe pixels vraagt (`wantBytes = true`), wordt er via een
 * staging-textuur teruggelezen. Anders is er geen enkele CPU-kopie per frame.
 */
class D3D11VideoBackend private constructor(
    private val session: SkiaD3DHostSession,
) : VideoBackend {
    override val isGpu = true

    /** mpv `vo=gpu` op Direct3D 11 met BT.2390-HDR-toonmapping naar een SDR-doel. */
    override val options = listOf(
        "vo" to "gpu",
        "gpu-api" to "d3d11",
        "tone-mapping" to "bt.2390",
        "target-prim" to "bt.709",
        "target-trc" to "gamma2.2",
    )

    private val d3d11 = D3d11Lib.INSTANCE
    private val kernel32 = Kernel32.INSTANCE

    private var device: Pointer? = null
    private var immediateContext: Pointer? = null

    private val lock = Object()
    private val slots = Array(SLOT_COUNT) { Slot() }
    private var nextSlot = 0
    private var closed = false

    private var stagingTexture: Pointer? = null
    private var stagingWidth = 0
    private var stagingHeight = 0

    @Volatile
    var lastFailure: String? = null
        private set

    private class Slot {
        var texture: Pointer? = null
        var d3d12Resource: Pointer? = null
        var query: Pointer? = null
        var renderTarget: BackendRenderTarget? = null
        var surface: Surface? = null
        var width = 0
        var height = 0
        var leased = false
        var generation = 0L
    }

    // MARK: - Opzetten

    private fun initDevice(): Boolean {
        val adapter = session.adapter
        val levels = listOf(
            intArrayOf(0xB100, 0xB000, 0xA100, 0xA000),
            intArrayOf(0xB000, 0xA100, 0xA000),
            intArrayOf(0xB000),
        )
        var created: Pair<Pointer, Pointer>? = null
        var lastHr = -1
        for (featureLevels in levels) {
            val result = createDevice(adapter, featureLevels)
            if (result != null) {
                created = result
                break
            }
            lastHr = lastCreateHr
        }
        val (dev, ctx) = created ?: run {
            lastFailure = "D3D11CreateDevice mislukte (fout ${hrText(lastHr)})"
            return false
        }
        device = dev
        immediateContext = ctx

        for (slot in slots) {
            val query = createEventQuery(dev) ?: return false
            slot.query = query
        }
        return true
    }

    private var lastCreateHr = -1

    private fun createDevice(adapter: Pointer?, featureLevels: IntArray): Pair<Pointer, Pointer>? {
        val levelsMem = Memory(featureLevels.size * 4L)
        featureLevels.forEachIndexed { index, level -> levelsMem.setInt(index * 4L, level) }
        val ppDevice = Memory(8)
        val ppContext = Memory(8)
        val pFeatureLevel = Memory(4)
        // Als een expliciete adapter wordt meegegeven, moet DriverType UNKNOWN (0) zijn.
        val driverType = if (adapter != null) 0 else 1 // D3D_DRIVER_TYPE_HARDWARE
        val flags = D3D11_CREATE_DEVICE_BGRA_SUPPORT or D3D11_CREATE_DEVICE_VIDEO_SUPPORT
        val hr = d3d11.D3D11CreateDevice(
            adapter,
            driverType,
            Pointer.NULL,
            flags,
            levelsMem,
            featureLevels.size,
            D3D11_SDK_VERSION,
            ppDevice,
            pFeatureLevel,
            ppContext,
        )
        lastCreateHr = hr
        Reference.reachabilityFence(levelsMem)
        if (hr < 0) return null
        val dev = ppDevice.getPointer(0) ?: return null
        if (Pointer.nativeValue(dev) == 0L) return null
        var ctx = ppContext.getPointer(0)
        if (ctx == null || Pointer.nativeValue(ctx) == 0L) {
            val out = Memory(8)
            // ID3D11Device::GetImmediateContext = 40.
            val hrCtx = callInt(dev, 40, out)
            if (hrCtx < 0) {
                releaseCom(dev)
                return null
            }
            ctx = out.getPointer(0) ?: run {
                releaseCom(dev)
                return null
            }
        }
        return dev to ctx
    }

    private fun createEventQuery(dev: Pointer): Pointer? {
        // D3D11_QUERY_DESC { Query = D3D11_QUERY_EVENT (0), MiscFlags = 0 }.
        val desc = Memory(8)
        val out = Memory(8)
        // ID3D11Device::CreateQuery = 24.
        val hr = callInt(dev, 24, desc, Pointer.NULL, out)
        if (hr < 0) {
            lastFailure = "CreateQuery mislukte (fout ${hrText(hr)})"
            return null
        }
        return out.getPointer(0)
    }

    override fun createRenderContext(library: LibMpv, handle: Pointer): Pointer? {
        val dev = device ?: return null
        val apiType = Memory(16)
        apiType.setString(0, "d3d11")
        // mpv_d3d11_init_params { ID3D11Device *device }.
        val initParams = Memory(8)
        initParams.setPointer(0, dev)
        val renderer = Memory(16)
        renderer.setString(0, "gpu")

        val params = Memory(16L * 4)
        params.setInt(0, LibMpv.RENDER_PARAM_API_TYPE)
        params.setPointer(8, apiType)
        params.setInt(16, LibMpv.RENDER_PARAM_D3D11_INIT_PARAMS)
        params.setPointer(24, initParams)
        params.setInt(32, LibMpv.RENDER_PARAM_RENDERER)
        params.setPointer(40, renderer)
        params.setInt(48, LibMpv.RENDER_PARAM_INVALID)
        params.setPointer(56, Pointer.NULL)

        val context = PointerByReference()
        val result = library.mpv_render_context_create(context, handle, params)
        Reference.reachabilityFence(apiType)
        Reference.reachabilityFence(initParams)
        Reference.reachabilityFence(renderer)
        Reference.reachabilityFence(params)
        if (result < 0) {
            lastFailure = "mpv_render_context_create (d3d11) gaf fout $result"
            return null
        }
        return context.value
    }

    override fun setRenderSize(width: Int, height: Int) {
        // De uitvoermaat wordt bij het renderen doorgegeven; teksturen worden daar lui aangemaakt.
    }

    // MARK: - Tekenen

    override fun render(
        library: LibMpv,
        context: Pointer,
        width: Int,
        height: Int,
        wantBytes: Boolean,
    ): RenderedFrame? {
        if (closed) return null
        if (width <= 0 || height <= 0) return null
        val ctx = immediateContext ?: return null
        val dev = device ?: return null

        val slot = acquireSlot() ?: return null
        val generation = slot.generation
        val releaseLease = {
            synchronized(lock) {
                if (slot.generation == generation) {
                    slot.leased = false
                    lock.notifyAll()
                }
            }
            Unit
        }

        if (!ensureSlotGraphics(slot, dev, width, height)) {
            releaseLease()
            return null
        }

        // mpv_d3d11_fbo { ID3D11Texture2D *tex }.
        val fbo = Memory(16)
        fbo.setPointer(0, slot.texture)
        fbo.setPointer(8, Pointer.NULL)
        val params = Memory(16L * 2)
        params.setInt(0, LibMpv.RENDER_PARAM_D3D11_FBO)
        params.setPointer(8, fbo)
        params.setInt(16, LibMpv.RENDER_PARAM_INVALID)
        params.setPointer(24, Pointer.NULL)

        val result = library.mpv_render_context_render(context, params)
        Reference.reachabilityFence(fbo)
        Reference.reachabilityFence(params)
        if (result < 0) {
            lastFailure = "mpv_render_context_render (d3d11) gaf fout $result"
            releaseLease()
            return null
        }

        // Wachten tot de GPU het beeld echt in de textuur heeft geschreven voordat Skia het leest.
        if (!waitForGpu(ctx, slot.query)) {
            // Niet fataal: liever doorgaan dan een zwart beeld; de volgende query rendez-vous't opnieuw.
        }

        val cancelled = AtomicBoolean(false)
        val image = SkiaD3DHost.onEdtTimed(100L) {
            if (cancelled.get() || slot.generation != generation) {
                null
            } else {
                runCatching { slot.surface?.makeImageSnapshot() }.getOrNull()
            }
        }
        if (image == null) {
            cancelled.set(true)
            releaseLease()
            return null
        }

        var bytes: ByteArray? = null
        var stride = 0
        if (wantBytes) {
            val read = readback(ctx, dev, slot.texture, width, height)
            if (read != null) {
                bytes = read.first
                stride = read.second
            }
        }
        return RenderedFrame(
            bytes = bytes,
            width = width,
            height = height,
            stride = stride,
            image = image,
            release = releaseLease,
        )
    }

    private fun acquireSlot(): Slot? {
        synchronized(lock) {
            if (closed) return null
            val start = nextSlot
            val deadline = System.currentTimeMillis() + SLOT_WAIT_MS
            while (true) {
                for (offset in 0 until SLOT_COUNT) {
                    val index = (start + offset) % SLOT_COUNT
                    val slot = slots[index]
                    if (!slot.leased) {
                        slot.leased = true
                        slot.generation++
                        nextSlot = (index + 1) % SLOT_COUNT
                        return slot
                    }
                }
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) break
                try {
                    lock.wait(minOf(remaining, 10L))
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return null
                }
            }
            // Alle buffers zijn nog in gebruik door de UI: neem de volgende over (zeldzaam).
            val slot = slots[nextSlot]
            slot.leased = true
            slot.generation++
            nextSlot = (nextSlot + 1) % SLOT_COUNT
            return slot
        }
    }

    private fun ensureSlotGraphics(slot: Slot, dev: Pointer, width: Int, height: Int): Boolean {
        if (slot.width == width && slot.height == height && slot.surface != null && slot.texture != null) {
            return true
        }
        releaseSlotGraphics(slot)
        val texture = createSharedTexture(dev, width, height) ?: return false
        val resource = openOnSkiaDevice(texture) ?: run {
            releaseCom(texture)
            return false
        }
        val renderTarget = BackendRenderTarget.makeDirect3D(
            width,
            height,
            Pointer.nativeValue(resource),
            DXGI_FORMAT_R8G8B8A8_UNORM,
            1,
            1,
        )
        val surface = runCatching {
            SkiaD3DHost.onEdt {
                Surface.makeFromBackendRenderTarget(
                    session.directContext,
                    renderTarget,
                    SurfaceOrigin.TOP_LEFT,
                    SurfaceColorFormat.BGRA_8888,
                    ColorSpace.sRGB,
                    null,
                )
            }
        }.getOrNull()
        if (surface == null) {
            runCatching { SkiaD3DHost.onEdt { renderTarget.close() } }
            releaseCom(resource)
            releaseCom(texture)
            lastFailure = lastFailure ?: "kon geen Skia Surface voor de D3D11-textuur maken"
            return false
        }
        slot.texture = texture
        slot.d3d12Resource = resource
        slot.renderTarget = renderTarget
        slot.surface = surface
        slot.width = width
        slot.height = height
        return true
    }

    private fun createSharedTexture(dev: Pointer, width: Int, height: Int): Pointer? {
        // D3D11_TEXTURE2D_DESC (44 bytes).
        val desc = Memory(44)
        desc.setInt(0, width)
        desc.setInt(4, height)
        desc.setInt(8, 1) // MipLevels
        desc.setInt(12, 1) // ArraySize
        desc.setInt(16, DXGI_FORMAT_R8G8B8A8_UNORM)
        desc.setInt(20, 1) // SampleDesc.Count
        desc.setInt(24, 0) // SampleDesc.Quality
        desc.setInt(28, D3D11_BIND_RENDER_TARGET or D3D11_BIND_SHADER_RESOURCE)
        desc.setInt(32, D3D11_USAGE_DEFAULT)
        desc.setInt(36, 0) // CPUAccessFlags
        desc.setInt(40, D3D11_RESOURCE_MISC_SHARED_NTHANDLE or D3D11_RESOURCE_MISC_SHARED)
        val out = Memory(8)
        // ID3D11Device::CreateTexture2D = 5.
        val hr = callInt(dev, 5, desc, Pointer.NULL, out)
        if (hr < 0) {
            lastFailure = "CreateTexture2D mislukte (fout ${hrText(hr)})"
            return null
        }
        return out.getPointer(0)
    }

    private fun openOnSkiaDevice(texture: Pointer): Pointer? {
        val iidResource1 = guidMemory(SkiaD3DHost.IID_IDXGI_RESOURCE1)
        val outDxgi = Memory(8)
        // IUnknown::QueryInterface = 0.
        val hrQi = callInt(texture, 0, iidResource1, outDxgi)
        Reference.reachabilityFence(iidResource1)
        if (hrQi < 0) {
            lastFailure = "QueryInterface(IDXGIResource1) mislukte (fout ${hrText(hrQi)})"
            return null
        }
        val dxgiResource1 = outDxgi.getPointer(0) ?: return null
        try {
            val iidResource = guidMemory(IID_ID3D12_RESOURCE)
            var lastHr = -1
            for (access in listOf(SHARED_ACCESS_READ_WRITE, 0x10000000)) {
                val handleOut = Memory(8)
                // IDXGIResource1::CreateSharedHandle = 13.
                val hrHandle = callInt(
                    dxgiResource1,
                    13,
                    Pointer.NULL,
                    access,
                    Pointer.NULL,
                    handleOut,
                )
                if (hrHandle < 0) {
                    lastHr = hrHandle
                    continue
                }
                val sharedHandle = handleOut.getPointer(0) ?: continue
                val outResource = Memory(8)
                // ID3D12Device::OpenSharedHandle = 32.
                val hrOpen = callInt(session.d3d12Device, 32, sharedHandle, iidResource, outResource)
                runCatching { kernel32.CloseHandle(sharedHandle) }
                if (hrOpen < 0) {
                    lastHr = hrOpen
                    continue
                }
                val resource = outResource.getPointer(0)
                Reference.reachabilityFence(iidResource)
                if (resource != null && Pointer.nativeValue(resource) != 0L) return resource
            }
            lastFailure = "D3D12 OpenSharedHandle mislukte (fout ${hrText(lastHr)})"
            return null
        } finally {
            releaseCom(dxgiResource1)
        }
    }

    private fun waitForGpu(ctx: Pointer, query: Pointer?): Boolean {
        if (query == null || Pointer.nativeValue(query) == 0L) return true
        // ID3D11DeviceContext::End = 28, Flush = 111, GetData = 29.
        val hrEnd = callInt(ctx, 28, query)
        if (hrEnd < 0) return false
        callVoid(ctx, 111)
        val deadline = System.nanoTime() + GPU_WAIT_NS
        while (true) {
            val hr = callInt(ctx, 29, query, Pointer.NULL, 0, 0)
            if (hr == 0) return true // S_OK: klaar
            if (hr < 0) return false
            if (System.nanoTime() > deadline) return false
            Thread.sleep(1)
        }
    }

    private fun readback(ctx: Pointer, dev: Pointer, texture: Pointer?, width: Int, height: Int): Pair<ByteArray, Int>? {
        if (texture == null) return null
        if (stagingTexture == null || stagingWidth != width || stagingHeight != height) {
            releaseCom(stagingTexture)
            stagingTexture = null
            stagingTexture = createStagingTexture(dev, width, height) ?: return null
            stagingWidth = width
            stagingHeight = height
        }
        val staging = stagingTexture ?: return null
        // ID3D11DeviceContext::CopyResource = 47.
        val hrCopy = callInt(ctx, 47, staging, texture)
        if (hrCopy < 0) return null
        val mapped = Memory(16)
        // ID3D11DeviceContext::Map = 14 (D3D11_MAP_READ = 1).
        val hrMap = callInt(ctx, 14, staging, 0, 1, 0, mapped)
        if (hrMap < 0) return null
        try {
            val data = mapped.getPointer(0) ?: return null
            val rowPitch = mapped.getInt(8)
            val stride = width * 4
            val bytes = ByteArray(stride * height)
            for (row in 0 until height) {
                data.read(row.toLong() * rowPitch, bytes, row * stride, stride)
            }
            return bytes to stride
        } finally {
            // ID3D11DeviceContext::Unmap = 15.
            callVoid(ctx, 15, staging, 0)
        }
    }

    private fun createStagingTexture(dev: Pointer, width: Int, height: Int): Pointer? {
        val desc = Memory(44)
        desc.setInt(0, width)
        desc.setInt(4, height)
        desc.setInt(8, 1)
        desc.setInt(12, 1)
        desc.setInt(16, DXGI_FORMAT_R8G8B8A8_UNORM)
        desc.setInt(20, 1)
        desc.setInt(24, 0)
        desc.setInt(28, 0) // BindFlags
        desc.setInt(32, D3D11_USAGE_STAGING)
        desc.setInt(36, D3D11_CPU_ACCESS_READ)
        desc.setInt(40, 0)
        val out = Memory(8)
        val hr = callInt(dev, 5, desc, Pointer.NULL, out)
        if (hr < 0) {
            lastFailure = "CreateTexture2D (staging) mislukte (fout ${hrText(hr)})"
            return null
        }
        return out.getPointer(0)
    }

    private fun releaseSlotGraphics(slot: Slot) {
        val surface = slot.surface
        val renderTarget = slot.renderTarget
        slot.surface = null
        slot.renderTarget = null
        if (surface != null || renderTarget != null) {
            runCatching {
                SkiaD3DHost.onEdt {
                    runCatching { surface?.close() }
                    runCatching { renderTarget?.close() }
                }
            }
        }
        releaseCom(slot.d3d12Resource)
        slot.d3d12Resource = null
        // Alleen de tekstuur vrijgeven; de query hergebruiken we voor de volgende maat.
        releaseCom(slot.texture)
        slot.texture = null
        slot.width = 0
        slot.height = 0
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            for (slot in slots) {
                releaseSlotGraphics(slot)
                releaseCom(slot.query)
                slot.query = null
                slot.leased = false
            }
            releaseCom(stagingTexture)
            stagingTexture = null
            stagingWidth = 0
            stagingHeight = 0
            releaseCom(immediateContext)
            immediateContext = null
            releaseCom(device)
            device = null
            lock.notifyAll()
        }
    }

    // MARK: - Hulpmiddelen voor COM/JNA

    private fun releaseCom(pointer: Pointer?) {
        if (pointer == null || Pointer.nativeValue(pointer) == 0L) return
        runCatching { callInt(pointer, 2) } // IUnknown::Release
    }

    private fun hrText(hr: Int): String = "0x" + Integer.toHexString(hr)

    private fun guidMemory(uuid: String): Memory {
        val parts = uuid.split('-')
        val memory = Memory(16)
        memory.setInt(0, parts[0].toLong(16).toInt())
        memory.setShort(4, parts[1].toLong(16).toShort())
        memory.setShort(6, parts[2].toLong(16).toShort())
        val tail = (parts[3] + parts[4]).chunked(2).map { it.toInt(16).toByte() }
        for (i in 0 until 8) memory.setByte(8L + i, tail[i])
        return memory
    }

    private fun vtablePointer(pointer: Pointer): Pointer = pointer.getPointer(0)

    private fun method(pointer: Pointer, index: Int): Function {
        val vtable = vtablePointer(pointer)
        return Function.getFunction(vtable.getPointer(index.toLong() * Native.POINTER_SIZE))
    }

    private fun callInt(pointer: Pointer, index: Int, vararg args: Any?): Int {
        val all = arrayOfNulls<Any?>(args.size + 1)
        all[0] = pointer
        System.arraycopy(args, 0, all, 1, args.size)
        return method(pointer, index).invokeInt(all)
    }

    private fun callVoid(pointer: Pointer, index: Int, vararg args: Any?) {
        val all = arrayOfNulls<Any?>(args.size + 1)
        all[0] = pointer
        System.arraycopy(args, 0, all, 1, args.size)
        method(pointer, index).invokeVoid(all)
    }

    companion object {
        private const val SLOT_COUNT = 3
        private const val SLOT_WAIT_MS = 250L
        private const val GPU_WAIT_NS = 250_000_000L

        private const val D3D11_SDK_VERSION = 7
        private const val D3D11_CREATE_DEVICE_BGRA_SUPPORT = 0x20
        private const val D3D11_CREATE_DEVICE_VIDEO_SUPPORT = 0x800
        private const val D3D11_BIND_SHADER_RESOURCE = 0x8
        private const val D3D11_BIND_RENDER_TARGET = 0x20
        private const val D3D11_USAGE_DEFAULT = 0
        private const val D3D11_USAGE_STAGING = 3
        private const val D3D11_CPU_ACCESS_READ = 0x20000
        private const val D3D11_RESOURCE_MISC_SHARED = 0x2
        private const val D3D11_RESOURCE_MISC_SHARED_NTHANDLE = 0x800
        private const val DXGI_FORMAT_R8G8B8A8_UNORM = 28
        private const val SHARED_ACCESS_READ_WRITE = 0xC0000000.toInt()
        private const val IID_ID3D12_RESOURCE = "696442BE-A72E-4059-BC79-5B5C98040FAD"

        @Volatile
        var lastCreateFailure: String? = null
            private set

        /** Maakt de D3D11-achterkant als Skiko met Direct3D 12 draait en er een D3D11-apparaat is. */
        fun tryCreate(): D3D11VideoBackend? {
            lastCreateFailure = null
            if (!SkiaD3DHost.isWindows()) return null
            val session = SkiaD3DHost.resolve()
            if (session == null) {
                lastCreateFailure = "Skiko gebruikt geen Direct3D 12 (geen Compose-venster of OpenGL-terugval)"
                return null
            }
            val backend = D3D11VideoBackend(session)
            if (!backend.initDevice()) {
                lastCreateFailure = backend.lastFailure
                backend.close()
                return null
            }
            return backend
        }
    }
}

private interface D3d11Lib : Library {
    fun D3D11CreateDevice(
        pAdapter: Pointer?,
        driverType: Int,
        software: Pointer?,
        flags: Int,
        pFeatureLevels: Pointer?,
        featureLevels: Int,
        sdkVersion: Int,
        ppDevice: Pointer,
        pFeatureLevel: Pointer?,
        ppImmediateContext: Pointer,
    ): Int

    companion object {
        val INSTANCE: D3d11Lib by lazy { Native.load("d3d11", D3d11Lib::class.java) }
    }
}

private interface Kernel32 : Library {
    fun CloseHandle(hObject: Pointer): Boolean

    companion object {
        val INSTANCE: Kernel32 by lazy { Native.load("kernel32", Kernel32::class.java) }
    }
}
