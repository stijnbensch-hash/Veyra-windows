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
        assertTrue(
            text.contains("packageVersion = \"${AppInfo.VERSION}\""),
            "AppInfo.VERSION (${AppInfo.VERSION}) wijkt af van packageVersion in ${build.path}",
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
