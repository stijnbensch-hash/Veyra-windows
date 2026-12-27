import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
}

// Zelfde set als de Windows-versie van Strand in ~/Downloads: Kotlin 2.4.21 met Compose Multiplatform 1.12.2
// (desktop), Java 21. Op Windows maakt Compose Desktop met jpackage een MSI/EXE van deze applicatie.
kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(compose.desktop.currentOs)
    // Material 2 (compose.material): Strand gebruikt dezelfde laag; Material 3 is in 1.12 nog niet stabiel op desktop.
    implementation(compose.material)
    // Icoonnamens uit de uitgebreide set; deze versie is de laatst uitgebrachte (net als in Strand).
    implementation("org.jetbrains.compose.material:material-icons-extended-desktop:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Zelfde soepele JSON-lezer als de Android-app voor Jellyfin, Emby, Plex en WebDAV-antwoorden;
    // dezelfde versie als in de tests van Google TV, zodat elk antwoordveld optioneel gelezen kan worden.
    implementation("org.json:json:20260814")
    // libmpv via JNA, zoals Strand voor Windows: de speler roept rechtstreeks de C-API van libmpv-2.dll aan.
    implementation("net.java.dev.jna:jna:5.14.0")
    implementation("net.java.dev.jna:jna-platform:5.14.0")
    // DTLS 1.2 met vooraf gedeelde sleutel voor de Philips Hue-entertainmentstream (poort 2100): de gewone
    // JVM-TLS kent geen DTLS, net als Android; BouncyCastle levert dezelfde bouwstenen als in de Google TV-app.
    implementation("org.bouncycastle:bcprov-jdk18on:1.87")
    implementation("org.bouncycastle:bctls-jdk18on:1.87")
    testImplementation(kotlin("test"))
}

compose.desktop {
    application {
        mainClass = "com.veyra.windows.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            // Extra bestanden rond de app: resources/common en resources/windows komen in
            // `app/resources` van de installatie. Daar hoort `mpv/libmpv-2.dll` bij; de
            // uitgifte-workflow haalt de LGPL-bouw op en zet hem in resources/windows/mpv.
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
            packageName = "Veyra"
            // Moet gelijk blijven aan AppInfo.VERSION in app/src/main/kotlin/com/veyra/windows/data/AppInfo.kt.
            packageVersion = "0.14.0"
            description = "Veyra voor Windows"
            vendor = "Veyra"
            windows {
                menuGroup = "Veyra"
                shortcut = true
                // Het goedgekeurde Windows-icoon uit de Veyra Brand Kit (16, 24, 32, 48, 64, 128 en 256 px).
                iconFile.set(project.file("src/main/resources/icons/veyra.ico"))
                // Moet gelijk blijven tussen versies, anders ziet Windows een nieuwe versie als een ander programma.
                upgradeUuid = "5f3f0c3e-1c47-4c7a-9a55-6a2b7d2f0c21"
            }
        }
    }
}
