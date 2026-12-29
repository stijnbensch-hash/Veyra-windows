package com.veyra.windows.data

import com.veyra.windows.data.mdblist.MdbScores

/**
 * Wat een detailpagina doet als een bron opnieuw wordt gevraagd en niets teruggeeft (Apple:
 * `MovieDetailView`, `CastRow`, `SimilarTitlesRow` en `ReviewsSection`, 25 december 2026, W1089).
 * Bij dezelfde titel blijft wat er stond staan; bij een andere titel is de stand al leeggemaakt
 * door de `remember(item.key)`-sleutel, dus oude gegevens lopen nooit mee.
 */
object DetailRefreshRule {
    /** Houdt de vorige waarde als de nieuwe ontbreekt. */
    fun <T : Any> keep(previous: T?, fresh: T?): T? = fresh ?: previous

    /** Een lege lijst veegt een gevulde lijst van dezelfde titel niet weg. */
    fun <T> keepList(previous: List<T>, fresh: List<T>): List<T> =
        if (fresh.isNotEmpty()) fresh else previous

    /**
     * MDBList-scores: alleen vervangen als er iets in de nieuwe lijst staat, of als er nog niets
     * stond. Een antwoord waarin alle bronnen leeg zijn, is geen reden om de cijfers te wissen.
     */
    fun keepScores(previous: MdbScores?, fresh: MdbScores?): MdbScores? = when {
        fresh == null -> previous
        fresh.isEmpty && previous != null -> previous
        else -> fresh
    }
}
