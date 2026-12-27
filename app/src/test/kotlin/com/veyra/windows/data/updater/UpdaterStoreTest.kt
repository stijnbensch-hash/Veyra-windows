package com.veyra.windows.data.updater

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdaterStoreTest {
    @Test
    fun voorkeurenBewarenEnLezen() {
        val dir = Files.createTempDirectory("veyra-updater-test")
        val file = dir.resolve("updater.json")
        try {
            val store = UpdaterStore(file)
            assertEquals(UpdaterPreferences(), store.load())
            assertTrue(store.load().autoCheck)
            store.setAutoCheck(false)
            assertFalse(store.load().autoCheck)
            store.skip("0.9.0")
            assertEquals("0.9.0", store.load().skippedVersion)
            store.recordCheck(1_800_000_000_000)
            assertEquals(1_800_000_000_000, store.load().lastCheckedAt)
            assertEquals("0.9.0", UpdaterStore(file).load().skippedVersion)
            store.skip(null)
            assertEquals(null, store.load().skippedVersion)
            assertFalse(store.load().autoCheck)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun onleesbaarBestandValtTerugOpStandaard() {
        val dir = Files.createTempDirectory("veyra-updater-test")
        try {
            val file = dir.resolve("updater.json")
            Files.writeString(file, "kapot")
            assertEquals(UpdaterPreferences(), UpdaterStore(file).load())
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
