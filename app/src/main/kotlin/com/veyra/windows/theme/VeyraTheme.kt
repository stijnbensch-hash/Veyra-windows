package com.veyra.windows.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.LocalContentColor
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Typography
import androidx.compose.material.darkColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalTime

/**
 * De kleuren van de Apple-app (Shared/Theme/VeyraColors.swift). Eén op één overgenomen zodat een scherm
 * op Windows en op de Mac dezelfde tinten, hetzelfde cyaan accent en hetzelfde rode live-signaal heeft.
 */
object VeyraColors {
    val background = Color(red = 0.008f, green = 0.018f, blue = 0.03f)
    val cyan = Color(red = 0.08f, green = 0.84f, blue = 1.0f)
    val ice = Color(red = 0.66f, green = 0.94f, blue = 1.0f)
    val red = Color(red = 1.0f, green = 0.13f, blue = 0.27f)
    val ruby = Color(red = 0.56f, green = 0.02f, blue = 0.12f)
    val amber = Color(red = 0.96f, green = 0.82f, blue = 0.54f)
    val green = Color(red = 0.36f, green = 0.91f, blue = 0.58f)
    /** Waarschuwingstekst in de spelerbalk (Apple: `.orange` voor "herstelt..." en "N s achter"). */
    val orange = Color(red = 1.0f, green = 0.58f, blue = 0.0f)
    val surface = Color(red = 0.028f, green = 0.055f, blue = 0.078f)
    val secondary = Color.White.copy(alpha = 0.68f)
    val faint = Color.White.copy(alpha = 0.44f)
    val ink = Color(red = 7f / 255f, green = 11f / 255f, blue = 17f / 255f)
}

/**
 * De maten en de eigen postervorm van Apple (Shared/Theme/VeyraSpacing.swift). Vooral de
 * ongelijke hoeken (`VeyraRadius.posterShape`: twee diagonale hoeken sterk afgerond, twee licht)
 * geven elke kaart in de app hetzelfde silhouet als op de Mac.
 */
object VeyraRadius {
    val poster = 16.dp
    val card = 20.dp
    val panel = 26.dp
    val pill = 44.dp
}

val VeyraPosterShape = RoundedCornerShape(
    topStart = 26.dp,
    topEnd = 8.dp,
    bottomEnd = 26.dp,
    bottomStart = 8.dp,
)

val VeyraTypography = Typography(
    h1 = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        letterSpacing = (-0.4).sp,
    ),
    h2 = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        letterSpacing = (-0.2).sp,
    ),
    h3 = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
    ),
    h4 = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
    ),
    subtitle1 = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
    ),
    body1 = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
    ),
    body2 = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
    ),
    caption = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
    ),
    button = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
    ),
)

private val VeyraDarkColors = darkColors(
    primary = VeyraColors.cyan,
    primaryVariant = VeyraColors.ice,
    secondary = VeyraColors.red,
    secondaryVariant = VeyraColors.ruby,
    background = VeyraColors.background,
    surface = VeyraColors.surface,
    error = VeyraColors.red,
    onPrimary = Color(0xFF00131A),
    onSecondary = Color.White,
    onBackground = Color.White,
    onSurface = Color.White,
    onError = Color.White,
)

/**
 * Het Veyra-kader: links ijs/cyaan, rechts rood. `active` is de focusrand, `resting` de rustende kaart,
 * zoals `VeyraFrame` in Shared/Bento/VeyraBentoStyle.swift.
 */
object VeyraFrame {
    val active = Brush.horizontalGradient(
        listOf(VeyraColors.ice, VeyraColors.cyan, VeyraColors.red.copy(alpha = 0.70f)),
    )
    val resting = Brush.horizontalGradient(
        listOf(
            VeyraColors.cyan.copy(alpha = 0.42f),
            Color.White.copy(alpha = 0.10f),
            VeyraColors.red.copy(alpha = 0.34f),
        ),
    )
    val quiet = Brush.horizontalGradient(
        listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.16f)),
    )
    val fill = Brush.linearGradient(
        listOf(
            VeyraColors.cyan.copy(alpha = 0.24f),
            VeyraColors.cyan.copy(alpha = 0.07f),
            VeyraColors.red.copy(alpha = 0.17f),
        ),
    )
    val panelFill = Brush.linearGradient(
        listOf(
            VeyraColors.cyan.copy(alpha = 0.16f),
            VeyraColors.surface.copy(alpha = 0.92f),
            VeyraColors.red.copy(alpha = 0.10f),
        ),
    )
}

/**
 * VeyraCard zoals Apple's `VeyraCard` (Shared/Components/VeyraCard.swift): cyaan-naar-rood vulling,
 * in rust een dun wit kader (`primary` iets sterker) en bij hover/focus het ijs→cyaan→rood kader
 * met een zachte gloed. De oude doorlopende cyaan/rode rand in rust maakte elk vlak in de app
 * drukker dan op de Mac.
 */
fun Modifier.veyraCard(active: Boolean = false, radius: Dp = VeyraRadius.card, primary: Boolean = false): Modifier {
    val shape = RoundedCornerShape(radius)
    val fill = if (primary) {
        Brush.linearGradient(
            listOf(
                VeyraColors.cyan.copy(alpha = if (active) 0.60f else 0.30f),
                VeyraColors.cyan.copy(alpha = 0.14f),
            ),
        )
    } else {
        Brush.linearGradient(
            listOf(
                VeyraColors.cyan.copy(alpha = if (active) 0.28f else 0.16f),
                VeyraColors.cyan.copy(alpha = if (active) 0.08f else 0.04f),
                VeyraColors.red.copy(alpha = if (active) 0.20f else 0.10f),
            ),
        )
    }
    val frame = if (active) {
        VeyraFrame.active
    } else {
        SolidColor(Color.White.copy(alpha = if (primary) 0.24f else 0.10f))
    }
    return this
        .shadow(
            elevation = if (active) 12.dp else 0.dp,
            shape = shape,
            clip = false,
            ambientColor = VeyraColors.cyan.copy(alpha = 0.30f),
            spotColor = VeyraColors.red.copy(alpha = 0.18f),
        )
        .background(fill, shape)
        .border(width = if (active) 2.dp else 1.dp, brush = frame, shape = shape)
}

/**
 * Het Veyra-glaspaneel zoals `VeyraGlassPanel` (Shared/Theme/VeyraGlassStyle.swift): donker
 * doorschijnend vlak met een zachte cyaan/rode gloed, ijs→rood kader en een diepe schaduw.
 */
fun Modifier.veyraGlass(radius: Dp = VeyraRadius.panel): Modifier {
    val shape = RoundedCornerShape(radius)
    return this
        .shadow(14.dp, shape, clip = false)
        .background(Color(red = 0.02f, green = 0.045f, blue = 0.065f).copy(alpha = 0.74f), shape)
        .background(
            Brush.horizontalGradient(
                listOf(
                    VeyraColors.cyan.copy(alpha = 0.06f),
                    Color.Transparent,
                    VeyraColors.red.copy(alpha = 0.05f),
                ),
            ),
            shape,
        )
        .border(
            width = 1.dp,
            brush = Brush.horizontalGradient(
                listOf(
                    VeyraColors.ice.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.08f),
                    VeyraColors.red.copy(alpha = 0.20f),
                ),
            ),
            shape = shape,
        )
}

/**
 * "Avondlicht" uit Apple's `VeyraTimeOfDay` (Shared/Theme/VeyraTimeOfDay.swift): de gloedkleuren
 * van de achtergrond verschuiven met het uur (warmer in de ochtend, koeler overdag, dieper
 * rood in de avond, donker in de nacht).
 */
object VeyraTimeOfDay {
    data class GlowColors(val blue: Color, val red: Color)

    private data class Key(val hour: Double, val blue: Triple<Double, Double, Double>, val red: Triple<Double, Double, Double>)

    private val keyframes = listOf(
        Key(0.0, Triple(6.0, 40.0, 58.0), Triple(46.0, 10.0, 32.0)),
        Key(5.0, Triple(6.0, 40.0, 58.0), Triple(46.0, 10.0, 32.0)),
        Key(8.0, Triple(14.0, 78.0, 98.0), Triple(98.0, 52.0, 44.0)),
        Key(12.0, Triple(10.0, 72.0, 104.0), Triple(68.0, 34.0, 60.0)),
        Key(17.0, Triple(10.0, 68.0, 96.0), Triple(78.0, 22.0, 52.0)),
        Key(20.0, Triple(9.0, 62.0, 88.0), Triple(92.0, 16.0, 48.0)),
        Key(23.0, Triple(6.0, 44.0, 62.0), Triple(56.0, 12.0, 36.0)),
        Key(24.0, Triple(6.0, 40.0, 58.0), Triple(46.0, 10.0, 32.0)),
    )

    fun colors(at: LocalTime = LocalTime.now()): GlowColors {
        val hour = at.hour + at.minute / 60.0
        for (i in 1 until keyframes.size) {
            if (hour <= keyframes[i].hour) {
                val a = keyframes[i - 1]
                val b = keyframes[i]
                val t = (hour - a.hour) / maxOf(0.001, b.hour - a.hour)
                fun mix(x: Triple<Double, Double, Double>, y: Triple<Double, Double, Double>) = Color(
                    red = ((x.first + (y.first - x.first) * t) / 255.0).toFloat(),
                    green = ((x.second + (y.second - x.second) * t) / 255.0).toFloat(),
                    blue = ((x.third + (y.third - x.third) * t) / 255.0).toFloat(),
                )
                return GlowColors(mix(a.blue, b.blue), mix(a.red, b.red))
            }
        }
        val first = keyframes.first()
        return GlowColors(
            Color(
                (first.blue.first / 255.0).toFloat(),
                (first.blue.second / 255.0).toFloat(),
                (first.blue.third / 255.0).toFloat(),
            ),
            Color(
                (first.red.first / 255.0).toFloat(),
                (first.red.second / 255.0).toFloat(),
                (first.red.third / 255.0).toFloat(),
            ),
        )
    }
}

/**
 * De nachtelijke achtergrond zoals `VeyraBackground` in Shared/Components/VeyraBackdrop.swift:
 * donker inkt met een blauwe gloed linksboven en een rode rechtsonder, plus de slate gloed boven,
 * met de uurgebonden tint ("Avondlicht") die elke drie minuten bijwerkt.
 */
@Composable
fun VeyraBackground(
    modifier: Modifier = Modifier,
    /** Apple's `VeyraEffects.backgroundGlowKey`: uit tekent alleen het egale donkere vlak. */
    backgroundGlow: Boolean = true,
    /** Apple's `VeyraEffects.timeOfDayKey`: uit houdt de gloed op de vaste avondtint (20:00). */
    eveningLight: Boolean = true,
) {
    // Avondlicht uit: altijd de avondtint (20:00), zoals Apple's `VeyraBackground.fixedEvening`.
    fun tint() = VeyraTimeOfDay.colors(if (eveningLight) LocalTime.now() else LocalTime.of(20, 0))
    var glow by remember { mutableStateOf(tint()) }
    LaunchedEffect(eveningLight) {
        glow = tint()
        if (!eveningLight) return@LaunchedEffect
        while (true) {
            delay(180_000)
            glow = tint()
        }
    }
    val glowLayer = Modifier.drawBehind {
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(glow.blue.copy(alpha = 0.75f), Color.Transparent),
                center = Offset(size.width * 0.08f, size.height * 0.12f),
                radius = size.width * 0.72f,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(glow.red.copy(alpha = 0.75f), Color.Transparent),
                center = Offset(size.width * 1.02f, size.height * 0.91f),
                radius = size.width * 0.76f,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(red = 40f / 255f, green = 47f / 255f, blue = 59f / 255f).copy(alpha = 0.35f), Color.Transparent),
                center = Offset(size.width * 0.5f, -size.height * 0.3f),
                radius = size.width * 0.8f,
            ),
        )
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VeyraColors.ink)
            .then(if (backgroundGlow) glowLayer else Modifier),
    )
}

/** De capsule in ijs→cyaan→rood uit VeyraBrandMark.swift. */
@Composable
fun VeyraBrandMark(modifier: Modifier = Modifier, length: Dp = 36.dp, thickness: Dp = 4.dp) {
    Box(
        modifier = modifier
            .size(width = length, height = thickness)
            .background(
                Brush.horizontalGradient(listOf(VeyraColors.ice, VeyraColors.cyan, VeyraColors.red)),
                RoundedCornerShape(50),
            ),
    )
}

@Composable
fun VeyraTheme(fontScale: Float = 1f, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val scaledDensity = if (fontScale == 1f) density else Density(density.density, fontScale)
    MaterialTheme(colors = VeyraDarkColors, typography = VeyraTypography) {
        CompositionLocalProvider(LocalDensity provides scaledDensity, LocalContentColor provides Color.White) {
            content()
        }
    }
}
