package com.veyra.windows.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Apple's `veyraCinematicHero()` (Shared/Components/VeyraBackdrop.swift): het vignet van een
 * heldenbeeld — de hoeken en de bovenrand iets dieper, zodat het oog naar het midden trekt. Bewust
 * geen gradering: de kleuren van het artwork blijven precies zoals het bestand ze heeft. Een
 * radial gradient (straal 0.12 → 0.78 van de langste zijde, zwart 0.34 op de rand) en een
 * lineaire bovenrand (zwart 0.30 bovenaan, uitgelopen over de bovenste 22 procent).
 */
fun Modifier.veyraCinematicHeroVignette(): Modifier = drawWithContent {
    drawContent()
    val radius = maxOf(size.width, size.height)
    // Apple's radial stops: clear op startRadius 0.12R, clear tot het midden (0.45R), zwart 0.34
    // op endRadius 0.78R. Compose rekent de stoppositie vanaf 0 tot de eindstraal.
    drawRect(
        brush = Brush.radialGradient(
            0f to Color.Transparent,
            (0.45f / 0.78f) to Color.Transparent,
            1f to Color.Black.copy(alpha = 0.34f),
            center = Offset(size.width / 2f, size.height / 2f),
            radius = radius * 0.78f,
        ),
    )
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.30f),
            1f to Color.Transparent,
            startY = 0f,
            endY = size.height * 0.22f,
        ),
    )
}

/**
 * Apple's `veyraHeroBackdropBlend()` (Shared/Components/VeyraBackdrop.swift): the backdrop darkens
 * towards the bottom and fades out through a five-stop mask, so the page content underneath flows
 * straight through the image instead of ending on a hard edge.
 */
fun Modifier.veyraHeroBackdropBlend(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.verticalGradient(
                *arrayOf(
                    0f to Color.Transparent,
                    0.35f to Color.Transparent,
                    0.65f to Color.Black.copy(alpha = 0.35f),
                    1f to Color.Black.copy(alpha = 0.65f),
                ),
                startY = 0f,
                endY = size.height,
            ),
        )
        drawRect(
            brush = Brush.verticalGradient(
                *arrayOf(
                    0f to Color.Black,
                    0.55f to Color.Black,
                    0.70f to Color.Black.copy(alpha = 0.85f),
                    0.90f to Color.Black.copy(alpha = 0.30f),
                    1f to Color.Transparent,
                ),
                startY = 0f,
                endY = size.height,
            ),
            blendMode = BlendMode.DstIn,
        )
    }
