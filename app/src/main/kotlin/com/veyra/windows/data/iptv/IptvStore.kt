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
    /** Losse zenders die de kijker heeft verborgen (Apple: `IPTVProviderPreferences.hiddenLiveChannelIDs`). */
    val hiddenChannelIds: List<String> = emptyList(),
    /** Eigen zendernamen per kanaal-ID (Apple: `ChannelNameOverrideStore`). */
    val channelNames: Map<String, String> = emptyMap(),
    /** Eigen logo's per kanaal-ID (Apple: `ChannelLogoOverrideStore`). */
    val channelLogos: Map<String, String> = emptyMap(),
    val lastChannelId: String? = null,
    val multiviewChannelIds: List<String> = emptyList(),
    /** Verborgen film- en seriecategorieën ("provider:categorie"); los van de zenders, want de nummers kunnen gelijk zijn. */
    val hiddenFilmCategories: List<String> = emptyList(),
    val hiddenSeriesCategories: List<String> = emptyList(),
    /** Live-uitzendingen die je lang genoeg zag (Apple: `VeyraSeenBroadcasts`), zodat GEMIST ze overslaat. */
    val seenBroadcasts: List<SeenBroadcast> = emptyList(),
) {
    fun hiddenCategories(kind: IptvVodKind): List<String> = when (kind) {
        IptvVodKind.Films -> hiddenFilmCategories
        IptvVodKind.Series -> hiddenSeriesCategories
    }
}

/** De twee videotheken van een Xtream-aanbieder. */
enum class IptvVodKind { Films, Series }

/** Zuivere regels voor een koperende IPTV-aanbieder (Apple: `IPTVProviderSettingsCopy`). */
object IptvProviderCopy {
    /**
     * "Naam" wordt "Naam2", en als die er al is "Naam3". Een kopie van "Naam2" heet "Naam3", niet
     * "Naam22" (Apple's `suggestedName`).
     */
    fun suggestedName(name: String, existing: Set<String>): String {
        val taken = existing.map { it.lowercase() }.toSet()
        // "Kanaal 24" houdt zijn naam en krijgt er met een spatie een nummer achter; "Naam2" wordt
        // "Naam3", tenzij de naam zelf al vrij is. Precies Apple's `suggestedName`.
        var base = name
        while (base.lastOrNull()?.isDigit() == true) base = base.dropLast(1)
        if (base.isEmpty() || base.lowercase() !in taken) base = name
        val gap = if (base.lastOrNull()?.isDigit() == true) " " else ""
        var n = 2
        while ("$base$gap$n".lowercase() in taken) n += 1
        return "$base$gap$n"
    }

    /**
     * De nieuwe staat na het dupliceren van [sourceId] als [newId]: de provider erbij, en de
     * favorieten, recente zenders, multiview, mappen en verborgen categorieën van de bron ook
     * onder het nieuwe id (de zender-id's zijn `xt-<provider>-…` of `m3u-<provider>-…`).
     */
    fun duplicate(
        current: IptvPersistedState,
        sourceId: String,
        newId: String = UUID.randomUUID().toString(),
    ): IptvPersistedState? {
        val original = current.providers.firstOrNull { it.id == sourceId } ?: return null
        if (current.providers.size >= IptvStore.MAX_PROVIDERS) return null
        val existing = current.providers.map { it.name.ifBlank { it.displayName } }.toSet()
        val copy = original.copy(
            id = newId,
            name = suggestedName(original.name.ifBlank { original.displayName }, existing),
        )
        fun mapId(channelId: String): String? = when {
            channelId.startsWith("xt-$sourceId-") -> "xt-$newId-" + channelId.removePrefix("xt-$sourceId-")
            channelId.startsWith("m3u-$sourceId-") -> "m3u-$newId-" + channelId.removePrefix("m3u-$sourceId-")
            else -> null
        }
        fun mapped(list: List<String>): List<String> = list + list.mapNotNull { mapId(it) }
        fun mappedCategories(keys: List<String>): List<String> =
            keys + keys.filter { it.startsWith("$sourceId:") }.map { "$newId:${it.removePrefix("$sourceId:")}" }
        fun mappedMap(source: Map<String, String>): Map<String, String> {
            val copied = source.mapNotNull { (key, value) -> mapId(key)?.let { it to value } }.toMap()
            return source + copied
        }
        val copiedFolders = current.folders.mapNotNull { folder ->
            val ids = folder.channelIds.mapNotNull { mapId(it) }
            if (ids.isEmpty()) null else folder.copy(id = UUID.randomUUID().toString(), channelIds = ids)
        }
        return current.copy(
            providers = current.providers + copy,
            favoriteChannelIds = mapped(current.favoriteChannelIds),
            recentChannelIds = mapped(current.recentChannelIds).distinct().take(IptvStore.MAX_RECENT),
            multiviewChannelIds = mapped(current.multiviewChannelIds).distinct().take(IptvStore.MAX_MULTIVIEW),
            folders = (current.folders + copiedFolders).take(LiveFolders.MAX_FOLDERS),
            hiddenCategories = mappedCategories(current.hiddenCategories),
            hiddenFilmCategories = mappedCategories(current.hiddenFilmCategories),
            hiddenSeriesCategories = mappedCategories(current.hiddenSeriesCategories),
            hiddenChannelIds = mapped(current.hiddenChannelIds),
            channelNames = mappedMap(current.channelNames),
            channelLogos = mappedMap(current.channelLogos),
        )
    }
}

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

    /** Geziene uitzendingen als het kijkgeheugen uit staat: dan komt er niets op de pc te staan. */
    private var sessionSeen: List<SeenBroadcast> = emptyList()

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
                    hiddenChannelIds = parsed.hiddenChannelIds.distinct(),
                    channelNames = parsed.channelNames.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() },
                    channelLogos = parsed.channelLogos.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() },
                    followedTitles = parsed.followedTitles.distinct(),
                    seenBroadcasts = SeenBroadcastRule.merged(listOf(parsed.seenBroadcasts), System.currentTimeMillis()),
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
            hiddenFilmCategories = current.hiddenFilmCategories.filterNot { it.startsWith("$id:") },
            hiddenSeriesCategories = current.hiddenSeriesCategories.filterNot { it.startsWith("$id:") },
            hiddenChannelIds = current.hiddenChannelIds.filterNot { it.isChannelOf(id) },
            channelNames = current.channelNames.filterKeys { !it.isChannelOf(id) },
            channelLogos = current.channelLogos.filterKeys { !it.isChannelOf(id) },
            lastChannelId = current.lastChannelId?.takeUnless { it.isChannelOf(id) },
        )
    }

    /**
     * Maakt een tweede aanbieder met dezelfde gegevens en alles wat bij de eerste is ingesteld:
     * favorieten, recente zenders, mappen, verborgen categorieën en de laatst bekeken zender
     * (Apple: `IPTVConfigurationStore.duplicateProvider`). De kopie krijgt een nieuw id en een
     * naam als "Naam2". Geeft de nieuwe aanbieder terug, of null als de bron niet bestaat of
     * het maximum aan aanbieders is bereikt.
     */
    fun duplicateProvider(id: String): IptvProvider? {
        var copy: IptvProvider? = null
        update { current ->
            val next = IptvProviderCopy.duplicate(current, id) ?: return@update current
            copy = next.providers.lastOrNull()
            next
        }
        return copy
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

    /** De uitzendingen die je zag, uit het geheugen en (met kijkgeheugen aan) van schijf. */
    fun seenBroadcasts(now: Long = System.currentTimeMillis()): List<SeenBroadcast> =
        SeenBroadcastRule.merged(listOf(sessionSeen, state.seenBroadcasts), now)

    /**
     * Legt vast dat je deze uitzending zag (Apple: `VeyraSeenBroadcasts.record`). Met [persist]
     * uit blijft het alleen in het geheugen; een privé-titel komt er nooit in.
     */
    fun recordSeenBroadcast(
        programme: IptvProgramme,
        watchedSeconds: Long,
        persist: Boolean,
        privateTitle: Boolean = false,
        now: Long = System.currentTimeMillis(),
    ) {
        if (privateTitle) return
        if (!SeenBroadcastRule.counts(watchedSeconds, programme.end - programme.start)) return
        val key = SeenBroadcastRule.key(programme.title)
        if (key.isEmpty()) return
        val entry = SeenBroadcast(
            key = key,
            start = programme.start,
            end = programme.end,
            season = programme.season,
            episode = programme.episode,
            subtitle = programme.subtitle.takeIf { it.isNotBlank() },
        )
        if (!persist) {
            sessionSeen = SeenBroadcastRule.merged(listOf(listOf(entry), sessionSeen), now)
            return
        }
        update { current ->
            current.copy(seenBroadcasts = SeenBroadcastRule.merged(listOf(listOf(entry), current.seenBroadcasts), now))
        }
    }

    /** Hoort bij "kijkgeheugen wissen" (Apple: `VeyraSeenBroadcasts.clear`). */
    fun clearSeenBroadcasts() {
        sessionSeen = emptyList()
        update { current ->
            if (current.seenBroadcasts.isEmpty()) current else current.copy(seenBroadcasts = emptyList())
        }
    }

    // Verborgen categorieën

    fun toggleHiddenCategory(providerId: String, categoryId: String) {
        val key = "$providerId:$categoryId"
        update { current ->
            val next = if (key in current.hiddenCategories) current.hiddenCategories - key
            else current.hiddenCategories + key
            current.copy(hiddenCategories = next)
        }
    }

    fun setCategoriesHidden(kind: IptvVodKind, providerId: String, categoryIds: List<String>, hidden: Boolean) {
        val keys = categoryIds.map { "$providerId:$it" }
        update { current ->
            val before = current.hiddenCategories(kind)
            val next = if (hidden) (before + keys).distinct() else before - keys.toSet()
            when (kind) {
                IptvVodKind.Films -> current.copy(hiddenFilmCategories = next)
                IptvVodKind.Series -> current.copy(hiddenSeriesCategories = next)
            }
        }
    }

    fun isCategoryHidden(providerId: String, categoryId: String): Boolean =
        "$providerId:$categoryId" in state.hiddenCategories

    // Verborgen zenders (Apple: `IPTVProviderPreferences.hiddenLiveChannelIDs`)

    fun toggleHiddenChannel(channelId: String) {
        update { current ->
            val next = if (channelId in current.hiddenChannelIds) current.hiddenChannelIds - channelId
            else current.hiddenChannelIds + channelId
            current.copy(hiddenChannelIds = next)
        }
    }

    fun setChannelHidden(channelId: String, hidden: Boolean) {
        update { current ->
            val exists = channelId in current.hiddenChannelIds
            when {
                hidden && !exists -> current.copy(hiddenChannelIds = current.hiddenChannelIds + channelId)
                !hidden && exists -> current.copy(hiddenChannelIds = current.hiddenChannelIds - channelId)
                else -> current
            }
        }
    }

    fun isChannelHidden(channelId: String): Boolean = channelId in state.hiddenChannelIds

    // Eigen zendernamen en logo's (Apple: `ChannelNameOverrideStore`, `ChannelLogoOverrideStore`)

    fun setChannelName(channelId: String, name: String) = update { current ->
        val cleaned = name.trim()
        if (cleaned.isEmpty()) current.copy(channelNames = current.channelNames - channelId)
        else current.copy(channelNames = current.channelNames + (channelId to cleaned))
    }

    fun clearChannelName(channelId: String) = update { current ->
        current.copy(channelNames = current.channelNames - channelId)
    }

    fun channelNameOverride(channelId: String): String? = state.channelNames[channelId]

    fun setChannelLogo(channelId: String, url: String) = update { current ->
        val cleaned = url.trim()
        if (cleaned.isEmpty()) current.copy(channelLogos = current.channelLogos - channelId)
        else current.copy(channelLogos = current.channelLogos + (channelId to cleaned))
    }

    fun clearChannelLogo(channelId: String) = update { current ->
        current.copy(channelLogos = current.channelLogos - channelId)
    }

    fun channelLogoOverride(channelId: String): String? = state.channelLogos[channelId]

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
