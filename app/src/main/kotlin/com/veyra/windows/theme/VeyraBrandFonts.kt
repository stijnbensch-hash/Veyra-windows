package com.veyra.windows.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font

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
