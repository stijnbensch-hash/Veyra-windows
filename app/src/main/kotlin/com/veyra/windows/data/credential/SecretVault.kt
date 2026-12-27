package com.veyra.windows.data.credential

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import com.veyra.windows.data.AppPaths
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermission
import java.util.Locale

/**
 * Waar Veyra zijn sleutels bewaart (Apple: de sleutelhanger, Google TV: de Android Keystore).
 * Op Windows is dat de Windows Credential Manager; op macOS/Linux (ontwikkeling) en in tests een
 * bestand dat alleen de eigenaar kan lezen. Alleen sleutels komen hier: de gewone JSON-bestanden
 * (`settings.json`, `servers.json`, `playback-settings.json`, `iptv.json`) houden de sleutels leeg.
 */
interface SecretVault {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun delete(key: String)
}

/** Een klein JSON-bestand voor ontwikkeling op macOS/Linux en voor tests. */
class FileSecretVault(private val file: Path) : SecretVault {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }
    private val lock = Any()

    private fun load(): Map<String, String> = runCatching {
        if (!Files.exists(file)) emptyMap()
        else json.decodeFromString<Map<String, String>>(Files.readString(file))
    }.getOrDefault(emptyMap())

    private fun save(values: Map<String, String>) {
        Files.createDirectories(file.parent)
        val temp = file.resolveSibling("${file.fileName}.tmp")
        Files.writeString(temp, json.encodeToString(values))
        restrictPermissions(temp)
        runCatching { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING) }
            .getOrElse {
                Files.deleteIfExists(temp)
                Files.writeString(file, json.encodeToString(values))
                restrictPermissions(file)
            }
        restrictPermissions(file)
    }

    override fun get(key: String): String? = synchronized(lock) {
        load()[key]?.takeIf { it.isNotEmpty() }
    }

    override fun put(key: String, value: String) {
        synchronized(lock) {
            val next = load().toMutableMap()
            next[key] = value
            save(next)
        }
    }

    override fun delete(key: String) {
        synchronized(lock) {
            val current = load()
            if (key !in current) return
            save(current - key)
        }
    }

    private fun restrictPermissions(path: Path) {
        runCatching {
            if (Files.getFileStore(path).supportsFileAttributeView(java.nio.file.attribute.PosixFileAttributeView::class.java)) {
                Files.setPosixFilePermissions(path, setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE))
            }
        }
    }
}

/**
 * De Windows Credential Manager (algemene inloggegevens, lokaal voor deze gebruiker). De aanroepen
 * gaan rechtstreeks naar `advapi32.dll` via JNA, net als de libmpv-koppeling: geen extra pakket en
 * geen PowerShell die de sleutel op de opdrachtregel zet. Alleen op Windows geladen.
 */
class WindowsCredentialVault(private val prefix: String = "Veyra/") : SecretVault {
    private val api: Advapi32Cred? = loadApi()

    private fun loadApi(): Advapi32Cred? = runCatching {
        if (!isWindows()) return null
        Native.load("Advapi32", Advapi32Cred::class.java)
    }.getOrNull()

    override fun get(key: String): String? {
        val library = api ?: return null
        val reference = PointerByReference()
        val ok = runCatching {
            library.CredReadW(WString(target(key)), CRED_TYPE_GENERIC, 0, reference)
        }.getOrDefault(false)
        if (!ok) return null
        val pointer = reference.value ?: return null
        return try {
            val credential = Credential(pointer)
            credential.read()
            val size = credential.credentialBlobSize
            val blob = credential.credentialBlob
            if (size <= 0 || blob == null) ""
            else String(blob.getByteArray(0, size), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { library.CredFree(pointer) }
        }
    }

    override fun put(key: String, value: String) {
        val library = api ?: return
        val bytes = value.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_BLOB_BYTES) {
            throw IllegalArgumentException("De sleutel is te lang voor de Windows Credential Manager.")
        }
        val targetMemory = wideString(target(key))
        val commentMemory = wideString("Veyra")
        val userMemory = wideString("Veyra")
        val blobMemory = Memory(maxOf(1, bytes.size).toLong())
        if (bytes.isNotEmpty()) blobMemory.write(0, bytes, 0, bytes.size)
        val credential = Credential()
        credential.flags = 0
        credential.type = CRED_TYPE_GENERIC
        credential.targetName = targetMemory
        credential.comment = commentMemory
        credential.lastWritten = 0L
        credential.credentialBlobSize = bytes.size
        credential.credentialBlob = blobMemory
        credential.persist = CRED_PERSIST_LOCAL_MACHINE
        credential.attributeCount = 0
        credential.attributes = null
        credential.targetAlias = null
        credential.userName = userMemory
        credential.write()
        val ok = library.CredWriteW(credential.pointer, 0)
        // De structurele wijzers wijzen naar deze JNA-buffers; houd ze tot na de aanroep bereikbaar.
        java.lang.ref.Reference.reachabilityFence(targetMemory)
        java.lang.ref.Reference.reachabilityFence(commentMemory)
        java.lang.ref.Reference.reachabilityFence(userMemory)
        java.lang.ref.Reference.reachabilityFence(blobMemory)
        java.lang.ref.Reference.reachabilityFence(credential)
        if (!ok) throw IllegalStateException("De Windows Credential Manager weigerde de sleutel (fout ${Native.getLastError()}).")
    }

    override fun delete(key: String) {
        val library = api ?: return
        runCatching { library.CredDeleteW(WString(target(key)), CRED_TYPE_GENERIC, 0) }
    }

    private fun target(key: String): String = "$prefix$key"

    private fun wideString(value: String): Memory =
        Memory((value.length + 1L) * Native.WCHAR_SIZE).also { it.setWideString(0, value) }

    /** De structuur `CREDENTIALW` uit `wincred.h`; veldvolgorde en uitlijning zijn die van Windows x64/x86. */
    @Structure.FieldOrder(
        "flags", "type", "targetName", "comment", "lastWritten", "credentialBlobSize",
        "credentialBlob", "persist", "attributeCount", "attributes", "targetAlias", "userName",
    )
    class Credential(pointer: Pointer? = null) : Structure(pointer) {
        @JvmField var flags: Int = 0
        @JvmField var type: Int = 0
        @JvmField var targetName: Pointer? = null
        @JvmField var comment: Pointer? = null
        @JvmField var lastWritten: Long = 0L
        @JvmField var credentialBlobSize: Int = 0
        @JvmField var credentialBlob: Pointer? = null
        @JvmField var persist: Int = 0
        @JvmField var attributeCount: Int = 0
        @JvmField var attributes: Pointer? = null
        @JvmField var targetAlias: Pointer? = null
        @JvmField var userName: Pointer? = null
    }

    internal interface Advapi32Cred : Library {
        fun CredReadW(targetName: WString, type: Int, flags: Int, credential: PointerByReference): Boolean
        fun CredWriteW(credential: Pointer, flags: Int): Boolean
        fun CredDeleteW(targetName: WString, type: Int, flags: Int): Boolean
        fun CredFree(buffer: Pointer)
    }

    companion object {
        private const val CRED_TYPE_GENERIC = 1
        private const val CRED_PERSIST_LOCAL_MACHINE = 2
        private const val MAX_BLOB_BYTES = 2560

        fun isWindows(): Boolean =
            System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT).startsWith("windows")

        /** Of de Credential Manager op dit systeem echt bruikbaar is (Windows en advapi32 geladen). */
        fun isAvailable(): Boolean = runCatching { WindowsCredentialVault().api != null }.getOrDefault(false)
    }
}

/**
 * Kiest de kluis voor het platform: Windows Credential Manager op Windows, anders een bestand
 * naast de app-gegevens. Faalt de Credential Manager onverwacht, dan valt hij terug op dat bestand
 * zodat de app altijd start.
 */
object SecretVaults {
    fun platform(dataDir: Path = AppPaths.dataDir()): SecretVault {
        if (WindowsCredentialVault.isAvailable()) {
            runCatching {
                val vault = WindowsCredentialVault()
                // Eén proefschrijving en -lezing, zodat een geblokkeerde Credential Manager niet pas
                // bij het bewaren van de TMDB-sleutel opvalt.
                val probe = "probe.${System.nanoTime()}"
                vault.put(probe, "1")
                val ok = vault.get(probe) == "1"
                vault.delete(probe)
                if (ok) return vault
            }
        }
        return FileSecretVault(dataDir.resolve("secrets.json"))
    }

    fun file(file: Path): SecretVault = FileSecretVault(file)
}

/** De sleutels die Veyra bewaart; één plek zodat een test of opschoning ze niet kan missen. */
object SecretKeys {
    const val TMDB_TOKEN = "tmdb.token"
    fun serverSecret(serverId: String): String = "server.$serverId"
    fun iptvPassword(providerId: String): String = "iptv.$providerId.password"
    const val OPEN_SUBTITLES = "subtitles.opensubtitles"
    const val SUBDL = "subtitles.subdl"
    const val SUBSOURCE = "subtitles.subsource"
    const val INTRODB = "introdb"
    const val PRIVACY_PIN = "privacy.pin"
    const val TRAKT_CLIENT_ID = "trakt.clientId"
    const val TRAKT_CLIENT_SECRET = "trakt.clientSecret"
    const val TRAKT_TOKEN = "trakt.token"
    const val SIMKL_CLIENT_ID = "simkl.clientId"
    const val SIMKL_TOKEN = "simkl.token"
    const val MDBLIST_API_KEY = "mdblist.apiKey"
    const val PODCAST_INDEX_KEY = "podcastindex.key"
    const val PODCAST_INDEX_SECRET = "podcastindex.secret"
    const val HUE_CREDENTIALS = "hue.credentials"
    const val KRONIX_TOKENS = "kronix.tokens"
}
