package com.veyra.windows.data.credential

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SecretVaultTest {
    @Test
    fun fileVaultRoundTripsAndDeletesKeys() {
        val dir = Files.createTempDirectory("veyra-vault")
        val file = dir.resolve("secrets.json")
        val vault = FileSecretVault(file)
        assertNull(vault.get("tmdb.token"))
        vault.put("tmdb.token", "geheim-123")
        vault.put("iptv.p1.password", "wachtwoord")
        assertEquals("geheim-123", vault.get("tmdb.token"))
        assertEquals("wachtwoord", vault.get("iptv.p1.password"))

        val reloaded = SecretVaults.file(file)
        assertEquals("geheim-123", reloaded.get("tmdb.token"))
        reloaded.delete("tmdb.token")
        assertNull(reloaded.get("tmdb.token"))
        assertEquals("wachtwoord", reloaded.get("iptv.p1.password"))
        Files.deleteIfExists(file)
        Files.deleteIfExists(dir)
    }

    @Test
    fun fileVaultKeepsEmptyValuesHidden() {
        val dir = Files.createTempDirectory("veyra-vault-empty")
        val vault = FileSecretVault(dir.resolve("secrets.json"))
        vault.put("leeg", "")
        assertNull(vault.get("leeg"))
        Files.deleteIfExists(dir.resolve("secrets.json"))
        Files.deleteIfExists(dir)
    }

    @Test
    fun secretKeysStayDistinct() {
        val keys = listOf(
            SecretKeys.TMDB_TOKEN,
            SecretKeys.serverSecret("s1"),
            SecretKeys.iptvPassword("p1"),
            SecretKeys.OPEN_SUBTITLES,
            SecretKeys.SUBDL,
            SecretKeys.SUBSOURCE,
            SecretKeys.INTRODB,
            SecretKeys.PRIVACY_PIN,
        )
        assertEquals(keys.size, keys.distinct().size)
        assertTrue(keys.none { it.isBlank() })
    }

    @Test
    fun windowsVaultIsNotOpenedOnOtherSystems() {
        // Op macOS/Linux (ontwikkeling en tests) mag de Windows Credential Manager nooit geladen worden.
        if (WindowsCredentialVault.isWindows()) return
        val vault = WindowsCredentialVault()
        assertNull(vault.get("tmdb.token"))
    }
}
