package com.veyra.windows.data.servers

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

@Serializable
data class SourceOrderState(
    /** Herkomsten in de gekozen volgorde, als kleine-letter-sleutels. */
    val order: List<String> = emptyList(),
    /** Alle herkomsten die Veyra ooit zag, met de naam zoals hij in de bronlijst staat. */
    val known: List<String> = emptyList(),
    /** Eigen namen per herkomst (Apple: `SourceLabelNames`), gesleuteld op kleine-letter-naam. */
    val labelNames: Map<String, String> = emptyMap(),
)

/**
 * Bronvolgorde in "Selecteer bron" (Apple: `SourceOrderDefaults.loadOriginOrder`/`sortedByOriginOrder`,
 * Google TV: `SourceOrderStore`). De volgorde bepaalt de filterknoppen boven de bronnenlijst en de
 * volgorde van de bronnen zelf; hij verwijdert nooit een bron. Bewaard in
 * `%APPDATA%\Veyra\source-order.json`.
 */
class SourceOrderStore(val path: Path = AppPaths.dataDir().resolve("source-order.json")) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    @Synchronized
    fun load(): SourceOrderState = runCatching {
        if (!Files.exists(path)) SourceOrderState()
        else json.decodeFromString<SourceOrderState>(Files.readString(path))
    }.getOrDefault(SourceOrderState())

    private fun save(state: SourceOrderState) {
        runCatching {
            Files.createDirectories(path.parent)
            Files.writeString(path, json.encodeToString(state))
        }
    }

    private fun key(origin: String): String = origin.trim().lowercase(Locale.ROOT)

    /** De geziene herkomsten in de gekozen volgorde; nooit verplaatste namen komen erachter. */
    @Synchronized
    fun known(): List<String> {
        val state = load()
        val byKey = state.known.associateBy { key(it) }
        val ordered = state.order.distinct().map { byKey[it] ?: it }
        val covered = ordered.map { key(it) }.toSet()
        return ordered + state.known.filter { key(it) !in covered }
    }

    /** Onthoudt herkomsten zoals ze verschijnen, zodat Instellingen ze kan tonen. Verandert nooit de volgorde. */
    @Synchronized
    fun register(origins: Collection<String>) {
        val fresh = origins.map { it.trim() }.filter { it.isNotEmpty() }
        if (fresh.isEmpty()) return
        val state = load()
        val existing = state.known.map { key(it) }.toSet()
        val added = LinkedHashMap<String, String>()
        fresh.forEach { name -> if (key(name) !in existing) added.putIfAbsent(key(name), name) }
        if (added.isEmpty()) return
        save(state.copy(known = (state.known + added.values).takeLast(MAX_ORIGINS)))
    }

    /** Hoeveel herkomsten vóór deze staan; herkomsten zonder plek komen achteraan. */
    fun rank(origin: String): Int {
        val index = load().order.indexOf(key(origin))
        return if (index < 0) Int.MAX_VALUE else index
    }

    @Synchronized
    fun move(origin: String, offset: Int) {
        val names = known().toMutableList()
        val from = names.indexOfFirst { key(it) == key(origin) }
        val to = from + offset
        if (from < 0 || to !in names.indices) return
        val item = names.removeAt(from)
        names.add(to, item)
        save(load().copy(order = names.map { key(it) }))
    }

    @Synchronized
    fun reset() {
        save(load().copy(order = emptyList()))
    }

    /** De naam om te tonen bij een herkomst: de eigen naam als die is ingesteld, anders het label zelf. */
    fun displayName(label: String): String {
        val custom = load().labelNames[key(label)]?.trim()
        return if (custom.isNullOrEmpty()) label else custom
    }

    fun labelNames(): Map<String, String> = load().labelNames

    /** Een lege naam zet het label terug naar zijn oorspronkelijke naam (Apple: `SourceLabelNames.set`). */
    @Synchronized
    fun setLabelName(label: String, name: String) {
        val names = load().labelNames.toMutableMap()
        val trimmed = name.trim()
        if (trimmed.isEmpty()) names.remove(key(label)) else names[key(label)] = trimmed
        save(load().copy(labelNames = names.toMap()))
    }

    fun sortOrigins(origins: List<String>): List<String> {
        val rank = load().order.withIndex().associate { it.value to it.index }
        return origins.withIndex()
            .sortedWith(compareBy({ rank[key(it.value)] ?: Int.MAX_VALUE }, { it.index }))
            .map { it.value }
    }

    fun sortSources(sources: List<PlayableSource>): List<PlayableSource> {
        val rank = load().order.withIndex().associate { it.value to it.index }
        return sources.withIndex()
            .sortedWith(compareBy({ rank[key(it.value.originLabel)] ?: Int.MAX_VALUE }, { it.index }))
            .map { it.value }
    }

    companion object {
        const val MAX_ORIGINS = 200
    }
}
