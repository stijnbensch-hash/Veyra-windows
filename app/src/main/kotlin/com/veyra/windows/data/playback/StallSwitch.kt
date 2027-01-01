package com.veyra.windows.data.playback

import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.SourceReliability

/**
 * Haperen: zelf naar een lichtere bron wisselen (Apple: `VeyraPlaybackSessionServices.offerAlternativeSourceIfStalling`,
 * 29 december 2026). Een film of aflevering die drie keer binnen tweeënhalve minuut stilvalt — niet in de eerste
 * twaalf seconden en niet binnen vijftien seconden na een sprong — schakelt één keer over naar de eerste bron onder
 * 70% van de grootte. Alleen voor bronnen uit de bronkeuze, nooit voor live tv.
 *
 * De klasseteller is puur en testbaar zonder speler: de speler geeft bij elke toestandsverandering van mpv door of
 * er hiervoor werd afgespeeld en of er nu gebufferd wordt.
 */
class StallTracker(
    private val minStartMs: Long = MIN_START_MS,
    private val afterSeekMs: Long = AFTER_SEEK_MS,
    private val windowMs: Long = WINDOW_MS,
    private val stallGapMs: Long = STALL_GAP_MS,
    private val minimumStalls: Int = MINIMUM_STALLS,
) {
    private var lastStallAt: Long? = null
    private val stalls = ArrayList<Long>()
    private var fired = false

    /** Geeft `true` zodra de drempel gehaald is; daarna nooit meer voor deze bron. */
    fun note(
        nowMs: Long,
        startedAtMs: Long,
        lastSeekAtMs: Long,
        wasPlaying: Boolean,
        isBuffering: Boolean,
    ): Boolean {
        if (fired || !wasPlaying || !isBuffering || startedAtMs <= 0L) return false
        if (nowMs - startedAtMs <= minStartMs) return false
        if (lastSeekAtMs > 0L && nowMs - lastSeekAtMs <= afterSeekMs) return false
        lastStallAt?.let { if (nowMs - it <= stallGapMs) return false }
        lastStallAt = nowMs
        stalls += nowMs
        stalls.removeAll { nowMs - it >= windowMs }
        if (stalls.size >= minimumStalls) {
            fired = true
            return true
        }
        return false
    }

    companion object {
        const val MIN_START_MS = 12_000L
        const val AFTER_SEEK_MS = 15_000L
        const val WINDOW_MS = 150_000L
        const val STALL_GAP_MS = 8_000L
        const val MINIMUM_STALLS = 3
        const val LIGHTER_RATIO = 0.7
    }
}

/**
 * Terug naar de vorige bron als de andere niet speelt (Apple: `VeyraSourceReturn`). De vorige haperde misschien, maar hij
 * speelde wel: dat is beter dan een foutmelding midden in een film.
 */
data class SourceReturn(val previous: PlayableSource, val positionSeconds: Double, val targetId: String) {
    enum class Step { Wait, Settled, Back }

    companion object {
        /** Zolang moet er beeld zijn voordat de wissel geslaagd heet: een bron die opent en meteen wegvalt telt niet. */
        const val STEADY_MS = 5_000L

        /** Zolang mag de andere bron zonder beeld blijven. */
        const val PATIENCE_MS = 30_000L
        const val NOTICE = "Speelt niet: terug naar de vorige bron"

        fun step(waitedMs: Long, playingMs: Long): Step = when {
            playingMs >= STEADY_MS -> Step.Settled
            waitedMs >= PATIENCE_MS -> Step.Back
            else -> Step.Wait
        }
    }
}

/** Kiest een alternatieve bron uit de bronlijst en maakt het label voor de melding. */
object StallSwitchPolicy {
    /**
     * De eerste bron onder 70% van de grootte van de huidige, de betrouwbaarste eerst en binnen dezelfde
     * betrouwbaarheid in de volgorde van de bronkeuze (Apple: `VeyraSourceMind.alternatives`). Zonder bekende
     * grootte van de huidige bron of van een kandidaat valt er niets te vergelijken.
     */
    fun alternative(
        sources: List<PlayableSource>,
        currentId: String,
        currentSizeBytes: Long?,
        rank: (PlayableSource) -> Int = { SourceReliability.rank(it.originLabel, likelyMismatch = false, useReliability = true).order },
    ): PlayableSource? {
        val current = currentSizeBytes?.takeIf { it > 0 } ?: return null
        val limit = current.toDouble() * StallTracker.LIGHTER_RATIO
        return sources.asSequence()
            .filter { it.id != currentId }
            .withIndex()
            .filter { it.value.sizeBytes?.let { size -> size > 0 && size.toDouble() < limit } == true }
            .sortedWith(compareBy({ rank(it.value) }, { it.index }))
            .firstOrNull()
            ?.value
    }

    /** Het label zoals de melding het noemt: herkomst en bronnaam, alleen wat er is (Apple: `label(of:)`). */
    fun label(source: PlayableSource): String =
        listOf(source.originLabel, source.name)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" · ")
}
