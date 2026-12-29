package com.veyra.windows.data

import java.util.Locale

/**
 * Taalkeuze voor omschrijvingen (Apple: `VeyraDescriptionFallback`, commit `2b78692b`, W1479).
 *
 * Trakt, een mediaserver en een IPTV-lijst brengen meestal Engelse tekst mee. Die won overal van de
 * Nederlandse tekst van TMDB omdat het veld niet leeg was. De regel is dezelfde als op Apple: eerst
 * de meegebrachte tekst als hij in de taal van de app is, dan de opgezochte tekst, en is er nergens
 * iets in de eigen taal dan blijft staan wat er stond. Korte teksten (onder 40 tekens) zeggen te
 * weinig en gelden als eigen taal.
 */
object DescriptionLanguage {
    private val cleanedText = Regex("\\s+")

    private val dutchWords = setOf(
        "de", "het", "een", "van", "en", "is", "dat", "zich", "hij", "zij", "ze", "ik", "je", "jij",
        "niet", "met", "voor", "op", "aan", "te", "om", "als", "door", "wordt", "worden", "heeft",
        "hebben", "zijn", "waren", "werd", "naar", "bij", "ook", "nog", "wel", "geen", "kan", "kunnen",
        "moet", "moeten", "zonder", "tussen", "tegen", "onder", "sinds", "tijdens", "terwijl", "maar",
        "toen", "dan", "deze", "dit", "hun", "haar", "onze", "mijn", "jouw", "elkaar", "iets", "iemand",
        "niets", "niemand", "waar", "waarom", "hoe", "wie", "wat", "wanneer", "altijd", "nooit", "vaak", "soms",
        "weer", "terug", "nieuw", "nieuwe", "keert", "ontdekt", "probeert", "gaat", "komt", "blijkt", "blijven",
        "maakt", "vindt", "vertelt", "niemand", "weet", "wil", "zien", "na", "omdat", "toch", "eens", "heel",
    )

    // Woorden die in beide talen even gewoon zijn ("in", "of", "was", "over", "als", "aan") tellen
    // bewust nergens mee: ze zeggen niets over de taal van de tekst.
    private val englishWords = setOf(
        "the", "a", "an", "and", "is", "are", "were", "to", "on", "at", "for", "with", "from", "by", "as",
        "that", "this", "these", "those", "it", "its", "he", "she", "they", "you", "his", "her", "their",
        "our", "them", "him", "who", "which", "what", "when", "where", "why", "how", "but", "not", "or", "if",
        "then", "than", "there", "here", "into", "after", "before", "between", "under", "about", "against",
        "while", "during", "without", "has", "have", "had", "will", "would", "can", "could", "should", "does",
        "did", "do", "be", "been", "being", "finds", "out", "tells", "telling", "truth", "find", "tries",
        "must", "goes", "comes", "appears", "new", "back", "again", "up", "down", "off", "through", "because",
        "so", "also", "still", "never", "always", "often", "something", "someone", "nobody", "nothing",
        "everything", "everyone", "one", "two", "returns", "village", "grown",
    )

    private val wordPattern = Regex("[\\p{L}']+")

    fun cleaned(text: String?): String? = text?.trim()?.replace(cleanedText, " ")?.takeIf { it.isNotEmpty() }

    /** Of deze tekst in de taal van de app is en niet in het Engels. */
    fun isNative(text: String, language: String = "nl"): Boolean {
        val own = language.substringBefore('-').lowercase(Locale.ROOT)
        if (own == "en") return true
        val value = cleaned(text) ?: return true
        if (value.length < 40) return true
        val words = wordPattern.findAll(value.lowercase(Locale.ROOT)).map { it.value }.toList()
        val english = words.count { it in englishWords }
        val dutch = words.count { it in dutchWords }
        // Alleen een duidelijke Engelse meerderheid (vanaf twee Engelse woorden) wijkt; bij twijfel
        // houden we de tekst, net als Apple's herkenner die een korte tekst als eigen taal ziet.
        return !(english >= 2 && english > dutch)
    }

    /** De tekst die een titel van elders meebracht, alleen als hij in de taal van de app is. */
    fun native(text: String?, language: String = "nl"): String? =
        cleaned(text)?.takeIf { isNative(it, language) }

    /** Eerst de meegebrachte tekst in de eigen taal, dan wat er is opgezocht; anders de oorspronkelijke. */
    fun choose(current: String?, found: String?, language: String = "nl"): String? =
        native(current, language) ?: cleaned(found) ?: cleaned(current)
}
