package com.veyra.windows.data.privacy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.credential.SecretKeys
import com.veyra.windows.data.credential.SecretVault
import com.veyra.windows.data.credential.SecretVaults
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProvider
import com.veyra.windows.data.personal.NowReminder
import com.veyra.windows.data.personal.SavedTitle
import com.veyra.windows.data.personal.WatchEvent
import com.veyra.windows.data.playback.WatchProgressEntry
import com.veyra.windows.data.servers.MediaServerAccount
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Locale
import kotlin.math.ceil

/**
 * Eén als privé gemarkeerde titel (Apple: `VeyraPrivacyGate.titlesKey` + `titleNamesKey`). Herkend op
 * genormaliseerde naam, zodat dezelfde film of serie overal verborgen is, ongeacht de bron.
 */
@Serializable
data class PrivacyTitle(
    val key: String,
    val title: String,
    val contentId: String? = null,
)

/** Wat Veyra aan privé-markeringen bewaart in `%APPDATA%\Veyra\privacy.json`. */
@Serializable
data class PrivacyState(
    val markedServerIds: List<String> = emptyList(),
    val markedProviderIds: List<String> = emptyList(),
    /** IPTV-categorieën en -zenders: `provider|lc|id`, `provider|ch|id` enz. */
    val markedItems: List<String> = emptyList(),
    val markedTitles: List<PrivacyTitle> = emptyList(),
    val markedCollections: List<String> = emptyList(),
) {
    val hasAny: Boolean
        get() = markedServerIds.isNotEmpty() || markedProviderIds.isNotEmpty() || markedItems.isNotEmpty() ||
            markedTitles.isNotEmpty() || markedCollections.isNotEmpty()
}

class PrivacyStore(val path: Path = AppPaths.dataDir().resolve("privacy.json")) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val lock = Any()

    var state: PrivacyState by mutableStateOf(load())
        private set

    private fun load(): PrivacyState = runCatching {
        if (!Files.exists(path)) return@runCatching PrivacyState()
        val parsed = json.decodeFromString<PrivacyState>(Files.readString(path))
        parsed.copy(
            markedServerIds = parsed.markedServerIds.filter { it.isNotBlank() }.distinct(),
            markedProviderIds = parsed.markedProviderIds.filter { it.isNotBlank() }.distinct(),
            markedItems = parsed.markedItems.filter { it.isNotBlank() }.distinct(),
            markedTitles = parsed.markedTitles
                .filter { it.key.isNotBlank() && it.title.isNotBlank() }
                .distinctBy { it.key },
            markedCollections = parsed.markedCollections.filter { it.isNotBlank() }.distinct(),
        )
    }.getOrElse { PrivacyState() }

    private fun update(transform: (PrivacyState) -> PrivacyState) {
        synchronized(lock) {
            val next = transform(state)
            if (next == state) return
            state = next
            persist(next)
        }
    }

    private fun persist(value: PrivacyState) {
        runCatching {
            Files.createDirectories(path.parent)
            val temp = path.resolveSibling("${path.fileName}.tmp")
            Files.writeString(temp, json.encodeToString(value))
            runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }
                .getOrElse {
                    Files.deleteIfExists(temp)
                    Files.writeString(path, json.encodeToString(value))
                }
        }
    }

    fun setServer(id: String, marked: Boolean) = update { current ->
        current.copy(markedServerIds = current.markedServerIds.toggled(id, marked))
    }

    fun setProvider(id: String, marked: Boolean) = update { current ->
        current.copy(markedProviderIds = current.markedProviderIds.toggled(id, marked))
    }

    fun setItem(providerId: String, kind: PrivacyItemKind, id: String, marked: Boolean) {
        val key = itemKey(providerId, kind, id)
        update { current -> current.copy(markedItems = current.markedItems.toggled(key, marked)) }
    }

    fun setTitle(title: String, marked: Boolean, contentId: String? = null) {
        val key = PrivacyGate.titleKey(title)
        if (key.isEmpty()) return
        update { current ->
            val without = current.markedTitles.filterNot { it.key == key }
            val next = if (marked) without + PrivacyTitle(key, title.trim(), contentId) else without
            current.copy(markedTitles = next.sortedBy { it.title.lowercase(Locale.ROOT) })
        }
    }

    fun setCollection(id: String, marked: Boolean) = update { current ->
        current.copy(markedCollections = current.markedCollections.toggled(id, marked))
    }

    fun clearMarkers() = update { PrivacyState() }

    private fun List<String>.toggled(value: String, on: Boolean): List<String> =
        if (on) (this + value).distinct() else this.filterNot { it == value }

    companion object {
        fun itemKey(providerId: String, kind: PrivacyItemKind, id: String): String = "$providerId|${kind.code}|$id"
    }
}

enum class PrivacyItemKind(val code: String) {
    LiveCategory("lc"),
    LiveChannel("ch"),
    VodCategory("vc"),
    SeriesCategory("sc"),
}

sealed interface PrivacyUnlockResult {
    data object Success : PrivacyUnlockResult
    data object Wrong : PrivacyUnlockResult
    data class TooManyAttempts(val seconds: Int) : PrivacyUnlockResult
}

/**
 * "Privé": bronnen, IPTV-categorieën, collecties en titels die je als privé markeert zijn voor
 * huisgenoten onzichtbaar zolang Veyra vergrendeld is. Met een pincode ontgrendel je tot je de app
 * sluit; de ontgrendeling hangt aan dit ene app-proces en wordt nergens bewaard, dus een volgende
 * start begint weer op slot. Naar de achtergrond gaan vergrendelt niet.
 *
 * De pincode staat als hash met zout in de [SecretVault] (op Windows de Windows Credential Manager),
 * nooit als tekst; de markeringen staan in `privacy.json`. Dit houdt toevallig meekijken tegen; het
 * is geen kluis tegen iemand die jouw ontgrendelde pc pakt.
 */
class PrivacyGate(
    val store: PrivacyStore = PrivacyStore(),
    private val vault: SecretVault = SecretVaults.platform(store.path.toAbsolutePath().parent),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    var unlocked by mutableStateOf(false)
        private set
    var pinPresent by mutableStateOf(readPin() != null)
        private set

    private val lock = Any()
    private var failedAttempts = 0
    private var blockedUntil: Long? = null

    val hasPIN: Boolean get() = pinPresent
    val hasAnyMarker: Boolean get() = store.state.hasAny

    /** Vergrendeld = er is een pincode en je hebt niet (meer) ontgrendeld; of er zijn markeringen zonder pincode. */
    val isLocked: Boolean
        get() = hasAnyMarker && (!hasPIN || !unlocked)

    /** Of inhoud achter de pincode wegblijft: deze sessie is nog niet ontgrendeld. */
    val hidesProtectedContent: Boolean get() = !unlocked

    /** De tweede factor kan alleen als de kluis de pincode-hash bewaart. */
    fun blockedSeconds(): Int {
        val until = blockedUntil ?: return 0
        val remaining = until - clock()
        return if (remaining > 0) ceil(remaining / 1000.0).toInt() else 0
    }

    fun setPIN(pin: String): Boolean {
        if (!pin.matches(Regex("\\d{4,8}"))) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = hash(pin, salt)
        val record = salt.toHex() + ":" + hash.toHex()
        runCatching { vault.put(SecretKeys.PRIVACY_PIN, record) }.getOrElse { return false }
        synchronized(lock) {
            failedAttempts = 0
            blockedUntil = null
        }
        pinPresent = true
        unlocked = true
        return true
    }

    fun unlock(pin: String): PrivacyUnlockResult {
        synchronized(lock) {
            val until = blockedUntil
            val now = clock()
            if (until != null && until > now) {
                return PrivacyUnlockResult.TooManyAttempts(ceil((until - now) / 1000.0).toInt())
            }
            blockedUntil = null
            val record = readPin() ?: run {
                failedAttempts = 0
                pinPresent = false
                unlocked = true
                return PrivacyUnlockResult.Success
            }
            val ok = verify(pin, record)
            if (ok) {
                failedAttempts = 0
                blockedUntil = null
                unlocked = true
                return PrivacyUnlockResult.Success
            }
            failedAttempts += 1
            if (failedAttempts >= MAX_ATTEMPTS) {
                blockedUntil = now + BLOCK_MS
                failedAttempts = 0
            }
            return PrivacyUnlockResult.Wrong
        }
    }

    fun lockNow() {
        unlocked = false
    }

    /** Verwijdert de pincode (alleen als je ontgrendeld bent). De markeringen blijven bewaard. */
    fun removePIN() {
        runCatching { vault.delete(SecretKeys.PRIVACY_PIN) }
        synchronized(lock) {
            failedAttempts = 0
            blockedUntil = null
        }
        pinPresent = false
        unlocked = false
    }

    /** Pincode vergeten: pincode én alle markeringen weg. Alles is daarna weer zichtbaar. */
    fun resetEverything() {
        removePIN()
        store.clearMarkers()
    }

    private fun readPin(): String? = runCatching { vault.get(SecretKeys.PRIVACY_PIN)?.takeIf { it.isNotBlank() } }.getOrNull()

    private fun verify(pin: String, record: String): Boolean {
        val parts = record.split(':')
        if (parts.size != 2) return false
        val salt = parts[0].hexToBytesOrNull() ?: return false
        val expected = parts[1].hexToBytesOrNull() ?: return false
        if (salt.size != 16 || expected.size != 32) return false
        return MessageDigest.isEqual(hash(pin, salt), expected)
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        digest.update(pin.toByteArray(Charsets.UTF_8))
        return digest.digest()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytesOrNull(): ByteArray? {
        if (length % 2 != 0) return null
        return runCatching {
            ByteArray(length / 2) { index -> substring(index * 2, index * 2 + 2).toInt(16).toByte() }
        }.getOrNull()
    }

    // Markeringen: bronnen

    fun isServerMarked(id: String): Boolean = id in store.state.markedServerIds
    fun isServerHidden(id: String): Boolean = isLocked && isServerMarked(id)
    fun setServer(id: String, marked: Boolean) = store.setServer(id, marked)

    fun isProviderMarked(id: String): Boolean = id in store.state.markedProviderIds
    fun isProviderHidden(id: String): Boolean = isLocked && isProviderMarked(id)
    fun setProvider(id: String, marked: Boolean) = store.setProvider(id, marked)

    // Markeringen: IPTV-categorieën en -zenders

    fun isItemMarked(providerId: String, kind: PrivacyItemKind, id: String): Boolean =
        PrivacyStore.itemKey(providerId, kind, id) in store.state.markedItems

    fun isItemHidden(providerId: String, kind: PrivacyItemKind, id: String): Boolean =
        isLocked && isItemMarked(providerId, kind, id)

    fun setItem(providerId: String, kind: PrivacyItemKind, id: String, marked: Boolean) =
        store.setItem(providerId, kind, id, marked)

    fun markedItems(providerId: String, kind: PrivacyItemKind): Set<String> {
        val prefix = "$providerId|${kind.code}|"
        return store.state.markedItems.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }.toSet()
    }

    fun isChannelHidden(channel: IptvChannel): Boolean {
        if (!isLocked) return false
        if (isProviderMarked(channel.providerId)) return true
        val category = channel.categoryId ?: channel.group ?: return false
        return isItemHidden(channel.providerId, PrivacyItemKind.LiveCategory, category)
    }

    // Markeringen: collecties

    fun isCollectionMarked(id: String): Boolean = id in store.state.markedCollections
    fun isCollectionHidden(id: String): Boolean = isLocked && isCollectionMarked(id)
    fun setCollection(id: String, marked: Boolean) = store.setCollection(id, marked)

    // Markeringen: titels

    fun isTitleMarked(title: String): Boolean {
        val key = titleKey(title)
        return key.isNotEmpty() && store.state.markedTitles.any { it.key == key }
    }

    fun isTitleHidden(title: String): Boolean = isLocked && isTitleMarked(title)

    fun setTitle(title: String, marked: Boolean, contentId: String? = null) = store.setTitle(title, marked, contentId)

    fun markedTitles(): List<PrivacyTitle> = store.state.markedTitles

    fun hidesItem(item: CatalogItem): Boolean = isTitleHidden(item.title)
    fun hidesSaved(saved: SavedTitle): Boolean = isTitleHidden(saved.title)
    fun hidesEvent(event: WatchEvent): Boolean =
        isTitleHidden(event.seriesTitle?.takeIf { it.isNotBlank() } ?: event.title) || isTitleHidden(event.title)
    fun hidesProgress(entry: WatchProgressEntry): Boolean =
        isTitleHidden(entry.queryTitle) || (entry.seriesTitle?.let { isTitleHidden(it) } == true)
    fun hidesReminder(reminder: NowReminder): Boolean = isTitleHidden(reminder.title)

    companion object {
        const val MAX_ATTEMPTS = 5
        const val BLOCK_MS = 30_000L

        /** Apple's `titleKey`: accenten en hoofdletters doen niet mee, alleen letters en cijfers tellen. */
        fun titleKey(title: String): String {
            val normalized = Normalizer.normalize(title, Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")
                .lowercase(Locale.ROOT)
            return normalized.filter { it.isLetterOrDigit() }
        }
    }
}

/** Filtert lijsten op wat nu privaat verborgen hoort te zijn; los van Compose, dus te toetsen. */
object PrivacyFilter {
    fun visibleAccounts(accounts: List<MediaServerAccount>, gate: PrivacyGate?): List<MediaServerAccount> =
        if (gate == null) accounts else accounts.filterNot { gate.isServerHidden(it.id) }

    fun visibleProviders(providers: List<IptvProvider>, gate: PrivacyGate?): List<IptvProvider> =
        if (gate == null) providers else providers.filterNot { gate.isProviderHidden(it.id) }

    fun visibleChannels(channels: List<IptvChannel>, gate: PrivacyGate?): List<IptvChannel> =
        if (gate == null) channels else channels.filterNot { gate.isChannelHidden(it) }

    fun visibleCatalog(items: List<CatalogItem>, gate: PrivacyGate?): List<CatalogItem> =
        if (gate == null) items else items.filterNot { gate.hidesItem(it) }

    fun visibleSaved(items: List<SavedTitle>, gate: PrivacyGate?): List<SavedTitle> =
        if (gate == null) items else items.filterNot { gate.hidesSaved(it) }

    fun visibleEvents(items: List<WatchEvent>, gate: PrivacyGate?): List<WatchEvent> =
        if (gate == null) items else items.filterNot { gate.hidesEvent(it) }

    fun visibleProgress(items: List<WatchProgressEntry>, gate: PrivacyGate?): List<WatchProgressEntry> =
        if (gate == null) items else items.filterNot { gate.hidesProgress(it) }

    fun visibleReminders(items: List<NowReminder>, gate: PrivacyGate?): List<NowReminder> =
        if (gate == null) items else items.filterNot { gate.hidesReminder(it) }
}
