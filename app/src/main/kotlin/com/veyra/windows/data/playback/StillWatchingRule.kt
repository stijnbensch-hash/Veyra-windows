package com.veyra.windows.data.playback

/**
 * De klok achter "Kijk je nog?" (Apple: `VeyraPlaybackModel` / `PlaybackViewModel`, 26 december 2026).
 * Telt vanaf de laatste handeling van de kijker, niet vanaf het begin van de titel: bij afleveringen
 * die vanzelf doorlopen blijft de klok dus doorlopen. Na vier uur zonder handeling vraagt de speler
 * of er nog gekeken wordt; reageert niemand binnen een minuut, dan stopt het afspelen.
 */
object StillWatchingRule {
    /** Vier uur zonder tik, toets of muisbeweging. */
    const val IDLE_TIMEOUT_MS: Long = 4 * 60 * 60 * 1000L
    /** Zoveel tijd om op de vraag te reageren voordat de speler stopt. */
    const val PROMPT_GRACE_MS: Long = 60_000L
    /** Hoe vaak de klok controleert (Apple controleert elke 30 seconden). */
    const val CHECK_INTERVAL_MS: Long = 30_000L

    enum class Action { None, Prompt, Stop }

    /**
     * Wat er op [now] moet gebeuren. [allowed] zegt of de vraag nu mag verschijnen: er moet beeld
     * geladen zijn en bij live tv moet de zender spelen (Apple: `showsInactivityPrompt` en
     * `source.kind != .liveTV || state.phase == .playing`). Staat de vraag eenmaal open, dan telt
     * alleen nog de respijtperiode.
     */
    fun action(
        now: Long,
        lastActivityAt: Long,
        promptShown: Boolean,
        allowed: Boolean,
    ): Action {
        val idle = (now - lastActivityAt).coerceAtLeast(0L)
        if (!promptShown) {
            return if (allowed && idle >= IDLE_TIMEOUT_MS) Action.Prompt else Action.None
        }
        return if (idle >= IDLE_TIMEOUT_MS + PROMPT_GRACE_MS) Action.Stop else Action.None
    }
}
