package com.veyra.windows.playback.mpv

import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference

/**
 * De GPU-renderachterkant: mpv tekent met `vo=gpu` op OpenGL in een verborgen venster en de speler
 * leest het afgewerkte (toon-gekarteerde) beeld terug als BGRA. Zo krijgt een HDR-titel dezelfde
 * kleuren als bij Apple en Strand — de software-renderer kan dat niet.
 *
 * Opzet (zoals Strand's `OpenGlVideo`): een verborgen popup-venster met een WGL-context. De
 * render-API van mpv wordt met `MPV_RENDER_API_TYPE_OPENGL` gemaakt; mpv lost zijn GL-functies op
 * via onze `get_proc_address`-callback (`wglGetProcAddress` met `GetProcAddress`-terugval voor de
 * GL 1.1-functies). Er wordt naar de default framebuffer getekend (fbo=0, `FLIP_Y=1` voor de juiste
 * oriëntatie) en met `glReadPixels` teruggelezen — daarna volgt het gewone Skia/BGRA-pad.
 *
 * De context wordt per render "current" gemaakt en daarna weer losgelaten; er is nooit meer dan één
 * thread tegelijk met de context bezig.
 */
class GlVideoBackend private constructor() : VideoBackend {
    override val isGpu = true

    /** mpv `vo=gpu` met HDR-toonmapping naar een SDR-doel (BT.709, gamma 2.2). */
    override val options = listOf(
        "vo" to "gpu",
        "gpu-api" to "opengl",
        "tone-mapping" to "bt.2390",
        "target-prim" to "bt.709",
        "target-trc" to "gamma2.2",
    )

    private val user32 = Native.load("user32", User32::class.java)
    private val gdi32 = Native.load("gdi32", Gdi32::class.java)
    private val opengl = Native.load("opengl32", Opengl32::class.java)
    private val kernel32 = Native.load("kernel32", Kernel32::class.java)
    private val openglModule: Pointer? = runCatching { kernel32.GetModuleHandleA("opengl32.dll") }.getOrNull()

    private var hwnd: Pointer? = null
    private var hdc: Pointer? = null
    private var glrc: Pointer? = null
    private var currentWidth = 0
    private var currentHeight = 0

    /** Sterke referentie: mpv roept deze callback nog aan tijdens het renderen. */
    private var procResolver: GetProcAddressCallback? = null

    @Volatile
    var glVersion: String? = null
        private set

    @Volatile
    var lastFailure: String? = null
        private set

    override fun createRenderContext(library: LibMpv, handle: Pointer): Pointer? {
        if (!makeCurrent()) {
            lastFailure = "kon de OpenGL-context niet current maken"
            return null
        }
        return try {
            // MPV_RENDER_PARAM_API_TYPE = "opengl".
            val apiType = Memory(8)
            writeAscii(apiType, "opengl")
            // mpv_opengl_init_params { get_proc_address, get_proc_address_ctx }.
            val resolver = object : GetProcAddressCallback {
                override fun invoke(ctx: Pointer?, name: String): Pointer? = resolve(name)
            }
            procResolver = resolver
            val initParams = Memory(16)
            initParams.setPointer(0, CallbackReference.getFunctionPointer(resolver))
            initParams.setPointer(8, null)
            val params = Memory(16L * 3)
            params.setInt(0, LibMpv.RENDER_PARAM_API_TYPE)
            params.setPointer(8, apiType)
            params.setInt(16, LibMpv.RENDER_PARAM_OPENGL_INIT_PARAMS)
            params.setPointer(24, initParams)
            params.setInt(32, LibMpv.RENDER_PARAM_INVALID)
            params.setPointer(40, null)
            val context = PointerByReference()
            val result = library.mpv_render_context_create(context, handle, params)
            java.lang.ref.Reference.reachabilityFence(apiType)
            java.lang.ref.Reference.reachabilityFence(initParams)
            java.lang.ref.Reference.reachabilityFence(params)
            releaseCurrent()
            if (result < 0) {
                lastFailure = "mpv_render_context_create (opengl) gaf fout $result"
                null
            } else {
                context.value
            }
        } catch (t: Throwable) {
            releaseCurrent()
            lastFailure = t.message
            null
        }
    }

    override fun setRenderSize(width: Int, height: Int) {
        val window = hwnd ?: return
        if (width <= 0 || height <= 0) return
        if (width == currentWidth && height == currentHeight) return
        runCatching {
            user32.SetWindowPos(
                window, null, 0, 0, width, height,
                SWP_NOMOVE or SWP_NOZORDER or SWP_NOACTIVATE,
            )
            currentWidth = width
            currentHeight = height
        }
    }

    override fun render(library: LibMpv, context: Pointer, width: Int, height: Int, wantBytes: Boolean): RenderedFrame? {
        if (!makeCurrent()) return null
        return try {
            opengl.glViewport(0, 0, width, height)
            // mpv_opengl_fbo { fbo, w, h, internal_format } — fbo=0 is de default framebuffer.
            val fbo = Memory(16)
            fbo.setInt(0, 0)
            fbo.setInt(4, width)
            fbo.setInt(8, height)
            fbo.setInt(12, GL_RGBA8)
            val flip = Memory(4)
            flip.setInt(0, 1) // FLIP_Y: juiste oriëntatie bij de default framebuffer.
            val params = Memory(16L * 3)
            params.setInt(0, LibMpv.RENDER_PARAM_OPENGL_FBO)
            params.setPointer(8, fbo)
            params.setInt(16, LibMpv.RENDER_PARAM_FLIP_Y)
            params.setPointer(24, flip)
            params.setInt(32, LibMpv.RENDER_PARAM_INVALID)
            params.setPointer(40, null)
            val result = library.mpv_render_context_render(context, params)
            java.lang.ref.Reference.reachabilityFence(fbo)
            java.lang.ref.Reference.reachabilityFence(flip)
            java.lang.ref.Reference.reachabilityFence(params)
            if (result < 0) {
                releaseCurrent()
                return null
            }
            // Teruglezen als BGRA (zelfde bytevolgorde als de software-achterkant, "bgr0").
            opengl.glPixelStorei(GL_PACK_ALIGNMENT, 1)
            val stride = width * 4
            val bytes = ByteArray(stride * height)
            val pixels = Memory(bytes.size.toLong())
            opengl.glReadPixels(0, 0, width, height, GL_BGRA, GL_UNSIGNED_BYTE, pixels)
            pixels.read(0, bytes, 0, bytes.size)
            releaseCurrent()
            RenderedFrame(bytes, width, height, stride)
        } catch (t: Throwable) {
            releaseCurrent()
            null
        }
    }

    override fun close() {
        releaseCurrent()
        runCatching { glrc?.let { opengl.wglDeleteContext(it) } }
        runCatching { hwnd?.let { w -> hdc?.let { d -> gdi32.ReleaseDC(w, d) } } }
        runCatching { hwnd?.let { user32.DestroyWindow(it) } }
        glrc = null
        hdc = null
        hwnd = null
        procResolver = null
    }

    private fun makeCurrent(): Boolean {
        val dc = hdc ?: return false
        val rc = glrc ?: return false
        return runCatching { opengl.wglMakeCurrent(dc, rc) }.getOrDefault(false)
    }

    private fun releaseCurrent() {
        val dc = hdc ?: return
        runCatching { opengl.wglMakeCurrent(dc, null) }
    }

    /** Lost een GL-functie op voor mpv: `wglGetProcAddress`, met `GetProcAddress`-terugval voor GL 1.1. */
    private fun resolve(name: String): Pointer? {
        runCatching { opengl.wglGetProcAddress(name) }.getOrNull()?.takeIf { it != Pointer.NULL }?.let { return it }
        val module = openglModule ?: return null
        return runCatching { kernel32.GetProcAddress(module, name) }.getOrNull()
    }

    private fun tryCreate(): Boolean {
        return try {
            val window = user32.CreateWindowExA(
                0, "STATIC", "VeyraGL", WS_POPUP,
                0, 0, 16, 16, null, null, null, null,
            ) ?: throw IllegalStateException("CreateWindowExA gaf geen venster")
            val dc = gdi32.GetDC(window) ?: throw IllegalStateException("GetDC gaf geen DC")
            val pfd = buildPixelFormatDescriptor()
            val format = gdi32.ChoosePixelFormat(dc, pfd)
            if (format == 0) throw IllegalStateException("ChoosePixelFormat gaf 0")
            if (!gdi32.SetPixelFormat(dc, format, pfd)) throw IllegalStateException("SetPixelFormat mislukte")
            val rc = opengl.wglCreateContext(dc) ?: throw IllegalStateException("wglCreateContext gaf null")
            if (!opengl.wglMakeCurrent(dc, rc)) throw IllegalStateException("wglMakeCurrent mislukte")
            val version = readGlVersion()
            if (version == null || !versionAtLeast21(version)) {
                opengl.wglMakeCurrent(dc, null)
                opengl.wglDeleteContext(rc)
                gdi32.ReleaseDC(window, dc)
                user32.DestroyWindow(window)
                throw IllegalStateException("OpenGL $version is ouder dan 2.1")
            }
            opengl.wglMakeCurrent(dc, null)
            hwnd = window
            hdc = dc
            glrc = rc
            currentWidth = 16
            currentHeight = 16
            glVersion = version
            true
        } catch (t: Throwable) {
            lastFailure = t.message
            false
        }
    }

    private fun buildPixelFormatDescriptor(): Memory {
        val pfd = Memory(40)
        pfd.setShort(0, 40) // nSize
        pfd.setShort(2, 1) // nVersion
        pfd.setInt(4, PFD_DRAW_TO_WINDOW or PFD_SUPPORT_OPENGL or PFD_DOUBLEBUFFER)
        pfd.setByte(8, PFD_TYPE_RGBA) // iPixelType
        pfd.setByte(9, 24) // cColorBits
        pfd.setByte(16, 8) // cAlphaBits
        pfd.setByte(23, 24) // cDepthBits
        return pfd
    }

    private fun readGlVersion(): String? {
        return try {
            val p = opengl.glGetString(GL_VERSION) ?: return null
            p.getString(0, "UTF-8")
        } catch (t: Throwable) {
            null
        }
    }

    private fun versionAtLeast21(version: String): Boolean {
        val m = Regex("""(\d+)\.(\d+)""").find(version) ?: return false
        val major = m.groupValues[1].toIntOrNull() ?: return false
        val minor = m.groupValues[2].toIntOrNull() ?: return false
        return major > 2 || (major == 2 && minor >= 1)
    }

    private fun writeAscii(mem: Memory, text: String) {
        val bytes = text.toByteArray(Charsets.US_ASCII)
        mem.write(0, bytes, 0, bytes.size)
        mem.setByte(bytes.size.toLong(), 0)
    }

    companion object {
        /** Probeert een GL-context te maken. Geeft null als er geen OpenGL (>= 2.1) is. */
        fun tryCreate(): GlVideoBackend? {
            return try {
                val backend = GlVideoBackend()
                if (backend.tryCreate()) backend else null
            } catch (t: Throwable) {
                null
            }
        }

        // Venster- en pixelformaatwaarden (winuser.h / wingdi.h).
        private const val WS_POPUP = 0x80000000.toInt()
        private const val PFD_DRAW_TO_WINDOW = 0x00000004
        private const val PFD_SUPPORT_OPENGL = 0x00000020
        private const val PFD_DOUBLEBUFFER = 0x00000001
        private const val PFD_TYPE_RGBA: Byte = 0
        private const val SWP_NOMOVE = 0x0002
        private const val SWP_NOZORDER = 0x0004
        private const val SWP_NOACTIVATE = 0x0010

        // OpenGL-waarden (gl.h).
        private const val GL_BGRA = 0x80E1
        private const val GL_UNSIGNED_BYTE = 0x1401
        private const val GL_VERSION = 0x1F02
        private const val GL_PACK_ALIGNMENT = 0x0D05
        private const val GL_RGBA8 = 0x8058
    }

    // -- JNA-interfaces en vaste waarden ---------------------------------------------------------

    private interface User32 : Library {
        fun CreateWindowExA(
            dwExStyle: Int,
            lpClassName: String,
            lpWindowName: String,
            dwStyle: Int,
            x: Int,
            y: Int,
            nWidth: Int,
            nHeight: Int,
            hWndParent: Pointer?,
            hMenu: Pointer?,
            hInstance: Pointer?,
            lpParam: Pointer?,
        ): Pointer?

        fun DestroyWindow(hWnd: Pointer): Boolean
        fun SetWindowPos(
            hWnd: Pointer,
            hWndInsertAfter: Pointer?,
            X: Int,
            Y: Int,
            cx: Int,
            cy: Int,
            uFlags: Int,
        ): Boolean
    }

    private interface Gdi32 : Library {
        fun GetDC(hWnd: Pointer): Pointer?
        fun ReleaseDC(hWnd: Pointer, hDC: Pointer): Int
        fun ChoosePixelFormat(hDC: Pointer, ppfd: Pointer): Int
        fun SetPixelFormat(hDC: Pointer, format: Int, ppfd: Pointer): Boolean
    }

    private interface Opengl32 : Library {
        fun wglCreateContext(hDC: Pointer): Pointer?
        fun wglMakeCurrent(hDC: Pointer?, hglrc: Pointer?): Boolean
        fun wglDeleteContext(hglrc: Pointer): Boolean
        fun wglGetProcAddress(lpszProc: String): Pointer?
        fun glViewport(x: Int, y: Int, width: Int, height: Int)
        fun glReadPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, pixels: Pointer)
        fun glPixelStorei(pname: Int, param: Int)
        fun glGetString(name: Int): Pointer?
    }

    private interface Kernel32 : Library {
        fun GetModuleHandleA(lpModuleName: String?): Pointer?
        fun GetProcAddress(hModule: Pointer?, lpProcName: String): Pointer?
    }

    private interface GetProcAddressCallback : Callback {
        fun invoke(ctx: Pointer?, name: String): Pointer?
    }
}
