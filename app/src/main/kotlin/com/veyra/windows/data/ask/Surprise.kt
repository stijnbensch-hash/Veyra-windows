package com.veyra.windows.data.ask

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.personal.NowExploration
import com.veyra.windows.data.personal.WatchProfilesStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

// Port van Apple's Shared/Bento/VeyraSurprise.swift + VeyraSurprisePicker.swift en
// Veyra-google-tv (app/src/main/java/com/veyra/tv/ask/Surprise.kt): "Verras me" bouwt kandidaten
// uit het smaakprofiel en je eigen planken, laat weg wat je al zag of privé markeerde, en kiest
// gevarieerde, goed beoordeelde titels die je niet de laatste 30 dagen zag.

/** Eén kandidaat voor de kiezer, los van het netwerk, zodat hij te toetsen is. */
data class SurpriseCandidate(val key: String, val title: String, val genres: List<String>, val rating: Double?)

/** Port van VeyraSurprisePicker.swift: één titel die bij je past maar niet de voor de hand liggende is. */
object SurprisePicker {
    const val REPEAT_WINDOW_DAYS = 30.0
    /** Gekozen uit de beste N, zodat het verrassend blijft. */
    const val SHORTLIST = 6
    private const val DAY_MS = 86_400_000.0

    fun pick(
        candidates: List<SurpriseCandidate>,
        genreWeights: Map<String, Double>,
        excludedGenres: Set<String>,
        blockedKeys: Set<String>,
        recentlyShown: Map<String, Long>,
        now: Long,
        randomUnit: Double,
    ): SurpriseCandidate? {
        val window = REPEAT_WINDOW_DAYS * DAY_MS
        val usable = candidates.filter { c ->
            if (c.key in blockedKeys) return@filter false
            recentlyShown[c.key]?.let { if (now - it < window) return@filter false }
            c.genres.none { it in excludedGenres }
        }
        if (usable.isEmpty()) return null
        val scored = usable.map { c ->
            val quality = min(1.0, max(0.0, (c.rating ?: 6.0) / 10.0))
            val weights = c.genres.map { genreWeights[it] ?: 0.0 }
            val average = if (weights.isEmpty()) 0.3 else weights.sum() / weights.size
            // Best is een genre dat je redelijk kijkt (rond 0,5): niet het meest voor de hand liggende, maar ook niet een dat je nooit kijkt.
            val fit = max(0.0, 1 - abs(average - 0.5) * 1.6)
            c to (0.55 * quality + 0.45 * fit)
        }.sortedWith(compareByDescending<Pair<SurpriseCandidate, Double>> { it.second }.thenBy { it.first.key })
        val top = scored.take(SHORTLIST)
        val index = min(top.size - 1, max(0, (randomUnit * top.size).toInt()))
        return top[index].first
    }

    /** Een lijstje: elke keer de volgende beste, met voorkeur voor een hoofdgenre dat nog niet gekozen is. */
    fun pickList(
        candidates: List<SurpriseCandidate>,
        count: Int,
        genreWeights: Map<String, Double>,
        excludedGenres: Set<String>,
        blockedKeys: Set<String>,
        recentlyShown: Map<String, Long>,
        now: Long,
        randomUnit: () -> Double,
    ): List<SurpriseCandidate> {
        val chosen = ArrayList<SurpriseCandidate>()
        val used = HashSet<String>()
        val blocked = blockedKeys.toMutableSet()
        repeat(max(0, count)) {
            var next = pick(
                candidates.filter { c -> c.genres.take(1).none { it in used } },
                genreWeights, excludedGenres, blocked, recentlyShown, now, randomUnit(),
            )
            if (next == null) next = pick(candidates, genreWeights, excludedGenres, blocked, recentlyShown, now, randomUnit())
            if (next == null) return chosen
            chosen.add(next)
            blocked.add(next.key)
            next.genres.firstOrNull()?.let { used.add(it) }
        }
        return chosen
    }
}

data class SurpriseSuggestion(val item: CatalogItem, val reason: String)

/** Eén aanbeveling uit je smaak: de titel, het hoofdgenre en waar hij vandaan komt ("omdat je X keek"). */
data class SurpriseRecommendation(
    val item: CatalogItem,
    val genreSlug: String = "",
    val because: String? = null,
)

data class SurprisePlan(val suggestions: List<SurpriseSuggestion>, val pickedKeys: List<String>)

/**
 * Onthoudt welke titels "Verras me" al toonde (maximaal 200, in `surprise-shown.json`), zodat
 * dezelfde titel niet binnen 30 dagen opnieuw langskomt. Wist je het bestand, dan begint het opnieuw.
 */
class SurpriseShownStore(
    val file: Path,
    /** Het actieve kijkprofiel; elke profiel onthoudt zijn eigen getoonde titels (Apple: `scopedShownKey`). */
    private val profile: () -> String? = { null },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private fun activeFile(): Path = WatchProfilesStore.scopedFile(file, profile())
    private fun load(): Map<String, Long> = runCatching {
        val active = activeFile()
        if (!Files.exists(active)) return@runCatching emptyMap()
        val text = Files.readString(active)
        runCatching { json.decodeFromString<Map<String, Long>>(text) }
            .getOrElse {
                runCatching { Files.writeString(active.resolveSibling("${active.fileName}.unreadable"), text) }
                emptyMap()
            }
    }.getOrDefault(emptyMap())

    private fun save(shown: Map<String, Long>) {
        runCatching {
            val active = activeFile()
            active.parent?.let { Files.createDirectories(it) }
            Files.writeString(active, json.encodeToString(shown))
        }
    }

    @Synchronized
    fun shown(): Map<String, Long> = load()

    @Synchronized
    fun remember(keys: List<String>, at: Long = now()) {
        if (keys.isEmpty()) return
        val shown = load().toMutableMap()
        keys.forEach { shown[it] = at }
        val kept = shown.entries.sortedByDescending { it.value }.take(SHOWN_LIMIT).associate { it.key to it.value }
        save(kept)
    }

    @Synchronized
    fun clear() {
        save(emptyMap())
    }

    companion object {
        const val SHOWN_LIMIT = 200
    }
}

object Surprise {
    private const val FALLBACK_REASON = "Een goed beoordeelde titel die je nog niet zag."

    /** De genre-slugs van een titel, uit de TMDB-genre-nummers. */
    fun genreSlugs(item: CatalogItem): List<String> {
        val isMovie = item.kind == MediaKind.Movie
        return item.genreIds.mapNotNull { AskFilter.slugForGenreId(it, isMovie) }.distinct()
    }

    /** Je smaakgewichten uit je lijsten: het meest voorkomende genre weegt het zwaarst, rond 0,8. */
    fun genreWeights(items: List<CatalogItem>): Map<String, Double> {
        val counts = HashMap<String, Int>()
        items.forEach { item -> genreSlugs(item).forEach { slug -> counts[slug] = (counts[slug] ?: 0) + 1 } }
        val max = counts.values.maxOrNull() ?: return emptyMap()
        return counts.mapValues { (_, count) -> 0.1 + 0.7 * count / max }
    }

    /** De echte reden waarom een aanbeveling bij je past. */
    fun reason(genreSlug: String, because: String?, weights: Map<String, Double>): String {
        if (!because.isNullOrBlank()) return "Lijkt op $because, dat je keek."
        val genre = AskEngine.genreLabel(genreSlug).lowercase()
        if (genreSlug.isBlank()) return FALLBACK_REASON
        val weight = weights[genreSlug] ?: 0.0
        return when {
            weight >= 0.6 -> "Je kijkt veel $genre; dit is hoog beoordeeld en je hebt het nog niet gezien."
            weight >= 0.25 -> "Past bij $genre, een genre dat je regelmatig kijkt, en is hoog beoordeeld."
            else -> "Iets anders dan je gewoonlijk kijkt: $genre, hoog beoordeeld."
        }
    }

    /**
     * Bouwt het lijstje voor "Verras me". [recommendations] komen van TMDB op basis van wat je keek of
     * bewaarde, [shelfTitles] zijn je eigen titels (favorieten, kijklijst), [fallbackTitles] vult aan
     * als er nog geen aanbevelingen zijn (koud begin). Wat je al zag, al toonde of privé markeerde
     * blijft weg. Zuiver, zodat het zonder netwerk te toetsen is.
     */
    fun plan(
        count: Int = 5,
        recommendations: List<SurpriseRecommendation>,
        shelfTitles: List<CatalogItem>,
        fallbackTitles: List<CatalogItem> = emptyList(),
        genreWeights: Map<String, Double> = emptyMap(),
        isWatched: (CatalogItem) -> Boolean = { false },
        isBlocked: (CatalogItem) -> Boolean = { false },
        recentlyShown: Map<String, Long> = emptyMap(),
        now: Long = System.currentTimeMillis(),
        explorationLevel: Int = NowExploration.BALANCED,
        random: Random = Random.Default,
    ): SurprisePlan {
        val byKey = LinkedHashMap<String, CatalogItem>()
        val reasons = HashMap<String, String>()
        val candidates = ArrayList<SurpriseCandidate>()

        fun add(item: CatalogItem, genres: List<String>, reason: String?) {
            if (item.id <= 0) return
            val key = item.key
            if (key in byKey) return
            byKey[key] = item
            if (reason != null) reasons[key] = reason
            candidates.add(SurpriseCandidate(key, item.title, genres, item.rating))
        }

        recommendations.forEach { rec ->
            val slug = rec.genreSlug.ifBlank { genreSlugs(rec.item).firstOrNull().orEmpty() }
            add(
                rec.item,
                if (slug.isEmpty()) emptyList() else listOf(slug),
                reason(slug, rec.because, genreWeights),
            )
        }
        fallbackTitles.forEach { item ->
            add(item, genreSlugs(item), null)
        }
        shelfTitles.filter { it.id > 0 && (it.posterPath != null || it.posterUrlOverride != null || it.backdropPath != null || it.backdropUrlOverride != null) }
            .forEach { item -> add(item, genreSlugs(item), null) }

        // Een titel die je al zag of privé markeerde komt hier nooit in.
        val blocked = byKey.filter { (_, item) -> isWatched(item) || isBlocked(item) }.keys.toSet()
        val sharpened = NowExploration.sharpen(genreWeights, explorationLevel)
        val picked = SurprisePicker.pickList(
            candidates = candidates,
            count = count,
            genreWeights = sharpened,
            excludedGenres = emptySet(),
            blockedKeys = blocked,
            recentlyShown = recentlyShown,
            now = now,
            randomUnit = { random.nextDouble() },
        )
        val suggestions = picked.mapNotNull { candidate ->
            byKey[candidate.key]?.let { item ->
                SurpriseSuggestion(item, reasons[candidate.key] ?: FALLBACK_REASON)
            }
        }
        return SurprisePlan(suggestions, picked.map { it.key })
    }
}


/**
 * Onthoudt wat je bij "Verras me" interessant of niet interessant vond (Apple:
 * `VeyraTasteProfile.recordInterest`), in `surprise-taste.json`. "Niet interessant" houdt de titel
 * uit volgende lijstjes; "Interessant" telt als genoteerd. Alleen een sleutel per titel, geen cijfers.
 */
@Serializable
data class SurpriseTaste(val liked: List<String> = emptyList(), val disliked: List<String> = emptyList())

class SurpriseTasteStore(
    val file: Path,
    /** Het actieve kijkprofiel; elk profiel houdt zijn eigen interesses bij. */
    private val profile: () -> String? = { null },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private fun activeFile(): Path = WatchProfilesStore.scopedFile(file, profile())

    fun load(): SurpriseTaste = runCatching {
        val active = activeFile()
        if (!Files.exists(active)) return@runCatching SurpriseTaste()
        json.decodeFromString<SurpriseTaste>(Files.readString(active))
    }.getOrDefault(SurpriseTaste())

    /** Noteert een oordeel: interessant haalt de titel van de niet-interessant-lijst en andersom. */
    fun record(key: String, liked: Boolean): SurpriseTaste {
        val current = load()
        val next = if (liked) {
            SurpriseTaste(
                liked = (current.liked + key).distinct(),
                disliked = current.disliked.filterNot { it == key },
            )
        } else {
            SurpriseTaste(
                liked = current.liked.filterNot { it == key },
                disliked = (current.disliked + key).distinct(),
            )
        }
        runCatching {
            val active = activeFile()
            active.parent?.let { Files.createDirectories(it) }
            Files.writeString(active, json.encodeToString(next))
        }
        return next
    }
}
