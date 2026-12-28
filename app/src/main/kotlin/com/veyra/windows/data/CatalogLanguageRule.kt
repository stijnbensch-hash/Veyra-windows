package com.veyra.windows.data

/**
 * De taalfilter voor automatisch samengestelde cataloguslijsten (Apple:
 * `TMDBCatalogLanguageFilter`): standaard alleen titels met Nederlandse of Engelse
 * oorspronkelijke taal, of alle talen. Zoeken en eigen lijsten blijven altijd volledig.
 */
object CatalogLanguageRule {
    fun allows(originalLanguage: String?, filter: CatalogLanguageFilter): Boolean {
        if (filter != CatalogLanguageFilter.DutchEnglish) return true
        val language = originalLanguage?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return true
        return language == "nl" || language == "en"
    }
}
