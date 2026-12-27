package com.veyra.windows.data.iptv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.credential.SecretKeys
import com.veyra.windows.data.credential.SecretVault
import com.veyra.windows.data.credential.SecretVaults
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermission
import java.util.UUID

/** Alles wat Veyra over Live TV bewaart (Apple: `IPTVConfigurationStore` + `LiveTVFavoritesStore` + `LiveStore`). */
@Serializable
data class IptvPersistedState(
    val providers: List<IptvProvider> = emptyList(),
    val favoriteChannelIds: List<String> = emptyList(),
    val recentChannelIds: List<String> = emptyList(),
    val folders: List<LiveFolder> = emptyList(),
    val watchedAirings: List<String> = emptyList(),
    val followedTitles: List<String> = emptyList(),
    val hiddenCategories: List<String> = emptyList(),
    val lastChannelId: String? = null,
    val multiviewChannelIds: List<String> = emptyList(),
)

/**
 * Bewaart IPTV-providers, favorieten, recente zenders, mappen, gevolgde titels en bekeken uitzendingen
 * in `%APPDATA%\Veyra\iptv.json`. Het wachtwoord van een Xtream-provider staat in de [SecretVault]
 * (op Windows de Windows Credential Manager); de rest van het bestand bevat geen wachtwoorden.
 */
class IptvStore(
    val path: Path = AppPaths.dataDir().resolve("iptv.json"),
    private val vault: SecretVault = SecretVaults.platform(path.toAbsolutePath().parent),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val lock = Any()

    var state: IptvPersistedState by mutableStateOf(load())
        private set

    private fun load(): IptvPersistedState {
        var migrated = false
        val loaded = runCatching {
            if (!Files.exists(path)) IptvPersistedState()
            else {
                val parsed = json.decodeFromString<IptvPersistedState>(Files.readString(path))
                parsed.copy(
                    providers = parsed.providers.take(MAX_PROVIDERS).map { provider ->
                        val stored = vault.get(SecretKeys.iptvPassword(provider.id))?.takeIf { it.isNotEmpty() }
                        val password = when {
                            stored != null -> stored
                            provider.password.isNotEmpty() -> {
                                runCatching { vault.put(SecretKeys.iptvPassword(provider.id), provider.password) }
                                migrated = true
                                provider.password
                            }
                            else -> ""
                        }
                        provider.copy(password = password)
                    },
                    favoriteChannelIds = parsed.favoriteChannelIds.distinct(),
                    recentChannelIds = parsed.recentChannelIds.distinct().take(MAX_RECENT),
                    multiviewChannelIds = parsed.multiviewChannelIds.distinct().take(MAX_MULTIVIEW),
                    hiddenCategories = parsed.hiddenCategories.distinct(),
                    followedTitles = parsed.followedTitles.distinct(),
                )
            }
        }.getOrElse { IptvPersistedState() }
        if (migrated) runCatching { persist(loaded) }
        return loaded
    }

    private fun update(transform: (IptvPersistedState) -> IptvPersistedState) {
        synchronized(lock) {
            val next = transform(state)
            if (next == state) return
            syncSecrets(state.providers, next.providers)
            state = next
            persist(next)
        }
    }

    /** Zet de wachtwoorden van de providers in de kluis en ruimt die van verwijderde providers op. */
    private fun syncSecrets(previous: List<IptvProvider>, next: List<IptvProvider>) {
        val keep = next.map { it.id }.toSet()
        previous.filterNot { it.id in keep }.forEach { provider ->
            runCatching { vault.delete(SecretKeys.iptvPassword(provider.id)) }
        }
        next.forEach { provider ->
            runCatching {
                if (provider.password.isNotEmpty()) vault.put(SecretKeys.iptvPassword(provider.id), provider.password)
                else vault.delete(SecretKeys.iptvPassword(provider.id))
            }
        }
    }

    private fun persist(value: IptvPersistedState) {
        val sanitized = value.copy(providers = value.providers.map { it.copy(password = "") })
        runCatching {
            Files.createDirectories(path.parent)
            val temp = path.resolveSibling("${path.fileName}.tmp")
            Files.writeString(temp, json.encodeToString(sanitized))
            restrictPermissions(temp)
            runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }
                .getOrElse {
                    Files.deleteIfExists(temp)
                    Files.writeString(path, json.encodeToString(sanitized))
                }
            restrictPermissions(path)
        }
    }

    private fun restrictPermissions(file: Path) {
        runCatching {
            if (Files.getFileStore(file).supportsFileAttributeView(java.nio.file.attribute.PosixFileAttributeView::class.java)) {
                Files.setPosixFilePermissions(file, setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE))
            }
        }
    }

    // Providers

    fun providers(): List<IptvProvider> = state.providers

    fun enabledProviders(): List<IptvProvider> = state.providers.filter { it.enabled }

    fun provider(id: String): IptvProvider? = state.providers.firstOrNull { it.id == id }

    fun addProvider(provider: IptvProvider) {
        update { current ->
            val cleaned = provider.copy(name = provider.name.trim())
            val list = if (current.providers.any { it.id == cleaned.id }) {
                current.providers.map { if (it.id == cleaned.id) cleaned else it }
            } else {
                (current.providers + cleaned).take(MAX_PROVIDERS)
            }
            current.copy(providers = list)
        }
    }

    fun removeProvider(id: String) = update { current ->
        current.copy(
            providers = current.providers.filterNot { it.id == id },
            favoriteChannelIds = current.favoriteChannelIds.filterNot { it.isChannelOf(id) },
            recentChannelIds = current.recentChannelIds.filterNot { it.isChannelOf(id) },
            multiviewChannelIds = current.multiviewChannelIds.filterNot { it.isChannelOf(id) },
            folders = current.folders.map { folder ->
                folder.copy(channelIds = folder.channelIds.filterNot { it.isChannelOf(id) })
            },
            hiddenCategories = current.hiddenCategories.filterNot { it.startsWith("$id:") },
            lastChannelId = current.lastChannelId?.takeUnless { it.isChannelOf(id) },
        )
    }

    fun setProviderEnabled(id: String, enabled: Boolean) = update { current ->
        current.copy(providers = current.providers.map { if (it.id == id) it.copy(enabled = enabled) else it })
    }

    private fun String.isChannelOf(providerId: String): Boolean =
        startsWith("m3u-$providerId-") || startsWith("xt-$providerId-")

    // Favorieten en recente zenders

    fun toggleFavoriteChannel(id: String) = update { current ->
        val next = if (id in current.favoriteChannelIds) current.favoriteChannelIds - id
        else current.favoriteChannelIds + id
        current.copy(favoriteChannelIds = next)
    }

    fun setFavoriteChannels(ids: List<String>) = update { current ->
        current.copy(favoriteChannelIds = ids.distinct())
    }

    fun moveFavorite(from: Int, to: Int) = update { current ->
        current.copy(favoriteChannelIds = current.favoriteChannelIds.moved(from, to))
    }

    fun rememberChannel(id: String) = update { current ->
        current.copy(
            recentChannelIds = (listOf(id) + current.recentChannelIds.filterNot { it == id }).take(MAX_RECENT),
            lastChannelId = id,
        )
    }

    // Eigen mappen

    fun addFolder(title: String, channelIds: List<String> = emptyList()): LiveFolder? {
        val clean = LiveFolders.canAdd(state.folders, title) ?: return null
        val folder = LiveFolder(
            id = UUID.randomUUID().toString(),
            title = clean,
            channelIds = channelIds.distinct().take(LiveFolders.MAX_CHANNELS),
        )
        update { current -> current.copy(folders = current.folders + folder) }
        return folder
    }

    fun removeFolder(id: String) = update { current ->
        current.copy(folders = current.folders.filterNot { it.id == id })
    }

    fun renameFolder(id: String, title: String): Boolean {
        val clean = LiveFolders.canRename(state.folders, id, title) ?: return false
        update { current ->
            current.copy(folders = current.folders.map { if (it.id == id) it.copy(title = clean) else it })
        }
        return true
    }

    fun toggleFolderChannel(folderId: String, channelId: String) = update { current ->
        current.copy(folders = current.folders.map { folder ->
            if (folder.id != folderId) folder
            else if (channelId in folder.channelIds) folder.copy(channelIds = folder.channelIds - channelId)
            else if (folder.channelIds.size >= LiveFolders.MAX_CHANNELS) folder
            else folder.copy(channelIds = folder.channelIds + channelId)
        })
    }

    fun setFolderChannels(folderId: String, channelIds: List<String>) = update { current ->
        current.copy(folders = current.folders.map { folder ->
            if (folder.id != folderId) folder else folder.copy(channelIds = channelIds.distinct().take(LiveFolders.MAX_CHANNELS))
        })
    }

    fun moveFolderChannel(folderId: String, channelId: String, delta: Int) = update { current ->
        current.copy(folders = current.folders.map { folder ->
            if (folder.id != folderId) return@map folder
            val list = folder.channelIds.toMutableList()
            val index = list.indexOf(channelId)
            val target = index + delta
            if (index < 0 || target !in list.indices) folder
            else {
                list.removeAt(index)
                list.add(target, channelId)
                folder.copy(channelIds = list)
            }
        })
    }

    fun moveFolder(index: Int, to: Int) = update { current ->
        current.copy(folders = current.folders.moved(index, to))
    }

    // Gevolgde titels en bekeken uitzendingen

    fun toggleFollowedTitle(title: String) = update { current ->
        val key = GuideLogic.followKey(title)
        if (key.isEmpty()) return@update current
        val exists = current.followedTitles.any { GuideLogic.followKey(it) == key }
        current.copy(
            followedTitles = if (exists) current.followedTitles.filterNot { GuideLogic.followKey(it) == key }
            else current.followedTitles + title.trim(),
        )
    }

    fun isFollowed(title: String): Boolean {
        val key = GuideLogic.followKey(title)
        return key.isNotEmpty() && state.followedTitles.any { GuideLogic.followKey(it) == key }
    }

    fun markAiringWatched(key: String) = update { current ->
        if (key in current.watchedAirings) current
        else current.copy(watchedAirings = (current.watchedAirings + key).takeLast(MAX_WATCHED_AIRINGS))
    }

    fun isAiringWatched(key: String): Boolean = key in state.watchedAirings

    // Verborgen categorieën

    fun toggleHiddenCategory(providerId: String, categoryId: String) {
        val key = "$providerId:$categoryId"
        update { current ->
            val next = if (key in current.hiddenCategories) current.hiddenCategories - key
            else current.hiddenCategories + key
            current.copy(hiddenCategories = next)
        }
    }

    fun isCategoryHidden(providerId: String, categoryId: String): Boolean =
        "$providerId:$categoryId" in state.hiddenCategories

    // Multiview

    fun setMultiview(channelIds: List<String>) = update { current ->
        current.copy(multiviewChannelIds = channelIds.distinct().take(MAX_MULTIVIEW))
    }

    fun toggleMultiview(channelId: String) = update { current ->
        val next = if (channelId in current.multiviewChannelIds) current.multiviewChannelIds - channelId
        else (current.multiviewChannelIds + channelId).take(MAX_MULTIVIEW)
        current.copy(multiviewChannelIds = next)
    }

    fun clearMultiview() = update { current -> current.copy(multiviewChannelIds = emptyList()) }

    private fun <T> List<T>.moved(from: Int, to: Int): List<T> {
        if (from !in indices || to !in indices || from == to) return this
        val list = toMutableList()
        val item = list.removeAt(from)
        list.add(to, item)
        return list
    }

    companion object {
        const val MAX_PROVIDERS = 12
        const val MAX_RECENT = 40
        const val MAX_MULTIVIEW = 4
        const val MAX_WATCHED_AIRINGS = 500
    }
}
