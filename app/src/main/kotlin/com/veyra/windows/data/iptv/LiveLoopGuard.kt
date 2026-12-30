package com.veyra.windows.data.iptv

/**
 * Een live-zender waarvan de provider hetzelfde fragment blijft herhalen "speelt" gewoon: de speler
 * blijft niet bufferen en er komt geen fout, dus haper-detectie grijpt nooit in. Daarom kijkt deze
 * guard naar de speelpositie zelf (Apple: `Shared/Playback/LiveLoopGuard.swift`). Puur rekenwerk,
 * zonder speler of netwerk, dus zonder toestel te toetsen.
 */
data class LoopSample(val at: Long, val position: Double)

/** Meet of de positie van een live-stroom nog vooruitkomt. */
class LiveLoopDetector(
    var windowMs: Long = StallWindow.liveMs,
    var minimumAdvance: Double = 1.5,
    var graceAfterStartMs: Long = 15_000L,
) {
    private val samples = ArrayList<LoopSample>()

    fun reset() = samples.clear()

    /** Voegt één meting toe; `true` betekent: het beeld staat al een heel venster stil terwijl er gespeeld wordt. */
    fun observe(position: Double, at: Long, startedAt: Long): Boolean {
        // Een engine die voor deze stroom helemaal geen positie bijhoudt (altijd 0) vertelt niets over stilstand.
        if (!position.isFinite() || position <= 0.0 || at - startedAt < graceAfterStartMs) return false
        samples += LoopSample(at, position)
        samples.removeAll { at - it.at > windowMs }
        if (samples.isEmpty()) return false
        val first = samples.first()
        if (at - first.at < (windowMs * 0.8).toLong()) return false
        val lowest = samples.minOf { it.position }
        val highest = samples.maxOf { it.position }
        // Het bereik, niet het verschil tussen de eerste en de laatste meting: springen binnen hetzelfde fragment telt ook.
        return highest - lowest < minimumAdvance
    }
}

/** De vensters van Apple's `VeyraStallWindow`: VOD ruimer dan live, allebei uit metingen. */
object StallWindow {
    /** Film of serie: de engine-nudge (±6 s) en het vervangen van het item krijgen hun tijd. */
    const val vodMs = 24_000L
    /** Live: een herhaald fragment is geen loader-probleem; herstel is goedkoper dan wachten. */
    const val liveMs = 12_000L
}

/** Bepaalt hoe Veyra een vastgelopen live-zender herstelt, en houdt het begrensd. */
class LiveLoopRecovery(
    var cooldownMs: Long = 300_000L,
    var maximumAttempts: Int = 2,
) {
    enum class Action { SoftReload, Reconnect }

    private var attempts = 0
    private var lastAttempt: Long? = null

    fun action(at: Long): Action? {
        val last = lastAttempt
        if (last != null && at - last > cooldownMs) {
            attempts = 0
            lastAttempt = null
        }
        if (attempts >= maximumAttempts) return null
        val chosen = if (attempts == 0) Action.SoftReload else Action.Reconnect
        attempts += 1
        lastAttempt = at
        return chosen
    }

    fun reset() {
        attempts = 0
        lastAttempt = null
    }
}

/**
 * Een zender die midden in het kijken wegvalt: dezelfde zender een paar keer kort na elkaar opnieuw
 * vragen, met steeds wat meer rust. Speelt hij daarna een minuut door, dan begint het tellen opnieuw.
 */
class LiveDropRecovery(
    private val pausesMs: List<Long> = listOf(1_000L, 2_000L, 5_000L),
    private val settledMs: Long = 60_000L,
) {
    private var attempts = 0
    private var lastAt: Long? = null

    /** Hoe lang wachten voor de volgende poging; `null` als nog eens vragen niets meer oplevert. */
    fun pauseAt(now: Long): Long? {
        val last = lastAt
        if (last != null && now - last > settledMs) attempts = 0
        lastAt = now
        val pause = pausesMs.getOrNull(attempts) ?: return null
        attempts += 1
        return pause
    }

    fun reset() {
        attempts = 0
        lastAt = null
    }
}

/**
 * Een pauze kort na een netwerkhapering kan een spelerfout zijn (Apple: `StallPauseRecovery`).
 * Alleen die volgorde herstellen, één keer, na korte pauzes eerst te laten bezinken.
 */
class StallPauseRecovery {
    private var bufferedAt: Long? = null
    private var pausedAt: Long? = null

    fun noteBuffering(at: Long) {
        bufferedAt = at
    }

    fun reset() {
        bufferedAt = null
        pausedAt = null
    }

    fun shouldRecover(isPaused: Boolean, at: Long): Boolean {
        val buffered = bufferedAt
        if (buffered == null || at - buffered > 45_000L) {
            reset()
            return false
        }
        if (!isPaused) {
            pausedAt = null
            return false
        }
        val paused = pausedAt
        if (paused == null) {
            // Een pauze ruim na het bufferen is van de kijker of het systeem, niet van de hapering.
            if (at - buffered > PAUSE_AFTER_STALL_WINDOW_MS) {
                reset()
                return false
            }
            pausedAt = at
            return false
        }
        if (at - paused < 4_000L) return false
        reset()
        return true
    }

    companion object {
        const val PAUSE_AFTER_STALL_WINDOW_MS = 12_000L
    }
}
