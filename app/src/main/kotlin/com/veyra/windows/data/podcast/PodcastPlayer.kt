package com.veyra.windows.data.podcast

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.playback.mpv.LibMpv
import com.veyra.windows.playback.mpv.MpvController
import com.veyra.windows.playback.mpv.MpvEndReason
import com.veyra.windows.playback.mpv.MpvError
import com.veyra.windows.playback.mpv.MpvRecovery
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

data class PodcastNow(
    val podcast: Podcast,
    val episode: PodcastEpisode,
    val playing: Boolean = false,
    val loading: Boolean = true,
    val position: Long = 0,
    val duration: Long = 0,
    val error: String? = null,
)

/**
 * De bediening van de podcastspeler (Apple: `VeyraPodcastPlayer`, Google TV: `PodcastPlayer`).
 * Op Windows speelt hij het geluid (en beeld van een videopodcast in hetzelfde venster) met de
 *zelfde libmpv als de videospeler; geen tweede spelersbibliotheek. De regels zijn gelijk aan Apple:
 * voortgang bewaren, volgende uit de wachtrij of dezelfde podcast, slaaptimer en snelheid.
 */
class PodcastPlayer(
    private val store: PodcastStore,
    private val mpvFactory: (onError: (String) -> Unit) -> MpvController? = { onError -> MpvController.create(onError) },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val SKIP_BACK = 15
        const val SKIP_FORWARD = 30
        private const val SAVE_EVERY = 10_000L
    }

    var now by mutableStateOf<PodcastNow?>(null)
        private set

    var sleep by mutableStateOf(PodcastSleep.OFF)
        private set

    val rate: Float get() = store.state.value.speed

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val frames = VideoFrameSink(scope)

    /** Het beeld van een videopodcast, als mpv een frame geeft (Apple: het videovlak boven de bediening). */
    val frame: VideoFrame? get() = frames.frame

    private var controller: MpvController? = null
    private var ticker: Job? = null
    private var sleepDeadline = 0L
    private var lastSaved = 0L
    private var startupError: String? = null
    private var volume = 100

    init {
        store.onResetProgress = { feedId, episodeId -> stopIfPlaying(feedId, episodeId) }
    }

    private fun ensureController(): MpvController? {
        controller?.let { return it }
        startupError = null
        val created = mpvFactory { message -> startupError = message }
        if (created == null) {
            now = now?.copy(
                playing = false,
                loading = false,
                error = startupError ?: "Deze aflevering kan niet worden afgespeeld.",
            )
            return null
        }
        controller = created
        frames.attach(created)
        created.loadedListener = { duration ->
            scope.launch {
                now = now?.copy(
                    loading = false,
                    duration = if (duration > 0) duration.toLong() else (now?.duration ?: 0L),
                )
            }
        }
        created.endedListener = { reason, error -> scope.launch { handleEnded(reason, error) } }
        created.errorListener = { error ->
            if (error.code == LibMpv.ERROR_LOADING_FAILED) {
                scope.launch {
                    now = now?.copy(
                        playing = false,
                        loading = false,
                        error = error.message.takeIf { it.isNotBlank() } ?: "Deze aflevering kan niet worden afgespeeld.",
                    )
                }
            }
        }
        return created
    }

    fun play(episode: PodcastEpisode, podcast: Podcast) {
        val current = now
        val existing = controller
        if (current != null && current.episode.id == episode.id && current.podcast.id == podcast.id &&
            existing != null && current.error == null && existing.state.value.loaded && !existing.state.value.eofReached
        ) {
            existing.play()
            return
        }
        save()
        store.dequeue(podcast.id, episode.id)
        val saved = store.state.value.progress(podcast.id, episode.id)?.takeIf { !it.completed }
        now = PodcastNow(
            podcast = podcast,
            episode = episode,
            playing = false,
            loading = true,
            position = saved?.position ?: 0L,
            duration = saved?.duration ?: episode.duration ?: 0L,
        )
        load()
    }

    private fun load() {
        val target = now ?: return
        val active = ensureController() ?: return
        active.setVolume(volume)
        active.setProperty("speed", speedValue(rate))
        frames.clear()
        active.load(target.episode.mediaUrl, emptyMap(), target.position.toDouble())
        active.play()
        now = target.copy(loading = true, playing = false, error = null)
        startTicker()
    }

    private fun speedValue(value: Float): String {
        // mpv wil een punt als decimaalteken, ook op een Nederlandse Windows.
        return value.toString().replace(',', '.')
    }

    fun togglePlayPause() {
        val target = now ?: return
        val active = controller
        if (active == null || !active.state.value.loaded || target.error != null || active.state.value.eofReached) {
            if (active?.state?.value?.eofReached == true && target.error == null) now = target.copy(position = 0, error = null)
            load()
            return
        }
        if (active.state.value.paused) {
            active.play()
        } else {
            active.pause()
            save()
        }
    }

    fun skip(seconds: Long) {
        seekTo((now?.position ?: return) + seconds)
    }

    fun seekTo(seconds: Long) {
        val active = controller ?: return
        val target = now ?: return
        val duration = target.duration
        val wanted = seconds.coerceIn(0, if (duration > 1) duration - 1 else 0)
        active.seekAbsolute(wanted.toDouble())
        now = target.copy(position = wanted)
    }

    fun cycleRate() {
        val speeds = PodcastStore.PODCAST_SPEEDS
        val next = speeds[(speeds.indexOf(rate).takeIf { it >= 0 }?.plus(1) ?: 0) % speeds.size]
        store.setSpeed(next)
        controller?.setProperty("speed", speedValue(next))
    }

    fun cycleSleep() {
        val next = sleep.next
        sleep = next
        sleepDeadline = if (next.minutes > 0) clock() + next.minutes * 60_000L else 0L
    }

    fun setVolume(percent: Int) {
        volume = percent.coerceIn(0, 130)
        controller?.setVolume(volume)
    }

    /** Naar de volgende: eerst de wachtrij, anders de eerstvolgende nieuwere aflevering van dezelfde podcast. */
    fun playNext() {
        val current = now ?: return
        save()
        scope.launch { advance(current, automatic = false) }
    }

    private suspend fun advance(finished: PodcastNow, automatic: Boolean) {
        // Intussen gestopt of iets anders gestart: dan start er niets meer uit de wachtrij.
        fun stillCurrent() = now?.let {
            it.episode.id == finished.episode.id && it.podcast.id == finished.podcast.id
        } == true
        if (!stillCurrent()) return
        store.takeNextQueued()?.let { (podcast, episode) ->
            play(episode, podcast)
            return
        }
        if (automatic && !store.state.value.autoplay) return
        val episodes = try {
            store.episodes(finished.podcast)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        if (!stillCurrent()) return
        PodcastRules.following(finished.episode.id, episodes) { store.state.value.isHeard(it, finished.podcast.id) }
            ?.let { play(it, finished.podcast) }
    }

    private fun clearSleep() {
        sleep = PodcastSleep.OFF
        sleepDeadline = 0L
    }

    private fun handleEnded(reason: MpvEndReason, error: MpvError?) {
        val current = now ?: return
        when (reason) {
            MpvEndReason.Eof -> {
                // De verbinding viel halverwege weg: niet als beluisterd tellen, wel de plek houden.
                val last = controller?.state?.value
                if (last != null && MpvRecovery.endedEarly(last.positionSeconds, last.durationSeconds)) {
                    now = current.copy(
                        playing = false,
                        loading = false,
                        position = last.positionSeconds.toLong(),
                        error = "De verbinding viel weg. Speel af om hier verder te gaan.",
                    )
                    save()
                    return
                }
                val finished = current.copy(playing = false, loading = false, position = current.duration)
                now = finished
                store.setCompleted(true, finished.episode, finished.podcast.id)
                store.dequeue(finished.podcast.id, finished.episode.id)
                if (sleep.endOfEpisode) clearSleep() else scope.launch { advance(finished, automatic = true) }
            }
            MpvEndReason.Error -> {
                now = current.copy(
                    playing = false,
                    loading = false,
                    error = error?.message?.takeIf { it.isNotBlank() }
                        ?: "Deze aflevering kan niet worden afgespeeld.",
                )
            }
            else -> {
                now = current.copy(playing = false, loading = false)
            }
        }
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                delay(1_000)
                tick()
            }
        }
    }

    private fun tick() {
        val active = controller ?: return
        val target = now ?: return
        val snapshot = active.state.value
        val length = if (snapshot.durationSeconds > 0) snapshot.durationSeconds.toLong() else target.duration
        val position = if (snapshot.loaded || snapshot.positionSeconds > 0) {
            snapshot.positionSeconds.toLong().coerceAtLeast(0)
        } else {
            target.position
        }
        val playing = snapshot.loaded && !snapshot.paused && !snapshot.buffering && !snapshot.eofReached
        val loading = target.loading && !snapshot.loaded && snapshot.loadError == null && !snapshot.eofReached
        val updated = target.copy(position = position, duration = length, playing = playing, loading = loading)
        if (updated != target) now = updated
        if (sleepDeadline > 0 && clock() >= sleepDeadline) {
            clearSleep()
            active.pause()
            save()
        }
        if (playing && clock() - lastSaved >= SAVE_EVERY) save()
    }

    fun stop() {
        clearSleep()
        save()
        ticker?.cancel()
        ticker = null
        controller?.stop()
        frames.clear()
        now = null
    }

    /** Alleen stoppen als precies deze aflevering speelt (bij "Voortgang wissen"). */
    fun stopIfPlaying(feedId: String, episodeId: String) {
        val current = now ?: return
        if (current.podcast.id == feedId && current.episode.id == episodeId) stop()
    }

    private fun save() {
        val target = now ?: return
        if (target.position <= 0 || target.duration <= 0 || target.position >= target.duration) return
        lastSaved = clock()
        store.record(target.episode, target.podcast.id, target.position, target.duration)
    }

    /** Zonder het venster te sluiten: de speler en zijn mpv losmaken. */
    fun close() {
        stop()
        frames.clear()
        controller?.close()
        controller = null
        scope.cancel()
    }
}
