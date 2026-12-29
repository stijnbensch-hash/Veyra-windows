package com.veyra.windows.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/**
 * Afleveringsvolgorde per serie via TMDB's episode groups (Apple: `EpisodeOrdering.swift`, W1088):
 * dezelfde leessleutel als detail en seizoenen, geen extra dienst. Standaard uit; kiest de kijker
 * per serie een groep (DVD, absoluut, digitaal, ...), dan toont de lijst die volgorde en nummert
 * hij de groepen als seizoenen.
 *
 * De canonieke TMDB-nummers ([SeriesEpisode.season] en [SeriesEpisode.number]) blijven de
 * identiteit van een aflevering: bronnen, voortgang en Trakt gebruiken altijd die nummers. De groep
 * vult alleen [SeriesEpisode.shownSeason] en [SeriesEpisode.shownEpisode] voor de lijst.
 */
@Serializable
data class EpisodeGroup(
    val id: String = "",
    val name: String = "",
    val order: Int = 0,
    @SerialName("episode_count") val episodeCount: Int? = null,
    @SerialName("group_count") val groupCount: Int? = null,
    val type: Int? = null,
) {
    /** Naam plus soort volgorde, bv. "DVD Order · DVD" (Apple: `TMDBEpisodeGroup.orderingTitle`). */
    val orderingTitle: String
        get() {
            val base = name.trim().ifEmpty { "Eigen volgorde" }
            val kind = EpisodeOrderingKind.from(type) ?: return base
            if (kind == EpisodeOrderingKind.OriginalAirDate) return base
            return "$base · ${kind.title}"
        }
}

@Serializable
internal data class EpisodeGroupListDto(val results: List<EpisodeGroup> = emptyList())

@Serializable
data class EpisodeGroupDetails(
    val id: String = "",
    val name: String = "",
    val description: String? = null,
    val groups: List<EpisodeGroupSection> = emptyList(),
)

@Serializable
data class EpisodeGroupSection(
    val id: String = "",
    val name: String = "",
    val order: Int = 0,
    val episodes: List<EpisodeGroupEntry> = emptyList(),
)

@Serializable
data class EpisodeGroupEntry(
    val id: Int = 0,
    val order: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_number") val episodeNumber: Int = 0,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("still_path") val stillPath: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    val runtime: Int? = null,
)

/** Soort volgorde dat TMDB per episode group meegestuurd krijgt (`type`). */
enum class EpisodeOrderingKind(val id: Int, val title: String) {
    OriginalAirDate(1, "Originele uitzending"),
    Absolute(2, "Absoluut"),
    Dvd(3, "DVD"),
    Digital(4, "Digitaal"),
    StoryArc(5, "Verhaallijn"),
    Production(6, "Productie"),
    Tv(7, "TV");

    companion object {
        fun from(type: Int?): EpisodeOrderingKind? = entries.firstOrNull { it.id == type }
    }
}

/** Eén seizoen in de gekozen volgorde: groepen op `order`, specials als 0, de rest 1...N. */
data class OrderedSeason(
    val number: Int,
    val name: String,
    val episodes: List<SeriesEpisode>,
    val posterSeasonNumber: Int?,
    val airDate: String?,
)

/** De gekozen volgorde uitgelegd naar seizoenen en afleveringen zoals de lijst ze toont. */
object EpisodeOrderingLayout {
    fun build(
        details: EpisodeGroupDetails,
        stillUrl: (String?) -> String?,
        fallbackName: (Int) -> String = { "Aflevering $it" },
    ): List<OrderedSeason> {
        val sortedGroups = details.groups.withIndex()
            .sortedWith(compareBy<IndexedValue<EpisodeGroupSection>> { it.value.order }.thenBy { it.index })
            .map { it.value }
        var specialsTaken = false
        var nextSeason = 1
        val seasons = ArrayList<OrderedSeason>()
        for (group in sortedGroups) {
            val orderedEntries = group.episodes.withIndex()
                .sortedWith(compareBy<IndexedValue<EpisodeGroupEntry>> { it.value.order }.thenBy { it.index })
                .map { it.value }
            val looksLikeSpecials = !specialsTaken && (
                group.name.equals("Specials", ignoreCase = true) ||
                    (orderedEntries.isNotEmpty() && orderedEntries.all { it.seasonNumber == 0 })
                )
            val seasonNumber: Int
            if (looksLikeSpecials) {
                seasonNumber = 0
                specialsTaken = true
            } else {
                seasonNumber = nextSeason
                nextSeason += 1
            }
            val episodes = orderedEntries.mapIndexed { index, entry ->
                val shownNumber = index + 1
                val trimmed = entry.name?.trim().orEmpty()
                SeriesEpisode(
                    id = entry.id,
                    season = entry.seasonNumber,
                    number = entry.episodeNumber,
                    name = trimmed.ifEmpty { fallbackName(entry.episodeNumber) },
                    overview = entry.overview?.trim().orEmpty(),
                    airDate = entry.airDate?.trim()?.takeIf { it.isNotEmpty() },
                    stillUrl = stillUrl(entry.stillPath),
                    runtime = entry.runtime?.takeIf { it > 0 },
                    rating = entry.voteAverage?.takeIf { it > 0.0 },
                    shownSeason = seasonNumber,
                    shownEpisode = shownNumber,
                )
            }
            val groupName = group.name.trim()
            seasons += OrderedSeason(
                number = seasonNumber,
                name = groupName.ifEmpty {
                    if (seasonNumber == 0) "Specials" else "Seizoen $seasonNumber"
                },
                episodes = episodes,
                posterSeasonNumber = orderedEntries.firstOrNull()?.seasonNumber,
                airDate = orderedEntries.firstOrNull()?.airDate,
            )
        }
        return seasons.sortedBy { it.number }
    }
}

/**
 * Onthoudt per serie welke episode group de kijker koos (Apple: `EpisodeOrderingStore`,
 * `metadata.episodeOrdering.series.<id>`). Geen waarde = TMDB's eigen uitzendvolgorde.
 */
class EpisodeOrderingStore(val file: Path) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private fun load(): Map<String, String> = runCatching {
        if (!Files.exists(file)) return@runCatching emptyMap()
        json.decodeFromString<Map<String, String>>(Files.readString(file))
    }.getOrDefault(emptyMap())

    private fun save(value: Map<String, String>) {
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(value))
        }
    }

    fun selected(seriesId: Int): String? {
        if (seriesId <= 0) return null
        val value = load()[seriesId.toString()]?.trim().orEmpty()
        return value.ifEmpty { null }
    }

    fun select(seriesId: Int, groupId: String?) {
        if (seriesId <= 0) return
        val current = load().toMutableMap()
        val clean = groupId?.trim().orEmpty()
        if (clean.isEmpty()) current.remove(seriesId.toString()) else current[seriesId.toString()] = clean
        save(current)
    }
}
