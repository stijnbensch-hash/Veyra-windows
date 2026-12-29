package com.veyra.windows.data.personal

import java.time.LocalDate
import java.util.Locale

/**
 * "Mijn regio" (Apple: `VeyraHomeRegion` in `Shared/Core/Metadata/VeyraRegionalRule.swift`): het
 * land waaruit nieuwe series en films tussen je aanbevelingen mogen komen. Je eigen keuze gaat
 * vóór de regio van het toestel; alleen een landcode van twee letters gaat over de lijn.
 */
object NowRegion {
    /** De landen die als eigen regio te kiezen zijn, in Apple's volgorde. */
    val choices: List<String> = listOf(
        "BE", "NL", "FR", "DE", "LU", "GB", "IE", "US", "CA", "AU", "ES", "IT", "PT", "AT", "CH",
        "SE", "DK", "NO", "FI", "PL", "TR", "BR", "JP", "KR",
    )

    /** De regio van het toestel, of `null` als die geen bruikbare landcode heeft. */
    fun systemRegion(locale: Locale = Locale.getDefault()): String? {
        val code = locale.country.trim().uppercase(Locale.ROOT)
        return code.takeIf { it.length == 2 && it.all { c -> c.isLetter() } }
    }

    /**
     * Het land dat telt: je eigen keuze als die in [choices] staat, anders de regio van het toestel.
     * `null` als geen van beide bruikbaar is (Apple: `VeyraHomeRegion.country(override:systemRegion:)`).
     */
    fun country(override: String?, systemRegion: String? = systemRegion()): String? {
        val own = override?.trim()?.uppercase(Locale.ROOT)
        if (own != null && own in choices) return own
        val system = systemRegion?.trim()?.uppercase(Locale.ROOT)
        if (system != null && system.length == 2 && system.all { c -> c.isLetter() }) return system
        return null
    }

    /** De landnaam in deze taal (Apple: `Locale.current.localizedString(forRegionCode:)`). */
    fun countryName(code: String, locale: Locale = Locale.getDefault()): String =
        runCatching {
            Locale.Builder().setRegion(code).build().getDisplayCountry(locale)
        }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() && !it.equals(code, ignoreCase = true) } ?: code

    /** "Automatisch (Nederland)" of "Automatisch" als het toestel geen land heeft (Apple: `VeyraRegionOption.title`). */
    fun automaticTitle(systemRegion: String? = systemRegion(), locale: Locale = Locale.getDefault()): String {
        val code = systemRegion?.takeIf { it.length == 2 } ?: return "Automatisch"
        return "Automatisch (${countryName(code, locale)})"
    }
}

/**
 * De regel voor "Meer uit mijn regio" (Apple: `VeyraRegionalRule`):
 * - een regionale titel telt mee als hij nieuw voor je is en goed genoeg;
 * - hij mag 35% van de rij vullen;
 * - hij komt op elke derde plek (de tweede, vijfde, achtste, ...) tussen de gewone titels.
 */
object NowRegionalRule {
    const val SHARE = 0.35
    const val MINIMUM_QUALITY = 6.0
    const val NEW_SERIES_DAYS = 180L

    data class Entry(val id: String, val quality: Double, val seen: Boolean)

    /** De regionale titels die meedoen: nieuw voor je (niet gezien) en goed genoeg, in de volgorde waarin ze binnenkwamen. */
    fun select(regional: List<Entry>): List<String> =
        regional.filter { !it.seen && it.quality >= MINIMUM_QUALITY }.map { it.id }

    /**
     * Weeft regionale titels tussen de gewone: op elke derde plek een regionale, zolang er
     * regionale zijn en hun aandeel niet boven [share] komt. Wat in beide lijsten staat telt één
     * keer, bij de regionale; de rest van de gewone titels blijft in zijn eigen volgorde.
     */
    fun weave(general: List<String>, regional: List<String>, limit: Int, share: Double = SHARE): List<String> {
        if (limit <= 0) return emptyList()
        val seen = HashSet<String>()
        val regionalUnique = regional.filter { seen.add(it) }
        val slots = minOf(regionalUnique.size, kotlin.math.ceil(limit * share).toInt())
        val chosenRegional = regionalUnique.take(slots)
        val taken = chosenRegional.toSet()
        val generalQueue = general.filter { it !in taken }.toMutableList()
        var generalIndex = 0
        var regionalIndex = 0
        val seenGeneral = HashSet<String>()
        val result = ArrayList<String>(limit)

        fun nextGeneral(): String? {
            while (generalIndex < generalQueue.size) {
                val next = generalQueue[generalIndex++]
                if (seenGeneral.add(next)) return next
            }
            return null
        }

        var index = 0
        while (result.size < limit) {
            val regionalTurn = index % 3 == 1
            if (regionalTurn && regionalIndex < chosenRegional.size) {
                result.add(chosenRegional[regionalIndex++])
            } else {
                val next = nextGeneral()
                if (next != null) {
                    result.add(next)
                } else if (regionalIndex < chosenRegional.size) {
                    result.add(chosenRegional[regionalIndex++])
                } else {
                    break
                }
            }
            index += 1
        }
        return result
    }

    /** Is een datum ("yyyy-MM-dd") van de laatste 180 dagen of later (aangekondigd)? */
    fun isNew(releaseDate: String?, today: LocalDate = LocalDate.now()): Boolean {
        val date = parseDate(releaseDate) ?: return false
        return !date.isBefore(today.minusDays(NEW_SERIES_DAYS))
    }

    private fun parseDate(text: String?): LocalDate? = runCatching {
        text?.trim()?.takeIf { it.length >= 10 }?.let { LocalDate.parse(it.take(10)) }
    }.getOrNull()
}
