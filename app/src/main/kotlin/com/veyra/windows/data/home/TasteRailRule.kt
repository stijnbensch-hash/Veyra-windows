package com.veyra.windows.data.home

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.personal.ExposureKeys
import com.veyra.windows.data.personal.NowLogic
import com.veyra.windows.data.personal.TasteRegions
import com.veyra.windows.data.search.SearchRanking
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/**
 * De volgorde van de smaakrij ("Omdat je X keek"), los van het netwerk (Apple's
 * `VeyraTasteRail.score`/`rank` en `VeyraTasteRegions.isFrom`, 27 december 2026).
 *
 * Waarom dit naast de gewone sortering op cijfer staat: een 8,4 met twintigduizend stemmen hoort
 * boven een 9,1 met drie stemmen, een titel uit je eigen regio en genre telt zwaarder, een titel
 * die meerdere zaadjes aanraden weegt meer dan eentje die bij één zaadje hoort, en wat al vaker
 * voorbij kwam zonder opening zakt een stukje. De volgorde houdt ook rekening met afwisseling:
 * één genre vult de rij niet.
 */
object TasteRailRule {
    const val PER_GENRE_LIMIT = 3
    const val QUALITY_WEIGHT = 0.7
    const val AFFINITY_WEIGHT = 2.0
    const val POPULARITY_WEIGHT = 0.3
    const val RELATED_WEIGHT = 0.5
    const val REGION_BOOST = 0.45
    /** Lichte duw voor titels in je overheersende oorspronkelijke taal (Apple: `VeyraTasteRail`). */
    const val PREFERRED_LANGUAGE_BOOST = 0.15
    const val PRIOR_MINIMUM_SAMPLES = 5
    /** Meer dan dit aantal titels in de vaste kop roteert niet mee (Apple: `min(6, max(1, limit / 3))`). */
    const val ROTATION_PINNED_MAX = 6

    /**
     * De dominante regio van je smaak vergeleken met één kandidaat. Een kandidaat met een expliciet
     * land (series) telt als "uit de regio" als dat land erin staat. Zonder land (films) telt de
     * oorspronkelijke taal: de landen die daarbij horen moeten allemaal in de regio liggen
     * (Deens → Denemarken → Scandinavië), anders zou een taal die ook buiten de regio voorkomt
     * ("en" → US, GB) onterecht meeliften.
     */
    fun isFrom(region: Collection<String>, country: String?, originalLanguage: String?): Boolean {
        if (region.isEmpty()) return false
        val wanted = region.map { it.uppercase() }.toSet()
        country?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.uppercase() in wanted }
        val language = TasteRegions.normalizedLanguage(originalLanguage) ?: return false
        val countries = TasteRegions.countriesForLanguage(language)
        return countries.isNotEmpty() && countries.all { it in wanted }
    }

    /** De genreslug(s) van een titel, in TMDB's volgorde (de eerste is het hoofdgenre). */
    fun genreSlugs(item: CatalogItem): List<String> =
        item.genreIds.mapNotNull { NowLogic.slugFor(item.kind, it) }

    /** De sleutel die [TasteGraph] en [CoWatchMatrix] gebruiken: `movie:<id>` of `tv:<id>`. */
    fun graphKey(item: CatalogItem): String =
        "${if (item.kind == MediaKind.Movie) "movie" else "tv"}:${item.id}"

    /**
     * Het genre-gemiddelde van deze kandidaten (Apple's `VeyraQuality.pooled`): een genre met
     * genoeg titels en stemmen krijgt zijn eigen prior in plaats van het algemene 6,8.
     * Minder dan [minimumSamples] titels is te weinig om iets te beweren en telt niet mee.
     */
    fun genrePriors(items: List<CatalogItem>, minimumSamples: Int = PRIOR_MINIMUM_SAMPLES): Map<String, Double> {
        val sum = HashMap<String, Double>()
        val count = HashMap<String, Int>()
        for (item in items) {
            val average = item.rating ?: continue
            if (average <= 0.0 || (item.voteCount ?: 0) < 50) continue
            for (genre in genreSlugs(item).toSet()) {
                sum[genre] = (sum[genre] ?: 0.0) + average
                count[genre] = (count[genre] ?: 0) + 1
            }
        }
        val result = HashMap<String, Double>()
        for ((genre, total) in count) {
            if (total < minimumSamples) continue
            val mean = (sum[genre] ?: 0.0) / total
            result[genre] = min(8.5, max(5.5, mean))
        }
        return result
    }

    /**
     * De smaakovereenkomst van één titel: gematchte genres opgeteld (begrensd op 1), plus een
     * regio-bonus en de nabijheid in je eigen kijkpatroon (Apple's `VeyraTasteGraph.bonus`).
     */
    fun affinity(
        item: CatalogItem,
        weights: Map<String, Double>,
        region: Collection<String>,
        graphRanks: Map<String, Double> = emptyMap(),
        preferredLanguage: String? = null,
        aversion: Map<String, Double> = emptyMap(),
        seedTokens: Set<String> = emptySet(),
    ): Double {
        var value = 0.0
        for (slug in genreSlugs(item)) value += (weights[slug] ?: 0.0).coerceIn(0.0, 1.0)
        val genres = min(1.0, value / 2.0)
        val regional = if (isFrom(region, item.originCountry, item.originalLanguage)) REGION_BOOST else 0.0
        // Je kijkt vooral in één taal: een titel in die taal krijgt een lichte duw, zo hard
        // dat de duw de stemming niet overneemt (Apple: `VeyraTasteRail.affinity`).
        val preferred = preferredLanguage
            ?.let { TasteRegions.normalizedLanguage(it) }
            ?.takeIf { code -> TasteRegions.normalizedLanguage(item.originalLanguage) == code }
            ?.let { PREFERRED_LANGUAGE_BOOST }
            ?: 0.0
        val graph = TasteGraph.bonus(graphKey(item), graphRanks)
        // Zelfde sfeer als wat je keek: een titel waarvan de beschrijving dezelfde woorden gebruikt,
        // past bij dezelfde stemming. Zonder tokens of zonder geschiedenis: geen duwtje.
        val mood = TasteTextMatch.overlap(TasteTextMatch.tokens(item.overview), seedTokens) * TasteTextMatch.BOOST
        // Genres waar je vaak mee stopt remmen, maar tillen de affiniteit niet onder nul: een titel
        // uit een zwak genre kan nog steeds passen door regio, taal of sfeer.
        val stopped = GenreAversion.penalty(genreSlugs(item), aversion)
        return (genres + regional + preferred + graph + mood - stopped).coerceIn(0.0, 1.5)
    }

    /** De volledige score van één titel (Apple's `VeyraTasteRail.score`). Alleen de volgorde telt. */
    fun score(
        item: CatalogItem,
        weights: Map<String, Double>,
        region: Collection<String>,
        genrePriors: Map<String, Double> = emptyMap(),
        seedCount: Int = 1,
        exposurePenalty: Double = 0.0,
        graphRanks: Map<String, Double> = emptyMap(),
        preferredLanguage: String? = null,
        aversion: Map<String, Double> = emptyMap(),
        seedTokens: Set<String> = emptySet(),
    ): Double {
        val prior = genreSlugs(item).firstOrNull()?.let { genrePriors[it] } ?: SearchRanking.PRIOR_RATING
        val quality = SearchRanking.qualityScore(item.rating, item.voteCount, prior = prior)
            ?: SearchRanking.PRIOR_RATING
        val known = min(1.0, log10(1.0 + max(item.popularity ?: 0.0, 0.0)) / 4.0)
        val related = RELATED_WEIGHT * min(3, max(1, seedCount))
        return quality * QUALITY_WEIGHT +
            affinity(item, weights, region, graphRanks, preferredLanguage, aversion, seedTokens) * AFFINITY_WEIGHT +
            known * POPULARITY_WEIGHT +
            related -
            max(0.0, exposurePenalty)
    }

    /**
     * Laat de staart van een gerangschikte rij per tijdvak rouleren; de kop blijft staan
     * (Apple's `VeyraTasteRail.rotatingSelection`). De kop is [ROTATION_PINNED_MAX] titels, of een
     * derde van de rij als die kleiner is; alleen de rest komt uit de bredere pool en alles gaat
     * terug in kwaliteitsorde, zodat de selectie wisselt en "beste eerst" niet. Uitgeputte titels
     * ([stale]) zakken eerst naar de staart, zodat de vaste kop uit frisse titels bestaat.
     */
    fun rotatingSelection(
        ranked: List<CatalogItem>,
        limit: Int,
        bucket: Long,
        stale: Set<String> = emptySet(),
    ): List<CatalogItem> {
        if (limit <= 0) return emptyList()
        val key: (CatalogItem) -> String = { ExposureKeys.of(it) }
        val ordered = if (stale.isEmpty()) {
            ranked
        } else {
            ranked.filterNot { key(it) in stale } + ranked.filter { key(it) in stale }
        }
        if (ordered.size <= limit) return ordered.take(limit)
        val pinned = min(ROTATION_PINNED_MAX, max(1, limit / 3))
        val rotateCount = limit - pinned
        val rest = ordered.drop(pinned)
        if (rotateCount <= 0 || rest.size <= rotateCount) return ordered.take(limit)

        // In stappen van drie door de pool, zoals Apple: zo verschuift het venster per tijdvak en
        // komt dezelfde titel niet meteen weer terug.
        val start = (((bucket * 3L) % rest.size + rest.size) % rest.size).toInt()
        val chosen = HashSet<String>()
        var index = 0
        while (chosen.size < rotateCount && index < rest.size) {
            chosen.add(key(rest[(start + index) % rest.size]))
            index += 1
        }
        val pinnedIds = ordered.take(pinned).map(key).toSet()
        return ordered.filter { key(it) in pinnedIds || key(it) in chosen }.take(limit)
    }

    /**
     * De rij, beste eerst, zonder dubbels, met maximaal [perGenreLimit] titels per hoofdgenre zodat
     * één genre de rij niet vult (Apple's `VeyraTasteRail.rank`). Te veel van hetzelfde schuift naar
     * achteren in plaats van weg te vallen.
     */
    fun rank(
        items: List<CatalogItem>,
        weights: Map<String, Double>,
        region: Collection<String> = emptyList(),
        seedCounts: Map<String, Int> = emptyMap(),
        exposurePenalty: (CatalogItem) -> Double = { 0.0 },
        graphRanks: Map<String, Double> = emptyMap(),
        limit: Int = 18,
        perGenreLimit: Int = PER_GENRE_LIMIT,
        excluding: Set<String> = emptySet(),
        preferredLanguage: String? = null,
        aversion: Map<String, Double> = emptyMap(),
        seedTokens: Set<String> = emptySet(),
    ): List<CatalogItem> {
        if (items.isEmpty() || limit <= 0) return emptyList()
        // Weggetikte titels en titels met een eigen onvoldoende (4 of lager) horen niet in de pool;
        // zo vult de rij die plek met de volgende kandidaat in plaats van een gat (Apple's `excluding`).
        val pool = if (excluding.isEmpty()) items else items.filterNot { graphKey(it) in excluding }
        if (pool.isEmpty()) return emptyList()
        val priors = genrePriors(pool)
        val seen = HashSet<String>()
        val scored = pool
            .filter { it.title.isNotBlank() }
            .filter { seen.add(it.key) }
            .map { item ->
                item to score(
                    item = item,
                    weights = weights,
                    region = region,
                    genrePriors = priors,
                    seedCount = seedCounts[item.key] ?: 1,
                    exposurePenalty = exposurePenalty(item),
                    graphRanks = graphRanks,
                    preferredLanguage = preferredLanguage,
                    aversion = aversion,
                    seedTokens = seedTokens,
                )
            }
            .sortedWith(compareByDescending<Pair<CatalogItem, Double>> { it.second }.thenBy { it.first.id })
        val genreCounts = HashMap<String, Int>()
        val kept = ArrayList<CatalogItem>(limit)
        val overflow = ArrayList<CatalogItem>()
        for ((item, _) in scored) {
            val primary = genreSlugs(item).firstOrNull()
            if (primary != null && (genreCounts[primary] ?: 0) >= perGenreLimit) {
                overflow.add(item)
                continue
            }
            if (primary != null) genreCounts[primary] = (genreCounts[primary] ?: 0) + 1
            kept.add(item)
            if (kept.size >= limit) break
        }
        for (item in overflow) {
            if (kept.size >= limit) break
            kept.add(item)
        }
        return kept
    }
}
