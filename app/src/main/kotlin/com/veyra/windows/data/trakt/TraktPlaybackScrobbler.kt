package com.veyra.windows.data.trakt

/**
 * Geeft de kijkvoortgang tijdens het afspelen door aan Trakt (Apple: `TraktPlaybackTracker`):
 * `start` als het beeld echt loopt, `pause` bij pauzeren, en `stop` bij het einde, een fout of het
 * sluiten van de speler. Alleen de toestandsovergangen; het versturen en de wachtrij zitten in
 * [TraktController]. Zuiver te testen zonder speler of netwerk.
 */
class TraktPlaybackScrobbler(
    private val onScrobble: (action: String, progress: Double) -> Unit,
) {
    private var lastEvent: String? = null
    private var hasPlayed = false
    private var sawPlaying = false
    private var finished = false
    private var lastProgress: Double = 0.0

    private fun sample(time: Double, duration: Double) {
        progress(time, duration)?.let { lastProgress = it }
    }

    /** De speler speelt. De eerste keer (met een bekende duur) gaat `start` naar Trakt. */
    fun playing(time: Double, duration: Double) {
        if (finished) return
        sample(time, duration)
        sawPlaying = true
        if (!duration.isFinite() || duration <= 0) return
        hasPlayed = true
        if (lastEvent != "start") {
            onScrobble("start", lastProgress)
            lastEvent = "start"
        }
    }

    /** De speler is gepauzeerd; alleen gemeld als er echt gespeeld is en niet al op pauze staat. */
    fun paused(time: Double, duration: Double) {
        if (finished) return
        sample(time, duration)
        if (!hasPlayed || lastEvent == "pause") return
        onScrobble("pause", lastProgress)
        lastEvent = "pause"
    }

    /**
     * Het bestand liep af. Een stream die ruim voor het einde stopt (verbinding afgekapt) telt niet
     * als afgekeken; `stop` op 100% gaat dan niet de deur uit.
     */
    fun ended(time: Double, duration: Double) {
        if (finished) return
        sample(time, duration)
        if (!hasPlayed && !sawPlaying) return
        if (endedEarly(time, duration)) return
        lastProgress = 100.0
        finish(samplePosition = false)
    }

    /** De speler gaf een fout: wat er is gekeken gaat als hervatpunt mee. */
    fun failed(time: Double, duration: Double) {
        if (finished) return
        finish(samplePosition = true, time = time, duration = duration)
    }

    /** Sluit de teller af. `forceWatched`: de titel telt als gezien, ook bij kort kijken (volgende aflevering). */
    fun finish(samplePosition: Boolean = true, forceWatched: Boolean = false, time: Double = 0.0, duration: Double = 0.0) {
        if (finished) return
        if (samplePosition) sample(time, duration)
        if (forceWatched) {
            hasPlayed = true
            lastProgress = 100.0
        }
        finished = true
        if (hasPlayed || forceWatched || sawPlaying) {
            onScrobble("stop", lastProgress)
        }
    }

    companion object {
        /** Voortgang in procent, of null als de duur (nog) onbekend is. */
        fun progress(time: Double, duration: Double): Double? {
            if (!time.isFinite() || !duration.isFinite() || duration <= 0) return null
            return (time / duration * 100.0).coerceIn(0.0, 100.0)
        }

        /**
         * De stream meldt "afgelopen" ruim voor het einde (verbinding afgekapt): dat is geen
         * kijkafronding (Apple: `VeyraPlaybackEnd.endedEarly`). Alleen bij een duur boven een minuut.
         */
        fun endedEarly(time: Double, duration: Double): Boolean =
            duration.isFinite() && duration > 60 && time.isFinite() && time > 0 && time < duration - 30
    }
}
