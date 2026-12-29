package com.veyra.windows.data.servers

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/**
 * Eén afspeelpoging van een herkomst (Apple: `VeyraStreamOutcome`). `startSeconds` is de tijd van
 * kiezen tot de eerste beelden; ontbreekt bij mislukte pogingen.
 */
@Serializable
data class StreamOutcome(
    val date: Double,
    val ok: Boolean,
    val startSeconds: Double? = null,
    /** De stroom viel onderweg weg (Apple: `VeyraStreamOutcome.dropped`). */
    val dropped: Boolean? = null,
    /** Hoe vaak het beeld stilviel (Apple: `stalls`). */
    val stalls: Int? = null,
    /** Hoeveel seconden er echt gekeken is (Apple: `playedSeconds`). */
    val playedSeconds: Double? = null,
)

/**
 * Zuivere beoordeling van wat Veyra over een bronherkomst onthoudt: betrouwbaarheid en starttijd
 * (Apple: `VeyraStreamQuality`). Alleen Kotlin, testbaar zonder de app.
 */
object StreamQuality {
    /** Een bron die langer dan dit gemiddeld nodig heeft om te starten, geldt als traag. */
    const val SLOW_START_SECONDS = 12.0

    /** Een bron die hierbinnen gemiddeld start, geldt als snel. */
    const val FAST_START_SECONDS = 4.0

    /** Hoeveel geslaagde starts nodig zijn voor een oordeel. */
    const val MINIMUM_START_SAMPLES = 3

    /** Hoeveel recente pogingen meetellen in het slagingspercentage. */
    const val RATE_WINDOW = 8

    enum class Speed { Fast, Medium, Slow }

    data class Signal(
        val medianStart: Double? = null,
        val speed: Speed? = null,
        val successRate: Double? = null,
        val isUnreliable: Boolean = false,
    ) {
        companion object {
            val Unknown = Signal()
        }
    }

    /** Positie in de bronkeuze: lager is beter. */
    enum class Rank(val order: Int) {
        Fast(0),
        Normal(1),
        Slow(2),
        Unreliable(3),
        Mismatch(4),
    }

    /** Onbetrouwbaar als van de laatste vijf pogingen er minstens drie mislukten. */
    fun isUnreliable(recentOutcomes: List<Boolean>): Boolean {
        val lastFive = recentOutcomes.takeLast(5)
        return lastFive.size >= 3 && lastFive.count { !it } >= 3
    }

    /** De middelste starttijd van de laatste (hoogstens vijf) geslaagde pogingen met een meting. */
    fun medianStart(outcomes: List<StreamOutcome>): Double? {
        val starts = outcomes.filter { it.ok }.mapNotNull { it.startSeconds }.takeLast(5).sorted()
        if (starts.size < MINIMUM_START_SAMPLES) return null
        val middle = starts.size / 2
        return if (starts.size % 2 == 1) starts[middle] else (starts[middle - 1] + starts[middle]) / 2.0
    }

    fun isSlow(outcomes: List<StreamOutcome>): Boolean {
        val median = medianStart(outcomes) ?: return false
        return median > SLOW_START_SECONDS
    }

    fun speed(outcomes: List<StreamOutcome>): Speed? {
        val median = medianStart(outcomes) ?: return null
        return when {
            median <= FAST_START_SECONDS -> Speed.Fast
            median > SLOW_START_SECONDS -> Speed.Slow
            else -> Speed.Medium
        }
    }

    /** Aandeel geslaagde pogingen, gedempt met +1 / +2 zodat kleine aantallen niet doorslaan. */
    fun successRate(outcomes: List<StreamOutcome>): Double? {
        val recent = outcomes.takeLast(RATE_WINDOW)
        if (recent.size < 3) return null
        val succeeded = recent.count { it.ok }
        return (succeeded + 1.0) / (recent.size + 2.0)
    }

    fun signal(outcomes: List<StreamOutcome>): Signal {
        if (outcomes.isEmpty()) return Signal.Unknown
        return Signal(
            medianStart = medianStart(outcomes),
            speed = speed(outcomes),
            successRate = successRate(outcomes),
            isUnreliable = isUnreliable(outcomes.map { it.ok }),
        )
    }

    fun rank(signal: Signal, likelyMismatch: Boolean, useReliability: Boolean): Rank {
        if (likelyMismatch) return Rank.Mismatch
        if (!useReliability) return Rank.Normal
        if (signal.isUnreliable) return Rank.Unreliable
        return when (signal.speed) {
            Speed.Fast -> Rank.Fast
            Speed.Slow -> Rank.Slow
            Speed.Medium, null -> Rank.Normal
        }
    }
}

/**
 * Onthoudt per bronherkomst hoe vaak afspelen lukte en hoe snel het startte (Apple:
 * `SourceReliabilityStore`). Bewaard in `source-reliability.json`; er wordt niets verstuurd.
 */
class SourceReliabilityStore(
    private val file: Path = AppPaths.dataDir().resolve("source-reliability.json"),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private fun key(origin: String): String = origin.trim().lowercase(Locale.ROOT)

    @Synchronized
    fun load(): Map<String, List<StreamOutcome>> = runCatching {
        if (!Files.exists(file)) emptyMap()
        else json.decodeFromString<Map<String, List<StreamOutcome>>>(Files.readString(file))
    }.getOrDefault(emptyMap())

    @Synchronized
    fun record(
        origin: String,
        ok: Boolean,
        startSeconds: Double? = null,
        dropped: Boolean? = null,
        stalls: Int? = null,
        playedSeconds: Double? = null,
    ) {
        val name = key(origin)
        if (name.isEmpty()) return
        val stamp = now() / 1000.0
        val cutoff = stamp - MAX_AGE_SECONDS
        val next = load().toMutableMap()
        val list = (next[name].orEmpty().filter { it.date >= cutoff } + StreamOutcome(
            date = stamp,
            ok = ok,
            startSeconds = startSeconds?.takeIf { ok && it.isFinite() && it >= 0.0 },
            dropped = dropped,
            stalls = stalls,
            playedSeconds = playedSeconds?.takeIf { it.isFinite() && it >= 0.0 },
        )).takeLast(MAX_STORED_PER_ORIGIN)
        next[name] = list
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(next))
        }
    }

    @Synchronized
    fun outcomes(origin: String): List<StreamOutcome> {
        val cutoff = now() / 1000.0 - MAX_AGE_SECONDS
        return load()[key(origin)].orEmpty().filter { it.date >= cutoff }
    }

    fun signal(origin: String): StreamQuality.Signal = StreamQuality.signal(outcomes(origin))

    fun rank(origin: String, likelyMismatch: Boolean, useReliability: Boolean): StreamQuality.Rank =
        StreamQuality.rank(signal(origin), likelyMismatch, useReliability)

    /** Het badge-oordeel voor een herkomst ("Vaak gebruikt" of een waarschuwing); `null` bij te weinig data. */
    fun badge(origin: String): SourceBadges.Kind? {
        val nowSeconds = now() / 1000.0
        val cutoff = nowSeconds - SourceBadges.WINDOW_DAYS * 86_400.0
        val all = load()
        val totalPlays = all.values.sumOf { list ->
            list.filter { it.date >= cutoff }.count(SourceBadges::isRealPlay)
        }
        return SourceBadges.assess(all[key(origin)].orEmpty(), totalPlays, nowSeconds).kind
    }

    /** Hoeveel bronuitkomsten er onthouden zijn, voor "Wat Veyra onthoudt". */
    @Synchronized
    fun outcomeCount(): Int = load().values.sumOf { it.size }

    @Synchronized
    fun reset() {
        runCatching { if (Files.exists(file)) Files.writeString(file, "{}") }
    }

    companion object {
        const val MAX_STORED_PER_ORIGIN = 12
        const val MAX_AGE_SECONDS = 30 * 86_400.0
    }
}

/** De actieve opslag, gekoppeld bij het starten van de app (zoals `ArtworkOverrides.store`). */
object SourceReliability {
    @Volatile
    var store: SourceReliabilityStore = SourceReliabilityStore()

    fun record(
        origin: String,
        ok: Boolean,
        startSeconds: Double? = null,
        dropped: Boolean? = null,
        stalls: Int? = null,
        playedSeconds: Double? = null,
    ) = runCatching { store.record(origin, ok, startSeconds, dropped, stalls, playedSeconds) }

    fun rank(origin: String, likelyMismatch: Boolean, useReliability: Boolean): StreamQuality.Rank =
        runCatching { store.rank(origin, likelyMismatch, useReliability) }.getOrDefault(StreamQuality.Rank.Normal)

    fun badge(origin: String): SourceBadges.Kind? = runCatching { store.badge(origin) }.getOrNull()

    fun reset() = runCatching { store.reset() }

    fun learnedCount(): Int = runCatching { store.outcomeCount() }.getOrDefault(0)
}

/**
 * Controleert of de release-/bestandsnaam van een bron bij de gevraagde titel past (Apple:
 * `SourceTitleMatch`). De bron blijft staan: Veyra zet haar onderaan, want de opgemaakte naam
 * toont altijd de gevraagde titel.
 */
object SourceTitleMatch {
    private val STOPWORDS = setOf(
        "the", "a", "an", "of", "and", "de", "het", "een", "en", "van", "der", "den",
        "la", "le", "les", "el", "die", "das",
    )
    private val YEARS = Regex("""(?<![0-9])(19|20)\d{2}(?![0-9p])""")
    private val EPISODE = Regex("""(?i)\bS(\d{1,3})\s?E(\d{1,4})\b""")
    private val PREFIX = Regex(
        """(?i)\b(S\d{1,3}\s?E\d{1,4}|S\d{1,3}\b|\d{1,2}x\d{2}|(19|20)\d{2}|2160p|1080p|720p|480p|4k|uhd|web[- ]?dl|webrip|bluray|remux|repack|proper)\b""",
    )

    /** `true` alleen bij duidelijke afwijking; onbekend of twijfel telt als "past". */
    fun isLikelyMismatch(source: PlayableSource, query: TitleQuery): Boolean {
        if (query.isEpisode || query.isSeries) {
            // Serie: controle op seizoen/aflevering en titelwoorden.
        }
        val release = source.releaseName?.takeIf { it.isNotBlank() } ?: source.name
        if (release.isBlank()) return false
        val releaseTokens = titleTokens(releasePrefix(release))
        val queryTokens = titleTokens(query.title)
        if (releaseTokens.isNotEmpty() && queryTokens.isNotEmpty()) {
            val shared = releaseTokens.intersect(queryTokens)
            if (shared.isNotEmpty() && !releaseTokens.containsAll(queryTokens) && !queryTokens.containsAll(releaseTokens)) {
                return true
            }
        }
        val isMovie = !query.isEpisode && !query.isSeries
        if (isMovie && query.year != null) {
            // Een jaartal kan ook bij de titel horen ("Blade Runner 2049").
            val found = YEARS.findAll(release).mapNotNull { it.groupValues[0].toIntOrNull() }.toList()
            if (found.isNotEmpty() && found.none { abs(it - query.year) <= 1 }) return true
        }
        if (query.isEpisode && query.season != null && query.episode != null) {
            val match = EPISODE.find(release) ?: return false
            val season = match.groupValues[1].toIntOrNull() ?: return false
            val episode = match.groupValues[2].toIntOrNull() ?: return false
            if (season != query.season || episode != query.episode) return true
        }
        return false
    }

    private fun releasePrefix(release: String): String {
        val cleaned = release.replace(Regex("[._]+"), " ")
        val match = PREFIX.find(cleaned) ?: return cleaned
        return cleaned.substring(0, match.range.first)
    }

    private fun normalized(text: String): String {
        val folded = Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("""[._\-:–—]+"""), " ")
            .replace(Regex("[^a-z0-9 ]"), "")
            .replace(Regex("""\s+"""), " ")
        return folded.trim()
    }

    private fun titleTokens(text: String): Set<String> =
        normalized(text).split(' ').filter { it.isNotEmpty() && it !in STOPWORDS }.toSet()
}

/** Zet bronnen op volgorde: snel en goed vooraan, onbetrouwbaar en een andere titel onderaan. */
object SourceRanking {
    fun rankSources(
        sources: List<PlayableSource>,
        query: TitleQuery,
        useReliability: Boolean,
        checkTitles: Boolean,
    ): List<PlayableSource> {
        if (sources.size <= 1) return sources
        val rankByOrigin = HashMap<String, StreamQuality.Rank>()
        val ranks = sources.associate { source ->
            val mismatch = checkTitles && SourceTitleMatch.isLikelyMismatch(source, query)
            val originKey = source.originLabel.lowercase(Locale.ROOT)
            val originRank = rankByOrigin.getOrPut(originKey) {
                SourceReliability.rank(source.originLabel, likelyMismatch = false, useReliability = useReliability)
            }
            source.id to if (mismatch) StreamQuality.Rank.Mismatch else
                if (originRank == StreamQuality.Rank.Fast && !useReliability) StreamQuality.Rank.Normal else originRank
        }
        if (ranks.values.all { it == StreamQuality.Rank.Normal }) return sources
        return sources.withIndex()
            .sortedWith(compareBy({ ranks[it.value.id]?.order ?: 1 }, { it.index }))
            .map { it.value }
    }
}
