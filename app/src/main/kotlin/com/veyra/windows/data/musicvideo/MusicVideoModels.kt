package com.veyra.windows.data.musicvideo

import kotlinx.serialization.Serializable
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/**
 * De identiteit van een muziekvideo en van een artiest (Apple: `MusicVideoIdentity`).
 *
 * Een clip heeft twee vindplaatsen: de catalogus van Apple (`musicvideo:itunes:<trackId>`) en YouTube
 * (`musicvideo:youtube:<videoId>`). Wat een clip is, is daarom het voorvoegsel `musicvideo:` en niet de track-id:
 * een lijst, de wachtrij en een geschiedenisregel horen een clip uit beide vindplaatsen hetzelfde te behandelen.
 */
object MusicVideoIdentity {
    const val CLIP_PREFIX = "musicvideo:"
    const val ITUNES_PREFIX = "musicvideo:itunes:"
    const val YOUTUBE_PREFIX = "musicvideo:youtube:"
    const val ARTIST_PREFIX = "artist:itunes:"

    fun video(trackId: Int) = ITUNES_PREFIX + trackId
    fun artist(artistId: Int) = ARTIST_PREFIX + artistId

    /** Het track-id uit een identiteit; een kaal getal wordt ook gelezen zodat een oude rij blijft werken. */
    fun trackId(contentId: String): Int? {
        val rest = if (contentId.startsWith(ITUNES_PREFIX)) contentId.removePrefix(ITUNES_PREFIX) else contentId
        val id = rest.toIntOrNull() ?: return null
        return id.takeIf { it > 0 }
    }

    /** De video-id uit een YouTube-identiteit, of null als het er geen is. */
    fun youTubeId(contentId: String): String? {
        if (!contentId.startsWith(YOUTUBE_PREFIX)) return null
        val id = contentId.removePrefix(YOUTUBE_PREFIX)
        if (id.length !in 6..32) return null
        return id.takeIf { it.all { c -> c.isLetterOrDigit() || c == '-' || c == '_' } }
    }

    fun artistId(contentId: String): Int? {
        val rest = if (contentId.startsWith(ARTIST_PREFIX)) contentId.removePrefix(ARTIST_PREFIX) else contentId
        return rest.toIntOrNull()?.takeIf { it > 0 }
    }

    /** Een clip is geen film of serie: alleen deze sleutel hoort als muziekvideo te tellen. */
    fun isMusicVideo(contentId: String): Boolean = contentId.startsWith(CLIP_PREFIX)
}

/**
 * Eén muziekvideo (Apple: `MusicVideo`). `previewUrl` is het enige veld dat een adres is; het blijft op het toestel
 * en wordt nooit in een lijst of in de wachtrij bewaard.
 *
 * [libraryAccountId] en [libraryItemId] zijn gevuld als de clip uit je eigen mediabibliotheek komt (Apple:
 * `VeyraLibraryClip`). Zo'n clip heeft geen catalogus-identiteit en kan dus niet in een Kronix-lijst.
 */
@Serializable
data class MusicVideo(
    val contentId: String = "",
    val trackId: Int = 0,
    val title: String,
    val artist: String = "",
    val artistId: Int? = null,
    val album: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val durationSeconds: Double? = null,
    val artworkUrl: String? = null,
    val previewUrl: String? = null,
    val storeUrl: String? = null,
    val source: String? = null,
    val libraryAccountId: String? = null,
    val libraryItemId: String? = null,
    val libraryName: String? = null,
    /** De soort clip (Apple: `VeyraMusicVideoKind`): `official`, `live`, `lyric`, `alternate`, `other`. */
    val kind: String? = null,
    /** Koppen voor het omslag van een eigen server (Jellyfin-token), nooit in de URL. */
    val artworkHeaders: Map<String, String> = emptyMap(),
) {
    val id: String
        get() = contentId.ifEmpty {
            "library:${libraryAccountId.orEmpty()}:${libraryItemId.orEmpty()}"
        }

    val artistContentId: String? get() = artistId?.let(MusicVideoIdentity::artist)
    val youTubeId: String? get() = MusicVideoIdentity.youTubeId(contentId)
    val isYouTube: Boolean get() = youTubeId != null
    val isLibrary: Boolean get() = !libraryItemId.isNullOrEmpty()

    /** Een clip uit de catalogus (geen eigen mediabestand): alleen die past in een lijst. */
    val isCatalog: Boolean get() = !isLibrary && MusicVideoIdentity.isMusicVideo(contentId)

    /** Een voorbeeld van dertig seconden: afspelen mag, als kijkbeurt tellen niet. */
    val hasPreview: Boolean get() = !previewUrl.isNullOrEmpty()

    val subtitle: String?
        get() {
            val parts = ArrayList<String>(2)
            if (artist.isNotBlank()) parts += artist
            year?.let { parts += it.toString() }
            return parts.joinToString(" · ").takeIf { it.isNotEmpty() }
        }

    val durationText: String?
        get() {
            val seconds = durationSeconds?.takeIf { it > 0 } ?: return null
            val total = seconds.toInt()
            return "%d:%02d".format(total / 60, total % 60)
        }

    /** Dezelfde clip zonder streamadres, voor opslag: een voorbeeldadres hoort niet in de voorkeuren. */
    fun withoutStream(): MusicVideo = if (previewUrl == null) this else copy(previewUrl = null)
}

/** Een artiest met zijn video's: de inhoud van de artiestpagina (Apple: `MusicVideoArtist`). */
data class MusicVideoArtist(
    val contentId: String,
    val artistId: Int,
    val name: String,
    val genre: String? = null,
    val artworkUrl: String? = null,
    val videos: List<MusicVideo> = emptyList(),
    val storeUrl: String? = null,
) {
    val id: String get() = contentId.ifEmpty { MusicVideoIdentity.artist(artistId) }
}

/** De soort clip die de app kent (Apple: `VeyraMusicVideoKind`). */
object MusicVideoKind {
    val all = listOf("official", "live", "lyric", "alternate", "other")

    fun fold(raw: String?): String? {
        val text = raw.orEmpty().trim().lowercase(Locale.ROOT)
        return text.takeIf { it in all }
    }

    fun isKnown(raw: String?): Boolean = fold(raw) != null
}

/** A–Z of Z–A op de titel (Apple: de rangschikking op de muziekvideolijst), en de sorteringen van een lijst. */
enum class MusicVideoSort(val title: String) {
    TitleAsc("A–Z"),
    TitleDesc("Z–A"),
    RecentlyAdded("Laatst toegevoegd"),
    MostPlayed("Meest bekeken"),
}

/**
 * De rangschikking van een muziekvideolijst. De collator doet wat een Nederlander verwacht ("Édith" bij de E), en de
 * artiest en het jaar beslissen alleen bij een gelijke titel: dat houdt de volgorde stabiel tussen twee verversingen.
 */
object MusicVideoSortRule {
    private fun collator(): Collator = Collator.getInstance(Locale("nl", "NL")).apply { strength = Collator.PRIMARY }

    fun sorted(
        videos: List<MusicVideo>,
        sort: MusicVideoSort,
        plays: Map<String, Int> = emptyMap(),
        addedAt: Map<String, Long> = emptyMap(),
    ): List<MusicVideo> = when (sort) {
        MusicVideoSort.TitleAsc -> byTitle(videos, ascending = true)
        MusicVideoSort.TitleDesc -> byTitle(videos, ascending = false)
        MusicVideoSort.RecentlyAdded -> videos.sortedWith(
            compareByDescending<MusicVideo> { addedAt[it.contentId] ?: addedAt[it.id] ?: 0L },
        )
        MusicVideoSort.MostPlayed -> MusicVideoFavorites.mostPlayed(videos, plays)
    }

    private fun byTitle(videos: List<MusicVideo>, ascending: Boolean): List<MusicVideo> {
        val collator = collator()
        val comparator = Comparator<MusicVideo> { a, b ->
            val byTitle = collator.compare(a.title, b.title)
            if (byTitle != 0) byTitle else {
                val byArtist = collator.compare(a.artist, b.artist)
                if (byArtist != 0) byArtist else (a.year ?: 0).compareTo(b.year ?: 0)
            }
        }
        val ordered = videos.sortedWith(comparator)
        return if (ascending) ordered else ordered.reversed()
    }
}

/**
 * Wanneer een lijst een muziekvideolijst is (Apple: `VeyraMusicVideoListRule`).
 *
 * De soort staat in de lijst zelf (`kind`): een nieuwe lijst is leeg en uit een lege lijst valt niets af te leiden.
 * Een lijst van vóór die regel heeft geen soort en telt als muziekvideolijst zolang hij helemaal uit clips bestaat,
 * zodat een bestaande lijst niet stil bij de films verdwijnt.
 */
object MusicVideoListRule {
    const val KIND = "musicvideo"
    const val TITLES_KIND = "titles"
    const val LIBRARY_KEY = "musicvideo:library"
    const val FAVORITES_KEY = "musicvideo:favorites"

    /**
     * De la waarin een clip staat (Apple: `VeyraMusicVideoListRule.sectionLetter`): de eerste letter of het eerste
     * cijfer, en "#" voor de rest. Accenten gaan er eerst af, zodat "Élodie" bij de E staat. Een cijfer is geen letter,
     * dus "1979" hoort onder "#" — niet onder de A, waar je hem niet zoekt.
     */
    fun sectionLetter(text: String?): String {
        val normalized = Normalizer.normalize(text.orEmpty(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").trim()
        val first = normalized.firstOrNull() ?: return "#"
        if (first.isDigit()) return "#"
        return if (first.isLetter()) first.uppercase(Locale.ROOT) else "#"
    }

    /** Waar de secties op gegroepeerd worden: de uitvoerder of de songtitel. */
    enum class SectionField(val title: String) {
        ARTIST("Artiest"),
        TITLE("Nummer");

        /** De waarde waar de letter en de volgorde vandaan komen; zonder die waarde valt hij terug op de andere. */
        fun key(video: MusicVideo): String {
            val artist = video.artist.trim()
            val title = video.title.trim()
            return when (this) {
                ARTIST -> artist.ifEmpty { title }
                TITLE -> title.ifEmpty { artist }
            }
        }
    }

    /**
     * De clips in alfabetische secties: A, B, C …, met "#" achteraan. De volgorde is dezelfde sleutel als de rest van
     * de app (uitvoerder, dan titel) en een gelijke sleutel houdt de plek in de lijst.
     */
    fun sections(videos: List<MusicVideo>, by: SectionField): List<Pair<String, List<MusicVideo>>> {
        val collator = Collator.getInstance(Locale("nl", "NL")).apply { strength = Collator.PRIMARY }
        val comparator = Comparator<MusicVideo> { a, b -> collator.compare(by.key(a), by.key(b)) }
        val ordered = videos.sortedWith(comparator)
        val groups = LinkedHashMap<String, MutableList<MusicVideo>>()
        for (video in ordered) groups.getOrPut(sectionLetter(by.key(video))) { mutableListOf() }.add(video)
        // A–Z en dan "#": de cijfers en de tekens staan achteraan.
        val byLetter = Comparator<MutableMap.MutableEntry<String, MutableList<MusicVideo>>> { a, b ->
            when {
                a.key == b.key -> 0
                a.key == "#" -> 1
                b.key == "#" -> -1
                else -> a.key.compareTo(b.key)
            }
        }
        return groups.entries.sortedWith(byLetter).map { it.key to it.value.toList() }
    }

    fun isClipList(contentIds: List<String>): Boolean =
        contentIds.isNotEmpty() && contentIds.all(MusicVideoIdentity::isMusicVideo)

    fun isMusicVideoList(kind: String?, contentIds: List<String>): Boolean {
        if (kind == KIND) return true
        if (!kind.isNullOrEmpty()) return false
        return isClipList(contentIds)
    }

    /** Kan een clip op deze lijst? Een lege lijst wel; een gemengde lijst niet meer. */
    fun canTakeClip(kind: String?, contentIds: List<String>): Boolean {
        if (kind == KIND) return true
        if (!kind.isNullOrEmpty()) return false
        return contentIds.none { !MusicVideoIdentity.isMusicVideo(it) }
    }

    /** Kan een film of serie op deze lijst? Een muziekvideolijst niet. */
    fun canHoldTitle(contentIds: List<String>): Boolean =
        contentIds.none(MusicVideoIdentity::isMusicVideo)
}

/** De artiest van een clip als route (Apple: `VeyraMusicVideoSearchRule.artistRoute`). */
data class MusicVideoArtistRoute(val key: String, val artistId: Int, val name: String)

/**
 * De regels van het zoeken naar clips in het zoekscherm (Apple: `VeyraMusicVideoSearchRule`), los van het scherm.
 */
object MusicVideoSearchSectionRule {
    /** Korter dan twee tekens is geen zoekopdracht: één letter levert alleen ruis op en kost een verzoek. */
    fun canSearch(term: String): Boolean = term.trim().length >= 2

    /**
     * De artiesttegel hoort er alleen te staan als de **eerste** treffer een artiest-id meedraagt. Een rij uit de
     * topfeed heeft dat niet, en dan zou de tegel naar een lege pagina gaan (`artistRoute(in:)`).
     */
    fun artistRoute(videos: List<MusicVideo>): MusicVideoArtistRoute? = artistRoute(videos.firstOrNull())

    /** De artiest van één clip als route. Een clip zonder id (eigen mediabestand) routeert op zijn naam. */
    fun artistRoute(video: MusicVideo?): MusicVideoArtistRoute? {
        val name = video?.artist?.trim().orEmpty()
        if (name.isEmpty()) return null
        val id = video?.artistId?.takeIf { it > 0 }
        return if (id != null) MusicVideoArtistRoute(MusicVideoIdentity.artist(id), id, name)
        else MusicVideoArtistRoute("name|$name", 0, name)
    }

    /**
     * Waar de clip al staat, als teken op de kaart bij het zoeken (Apple: `membership`): de bibliotheek gaat voor,
     * anders de eerste lijstnaam.
     */
    fun membership(contentId: String, held: List<Held>): String? {
        val id = contentId.trim()
        if (id.isEmpty()) return null
        val mine = held.filter { it.contentId == id }
        if (mine.isEmpty()) return null
        if (mine.any { it.isLibrary }) return MusicVideoBadgeRule.IN_LIBRARY
        val name = mine.first().listName.trim()
        return name.takeIf { it.isNotEmpty() }
    }

    /** Eén plek waar een clip kan staan, voor [membership]. */
    data class Held(val contentId: String, val listName: String, val isLibrary: Boolean)
}

/**
 * De beurt van één verzoek aan Apple, los van de klok en van het netwerk (Apple: `MusicVideoRequestPace`).
 *
 * Apple telt ongeveer twintig verzoeken per minuut. De beurt wordt vóór het wachten gereserveerd: twee vragen die
 * tegelijk aankomen lezen dezelfde stand en schuiven de tweede naar de volgende vrije plek in plaats van mee te liften.
 */
object MusicVideoRequestPace {
    /** @return het aantal milliseconden wachten en het tijdstip van deze beurt. */
    fun slot(now: Long, last: Long, gap: Long): Pair<Long, Long> {
        val earliest = last + gap.coerceAtLeast(0)
        val at = if (earliest > now) earliest else now
        return (at - now).coerceAtLeast(0) to at
    }
}

/**
 * De regels van de wachtrij (Apple: `VeyraMusicVideoQueueRule`), los van de speler.
 *
 * De volgorde is een lijst posities: de volgorde wordt één keer gekozen, zodat "volgende" altijd de volgende in die
 * volgorde is en niet elke keer opnieuw loot. Aan het einde stopt de lijst; een clip die je niet vroeg opnieuw begint
 * is een fout, geen functie. Hoe die volgorde tot stand komt (gewichten, wachttijd, artiesten spreiden) staat in
 * [MusicVideoShuffleRule].
 */
object MusicVideoQueueRule {
    /** Gaat de rij na het einde van deze clip door? Een hele clip wel; een voorbeeld van dertig seconden niet. */
    fun continuesAfterEnd(isPreview: Boolean): Boolean = !isPreview

    /** De volgende positie in de volgorde, of null aan het einde. Geen lus. */
    fun next(after: Int, order: List<Int>): Int? = (after + 1).takeIf { it in order.indices }

    fun previous(before: Int, order: List<Int>): Int? = (before - 1).takeIf { it in order.indices }

    /** De clip die op deze positie speelt. */
    fun videoAt(position: Int, order: List<Int>, videos: List<MusicVideo>): MusicVideo? =
        order.getOrNull(position)?.let { videos.getOrNull(it) }
}

/** Een eigen generator, zodat dezelfde seed dezelfde volgorde geeft en de regel zonder randombron te toetsen is. */
internal class MusicVideoRandom(seed: Long) {
    private var state = (seed xor 0x9E3779B97F4A7C15uL.toLong()).let { if (it == 0L) 0x2545F4914F6CDD1DuL.toLong() else it }

    /** xorshift64*: klein, snel en goed genoeg voor een schudvolgorde. */
    fun next(): Long {
        var x = state
        x = x xor (x ushr 12)
        x = x xor (x shl 25)
        x = x xor (x ushr 27)
        state = x
        return (x * 0x2545F4914F6CDD1DuL.toLong()).toULong().toLong() ushr 1
    }
}

/**
 * Samenvoegen en ontdubbelen van eigen clips tegen de catalogus (Apple's `VeyraMusicVideoSearchSection`).
 *
 * Een clip uit je eigen mediabibliotheek en dezelfde clip uit de catalogus zijn hetzelfde nummer: de catalogusversie
 * wint, want die heeft een hoes en een identiteit waarmee hij in een lijst kan. De vergelijking is op **titel én
 * artiest**: een gastartiest telt mee en een onbekende artiest verbergt niets.
 */
object MusicVideoSearchRule {
    fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), " ").trim()

    fun sameTitle(title: String?, artist: String?): String = normalize(title.orEmpty()) + "|" + normalize(artist.orEmpty())

    /** De catalogus eerst, dan de eigen clips die nog niet in de catalogus staan. */
    fun merge(catalog: List<MusicVideo>, own: List<MusicVideo>, limit: Int): List<MusicVideo> {
        val seen = HashSet<String>()
        val merged = ArrayList<MusicVideo>(catalog.size + own.size)
        for (video in catalog) {
            val key = sameTitle(video.title, video.artist)
            if (seen.add(key)) merged += video
            if (merged.size >= limit) return merged
        }
        for (video in own) {
            val key = sameTitle(video.title, video.artist)
            if (seen.add(key)) merged += video
            if (merged.size >= limit) return merged
        }
        return merged
    }

    /** De eigen clips die niet in de catalogus staan, in hun eigen volgorde. */
    fun ownOnly(catalog: List<MusicVideo>, own: List<MusicVideo>): List<MusicVideo> {
        val keys = catalog.map { sameTitle(it.title, it.artist) }.toSet()
        return own.filter { sameTitle(it.title, it.artist) !in keys }
    }
}

/** Wanneer de "nu speelt"-kaart in beeld staat (Apple: `VeyraMusicVideoMtvRule`). */
object MusicVideoMtvRule {
    /** Hoe lang de kaart aan het begin blijft staan. */
    const val LINGER_MS = 6_000L

    /** Zo lang voor het einde komt hij terug en blijft tot de clip voorbij is, zoals op een muziekzender. */
    const val END_LEAD_MS = 10_000L

    fun isEnding(positionMs: Long, durationMs: Long): Boolean =
        durationMs > LINGER_MS + END_LEAD_MS && positionMs > 0 && durationMs - positionMs <= END_LEAD_MS

    /** Of de kaart bij deze stand hoort: aan het begin (eerste 6 s) en in de laatste 10 s. */
    fun shows(playedMs: Long, durationMs: Long, hasClip: Boolean, screenFree: Boolean, preview: Boolean): Boolean {
        if (preview || !hasClip || !screenFree) return false
        if (playedMs < LINGER_MS) return true
        return isEnding(playedMs, durationMs)
    }
}

/** Eén uitgekeken beurt van een clip, voor de telling "bekeken" (Apple: `VeyraWatchEvent`). */
@Serializable
data class MusicVideoWatch(
    val contentId: String,
    val startedAt: Long,
    val endedAt: Long = startedAt,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val completed: Boolean = false,
)

/** Favorieten en "bekeken" bij clips, met dezelfde regels als de Apple-app en Google TV. Puur. */
object MusicVideoFavorites {
    /** De vaste sleutel van favorieten. */
    const val KEY = MusicVideoListRule.FAVORITES_KEY

    /**
     * Uitgekeken beurten per clip; een volgende telt pas tien minuten na de vorige en na minstens de helft spelen.
     * Gelijk aan Google TV's `MusicVideoFavorites.plays`.
     */
    fun plays(events: List<MusicVideoWatch>): Map<String, Int> {
        val counts = HashMap<String, Int>()
        val lastEnd = HashMap<String, Long>()
        events.filter { it.completed && MusicVideoIdentity.isMusicVideo(it.contentId) }
            .sortedBy { it.endedAt }
            .forEach { event ->
                val previous = lastEnd[event.contentId]
                val started = event.endedAt - event.positionMs
                if (previous == null || (started >= previous + 600_000 && (event.durationMs <= 0 || event.positionMs * 2 >= event.durationMs))) {
                    counts[event.contentId] = (counts[event.contentId] ?: 0) + 1
                }
                lastEnd[event.contentId] = maxOf(previous ?: 0L, event.endedAt)
            }
        return counts
    }

    /** "Meest bekeken": alleen bekeken clips, de meeste keren eerst; gelijke stand houdt de eigen volgorde. */
    fun mostPlayed(videos: List<MusicVideo>, plays: Map<String, Int>): List<MusicVideo> =
        videos.filter { (plays[it.contentId] ?: 0) > 0 }.sortedByDescending { plays[it.contentId] ?: 0 }

    /** Het teken bij een clip: hartje voor een favoriet, vinkje met het aantal keer bekeken. */
    fun mark(favorite: Boolean, plays: Int): String? = listOfNotNull(
        if (favorite) "♥" else null,
        if (plays == 1) "✓ Bekeken" else if (plays > 1) "✓ ${plays}×" else null,
    ).joinToString("  ").ifEmpty { null }
}

/** De tekens op een clip (Apple: W735/W740/W741/W744, Google TV's `MusicVideoBadgeRule`). Puur. */
object MusicVideoBadgeRule {
    /** De sleutel van de ene bibliotheek met clips, dezelfde als op de site en in de Apple-clients (W678). */
    const val LIBRARY_KEY = MusicVideoListRule.LIBRARY_KEY

    /** Het woord op de kaart als een clip in de bibliotheek staat (dezelfde tekst als in de Apple-clients). */
    const val IN_LIBRARY = "In bibliotheek"

    /** Het korte woord voor de soort clip, of null voor "other" en voor iets wat deze app niet kent. */
    fun kindBadge(kind: String?): String? = when (kind?.trim()?.lowercase(Locale.ROOT)) {
        "official" -> "Official"
        "live" -> "Live"
        "lyric" -> "Lyric"
        "alternate" -> "Alt"
        else -> null
    }

    /** Waar de clip al staat, uit het antwoord van de hub (W742): de bibliotheek gaat voor, anders de eerste lijstnaam. */
    fun placeBadge(inLibrary: Boolean?, lists: List<String>?): String? {
        if (inLibrary == null) return null
        if (inLibrary) return IN_LIBRARY
        return lists?.firstOrNull { it.isNotBlank() }?.trim()
    }

    /** De tekens bij een zoek- of ontdektreffer: de soort en de vindplaats. */
    fun badges(video: MusicVideo): List<String> = buildList {
        kindBadge(video.kind)?.let(::add)
        if (video.isYouTube) add("YouTube")
    }

    /**
     * De tekens van een clip op een plank: in een lijst zegt hij dat de clip ook in de bibliotheek staat, en in de
     * bibliotheek zegt hij in welke lijsten hij nog meer staat.
     */
    fun shelfBadges(
        contentId: String,
        inLibraryShelf: Boolean,
        libraryIDs: Set<String>,
        listNames: Map<String, List<String>>,
        maxNames: Int = 2,
    ): List<String> {
        if (!inLibraryShelf) return if (contentId in libraryIDs) listOf(IN_LIBRARY) else emptyList()
        val names = listNames[contentId].orEmpty()
        if (names.isEmpty()) return emptyList()
        val shown = names.take(maxNames.coerceAtLeast(1))
        val rest = names.size - shown.size
        return if (rest > 0) shown + "+$rest" else shown
    }
}

/**
 * Welke lijsten het paneel "Toevoegen aan lijst" toont (Apple: `VeyraMusicVideoAddRule`, W684).
 *
 * Drie beslissingen horen niet bij het scherm: (1) de bibliotheek staat er altijd, ook als hij nog niet bestaat --
 * een clip bewaren is de gewoonste daad van dit paneel; (2) een film- of serielijst hoort er niet bij, want een clip
 * erop maakt er een gemengde lijst van die uit Muziekvideo's verdwijnt; (3) een mediabestand van je eigen server heeft
 * geen `musicvideo:`-sleutel en past niet in een lijst.
 */
object MusicVideoAddRule {
    /** Eén lijst zoals het paneel hem nodig heeft: de sleutel, de naam, de soort en wat erin staat. */
    data class Source(val id: String, val name: String, val kind: String?, val contentIDs: List<String>)

    /** Eén regel in het paneel: de bibliotheek of een eigen lijst. */
    data class Target(val id: String, val name: String, val count: Int, val included: Boolean, val isLibrary: Boolean)

    /** Kan deze clip in een lijst? Alleen een clip met de identiteit die de lijst kent. */
    fun canAdd(contentId: String): Boolean = MusicVideoIdentity.isMusicVideo(contentId)

    /** De keuzes voor dit paneel: eerst de bibliotheek, daarna de cliplijsten in de volgorde van de aanroeper. */
    fun targets(sources: List<Source>, clip: String): List<Target> {
        var library: Target? = null
        val lists = ArrayList<Target>()
        for (source in sources) {
            val included = source.contentIDs.contains(clip)
            if (source.id == MusicVideoBadgeRule.LIBRARY_KEY) {
                library = Target(source.id, source.name, source.contentIDs.size, included, true)
                continue
            }
            // Alleen een lijst die zelf bij Muziekvideo's hoort. Een lijst zonder soort en zonder regels is onbeslist en
            // hoort hier niet: dan zou elke lege film- of serielijst als clipbestemming opduiken.
            if (!MusicVideoListRule.isMusicVideoList(source.kind, source.contentIDs)) continue
            lists += Target(source.id, source.name, source.contentIDs.size, included, false)
        }
        val first = library ?: Target(MusicVideoBadgeRule.LIBRARY_KEY, "Bibliotheek", 0, false, true)
        return listOf(first) + lists
    }

    /**
     * De bestaande muziekvideolijst met deze naam (Apple: `VeyraKronixLists.musicVideoList(named:in:)`).
     *
     * Een tweede lijst met dezelfde naam is geen nieuwe lijst maar een dubbeling: dezelfde clip staat er dan twee keer
     * in, in twee lijsten die je niet uit elkaar houdt.
     */
    fun listNamed(name: String, sources: List<Source>): Source? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        return sources.firstOrNull { source ->
            MusicVideoListRule.isMusicVideoList(source.kind, source.contentIDs) &&
                source.name.trim().equals(clean, ignoreCase = true)
        }
    }
}

/** De kijkfilters van een muziekvideolijst (Apple: `VeyraMusicVideoListRule`, W748). */
object MusicVideoFilterRule {
    /** De tientallen die voorkomen, nieuwste eerst; 0 staat voor "zonder jaar" en komt achteraan. */
    fun decades(videos: List<MusicVideo>): List<Int> {
        val found = videos.mapNotNull { it.year?.takeIf { year -> year > 0 }?.let { year -> year / 10 * 10 } }
            .distinct().sortedDescending()
        return if (videos.any { (it.year ?: 0) <= 0 }) found + 0 else found
    }

    fun filtered(
        videos: List<MusicVideo>,
        decade: Int?,
        letter: String?,
        field: MusicVideoListRule.SectionField,
    ): List<MusicVideo> {
        val byDecade = if (decade == null) videos else videos.filter {
            val year = it.year ?: 0
            if (decade == 0) year <= 0 else year >= decade && year < decade + 10
        }
        if (letter == null) return byDecade
        return MusicVideoListRule.sections(byDecade, field).firstOrNull { it.first == letter }?.second.orEmpty()
    }

    /** De laatst toegevoegde eerst; zonder tijdstip beslist de plek in de lijst. De lijst zelf verandert niet. */
    fun lastAdded(videos: List<MusicVideo>, entries: List<MusicVideoListEntry>): List<MusicVideo> {
        val stamps = entries.associate { it.contentId to (it.addedAt to it.position) }
        return videos.sortedWith(
            compareByDescending<MusicVideo> { stamps[it.contentId]?.first ?: 0L }
                .thenByDescending { stamps[it.contentId]?.second ?: 0 },
        )
    }
}

/** Eén regel in een eigen muziekvideolijst (Apple: `VeyraKronixListEntry`): titel, artiest, jaar en hoes gaan mee. */
@Serializable
data class MusicVideoListEntry(
    val contentId: String,
    val title: String,
    val artist: String = "",
    val artworkUrl: String? = null,
    val year: Int? = null,
    val kind: String? = null,
    val album: String? = null,
    val addedAt: Long = 0L,
    val position: Int = 0,
)

/**
 * Een eigen muziekvideolijst (Apple: `VeyraKronixList`). Op Windows staan de lijsten op dit toestel in
 * `musicvideos.json`; er is nog geen Kronix-koppeling, dus een lijst is dezelfde lijst op deze pc.
 */
@Serializable
data class MusicVideoList(
    val id: String,
    val name: String,
    /** `musicvideo` voor een cliplijst; zie [MusicVideoListRule]. */
    val kind: String? = MusicVideoListRule.KIND,
    val entries: List<MusicVideoListEntry> = emptyList(),
    val createdAt: Long = 0L,
) {
    val contentIds: List<String> get() = entries.map { it.contentId }
    val isLibrary: Boolean get() = id == MusicVideoListRule.LIBRARY_KEY
    val isFavorites: Boolean get() = id == MusicVideoListRule.FAVORITES_KEY || name.trim().equals("Favorieten", ignoreCase = true)

    /** De lijst omzetten naar clips voor de speler en het raster; de bewaarde velden zijn genoeg als de catalogus zwijgt. */
    fun videos(): List<MusicVideo> = entries.sortedBy { it.position }.map { entry ->
        MusicVideo(
            contentId = entry.contentId,
            trackId = MusicVideoIdentity.trackId(entry.contentId) ?: 0,
            title = entry.title,
            artist = entry.artist,
            album = entry.album,
            year = entry.year,
            artworkUrl = entry.artworkUrl,
            kind = entry.kind,
            source = MusicVideoIdentity.youTubeId(entry.contentId)?.let { "youtube" },
        )
    }

    companion object {
        /** De volgorde van de kaarten: Bibliotheek eerst, Favorieten ernaast, daarna de rest in hun eigen volgorde. */
        fun ordered(lists: List<MusicVideoList>): List<MusicVideoList> = lists.sortedBy {
            when {
                it.id == MusicVideoListRule.LIBRARY_KEY -> 0
                it.id == MusicVideoListRule.FAVORITES_KEY -> 1
                else -> 2
            }
        }
    }
}
