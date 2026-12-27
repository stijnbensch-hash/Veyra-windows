package com.veyra.windows.playback.mpv

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** De zoekmappen van libmpv: naast de app en in de vaste submappen waarin de installateur hem zet. */
class LibMpvSearchTest {
    @Test
    fun zoektOokInDeMpvMapNaastDeApp() {
        val root = File(System.getProperty("java.io.tmpdir"), "veyra-mpv-search-${System.nanoTime()}")
        val dirs = LibMpv.searchDirs(listOf(root.absolutePath))
        assertTrue(root.absolutePath in dirs)
        assertTrue(File(root, "mpv").absolutePath in dirs)
        assertTrue(File(root, "lib").absolutePath in dirs)
        assertTrue(File(root, "bin").absolutePath in dirs)
    }

    @Test
    fun zoektInDeUitgiftemapOnderResourcesMpv() {
        val previous = System.getProperty("compose.application.resources.dir")
        val root = File(System.getProperty("java.io.tmpdir"), "veyra-mpv-resources-${System.nanoTime()}")
        try {
            System.setProperty("compose.application.resources.dir", root.absolutePath)
            val dirs = LibMpv.searchDirs()
            assertTrue(root.absolutePath in dirs)
            assertTrue(File(root, "mpv").absolutePath in dirs)
        } finally {
            if (previous == null) {
                System.clearProperty("compose.application.resources.dir")
            } else {
                System.setProperty("compose.application.resources.dir", previous)
            }
        }
    }
}
