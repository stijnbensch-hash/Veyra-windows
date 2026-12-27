package com.veyra.windows.data.servers

import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.credential.SecretKeys
import com.veyra.windows.data.credential.SecretVault
import com.veyra.windows.data.credential.SecretVaults
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermission

/**
 * Gekoppelde mediaservers, bewaard in `%APPDATA%\Veyra\servers.json`. De lijst bevat naam, adres en
 * gebruiker; de tokens en wachtwoorden staan in de [SecretVault] (op Windows de Windows Credential
 * Manager, zoals Apple de sleutelhanger gebruikt). Oudere bestanden met het geheim er nog in worden
 * bij het laden verhuisd. [toString] van een account verbergt het geheim altijd.
 */
class ServerStore(
    val path: Path = AppPaths.dataDir().resolve("servers.json"),
    private val vault: SecretVault = SecretVaults.platform(path.toAbsolutePath().parent),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun load(): List<MediaServerAccount> {
        val decoded = runCatching {
            if (!Files.exists(path)) emptyList()
            else json.decodeFromString<List<MediaServerAccount>>(Files.readString(path))
                .filter { it.kind in ServerKind.entries && it.url.isNotBlank() }
                .take(MAX_SERVERS)
        }.getOrElse { emptyList() }
        var migrated = false
        val resolved = decoded.map { account ->
            val stored = vault.get(SecretKeys.serverSecret(account.id))?.takeIf { it.isNotEmpty() }
            val secret = when {
                stored != null -> stored
                account.secret.isNotEmpty() -> {
                    runCatching { vault.put(SecretKeys.serverSecret(account.id), account.secret) }
                    migrated = true
                    account.secret
                }
                else -> ""
            }
            account.copy(secret = secret)
        }
        if (migrated) runCatching { writeFile(resolved) }
        return resolved
    }

    fun save(accounts: List<MediaServerAccount>) {
        val cleaned = accounts.take(MAX_SERVERS)
        val previous = runCatching {
            if (!Files.exists(path)) emptyList()
            else json.decodeFromString<List<MediaServerAccount>>(Files.readString(path)).map { it.id }
        }.getOrElse { emptyList() }
        val keep = cleaned.map { it.id }.toSet()
        previous.filterNot { it in keep }.forEach { id ->
            runCatching { vault.delete(SecretKeys.serverSecret(id)) }
        }
        cleaned.forEach { account ->
            runCatching {
                if (account.secret.isNotEmpty()) vault.put(SecretKeys.serverSecret(account.id), account.secret)
                else vault.delete(SecretKeys.serverSecret(account.id))
            }
        }
        writeFile(cleaned)
    }

    private fun writeFile(accounts: List<MediaServerAccount>) {
        val cleaned = accounts.take(MAX_SERVERS)
        Files.createDirectories(path.parent)
        val temp = path.resolveSibling("${path.fileName}.tmp")
        val text = json.encodeToString(cleaned.map { it.copy(secret = "") })
        Files.writeString(temp, text)
        restrictPermissions(temp)
        runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }
            .getOrElse {
                Files.deleteIfExists(temp)
                Files.writeString(path, text)
                restrictPermissions(path)
            }
    }

    fun add(account: MediaServerAccount) {
        val accounts = load().filterNot { it.id == account.id } + account
        save(accounts)
    }

    fun update(account: MediaServerAccount) {
        val accounts = load().toMutableList()
        val index = accounts.indexOfFirst { it.id == account.id }
        if (index < 0) accounts += account else accounts[index] = account
        save(accounts)
    }

    fun remove(id: String) {
        save(load().filterNot { it.id == id })
    }

    fun setEnabled(id: String, enabled: Boolean) {
        update(load().firstOrNull { it.id == id }?.copy(enabled = enabled) ?: return)
    }

    private fun restrictPermissions(file: Path) {
        runCatching {
            if (Files.getFileStore(file).supportsFileAttributeView(java.nio.file.attribute.PosixFileAttributeView::class.java)) {
                Files.setPosixFilePermissions(
                    file,
                    setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                )
            }
        }
    }

    companion object {
        const val MAX_SERVERS = 24
    }
}
