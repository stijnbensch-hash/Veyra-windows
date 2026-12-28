package com.veyra.windows.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogLanguageRuleTest {
    @Test
    fun dutchEnglishAllowsDutchEnglishAndUnknown() {
        assertTrue(CatalogLanguageRule.allows("nl", CatalogLanguageFilter.DutchEnglish))
        assertTrue(CatalogLanguageRule.allows("en", CatalogLanguageFilter.DutchEnglish))
        assertTrue(CatalogLanguageRule.allows("EN", CatalogLanguageFilter.DutchEnglish))
        assertTrue(CatalogLanguageRule.allows(null, CatalogLanguageFilter.DutchEnglish))
        assertTrue(CatalogLanguageRule.allows("", CatalogLanguageFilter.DutchEnglish))
    }

    @Test
    fun dutchEnglishHidesOtherLanguages() {
        assertFalse(CatalogLanguageRule.allows("ja", CatalogLanguageFilter.DutchEnglish))
        assertFalse(CatalogLanguageRule.allows("fr", CatalogLanguageFilter.DutchEnglish))
        assertFalse(CatalogLanguageRule.allows("ko", CatalogLanguageFilter.DutchEnglish))
    }

    @Test
    fun allLanguagesAllowsEverything() {
        assertTrue(CatalogLanguageRule.allows("ja", CatalogLanguageFilter.All))
        assertTrue(CatalogLanguageRule.allows("nl", CatalogLanguageFilter.All))
        assertTrue(CatalogLanguageRule.allows(null, CatalogLanguageFilter.All))
    }
}
