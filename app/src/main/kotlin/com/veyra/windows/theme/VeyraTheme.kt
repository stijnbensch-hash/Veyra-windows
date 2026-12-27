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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
    val surface = Color(red = 0.028f, green = 0.055f, blue = 0.078f)
    val secondary = Color.White.copy(alpha = 0.68f)
    val faint = Color.White.copy(alpha = 0.44f)
    val ink = Color(red = 7f / 255f, green = 11f / 255f, blue = 17f / 255f)
}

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
        fontSize = 14.sp,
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
        listOf(VeyraColors.ice, VeyraColors.cyan, VeyraColors.red.copy(alpha = 0.75f)),
    )
    val resting = Brush.horizontalGradient(
        listOf(
            VeyraColors.cyan.copy(alpha = 0.42f),
            Color.White.copy(alpha = 0.10f),
            VeyraColors.red.copy(alpha = 0.34f),
        ),
    )
    val quiet = Brush.horizontalGradient(
        listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.12f)),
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

/** VeyraCard-glas: cyaan- naar roodgloed met het Veyra-kader; `active` voor de kaart onder de muis. */
fun Modifier.veyraCard(active: Boolean = false, radius: Dp = 16.dp, primary: Boolean = false): Modifier {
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
    val frame = if (active) VeyraFrame.active else VeyraFrame.resting
    return this
        .background(fill, shape)
        .border(width = if (active) 1.dp else 0.5.dp, brush = frame, shape = shape)
}

/**
 * De nachtelijke achtergrond: donker inkt met een cyaan gloed linksboven en een rode rechtsonder,
 * zoals `VeyraBackground` in Shared/Components/VeyraBackdrop.swift (zonder de uurgebonden tint).
 */
@Composable
fun VeyraBackground(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VeyraColors.ink)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(VeyraColors.cyan.copy(alpha = 0.20f), Color.Transparent),
                        center = Offset(size.width * 0.08f, size.height * 0.12f),
                        radius = size.width * 0.72f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(VeyraColors.red.copy(alpha = 0.14f), Color.Transparent),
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
            },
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
