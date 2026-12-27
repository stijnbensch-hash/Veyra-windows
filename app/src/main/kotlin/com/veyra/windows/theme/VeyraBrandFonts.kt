package com.veyra.windows.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import java.awt.Image
import java.awt.Taskbar
import java.awt.Window
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

/**
 * De twee merklettertypen van Apple's opstartscherm (`LaunchAnimationView.swift`):
 * VeyraDisplay voor VEYRA en VeyraTagline voor de slogan. De bestanden staan in
 * `app/src/main/resources/fonts` en komen uit `~/Developer/Veyra/Branding/Fonts`.
 */
object VeyraBrandFonts {
    val display: FontFamily by lazy {
        FontFamily(Font("fonts/VeyraDisplay.ttf", FontWeight.Normal, FontStyle.Normal))
    }

    val tagline: FontFamily by lazy {
        FontFamily(Font("fonts/VeyraTagline.ttf", FontWeight.Normal, FontStyle.Normal))
    }
}

/**
 * Het goedgekeurde Veyra-icoon (`icons/veyra-icon-256.png`) voor het venster (de knop in de
 * taakbalk), de taakbalk zelf (`java.awt.Taskbar`) en het systeemvak van meldingen. De hulpbron
 * wordt via meerdere classloaders gezocht, zodat hij ook in een jpackage-installatie of in een
 * testomgeving gevonden wordt.
 */
object VeyraAppIcon {
    const val RESOURCE = "icons/veyra-icon-256.png"
    private val sizes = intArrayOf(16, 24, 32, 48, 64, 128, 256)

    /** Laadt het merkicoon op [size] pixels (vierkant, met doorzichtig kanaal) of null als het ontbreekt. */
    fun load(size: Int = 256): BufferedImage? {
        val stream = openResource() ?: return null
        return stream.use { input ->
            val source = ImageIO.read(input) ?: return@use null
            if (source.width == size && source.height == size) source else scale(source, size)
        }
    }

    private fun openResource(): java.io.InputStream? {
        val loaders = listOfNotNull(
            Thread.currentThread().contextClassLoader,
            VeyraAppIcon::class.java.classLoader,
            ClassLoader.getSystemClassLoader(),
        ).distinct()
        for (loader in loaders) {
            val stream = runCatching { loader.getResourceAsStream(RESOURCE) }.getOrNull()
            if (stream != null) return stream
        }
        return runCatching { VeyraAppIcon::class.java.getResourceAsStream("/$RESOURCE") }.getOrNull()
    }

    private fun scale(source: BufferedImage, size: Int): BufferedImage {
        val scaled = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val graphics = scaled.createGraphics()
        try {
            graphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            graphics.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_QUALITY)
            graphics.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
            graphics.drawImage(source, 0, 0, size, size, null)
        } finally {
            graphics.dispose()
        }
        return scaled
    }

    /** Zet het merkicoon in alle maten die Windows voor de taakbalkknop gebruikt op het venster. */
    fun applyToWindow(window: Window?) {
        if (window == null) return
        val images: List<Image> = sizes.toList().mapNotNull { runCatching { load(it) as Image? }.getOrNull() }
        if (images.isNotEmpty()) runCatching { window.iconImages = images }
    }

    /** Zet het merkicoon op de taakbalk; doet niets op systemen waar `java.awt.Taskbar` dat niet kan. */
    fun applyToTaskbar() {
        runCatching {
            if (!Taskbar.isTaskbarSupported()) return
            val taskbar = Taskbar.getTaskbar()
            if (taskbar.isSupported(Taskbar.Feature.ICON_IMAGE)) {
                load(64)?.let { taskbar.iconImage = it }
            }
        }
    }
}
