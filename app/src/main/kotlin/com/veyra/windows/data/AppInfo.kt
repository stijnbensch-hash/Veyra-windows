package com.veyra.windows.data

/**
 * Naam, versie en uitgifte-adressen van Veyra voor Windows. De versie (`0.20.<buildnummer>`) komt
 * uit `VersionBuildConfig`, dat `app/build.gradle.kts` uit het buildnummer genereert, zodat de
 * installateur, het venster Over en de updatecontrole hetzelfde nummer zien.
 */
object AppInfo {
    const val NAME = "Veyra"
    val VERSION: String = VersionBuildConfig.VERSION
    const val SERIES = 20

    /** De opslagplaats waar de Windows-uitgaven (releases) staan; ook de bron voor de updatecontrole. */
    const val REPOSITORY = "stijnbensch-hash/Veyra-windows"
    const val RELEASES_URL = "https://github.com/$REPOSITORY/releases"
    const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPOSITORY/releases/latest"
}
