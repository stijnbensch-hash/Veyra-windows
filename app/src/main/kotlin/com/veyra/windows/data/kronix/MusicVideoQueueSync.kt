package com.veyra.windows.data.kronix

import com.veyra.windows.data.musicvideo.MusicVideoPlayer
import com.veyra.windows.data.musicvideo.MusicVideoQueueRemote
import com.veyra.windows.data.musicvideo.MusicVideoQueueRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * De gedeelde muziekvideowachtrij tussen de toestellen van één kijker (Apple:
 * `VeyraMusicVideoQueueSync`, W749).
 *
 * Elke vier seconden leest dit toestel de stand van de hub en schrijft het zijn eigen stand als die
 * veranderde. De revisie beslist: een antwoord dat niet nieuwer is dan wat dit toestel zag, mag de
 * wachtrij niet opnieuw zetten. Zolang een ander toestel speelt, schrijft dit toestel zijn positie
 * niet terug (de clips bewerken mag wel). Een hub die één ronde niet antwoordt is geen storing om
 * te melden: de volgende ronde is vier seconden later.
 */
class MusicVideoQueueSync(
    private val player: MusicVideoPlayer,
    private val deviceID: () -> String,
    private val deviceName: () -> String,
    private val fetch: suspend () -> Pair<Int, JSONObject?>?,
    private val save: suspend (JSONObject) -> Pair<Int, JSONObject?>?,
    private val scope: CoroutineScope,
    private val active: () -> Boolean = { true },
    private val intervalMs: Long = 4_000L,
) {
    private val mutex = Mutex()
    private var loop: Job? = null
    private var revision = 0
    private var lastRemote: MusicVideoQueueRemote? = null
    private var lastPublished: String? = null

    val isRunning: Boolean get() = loop?.isActive == true

    /** Begin met lezen en schrijven. Twee keer starten levert geen tweede lus op. */
    fun start() {
        if (loop?.isActive == true) return
        loop = scope.launch {
            while (isActive) {
                runCatching { round() }
                delay(intervalMs)
            }
        }
    }

    /** Stoppen: wat al bewaard is blijft staan. */
    fun stop() {
        loop?.cancel()
        loop = null
    }

    /** Alleen voor een test: alsof het toestel net start en nog geen revisie zag. */
    internal fun forgetSeenForTest() {
        revision = 0
        lastRemote = null
        lastPublished = null
    }

    internal suspend fun round() {
        mutex.withLock {
            if (!active()) return
            poll()
            publish()
        }
    }

    private suspend fun poll() {
        val (status, body) = try {
            fetch() ?: return
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return
        }
        if (status != 200) return
        val remote = MusicVideoQueueRule.decode(body) ?: return
        lastRemote = remote
        if (MusicVideoQueueRule.verdict(revision, remote) != MusicVideoQueueRule.Verdict.ADOPT) return
        revision = remote.revision
        player.adoptSharedQueue(remote, deviceID())
    }

    private suspend fun publish() {
        val local = player.sharedQueue(deviceID(), deviceName())
        val last = lastRemote
        if (local.clips.isEmpty() && revision == 0) return
        val toSend = if (last != null && !MusicVideoQueueRule.ownsPlayback(last, deviceID())) {
            // Een ander toestel speelt: alleen de clips komen van dit toestel, de stand blijft die van de hub.
            MusicVideoQueueRemote(
                revision = revision,
                clips = local.clips,
                index = last.index,
                positionSeconds = last.positionSeconds,
                playing = last.playing,
                deviceID = last.deviceID,
                deviceName = last.deviceName,
            )
        } else {
            local.copy(revision = revision)
        }
        val body = MusicVideoQueueRule.payload(toSend)
        // De revisie telt niet mee in de vergelijking: anders zou elk antwoord van de hub een nieuwe schrijfactie lijken.
        val signature = MusicVideoQueueRule.payload(toSend.copy(revision = 0)).toString()
        if (signature == lastPublished) return
        val (status, answer) = try {
            save(body) ?: return
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return
        }
        val stored = MusicVideoQueueRule.decode(answer)
        when (status) {
            200 -> {
                lastPublished = signature
                if (stored != null) {
                    revision = stored.revision
                    lastRemote = stored
                }
            }
            409 -> {
                lastPublished = null
                if (stored != null) {
                    revision = stored.revision
                    lastRemote = stored
                    player.adoptSharedQueue(stored, deviceID())
                }
            }
        }
    }
}
