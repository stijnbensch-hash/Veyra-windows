package com.veyra.windows.data.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeBackdropTest {
    @Test
    fun seedMatchesAppleReduce() {
        // Waarden berekend met Apple's `seed.unicodeScalars.reduce(7) { ($0 &* 31 &+ Int($1.value)) % 1000 }`.
        assertEquals(666, HomeBackdrop.seedRaw("Veyra"))
        assertEquals(382, HomeBackdrop.seedRaw("Nieuws"))
        assertEquals(730, HomeBackdrop.seedRaw("xyz"))
        assertEquals(7, HomeBackdrop.seedRaw(""))
        assertEquals(682, HomeBackdrop.seedRaw("Mijn rij"))
    }

    @Test
    fun hueStaysInTheBlueCyanPurpleRange() {
        assertEquals(0.64652f, HomeBackdrop.hue("Veyra"), 0.00001f)
        assertEquals(0.58404f, HomeBackdrop.hue("Nieuws"), 0.00001f)
        val samples = listOf("", "Veyra", "Nieuws", "Mijn rij", "Nieuw op je zenders", "xyz")
        for (seed in samples) {
            val hue = HomeBackdrop.hue(seed)
            assertTrue("$seed -> $hue", hue >= 0.50f && hue < 0.72f)
            assertEquals(hue + 0.04f, HomeBackdrop.accentHue(seed), 0.00001f)
        }
    }
}
