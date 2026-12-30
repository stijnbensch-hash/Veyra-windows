package com.veyra.windows.data.diagnostics

import com.veyra.windows.data.AppInfo
import com.veyra.windows.data.kronix.KronixConfiguration
import com.veyra.windows.data.kronix.KronixHealthReply
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.lang.management.ManagementFactory
import java.util.ArrayDeque
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.swing.SwingUtilities

// The wiring behind `AppHealth.kt`: this is the side that really measures (F23-T07, W565). Every
// minute one row goes to Kronix with what the app itself saw -- how long the start took, when the
// window stood still, how many frames were lost, how much memory stood, and which lines came into
// the log.
//
// Five separate meters and not one clock, the same five Apple and Google TV have:
//
//  - **The start time** comes from the runtime (`ManagementFactory.getRuntimeMXBean().uptime`) and
//    not from the first thing we run: what happened before that (the JVM, the launcher, the first
//    composition) belongs to the start the viewer waits for.
//  - **A hang** is not a measured frame time but a question answered too late: a thread of our own
//    asks the Swing/Compose UI thread every 250 ms "are you still there", and the difference between
//    asking and answering is the stall.
//  - **Lost frames** come from the window's own frame clock, in a short run every few seconds; asking
//    for every frame would keep an idle window drawing for the sake of the measurement.
//  - **Memory** is what the whole process holds, with the player and the pictures in it.
//  - **The log**: the lines the app reports through [AppHealthLog] or [write], without addresses,
//    titles, secrets or paths; a line that repeats becomes one line with a count.
//
// And a sixth measurement on top: **the worst frame** and the stutters in between. A lost frame says
// the picture skipped one; it does not say how long a frame took while the picture kept coming --
// exactly the shock a viewer calls stuttering.
//
// Three things this does not do. It measures nothing with the switch off
// (`AppSettings.measurementSharing`). It never blocks anything: a failed submission leaves the row
// and the next round tries again, and playback never waits for a measurement. And it sends no
// address: a line with a scheme in it leaves at `AppHealth.text` already, before it reaches the
// buffer here.

/** The one place where a line enters the app's log. A failure path calls this and need not know a
 *  measurement is behind it; with the switch off nothing happens. */
object AppHealthLog {
    @Volatile
    var sink: ((level: String, area: String, text: String) -> Unit)? = null

    /** A fault the viewer notices or is going to notice. */
    fun error(text: String, area: String = "app") {
        sink?.invoke("error", area, text)
    }

    /** What the app just did, for reading a fault in its order. */
    fun info(text: String, area: String = "app") {
        sink?.invoke("info", area, text)
    }

    /** Something that went well but stood out: a slow start, a skipped source, a repeated attempt. */
    fun warn(text: String, area: String = "app") {
        sink?.invoke("warn", area, text)
    }
}

class AppHealthWatcher(
    private val isLinked: () -> Boolean,
    private val pushAuthenticated: suspend (body: String, platform: String) -> KronixHealthReply?,
    private val version: String = AppInfo.VERSION,
    private val baseURL: String = KronixConfiguration.baseURL,
    private val anonymous: OkHttpClient = defaultAnonymous(),
) {
    /** How many submissions may wait. Eight is over a quarter of an hour; after that the oldest goes,
     *  because a row that grows for days is no measurement of this week. */
    private val maxPending = 8
    private val minuteMs = 60_000L

    private val lock = Any()
    private val hangs = ArrayList<Int>()
    private val hitches = ArrayList<Int>()
    private val lines = ArrayList<AppHealthLine>()
    private val pending = ArrayDeque<AppHealthBatch>()

    @Volatile
    private var started = false
    @Volatile
    var active: Boolean = true
    /** De keuze "Logregels meesturen": uit betekent dat er ook geen regels worden bewaard. */
    @Volatile
    var sharesLogLines: Boolean = true

    private var scope: CoroutineScope? = null
    private var job: Job? = null
    private var pump: ScheduledExecutorService? = null
    @Volatile
    private var run = 0
    private val sending = AtomicBoolean(false)

    private var appVersion = "0.0.0"
    private var launchMs = 0
    private var launchReported = false

    private var frames = 0
    private var dropped = 0
    private var worstFrame = 0
    private var droppedLines = 0

    @Volatile
    private var lastOutcome: AppHealth.Outcome? = null

    data class Round(val sent: Int, val outcome: AppHealth.Outcome?)

    /** Start the measurement if the viewer chose it. Calling twice is starting once. */
    fun start() {
        synchronized(lock) {
            if (started) return
            started = true
            appVersion = AppHealth.version(version)
            if (launchMs == 0) {
                val uptime = runCatching {
                    ManagementFactory.getRuntimeMXBean().uptime.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                }.getOrDefault(0)
                launchMs = AppHealth.launch(uptime)
            }
            val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            scope = newScope
            startHangPump()
            if (!launchReported && launchMs >= AppHealth.slowLaunchMs) {
                write("warn", "launch", "de app startte in $launchMs ms")
            }
            write("info", "app", "app health gestart, start $launchMs ms, versie $appVersion")
            // The first row right away: an app that is killed after ten seconds has still left one
            // measurement behind.
            job = newScope.launch {
                closeMinute()
                while (isActive) {
                    delay(minuteMs)
                    closeMinute()
                }
            }
        }
    }

    /** The viewer withdraws the consent: every meter silent and everything that still waited gone, so
     *  turning it on again sends nothing old. */
    fun stop() {
        synchronized(lock) {
            run += 1
            started = false
            job?.cancel()
            job = null
            scope?.cancel()
            scope = null
            pump?.shutdownNow()
            pump = null
            hangs.clear()
            hitches.clear()
            lines.clear()
            pending.clear()
            frames = 0
            dropped = 0
            worstFrame = 0
            droppedLines = 0
        }
    }

    /** One line in this minute's log. Keeps `maxLogLines`: an avalanche of errors does not belong
     *  in one request. */
    fun write(level: String, area: String, text: String) {
        if (!started || !sharesLogLines) return
        val line = AppHealth.line(level, area, text) ?: return
        synchronized(lock) {
            if (!started) return
            val last = lines.lastOrNull()
            if (last != null && last.level == line.level && last.area == line.area && last.text == line.text) {
                lines[lines.size - 1] = last.copy(
                    repeatCount = (last.repeatCount + line.repeatCount).coerceAtMost(AppHealth.maxRepeat),
                )
                return
            }
            lines += line
            if (lines.size > AppHealth.maxLogLines) {
                val excess = lines.size - AppHealth.maxLogLines
                droppedLines += excess
                lines.subList(0, excess).clear()
            }
        }
    }

    /** One stall of the UI thread, as the pump saw it. */
    private fun note(stallMs: Int) {
        if (!started) return
        val hang = AppHealth.hang(stallMs, active) ?: return
        synchronized(lock) {
            hangs += hang
            if (hangs.size > AppHealth.maxHangsPerSample) {
                hangs.subList(0, hangs.size - AppHealth.maxHangsPerSample).clear()
            }
        }
        // A hang also goes into the log: the moment it happened is exactly what a screen needs to tie
        // the measurement to an action.
        write(if (hang >= 1_000) "warn" else "info", "hang", "het beeld stond $hang ms stil")
    }

    /**
     * The pump that sees a stall of the UI thread: one thread asks every 250 ms "are you still
     * there"; the question is answered only when the UI thread has room again, and the difference is
     * the stall.
     *
     * One question at a time: during a block of three seconds, twelve questions would otherwise
     * report the same three seconds twelve times. With one outstanding question, one block gives
     * exactly one measurement.
     */
    private fun startHangPump() {
        val thread = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "veyra-app-health-pump").apply { isDaemon = true }
        }
        pump = thread
        val outstanding = AtomicLong(0)
        thread.scheduleAtFixedRate({
            if (!started || !active) return@scheduleAtFixedRate
            if (!outstanding.compareAndSet(0, System.nanoTime())) return@scheduleAtFixedRate
            val asked = outstanding.get()
            SwingUtilities.invokeLater {
                val since = outstanding.getAndSet(0)
                if (since == 0L || since != asked) return@invokeLater
                val stallMs = ((System.nanoTime() - asked) / 1_000_000L).toInt()
                note(stallMs)
            }
        }, 500, 250, TimeUnit.MILLISECONDS)
    }

    /**
     * One short run of frame times, taken from the window's own frame clock (`withFrameNanos`). The rhythm of the screen is the
     * middle one of the run itself, so a 60 Hz, 144 Hz or remote screen needs no setting. A clock of our own cannot do this: on
     * Windows a timer ticks every fifteen milliseconds or so, and that reads as lost frames that were never lost.
     */
    fun noteFrames(stamps: List<Long>) {
        if (!started || !active) return
        val run = AppHealth.frameRun(stamps) ?: return
        synchronized(lock) {
            if (!started) return
            frames += run.frames
            dropped += run.dropped
            if (run.worstMs > worstFrame) worstFrame = run.worstMs
            hitches += run.hitches
            if (hitches.size > AppHealth.maxHitchesPerSample) {
                hitches.subList(0, hitches.size - AppHealth.maxHitchesPerSample).clear()
            }
        }
    }

    /** Whether this device has a linked Kronix account right now. */
    private fun linked(): Boolean = runCatching { isLinked() }.getOrDefault(false)

    /** Close the minute and put it in the queue. The start time belongs only to the first row
     *  (rule 4 in `AppHealth.kt`). */
    private fun closeMinute() {
        val which = run
        if (!started || which != run) return
        val sample: AppHealthSample
        val allLines: List<AppHealthLine>
        val droppedThisMinute: Int
        synchronized(lock) {
            if (!started || which != run) return
            allLines = lines.toList()
            lines.clear()
            droppedThisMinute = droppedLines
            droppedLines = 0
            sample = AppHealthSample(
                at = System.currentTimeMillis(),
                launchMs = if (launchReported) 0 else launchMs.also { launchReported = true },
                hangs = hangs.toList(),
                frames = frames,
                droppedFrames = minOf(dropped, frames),
                memoryMB = memoryMB(),
                worstFrameMs = worstFrame,
                hitches = hitches.toList(),
            )
            hangs.clear()
            hitches.clear()
            frames = 0
            dropped = 0
            worstFrame = 0
        }
        val shares = sharesLogLines
        val collapsed = AppHealth.collapsed(if (shares) allLines else emptyList())
        val batch = AppHealthBatch(
            samples = listOf(sample),
            lines = collapsed,
            logDropped = if (shares) droppedThisMinute + maxOf(0, collapsed.size - AppHealth.maxLogLines) else 0,
        )
        synchronized(lock) {
            if (!started || which != run) return
            pending.addLast(batch)
            while (pending.size > maxPending) pending.removeFirst()
        }
        send()
    }

    /**
     * What the whole process holds, in MiB. The player and the pictures live outside the JVM heap, so the heap alone would hide exactly the
     * part that grows; it is only used when the runtime does not know the process figure.
     */
    private fun memoryMB(): Int {
        val process = runCatching {
            (ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean).committedVirtualMemorySize
        }.getOrDefault(-1L)
        val bytes = if (process > 0) process else Runtime.getRuntime().run { totalMemory() - freeMemory() }
        return (bytes / (1024L * 1024L)).coerceIn(0L, AppHealth.maxMemoryMB.toLong()).toInt()
    }

    /** Send what is waiting. One request at a time; a failure leaves the row and the next minute
     *  tries again with the same batch number, so a lost answer is not a second minute. */
    private fun send() {
        if (!sending.compareAndSet(false, true)) return
        val currentScope = synchronized(lock) { scope }
        if (currentScope == null) {
            sending.set(false)
            return
        }
        currentScope.launch {
            try {
                drain()
            } finally {
                sending.set(false)
            }
        }
    }

    /** One round over the queue, now, with the number of minutes sent and the last answer. */
    suspend fun submitNow(): Round? {
        if (!started) return null
        if (!sending.compareAndSet(false, true)) return null
        return try {
            drain()
        } finally {
            sending.set(false)
        }
    }

    private suspend fun drain(): Round {
        val which = run
        var sent = 0
        var last: AppHealth.Outcome? = null
        while (started && which == run) {
            val next = synchronized(lock) { pending.peekFirst() } ?: break
            val account = linked()
            val shares = sharesLogLines
            val batch = if (account && shares) next else next.copy(lines = emptyList(), logDropped = 0)
            val body = AppHealth.body(batch, "windows", appVersion) ?: run {
                synchronized(lock) { pending.pollFirst() }
                continue
            }
            val reply = try {
                if (account) {
                    pushAuthenticated(body, "windows") ?: KronixHealthReply(0, "", null)
                } else {
                    postWithoutAccount(body, "windows")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Not reachable: the row stays and the next round tries again. The answer is kept,
                // because otherwise this looks on screen like "nothing tried" while something left.
                lastOutcome = AppHealth.Outcome.Unavailable
                return Round(sent, lastOutcome)
            }
            if (which != run) return Round(sent, last)
            val outcome = AppHealth.classify(reply.status, reply.body, reply.retryAfterSeconds)
            lastOutcome = outcome
            last = outcome
            when (outcome) {
                is AppHealth.Outcome.Accepted -> {
                    synchronized(lock) { pending.pollFirst() }
                    sent++
                }
                is AppHealth.Outcome.Rejected -> {
                    // 422 means: these bytes will never get through. The row does not stay stuck, and
                    // the refusal does not disappear silently either: it goes into the app log.
                    write("warn", "app", "app health geweigerd: ${outcome.refusal}")
                    synchronized(lock) { pending.pollFirst() }
                    sent++
                }
                // 400 (our own shape wrong) and 404/405/501 (this server has no such route). Never
                // again with these bytes.
                is AppHealth.Outcome.Malformed, is AppHealth.Outcome.Unsupported -> {
                    synchronized(lock) { pending.pollFirst() }
                    sent++
                }
                // No session, no route, too busy: the row stays and the next round tries again.
                else -> return Round(sent, outcome)
            }
        }
        return Round(sent, last)
    }

    /** The submission without an account: no token, no device name and no cookies. */
    private suspend fun postWithoutAccount(body: String, platform: String): KronixHealthReply =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("$baseURL/${AppHealth.path}/open")
                .post(body.toRequestBody("application/json".toMediaType()))
                .header("Accept", "application/json")
                .header("X-Veyra-Platform", platform)
                .header("X-Veyra-App", appVersion)
                .build()
            anonymous.newCall(request).execute().use { response ->
                KronixHealthReply(
                    status = response.code,
                    body = response.body?.string().orEmpty(),
                    retryAfterSeconds = response.header("Retry-After")?.toLongOrNull(),
                )
            }
        }

    companion object {
        fun defaultAnonymous(): OkHttpClient = OkHttpClient.Builder()
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
