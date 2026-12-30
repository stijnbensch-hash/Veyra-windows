package com.veyra.windows.data.musicvideo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.servers.MediaServerAccount
import com.veyra.windows.playback.mpv.LibMpv
import com.veyra.windows.playback.mpv.MpvController
import com.veyra.windows.playback.mpv.MpvEndReason
import com.veyra.windows.playback.mpv.MpvError
import com.veyra.windows.playback.mpv.VideoFrame
import com.veyra.windows.playback.mpv.VideoFrameSink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * De stand van de muziekvideospeler (Apple: `VeyraMusicVideoQueueStore` + `VeyraMusicVideoPresenter`).
 *
 * [order] is de volgorde waarin de clips spelen en [position] is de plek daarin; [videos] blijft de lijst zoals hij
 * gekozen is. Zo is "volgende" altijd de volgende in de gekozen volgorde en verandert een shuffle niet stil de lijst.
 */
data class MusicVideoQueueState(
    val open: Boolean = false,
    val videos: List<MusicVideo> = emptyList(),
    val order: List<Int> = emptyList(),
    val position: Int = 0,
    val shuffled: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val playable: MusicVideoPlayable? = null,
    /** De clip waarvan [playable] het antwoord is; een antwoord van een vorige clip mag nooit bij deze horen. */
    val playableFor: String? = null,
    /** `true` als het antwoord een voorbeeld van dertig seconden is in plaats van de clip. */
    val preview: Boolean = false,
    val playing: Boolean = false,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
) {
    val current: MusicVideo? get() = order.getOrNull(position)?.let(videos::getOrNull)
    val next: MusicVideo? get() = order.getOrNull(position + 1)?.let(videos::getOrNull)
    val hasNext: Boolean get() = order.getOrNull(position + 1) != null
    val hasPrevious: Boolean get() = position > 0

    /** De clips in speelvolgorde, voor de wachtrij op het scherm. */
    val ordered: List<MusicVideo> get() = order.mapNotNull(videos::getOrNull)
}

/**
 * De wachtrij en speler van de muziekvideo's (Apple: `VeyraMusicVideoQueueRule` + `VeyraMusicVideoQueuePlayer`,
 * Google TV's `MusicVideoQueue`). De speler speelt het beeld en geluid met dezelfde libmpv als de videospeler; deze
 * klasse kent de volgorde, de slimme shuffle, de bronzoektocht en de kijkbeurt.
 *
 * Een clip die geen bron vindt, blijft staan met de reden en de knop voor het fragment van dertig seconden; hij valt
 * niet in een lus door naar de volgende en telt niet als wegzappen.
 */
class MusicVideoPlayer(
    private val store: MusicVideoStore,
    private val accountsProvider: () -> List<MediaServerAccount>,
    private val onTakeOver: () -> Unit = {},
    private val mpvFactory: (onError: (String) -> Unit) -> MpvController? = { onError -> MpvController.create(onError) },
    private val catalog: MusicVideoSource = MusicVideoCatalog.shared,
    internal var clock: () -> Long = { System.currentTimeMillis() },
) {
    var state by mutableStateOf(MusicVideoQueueState())
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val frames = VideoFrameSink(scope)

    /** Het beeld van de clip als mpv een frame geeft; de bediening staat eroverheen. */
    val frame: VideoFrame? get() = frames.frame

    private var controller: MpvController? = null
    private var loadJob: Job? = null
    private var ticker: Job? = null
    private var startedId: String? = null
    private var startedAt = 0L
    private var startupError: String? = null
    private var volume = 100

    /** Waar de volgende clip moet beginnen (alleen als een ander toestel deze clip aanwees). */
    private var pendingStartAt: Double? = null

    private fun ensureController(): MpvController? {
        controller?.let { return it }
        startupError = null
        val created = mpvFactory { message -> startupError = message }
        if (created == null) return null
        controller = created
        frames.attach(created)
        created.loadedListener = { duration ->
            scope.launch {
                val current = state
                state = current.copy(
                    loading = false,
                    durationSeconds = if (duration > 0) duration else current.durationSeconds,
                )
            }
        }
        created.endedListener = { reason, error -> scope.launch { handleEnded(reason, error) } }
        created.errorListener = { mpvError ->
            if (mpvError.code == LibMpv.ERROR_LOADING_FAILED) {
                scope.launch {
                    state = state.copy(
                        playing = false,
                        loading = false,
                        error = mpvError.message.takeIf { it.isNotBlank() } ?: "Deze clip kan niet worden afgespeeld.",
                    )
                }
            }
        }
        return created
    }

    // ---- De wachtrij ----

    /**
     * De hele lijst spelen vanaf [startIndex]. Met [shuffle] begint de gekozen clip en volgt de rest geschud; met
     * [pinStart] op false wordt de hele lijst geschud en begint de rij ergens (Apple's "Shuffle").
     */
    fun play(videos: List<MusicVideo>, startIndex: Int = 0, shuffle: Boolean = false, pinStart: Boolean = true) {
        if (videos.isEmpty()) return
        settle()
        onTakeOver()
        loadJob?.cancel()
        startedId = null
        pendingStartAt = null
        val start = startIndex.coerceIn(0, videos.lastIndex)
        val order = when {
            !shuffle -> (0 until videos.size).toList()
            pinStart -> MusicVideoShuffleRule.order(
                videos.size, videos, store.taste(), clock(), seed(videos), keeping = start,
            )
            else -> MusicVideoShuffleRule.order(videos.size, videos, store.taste(), clock(), seed(videos))
        }
        val position = if (shuffle) 0 else start
        state = MusicVideoQueueState(
            open = true,
            videos = videos.toList(),
            order = order,
            position = position,
            shuffled = shuffle,
        )
        startCurrent()
    }

    /** Eén clip spelen; de wachtrij wordt die ene clip. */
    fun playOne(video: MusicVideo) = play(listOf(video), 0, false)

    /** De clip achter de wachtrij zetten, zonder de speler te openen. */
    fun append(video: MusicVideo) {
        val current = state
        if (current.videos.any { it.id == video.id }) return
        val videos = current.videos + video
        state = current.copy(videos = videos, order = current.order + videos.lastIndex)
    }

    fun next(): Boolean {
        settle()
        val current = state
        val target = MusicVideoQueueRule.next(current.position, current.order) ?: return false
        state = current.copy(position = target).resetForNewClip()
        startCurrent()
        return true
    }

    fun previous(): Boolean {
        settle()
        val current = state
        val target = MusicVideoQueueRule.previous(current.position, current.order) ?: return false
        state = current.copy(position = target).resetForNewClip()
        startCurrent()
        return true
    }

    /** Naar een plek in de volgorde (de wachtrij op het scherm). */
    fun jumpTo(position: Int) {
        val current = state
        if (position !in current.order.indices || position == current.position) return
        settle()
        state = current.copy(position = position).resetForNewClip()
        startCurrent()
    }

    /**
     * Een clip uit de lijst spelen, ook als de speler dicht was: "In de wachtrij" zet hem achteraan en deze tik opent
     * hem. De plek komt uit de volgorde, zodat een geschudde lijst bij die clip begint en niet bij het begin.
     */
    fun playFrom(index: Int): Boolean {
        val current = state
        if (index !in current.videos.indices) return false
        // De clip die al speelt nog eens aantikken is geen stem ergens over: hij begint alleen opnieuw.
        if (current.order.getOrNull(current.position) != index) settle() else startedId = null
        val position = current.order.indexOf(index).takeIf { it >= 0 }
            ?: index.coerceIn(0, maxOf(current.order.lastIndex, 0))
        if (!current.open) onTakeOver()
        state = current.copy(open = true, position = position).resetForNewClip()
        startCurrent()
        return true
    }

    /**
     * Haalt één clip uit de lijst. Speelde die clip, dan neemt de volgende zijn plek in (of de vorige aan het einde); de
     * rest van de volgorde schuift mee, zodat "volgende" blijft kloppen.
     */
    fun remove(video: MusicVideo) {
        val current = state
        val index = current.videos.indexOfFirst { it.id == video.id }
        if (index < 0) return
        val playing = current.order.getOrNull(current.position)
        val wasCurrent = playing == index
        // Alleen als de clip die speelde zelf uit de lijst gaat valt er iets af te rekenen. Haal je een andere weg, dan
        // begint dezelfde clip zo weer van voren en heeft niemand iets gekozen.
        if (wasCurrent) settle() else startedId = null
        val videos = current.videos.toMutableList().also { it.removeAt(index) }
        if (videos.isEmpty()) {
            clear()
            return
        }
        val order = current.order.filter { it != index }.map { if (it > index) it - 1 else it }
        val position = when {
            playing == null -> 0
            wasCurrent -> current.position.coerceIn(0, order.lastIndex)
            else -> order.indexOf(if (playing > index) playing - 1 else playing).coerceAtLeast(0)
        }
        state = current.copy(videos = videos, order = order, position = position).resetForNewClip()
        if (wasCurrent && current.open) {
            loadJob?.cancel()
            controller?.stop()
            startCurrent()
        }
    }

    /** De hele lijst leegmaken; een herstart brengt hem niet terug (Apple: "Alles wissen"). */
    fun clear() {
        settle()
        pendingStartAt = null
        stopPlayback()
        state = MusicVideoQueueState()
        store.saveQueue(emptyList())
    }

    /**
     * Shuffle aan of uit. Aanzetten houdt de clip die nu speelt vooraan en schudt de rest, zodat een clip die je net
     * hoort niet onder je weg wordt vervangen. Het schudden zelf is de slimme volgorde (zie [MusicVideoShuffleRule]).
     */
    fun toggleShuffle() {
        val current = state
        if (current.videos.isEmpty()) return
        val playing = current.order.getOrNull(current.position) ?: 0
        if (current.shuffled) {
            val order = (0 until current.videos.size).toList()
            state = current.copy(shuffled = false, order = order, position = playing.coerceIn(0, order.lastIndex))
        } else {
            val order = MusicVideoShuffleRule.order(
                current.videos.size, current.videos, store.taste(), clock(), seed(current.videos), keeping = playing,
            )
            state = current.copy(shuffled = true, order = order, position = 0)
        }
    }

    // ---- De wachtrij tussen toestellen (Apple: `VeyraMusicVideoQueueStore`) ----

    /**
     * De wachtrij zoals een ander toestel hem ziet: alleen catalogusclips (eigen clips uit je
     * mediabibliotheek blijven hier), de volgorde zoals hij speelt en waar deze speler staat.
     */
    fun sharedQueue(deviceID: String, deviceName: String): MusicVideoQueueRemote {
        val current = state
        // Een gesloten speler heeft geen lopende wachtrij; de bewaarde lijst telt wel, zodat sluiten de
        // gedeelde wachtrij niet leegmaakt.
        val source = if (current.open) current.ordered else store.restoredQueue()
        val ordered = source.filter { MusicVideoIdentity.isMusicVideo(it.contentId) && !it.isLibrary }
        val currentId = current.current?.id
        val index = if (current.open) ordered.indexOfFirst { it.id == currentId && currentId != null } else -1
        return MusicVideoQueueRemote(
            revision = 0,
            clips = ordered.map { video ->
                MusicVideoQueueClip(
                    contentID = video.contentId,
                    title = video.title,
                    artist = video.artist,
                    artwork = video.artworkUrl.orEmpty(),
                    year = video.year ?: 0,
                )
            },
            index = index,
            positionSeconds = if (current.open) current.positionSeconds else 0.0,
            playing = current.open && current.playing,
            deviceID = deviceID,
            deviceName = deviceName,
        )
    }

    /**
     * Neemt de stand van de hub over (Apple: `VeyraMusicVideoQueueStore.adopt`). De lijst van een
     * ander toestel vervangt de catalogusclips; speelt daar iets op een andere clip, dan volgt de
     * speler als hij open is. Eigen clips uit je mediabibliotheek blijven achteraan staan.
     */
    fun adoptSharedQueue(remote: MusicVideoQueueRemote, deviceID: String) {
        val current = state
        val remoteClips = remote.clips.filter {
            MusicVideoIdentity.isMusicVideo(it.contentID) && !it.contentID.startsWith("musicvideo:library:")
        }
        val known = current.videos.associateBy { it.contentId }
        val fromRemote = remoteClips.map { clip ->
            known[clip.contentID]?.copy(
                title = clip.title.ifEmpty { known[clip.contentID]?.title.orEmpty() },
                artist = clip.artist.ifEmpty { known[clip.contentID]?.artist.orEmpty() },
            ) ?: MusicVideo(
                contentId = clip.contentID,
                trackId = MusicVideoIdentity.trackId(clip.contentID) ?: 0,
                title = clip.title.ifEmpty { clip.contentID },
                artist = clip.artist,
                artworkUrl = clip.artwork.takeIf { it.isNotEmpty() },
                year = clip.year.takeIf { it > 0 },
                kind = null,
                source = MusicVideoIdentity.youTubeId(clip.contentID)?.let { "youtube" },
            )
        }
        val local = current.ordered.filter { video -> fromRemote.none { it.contentId == video.contentId } }
        val videos = fromRemote + local
        if (videos.isEmpty()) {
            if (current.open) stopPlayback()
            state = MusicVideoQueueState()
            store.saveQueue(emptyList())
            return
        }
        val order = videos.indices.toList()
        val index = MusicVideoQueueRule.adoptedIndex(remote)
        val position = if (index in videos.indices) index else 0
        val currentId = current.current?.id
        if (current.open && MusicVideoQueueRule.follows(remote, currentId, deviceID) && position < fromRemote.size) {
            pendingStartAt = remote.positionSeconds.takeIf { it > 0.0 }
            state = current.copy(
                videos = videos,
                order = order,
                position = position,
                shuffled = false,
            ).resetForNewClip()
            startCurrent()
            return
        }
        val found = videos.indexOfFirst { it.id == currentId }
        if (current.open && currentId != null && found < 0) {
            // De clip die hier speelde is op het andere toestel uit de lijst gehaald.
            stopPlayback()
            state = current.copy(
                videos = videos,
                order = order,
                position = position,
                playable = null,
                playableFor = null,
                preview = false,
                playing = false,
                positionSeconds = 0.0,
                durationSeconds = 0.0,
            )
            if (remote.playing && position < videos.size) startCurrent()
            store.saveQueue(videos)
            return
        }
        val next = current.copy(
            videos = videos,
            order = order,
            position = found.takeIf { it >= 0 } ?: position,
        )
        if (next != current) state = next
        if (store.restoredQueue() != videos) store.saveQueue(videos)
    }

    // ---- De speler ----

    private fun startCurrent() {
        val current = state
        val video = current.current ?: return
        val targetId = video.id
        val startAt = pendingStartAt ?: 0.0
        pendingStartAt = null
        loadJob?.cancel()
        startedId = null
        state = current.resetForNewClip().copy(loading = true)
        loadJob = scope.launch {
            val playable = try {
                MusicVideoPlayback.resolve(video, accountsProvider())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (state.current?.id != targetId) return@launch
            if (playable != null) {
                startedId = targetId
                startedAt = clock()
                state = state.copy(loading = false, error = null, playable = playable, playableFor = targetId, preview = playable.isPreview)
                loadIntoMpv(playable, startAt)
            } else {
                startedId = null
                state = state.copy(loading = false, error = noSourceMessage(video), playable = null, playableFor = null, preview = false)
            }
        }
    }

    private fun noSourceMessage(video: MusicVideo): String {
        val servers = accountsProvider().filter { MusicVideoLibrary.supportsClips(it) }
        return when {
            servers.isEmpty() -> "Geen mediaserver ingeschakeld; bekijk het fragment van dertig seconden."
            video.isLibrary -> "Je server antwoordde niet voor deze clip."
            else -> "Geen bron op je server gevonden; bekijk het fragment van dertig seconden."
        }
    }

    /** "Opnieuw zoeken": het bewaarde antwoord gaat er eerst uit en dezelfde clip wordt opnieuw gezocht. */
    fun research() {
        val video = state.current ?: return
        if (video.previewUrl != null) return
        val targetId = video.id
        loadJob?.cancel()
        startedId = null
        state = state.resetForNewClip().copy(loading = true)
        loadJob = scope.launch {
            val playable = try {
                MusicVideoPlayback.research(video, accountsProvider())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (state.current?.id != targetId) return@launch
            if (playable != null) {
                startedId = targetId
                startedAt = clock()
                state = state.copy(loading = false, error = null, playable = playable, playableFor = targetId, preview = playable.isPreview)
                loadIntoMpv(playable)
            } else {
                state = state.copy(loading = false, error = noSourceMessage(video))
            }
        }
    }

    /** Het fragment van dertig seconden, alleen op verzoek (Apple: knop "Bekijk fragment"). */
    fun playPreview() {
        val video = state.current ?: return
        val targetId = video.id
        loadJob?.cancel()
        startedId = null
        state = state.resetForNewClip().copy(loading = true)
        loadJob = scope.launch {
            val playable = try {
                MusicVideoPlayback.preview(video, catalog)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (state.current?.id != targetId) return@launch
            if (playable != null) {
                state = state.copy(
                    loading = false,
                    error = null,
                    playable = playable,
                    playableFor = targetId,
                    preview = true,
                )
                loadIntoMpv(playable)
            } else {
                state = state.copy(loading = false, error = "Apple heeft geen fragment voor deze clip.")
            }
        }
    }

    private fun loadIntoMpv(playable: MusicVideoPlayable, startAt: Double = 0.0) {
        val active = ensureController()
        if (active == null) {
            state = state.copy(
                playing = false,
                loading = false,
                error = startupError ?: "Deze clip kan niet worden afgespeeld.",
                playable = null,
                playableFor = null,
                preview = false,
            )
            return
        }
        active.setVolume(volume)
        frames.clear()
        active.load(playable.url, playable.headers, startAt)
        active.play()
        state = state.copy(loading = true, playing = false, error = null)
        startTicker()
    }

    fun togglePlayPause() {
        val current = state
        val active = controller
        if (active == null || !active.state.value.loaded || current.error != null || active.state.value.eofReached) {
            val playable = current.playable?.takeIf { current.playableFor == current.current?.id }
            if (playable != null) {
                state = current.resetForNewClip().copy(loading = true, playable = playable, playableFor = current.current?.id, preview = playable.isPreview)
                loadIntoMpv(playable)
            } else {
                startCurrent()
            }
            return
        }
        if (active.state.value.paused) {
            active.play()
        } else {
            active.pause()
        }
    }

    fun seekTo(seconds: Double) {
        val active = controller ?: return
        val current = state
        val duration = current.durationSeconds
        val wanted = seconds.coerceIn(0.0, if (duration > 1) duration - 0.5 else 0.0)
        active.seekAbsolute(wanted)
        state = current.copy(positionSeconds = wanted)
    }

    fun setVolume(percent: Int) {
        volume = percent.coerceIn(0, 130)
        controller?.setVolume(volume)
    }

    /** De speler meldt dat deze clip in beeld is; de rest van de wachtrij verandert niet. */
    fun setLoading(loading: Boolean) {
        state = state.copy(loading = loading, error = if (loading) null else state.error)
    }

    fun close() {
        settle()
        val current = state
        if (current.videos.isNotEmpty()) store.saveQueue(current.videos)
        stopPlayback()
        state = MusicVideoQueueState()
    }

    /** Zonder het venster te sluiten: de speler en zijn mpv losmaken. */
    fun dispose() {
        close()
        frames.clear()
        controller?.close()
        controller = null
        scope.cancel()
    }

    private fun stopPlayback() {
        loadJob?.cancel()
        loadJob = null
        ticker?.cancel()
        ticker = null
        controller?.stop()
        frames.clear()
    }

    private fun handleEnded(reason: MpvEndReason, error: MpvError?) {
        val current = state
        when (reason) {
            MpvEndReason.Eof -> {
                if (current.preview) {
                    // Een voorbeeld is promotie, geen keuze: het telt niet als uitspelen en ook niet als wegzappen.
                    startedId = null
                    state = current.copy(
                        playing = false,
                        loading = false,
                        positionSeconds = current.durationSeconds,
                        error = "Het fragment van dertig seconden is afgelopen.",
                    )
                    return
                }
                val finished = current.copy(
                    playing = false,
                    loading = false,
                    positionSeconds = current.durationSeconds,
                )
                state = finished
                val video = current.current
                if (video != null && startedId == video.id) {
                    val endedAt = clock()
                    val durationMs = (current.durationSeconds * 1000.0).toLong().takeIf { it > 0 } ?: (video.durationSeconds ?: 0.0).times(1000).toLong()
                    store.recordWatch(
                        video = video,
                        startedAt = startedAt,
                        endedAt = endedAt,
                        positionMs = durationMs,
                        durationMs = durationMs,
                        completed = true,
                    )
                }
                settle(MusicVideoShuffleRule.Outcome.Played)
                // Een voorbeeld van dertig seconden rolt niet door; een hele clip wel, tot het einde van de lijst.
                if (MusicVideoQueueRule.continuesAfterEnd(current.preview) && current.hasNext) {
                    next()
                }
            }
            MpvEndReason.Error -> {
                state = current.copy(
                    playing = false,
                    loading = false,
                    error = error?.message?.takeIf { it.isNotBlank() } ?: "Deze clip kan niet worden afgespeeld.",
                )
            }
            else -> state = current.copy(playing = false, loading = false)
        }
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                delay(500)
                tick()
            }
        }
    }

    private fun tick() {
        val active = controller ?: return
        val current = state
        if (!current.open) return
        val snapshot = active.state.value
        val duration = if (snapshot.durationSeconds > 0) snapshot.durationSeconds else current.durationSeconds
        val position = snapshot.positionSeconds.coerceAtLeast(0.0)
        val playing = snapshot.loaded && !snapshot.paused && !snapshot.buffering && !snapshot.eofReached
        val loading = current.loading && !snapshot.loaded && snapshot.loadError == null && !snapshot.eofReached
        val updated = current.copy(
            positionSeconds = position,
            durationSeconds = duration,
            playing = playing,
            loading = loading,
        )
        if (updated != current) state = updated
    }

    /**
     * De clip die speelde afrekenen voor de slimme shuffle. Zonder [outcome] beslist de klok: een clip die je binnen
     * [MusicVideoShuffleRule.MIN_LISTEN_MS] wegklikt is een stem tegen, daarna telt hij als gehoord. Zonder begin (geen
     * bron gevonden, of een clip die nooit in beeld kwam) valt er niets te leren.
     */
    private fun settle(outcome: MusicVideoShuffleRule.Outcome? = null) {
        val id = startedId ?: return
        startedId = null
        val resolved = outcome ?: MusicVideoShuffleRule.outcome(clock() - startedAt, state.preview)
        if (resolved != MusicVideoShuffleRule.Outcome.Ignored) store.note(id, resolved)
    }

    private fun seed(videos: List<MusicVideo>): Long = clock() xor (videos.hashCode().toLong() shl 32)

    private fun MusicVideoQueueState.resetForNewClip(): MusicVideoQueueState =
        copy(loading = false, error = null, playable = null, playableFor = null, preview = false, playing = false, positionSeconds = 0.0, durationSeconds = 0.0)

    /** Alleen voor een test: het begin van de clip wissen, zodat de ene test de andere niet beïnvloedt. */
    internal fun forgetStartedForTest() {
        startedId = null
        startedAt = 0L
    }
}
