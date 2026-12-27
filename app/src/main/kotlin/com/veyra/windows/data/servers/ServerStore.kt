package com.veyra.windows.data.servers

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermission

/**
 * Gekoppelde mediaservers, bewaard in `%APPDATA%\Veyra\servers.json` (Apple bewaart ze in de
 * sleutelhanger, Google TV versleuteld met de Android Keystore). De lijst bevat tokens en wachtwoorden;
 * daarom krijgt het bestand op macOS/Linux alleen recht voor de eigenaar. Op Windows volgt de
 * Windows Credential Manager in reeks 7. [toString] van een account verbergt het geheim altijd.
 */
class ServerStore(val path: Path = AppPaths.dataDir().resolve("servers.json")) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun load(): List<MediaServerAccount> = runCatching {
        if (!Files.exists(path)) emptyList()
        else json.decodeFromString<List<MediaServerAccount>>(Files.readString(path))
            .filter { it.kind in ServerKind.entries && it.url.isNotBlank() }
            .take(MAX_SERVERS)
    }.getOrElse { emptyList() }

    fun save(accounts: List<MediaServerAccount>) {
        val cleaned = accounts.take(MAX_SERVERS)
        Files.createDirectories(path.parent)
        val temp = path.resolveSibling("${path.fileName}.tmp")
        Files.writeString(temp, json.encodeToString(cleaned))
        restrictPermissions(temp)
        runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }
            .getOrElse {
                Files.deleteIfExists(temp)
                Files.writeString(path, json.encodeToString(cleaned))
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
