package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max

/**
 * Eén titel (of alleen een genre, als er geen posters zijn) waaruit je kiest bij de koude start
 * (Apple: `VeyraPairwiseTaste.Candidate`, `Shared/Core/Now/VeyraPairwiseTaste.swift`).
 */
@Serializable
data class PairwiseCandidate(
    val title: String,
    /** Genre-slugs uit [TasteChoices] ("drama", "science-fiction"). */
    val genres: List<String> = emptyList(),
    /** Afgerond op tientallen (1990), of `null` als het jaar onbekend is. */
    val decade: Int? = null,
    /** `null` bij een genre-paar zonder titel: dan leert het model niets over film versus serie. */
    val isMovie: Boolean? = null,
)

/** Eén keuze: deze boven die. */
@Serializable
data class PairwiseChoice(
    val winner: PairwiseCandidate,
    val loser: PairwiseCandidate,
    val at: Long = 0L,
)

/** De bewaarde stand: de keuzes en het model dat eruit volgt (Apple: `VeyraPairwiseTasteStore.State`). */
@Serializable
data class PairwiseState(
    val choices: List<PairwiseChoice> = emptyList(),
    val weights: Map<String, Double> = emptyMap(),
    /** Wanneer de vraag voor het laatst getoond is (voor de wekelijkse grens). */
    val lastAskedAt: Long? = null,
    /** Tot wanneer je hem wegklikte ("Niet nu" = een week rust). */
    val skipUntil: Long? = null,
    val updatedAt: Long? = null,
) {
    val hasLearned: Boolean get() = weights.isNotEmpty()
    val isColdStartDone: Boolean get() = choices.size >= PairwiseTaste.coldStartThreshold
}

/**
 * De koude start met paren: "welke van deze twee?" Zes keuzes zijn genoeg om te weten of je drama of
 * komedie kiest, of je liever iets van deze eeuw ziet, en of je een film of een serie opent. Uit die
 * keuzes volgt een klein Bradley-Terry-model: elke titel krijgt een sterkte, en de kans dat je A
 * boven B kiest is een sigmoïde van het verschil. De gewichten worden daarna de beginstand van het
 * smaakprofiel, zodat echte kijkbeurten ze meteen kunnen bijstellen.
 *
 * Alleen rekenwerk, deterministisch en te toetsen zonder de app (Apple: `VeyraPairwiseTaste`).
 * Er gaat niets naar een server: de keuzes blijven op deze pc.
 */
object PairwiseTaste {
    /** Minder paren dan dit zegt te weinig: dan blijft het model leeg in plaats van te gokken. */
    const val minimumChoices = 3

    /** Zoveel paren stelt de koude start voor (drie schermen van twee). */
    const val coldStartPairs = 6

    /** Na hoeveel keuzes de koude start klaar is. */
    const val coldStartThreshold = 5

    /** Een week tussen twee vragen; één vraag per week is genoeg om te leren zonder te zeuren. */
    const val questionIntervalMs = 7L * 86_400_000L

    /** Een koude start mag meteen; daarna pas na een week. */
    const val coldStartWatchEvents = 5

    /** Boven dit vertrouwen weet het model genoeg en is een extra vraag niet meer nodig. */
    const val confidentThreshold = 0.75

    /** De kenmerken waarop het model leert: alleen wat zonder extra netwerkverzoek bekend is. */
    fun features(candidate: PairwiseCandidate): Map<String, Double> {
        val result = LinkedHashMap<String, Double>()
        for (genre in candidate.genres) result["genre:$genre"] = 1.0
        candidate.decade?.let { result["decade:$it"] = 1.0 }
        candidate.isMovie?.let { result[if (it) "media:movie" else "media:series"] = 1.0 }
        return result
    }

    /** Sterkte van één titel: de som van de gewichten van zijn kenmerken. */
    fun strength(candidate: PairwiseCandidate, weights: Map<String, Double>): Double =
        features(candidate).entries.sumOf { (key, value) -> (weights[key] ?: 0.0) * value }

    /** De kans (0..1) dat je [first] boven [second] kiest, volgens de gewichten. */
    fun probability(first: PairwiseCandidate, second: PairwiseCandidate, weights: Map<String, Double>): Double {
        val a = strength(first, weights)
        val b = strength(second, weights)
        return 1.0 / (1.0 + exp(-(a - b)))
    }

    /**
     * Past Bradley-Terry aan op de keuzes met vaste-stapgradiënt (SGD) op de log-likelihood. Elke
     * keuze trekt de winnaar omhoog en de verliezer omlaag, met een stap die kleiner wordt naarmate
     * het model het al goed had. Geen willekeur: dezelfde keuzes geven altijd dezelfde gewichten.
     * De gewichten worden geschaald zodat het sterkste kenmerk 1 is.
     */
    fun fit(choices: List<PairwiseChoice>, rate: Double = 0.5, epochs: Int = 120): Map<String, Double> {
        if (choices.size < minimumChoices) return emptyMap()
        val weights = HashMap<String, Double>()
        repeat(max(1, epochs)) {
            for (choice in choices) {
                val winner = features(choice.winner)
                val loser = features(choice.loser)
                val difference = winner.entries.sumOf { (key, value) -> (weights[key] ?: 0.0) * value } -
                    loser.entries.sumOf { (key, value) -> (weights[key] ?: 0.0) * value }
                // De fout van de voorspelling: 1 als de winnaar zeker verloor, 0 als het al klopte.
                val error = 1.0 / (1.0 + exp(-difference))
                if (error <= 0.000_1) continue
                val step = rate * error
                for ((name, value) in winner) weights[name] = (weights[name] ?: 0.0) + step * value
                for ((name, value) in loser) weights[name] = (weights[name] ?: 0.0) - step * value
            }
        }
        return normalized(weights)
    }

    /**
     * Schaalt de gewichten zodat het sterkste kenmerk precies 1 is (en het zwakste -1), met een
     * kleine drempel tegen ruis: wat nauwelijks meewoog, valt weg.
     */
    fun normalized(weights: Map<String, Double>): Map<String, Double> {
        val largest = weights.values.maxOfOrNull { abs(it) } ?: 0.0
        if (largest <= 0.02) return emptyMap()
        val result = LinkedHashMap<String, Double>()
        for ((name, value) in weights) {
            val scaled = value / largest
            if (abs(scaled) >= 0.08) result[name] = scaled
        }
        return result
    }

    /** De genres die je volgens de keuzes het vaakst kiest, sterkste eerst. */
    fun preferredGenres(weights: Map<String, Double>, limit: Int = 3): List<String> =
        weights.filter { it.key.startsWith("genre:") && it.value > 0.0 }
            .toList()
            .sortedWith(
                compareByDescending<Pair<String, Double>> { it.second }
                    .thenBy { it.first },
            )
            .take(limit)
            .map { it.first.removePrefix("genre:") }

    /**
     * De genrebonus in het smaakprofiel: klein, want de keuzes zijn een startpunt en geen
     * kijkgeschiedenis. Het sterkste genre weegt het zwaarst; daarna loopt het snel af.
     */
    fun genreBonus(weights: Map<String, Double>, maximum: Double): Map<String, Double> {
        if (maximum <= 0.0) return emptyMap()
        val genres = preferredGenres(weights, limit = 4)
        if (genres.isEmpty()) return emptyMap()
        val bonus = LinkedHashMap<String, Double>()
        genres.forEachIndexed { index, genre ->
            bonus[genre] = maximum * if (index == 0) 1.0 else 0.7 / (index + 1)
        }
        return bonus
    }
}

/**
 * Bewaart de keuzes van "Leer Veyra kennen" in `pairwise-taste.json` naast de andere persoonlijke
 * bestanden (Apple: `VeyraPairwiseTasteStore`). Koude start en een latere vraag delen dezelfde
 * stand, zodat "Niet nu" niet morgen weer terugkomt.
 */
class PairwiseTasteStore(
    val file: Path,
    private val now: () -> Long = System::currentTimeMillis,
    /** Het actieve kijkprofiel; elk profiel leert zijn eigen paarvoorkeuren (Apple: `scopedKey`). */
    private val profile: () -> String? = { null },
) {
    companion object {
        /** Zoveel keuzes blijven bewaard; oudere vallen eruit. */
        const val MAX_CHOICES = 60
    }

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private var loadedFile: Path = activeFile()
    private var current: PairwiseState = load(loadedFile)

    private fun activeFile(): Path = WatchProfilesStore.scopedFile(file, profile())

    /** Wisselt van kijkprofiel: de bewaarde stand van dat profiel wordt geladen. */
    private fun ensureProfile() {
        val target = activeFile()
        if (target != loadedFile) {
            loadedFile = target
            current = load(target)
        }
    }

    private fun load(target: Path): PairwiseState = runCatching {
        if (!Files.exists(target)) return@runCatching PairwiseState()
        val text = Files.readString(target)
        runCatching { json.decodeFromString<PairwiseState>(text) }
            .getOrElse {
                runCatching { Files.writeString(target.resolveSibling("${target.fileName}.unreadable"), text) }
                PairwiseState()
            }
    }.getOrDefault(PairwiseState()).let { state ->
        val choices = state.choices
            .filter { it.winner.title.isNotBlank() || it.winner.genres.isNotEmpty() }
            .filter { it.loser.title.isNotBlank() || it.loser.genres.isNotEmpty() }
            .takeLast(MAX_CHOICES)
        val weights = state.weights.filterValues { it.isFinite() }
        PairwiseState(
            choices = choices,
            weights = weights,
            lastAskedAt = state.lastAskedAt,
            skipUntil = state.skipUntil,
            updatedAt = state.updatedAt,
        )
    }

    @Synchronized
    fun state(): PairwiseState {
        ensureProfile()
        return current
    }

    @Synchronized
    fun choices(): List<PairwiseChoice> {
        ensureProfile()
        return current.choices
    }

    @Synchronized
    fun weights(): Map<String, Double> {
        ensureProfile()
        return current.weights
    }

    @Synchronized
    fun count(): Int {
        ensureProfile()
        return current.choices.size
    }

    @Synchronized
    fun hasLearned(): Boolean {
        ensureProfile()
        return current.weights.isNotEmpty()
    }

    @Synchronized
    fun isColdStartDone(): Boolean {
        ensureProfile()
        return current.choices.size >= PairwiseTaste.coldStartThreshold
    }

    @Synchronized
    fun preferredGenres(): List<String> {
        ensureProfile()
        return PairwiseTaste.preferredGenres(current.weights)
    }

    /**
     * Onthoudt één keuze en herberekent het model. Zes keuzes zijn samen goedkoop, dus dit mag
     * meteen na de tik. De uitkomst gaat naar de aanroeper voor het smaakprofiel.
     */
    @Synchronized
    fun record(winner: PairwiseCandidate, loser: PairwiseCandidate, at: Long = now()): Map<String, Double> {
        ensureProfile()
        val choices = (current.choices + PairwiseChoice(winner, loser, at)).takeLast(MAX_CHOICES)
        val weights = PairwiseTaste.fit(choices)
        current = current.copy(
            choices = choices,
            weights = weights,
            lastAskedAt = at,
            skipUntil = null,
            updatedAt = at,
        )
        save()
        return weights
    }

    /** De vraag tonen: onthoud wanneer, zodat hij een week wegblijft. */
    @Synchronized
    fun markAsked(at: Long = now()) {
        ensureProfile()
        if (current.lastAskedAt == at) return
        current = current.copy(lastAskedAt = at)
        save()
    }

    /** "Niet nu": een week geen vraag. De keuzes en het geleerde model blijven staan. */
    @Synchronized
    fun skip(at: Long = now()) {
        ensureProfile()
        current = current.copy(
            skipUntil = at + PairwiseTaste.questionIntervalMs,
            lastAskedAt = at,
        )
        save()
    }

    @Synchronized
    fun reset() {
        ensureProfile()
        current = PairwiseState()
        runCatching { Files.deleteIfExists(loadedFile) }
    }

    /**
     * Is een vraag nu zinvol? Koude start meteen (nog weinig kijkgeschiedenis), daarna hoogstens één
     * keer per week en alleen zolang het model nog twijfelt. Weggeklikt betekent een week rust.
     */
    @Synchronized
    fun isDue(at: Long = now(), watchEvents: Int = 0, modelConfidence: Double = 0.0): Boolean {
        ensureProfile()
        val state = current
        val skipUntil = state.skipUntil
        if (skipUntil != null && at < skipUntil) return false
        val sinceAsked = state.lastAskedAt?.let { at - it } ?: Long.MAX_VALUE
        if (!state.isColdStartDone && watchEvents < PairwiseTaste.coldStartWatchEvents) {
            return sinceAsked >= PairwiseTaste.questionIntervalMs
        }
        if (modelConfidence >= PairwiseTaste.confidentThreshold) return false
        return sinceAsked >= PairwiseTaste.questionIntervalMs
    }

    /** De bonus voor het smaakprofiel (0.25: lichter dan je eigen genrekeuze van 0.5). */
    @Synchronized
    fun genreBonus(maximum: Double = 0.25): Map<String, Double> {
        ensureProfile()
        return PairwiseTaste.genreBonus(current.weights, maximum)
    }

    private fun save() {
        runCatching {
            val target = activeFile()
            target.toAbsolutePath().parent?.let { Files.createDirectories(it) }
            Files.writeString(target, json.encodeToString(current))
        }
    }
}

/**
 * Eén kaart in een paar: de titel (of het genre) met het beeld erbij. Alleen voor het scherm;
 * de bewaarde keuze is de [PairwiseCandidate].
 */
data class PairwiseCard(
    val candidate: PairwiseCandidate,
    val posterUrl: String? = null,
    val meta: String? = null,
    /** Terugval-icoon zonder poster (genre-vraag), zoals Apple's SF Symbol. */
    val symbol: String? = null,
) {
    val id: String get() = "${candidate.title}|${candidate.genres.joinToString(",")}"
}

data class PairwiseQuestion(
    val first: PairwiseCard,
    val second: PairwiseCard,
) {
    val id: String get() = first.id + "→" + second.id
}

/**
 * De vragen van de koude start (Apple: `VeyraPairwiseQuestions`): eerst echte titels met poster,
 * aangevuld met genreparen als er te weinig bruikbare titels zijn. Paart titels met zo verschillend
 * mogelijke genres (Jaccard-afstand), zodat elke keuze iets leert. Deterministisch: dezelfde lijst
 * geeft dezelfde paren.
 */
object PairwiseQuestions {
    /** Zonder netwerk (of zonder TMDB-token): dezelfde zes contrasten, alleen zonder posters. */
    fun fallback(): List<PairwiseQuestion> {
        val pairs = listOf(
            Triple("drama", "comedy", "theatermasks"),
            Triple("action", "romance", "flame"),
            Triple("documentary", "horror", "book"),
            Triple("thriller", "animation", "bolt"),
            Triple("science-fiction", "history", "sparkles"),
            Triple("crime", "family", "person.3"),
        )
        return pairs.map { (first, second, symbol) ->
            PairwiseQuestion(
                first = genreCard(first, symbol)!!,
                second = genreCard(second, symbol)!!,
            )
        }
    }

    private fun genreCard(slug: String, symbol: String): PairwiseCard? {
        val label = TasteChoices.available.firstOrNull { it.first == slug }?.second ?: return null
        return PairwiseCard(
            candidate = PairwiseCandidate(title = label, genres = listOf(slug)),
            posterUrl = null,
            meta = null,
            symbol = symbol,
        )
    }

    /** De vragen uit een lijst populaire titels (films en series). */
    fun build(candidates: List<CatalogItem>, count: Int = PairwiseTaste.coldStartPairs): List<PairwiseQuestion> {
        val seen = HashSet<String>()
        data class Usable(val item: CatalogItem, val genres: Set<String>)
        val usable = candidates.mapNotNull { item ->
            val genres = item.genreIds.mapNotNull { NowLogic.slugFor(item.kind, it) }.toSet()
            if (item.posterUrl(342).isNullOrBlank() || genres.isEmpty()) return@mapNotNull null
            val key = normalizedTitle(item.title)
            if (key.isEmpty() || !seen.add(key)) return@mapNotNull null
            // Zonder datum is het decennium geen echt kenmerk: dezelfde eis als Apple.
            if (item.releaseDate.isNullOrBlank() && item.year.isNullOrBlank()) return@mapNotNull null
            Usable(item, genres)
        }
        val remaining = usable.take(60).toMutableList()
        val questions = ArrayList<PairwiseQuestion>()
        while (questions.size < count && remaining.size >= 2) {
            val first = remaining[0]
            var bestIndex = -1
            var bestDistance = -1.0
            for (index in 1 until remaining.size) {
                val other = remaining[index]
                val shared = first.genres.intersect(other.genres).size
                val union = first.genres.union(other.genres).size
                val distance = 1.0 - shared.toDouble() / max(1, union).toDouble()
                if (distance > bestDistance) {
                    bestDistance = distance
                    bestIndex = index
                }
            }
            if (bestIndex < 0) break
            val second = remaining[bestIndex]
            val cardA = card(first.item) ?: break
            val cardB = card(second.item) ?: break
            questions.add(PairwiseQuestion(cardA, cardB))
            remaining.removeAt(bestIndex)
            remaining.removeAt(0)
        }
        return questions
    }

    /**
     * De vragen voor het scherm: de paar vragen uit TMDB-titels, aangevuld met genreparen tot
     * [PairwiseTaste.coldStartPairs] stuks (zoals Apple's `load()`).
     */
    fun withFallback(candidates: List<CatalogItem>): List<PairwiseQuestion> {
        val questions = build(candidates).toMutableList()
        if (questions.size < PairwiseTaste.coldStartPairs) {
            val existing = questions.map { it.first.candidate.genres }.toSet()
            fallback().filter { it.first.candidate.genres !in existing }
                .take(PairwiseTaste.coldStartPairs - questions.size)
                .forEach { questions.add(it) }
        }
        return questions.take(PairwiseTaste.coldStartPairs)
    }

    fun card(item: CatalogItem): PairwiseCard? {
        val ordered = item.genreIds.mapNotNull { NowLogic.slugFor(item.kind, it) }
        if (ordered.isEmpty()) return null
        val year = item.releaseDate?.take(4)?.toIntOrNull() ?: item.year?.take(4)?.toIntOrNull()
        val decade = year?.let { (it / 10) * 10 }
        val parts = ArrayList<String>()
        parts.add(if (item.kind == MediaKind.Movie) "Film" else "Serie")
        ordered.firstOrNull()?.let { parts.add(TasteChoices.label(it)) }
        if (year != null) parts.add(year.toString())
        val candidate = PairwiseCandidate(
            title = item.title,
            genres = ordered,
            decade = decade,
            isMovie = item.kind == MediaKind.Movie,
        )
        return PairwiseCard(
            candidate = candidate,
            posterUrl = item.posterUrl(342),
            meta = parts.joinToString(" · "),
        )
    }

    internal fun normalizedTitle(title: String): String =
        title.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
}
