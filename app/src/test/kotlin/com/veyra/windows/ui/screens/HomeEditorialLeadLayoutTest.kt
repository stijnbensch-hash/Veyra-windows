package com.veyra.windows.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeEditorialLeadLayoutTest {
    @Test
    fun drieTegelsVullenDeBreedteEnDeHoogte() {
        val metrics = HomeEditorialLeadLayout.metrics(availableWidth = 1180f, itemCount = 3)
        val gap = HomeEditorialLeadLayout.GAP_DP

        // Breedte: grote tegel + tussenruimte + kleine tegel = beschikbare breedte.
        assertEquals(1180f, metrics.largeWidth + gap + metrics.smallWidth, 0.01f)
        // Hoogte: de twee gestapelde kleine tegels plus tussenruimte = de grote tegel.
        assertEquals(metrics.largeHeight, metrics.smallHeight * 2f + gap, 0.01f)
        // Beide tegels houden 16:9.
        assertEquals(metrics.largeWidth * 9f / 16f, metrics.largeHeight, 0.01f)
        assertEquals(metrics.smallWidth * 9f / 16f, metrics.smallHeight, 0.01f)
        assertTrue(metrics.smallWidth >= 72f && metrics.largeWidth >= 120f)
    }

    @Test
    fun tweeTegelsVullenDeHoogteMetEenKleineTegel() {
        val metrics = HomeEditorialLeadLayout.metrics(availableWidth = 300f, itemCount = 2)

        assertEquals(300f, metrics.largeWidth + HomeEditorialLeadLayout.GAP_DP + metrics.smallWidth, 0.01f)
        assertEquals(metrics.largeHeight, metrics.smallHeight, 0.001f)
        assertEquals(metrics.largeWidth * 9f / 16f, metrics.largeHeight, 0.01f)
        // De kleine tegel krijgt de overgebleven ruimte: 34% van de breedte min de tussenruimte.
        assertEquals(300f - HomeEditorialLeadLayout.GAP_DP - (300f - HomeEditorialLeadLayout.GAP_DP) * 0.66f,
            metrics.smallWidth, 0.01f)
    }

    @Test
    fun eenEnkeleTegelGebruiktDeTweeTegelMaten() {
        val twee = HomeEditorialLeadLayout.metrics(availableWidth = 640f, itemCount = 2)
        val een = HomeEditorialLeadLayout.metrics(availableWidth = 640f, itemCount = 1)
        assertEquals(twee, een)
    }

    @Test
    fun hoekenVolgenDeHoogteVanDeTegel() {
        val (groot, klein) = HomeEditorialLeadLayout.cornerRadii(height = 400f)
        assertEquals(18f, groot, 0.001f)
        assertEquals(6f, klein, 0.001f)

        val (kleineGroot, kleineKlein) = HomeEditorialLeadLayout.cornerRadii(height = 100f)
        assertEquals(14f, kleineGroot, 0.001f)
        assertEquals(4.9f, kleineKlein, 0.001f)
    }
}
