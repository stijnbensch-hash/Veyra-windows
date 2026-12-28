package com.veyra.windows.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.theme.VeyraBrandFonts
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * De duur van de opstartanimatie, gelijk aan Apple's `VeyraLaunchMetrics` (iOS, tvOS en macOS):
 * het merk, VEYRA en de slogan komen na elkaar in beeld en het geheel blijft minimaal 2,6 seconden
 * staan voordat het uitfadet, ook als Home al klaar is. Duurt het laden langer, dan wacht de
 * animatie tot Home klaar is met een uiterste grens van 6 seconden; daarna toont Home zijn eigen
 * laadtoestand.
 */
object VeyraLaunchMetrics {
    const val MARK_REVEAL_SECONDS = 0.8f
    const val MARK_HOLD_SECONDS = 0.9f
    const val NAME_REVEAL_SECONDS = 0.5f
    const val NAME_HOLD_SECONDS = 0.5f
    const val SUBTITLE_REVEAL_SECONDS = 0.45f
    const val SUBTITLE_HOLD_SECONDS = 0.45f
    const val BREATHE_HOLD_SECONDS = 0.3f
    const val FADE_OUT_SECONDS = 0.45f

    /** De animatie blijft minimaal zo lang in beeld voordat hij uitfadet (vaste regel voor alle platformen). */
    const val MINIMUM_VISIBLE_SECONDS =
        MARK_HOLD_SECONDS + NAME_HOLD_SECONDS + SUBTITLE_HOLD_SECONDS + BREATHE_HOLD_SECONDS + FADE_OUT_SECONDS

    /** De stilte voor het uitfaden; bij "beweging verminderen" staat het merk deze tijd stil. */
    const val REDUCE_MOTION_HOLD_SECONDS = MINIMUM_VISIBLE_SECONDS - FADE_OUT_SECONDS

    /** Hoe lang de animatie hooguit op een geladen Home wacht voordat hij toch uitfadet. */
    const val HOME_DEADLINE_SECONDS = 6.0f

    /** Of de animatie nog op Home moet wachten: niet klaar en de uiterste grens nog niet bereikt. */
    fun waitsForHome(homeReady: Boolean, elapsedSeconds: Float): Boolean =
        !homeReady && elapsedSeconds < HOME_DEADLINE_SECONDS
}

private val LaunchesMarkEasing = CubicBezierEasing(0.3f, 0.0f, 0.2f, 1.0f)
private val LaunchEaseOut = CubicBezierEasing(0.0f, 0.0f, 0.58f, 1.0f)
private val LaunchEaseInOut = CubicBezierEasing(0.42f, 0.0f, 0.58f, 1.0f)

/**
 * Het volledige opstartscherm over de app heen (Apple: `LaunchAnimationView`). De app laadt
 * eronder al door; deze laag vangt zolang hij zichtbaar is muisklikken af, zodat niets onder de
 * animatie per ongeluk wordt aangeklikt.
 */
@Composable
fun LaunchAnimation(
    isHomeReady: Boolean = true,
    reduceMotion: Boolean = false,
    onFinished: () -> Unit = {},
) {
    val homeReady by rememberUpdatedState(isHomeReady)
    val markOpacity = remember { Animatable(0f) }
    val markScale = remember { Animatable(0.94f) }
    val nameOpacity = remember { Animatable(0f) }
    val subtitleOpacity = remember { Animatable(0f) }
    val overlayOpacity = remember { Animatable(1f) }
    val exitScale = remember { Animatable(1f) }
    val breathe = remember { Animatable(1f) }
    var breathing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val started = System.currentTimeMillis()
        var breatheJob: kotlinx.coroutines.Job? = null
        if (reduceMotion) {
            markOpacity.snapTo(1f)
            markScale.snapTo(1f)
            nameOpacity.snapTo(1f)
            subtitleOpacity.snapTo(1f)
            delay((VeyraLaunchMetrics.REDUCE_MOTION_HOLD_SECONDS * 1000).toLong())
        } else {
            // Zoals Apple's `LaunchAnimationView.runSequence`: de reveal-animaties lopen naast
            // de wachttijd en niet erachter, zodat de volgorde exact dezelfde 2,6 seconden duurt.
            launch {
                markOpacity.animateTo(
                    1f,
                    tween((VeyraLaunchMetrics.MARK_REVEAL_SECONDS * 1000).toInt(), easing = LaunchesMarkEasing),
                )
            }
            launch {
                markScale.animateTo(
                    1f,
                    tween((VeyraLaunchMetrics.MARK_REVEAL_SECONDS * 1000).toInt(), easing = LaunchesMarkEasing),
                )
            }
            delay((VeyraLaunchMetrics.MARK_HOLD_SECONDS * 1000).toLong())
            launch {
                nameOpacity.animateTo(
                    1f,
                    tween((VeyraLaunchMetrics.NAME_REVEAL_SECONDS * 1000).toInt(), easing = LaunchEaseOut),
                )
            }
            delay((VeyraLaunchMetrics.NAME_HOLD_SECONDS * 1000).toLong())
            launch {
                subtitleOpacity.animateTo(
                    1f,
                    tween((VeyraLaunchMetrics.SUBTITLE_REVEAL_SECONDS * 1000).toInt(), easing = LaunchEaseOut),
                )
            }
            delay((VeyraLaunchMetrics.SUBTITLE_HOLD_SECONDS * 1000).toLong())
            breathing = true
            breatheJob = launch {
                while (true) {
                    breathe.animateTo(1.03f, tween(durationMillis = 1500, easing = LaunchEaseInOut))
                    breathe.animateTo(1f, tween(durationMillis = 1500, easing = LaunchEaseInOut))
                }
            }
            delay((VeyraLaunchMetrics.BREATHE_HOLD_SECONDS * 1000).toLong())
        }
        while (VeyraLaunchMetrics.waitsForHome(homeReady, (System.currentTimeMillis() - started) / 1000f)) {
            delay(50L)
        }
        val fadeMillis = (VeyraLaunchMetrics.FADE_OUT_SECONDS * 1000).toInt()
        coroutineScope {
            launch { overlayOpacity.animateTo(0f, tween(fadeMillis, easing = LaunchEaseInOut)) }
            launch { exitScale.animateTo(1.04f, tween(fadeMillis, easing = LaunchEaseInOut)) }
        }
        breatheJob?.cancel()
        onFinished()
    }

    val markScaleValue = markScale.value * exitScale.value * (if (breathing) breathe.value else 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayOpacity.value }
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(red = 0.025f, green = 0.045f, blue = 0.075f),
                        Color(red = 0.045f, green = 0.075f, blue = 0.115f),
                        Color(red = 0.012f, green = 0.025f, blue = 0.045f),
                    ),
                ),
            )
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { change -> change.consume() }
                    }
                }
            }
            .semantics { contentDescription = "Veyra wordt gestart" },
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            val wide = maxWidth > maxHeight
            val markWidth = if (wide) minOf(maxWidth.value * 0.27f, 500f).dp else minOf(maxWidth.value * 0.58f, 270f).dp
            val nameSize = if (wide) {
                minOf(maxWidth.value * 0.045f, 76f).sp
            } else {
                minOf(maxWidth.value * 0.11f, 48f).sp
            }
            val nameTracking = if (wide) 22.sp else 12.sp
            val subtitleSize = if (wide) 15.sp else 11.sp
            val subtitleTracking = if (wide) 5.sp else 3.sp
            val nameGlow = if (wide) 26.dp else 16.dp
            val subtitleGlow = if (wide) 10.dp else 7.dp
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (wide) 20.dp else 15.dp),
                modifier = Modifier.offset(y = if (wide) (-12).dp else (-20).dp),
            ) {
                Image(
                    painter = painterResource("branding/LaunchBrandmark.png"),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(markWidth, markWidth * 0.9f)
                        .graphicsLayer {
                            alpha = markOpacity.value
                            scaleX = markScaleValue
                            scaleY = markScaleValue
                        },
                )
                GlowText(
                    text = "VEYRA",
                    fontFamily = VeyraBrandFonts.display,
                    fontSize = nameSize,
                    letterSpacing = nameTracking,
                    colors = listOf(
                        Color.White,
                        Color(red = 0.84f, green = 0.86f, blue = 0.90f),
                        Color(red = 0.62f, green = 0.71f, blue = 0.80f),
                        Color(red = 0.39f, green = 0.72f, blue = 1.0f),
                    ),
                    glow = nameGlow,
                    modifier = Modifier.graphicsLayer { alpha = nameOpacity.value },
                )
                GlowText(
                    text = "ALL YOUR MEDIA. ONE PLACE.",
                    fontFamily = VeyraBrandFonts.tagline,
                    fontSize = subtitleSize,
                    letterSpacing = subtitleTracking,
                    colors = listOf(
                        Color.White,
                        Color(red = 0.73f, green = 0.85f, blue = 0.96f),
                    ),
                    glow = subtitleGlow,
                    modifier = Modifier.graphicsLayer { alpha = subtitleOpacity.value },
                )
            }
        }
    }
}

/** Zilveren tekst met blauwe gloed, zoals het woordmerk in het logo (Apple's `glowText`). */
@Composable
private fun GlowText(
    text: String,
    fontFamily: FontFamily,
    fontSize: TextUnit,
    letterSpacing: TextUnit,
    colors: List<Color>,
    glow: Dp,
    modifier: Modifier = Modifier,
) {
    val cyan = Color(red = 0.17f, green = 0.66f, blue = 1.0f)
    val glowPx = with(LocalDensity.current) { glow.toPx() }
    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        // Apple's eerste laag: onscherp cyaan, `blur(radius: glow / 2)`.
        Text(
            text = text,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = fontSize,
                letterSpacing = letterSpacing,
                color = cyan,
            ),
            modifier = Modifier.blur(glow / 2f, BlurredEdgeTreatment.Unbounded),
        )
        Text(
            text = text,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = fontSize,
                letterSpacing = letterSpacing,
                color = cyan.copy(alpha = 0.9f),
                shadow = Shadow(color = cyan, offset = Offset.Zero, blurRadius = glowPx),
            ),
        )
        Text(
            text = text,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = fontSize,
                letterSpacing = letterSpacing,
                brush = Brush.verticalGradient(colors),
                shadow = Shadow(color = cyan.copy(alpha = 0.9f), offset = Offset.Zero, blurRadius = glowPx / 3f),
            ),
        )
    }
}
