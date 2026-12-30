package com.veyra.windows.playback.mpv

import com.sun.jna.CallbackReference
import com.sun.jna.CallbackThreadInitializer
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Geeft mpv een bestand via [SingleConnectionReader] in plaats van via zijn eigen HTTP-lezer
 * (`mpv_stream_cb_add_ro` uit `include/mpv/stream_cb.h`). mpv opent `veyrafilm://<nummer>` en vraagt
 * daarna bytes; het echte adres komt niet bij mpv en dus ook niet in zijn meldingen.
 *
 * mpv bewaart alleen de adressen van de functies hieronder. Dit object houdt ze zelf vast zolang de
 * app draait, want na een opruiming door Java zou mpv in vrijgegeven geheugen springen.
 */
internal object MpvStreamBridge {
    private const val PROTOCOL = "veyrafilm"

    // include/mpv/client.h
    private const val ERROR_LOADING_FAILED = -13
    private const val ERROR_UNSUPPORTED = -18L
    private const val ERROR_GENERIC = -20L

    private val numbers = AtomicLong(0)
    private val waiting = ConcurrentHashMap<Long, SingleConnectionReader>()
    private val open = ConcurrentHashMap<Long, SingleConnectionReader>()
    private val buffers = ThreadLocal.withInitial { ByteArray(256 * 1024) }

    private val readFn = object : LibMpv.StreamReadCallback {
        override fun invoke(cookie: Pointer?, buffer: Pointer?, count: Long): Long {
            val reader = open[Pointer.nativeValue(cookie)] ?: return -1
            if (buffer == null) return -1
            return runCatching {
                val scratch = buffers.get()
                val read = reader.read(scratch, minOf(count, scratch.size.toLong()).toInt())
                if (read > 0) buffer.write(0, scratch, 0, read)
                read.toLong()
            }.getOrDefault(-1L)
        }
    }

    private val seekFn = object : LibMpv.StreamSeekCallback {
        override fun invoke(cookie: Pointer?, offset: Long): Long {
            val reader = open[Pointer.nativeValue(cookie)] ?: return ERROR_GENERIC
            if (!reader.seekable) return ERROR_UNSUPPORTED
            return runCatching { reader.seek(offset) }.getOrDefault(-1L).takeIf { it >= 0 } ?: ERROR_GENERIC
        }
    }

    private val sizeFn = object : LibMpv.StreamSizeCallback {
        override fun invoke(cookie: Pointer?): Long =
            open[Pointer.nativeValue(cookie)]?.size?.takeIf { it > 0 } ?: ERROR_UNSUPPORTED
    }

    private val closeFn = object : LibMpv.StreamCloseCallback {
        override fun invoke(cookie: Pointer?) {
            open.remove(Pointer.nativeValue(cookie))?.let { reader -> runCatching { reader.close() } }
        }
    }

    private val cancelFn = object : LibMpv.StreamCloseCallback {
        override fun invoke(cookie: Pointer?) {
            open[Pointer.nativeValue(cookie)]?.cancel()
        }
    }

    private val openFn = object : LibMpv.StreamOpenCallback {
        override fun invoke(userData: Pointer?, uri: Pointer?, info: Pointer?): Int {
            val number = uri?.getString(0, "UTF-8")?.substringAfterLast('/')?.toLongOrNull()
            val reader = number?.let(waiting::remove)
            if (number == null || reader == null || info == null) return ERROR_LOADING_FAILED
            if (!runCatching { reader.open() }.getOrDefault(false)) {
                reader.close()
                return ERROR_LOADING_FAILED
            }
            open[number] = reader
            // mpv_stream_cb_info: cookie, read, seek, size, close, cancel; zes wijzers achter elkaar.
            val step = Native.POINTER_SIZE.toLong()
            info.setPointer(0, Pointer.createConstant(number))
            info.setPointer(step, CallbackReference.getFunctionPointer(readFn))
            info.setPointer(step * 2, CallbackReference.getFunctionPointer(seekFn))
            info.setPointer(step * 3, CallbackReference.getFunctionPointer(sizeFn))
            info.setPointer(step * 4, CallbackReference.getFunctionPointer(closeFn))
            info.setPointer(step * 5, CallbackReference.getFunctionPointer(cancelFn))
            return 0
        }
    }

    init {
        // De leesthread van mpv blijft aan Java vast; anders kost elk blok een nieuwe koppeling.
        val initializer = CallbackThreadInitializer(true, false, "veyra-mpv-film")
        for (callback in listOf(openFn, readFn, seekFn, sizeFn, closeFn, cancelFn)) {
            Native.setCallbackThreadInitializer(callback, initializer)
        }
    }

    /** Meldt het protocol aan bij deze speler; `false` als deze libmpv het niet kent. */
    fun register(mpv: LibMpv, handle: Pointer): Boolean =
        runCatching { mpv.mpv_stream_cb_add_ro(handle, PROTOCOL, null, openFn) >= 0 }.getOrDefault(false)

    /** Eén klaargezet bestand: het adres voor mpv, en de lezer om hem af te kunnen breken. */
    class Film internal constructor(private val number: Long, private val reader: SingleConnectionReader) {
        val address: String get() = "$PROTOCOL://$number"

        /** Breekt ook een opening af die nog op de aanbieder wacht; anders wacht het sluiten daarop mee. */
        fun abandon() {
            waiting.remove(number)
            reader.cancel()
        }
    }

    fun film(url: String, headers: Map<String, String>): Film {
        val number = numbers.incrementAndGet()
        val reader = SingleConnectionReader(url, headers)
        waiting[number] = reader
        return Film(number, reader)
    }
}
