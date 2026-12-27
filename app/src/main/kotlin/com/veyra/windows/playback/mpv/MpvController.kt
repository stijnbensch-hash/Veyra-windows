package com.veyra.windows.playback.mpv

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.StringArray
import com.sun.jna.ptr.PointerByReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.util.Locale
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * De speler op libmpv (Apple: `MPVPlayerView` + `PlaybackController`, Strand: `s.aCI`).
 *
 * Opzet:
 *  - de C-API van libmpv-2.dll via JNA ([LibMpv]);
 *  - één gebeurtenisthread leest `mpv_wait_event` en vertaalt de gebeurtenissen naar [state];
 *  - één renderthread tekent zodra mpv een nieuw beeld meldt (`mpv_render_context_update` /
 *    `render`) met de software-render-API in een geheugenbuffer en geeft dat beeld als een Skia-
 *    afbeelding door aan [frameListener]. Zo kan Compose het beeld in de layout zetten en overheen
 *    de bediening tekenen, zonder extra OpenGL-context in het venster.
 *
 * Alle mpv-functies zijn thread-safe (de client-API van mpv mag van elke thread worden aangeroepen);
 * de gebeurtenis- en renderthread zijn daemons en sluiten mee met [close].
 */
class MpvController private constructor(
    private val mpv: LibMpv,
    private val handle: Pointer,
    private val renderContext: Pointer,
) {
    private val _state = MutableStateFlow(MpvState())
    val state: StateFlow<MpvState> = _state.asStateFlow()

    /** Wordt aangeroepen met elk nieuw videobeeld, vanuit de renderthread. */
    @Volatile
    var frameListener: ((Bitmap) -> Unit)? = null

    /**
     * Wordt naast [frameListener] aangeroepen met de ruwe BGRA-bytes van elk nieuw beeld (B,G,R,X; rijlengte
     * in bytes). De Philips Hue-verlichting leest hier alleen een klein raster uit (48×27 punten); de gewone
     * weergave merkt er niets van als er geen luisteraar is.
     */
    @Volatile
    var rawFrameListener: ((ByteArray, Int, Int, Int) -> Unit)? = null

    /** Geeft aan dat het bestand klaar is met laden (en dat de hervatpositie is toegepast). */
    @Volatile
    var loadedListener: ((duration: Double) -> Unit)? = null

    /** Geeft aan dat het afspelen van het bestand is gestopt: afgelopen, gestopt of fout. */
    @Volatile
    var endedListener: ((reason: MpvEndReason, error: MpvError?) -> Unit)? = null

    /** Geeft de nette foutzin door zodra mpv een fout meldt (logregel op error-niveau of laden mislukt). */
    @Volatile
    var errorListener: ((MpvError) -> Unit)? = null

    @Volatile
    private var running = true

    @Volatile
    private var pendingStartSeconds: Double = 0.0

    @Volatile
    private var targetWidth: Int = 0

    @Volatile
    private var targetHeight: Int = 0

    @Volatile
    private var sizeDirty = true

    private val renderSignal = Semaphore(0)
    private val updateCallback = object : LibMpv.UpdateCallback {
        // Kotlin eist anders een niet-null `Pointer`; JNA geeft hier de callbackdata door die we zelf
        // als null meegeven, waardoor elke aanroep een NullPointerException gaf en het beeld nooit
        // werd bijgewerkt (de renderthread bleef op zijn 100 ms-polling hangen).
        override fun invoke(callbackData: Pointer?) {
            renderSignal.release()
        }
    }
    private val eventThread: Thread
    private val renderThread: Thread

    private var buffer: Memory? = null
    private var bufferWidth = 0
    private var bufferHeight = 0
    private var bufferStride = 0
    private var lastPositionEmit = 0L
    private var lastLogError: String? = null
    private var lastErrorLog: String? = null

    init {
        // Sterke referentie naar de callback houden: anders ruimt de GC hem op terwijl mpv hem nog gebruikt.
        mpv.mpv_render_context_set_update_callback(renderContext, updateCallback, null)
        eventThread = Thread({ eventLoop() }, "veyra-mpv-events").apply {
            isDaemon = true
            start()
        }
        renderThread = Thread({ renderLoop() }, "veyra-mpv-render").apply {
            isDaemon = true
            start()
        }
    }

    // MARK: - Afspelen

    /**
     * Laadt een bron in de speler. De koppen (tokens voor Jellyfin/Plex enz.) gaan als HTTP-koppen mee;
     * `User-Agent` wordt de `user-agent`-eigenschap van mpv. [startSeconds] wordt na het laden met een
     * absolute seek toegepast (hervatten).
     */
    fun load(url: String, headers: Map<String, String> = emptyMap(), startSeconds: Double = 0.0) {
        pendingStartSeconds = if (startSeconds.isFinite() && startSeconds > 0) startSeconds else 0.0
        lastErrorLog = null
        applyHeaders(headers)
        _state.update { it.copy(loaded = false, loadError = null, eofReached = false, positionSeconds = pendingStartSeconds, durationSeconds = 0.0) }
        command("loadfile", url, "replace")
    }

    private fun applyHeaders(headers: Map<String, String>) {
        // Eerst de lijst leegmaken, daarna elke kop toevoegen (Strand doet hetzelfde via change-list).
        command("change-list", "http-header-fields", "clr", "")
        for ((key, value) in headers) {
            if (key.equals("User-Agent", ignoreCase = true)) {
                mpv.mpv_set_property_string(handle, "user-agent", value)
            } else if (key.isNotBlank() && value.isNotBlank() && key.none { it == '\r' || it == '\n' } && value.none { it == '\r' || it == '\n' }) {
                command("change-list", "http-header-fields", "append", "$key: $value")
            }
        }
    }

    fun play() = setFlag("pause", false)
    fun pause() = setFlag("pause", true)
    fun togglePause() = setFlag("pause", _state.value.paused.not())

    fun stop() {
        command("stop")
    }

    fun seekAbsolute(seconds: Double) {
        if (!seconds.isFinite()) return
        command("seek", format(seconds.coerceAtLeast(0.0)), "absolute")
        _state.update { it.copy(positionSeconds = seconds.coerceAtLeast(0.0), eofReached = false) }
    }

    fun seekRelative(deltaSeconds: Double) {
        if (!deltaSeconds.isFinite() || deltaSeconds == 0.0) return
        command("seek", format(deltaSeconds), "relative")
    }

    fun setVolume(percent: Int) {
        val value = percent.coerceIn(0, 130)
        setProperty("volume", value.toString())
        _state.update { it.copy(volume = value) }
    }

    fun setMuted(muted: Boolean) = setFlag("mute", muted)

    /** Kiest een audiotrack of ondertitel op nummer; `id == null` zet het spoor uit ("no"). */
    fun selectAudio(id: Int?) {
        setProperty("aid", id?.toString() ?: "no")
        refreshTracks()
    }

    fun selectSubtitle(id: Int?) {
        if (id == null) {
            setProperty("sid", "no")
        } else {
            setProperty("sid", id.toString())
        }
        refreshTracks()
    }

    /** Voegt een los ondertitelbestand toe; met `select = true` wordt het meteen de zichtbare ondertitel. */
    fun addSubtitle(filePath: String, select: Boolean = true) {
        command("sub-add", filePath, if (select) "select" else "auto")
        refreshTracks()
    }

    /** Vertraging van ondertitels in seconden (positief = ondertitel later). */
    fun setSubtitleDelay(seconds: Double) {
        setProperty("sub-delay", format(seconds))
    }

    fun setSubtitleVisibility(visible: Boolean) = setFlag("sub-visibility", visible)

    fun setSubtitleScale(scale: Double) {
        if (scale.isFinite() && scale > 0) setProperty("sub-scale", format(scale))
    }

    fun setAudioDelay(seconds: Double) = setProperty("audio-delay", format(seconds))

    /** De volledige index van de speler (alleen voor het instellingenscherm, niet in de gewone UI). */
    fun setProperty(name: String, value: String) {
        mpv.mpv_set_property_string(handle, name, value)
    }

    fun getPropertyString(name: String): String? {
        val pointer = mpv.mpv_get_property_string(handle, name) ?: return null
        return try {
            pointer.getString(0, "UTF-8")
        } finally {
            mpv.mpv_free(pointer)
        }
    }

    private fun setFlag(name: String, value: Boolean) = setProperty(name, if (value) "yes" else "no")

    private fun command(vararg args: String): Int {
        val result = mpv.mpv_command(handle, StringArray(arrayOf(*args)))
        if (result < 0) lastLogError = errorText(result)
        return result
    }

    private fun errorText(code: Int): String? = runCatching { mpv.mpv_error_string(code) }.getOrNull()

    private fun format(value: Double): String = String.format(Locale.ROOT, "%.3f", value)

    // MARK: - Eigenschappen lezen

    private fun getInt64(name: String): Long? {
        val memory = Memory(8)
        val result = mpv.mpv_get_property(handle, name, LibMpv.FORMAT_INT64, memory)
        return if (result >= 0) memory.getLong(0) else null
    }

    private fun getDouble(name: String): Double? {
        val memory = Memory(8)
        val result = mpv.mpv_get_property(handle, name, LibMpv.FORMAT_DOUBLE, memory)
        return if (result >= 0) memory.getDouble(0) else null
    }

    private fun getFlag(name: String): Boolean? {
        val memory = Memory(4)
        val result = mpv.mpv_get_property(handle, name, LibMpv.FORMAT_FLAG, memory)
        return if (result >= 0) memory.getInt(0) != 0 else null
    }

    private fun getString(name: String): String? {
        val memory = Memory(Native.POINTER_SIZE.toLong())
        val result = mpv.mpv_get_property(handle, name, LibMpv.FORMAT_STRING, memory)
        if (result < 0) return null
        val pointer = memory.getPointer(0) ?: return null
        return try {
            pointer.getString(0, "UTF-8")
        } finally {
            mpv.mpv_free(pointer)
        }
    }

    private fun refreshTracks() {
        val audio = mutableListOf<MpvTrack>()
        val subs = mutableListOf<MpvTrack>()
        var index = 0
        while (index < 64) {
            val type = getString("track-list/$index/type") ?: break
            val id = getInt64("track-list/$index/id")?.toInt() ?: -1
            val language = getString("track-list/$index/lang")?.trim()?.takeIf { it.isNotEmpty() && it != "und" }
            val title = getString("track-list/$index/title")?.trim()?.takeIf { it.isNotEmpty() }
            val forced = getFlag("track-list/$index/forced") ?: false
            val selected = getFlag("track-list/$index/selected") ?: false
            val external = getFlag("track-list/$index/external") ?: false
            val albumArt = getFlag("track-list/$index/albumart") ?: false
            if (id > 0 && !albumArt) {
                val track = MpvTrack(
                    id = id,
                    type = type,
                    language = language,
                    title = title,
                    forced = forced,
                    selected = selected,
                    external = external,
                )
                when (type) {
                    "audio" -> audio += track
                    "sub" -> subs += track
                }
            }
            index += 1
        }
        val audioId = audio.firstOrNull { it.selected }?.id
        val subId = subs.firstOrNull { it.selected }?.id
        _state.update {
            it.copy(
                audioTracks = audio,
                subtitleTracks = subs,
                selectedAudioId = audioId,
                selectedSubtitleId = subId,
                subtitlesDisabled = subId == null,
            )
        }
    }

    // MARK: - Gebeurtenissen

    private fun eventLoop() {
        while (running) {
            val eventPointer = mpv.mpv_wait_event(handle, 0.2) ?: continue
            val eventId = eventPointer.getInt(0)
            if (eventId == LibMpv.EVENT_NONE) continue
            val errorCode = eventPointer.getInt(4)
            val data = eventPointer.getPointer(16)
            when (eventId) {
                LibMpv.EVENT_SHUTDOWN -> {
                    running = false
                }
                LibMpv.EVENT_LOG_MESSAGE -> if (data != null) handleLog(data)
                LibMpv.EVENT_FILE_LOADED -> handleFileLoaded()
                LibMpv.EVENT_END_FILE -> if (data != null) handleEndFile(data)
                LibMpv.EVENT_PROPERTY_CHANGE -> if (data != null) handleProperty(data)
                LibMpv.EVENT_PLAYBACK_RESTART -> {
                    _state.update { it.copy(loaded = true) }
                }
            }
            if (errorCode != 0 && eventId != LibMpv.EVENT_SHUTDOWN && eventId != LibMpv.EVENT_END_FILE) {
                reportError(errorCode, null)
            }
        }
    }

    private fun handleLog(data: Pointer) {
        // mpv_event_log_message: prefix (0), level (8), text (16), log_level (24).
        // Een logregel op error-niveau is geen mislukte laadpoging: mpv schrijft er ook
        // proefmeldingen over hardware-decoders (dxva2, CUDA, AVHWDeviceContext) die daarna
        // netjes op software vallen. Alleen een echt mislukte bron (END_FILE met fout) is fataal,
        // dus hier bewaren we de regel alleen voor de foutmelding en het diagnosebestand.
        val level = data.getPointer(8)?.getString(0, "UTF-8") ?: ""
        if (level != "error" && level != "fatal") return
        val text = data.getPointer(16)?.getString(0, "UTF-8")?.trim() ?: return
        if (text == lastLogError) return
        lastLogError = text
        lastErrorLog = text.take(400)
    }

    private fun handleFileLoaded() {
        val start = pendingStartSeconds
        pendingStartSeconds = 0.0
        val duration = getDouble("duration") ?: 0.0
        if (start > 0.5) {
            command("seek", format(start), "absolute")
        }
        val pause = getFlag("pause") ?: false
        _state.update {
            it.copy(
                loaded = true,
                paused = pause,
                durationSeconds = if (duration.isFinite() && duration > 0) duration else it.durationSeconds,
                positionSeconds = if (start > 0.5) start else it.positionSeconds,
                loadError = null,
            )
        }
        refreshTracks()
        loadedListener?.invoke(duration)
    }

    private fun handleEndFile(data: Pointer) {
        // mpv_event_end_file: reason (0), error (4), playlist_entry_id (8), ...
        val reason = MpvEndReason.of(data.getInt(0))
        val errorCode = data.getInt(4)
        if (reason == MpvEndReason.Redirect) return
        val error = if (reason == MpvEndReason.Error || errorCode != 0) {
            MpvError(
                code = errorCode,
                message = MpvRecovery.message(errorCode, errorText(errorCode)),
                raw = lastErrorLog ?: errorText(errorCode),
            )
        } else {
            null
        }
        _state.update { it.copy(loaded = false, eofReached = reason == MpvEndReason.Eof, loadError = error?.message) }
        if (error != null) errorListener?.invoke(error)
        endedListener?.invoke(reason, error)
    }

    private fun handleProperty(data: Pointer) {
        // mpv_event_property: name (0), format (8), data (16)
        val namePointer = data.getPointer(0) ?: return
        val name = namePointer.getString(0, "UTF-8")
        val format = data.getInt(8)
        val valuePointer = data.getPointer(16)
        when (name) {
            "pause" -> {
                val paused = format == LibMpv.FORMAT_FLAG && valuePointer != null && valuePointer.getInt(0) != 0
                _state.update { it.copy(paused = paused) }
            }
            "eof-reached" -> {
                val eof = format == LibMpv.FORMAT_FLAG && valuePointer != null && valuePointer.getInt(0) != 0
                _state.update { it.copy(eofReached = eof) }
            }
            "time-pos" -> {
                val position = if (format == LibMpv.FORMAT_DOUBLE && valuePointer != null) valuePointer.getDouble(0) else null
                if (position != null && position.isFinite()) {
                    val duration = getDouble("duration")?.takeIf { it.isFinite() && it > 0 } ?: _state.value.durationSeconds
                    val now = System.currentTimeMillis()
                    if (now - lastPositionEmit >= POSITION_EMIT_MS || duration != _state.value.durationSeconds) {
                        lastPositionEmit = now
                        _state.update { it.copy(positionSeconds = position, durationSeconds = duration) }
                    }
                }
            }
            "duration" -> {
                val duration = if (format == LibMpv.FORMAT_DOUBLE && valuePointer != null) valuePointer.getDouble(0) else null
                if (duration != null && duration.isFinite() && duration > 0) {
                    _state.update { it.copy(durationSeconds = duration) }
                    loadedListener?.invoke(duration)
                }
            }
            "track-list" -> refreshTracks()
            "volume" -> {
                val volume = when {
                    format == LibMpv.FORMAT_INT64 && valuePointer != null -> valuePointer.getLong(0).toInt()
                    format == LibMpv.FORMAT_DOUBLE && valuePointer != null -> valuePointer.getDouble(0).toInt()
                    else -> null
                }
                if (volume != null) _state.update { it.copy(volume = volume) }
            }
            "paused-for-cache" -> {
                val buffering = format == LibMpv.FORMAT_FLAG && valuePointer != null && valuePointer.getInt(0) != 0
                _state.update { it.copy(buffering = buffering) }
            }
        }
    }

    private fun reportError(code: Int, raw: String?) {
        val error = MpvError(code = code, message = MpvRecovery.message(code, raw), raw = raw)
        _state.update { it.copy(loadError = error.message) }
        errorListener?.invoke(error)
    }

    // MARK: - Beeld

    /**
     * Zegt op welke maat (in pixels) mpv moet tekenen. De UI roept dit aan vanuit de layout; mpv schaalt
     * het beeld met zwarte randen passend in die maat, net als een gewone videospeler.
     */
    fun setRenderSize(widthPx: Int, heightPx: Int) {
        if (widthPx <= 0 || heightPx <= 0) return
        // Begrenzen: software-renderen op 1080p is het hoogste wat op gewone pc's soepel blijft.
        var width = widthPx.coerceAtMost(MAX_RENDER_WIDTH)
        var height = heightPx.coerceAtMost(MAX_RENDER_HEIGHT)
        if (widthPx > MAX_RENDER_WIDTH || heightPx > MAX_RENDER_HEIGHT) {
            val scale = minOf(MAX_RENDER_WIDTH.toDouble() / widthPx, MAX_RENDER_HEIGHT.toDouble() / heightPx)
            width = (widthPx * scale).toInt().coerceAtLeast(16)
            height = (heightPx * scale).toInt().coerceAtLeast(16)
        }
        width = width and 1.inv()
        height = height and 1.inv()
        if (width == targetWidth && height == targetHeight) return
        targetWidth = width
        targetHeight = height
        sizeDirty = true
        renderSignal.release()
    }

    private fun renderLoop() {
        while (running) {
            val woken = try {
                renderSignal.tryAcquire(100, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                break
            }
            if (!running) break
            val flags = try {
                mpv.mpv_render_context_update(renderContext)
            } catch (_: Throwable) {
                continue
            }
            val wantsFrame = (flags and LibMpv.RENDER_UPDATE_FRAME) != 0L
            if (!wantsFrame && !sizeDirty) continue
            if (targetWidth <= 0 || targetHeight <= 0) continue
            renderFrame(force = sizeDirty)
        }
    }

    private fun ensureBuffer(width: Int, height: Int) {
        // Rijen op 64 bytes uitgelijnd (eis van mpv's software-renderer voor snelle paden).
        val stride = ((width * 4 + 63) / 64) * 64
        if (buffer == null || bufferWidth != width || bufferHeight != height) {
            buffer = Memory((stride.toLong() * height).coerceAtLeast(64))
            bufferWidth = width
            bufferHeight = height
            bufferStride = stride
            // Een nieuwe buffer is altijd een nieuwe maat: mpv moet opnieuw tekenen.
            sizeDirty = false
        }
    }

    private fun renderFrame(force: Boolean) {
        val width = targetWidth
        val height = targetHeight
        if (width <= 0 || height <= 0) return
        ensureBuffer(width, height)
        val pixels = buffer ?: return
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

        val result = mpv.mpv_render_context_render(renderContext, params)
        // Houd de hulpbuffers bereikbaar tot na de native aanroep; JNA geeft het geheugen vrij
        // zodra de Java-objecten niet meer bereikbaar zijn.
        java.lang.ref.Reference.reachabilityFence(sizeMemory)
        java.lang.ref.Reference.reachabilityFence(formatMemory)
        java.lang.ref.Reference.reachabilityFence(strideMemory)
        java.lang.ref.Reference.reachabilityFence(params)
        if (result < 0) {
            if (force) sizeDirty = true
            return
        }
        mpv.mpv_render_context_report_swap(renderContext)

        val listener = frameListener
        val rawListener = rawFrameListener
        if (listener == null && rawListener == null) return
        // Het beeldsysteem is "bgr0" (B,G,R,X); Skia's BGRA_8888 met OPAQUE gebruikt dezelfde bytevolgorde
        // en negeert de vierde byte.
        runCatching {
            val byteCount = stride * height
            val bytes = ByteArray(byteCount)
            pixels.read(0, bytes, 0, byteCount)
            rawListener?.let { raw -> runCatching { raw(bytes, width, height, stride) } }
            if (listener != null) {
                val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
                val bitmap = Bitmap()
                bitmap.installPixels(info, bytes, stride)
                listener(bitmap)
            }
        }
    }

    // MARK: - Sluiten

    /** Stopt de speler en geeft alle mpv-middelen vrij. Veilig om meer dan één keer aan te roepen. */
    @Synchronized
    fun close() {
        if (!running && !eventThread.isAlive && !renderThread.isAlive) {
            runCatching { mpv.mpv_render_context_free(renderContext) }
            runCatching { mpv.mpv_terminate_destroy(handle) }
            return
        }
        running = false
        runCatching { command("quit") }
        runCatching { mpv.mpv_wakeup(handle) }
        renderSignal.release()
        runCatching { eventThread.join(1500) }
        runCatching { renderThread.join(1500) }
        frameListener = null
        rawFrameListener = null
        loadedListener = null
        endedListener = null
        errorListener = null
        runCatching { mpv.mpv_render_context_free(renderContext) }
        runCatching { mpv.mpv_terminate_destroy(handle) }
        buffer = null
    }

    companion object {
        private const val POSITION_EMIT_MS = 100L
        private const val MAX_RENDER_WIDTH = 1920
        private const val MAX_RENDER_HEIGHT = 1080

        /**
         * Maakt de speler: laadt libmpv, zet de opties (Strand: `vo=libmpv`, `hwdec=auto-safe`,
         * `keep-open=yes`, `idle=yes`, geen config/bediening van mpv zelf) en maakt de software-render-
         * context. Geeft null met een melding in [error] als niet alles lukt.
         */
        fun create(error: (String) -> Unit): MpvController? {
            val library = LibMpv.load()
            if (library == null) {
                val detail = LibMpv.lastLoadFailure?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                error("libmpv-2.dll is niet gevonden of kon niet worden geladen. Zet het bestand naast Veyra.exe (in de map van de app, in app\\resources\\mpv of in %APPDATA%\\Veyra).$detail")
                return null
            }
            val handle = library.mpv_create()
            if (handle == null) {
                error("De speler kon niet worden gestart (mpv_create mislukte).")
                return null
            }
            val options = listOf(
                "vo" to "libmpv",
                "hwdec" to "auto-safe",
                "keep-open" to "yes",
                "idle" to "yes",
                "config" to "no",
                "terminal" to "no",
                "input-default-bindings" to "no",
                "input-vo-keyboard" to "no",
                "osc" to "no",
                "osd-level" to "0",
                "ytdl" to "no",
                "audio-client-name" to "Veyra",
                "title" to "Veyra",
                "cache" to "yes",
                "demuxer-max-bytes" to "200MiB",
                "demuxer-readahead-secs" to "30",
                "sub-auto" to "fuzzy",
                "network-timeout" to "30",
                "tls-verify" to "yes",
                "demuxer-lavf-o" to "protocol_blacklist=file",
                "user-agent" to "Veyra v0.3",
            )
            var failure: String? = null
            for ((name, value) in options) {
                val result = library.mpv_set_option_string(handle, name, value)
                if (result < 0 && name == "vo") {
                    failure = "De optie $name kon niet worden gezet: ${library.mpv_error_string(result)}"
                }
            }
            if (failure != null) {
                runCatching { library.mpv_terminate_destroy(handle) }
                error(failure)
                return null
            }
            val initResult = library.mpv_initialize(handle)
            if (initResult < 0) {
                runCatching { library.mpv_terminate_destroy(handle) }
                error("De speler kon niet worden gestart: ${library.mpv_error_string(initResult) ?: "foutcode $initResult"}.")
                return null
            }
            library.mpv_request_log_messages(handle, "error")

            val renderContext = createRenderContext(library, handle)
            if (renderContext == null) {
                runCatching { library.mpv_terminate_destroy(handle) }
                error("De beeldweergave van de speler kon niet worden gestart (mpv_render_context_create mislukte).")
                return null
            }

            // Eigenschappen die de speler volgt; mpv stuurt bij elke wijziging een gebeurtenis.
            library.mpv_observe_property(handle, OBS_PAUSE, "pause", LibMpv.FORMAT_FLAG)
            library.mpv_observe_property(handle, OBS_EOF, "eof-reached", LibMpv.FORMAT_FLAG)
            library.mpv_observe_property(handle, OBS_TIME, "time-pos", LibMpv.FORMAT_DOUBLE)
            library.mpv_observe_property(handle, OBS_DURATION, "duration", LibMpv.FORMAT_DOUBLE)
            library.mpv_observe_property(handle, OBS_TRACKS, "track-list", LibMpv.FORMAT_NONE)
            library.mpv_observe_property(handle, OBS_VOLUME, "volume", LibMpv.FORMAT_DOUBLE)
            library.mpv_observe_property(handle, OBS_BUFFERING, "paused-for-cache", LibMpv.FORMAT_FLAG)

            return MpvController(library, handle, renderContext)
        }

        private fun createRenderContext(library: LibMpv, handle: Pointer): Pointer? {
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

        private const val OBS_PAUSE = 1L
        private const val OBS_EOF = 2L
        private const val OBS_TIME = 3L
        private const val OBS_DURATION = 4L
        private const val OBS_TRACKS = 5L
        private const val OBS_VOLUME = 6L
        private const val OBS_BUFFERING = 7L
    }
}
