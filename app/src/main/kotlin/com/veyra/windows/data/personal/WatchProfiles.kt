package com.veyra.windows.data.personal

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Soort kijkprofiel (Apple's `VeyraProfileKind`). Een kinderprofiel speelt geen live tv of
 * terugkijken en houdt titels boven de gekozen leeftijdsgrens tegen.
 */
@Serializable
enum class ProfileKind(val id: String) {
    STANDARD("standard"),
    KIDS("kids");

    companion object {
        fun fromId(value: String?): ProfileKind = entries.firstOrNull { it.id == value } ?: STANDARD
    }
}

@Serializable
data class WatchProfilesState(
    val names: List<String> = emptyList(),
    val active: String = "",
    val kinds: Map<String, String> = emptyMap(),
    val ageLimits: Map<String, Int> = emptyMap(),
) {
    val resolvedActive: String get() = active.takeIf { it in names } ?: ""

    fun kindFor(name: String): ProfileKind = ProfileKind.fromId(kinds[name])

    fun ageLimitFor(name: String): Int? = ageLimits[name]?.takeIf { it > 0 }
}

/**
 * Kijkprofielen voor een gedeelde pc of tv (Apple: `VeyraWatchProfiles`): elk profiel leert zijn
 * eigen smaak en reacties, alleen lokaal; er is geen account en niets wordt gesynchroniseerd.
 * De lege naam "" is het standaardprofiel. Bewaard in `profiles.json`.
 */
class WatchProfilesStore(
    private val path: Path,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private var state: WatchProfilesState? = null

    fun snapshot(): WatchProfilesState = synchronized(lock) { loadLocked() }

    val active: String get() = snapshot().resolvedActive
    val isDefault: Boolean get() = active.isEmpty()
    val names: List<String> get() = snapshot().names
    val activeKind: ProfileKind get() = snapshot().let { it.kindFor(it.resolvedActive) }
    val isKidsProfile: Boolean get() = activeKind == ProfileKind.KIDS

    /** De leeftijdsgrens telt alleen in een kinderprofiel; anders zou een oude grens onzichtbaar blijven werken. */
    val activeAgeLimit: Int?
        get() = snapshot().let { if (it.kindFor(it.resolvedActive) == ProfileKind.KIDS) it.ageLimitFor(it.resolvedActive) else null }

    /** Voor wie een voorstel bedoeld is: profielnaam, soort en leeftijdsgrens (Apple: `suggestionMark`). */
    val suggestionMark: String
        get() = snapshot().let {
            val name = it.resolvedActive
            "profiel:$name:${it.kindFor(name).id}:${if (it.kindFor(name) == ProfileKind.KIDS) it.ageLimitFor(name) ?: 0 else 0}"
        }

    fun setActive(name: String) {
        val next = name.takeIf { it.isNotEmpty() }
        synchronized(lock) {
            val before = loadLocked()
            if (next != null && next !in before.names) return
            saveLocked(before.copy(active = next ?: ""))
        }
    }

    /** Voegt een profiel toe; geeft false bij leeg, te veel profielen of een dubbele naam. */
    fun add(rawName: String): Boolean {
        val name = rawName.trim().take(MAX_NAME_LENGTH)
        if (name.isEmpty()) return false
        synchronized(lock) {
            val before = loadLocked()
            if (before.names.size >= MAX_PROFILES) return false
            if (before.names.any { it.equals(name, ignoreCase = true) }) return false
            saveLocked(before.copy(names = before.names + name))
            return true
        }
    }

    /** Wordt na het verwijderen van een profiel aangeroepen, zodat geschiedenis en voortgang opgeruimd worden. */
    var onRemoved: ((String) -> Unit)? = null

    fun remove(name: String) {
        val removed = synchronized(lock) {
            val before = loadLocked()
            if (name !in before.names) return
            val next = before.copy(
                names = before.names.filter { it != name },
                active = before.active.takeUnless { it == name } ?: "",
                kinds = before.kinds - name,
                ageLimits = before.ageLimits - name,
            )
            saveLocked(next)
            true
        }
        if (removed) runCatching { onRemoved?.invoke(name) }
    }

    fun setKind(kind: ProfileKind, profile: String) {
        synchronized(lock) {
            val before = loadLocked()
            val kinds = before.kinds.toMutableMap()
            if (kind == ProfileKind.STANDARD) kinds.remove(profile) else kinds[profile] = kind.id
            saveLocked(before.copy(kinds = kinds))
        }
    }

    fun setAgeLimit(years: Int?, profile: String) {
        synchronized(lock) {
            val before = loadLocked()
            val limits = before.ageLimits.toMutableMap()
            if (years != null && years > 0) limits[profile] = years else limits.remove(profile)
            saveLocked(before.copy(ageLimits = limits))
        }
    }

    /** Live tv, de gids en terugkijken horen niet in een kinderprofiel (Apple: `blocksLiveTV`). */
    fun blocksLiveTv(name: String? = null): Boolean = snapshot().let {
        val target = name ?: it.resolvedActive
        it.kindFor(target) == ProfileKind.KIDS
    }

    /** Sleutel voor een instelling die per profiel verschilt (Apple: `scopedKey`). */
    fun scopedKey(base: String): String {
        val name = active
        return if (name.isEmpty()) base else "$base.$name"
    }

    private fun loadLocked(): WatchProfilesState {
        state?.let { return it }
        val loaded = runCatching {
            if (!Files.exists(path)) WatchProfilesState()
            else json.decodeFromString<WatchProfilesState>(Files.readString(path))
        }.getOrElse { WatchProfilesState() }
        val cleaned = loaded.copy(
            names = loaded.names.map { it.trim().take(MAX_NAME_LENGTH) }
                .filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(MAX_PROFILES),
            ageLimits = loaded.ageLimits.filterValues { it > 0 },
        )
        state = cleaned
        return cleaned
    }

    private fun saveLocked(value: WatchProfilesState) {
        state = value
        runCatching {
            val parent = path.toAbsolutePath().parent
            if (parent != null) Files.createDirectories(parent)
            val temp = path.resolveSibling("${path.fileName}.tmp")
            Files.writeString(temp, json.encodeToString(value))
            try {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    companion object {
        const val MAX_PROFILES = 4
        const val MAX_NAME_LENGTH = 24

        /** Bestandspad per kijkprofiel (Apple: `scopedKey`); leeg of null blijft het basisbestand. */
        fun scopedFile(base: Path, profile: String?): Path {
            val name = profile?.trim().orEmpty()
            if (name.isEmpty()) return base
            val safe = name.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }.joinToString("")
            val fileName = base.fileName.toString()
            val dot = fileName.lastIndexOf('.')
            val scoped = if (dot > 0) {
                "${fileName.substring(0, dot)}.$safe${fileName.substring(dot)}"
            } else {
                "$fileName.$safe"
            }
            return base.resolveSibling(scoped)
        }

        /** De leeftijd die bij een classificatie hoort (MPAA, Amerikaanse tv en de Europese getallen van TMDB). */
        fun minimumAge(certification: String): Int? {
            val value = certification.trim().uppercase()
            return when (value) {
                "G", "TV-G", "TV-Y", "AL", "0" -> 0
                "TV-Y7" -> 7
                "PG", "TV-PG", "6" -> 6
                "PG-13", "TV-14", "12" -> 12
                "9" -> 9
                "14" -> 14
                "16" -> 16
                "R", "TV-MA", "18" -> 18
                "NC-17" -> 18
                else -> value.toIntOrNull()
            }
        }

        /**
         * Of een titel met deze classificatie binnen de grens past. Een ontbrekende of onbekende
         * classificatie houdt niets tegen; zonder gegevens valt er niets te beoordelen.
         */
        fun allows(certification: String?, limit: Int): Boolean {
            if (certification.isNullOrBlank()) return true
            val age = minimumAge(certification) ?: return true
            return age <= limit
        }
    }
}
