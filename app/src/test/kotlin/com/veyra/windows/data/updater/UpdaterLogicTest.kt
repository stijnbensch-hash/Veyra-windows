package com.veyra.windows.data.updater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdaterLogicTest {
    @Test
    fun versiesVergelijkenAlsSemver() {
        assertTrue(UpdaterLogic.isNewer("0.8.0", "0.7.0"))
        assertTrue(UpdaterLogic.isNewer("v0.10.0", "0.9.9"))
        assertTrue(UpdaterLogic.isNewer("0.8.0", "0.8.0-beta.1"))
        assertFalse(UpdaterLogic.isNewer("0.7.0", "0.7.0"))
        assertFalse(UpdaterLogic.isNewer("0.7.0", "0.8.0"))
        assertFalse(UpdaterLogic.isNewer("onzin", "0.8.0"))
        assertEquals("0.8.0", UpdaterLogic.normalizeVersion("v0.8.0"))
        assertEquals("0.8.0", UpdaterLogic.normalizeVersion(" 0.8.0+meta "))
        assertNull(UpdaterLogic.normalizeVersion("v"))
    }

    @Test
    fun controlegetalWordtAlleenAlsSha256Gelezen() {
        val hex = "a".repeat(64)
        assertEquals(hex, UpdaterLogic.parseDigest("sha256:$hex"))
        assertNull(UpdaterLogic.parseDigest("sha512:$hex"))
        assertNull(UpdaterLogic.parseDigest("sha256:1234"))
        assertNull(UpdaterLogic.parseDigest(null))
    }

    @Test
    fun sha256VanBekendeBytes() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            UpdaterLogic.sha256Hex("abc".toByteArray()),
        )
    }

    @Test
    fun nieuwsteUitgaveLezen() {
        val release = UpdaterLogic.parseLatestRelease(
            """
            {
              "tag_name": "v0.9.0",
              "name": "Veyra 0.9.0",
              "body": "Nieuwe speler.",
              "html_url": "https://github.com/stijnbensch-hash/Veyra-windows/releases/tag/v0.9.0",
              "published_at": "2026-12-27T10:00:00Z",
              "draft": false,
              "assets": [
                {"name": "Veyra-0.9.0.exe", "browser_download_url": "https://example.test/Veyra-0.9.0.exe", "size": 1024, "digest": "sha256:${"b".repeat(64)}"},
                {"name": "Veyra-0.9.0.msi", "browser_download_url": "https://example.test/Veyra-0.9.0.msi", "size": 2048}
              ]
            }
            """.trimIndent(),
        )
        assertNotNull(release)
        assertEquals("0.9.0", release.version)
        assertEquals("v0.9.0", release.tag)
        assertEquals("Nieuwe speler.", release.notes)
        assertEquals(2, release.assets.size)
        assertEquals("b".repeat(64), release.assets.first().sha256)
        assertNull(release.assets.last().sha256)
        assertNull(UpdaterLogic.parseLatestRelease("""{"draft": true, "tag_name": "v1.0.0"}"""))
        assertNull(UpdaterLogic.parseLatestRelease("geen json"))
    }

    @Test
    fun kiestDeWindowsInstallateurUitDeBestanden() {
        val assets = listOf(
            ReleaseAsset("Veyra-0.9.0.msi", "https://example.test/Veyra-0.9.0.msi"),
            ReleaseAsset("Veyra-0.9.0.exe", "https://example.test/Veyra-0.9.0.exe"),
            ReleaseAsset("Veyra-0.9.0-portable.zip", "https://example.test/portable.zip"),
        )
        assertEquals("Veyra-0.9.0.exe", UpdaterLogic.pickWindowsInstaller(assets, "0.9.0")?.name)
        val setupOnly = listOf(
            ReleaseAsset("Veyra-0.9.0.msi", "https://example.test/Veyra-0.9.0.msi"),
            ReleaseAsset("Veyra-win-Setup.exe", "https://example.test/setup.exe"),
        )
        assertEquals("Veyra-win-Setup.exe", UpdaterLogic.pickWindowsInstaller(setupOnly, "0.9.0")?.name)
        val onlyMsi = assets.filter { it.name.endsWith(".msi") }
        assertNull(UpdaterLogic.pickWindowsInstaller(onlyMsi, "0.9.0"))
    }

    @Test
    fun stilleInstallatieScript() {
        val script = UpdaterLogic.buildUpdateScript(restart = true)
        assertTrue(script.contains("\"%VEYRA_INSTALLER%\" /qn /norestart"))
        assertTrue(script.contains("if exist \"%VEYRA_APP%\""))
        assertTrue(script.contains("start \"\" /d \"%VEYRA_FOLDER%\" \"%VEYRA_APP%\""))
        val noRestart = UpdaterLogic.buildUpdateScript(restart = false)
        assertFalse(noRestart.contains("VEYRA_APP"))
    }

    @Test
    fun bestandsgroottesLeesbaar() {
        assertEquals("512 B", UpdaterLogic.formatBytes(512))
        assertEquals("1,0 KB", UpdaterLogic.formatBytes(1024))
        assertEquals("98,3 MB", UpdaterLogic.formatBytes(103_075_840))
        assertEquals("onbekend", UpdaterLogic.formatBytes(-1))
    }
}
