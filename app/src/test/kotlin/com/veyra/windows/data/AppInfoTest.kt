package com.veyra.windows.data

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AppInfoTest {
    @Test
    fun versieInAppInfoEnBuildBestandZijnGelijk() {
        val build = listOf(File("build.gradle.kts"), File("app/build.gradle.kts")).firstOrNull { it.isFile }
        assertNotNull(build, "build.gradle.kts niet gevonden vanuit de testmap")
        val text = build.readText()
        val base = Regex("val veyraBaseVersion = \"([^\"]+)\"").find(text)?.groupValues?.get(1)
        assertNotNull(base, "veyraBaseVersion ontbreekt in ${build.path}")
        assertEquals(base, AppInfo.VERSION.substringBeforeLast('.'))
        assertTrue(
            Regex("""\d+\.\d+\.\d+""").matches(AppInfo.VERSION),
            "De versie (${AppInfo.VERSION}) is geen driecijferig versienummer",
        )
        assertTrue(
            text.contains("packageVersion = veyraVersion"),
            "packageVersion in ${build.path} gebruikt niet veyraVersion",
        )
    }

    @Test
    fun merkHulpbronnenZittenInDeApp() {
        val loader = Thread.currentThread().contextClassLoader
        for (resource in listOf(
            "icons/veyra.ico",
            "icons/veyra-icon-256.png",
            "branding/LaunchBrandmark.png",
            "fonts/VeyraDisplay.ttf",
            "fonts/VeyraTagline.ttf",
        )) {
            assertNotNull(loader?.getResource(resource), "Hulpbron $resource ontbreekt")
        }
        // Het ICO-bestand moet de zeven maten van de merkmap bevatten: 16, 24, 32, 48, 64, 128 en 256.
        val header = loader?.getResourceAsStream("icons/veyra.ico")?.use { it.readNBytes(6) }
        assertNotNull(header)
        assertEquals(0, header[0].toInt() and 0xFF)
        assertEquals(0, header[1].toInt() and 0xFF)
        assertEquals(1, header[2].toInt() and 0xFF)
        assertEquals(0, header[3].toInt() and 0xFF)
        val count = (header[4].toInt() and 0xFF) or ((header[5].toInt() and 0xFF) shl 8)
        assertEquals(7, count)
    }
}
