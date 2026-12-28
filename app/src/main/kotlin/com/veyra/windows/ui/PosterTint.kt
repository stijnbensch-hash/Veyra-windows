package com.veyra.windows.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalTime
import kotlin.math.max
import kotlin.math.min

/**
 * Poster-DNA, port van Apple's `VeyraLogoColor` (`Shared/Components/VeyraLogoColor.swift`):
 * de hoofdkleur uit een kaartafbeelding, zodat kaders en gloed van de kaart de kleur van de titel
 * zelf krijgen in plaats van altijd cyaan-rood. Eerst de opvallendste verzadigde kleur (twaalf
 * tintemmers, gewogen op verzadiging); is het beeld bijna kleurloos, dan het (opgehelderde)
 * gemiddelde. Per adres één keer berekend en onthouden.
 */
object PosterTint {
    private const val NO_TINT = -1

    private val cache = object : LinkedHashMap<String, Int>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?): Boolean = size > 400
    }

    /** Al bekend? `first` zegt of er al een antwoord is (ook "geen duidelijke kleur"), `second` is de kleur. */
    fun known(url: String?): Pair<Boolean, Color?> {
        if (url.isNullOrBlank()) return false to null
        val value = synchronized(cache) { cache[url] } ?: return false to null
        return true to (if (value == NO_TINT) null else Color(value))
    }

    /** Berekent (of haalt uit de cache) de tint van dit beeld. */
    fun compute(url: String, bitmap: ImageBitmap): Color? {
        synchronized(cache) { cache[url] }?.let { return if (it == NO_TINT) null else Color(it) }
        val value = computeRGB(bitmap)
        synchronized(cache) { cache[url] = value ?: NO_TINT }
        return value?.let { Color(it) }
    }

    /** Port van `VeyraLogoColor.tintRGB`: opvallendste kleur, anders het gemiddelde, anders niets. */
    private fun computeRGB(bitmap: ImageBitmap): Int? {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return null
        // `toPixelMap()` is de pixeltoegang die Compose Multiplatform 1.12 op desktop biedt; de buffer
        // bevat ARGB-waarden zoals `Color.toArgb()` (voorheen `readPixels`, dat op desktop ontbreekt).
        val pixels = runCatching { bitmap.toPixelMap().buffer }.getOrNull() ?: return null
        if (pixels.isEmpty()) return null
        return computeVivid(pixels) ?: average(pixels)
    }

    /** `compute`: twaalf tintemmers van 30°, gewicht = verzadiging; alleen dekkende, verzadigde, niet-te-donkere pixels. */
    private fun computeVivid(pixels: IntArray): Int? {
        val weight = DoubleArray(12)
        val sums = Array(12) { DoubleArray(3) }
        val step = max(1, pixels.size / 65_536)
        var i = 0
        while (i < pixels.size) {
            val argb = pixels[i]
            val a = ((argb ushr 24) and 0xFF) / 255.0
            if (a > 0.5) {
                val r = ((argb ushr 16) and 0xFF) / 255.0 / a
                val g = ((argb ushr 8) and 0xFF) / 255.0 / a
                val b = (argb and 0xFF) / 255.0 / a
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val sat = if (maxC == 0.0) 0.0 else (maxC - minC) / maxC
                if (sat > 0.35 && maxC > 0.3) {
                    val d = maxC - minC
                    var hue = when (maxC) {
                        r -> (g - b) / d
                        g -> 2 + (b - r) / d
                        else -> 4 + (r - g) / d
                    }
                    hue = (hue * 60 + 360) % 360
                    val bucket = min(11, (hue / 30).toInt())
                    weight[bucket] += sat
                    sums[bucket][0] += r * sat
                    sums[bucket][1] += g * sat
                    sums[bucket][2] += b * sat
                }
            }
            i += step
        }
        var best = 0
        for (bucket in 1 until 12) if (weight[bucket] > weight[best]) best = bucket
        val n = weight[best]
        if (n <= 1.0) return null
        val r = min(1.0, sums[best][0] / n)
        val g = min(1.0, sums[best][1] / n)
        val b = min(1.0, sums[best][2] / n)
        return rgb(r, g, b)
    }

    /** `average`: gemiddelde van niet-bijna-zwarte pixels, iets helderder en kleuriger voor de gloed op donker beeld. */
    private fun average(pixels: IntArray): Int? {
        var r = 0.0
        var g = 0.0
        var b = 0.0
        var count = 0.0
        val step = max(1, pixels.size / 65_536)
        var i = 0
        while (i < pixels.size) {
            val argb = pixels[i]
            val a = ((argb ushr 24) and 0xFF) / 255.0
            if (a > 0.5) {
                val pr = ((argb ushr 16) and 0xFF) / 255.0 / a
                val pg = ((argb ushr 8) and 0xFF) / 255.0 / a
                val pb = (argb and 0xFF) / 255.0 / a
                if (max(pr, max(pg, pb)) > 0.12) {
                    r += pr
                    g += pg
                    b += pb
                    count += 1
                }
            }
            i += step
        }
        if (count <= 8) return null
        val mr0 = r / count
        val mg0 = g / count
        val mb0 = b / count
        val mean = (mr0 + mg0 + mb0) / 3
        val mr = min(1.0, mean + (mr0 - mean) * 1.6 + 0.12)
        val mg = min(1.0, mean + (mg0 - mean) * 1.6 + 0.12)
        val mb = min(1.0, mean + (mb0 - mean) * 1.6 + 0.12)
        return rgb(mr, mg, mb)
    }

    private fun rgb(r: Double, g: Double, b: Double): Int =
        ((r * 255).toInt() shl 16) or ((g * 255).toInt() shl 8) or (b * 255).toInt()
}

/**
 * De tint van het beeld op [url] als Compose-kleur, of `null` als er nog geen antwoord is of het
 * beeld kleurloos is. Het beeld komt uit dezelfde `ImageStore` die [RemoteImage] al gebruikt, dus
 * dit kost geen extra download; de kleurberekening zelf loopt buiten de hoofdthread.
 */
@Composable
fun rememberPosterTint(url: String?): Color? {
    val initial = remember(url) { PosterTint.known(url) }
    var tint by remember(url) { mutableStateOf<Color?>(if (initial.first) initial.second else null) }
    val bitmap = rememberRemoteBitmap(url)
    LaunchedEffect(url, bitmap) {
        if (bitmap == null || url.isNullOrBlank() || PosterTint.known(url).first) return@LaunchedEffect
        tint = withContext(Dispatchers.Default) { PosterTint.compute(url, bitmap) }
    }
    return tint
}

/**
 * Zachte gloed onderin een kaart in de hoofdkleur van het beeld (Apple: `VeyraPosterTintGlow`):
 * transparant vanaf het midden naar de tint onderaan, 's avonds en 's nachts iets sterker.
 * Zonder tint niets.
 */
@Composable
fun PosterTintGlow(tint: Color?, modifier: Modifier = Modifier) {
    if (tint == null) return
    val hour = remember { LocalTime.now().hour }
    val hourFactor = when (hour) {
        in 21..23, in 0..5 -> 1.2f
        in 6..8, in 17..20 -> 1.05f
        else -> 0.9f
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                Modifier.background(
                    Brush.verticalGradient(
                        0.5f to Color.Transparent,
                        1f to tint.copy(alpha = 0.38f * hourFactor),
                    ),
                ),
            ),
    )
}
