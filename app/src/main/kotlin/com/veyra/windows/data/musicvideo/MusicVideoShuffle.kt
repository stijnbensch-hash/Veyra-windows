package com.veyra.windows.data.musicvideo

import kotlinx.serialization.Serializable

/**
 * Wat dit toestel van één clip heeft geleerd: hoe vaak je hem uitspeelde, hoe vaak je hem wegzapte, en wanneer je hem
 * voor het laatst hoorde.
 *
 * De drie velden zijn de enige signalen die een schudvolgorde nodig heeft, en ze zijn met opzet klein: een clip van
 * drie minuten zegt meer met "ik heb hem uitgehoord" dan met een duim. [lastPlayedAt] is epoch-milliseconden en 0 als
 * de clip nooit speelde.
 */
@Serializable
data class MusicVideoMemory(val plays: Int = 0, val skips: Int = 0, val lastPlayedAt: Long = 0L)

/**
 * Alles wat de slimme shuffle van dit toestel weet: per clip de stemmen ([clips]) en welke clips je het laatst hoorde
 * ([recent], meest recent eerst).
 *
 * [recent] bestaat naast de tijd omdat een **avond** langer duurt dan een clip: na twintig clips is elke clip "net
 * gehoord" en zegt de klok niets meer. De volgorde van [recent] zegt het dan nog wel — de clip van net staat vooraan,
 * die van een uur geleden achteraan — en dat is precies wat een tweede schudbeurt nodig heeft.
 */
@Serializable
data class MusicVideoTaste(
    val clips: Map<String, MusicVideoMemory> = emptyMap(),
    val recent: List<String> = emptyList(),
)

/**
 * De slimme schudvolgorde van de muziekvideo's (Apple: `VeyraMusicVideoShuffleRule`, Google TV's `MusicVideoShuffleRule`).
 *
 * WAAROM DIT BESTAAT
 * Een gewone shuffle trekt één keer lootjes en vergeet daarna alles. Twee keer "Schudden" op dezelfde lijst gaf dus
 * weer dezelfde clips bovenaan, en een clip die je gisteren drie keer hoorde kwam er net zo makkelijk weer in als een
 * die je nog nooit speelde. Dat is geen shuffle maar een dobbelsteen: hij is eerlijk en hij leert niets.
 *
 * WAT HIJ DOET
 * Elke clip krijgt een **gewicht** en de volgorde is een trekking zonder terugleggen met die gewichten
 * (Efraimidis–Spirakis: `u^(1/w)`, aflopend gesorteerd). Twee dingen bepalen het gewicht:
 *
 * 1. **Wachttijd.** Een clip die je net hoorde telt bijna niet mee en klimt in [COOLDOWN_MS] terug naar zijn volle
 *    kans. Het kwadraat daarvan is bewust: lineair gaf een clip van een minuut geleden al bijna de helft van de kans,
 *    en dan bleef dezelfde clip terugkomen. De **rang** in [MusicVideoTaste.recent] doet hetzelfde voor één avond, waar
 *    de klok te grof is.
 * 2. **Smaak.** Uitspelen is een stem vóór, wegzappen binnen [MIN_LISTEN_MS] een stem tegen. Dat weegt minder zwaar
 *    dan de wachttijd — anders zou de shuffle juist dezelfde lievelingsclips vooraan zetten — maar het beslist wel
 *    welke clip als eerste terugkomt als de wachttijd voorbij is.
 *
 * Daarna spreidt [spreadArtists] de artiesten: twee clips van dezelfde artiest achter elkaar is geen shuffle, ook al
 * is de trekking eerlijk. Alleen als er niets anders is om mee te ruilen blijft de herhaling staan.
 *
 * WAT HIJ NIET DOET
 * Geen verboden lijst en geen "nooit meer": een clip die je één keer wegzapte is niet verbannen, alleen even minder
 * gewild. Ook telt een voorbeeld van dertig seconden nooit mee: dat is een promotie, geen keuze (zie [outcome]).
 */
object MusicVideoShuffleRule {
    /** Zo lang duurt het voordat een net gehoorde clip weer volop meedoet. */
    const val COOLDOWN_MS = 7 * 24 * 60 * 60_000L

    /** Zoveel recente clips onthoudt de rang; daar voorbij beslist alleen de klok nog. */
    const val RECENT_RANKS = 300

    /** Zo breed is een trede binnen de recente lijst (Apple: `bandWidth`). */
    const val BAND_WIDTH = 5

    /** Korter dan dit in beeld en "volgende" is wegzappen, geen keuze voor de clip. */
    const val MIN_LISTEN_MS = 20_000L

    /** De bodem van het gewicht: een clip die je net hoorde is zeldzaam, niet onmogelijk. */
    const val MIN_WEIGHT = 0.05

    /** Hoe zwaar één wegzap telt tegenover één keer uitspelen. */
    const val SKIP_PENALTY = 1.5

    /** De smaak mag nooit helemaal beslissen: tussen deze twee grenzen blijft hij. */
    const val MIN_TASTE = 0.25
    const val MAX_TASTE = 1.0

    /** Meer clips dan dit onthoudt het toestel niet; de oudste vallen af (een lijst van tienduizend leert niets extra). */
    const val MAX_MEMORY = 600

    /** Wat één clip opleverde: een stem vóór, een stem tegen, of niets (een voorbeeld telt niet). */
    enum class Outcome { Played, Skipped, Ignored }

    /**
     * De uitkomst van een clip die uit beeld ging. Een voorbeeld van dertig seconden is altijd [Outcome.Ignored]: het is
     * promotiemateriaal, geen keuze van de kijker, en anders zou één voorbeeld de hele smaak van een clip bepalen.
     */
    fun outcome(listenedMs: Long, preview: Boolean): Outcome = when {
        preview -> Outcome.Ignored
        listenedMs >= MIN_LISTEN_MS -> Outcome.Played
        else -> Outcome.Skipped
    }

    /**
     * Het gewicht van één clip. Nooit nul: een clip die je net hoorde mag zeldzaam zijn, maar een lijst van één clip
     * moet hem nog steeds spelen.
     *
     * [rank] is de plek in [MusicVideoTaste.recent] (0 is net gehoord) of -1 als de clip daar niet in staat.
     */
    fun weight(memory: MusicVideoMemory, now: Long, rank: Int = -1): Double {
        val age = now - memory.lastPlayedAt
        // De wachttijd is de buitenste grens: pas als de klok het hele venster heeft zien verstrijken is een clip weer
        // volop beschikbaar, en dan valt er binnen de laatste [RECENT_RANKS] niets meer te dempen.
        val freshness = if (memory.lastPlayedAt <= 0L || age >= COOLDOWN_MS) 1.0 else {
            val byRank = if (rank < 0 || rank >= RECENT_RANKS) 1.0 else (rank + 1).toDouble() / RECENT_RANKS
            minOf(age.coerceAtLeast(0L).toDouble() / COOLDOWN_MS, byRank)
        }
        val rest = MIN_WEIGHT + (1.0 - MIN_WEIGHT) * freshness * freshness
        val taste = ((1.0 + memory.plays) / (1.0 + memory.skips * SKIP_PENALTY)).coerceIn(MIN_TASTE, MAX_TASTE)
        return rest * taste
    }

    /** Wat nooit of lang geleden speelde komt eerst; binnen de week gaat de oudste band voor (Apple: `tier`). */
    fun tier(memory: MusicVideoMemory, now: Long, rank: Int = -1): Int {
        if (memory.lastPlayedAt <= 0L || now - memory.lastPlayedAt >= COOLDOWN_MS) return 0
        if (rank < 0) return 1
        return 2 + (RECENT_RANKS - 1 - rank) / BAND_WIDTH
    }

    /** De plek van [id] in de recente lijst, of -1. */
    fun rank(taste: MusicVideoTaste, id: String): Int = taste.recent.indexOf(id)

    /**
     * De volgorde van [videos] als posities: een gewogen trekking zonder terugleggen, daarna de artiesten gespreid.
     * [keeping] blijft vooraan staan (de clip die nu speelt of die je zelf aanwees); de rest wordt geschud.
     *
     * Dezelfde [seed] geeft dezelfde volgorde, zodat de regel zonder randombron te toetsen is.
     */
    fun order(
        count: Int,
        videos: List<MusicVideo>,
        taste: MusicVideoTaste,
        now: Long,
        seed: Long,
        keeping: Int? = null,
    ): List<Int> {
        if (count <= 0) return emptyList()
        val kept = keeping?.takeIf { it in 0 until count }
        val pool = (0 until count).filter { it != kept }
        if (pool.isEmpty()) return listOfNotNull(kept)
        val random = MusicVideoRandom(seed)
        val tiers = HashMap<Int, Int>(pool.size)
        // De sleutel van Efraimidis en Spirakis: voor elke clip een uniform getal tot de macht 1/gewicht. Aflopend sorteren
        // geeft precies de kansverdeling van trekken zonder terugleggen met die gewichten, en dat in één keer.
        val keys = HashMap<Int, Double>(pool.size)
        for (index in pool) {
            val id = videos.getOrNull(index)?.id.orEmpty()
            val learned = taste.clips[id] ?: MusicVideoMemory()
            val weight = weight(learned, now, rank(taste, id)).coerceAtLeast(MIN_WEIGHT)
            keys[index] = Math.pow(unit(random), 1.0 / weight)
            tiers[index] = tier(learned, now, rank(taste, id))
        }
        // De trede is een grens: spreiden gebeurt binnen een trede, anders ruilt het een clip van net weer naar voren.
        val ordered = tiers.values.toSortedSet().flatMap { value ->
            spreadArtists(
                pool.filter { tiers[it] == value }.sortedWith(compareByDescending<Int> { keys[it] ?: 0.0 }.thenBy { it }),
                videos,
            )
        }
        return listOfNotNull(kept) + ordered
    }

    /**
     * Twee clips van dezelfde artiest achter elkaar: ruil de tweede met de eerstvolgende van een andere artiest. Greedy en
     * deterministisch; is er geen andere artiest meer over, dan blijft de herhaling staan in plaats van te verdwijnen.
     */
    fun spreadArtists(order: List<Int>, videos: List<MusicVideo>): List<Int> {
        if (order.size < 3) return order
        val result = order.toMutableList()
        fun artist(position: Int): String {
            val index = result.getOrNull(position) ?: return ""
            return MusicVideoSearchRule.normalize(videos.getOrNull(index)?.artist.orEmpty())
        }
        for (position in 1 until result.size) {
            val previous = artist(position - 1)
            if (previous.isEmpty() || artist(position) != previous) continue
            var other = position + 1
            while (other < result.size && artist(other) == previous) other++
            if (other >= result.size) continue
            val swap = result[position]
            result[position] = result[other]
            result[other] = swap
        }
        return result
    }

    /** Wat een clip toevoegt aan wat het toestel al wist: de stem bij zijn tellers, en hij komt vooraan in de recente lijst. */
    fun learn(taste: MusicVideoTaste, id: String, outcome: Outcome, now: Long): MusicVideoTaste {
        if (id.isBlank() || outcome == Outcome.Ignored) return taste
        val previous = taste.clips[id] ?: MusicVideoMemory()
        val learned = previous.copy(
            plays = previous.plays + (if (outcome == Outcome.Played) 1 else 0),
            skips = previous.skips + (if (outcome == Outcome.Skipped) 1 else 0),
            lastPlayedAt = now,
        )
        return trim(taste.copy(clips = taste.clips + (id to learned), recent = listOf(id) + taste.recent.filter { it != id }))
    }

    /** De [MAX_MEMORY] meest recente clips en de [RECENT_RANKS] laatste speelbeurten; de rest is oud genoeg om te vergeten. */
    fun trim(taste: MusicVideoTaste): MusicVideoTaste {
        val recent = taste.recent.distinct().take(RECENT_RANKS)
        if (taste.clips.size <= MAX_MEMORY) return taste.copy(recent = recent)
        val clips = taste.clips.entries.sortedByDescending { it.value.lastPlayedAt }.take(MAX_MEMORY)
            .associate { it.key to it.value }
        return MusicVideoTaste(clips, recent)
    }

    /**
     * Een uniform getal in (0,1]. De generator geeft 63 bruikbare bits; de bovenste 52 daarvan zijn precies de mantisse
     * van een double, dus dit is één deling en geen tweede randombron.
     */
    private fun unit(random: MusicVideoRandom): Double {
        val bits = (random.next() ushr 11) + 1
        return bits.toDouble() / (1L shl 52).toDouble()
    }
}
