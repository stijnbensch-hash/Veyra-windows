package com.veyra.windows.data.personal

import com.veyra.windows.data.playback.PlaybackLanguages
import java.util.Locale

/**
 * Waar je smaak vandaan komt, niet alleen wát je kijkt (Apple: `VeyraTasteRegions`). Leidt uit de
 * taalverdeling per genre de dominante regio af, zonder netwerk: Engels en Nederlands leveren geen
 * regio op (die titels staan toch al bovenaan), Scandinavische talen tellen samen als één regio.
 */
object TasteRegions {
    private val nordicLanguages = setOf("sv", "da", "no", "fi", "is")
    val nordicCountries = listOf("SE", "DK", "NO", "FI", "IS")
    private val broadLanguages = setOf("en", "nl")

    private val countriesByLanguage: Map<String, List<String>> = mapOf(
        "ja" to listOf("JP"),
        "ko" to listOf("KR"),
        "zh" to listOf("CN", "TW", "HK"),
        "hi" to listOf("IN"),
        "ru" to listOf("RU"),
        "tr" to listOf("TR"),
        "pl" to listOf("PL"),
        "fr" to listOf("FR", "BE"),
        "de" to listOf("DE", "AT"),
        "es" to listOf("ES", "MX", "AR"),
        "it" to listOf("IT"),
        "pt" to listOf("PT", "BR"),
        "nl" to listOf("NL", "BE"),
        "en" to listOf("US", "GB"),
        "ar" to listOf("EG", "SA", "AE", "MA"),
        "fa" to listOf("IR"),
        "th" to listOf("TH"),
        "id" to listOf("ID"),
        "he" to listOf("IL"),
        "cs" to listOf("CZ"),
        "hu" to listOf("HU"),
        "ro" to listOf("RO"),
        "el" to listOf("GR"),
    )

    /** Dezelfde taalnormalisatie als Apple's `VeyraLanguageCode.normalized` (drieletterig naar tweeletterig). */
    fun normalizedLanguage(raw: String?): String? {
        val code = PlaybackLanguages.normalizedLanguage(raw) ?: return null
        return code.trim().lowercase(Locale.ROOT).takeIf { it.isNotEmpty() }
    }

    /** De landen die bij één taal horen; Scandinavische talen geven samen de Scandinavische landen. */
    fun countriesForLanguage(code: String): List<String> {
        val normalized = normalizedLanguage(code) ?: return emptyList()
        if (normalized in nordicLanguages) return nordicCountries
        return countriesByLanguage[normalized].orEmpty()
    }

    /**
     * De dominante regio in een taalverdeling (Apple: `VeyraTasteRegions.originCountries`). Eén taal
     * moet de helft van het genre zijn, maar de Scandinavische groep telt al bij 35% — en alleen als
     * die groep ook echt de grootste is. Geen duidelijke taal: leeg, dan is een landfilter gokken.
     */
    fun originCountries(
        languages: Map<String, Double>,
        minimumShare: Double = 0.35,
        singleLanguageShare: Double = 0.5,
    ): List<String> {
        val relevant = languages.filter { it.value > 0.0 }
        val total = relevant.values.sum()
        if (total <= 0.0) return emptyList()

        val byLanguage = LinkedHashMap<String, Double>()
        for ((language, weight) in relevant) {
            val code = normalizedLanguage(language) ?: continue
            byLanguage[code] = (byLanguage[code] ?: 0.0) + weight
        }
        val top = byLanguage.maxByOrNull { it.value } ?: return emptyList()

        val nordicWeight = byLanguage.filterKeys { it in nordicLanguages }.values.sum()
        val largestOther = byLanguage.filterKeys { it !in nordicLanguages }.values.maxOrNull() ?: 0.0
        if (nordicWeight / total >= minimumShare && nordicWeight >= largestOther) {
            return nordicCountries
        }
        if (top.value / total < singleLanguageShare) return emptyList()
        if (top.key in broadLanguages) return emptyList()
        return countriesForLanguage(top.key)
    }
}
