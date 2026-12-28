package com.veyra.windows.data.playback

/**
 * De geluidsvorming van de speler (Apple: `VeyraAudioDelay`, `VeyraSoundShaping` en `SoundShaper`) als
 * mpv-audioketen (`af`). Waar Apple het geluid in de eigen engine bewerkt, laat Windows libmpv het doen
 * met de lavfi-filters van FFmpeg die er al in zitten: `pan` voor dialoog versterken en meerkanaals naar
 * stereo, `acompressor` voor nachtmodus en `alimiter` als begrenzer. De getallen komen uit Apple's
 * `SoundShaper` en `StereoDownmix`, zodat dezelfde kijker op beide toestellen hetzelfde hoort.
 */
object AudioShaping {
    /** Stap en grens van de audiovertraging in milliseconden (Apple: `VeyraAudioDelay`). */
    const val DELAY_STEP_MS = 50
    const val DELAY_LIMIT_MS = 500

    /** De knoppen in de spelerbalk en het menu (Apple: `VeyraAudioDelay.label`). */
    fun delayLabel(milliseconds: Int): String = when {
        milliseconds == 0 -> "Geen vertraging"
        milliseconds > 0 -> "Geluid $milliseconds ms later"
        else -> "Geluid ${-milliseconds} ms eerder"
    }

    /**
     * Houdt de vertraging op de 50 ms-stap en binnen ±500 ms. Een waarde die niet op de stap past
     * (bijvoorbeeld uit een oud(er) instellingenbestand) valt naar beneden op de stap: 25 → 0,
     * 75 → 50, net zoals de knoppen en het menu van Apple alleen waarden van de stap aanbieden.
     */
    fun clampDelay(milliseconds: Int): Int =
        ((milliseconds / DELAY_STEP_MS) * DELAY_STEP_MS).coerceIn(-DELAY_LIMIT_MS, DELAY_LIMIT_MS)

    /**
     * De mpv-waarde voor `af`, of een lege string als er niets te bewerken valt.
     *
     * [channels] is het aantal kanalen van de gekozen audiotrack; zonder dat aantal kan mpv geen `pan`
     * krijgen (dan blijft alleen nachtmodus over). De volgorde is die van Apple's keten: eerst het
     * midden/de menging, dan de samendrukker, dan de begrenzer.
     */
    fun af(
        channels: Int?,
        nightMode: Boolean,
        dialogueLift: Boolean,
        downmixStereo: Boolean,
        downmixLtRt: Boolean,
    ): String {
        val filters = mutableListOf<String>()
        val pan = panFilter(channels, dialogueLift, downmixStereo, downmixLtRt)
        if (pan != null) filters += "lavfi=[$pan]"
        if (nightMode) filters += "lavfi=[acompressor=threshold=0.063:ratio=3:makeup=2:attack=5:release=300]"
        if (filters.isNotEmpty()) filters += "lavfi=[alimiter=limit=0.97:attack=5:release=200]"
        return filters.joinToString(",")
    }

    /**
     * De `pan`-filter voor dialoog versterken en/of meerkanaals naar stereo, met dezelfde gain als
     * Apple's `StereoDownmix`: midden en omringend × 0,7071; Lo/Ro telt ze op, Lt/Rt haalt een halve
     * tegenkant eraf zodat een Pro Logic-decoder ze weer scheidt. Bij stereo is dialoog versterken de
     * middenlift (L+R)/2 × 1,3: links 1,15·L + 0,15·R, rechts 0,15·L + 1,15·R.
     */
    private fun panFilter(channels: Int?, dialogueLift: Boolean, downmixStereo: Boolean, downmixLtRt: Boolean): String? {
        val count = channels ?: return null
        if (count < 2) return null
        if (count == 2) {
            if (!dialogueLift) return null
            return "pan=stereo|c0=1.15*c0+0.15*c1|c1=0.15*c0+1.15*c1"
        }
        if (downmixStereo) {
            val g = "0.70710678"
            // 4 kanalen (FL FR BL BR) hebben geen middenkanaal, net als in Apple's `StereoDownmix`.
            val center = if (count == 4) "" else "+$g*c2"
            val (surroundLeft, surroundRight) = when (count) {
                4 -> "$g*c2" to "$g*c3"
                5 -> "$g*c3" to "$g*c4"
                6 -> "$g*c4" to "$g*c5"
                7 -> "$g*(c4+c5)" to "$g*(c4+c6)"
                else -> {
                    val sideRight = if (count > 7) "c7" else "0"
                    "$g*(c4+c6)" to "$g*(c5+$sideRight)"
                }
            }
            val left = if (downmixLtRt) "c0$center+$surroundLeft-0.5*$surroundRight" else "c0$center+$surroundLeft"
            val right = if (downmixLtRt) "c1$center-0.5*$surroundLeft+$surroundRight" else "c1$center+$surroundRight"
            return "pan=stereo|c0=$left|c1=$right"
        }
        if (!dialogueLift) return null
        // Middenkanaal (index 2) 1,6× bij meerkanaalsgeluid; de rest blijft staan.
        val layout = layoutName(count) ?: return null
        val parts = (0 until count).map { index ->
            if (index == 2) "c$index=1.6*c$index" else "c$index=c$index"
        }
        return "pan=$layout|" + parts.joinToString("|")
    }

    /** De standaardnaam van een kanaalindeling voor ffmpeg's `pan` (FL FR FC ... in bronvolgorde). */
    private fun layoutName(channels: Int): String? = when (channels) {
        3 -> "2.1"
        4 -> "4.0"
        5 -> "5.0"
        6 -> "5.1"
        7 -> "6.1"
        8 -> "7.1"
        else -> null
    }
}
