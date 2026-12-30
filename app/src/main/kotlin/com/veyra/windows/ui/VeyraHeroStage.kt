package com.veyra.windows.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.veyra.windows.data.ImageStore
import com.veyra.windows.data.VeyraImageSize
import com.veyra.windows.data.home.HeroCurtainStage
import com.veyra.windows.data.home.shadeOpacity

/** Wat de vaste achtergrond van Home toont en hoe ver de pagina gescrold is (Apple: `VeyraHeroStageStore`). */
@Stable
class VeyraHeroStageState(private val list: LazyListState) {
    var url by mutableStateOf<String?>(null)
    var curtain by mutableStateOf(HeroCurtainStage.Picture)

    /** Hoeveel hero's de pagina naar boven is; de hero is altijd het eerste item van de lijst. */
    private fun scrolled(heroPx: Float): Float = when {
        list.firstVisibleItemIndex > 0 -> 1f
        heroPx <= 0f -> 0f
        else -> (list.firstVisibleItemScrollOffset / heroPx).coerceIn(0f, 1f)
    }

    /** Hoe donker het beeld door het scrollen is, 0 tot 0,86. */
    fun dim(heroPx: Float): Float = scrolled(heroPx) * 0.86f

    /** De tekst is weg voor de pagina een halve hero verder is. */
    fun textOpacity(heroPx: Float): Float = 1f - (scrolled(heroPx) / 0.45f).coerceAtMost(1f)
}

/**
 * Het beeld achter de pagina (Apple: `VeyraHeroStage` in `VeyraHeroCinema.swift`): het vult de breedte,
 * beweegt niet mee en dooft uit terwijl de pagina eroverheen schuift. Geen vignet, gloed of kleurlaag: alleen
 * een zachte vlek achter de tekst en een overgang naar zwart vlak boven de rijen.
 */
@Composable
fun VeyraHeroStage(state: VeyraHeroStageState, heroHeight: Dp, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black)) {
        val density = LocalDensity.current
        val pictureHeight = maxHeight * 0.94f
        val pixels = with(density) { VeyraImageSize.pixels(maxOf(maxWidth, pictureHeight).toPx(), limit = 3840) }
        var shown by remember { mutableStateOf<ImageBitmap?>(null) }
        // Eerst laden, dan pas wisselen: zo vloeit er altijd een klaar beeld over in een klaar beeld.
        LaunchedEffect(state.url, pixels) {
            shown = VeyraImageSize.best(state.url, pixels)?.let { ImageStore.load(it) }
        }
        val pool by animateFloatAsState(state.curtain.shadeOpacity, tween(600), label = "hero-pool")
        val bottom = (heroHeight / pictureHeight).coerceIn(0.4f, 0.95f)
        Box(Modifier.fillMaxWidth().height(pictureHeight).clipToBounds()) {
            Crossfade(targetState = shown, animationSpec = tween(1600), label = "hero-beeld") { bitmap ->
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        alignment = Alignment.TopCenter,
                        contentScale = ContentScale.Crop,
                    )
                }
            }
            Box(
                Modifier.fillMaxSize().drawBehind {
                    val start = bottom * 0.70f
                    drawRect(
                        Brush.verticalGradient(
                            *Array(15) { step ->
                                val x = step / 14f
                                val eased = x * x * x * (x * (6f * x - 15f) + 10f)
                                (start + (1f - start) * x) to Color.Black.copy(alpha = eased.coerceIn(0f, 1f))
                            },
                            startY = 0f,
                            endY = size.height,
                        ),
                    )
                },
            )
            // De vlek is een ellips van 1,4 × 1,16 van het beeld, met het midden op de linkerrand.
            Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = pool }.drawBehind {
                    val radius = size.width * 0.70f
                    if (radius <= 0f) return@drawBehind
                    withTransform({
                        translate(left = 0f, top = size.height * bottom * 0.80f)
                        scale(scaleX = 1f, scaleY = size.height * 0.58f / radius, pivot = Offset.Zero)
                    }) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                *Array(13) { step ->
                                    val x = step / 12f
                                    x to Color.Black.copy(alpha = 0.78f * (1f - x * x * (3f - 2f * x)))
                                },
                                center = Offset.Zero,
                                radius = radius,
                            ),
                            radius = radius,
                            center = Offset.Zero,
                        )
                    }
                },
            )
        }
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = state.dim(heroHeight.toPx())) })
    }
}
