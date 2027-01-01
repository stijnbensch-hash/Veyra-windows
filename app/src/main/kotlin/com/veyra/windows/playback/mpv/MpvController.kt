package com.veyra.windows.playback.mpv

import kotlin.math.roundToInt

import com.veyra.windows.data.iptv.LineRefused
import com.veyra.windows.data.iptv.ProviderLine
import com.veyra.windows.data.playback.SubtitleBackground
import com.veyra.windows.data.playback.SubtitlePosition
import com.veyra.windows.data.playback.SubtitleSize
import com.veyra.windows.data.playback.SubtitleSpan

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.StringArray
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.util.Locale
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * De speler op libmpv (Apple: `MPVPlayerView` + `PlaybackController`, Strand: `s.aCI`).
 *
 * Opzet:
 *  - de C-API van libmpv-2.dll via JNA ([LibMpv]);
 *  - één gebeurtenisthread leest `mpv_wait_event` en vertaalt de gebeurtenissen naar [state];
 *  - één renderthread tekent zodra mpv een nieuw beeld meldt (`mpv_render_context_update` /
 *    `render`) via de gekozen renderaankant ([VideoBackend]) en geeft dat beeld als een Skia-
 *    afbeelding door aan [frameListener]. Zo kan Compose het beeld in de layout zetten en overheen
 *    de bediening tekenen. Op Windows tekent de GPU-achterkant via Direct3D 11 zero-copy in Skia;
 *    zonder D3D11 valt de speler terug op OpenGL en daarna op de software-renderer.
 *
 * Alle mpv-functies zijn thread-safe (de client-API van mpv mag van elke thread worden aangeroepen);
 * de gebeurtenis- en renderthread zijn daemons en sluiten mee met [close].
 */
class MpvController private constructor(
    private val mpv: LibMpv,
    private val handle: Pointer,
    private val renderContext: Pointer,
    private val backend: VideoBackend,
) {
    private val _state = MutableStateFlow(MpvState())
    val state: StateFlow<MpvState> = _state.asStateFlow()

    /** Wordt aangeroepen met elk nieuw videobeeld, vanuit de renderthread. De afnemer sluit het frame. */
    @Volatile
    var frameListener: ((VideoFrame) -> Unit)? = null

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
    /** Of [close] de mpv-middelen al heeft vrijgegeven. */
    private var closed = false

    /** Bewaakt het vrijgeven van de rendercontext tegen een late `report_swap` vanuit de UI. */
    private val lifecycleLock = Any()
    private var renderContextFreed = false

    /** De laatst gezette audiovertraging en filterketen, zodat een gelijke stand mpv niet opnieuw initialiseert. */
    private var appliedAudioDelay = 0.0
    private var appliedAudioFilters = ""
    /** De startoptie is `stereo`; `setAudioChannels(false)` zet `auto-safe` en dat onthouden we hier. */
    private var appliedAudioChannels = "stereo"

    @Volatile
    private var pendingStartSeconds: Double = 0.0

    /** Het bestand dat via [MpvStreamBridge] speelt, en of deze libmpv dat kan. */
    private var film: MpvStreamBridge.Film? = null
    private val readsFilms = MpvStreamBridge.register(mpv, handle)

    /** Onder welke kijkbeurt deze speler bij een aanbieder opent; de vakken van Multiview delen er één (Apple: `ProviderLine.Viewing`). */
    @Volatile
    var viewing = ProviderLine.Viewing()

    /** Bewaakt wat er openstaat: openen gebeurt buiten de hoofdthread, stoppen kan van overal. */
    private val doorLock = Any()

    @Volatile
    private var hold: ProviderLine.Hold? = null

    /** Telt op bij elke andere keuze; wie nog op zijn beurt wacht merkt zo dat het niet meer hoeft. */
    private val turn = AtomicInteger()
    private val leave: () -> Unit = { stop() }

    /** Met `keep-open` meldt mpv het einde alleen via `eof-reached`; één keer per keer uitspelen doorgeven. */
    @Volatile
    private var endReported = false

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

    /** Het spoor dat onzichtbaar meeloopt, en wat eruit gelezen is. */
    @Volatile
    private var referenceSubtitleId: Int? = null
    private val referenceLines = java.util.concurrent.ConcurrentLinkedQueue<SubtitleSpan>()
    @Volatile
    private var lastReferenceLine: SubtitleSpan? = null
    private var lastReferenceRead = 0L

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
    /**
     * De teletekstpagina die mpv moet tonen (Apple: `teletextPageOverride`, W1478); `null` laat de
     * pagina uit de zendertabel staan. Alleen 100–899 telt.
     */
    fun setTeletextPage(page: Int?) {
        val value = page?.takeIf { it in 100..899 }
        if (value == null) {
            runCatching { mpv.mpv_set_property_string(handle, "teletext-page", "no") }
        } else {
            runCatching { mpv.mpv_set_property_string(handle, "teletext-page", value.toString()) }
        }
    }

    fun load(
        url: String,
        headers: Map<String, String> = emptyMap(),
        startSeconds: Double = 0.0,
        /** Een film van een aanbieder die maar één verbinding toelaat; zie [SingleConnectionReader]. */
        oneConnection: Boolean = false,
    ) {
        val mine = turn.incrementAndGet()
        pendingStartSeconds = if (startSeconds.isFinite() && startSeconds > 0) startSeconds else 0.0
        lastErrorLog = null
        endReported = false
        _state.update { it.copy(loaded = false, pictureShown = false, loadError = null, eofReached = false, positionSeconds = pendingStartSeconds, durationSeconds = 0.0) }
        val door = ProviderLine.shared
        if (!door.counts(url)) {
            synchronized(doorLock) {
                open(url, headers, oneConnection)
                releaseHold()
            }
            return
        }
        // Een aanbieder laat vaak maar één verbinding toe: eerst dicht, dan pas de volgende open.
        synchronized(doorLock) { closeStream() }
        viewing.root.closers.addIfAbsent(leave)
        door.begin(viewing)
        Thread({ enter(url, headers, oneConnection, mine) }, "veyra-aanbieder").apply {
            isDaemon = true
            start()
        }
    }

    /** Wacht op de plek bij de aanbieder en opent dan de stroom. */
    private fun enter(url: String, headers: Map<String, String>, oneConnection: Boolean, mine: Int) {
        val isGone = { turn.get() != mine || !running }
        val taken = try {
            ProviderLine.shared.take(url, viewing, isGone)
        } catch (refused: LineRefused) {
            if (isGone()) return
            val error = MpvError(code = MpvError.LINE_BUSY, message = refused.message ?: LineRefused.STILL_OPEN, raw = null)
            _state.update { it.copy(loadError = error.message) }
            errorListener?.invoke(error)
            return
        } catch (_: java.io.IOException) {
            return
        }
        synchronized(doorLock) {
            if (isGone()) {
                if (taken != null) ProviderLine.shared.give(taken)
            } else {
                hold = taken
                open(url, headers, oneConnection)
            }
        }
    }

    /** Onder het slot. */
    private fun open(url: String, headers: Map<String, String>, oneConnection: Boolean) {
        applyHeaders(headers)
        val previous = film
        val next = if (oneConnection && readsFilms) MpvStreamBridge.film(url, headers) else null
        film = next
        command("loadfile", next?.address ?: url, "replace")
        // Pas na de opdracht: mpv weet dan dat het vorige bestand vervangen is en meldt geen laadfout.
        previous?.abandon()
    }

    /** Onder het slot. */
    private fun closeStream() {
        if (!running) return
        command("stop")
        film?.abandon()
        film = null
        releaseHold()
    }

    /** Onder het slot. */
    private fun releaseHold() {
        hold?.let { ProviderLine.shared.give(it) }
        hold = null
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
        turn.incrementAndGet()
        synchronized(doorLock) { closeStream() }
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
        val value = percent.coerceIn(0, PlaybackVolume.MAX)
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

    /**
     * Kiest de tweede ondertitel naast de gewone (Apple: `selectSecondSubtitle`). mpv toont beide sporen
     * tegelijk; `id == null` zet de tweede uit ("no"). De gekozen id staat in [MpvState.secondarySubtitleId].
     */
    fun selectSecondSubtitle(id: Int?) {
        referenceSubtitleId = null
        setFlag("secondary-sub-visibility", true)
        setProperty("secondary-sid", id?.toString() ?: "no")
        refreshTracks()
    }

    /**
     * Leest een ondertitelspoor uit het bestand onzichtbaar mee, als maat voor een gedownloade ondertitel. Gebruikt de plek
     * van de tweede ondertitel; kiest de kijker daar zelf iets, dan wint die. `null` stopt ermee.
     */
    fun followReferenceSubtitle(id: Int?) {
        if (!running || id == referenceSubtitleId) return
        referenceSubtitleId = id
        lastReferenceLine = null
        referenceLines.clear()
        if (id == null) {
            setProperty("secondary-sid", "no")
            setFlag("secondary-sub-visibility", true)
        } else {
            setFlag("secondary-sub-visibility", false)
            setProperty("secondary-sub-delay", "0")
            setProperty("secondary-sid", id.toString())
        }
        refreshTracks()
    }

    /** De regels van het meegelezen spoor sinds de vorige keer. */
    fun takeReferenceLines(): List<SubtitleSpan> = generateSequence { referenceLines.poll() }.toList()

    /** Loopt op de gebeurtenissendraad, die mpv overleeft tot [close] hem heeft afgewacht. */
    private fun readReferenceLine() {
        if (referenceSubtitleId == null) return
        val now = System.currentTimeMillis()
        if (now - lastReferenceRead < REFERENCE_READ_MS) return
        lastReferenceRead = now
        val start = getDouble("secondary-sub-start")?.takeIf { it.isFinite() } ?: return
        val end = getDouble("secondary-sub-end")?.takeIf { it.isFinite() } ?: return
        val line = SubtitleSpan(start, end)
        if (line == lastReferenceLine) return
        lastReferenceLine = line
        referenceLines.add(line)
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

    /**
     * De weergave van tekstondertitels (Apple: `SubtitleAppearanceSettingsView`): maat, plaatsing,
     * achtergrond en schaduw. `sub-pos` is het percentage van boven waar de onderkant van de regel
     * staat (hoger getal = lager op het scherm); de kleuren zijn mpv's `#AARRGGBB`.
     */
    fun applySubtitleAppearance(
        size: SubtitleSize,
        position: SubtitlePosition,
        background: SubtitleBackground,
        shadow: Boolean,
    ) {
        setProperty("sub-font-size", (55.0 * size.multiplier).roundToInt().toString())
        setProperty("sub-pos", position.subPos.toString())
        setProperty("sub-border-style", if (background.box) "background-box" else "outline-and-shadow")
        if (background.box) setProperty("sub-back-color", background.color) else setProperty("sub-back-color", "#00000000")
        setProperty("sub-shadow-offset", if (shadow) "3" else "0")
    }

    fun setAudioDelay(seconds: Double) {
        // Alleen bij een echte wijziging mpv aanspreken: een onnodige (her)zetting van
        // `audio-delay`/`af` direct na het laden kan de audioketen opnieuw opstarten en beeld en
        // geluid uit elkaar trekken.
        if (seconds == appliedAudioDelay) return
        appliedAudioDelay = seconds
        setProperty("audio-delay", format(seconds))
    }

    /**
     * Zet de audioketen van mpv (`af`), bijvoorbeeld `lavfi=[pan=...]` of `lavfi=[acompressor=...]`
     * voor nachtmodus en dialoog versterken; een lege string haalt alle filters weg.
     */
    fun setAudioFilters(af: String) {
        if (af == appliedAudioFilters) return
        appliedAudioFilters = af
        setProperty("af", af)
    }

    /**
     * Zet de uitvoer van mpv op stereo (`true`, de standaard) of laat mpv zelf kiezen (`false`,
     * `auto-safe`). Standaard stereo zodat een meerkanaalsbron het middenkanaal meeneemt op een
     * stereo-apparaat; zonder downmix blijven de stemmen weg. Alleen bij een echte wijziging zetten,
     * anders start mpv de audioketen opnieuw.
     */
    fun setAudioChannels(stereo: Boolean) {
        val value = if (stereo) "stereo" else "auto-safe"
        if (value == appliedAudioChannels) return
        appliedAudioChannels = value
        setProperty("audio-channels", value)
    }

    /** Het aantal kanalen van de gekozen audiotrack, of `null` als mpv het (nog) niet weet. */
    fun audioChannelCount(): Int? = getInt64("audio-params/channel-count")?.toInt()?.takeIf { it > 0 }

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
            val channels = getInt64("track-list/$index/demux-channel-count")?.toInt()?.takeIf { it > 0 }
            val isDefault = getFlag("track-list/$index/default") ?: false
            val codec = getString("track-list/$index/codec")
            if (id > 0 && !albumArt) {
                val track = MpvTrack(
                    id = id,
                    type = type,
                    language = language,
                    title = title,
                    forced = forced,
                    selected = selected,
                    external = external,
                    channels = channels,
                    isDefault = isDefault,
                    codec = codec,
                )
                when (type) {
                    "audio" -> audio += track
                    "sub" -> subs += track
                }
            }
            index += 1
        }
        val audioId = audio.firstOrNull { it.selected }?.id
        // Ook de tweede ondertitel heet in de sporenlijst gekozen, en die kan er eerder in staan; `sid` is de gewone.
        val subId = getInt64("sid")?.toInt()
        val secondaryId = getInt64("secondary-sid")?.toInt()?.takeIf { it != referenceSubtitleId }
        _state.update {
            it.copy(
                audioTracks = audio,
                subtitleTracks = subs,
                selectedAudioId = audioId,
                selectedSubtitleId = subId,
                secondarySubtitleId = secondaryId,
                subtitlesDisabled = subId == null,
            )
        }
    }

    /**
     * Leest mpv's `chapter-list` (Apple: `VeyraPlaybackModel.chapters`). Eén hoofdstuk over de hele film
     * is geen indeling, dus die blijft leeg; een hoofdstuk zonder titel heet "Hoofdstuk N".
     */
    private fun refreshChapters() {
        val count = getInt64("chapter-list/count")?.toInt()?.coerceIn(0, 256) ?: 0
        val found = mutableListOf<MpvChapter>()
        for (index in 0 until count) {
            val start = getDouble("chapter-list/$index/time") ?: break
            if (!start.isFinite()) continue
            val title = getString("chapter-list/$index/title")?.trim().orEmpty()
            found += MpvChapter(title.ifEmpty { "Hoofdstuk ${index + 1}" }, start.coerceAtLeast(0.0))
        }
        _state.update { it.copy(chapters = if (found.size > 1) found else emptyList()) }
    }

    // MARK: - Gebeurtenissen

    private fun eventLoop() {
        while (running) {
            readReferenceLine()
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
                    _state.update { it.copy(loaded = true, pictureShown = true) }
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
        refreshChapters()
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
        _state.update { it.copy(loaded = false, pictureShown = false, eofReached = reason == MpvEndReason.Eof, loadError = error?.message) }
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
                // Met `keep-open` blijft het laatste beeld staan en komt er geen END_FILE: zonder deze
                // melding begon de volgende aflevering nooit en telde een film niet als uitgekeken.
                if (!eof) {
                    endReported = false
                } else if (!endReported && _state.value.loaded) {
                    endReported = true
                    endedListener?.invoke(MpvEndReason.Eof, null)
                }
            }
            "time-pos" -> {
                val position = if (format == LibMpv.FORMAT_DOUBLE && valuePointer != null) valuePointer.getDouble(0) else null
                if (position != null && position.isFinite()) {
                    val duration = getDouble("duration")?.takeIf { it.isFinite() && it > 0 } ?: _state.value.durationSeconds
                    val now = System.currentTimeMillis()
                    if (now - lastPositionEmit >= POSITION_EMIT_MS || duration != _state.value.durationSeconds) {
                        lastPositionEmit = now
                        hold?.let { ProviderLine.shared.stillWatching(it) }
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
        // De GPU-achterkant kan tot 4K (3840×2160) direct op de videokaart tekenen; software
        // blijft op 1080p voor vloeiend afspelen op gewone pc's.
        val maxWidth = if (backend.isGpu) 3840 else 1920
        val maxHeight = if (backend.isGpu) 2160 else 1080
        var width = widthPx.coerceAtMost(maxWidth)
        var height = heightPx.coerceAtMost(maxHeight)
        if (widthPx > maxWidth || heightPx > maxHeight) {
            val scale = minOf(maxWidth.toDouble() / widthPx, maxHeight.toDouble() / heightPx)
            width = (widthPx * scale).toInt().coerceAtLeast(16)
            height = (heightPx * scale).toInt().coerceAtLeast(16)
        }
        width = width and 1.inv()
        height = height and 1.inv()
        if (width == targetWidth && height == targetHeight) return
        targetWidth = width
        targetHeight = height
        sizeDirty = true
        backend.setRenderSize(width, height)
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

    private fun renderFrame(force: Boolean) {
        val width = targetWidth
        val height = targetHeight
        if (width <= 0 || height <= 0) return
        val listener = frameListener
        val rawListener = rawFrameListener
        // Ruwe bytes zijn alleen nodig voor Hue; anders blijft het D3D11-pad zero-copy.
        val frame = backend.render(mpv, renderContext, width, height, wantBytes = rawListener != null)
        if (frame == null) {
            if (force) sizeDirty = true
            return
        }

        if (rawListener != null) {
            val bytes = frame.bytes
            if (bytes != null) {
                runCatching { rawListener(bytes, frame.width, frame.height, frame.stride) }
            }
        }
        if (listener == null) {
            runCatching { frame.image?.close() }
            runCatching { frame.release?.invoke() }
            reportSwap()
            return
        }
        val image = frame.image ?: frame.bytes?.let { bytes ->
            runCatching {
                val info = ImageInfo(frame.width, frame.height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
                Image.makeRaster(info, bytes, frame.stride)
            }.getOrNull()
        }
        if (image == null) {
            runCatching { frame.release?.invoke() }
            reportSwap()
            return
        }
        // `report_swap` gaat pas mee wanneer de UI dit beeld werkelijk tekent (of weggegooit);
        // mpv wacht daarop voordat het volgende beeld klaarstaat, wat de klok van beeld en geluid
        // op de weergave laat lopen.
        val videoFrame = VideoFrame(
            image = image,
            width = frame.width,
            height = frame.height,
            release = frame.release,
            onPresented = { reportSwap() },
        )
        runCatching { listener(videoFrame) }.onFailure {
            runCatching { videoFrame.close() }
        }
    }

    /** Meldt mpv dat het huidige beeld getoond is; veilig na het sluiten van de speler. */
    private fun reportSwap() {
        synchronized(lifecycleLock) {
            if (renderContextFreed || !running) return
            runCatching { mpv.mpv_render_context_report_swap(renderContext) }
        }
    }

    private fun freeRenderContext() {
        synchronized(lifecycleLock) {
            if (renderContextFreed) return
            renderContextFreed = true
            runCatching { mpv.mpv_render_context_free(renderContext) }
        }
    }

    // MARK: - Sluiten

    /** Stopt de speler en geeft alle mpv-middelen vrij. Veilig om meer dan één keer aan te roepen. */
    @Synchronized
    fun close() {
        // Alleen de eerste aanroep geeft de middelen vrij; een tweede aanroep mag de al vernietigde
        // mpv-handle en rendercontext niet nog eens aanraken.
        if (closed) return
        closed = true
        if (!running && !eventThread.isAlive && !renderThread.isAlive) {
            freeRenderContext()
            runCatching { mpv.mpv_terminate_destroy(handle) }
            runCatching { backend.close() }
            return
        }
        turn.incrementAndGet()
        viewing.root.closers.remove(leave)
        synchronized(doorLock) {
            running = false
            runCatching { command("quit") }
            film?.abandon()
            film = null
        }
        runCatching { mpv.mpv_wakeup(handle) }
        renderSignal.release()
        runCatching { eventThread.join(1500) }
        runCatching { renderThread.join(1500) }
        frameListener = null
        rawFrameListener = null
        loadedListener = null
        endedListener = null
        errorListener = null
        freeRenderContext()
        runCatching { mpv.mpv_terminate_destroy(handle) }
        runCatching { backend.close() }
        synchronized(doorLock) { releaseHold() }
        // Een vak van Multiview laat de beurt aan de andere vakken; het scherm zelf geeft hem terug.
        if (viewing.within == null) ProviderLine.shared.end(viewing)
    }

    companion object {
        private const val POSITION_EMIT_MS = 100L
        /** Vaker lezen heeft geen zin: een ondertitelregel staat er zelden korter dan een halve seconde. */
        private const val REFERENCE_READ_MS = 200L

        /**
         * Maakt de speler: laadt libmpv, kiest de renderaankant (GPU met HDR-toonmapping, anders
         * software), zet de opties (Strand: `hwdec=auto-safe`, `keep-open=yes`, `idle=yes`, geen
         * config/bediening van mpv zelf) en maakt de rendercontext. Geeft null met een melding in
         * [error] als niet alles lukt.
         */
        fun create(error: (String) -> Unit): MpvController? {
            val library = LibMpv.load()
            if (library == null) {
                val detail = LibMpv.lastLoadFailure?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                error("libmpv-2.dll is niet gevonden of kon niet worden geladen. Zet het bestand naast Veyra.exe (in de map van de app, in app\\resources\\mpv of in %APPDATA%\\Veyra).$detail")
                return null
            }
            // Kies de renderaankant: Direct3D 11 (zero-copy op Windows), anders OpenGL (HDR-
            // toonmapping), anders software. `-Dveyra.mpv.sw=1`, `VEYRA_MPV_SW=1` of
            // `-Dveyra.mpv.gl=1` / `VEYRA_MPV_GL=1` dwingt een terugvalpad af (voor diagnose).
            val forceSoftware = System.getProperty("veyra.mpv.sw") == "1" || System.getenv("VEYRA_MPV_SW") == "1"
            val forceGl = System.getProperty("veyra.mpv.gl") == "1" || System.getenv("VEYRA_MPV_GL") == "1"
            val factories: List<() -> VideoBackend?> = when {
                forceSoftware -> listOf({ SwVideoBackend() })
                forceGl -> listOf({ GlVideoBackend.tryCreate() }, { SwVideoBackend() })
                else -> listOf(
                    { D3D11VideoBackend.tryCreate() },
                    { GlVideoBackend.tryCreate() },
                    { SwVideoBackend() },
                )
            }
            val baseOptions = listOf(
                "hwdec" to "auto-safe",
                // Veel zenders sturen halve beelden (1080i); zonder dit staan er kammen in elke beweging. "auto" raakt alleen
                // beeld aan dat zelf zegt dat het uit halve beelden bestaat. Een oudere mpv kent "auto" niet en slaat dit over.
                "deinterlace" to "auto",
                // Het geluid is de klok: het beeld volgt steeds de audiotijd.
                "video-sync" to "audio",
                "keep-open" to "yes",
                // Anders zet mpv zichzelf aan het einde op pauze, en begint ook het volgende bestand stil.
                "keep-open-pause" to "no",
                "idle" to "yes",
                "config" to "no",
                "terminal" to "no",
                "input-default-bindings" to "no",
                "input-vo-keyboard" to "no",
                "osc" to "no",
                "osd-level" to "0",
                "ytdl" to "no",
                "audio-client-name" to "Veyra",
                // Standaard stereo (zie [setAudioChannels]): op Windows speelt een meerkanaalsbron anders
                // op een stereo-apparaat zonder stemmen (het middenkanaal valt weg).
                "audio-channels" to "stereo",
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
            var lastError: String? = null
            for (factory in factories) {
                val backend = runCatching { factory() }.getOrNull() ?: continue
                val handle = library.mpv_create()
                if (handle == null) {
                    backend.close()
                    error("De speler kon niet worden gestart (mpv_create mislukte).")
                    return null
                }
                var renderContext: Pointer? = null
                var succeeded = false
                try {
                    var optionError: String? = null
                    for ((name, value) in baseOptions + backend.options) {
                        val result = library.mpv_set_option_string(handle, name, value)
                        if (result < 0 && name == "vo") {
                            optionError = "De optie $name kon niet worden gezet: ${library.mpv_error_string(result)}"
                        }
                    }
                    if (optionError != null) {
                        lastError = optionError
                        continue
                    }
                    val initResult = library.mpv_initialize(handle)
                    if (initResult < 0) {
                        lastError = "De speler kon niet worden gestart: ${library.mpv_error_string(initResult) ?: "foutcode $initResult"}."
                        continue
                    }
                    library.mpv_request_log_messages(handle, "error")

                    renderContext = backend.createRenderContext(library, handle)
                    if (renderContext == null) {
                        val detail = when (backend) {
                            is D3D11VideoBackend -> backend.lastFailure
                            is GlVideoBackend -> backend.lastFailure
                            else -> null
                        }
                        lastError = if (detail != null) {
                            "De beeldweergave van de speler kon niet worden gestart: $detail."
                        } else {
                            "De beeldweergave van de speler kon niet worden gestart (mpv_render_context_create mislukte)."
                        }
                        continue
                    }

                    // Eigenschappen die de speler volgt; mpv stuurt bij elke wijziging een gebeurtenis.
                    library.mpv_observe_property(handle, OBS_PAUSE, "pause", LibMpv.FORMAT_FLAG)
                    library.mpv_observe_property(handle, OBS_EOF, "eof-reached", LibMpv.FORMAT_FLAG)
                    library.mpv_observe_property(handle, OBS_TIME, "time-pos", LibMpv.FORMAT_DOUBLE)
                    library.mpv_observe_property(handle, OBS_DURATION, "duration", LibMpv.FORMAT_DOUBLE)
                    library.mpv_observe_property(handle, OBS_TRACKS, "track-list", LibMpv.FORMAT_NONE)
                    library.mpv_observe_property(handle, OBS_VOLUME, "volume", LibMpv.FORMAT_DOUBLE)
                    library.mpv_observe_property(handle, OBS_BUFFERING, "paused-for-cache", LibMpv.FORMAT_FLAG)

                    val controller = MpvController(library, handle, renderContext, backend)
                    succeeded = true
                    return controller
                } catch (t: Throwable) {
                    lastError = t.message ?: "De speler kon niet worden gestart."
                } finally {
                    // Bij succes is de controller nu eigenaar; anders ruimen we hier op.
                    if (!succeeded) {
                        renderContext?.let { runCatching { library.mpv_render_context_free(it) } }
                        runCatching { library.mpv_terminate_destroy(handle) }
                        runCatching { backend.close() }
                    }
                }
            }
            error(lastError ?: "De speler kon niet worden gestart.")
            return null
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
