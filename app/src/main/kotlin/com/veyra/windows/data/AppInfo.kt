package com.veyra.windows.data

/**
 * Naam, versie en uitgifte-adressen van Veyra voor Windows. De versie moet gelijk blijven aan
 * `packageVersion` in `app/build.gradle.kts` (de installateur en de updatecontrole gebruiken dezelfde
 * reeks); de uitgifte-workflow controleert dat bij een tag.
 */
object AppInfo {
    const val NAME = "Veyra"
    const val VERSION = "0.16.0"
    const val SERIES = 16

    /** De opslagplaats waar de Windows-uitgaven (releases) staan; ook de bron voor de updatecontrole. */
    const val REPOSITORY = "stijnbensch-hash/Veyra-windows"
    const val RELEASES_URL = "https://github.com/$REPOSITORY/releases"
    const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPOSITORY/releases/latest"
}
