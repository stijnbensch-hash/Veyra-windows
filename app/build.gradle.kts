import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.util.Properties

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

// Kronix-app-id en serveradres komen uit de bouwinstellingen, niet uit de repository: -PveyraKronixClientId,
// local.properties (veyraKronixClientId=...) of de omgevingsvariabele VEYRA_KRONIX_CLIENT_ID. De client-id is
// openbaar (device-flow zonder geheim), net als op Apple en Google TV. Zonder waarde toont de app een uitleg.
// Op Mac valt de bouw terug op KRONIX_CLIENT_ID in het naastgelegen Veyra/Secrets.xcconfig (zoals Google TV),
// zodat een lokale installer dezelfde openbare app gebruikt; in GitHub Actions komt de waarde uit een variabele.
val localSecrets = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun xcconfigSetting(name: String): String {
    val file = System.getenv("VEYRA_SECRETS_FILE")?.takeIf { it.isNotBlank() }?.let(::file)
        ?: rootProject.file("../Veyra/Secrets.xcconfig").takeIf { it.exists() }
        ?: return ""
    if (!file.exists()) return ""
    return runCatching {
        file.readLines().firstNotNullOfOrNull { line ->
            val clean = line.substringBefore("//").trim()
            if (clean.substringBefore("=").trim() != name) return@firstNotNullOfOrNull null
            val value = clean.substringAfter("=", "").trim()
            value.takeIf { it.isNotEmpty() }
        }
    }.getOrNull().orEmpty()
}
fun buildSetting(name: String, env: String, xcconfigName: String): String =
    (project.findProperty(name) as String?)?.trim()?.takeIf { it.isNotEmpty() }
        ?: localSecrets.getProperty(name)?.trim()?.takeIf { it.isNotEmpty() }
        ?: System.getenv(env)?.trim()?.takeIf { it.isNotEmpty() }
        ?: xcconfigSetting(xcconfigName)
val kronixClientId = buildSetting("veyraKronixClientId", "VEYRA_KRONIX_CLIENT_ID", "KRONIX_CLIENT_ID")
val kronixBaseUrl = buildSetting("veyraKronixBaseUrl", "VEYRA_KRONIX_BASE_URL", "KRONIX_BASE_URL")
val kronixConfigDir = layout.buildDirectory.dir("generated/kronix")
val generateKronixConfig = tasks.register("generateKronixConfig") {
    inputs.property("clientId", kronixClientId)
    inputs.property("baseUrl", kronixBaseUrl)
    outputs.dir(kronixConfigDir)
    doLast {
        val file = kronixConfigDir.get().file("com/veyra/windows/data/kronix/KronixBuildConfig.kt").asFile
        file.parentFile.mkdirs()
        fun esc(value: String): String = value.replace("\\", "\\\\").replace("\"", "\\\"")
        file.writeText(
            "package com.veyra.windows.data.kronix\n\n" +
                "/** Gegenereerd uit de bouwinstellingen; niet met de hand aanpassen. */\n" +
                "internal object KronixBuildConfig {\n" +
                "    const val CLIENT_ID = \"${esc(kronixClientId)}\"\n" +
                "    const val BASE_URL = \"${esc(kronixBaseUrl)}\"\n" +
                "}\n",
        )
    }
}
kotlin.sourceSets.named("main") { kotlin.srcDir(kronixConfigDir) }
tasks.matching { it.name.startsWith("compile") && it.name.endsWith("Kotlin") }.configureEach {
    dependsOn(generateKronixConfig)
}

// De TMDB-leessleutel staat op Apple ingebakken in de app (Secrets.xcconfig -> Info.plist
// TMDBReadAccessToken); Windows doet hetzelfde met -PveyraTmdbToken, local.properties
// (veyraTmdbToken=...), de omgevingsvariabele VEYRA_TMDB_TOKEN of TMDB_READ_ACCESS_TOKEN uit het
// naastgelegen Veyra/Secrets.xcconfig. De app gebruikt deze sleutel als er geen eigen sleutel in
// de Windows Credential Manager staat, zodat de catalogus zonder instellen werkt.
val tmdbToken = buildSetting("veyraTmdbToken", "VEYRA_TMDB_TOKEN", "TMDB_READ_ACCESS_TOKEN")
val tmdbConfigDir = layout.buildDirectory.dir("generated/tmdb")
val generateTmdbConfig = tasks.register("generateTmdbConfig") {
    inputs.property("token", tmdbToken)
    outputs.dir(tmdbConfigDir)
    doLast {
        val file = tmdbConfigDir.get().file("com/veyra/windows/data/TmdbBuildConfig.kt").asFile
        file.parentFile.mkdirs()
        fun esc(value: String): String = value.replace("\\", "\\\\").replace("\"", "\\\"")
        file.writeText(
            "package com.veyra.windows.data\n\n" +
                "/** Gegenereerd uit de bouwinstellingen; niet met de hand aanpassen. */\n" +
                "internal object TmdbBuildConfig {\n" +
                "    const val TOKEN = \"${esc(tmdbToken)}\"\n" +
                "}\n",
        )
    }
}
kotlin.sourceSets.named("main") { kotlin.srcDir(tmdbConfigDir) }
tasks.matching { it.name.startsWith("compile") && it.name.endsWith("Kotlin") }.configureEach {
    dependsOn(generateTmdbConfig)
}

// Het buildnummer: elke push geeft een eigen versienummer (0.<buildnummer>.0) en reeks, zodat een
// nieuwe installateur altijd een hogere versie heeft dan de vorige en de updatecontrole hem
// herkent. De uitgifte-workflow berekent in een pwsh-stap `VEYRA_BUILD_NUMBER` uit
// `GITHUB_RUN_NUMBER` (reeks 21 bij run 32); lokaal is het 21.
val veyraBuildNumber = (
    (project.findProperty("veyraBuildNumber") as String?)?.trim()?.takeIf { it.isNotEmpty() }
        ?: System.getenv("VEYRA_BUILD_NUMBER")?.trim()?.takeIf { it.isNotEmpty() }
        ?: "21"
).filter { it.isDigit() }.ifEmpty { "21" }
val veyraVersion = "0.$veyraBuildNumber.0"
val versionConfigDir = layout.buildDirectory.dir("generated/version")
val generateVersionConfig = tasks.register("generateVersionConfig") {
    inputs.property("version", veyraVersion)
    outputs.dir(versionConfigDir)
    doLast {
        val file = versionConfigDir.get().file("com/veyra/windows/data/VersionBuildConfig.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            "package com.veyra.windows.data\n\n" +
                "/** Gegenereerd uit het buildnummer; niet met de hand aanpassen. */\n" +
                "internal object VersionBuildConfig {\n" +
                "    const val VERSION = \"$veyraVersion\"\n" +
                "    const val SERIES = ${veyraBuildNumber.toInt()}\n" +
                "}\n",
        )
    }
}
kotlin.sourceSets.named("main") { kotlin.srcDir(versionConfigDir) }
tasks.matching { it.name.startsWith("compile") && it.name.endsWith("Kotlin") }.configureEach {
    dependsOn(generateVersionConfig)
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
            // `nl-NL`-datums en maandnamen (o.a. de datum op Home) komen uit `jdk.localedata`.
            // Zonder deze module bevat het jlink-image alleen Engelse localegegevens en valt
            // `Locale.forLanguageTag("nl-NL")` terug op Engelse weekdagen en maanden.
            // jdk.management: starttijd en geheugen van het proces voor de appgezondheid.
            modules("jdk.localedata", "jdk.management")
            packageName = "Veyra"
            // Gelijk aan AppInfo.VERSION (VersionBuildConfig) in de app; het buildnummer komt per push mee.
            packageVersion = veyraVersion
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
