package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/** Eén beoordeelde titel: het cijfer en wanneer je het gaf (Apple: `VeyraTitleRating`). */
@Serializable
data class TitleRating(
    val value: Int,
    val ratedAt: Long = 0L,
)

/**
 * Je eigen cijfer voor een film of serie, 1 tot 10, in Veyra zelf en altijd op dit apparaat (Apple:
 * `VeyraTitleRatings`). Bewust los van Trakt, zodat beoordelen ook zonder koppeling werkt; dezelfde
 * sleutel als het hart, zodat cijfer en favoriet bij dezelfde titel horen. Bewaard in `ratings.json`.
 */
class TitleRatingsStore(
    val file: Path,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private val ratings: MutableMap<String, TitleRating> = load().toMutableMap()

    private fun load(): Map<String, TitleRating> = runCatching {
        if (!Files.exists(file)) return@runCatching emptyMap()
        val text = Files.readString(file)
        runCatching { json.decodeFromString<Map<String, TitleRating>>(text) }
            .getOrElse {
                runCatching { Files.writeString(file.resolveSibling("${file.fileName}.unreadable"), text) }
                emptyMap()
            }
    }.getOrDefault(emptyMap()).filter { RANGE.contains(it.value.value) }

    @Synchronized
    fun all(): Map<String, TitleRating> = ratings.toMap()

    @Synchronized
    fun count(): Int = ratings.size

    @Synchronized
    fun rating(item: CatalogItem): Int? = ratings[TitleKey.of(item)]?.value

    @Synchronized
    fun ratingById(id: String): Int? = ratings[id]?.value

    /**
     * Zet je cijfer, of haal het weg met `null`. Een waarde buiten 1...10 verandert niets: een verkeerd
     * cijfer mag nooit stil in de opslag belanden. Geeft terug of er iets veranderde.
     */
    @Synchronized
    fun setRating(item: CatalogItem, value: Int?): Boolean {
        val id = TitleKey.of(item)
        if (value == null) return removeId(id)
        if (!RANGE.contains(value)) return false
        if (ratings[id]?.value == value) return false
        ratings[id] = TitleRating(value = value, ratedAt = now())
        while (ratings.size > MAX) {
            val oldest = ratings.entries.minByOrNull { it.value.ratedAt }?.key ?: break
            ratings.remove(oldest)
        }
        save()
        return true
    }

    @Synchronized
    fun removeId(id: String): Boolean {
        val removed = ratings.remove(id) != null
        if (removed) save()
        return removed
    }

    @Synchronized
    fun clear() {
        if (ratings.isEmpty()) return
        ratings.clear()
        save()
    }

    /**
     * Vervangt alle cijfers met een TMDB-sleutel door wat Kronix heeft (Apple: `VeyraTitleRatings.applyServer`).
     * Cijfers bij titels zonder TMDB-id (alleen op dit toestel) blijven staan.
     */
    @Synchronized
    fun replaceTmdbRatings(values: Map<String, TitleRating>) {
        val next = ratings.filterKeys { !it.startsWith("tmdb-") }.toMutableMap()
        for ((key, rating) in values) {
            if ((key.startsWith("tmdb-m-") || key.startsWith("tmdb-t-")) && RANGE.contains(rating.value)) next[key] = rating
        }
        ratings.clear()
        ratings.putAll(next.entries.sortedByDescending { it.value.ratedAt }.take(MAX).associate { it.key to it.value })
        save()
    }

    /** Vervangt alle cijfers in een keer, bijvoorbeeld bij het herstellen van een back-up. */
    @Synchronized
    fun replaceAll(values: Map<String, TitleRating>) {
        val clean = values
            .filter { it.key.isNotBlank() && RANGE.contains(it.value.value) }
            .entries
            .sortedByDescending { it.value.ratedAt }
            .take(MAX)
            .associate { it.key to it.value }
        ratings.clear()
        ratings.putAll(clean)
        save()
    }

    private fun save() {
        runCatching {
            Files.createDirectories(file.parent)
            Files.writeString(file, json.encodeToString(ratings.toMap()))
        }
    }

    val path: Path get() = file

    companion object {
        val RANGE = 1..10
        const val MAX = 1_000

        /** De sleutel van je cijfer omgezet naar "movie:603" / "tv:1399" voor de aanbevelingen. */
        fun contentKey(key: String): String? = TitleKey.contentId(key)?.removePrefix("tmdb:")
    }
}
