package com.veyra.windows.data

/**
 * Naam, versie en uitgifte-adressen van Veyra voor Windows. Versie (`0.<buildnummer>.0`) en reeks
 * komen uit `VersionBuildConfig`, dat `app/build.gradle.kts` uit het buildnummer genereert, zodat de
 * installateur, het venster Over en de updatecontrole hetzelfde nummer zien.
 */
object AppInfo {
    const val NAME = "Veyra"
    val VERSION: String = VersionBuildConfig.VERSION
    val SERIES: Int = VersionBuildConfig.SERIES

    /** De opslagplaats waar de Windows-uitgaven (releases) staan; ook de bron voor de updatecontrole. */
    const val REPOSITORY = "stijnbensch-hash/Veyra-windows"
    const val RELEASES_URL = "https://github.com/$REPOSITORY/releases"
    const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPOSITORY/releases/latest"
}
