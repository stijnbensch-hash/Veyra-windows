package com.veyra.windows.data.settings

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettingsSearchTest {
    @Test
    fun legeOfOnbekendeZoekopdrachtGeeftGeenTreffers() {
        assertTrue(SettingsSearch.results("").isEmpty())
        assertTrue(SettingsSearch.results("   ").isEmpty())
        assertTrue(SettingsSearch.results("xyzq").isEmpty())
    }

    @Test
    fun pincodeOpentDePrivePagina() {
        val pages = SettingsSearch.results("pincode").map { it.page }.distinct()
        assertEquals(listOf(SettingsPage.Privacy), pages)
        val unlock = SettingsSearch.results("ontgrendelen").map { it.page }.distinct()
        assertTrue(SettingsPage.Privacy in unlock)
    }

    @Test
    fun zoekenNegeertHoofdlettersEnAccenten() {
        assertEquals(
            SettingsSearch.results("ondertitels").map { it.page }.distinct(),
            SettingsSearch.results("ONDERTITELS").map { it.page }.distinct(),
        )
        assertTrue(SettingsPage.Privacy in SettingsSearch.results("privé").map { it.page })
        assertTrue(SettingsPage.Privacy in SettingsSearch.results("prive").map { it.page })
    }

    @Test
    fun alleWoordenMoetenVoorkomen() {
        val result = SettingsSearch.results("tekstgrootte algemeen")
        assertEquals(listOf(SettingsPage.General), result.map { it.page }.distinct())
        assertTrue(SettingsSearch.results("tekstgrootte prive").isEmpty())
    }

    @Test
    fun elkePaginaHeeftTrefwoordenEnEenEigenNaam() {
        val pages = SettingsPage.entries
        for (page in pages) {
            assertTrue(SettingsSearch.all().any { it.page == page && it.title == page.title }, "Pagina ${page.name} ontbreekt")
            assertTrue(SettingsSearch.results(page.title).any { it.page == page }, "Pagina ${page.name} vindt zichzelf niet")
        }
        assertEquals(pages.toSet(), SettingsSearch.all().map { it.page }.toSet())
    }

    @Test
    fun meldingenEnSneltoetsenZijnVindbaar() {
        // "Meldingen" staat bij Algemeen; "Sportmeldingen" hoort bij Home (Apple's VeyraSettingsSearch).
        assertEquals(listOf(SettingsPage.Home, SettingsPage.General), SettingsSearch.results("meldingen").map { it.page }.distinct())
        assertTrue(SettingsPage.Shortcuts in SettingsSearch.results("sneltoetsen").map { it.page })
    }
}
