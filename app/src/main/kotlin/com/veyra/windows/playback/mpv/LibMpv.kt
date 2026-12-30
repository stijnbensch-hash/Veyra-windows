package com.veyra.windows.playback.mpv

import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.StringArray
import com.sun.jna.ptr.PointerByReference
import java.io.File

/**
 * De C-API van libmpv-2.dll (mpv's publieke client-API), via JNA (Apple gebruikt libmpv via een
 * Swift-wrapper, Strand voor Windows via precies deze JNA-interface). Alleen de functies die de
 * speler nodig heeft; de vaste constanten komen uit `include/mpv/client.h` en `include/mpv/render.h`.
 *
 * De software-render-API (`sw`) tekent het beeld in een geheugenbuffer die Compose als afbeelding
 * toont; de GPU-achterkant gebruikt de OpenGL-API (`opengl`) met HDR-toonmapping. Zo hoeft er geen
 * OpenGL-context in het gewone venster te zitten en kan de bediening er altijd overheen.
 */
interface LibMpv : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(ctx: Pointer): Int
    fun mpv_terminate_destroy(ctx: Pointer)
    fun mpv_error_string(error: Int): String?
    fun mpv_free(data: Pointer)

    fun mpv_set_option_string(ctx: Pointer, name: String, value: String): Int
    fun mpv_set_property_string(ctx: Pointer, name: String, value: String): Int
    fun mpv_get_property_string(ctx: Pointer, name: String): Pointer?

    /** `data` is wat de C-API verwacht: een geldige `void*` naar de uitvoer (string: `char**`, getal: wijzer naar het getal). */
    fun mpv_get_property(ctx: Pointer, name: String, format: Int, data: Pointer): Int
    fun mpv_command(ctx: Pointer, args: StringArray): Int
    fun mpv_command_async(ctx: Pointer, replyUserdata: Long, args: StringArray): Int

    fun mpv_observe_property(ctx: Pointer, replyUserdata: Long, name: String, format: Int): Int
    fun mpv_request_log_messages(ctx: Pointer, minLevel: String): Int
    fun mpv_wait_event(ctx: Pointer, timeoutSeconds: Double): Pointer?
    fun mpv_wakeup(ctx: Pointer)

    fun mpv_render_context_create(context: PointerByReference, ctx: Pointer, params: Pointer): Int
    fun mpv_render_context_set_update_callback(context: Pointer, callback: UpdateCallback, callbackData: Pointer?)
    fun mpv_render_context_update(context: Pointer): Long
    fun mpv_render_context_render(context: Pointer, params: Pointer): Int
    fun mpv_render_context_report_swap(context: Pointer)
    fun mpv_render_context_free(context: Pointer)

    /** `include/mpv/stream_cb.h`: mpv leest adressen met dit protocol via onze eigen functies. */
    fun mpv_stream_cb_add_ro(ctx: Pointer, protocol: String, userData: Pointer?, openFn: StreamOpenCallback): Int

    interface StreamOpenCallback : Callback {
        fun invoke(userData: Pointer?, uri: Pointer?, info: Pointer?): Int
    }

    interface StreamReadCallback : Callback {
        fun invoke(cookie: Pointer?, buffer: Pointer?, count: Long): Long
    }

    interface StreamSeekCallback : Callback {
        fun invoke(cookie: Pointer?, offset: Long): Long
    }

    interface StreamSizeCallback : Callback {
        fun invoke(cookie: Pointer?): Long
    }

    interface StreamCloseCallback : Callback {
        fun invoke(cookie: Pointer?)
    }

    interface UpdateCallback : Callback {
        /** `callbackData` is de `void *` die bij het zetten van de callback is meegegeven; die mag null zijn. */
        fun invoke(callbackData: Pointer?)
    }

    companion object {
        // mpv_format (client.h)
        const val FORMAT_NONE = 0
        const val FORMAT_STRING = 1
        const val FORMAT_FLAG = 3
        const val FORMAT_INT64 = 4
        const val FORMAT_DOUBLE = 5

        // mpv_event_id (client.h)
        const val EVENT_NONE = 0
        const val EVENT_SHUTDOWN = 1
        const val EVENT_LOG_MESSAGE = 2
        const val EVENT_START_FILE = 6
        const val EVENT_END_FILE = 7
        const val EVENT_FILE_LOADED = 8
        const val EVENT_SEEK = 20
        const val EVENT_PLAYBACK_RESTART = 21
        const val EVENT_PROPERTY_CHANGE = 22

        // mpv_end_file_reason (client.h)
        const val END_FILE_EOF = 0
        const val END_FILE_STOP = 2
        const val END_FILE_ERROR = 4
        const val END_FILE_REDIRECT = 5

        // mpv_error (client.h)
        const val ERROR_SUCCESS = 0
        const val ERROR_PROPERTY_NOT_FOUND = -8
        const val ERROR_PROPERTY_UNAVAILABLE = -10
        const val ERROR_LOADING_FAILED = -13

        // mpv_render_param_type (render.h)
        const val RENDER_PARAM_INVALID = 0
        const val RENDER_PARAM_API_TYPE = 1
        const val RENDER_PARAM_OPENGL_INIT_PARAMS = 2
        const val RENDER_PARAM_OPENGL_FBO = 3
        const val RENDER_PARAM_FLIP_Y = 4
        const val RENDER_PARAM_SW_SIZE = 17
        const val RENDER_PARAM_SW_FORMAT = 18
        const val RENDER_PARAM_SW_STRIDE = 19
        const val RENDER_PARAM_SW_POINTER = 20
        const val RENDER_PARAM_D3D11_INIT_PARAMS = 21
        const val RENDER_PARAM_D3D11_FBO = 22
        const val RENDER_PARAM_RENDERER = 23

        const val RENDER_UPDATE_FRAME = 1L

        /** De laatste laadfout van JNA, zodat de speler kan zeggen waarom de bibliotheek niet laadde. */
        @Volatile
        var lastLoadFailure: String? = null
            private set

        /** De mappen waarin de bibliotheek wordt gezocht (naast de app, in de uitgiftemap enzovoort). */
        internal fun searchDirs(extraDirs: List<String> = emptyList()): List<String> {
            val roots = LinkedHashSet<String>()
            extraDirs.filter { it.isNotBlank() }.forEach { roots += it }
            System.getProperty("veyra.mpvDir")?.takeIf { it.isNotBlank() }?.let { roots += it }
            System.getProperty("compose.application.resources.dir")?.takeIf { it.isNotBlank() }?.let { roots += it }
            // De map van Veyra.exe (jpackage) en de map van de jar of draagbare map.
            System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }?.let { path ->
                runCatching { File(path).parentFile?.absolutePath }.getOrNull()?.let { roots += it }
            }
            runCatching {
                val location = File(LibMpv::class.java.protectionDomain.codeSource.location.toURI())
                val base = if (location.isDirectory) location else location.parentFile
                if (base != null) {
                    roots += base.absolutePath
                    base.parentFile?.let { roots += it.absolutePath }
                }
            }
            System.getProperty("user.dir")?.takeIf { it.isNotBlank() }?.let { roots += it }
            System.getenv("APPDATA")?.takeIf { it.isNotBlank() }?.let { roots += File(it, "Veyra").absolutePath }
            System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }?.let { roots += File(it, "Veyra").absolutePath }
            System.getenv("SystemRoot")?.takeIf { it.isNotBlank() }?.let { roots += File(it, "System32").absolutePath }
            System.getenv("WINDIR")?.takeIf { it.isNotBlank() }?.let { roots += File(it, "System32").absolutePath }
            val dirs = LinkedHashSet<String>()
            for (root in roots) {
                dirs += root
                // De installateur legt de bibliotheek in `app/resources/mpv`; ook `lib` en `bin` zijn
                // gangbare plekken (Apple: dezelfde zoekvolgorde rond de app).
                for (sub in listOf("mpv", "lib", "bin")) dirs += File(root, sub).absolutePath
            }
            dirs += "/opt/homebrew/lib"
            dirs += "/usr/local/lib"
            return dirs.toList()
        }

        /**
         * Laadt libmpv uit de appmap, de uitgiftemap (`resources/mpv`), `%APPDATA%\Veyra`, de
         * Windows-systeemmap of een meegegeven map. Geeft null als de bibliotheek nergens te vinden
         * of niet te laden is; de app toont dan een duidelijke melding in plaats van te crashen
         * (Apple: `MPVPlayerError.libraryMissing`).
         */
        fun load(extraDirs: List<String> = emptyList()): LibMpv? {
            lastLoadFailure = null
            val existing = searchDirs(extraDirs).filter { runCatching { File(it).isDirectory }.getOrDefault(false) }
            for (dir in existing) {
                runCatching {
                    NativeLibrary.addSearchPath("mpv-2", dir)
                    NativeLibrary.addSearchPath("libmpv-2", dir)
                    NativeLibrary.addSearchPath("mpv", dir)
                }
            }
            // JNA leest `jna.encoding` bij het laden: mpv verwacht UTF-8 voor paden en titels, ook op Windows.
            if (System.getProperty("jna.encoding").isNullOrBlank()) System.setProperty("jna.encoding", "UTF-8")
            var failure: Throwable? = null
            for (name in listOf("libmpv-2", "mpv-2", "mpv")) {
                try {
                    return Native.load(name, LibMpv::class.java)
                } catch (error: Throwable) {
                    failure = error
                    // volgende naam proberen
                }
            }
            lastLoadFailure = failure?.message
            return null
        }
    }
}
