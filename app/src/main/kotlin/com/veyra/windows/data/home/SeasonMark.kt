package com.veyra.windows.data.home

import java.util.Locale

/**
 * De pil "SEIZOENSPREMIÈRE" of "SEIZOENSFINALE" op een kaart (Apple: `VeyraSeasonMark`,
 * `Shared/Components/VeyraSeasonMark.swift`): de aflevering opent of sluit haar seizoen.
 * Kronix zegt het per kaart (`seasonMark`); zonder Kronix is alleen een aflevering 1 ("S2E1")
 * bekend.
 */
object SeasonMark {
    const val PREMIERE = "premiere"
    const val FINALE = "finale"

    /** Een aflevering 1 zonder dat Kronix het zei: "S2E1" -> "premiere". */
    fun premiereFallback(episodeCode: String?): String? {
        val code = episodeCode?.trim()?.uppercase(Locale.ROOT) ?: return null
        if (!code.endsWith("E1") && !code.endsWith("E01")) return null
        // "S2E1" of "S02E01", niet "S2E11".
        val index = code.lastIndexOf('E')
        if (index < 0) return null
        return if (code.substring(index + 1).toIntOrNull() == 1) PREMIERE else null
    }

    /** De markering, ook zonder Kronix voor een aflevering 1 ("S2E1"). */
    fun resolved(explicit: String?, episodeCode: String?): String? =
        explicit?.trim()?.takeIf { it.isNotEmpty() } ?: premiereFallback(episodeCode)

    /** De tekst op de pil; `null` als er geen (bekende) markering is. */
    fun title(mark: String?): String? = when (mark) {
        PREMIERE -> "SEIZOENSPREMIÈRE"
        FINALE -> "SEIZOENSFINALE"
        else -> null
    }
}
