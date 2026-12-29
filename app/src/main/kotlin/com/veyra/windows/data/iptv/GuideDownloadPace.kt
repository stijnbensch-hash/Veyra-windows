package com.veyra.windows.data.iptv

/**
 * Hoe lang de programmagids met rust blijft voordat de app hem vanzelf opnieuw vraagt
 * (Apple's `VeyraGuideDownloadPace`, 27 december 2026, `39fb6395`). Een aanbieder die de
 * gids niet levert kreeg anders bij elke ronde dezelfde vraag en dat is voor zo'n server
 * juist een reden om het adres te weren. Na elke mislukking wacht de app langer; een
 * expliciete "Vernieuwen" van de kijker telt niet mee en vraagt meteen opnieuw.
 */
class GuideDownloadPace {
    enum class Outcome { Open, Loaded, Failed }

    var outcome: Outcome = Outcome.Open
        private set

    /** Hoe vaak de laatste reeks is mislukt (1 tot en met de lengte van [AFTER_FAILURE_MS]). */
    var failures: Int = 0
        private set

    private var changedAt: Long? = null

    /** Mag er op [now] een download beginnen? [hasGuide] zegt of er al een gids te zien is. */
    fun mayStart(hasGuide: Boolean, now: Long): Boolean {
        val changed = changedAt ?: return true
        return now - changed >= waitMs(hasGuide)
    }

    fun waitMs(hasGuide: Boolean): Long = when (outcome) {
        Outcome.Open -> SHORTEST_MS
        Outcome.Loaded -> if (hasGuide) AFTER_LOADING_MS else SHORTEST_MS
        Outcome.Failed -> AFTER_FAILURE_MS[minOf(maxOf(failures, 1), AFTER_FAILURE_MS.size) - 1]
    }

    val hasFailed: Boolean get() = outcome == Outcome.Failed

    fun started(now: Long) {
        changedAt = now
    }

    fun loaded(now: Long) {
        outcome = Outcome.Loaded
        failures = 0
        changedAt = now
    }

    fun failed(now: Long) {
        failures = if (outcome == Outcome.Failed) minOf(failures + 1, AFTER_FAILURE_MS.size) else 1
        outcome = Outcome.Failed
        changedAt = now
    }

    companion object {
        /** Ondergrens tussen twee downloads als er geen reden is om langer te wachten. */
        const val SHORTEST_MS: Long = 60_000L

        /** Een gids van een kwartier oud is de nieuwste: opnieuw ophalen brengt niets. */
        const val AFTER_LOADING_MS: Long = 15 * 60_000L

        /** Wacht na een mislukking: eerst 2 minuten, dan 10, daarna 30. */
        val AFTER_FAILURE_MS: List<Long> = listOf(2 * 60_000L, 10 * 60_000L, 30 * 60_000L)
    }
}
