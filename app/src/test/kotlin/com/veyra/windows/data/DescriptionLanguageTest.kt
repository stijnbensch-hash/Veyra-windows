package com.veyra.windows.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DescriptionLanguageTest {
    private val nederlands = "Een rechercheur keert terug naar het dorp waar ze opgroeide en ontdekt dat niemand de waarheid vertelt."
    private val engels = "A detective returns to the village where she grew up and finds out that nobody is telling her the truth."

    @Test
    fun `Nederlandse tekst gaat voor de Engelse van de bron`() {
        assertEquals(nederlands, DescriptionLanguage.choose(engels, nederlands, "nl"))
        assertEquals(nederlands, DescriptionLanguage.choose(nederlands, engels, "nl"))
    }

    @Test
    fun `zonder Nederlandse tekst blijft de Engelse staan`() {
        assertEquals(engels, DescriptionLanguage.choose(engels, null, "nl"))
        assertEquals(engels, DescriptionLanguage.choose(engels, "  ", "nl"))
        assertNull(DescriptionLanguage.choose(null, " ", "nl"))
    }

    @Test
    fun `Engelse app en korte tekst blijven ongemoeid`() {
        assertTrue(DescriptionLanguage.isNative(engels, "en"))
        assertTrue(DescriptionLanguage.isNative("The end", "nl"))
        assertTrue(DescriptionLanguage.isNative(nederlands, "nl"))
        assertFalse(DescriptionLanguage.isNative(engels, "nl"))
    }

    @Test
    fun `Nederlandse tekst met Engelse leenwoorden blijft Nederlands`() {
        val text = "De show volgt een hacker die met een laptop en een live stream het systeem van een groot bedrijf kraakt."
        assertTrue(DescriptionLanguage.isNative(text, "nl"))
        assertEquals(text, DescriptionLanguage.choose(text, engels, "nl"))
    }
}
