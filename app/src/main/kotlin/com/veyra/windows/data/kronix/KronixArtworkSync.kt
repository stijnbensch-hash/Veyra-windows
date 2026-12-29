package com.veyra.windows.data.kronix

import com.veyra.windows.data.artwork.ArtworkOverrideStore
import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.artwork.ArtworkType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.nio.file.Files
import java.nio.file.Path

/**
 * Eigen artwork per titel (poster, achtergrond, kaart, clearlogo) gaat twee kanten op, net als
 * favorieten en cijfers (Apple: `KronixArtworkSync`, `Shared/Kronix/KronixArtworkSync.swift`).
 *
 * Bij Kronix is dat een bibliotheekrij `artwork` (sleutel `tmdb:movie:N` of `tmdb:tv:N`) met de
 * velden `poster`, `backdrop`, `card` en `logo`: een TMDB-bestandsnaam zonder extensie, of
 * `c:<hash>` voor een eigen afbeelding op de server van Kronix. Op Windows staat een keuze als
 * opslagsleutel `movie:603#backdrop` met een TMDB-pad of volledig adres.
 *
 * Wat niet in Kronix past blijft alleen op dit toestel: een eigen webadres of fanart.tv-logo
 * (Kronix bewaart geen adressen). Een eigen afbeelding van Kronix (`c:<hash>`) komt als adres
 * binnen en gaat zo ook terug.
 *
 * Bij een verschil wint Kronix, behalve voor een lokale keuze die niet naar Kronix kan en waarbij
 * Kronix niets nieuws had (of de titel nog nooit gesynchroniseerd was).
 */
class KronixArtworkSync(
    private val api: KronixApi,
    private val artwork: ArtworkOverrideStore,
    private val outbox: KronixOutbox,
    private val statePath: Path,
    private val clock: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope,
    private val active: () -> Boolean = { true },
    private val onQueued: () -> Unit = {},
) {
    @Serializable
    private data class SyncState(
        val synced: List<String> = emptyList(),
        val lastSeen: Map<String, Map<String, String>> = emptyMap(),
    )

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val mutex = Mutex()

    /** Wat Kronix per titel kent (veld → waarde), na de laatste ronde en de wijzigingen die nog onderweg zijn. */
    private var known: Map<String, Map<String, String>> = emptyMap()

    /**
     * Wat er op dit toestel zelf stond bij de vorige ronde (na het binnenhalen van Kronix). Alleen
     * een titel die hier eerst stond en nu helemaal weg is, is door de gebruiker teruggezet en gaat
     * bij Kronix weg. Een keuze van Kronix die dit toestel niet kon bewaren (en dus nooit hier
     * stond) wordt nooit weggehaald: Kronix is het hoofd.
     */
    private var lastLocal: Map<String, Map<String, String>> = emptyMap()
    private var synced: Set<String> = emptySet()
    /** Wat Kronix per titel had bij de laatste ronde, bewaard over een herstart heen (zie [pull]). */
    private var lastSeen: Map<String, Map<String, String>> = emptyMap()

    @Volatile
    private var loaded = false

    @Volatile
    private var applying = false

    init {
        runCatching {
            if (Files.exists(statePath)) {
                val stored = json.decodeFromString<SyncState>(Files.readString(statePath))
                synced = stored.synced.toSet()
                lastSeen = stored.lastSeen
            }
        }
    }

    // MARK: - Ronde

    /** Uit de ronde van de controller: eerst lezen, dan wat alleen hier staat versturen. */
    suspend fun cycle() {
        mutex.withLock {
            pull()
            if (!active()) return
            val changes = diff()
            if (changes.isEmpty()) return
            api.pushLibrary(changes)
            apply(changes)
        }
    }

    /** Live: alleen de artwork opnieuw lezen (na een wijziging van een ander toestel). */
    suspend fun refresh() {
        mutex.withLock { pull() }
    }

    private suspend fun pull() {
        val rows = api.libraryRows("artwork")
        val pending = outbox.pendingLibrary().filter { it.kind == "artwork" }.mapTo(HashSet()) { it.contentID }
        val remote = HashMap<String, Map<String, String>>()
        for (row in rows) {
            if (canonicalKeyForContentID(row.contentID) == null) continue
            val objectValue = runCatching { JSONObject(row.valueJSON) }.getOrNull() ?: continue
            val values = HashMap<String, String>()
            for ((name, _) in FIELDS) {
                val value = objectValue.opt(name) as? String
                if (!value.isNullOrEmpty()) values[name] = value
            }
            if (values.isNotEmpty()) remote[row.contentID] = values
        }

        val toSet = LinkedHashMap<String, String>()
        val toClear = ArrayList<String>()
        for ((contentID, values) in remote) {
            if (contentID in pending) continue
            val canonical = canonicalKeyForContentID(contentID) ?: continue
            for ((name, type) in FIELDS) {
                val local = artwork.override(canonical, type)
                val value = values[name]
                if (value != null) {
                    if (local != null && remoteValue(local) == value) continue
                    if (local != null && remoteValue(local) == null) {
                        // Een eigen webadres of fanart.tv-logo kan niet naar Kronix. Het blijft staan
                        // als de titel nog nooit gesynchroniseerd was, en ook als Kronix zelf niets
                        // veranderde sinds we het laatst lazen (ook niet over een herstart heen):
                        // anders zette elke ronde, en elke start, de waarde van Kronix terug over de
                        // keuze in de app. Alleen een nieuwe keuze bij Kronix (bijvoorbeeld op de
                        // website) wint.
                        if (contentID !in synced) continue
                        if (lastSeen[contentID]?.get(name) == value) continue
                    }
                    overridePathFor(type, value)?.let { path ->
                        toSet[ArtworkOverrideStore.storageKey(canonical, type)] = path
                    }
                } else if (local != null && contentID in synced && remoteValue(local) != null) {
                    // Elders weggehaald (terug naar automatisch).
                    toClear += ArtworkOverrideStore.storageKey(canonical, type)
                }
            }
        }
        // Een titel die Kronix niet meer kent maar wel eerder gesynchroniseerd was: elders helemaal teruggezet.
        for (contentID in synced) {
            if (remote[contentID] != null || contentID in pending) continue
            val canonical = canonicalKeyForContentID(contentID) ?: continue
            for ((_, type) in FIELDS) {
                val local = artwork.override(canonical, type)
                if (local != null && remoteValue(local) != null) {
                    toClear += ArtworkOverrideStore.storageKey(canonical, type)
                }
            }
        }
        if (toSet.isNotEmpty() || toClear.isNotEmpty()) {
            applying = true
            try {
                artwork.applyBatch(toSet, toClear)
            } finally {
                applying = false
            }
        }
        known = remote
        lastLocal = localDesired()
        loaded = true
        synced = remote.keys.toSet()
        lastSeen = remote
        persistState()
    }

    // MARK: - Wijzigingen op dit toestel

    /**
     * Een eigen keuze op dit toestel ("Ander beeld" of "Gebruik automatisch"). De wachtrij van de
     * controller bewaart de laatste wijziging per titel; de ronde verstuurt hem.
     */
    fun onLocalChanged() {
        if (applying || !loaded || !active()) return
        scope.launch {
            mutex.withLock {
                if (applying || !loaded || !active()) return@withLock
                val changes = diff()
                if (changes.isEmpty()) return@withLock
                apply(changes)
                outbox.addLibrary(changes)
                onQueued()
            }
        }
    }

    /** Wat Kronix nog niet heeft: nieuwe of gewijzigde keuzes, en titels waarvan alles is teruggezet. */
    private fun diff(): List<KronixLibraryChange> {
        val local = localDesired()
        val previous = lastLocal
        val now = clock()
        val changes = ArrayList<KronixLibraryChange>()
        for ((contentID, values) in local) {
            // Begin bij wat Kronix heeft en leg de keuzes van dit toestel erover. Een veld dat dit
            // toestel niet kent of niet kon bewaren (bijvoorbeeld een achtergrond van de website)
            // blijft zo staan; alleen een veld dat hier eerst stond en nu is teruggezet gaat weg.
            val remoteBefore = known[contentID] ?: emptyMap()
            val merged = remoteBefore.toMutableMap()
            for ((name, _) in FIELDS) {
                val value = values[name]
                if (value != null) {
                    merged[name] = value
                } else if (previous[contentID]?.containsKey(name) == true) {
                    merged.remove(name)
                }
            }
            if (merged == remoteBefore) continue
            if (merged.isEmpty()) {
                changes += KronixLibraryChange(
                    kind = "artwork",
                    contentID = contentID,
                    title = "",
                    score = null,
                    updatedAt = now,
                    deleted = true,
                    itemKey = contentID,
                    valueJSON = null,
                )
            } else {
                changes += KronixLibraryChange(
                    kind = "artwork",
                    contentID = contentID,
                    title = "",
                    score = null,
                    updatedAt = now,
                    deleted = false,
                    itemKey = contentID,
                    valueJSON = JSONObject().apply {
                        for ((name, value) in merged) put(name, value)
                    }.toString(),
                )
            }
        }
        // Een titel die hier helemaal is teruggezet (hij stond hier eerst en nu niet meer) gaat ook
        // bij Kronix weg. Een titel die dit toestel nooit had, haalt het niet weg.
        for (contentID in known.keys) {
            if (local[contentID] == null && contentID in synced && previous[contentID] != null) {
                changes += KronixLibraryChange(
                    kind = "artwork",
                    contentID = contentID,
                    title = "",
                    score = null,
                    updatedAt = now,
                    deleted = true,
                    itemKey = contentID,
                    valueJSON = null,
                )
            }
        }
        lastLocal = local
        return changes
    }

    /** Houdt [known] bij voor wat onderweg is naar Kronix, zodat het niet dubbel verstuurd wordt. */
    private fun apply(changes: List<KronixLibraryChange>) {
        val nextKnown = known.toMutableMap()
        for (change in changes) {
            if (change.deleted) {
                nextKnown.remove(change.contentID)
                continue
            }
            val objectValue = runCatching { JSONObject(change.valueJSON ?: "") }.getOrNull() ?: continue
            val values = HashMap<String, String>()
            for ((name, _) in FIELDS) {
                val value = objectValue.opt(name) as? String
                if (!value.isNullOrEmpty()) values[name] = value
            }
            nextKnown[change.contentID] = values
        }
        known = nextKnown
        synced = synced + known.keys
        persistState()
    }

    /** De lokale keuzes die naar Kronix kunnen, per titel. */
    private fun localDesired(): Map<String, Map<String, String>> {
        val result = HashMap<String, MutableMap<String, String>>()
        val typeByName = FIELDS.associate { (name, type) -> type.key to name }
        for ((storageKey, value) in artwork.all()) {
            val hash = storageKey.lastIndexOf('#')
            if (hash <= 0) continue
            val name = typeByName[storageKey.substring(hash + 1)] ?: continue
            val contentID = contentIDForCanonicalKey(storageKey.substring(0, hash)) ?: continue
            val remote = remoteValue(value) ?: continue
            result.getOrPut(contentID) { HashMap() }[name] = remote
        }
        return result
    }

    /** Stopt de synchronisatie bij het ontkoppelen of een verlopen koppeling; de keuzes zelf blijven staan. */
    suspend fun reset() {
        mutex.withLock {
            loaded = false
            known = emptyMap()
            lastLocal = emptyMap()
            synced = emptySet()
            lastSeen = emptyMap()
            runCatching { Files.deleteIfExists(statePath) }
        }
    }

    private fun persistState() {
        runCatching {
            statePath.parent?.let { Files.createDirectories(it) }
            Files.writeString(statePath, json.encodeToString(SyncState(synced.toList(), lastSeen)))
        }
    }

    companion object {
        private val FIELDS: List<Pair<String, ArtworkType>> = listOf(
            "poster" to ArtworkType.Poster,
            "backdrop" to ArtworkType.Backdrop,
            "card" to ArtworkType.Card,
            "logo" to ArtworkType.ClearLogo,
        )

        private val CUSTOM_PREFIX: String get() = KronixConfiguration.baseURL.trimEnd('/') + "/art/c/"

        /** `tmdb:movie:603` → `movie:603`, `tmdb:tv:1396` → `series:1396`. */
        fun canonicalKeyForContentID(contentID: String): String? {
            val parts = contentID.split(':')
            if (parts.size != 3 || parts[0] != "tmdb") return null
            val number = parts[2].toIntOrNull()?.takeIf { it > 0 } ?: return null
            return when (parts[1]) {
                "movie" -> "movie:$number"
                "tv" -> "series:$number"
                else -> null
            }
        }

        fun contentIDForCanonicalKey(key: String): String? {
            val parts = key.split(':')
            if (parts.size != 2) return null
            val number = parts[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
            return when (parts[0]) {
                "movie" -> "tmdb:movie:$number"
                "series" -> "tmdb:tv:$number"
                else -> null
            }
        }

        /**
         * De waarde zoals Kronix hem bewaart, of `null` als de keuze niet naar Kronix kan (eigen
         * webadres, fanart.tv). Een TMDB-pad wordt de bestandsnaam zonder extensie; een eigen
         * afbeelding van Kronix (`…/art/c/<24 hex>.png`) wordt `c:<hash>`.
         */
        fun remoteValue(overridePath: String): String? {
            val clean = overridePath.trim()
            if (clean.isEmpty()) return null
            if (!ArtworkOverrides.isAddress(clean)) {
                var name = clean
                if (name.startsWith("/")) name = name.substring(1)
                val dot = name.lastIndexOf('.')
                if (dot >= 0) {
                    val extension = name.substring(dot + 1).lowercase()
                    if (extension in setOf("jpg", "jpeg", "png", "svg", "webp")) name = name.substring(0, dot)
                }
                val valid = name.length in 5..60 && name.all {
                    it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-'
                }
                return if (valid) name else null
            }
            val prefix = CUSTOM_PREFIX
            if (clean.startsWith(prefix)) {
                val hash = clean.substring(prefix.length).take(24)
                if (hash.length == 24 && hash.all { it in '0'..'9' || it in 'a'..'f' }) return "c:$hash"
            }
            return null
        }

        /** De keuze in de app voor een waarde van Kronix. */
        fun overridePathFor(type: ArtworkType, remoteValue: String): String? {
            if (remoteValue.startsWith("c:")) {
                val hash = remoteValue.substring(2)
                if (hash.length != 24 || !hash.all { it in '0'..'9' || it in 'a'..'f' }) return null
                return CUSTOM_PREFIX + hash + ".png"
            }
            val valid = remoteValue.length in 5..60 && remoteValue.all {
                it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-'
            }
            if (!valid) return null
            val extension = if (type == ArtworkType.ClearLogo) ".png" else ".jpg"
            return "/" + remoteValue + extension
        }
    }
}
