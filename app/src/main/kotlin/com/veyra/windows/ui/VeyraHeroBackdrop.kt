package com.veyra.windows.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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

/** Apple's `heroOverflowShare`: the hero artwork extends 45% of the hero height below it. */
private const val HOME_HERO_OVERFLOW_SHARE = 0.45f

/**
 * Apple's `plainTextOnImageSlide` picture on the Now-page (Shared/Bento/VeyraHeroSpotlightView.swift):
 * the artwork hangs in a frame of the hero size with the image larger than that frame, aligned to the
 * top, so the surplus runs underneath the first rows and fades to nothing through the overflow mask.
 * The sides hang slightly outside the screen and fade over that overhang, so the image reaches the
 * screen edge without a band of page colour along it.
 */
@Composable
fun VeyraHomeHeroBackdrop(
    url: String?,
    contentDescription: String?,
    heroHeight: Dp,
    /** Sterkte van de tekstscrims: 1 open, 0,5 in rust, 0 bij alleen beeld (Apple's `poolOpacity`). */
    shadeOpacity: Float = 1f,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        val width = maxWidth
        val overflow = heroHeight * HOME_HERO_OVERFLOW_SHARE
        val totalHeight = heroHeight + overflow
        val heroBottom = (heroHeight.value / totalHeight.value).coerceIn(0.01f, 1f)
        val overhang = maxOf(28.dp, width * 0.05f)
        val sideStop = ((overhang.value * 1.6f) / (width.value + overhang.value * 2f)).coerceIn(0f, 0.45f)
        val fadeStart = heroBottom * 0.74f
        val fadeMid = heroBottom + (1f - heroBottom) * 0.55f
        val scrimEnd = (heroBottom + (1f - heroBottom) * 0.82f).coerceAtMost(1f)
        // Apple's `cinemaGlow` (VeyraHeroSpotlightView.swift): de hoofdkleur van het beeld als
        // zachte gloed onderin de hero, plus een diepere variant aan de andere onderhoek. Zonder
        // tint of analyse valt Apple terug op het midden onderaan.
        val tint = rememberPosterTint(url)

        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = -overhang)
                .requiredWidth(width + overhang * 2)
                .requiredHeight(totalHeight)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // heroOverflowMask: stays nearly solid until far below the hero, then fades out
                    // between the rows.
                    drawRect(
                        brush = Brush.verticalGradient(
                            *arrayOf(
                                0f to Color.Black,
                                fadeStart to Color.Black,
                                heroBottom to Color.Black.copy(alpha = 0.90f),
                                fadeMid to Color.Black.copy(alpha = 0.36f),
                                1f to Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                    // heroSideMask: the fades sit mostly outside the screen, over the overhang.
                    drawRect(
                        brush = Brush.horizontalGradient(
                            *arrayOf(
                                0f to Color.Transparent,
                                sideStop to Color.Black,
                                (1f - sideStop) to Color.Black,
                                1f to Color.Transparent,
                            ),
                            startX = 0f,
                            endX = size.width,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            RemoteImage(
                url = url,
                contentDescription = contentDescription,
                // Apple's `heroImage(...).veyraCinematicHero().veyraHeroBackdropBlend()`: het vignet
                // ligt op het beeld en de blend (verdonkering + masker) daar weer omheen.
                modifier = Modifier
                    .fillMaxSize()
                    .veyraHeroBackdropBlend()
                    .veyraCinematicHeroVignette(),
                contentScale = ContentScale.Crop,
            )
            if (tint != null) {
                val deep = Color(
                    red = (tint.red * 0.75f + 0.02f).coerceIn(0f, 1f),
                    green = (tint.green * 0.75f + 0.02f).coerceIn(0f, 1f),
                    blue = (tint.blue * 0.75f + 0.03f).coerceIn(0f, 1f),
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = shadeOpacity }
                        .drawBehind {
                            val heroPx = size.height * heroBottom
                            val longest = maxOf(size.width, heroPx)
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(tint.copy(alpha = 0.26f), Color.Transparent),
                                    center = Offset(size.width / 2f, heroPx * 0.94f),
                                    radius = longest * 0.70f,
                                ),
                            )
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(deep.copy(alpha = 0.18f), Color.Transparent),
                                    center = Offset(size.width / 2f, heroPx * 1.02f),
                                    radius = longest * 0.55f,
                                ),
                            )
                        },
                )
            }
            // heroTextScrim, vertical part: one soft transition low in the image for the text.
            Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = shadeOpacity }.drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            *arrayOf(
                                0f to Color.Transparent,
                                (heroBottom * 0.36f) to Color.Black.copy(alpha = 0.06f),
                                (heroBottom * 0.78f) to Color.Black.copy(alpha = 0.26f),
                                heroBottom to Color.Black.copy(alpha = 0.44f),
                                scrimEnd to Color.Black.copy(alpha = 0.16f),
                                1f to Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height,
                        ),
                    )
                },
            )
            // heroTextScrim, leading part: only present low in the image, so the sky above the title
            // is untouched.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        alpha = shadeOpacity
                    }
                    .drawBehind {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                *arrayOf(
                                    0f to Color.Black.copy(alpha = 0.34f),
                                    0.34f to Color.Black.copy(alpha = 0.16f),
                                    0.58f to Color.Black.copy(alpha = 0.05f),
                                    0.78f to Color.Transparent,
                                ),
                                startX = 0f,
                                endX = size.width,
                            ),
                        )
                        drawRect(
                            brush = Brush.verticalGradient(
                                *arrayOf(
                                    0f to Color.Transparent,
                                    (heroBottom * 0.42f) to Color.Black,
                                    heroBottom to Color.Black,
                                    scrimEnd to Color.Transparent,
                                ),
                                startY = 0f,
                                endY = size.height,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            )
        }
    }
}
