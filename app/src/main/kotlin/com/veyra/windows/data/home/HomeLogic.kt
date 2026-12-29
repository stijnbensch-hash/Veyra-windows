package com.veyra.windows.data.home

import com.veyra.windows.data.settings.VeyraClock
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.personal.NowLogic
import com.veyra.windows.data.personal.NowReminder
import com.veyra.windows.data.personal.TasteChoices
import com.veyra.windows.data.playback.WatchProgressEntry
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Eén logo-kandidaat uit TMDB's `/images` (Apple: `ClearLogoService.TMDBImage`). */
data class LogoOption(
    val path: String,
    val language: String?,
    val voteAverage: Double,
    val aspectRatio: Double,
)

/** Eén aankomende aflevering of film voor de rij "Binnenkort" op Home. */
data class HomeUpcoming(
    val reminder: NowReminder,
    val dateLabel: String,
    val detail: String,
)

/**
 * Het rekenwerk van Home zonder netwerk of Compose, zodat de regels te toetsen zijn. Apple's Home is
 * sinds 6 december 2026 de Veyra Now-pagina met daaronder de eigen rijen (`VeyraHomeGroups`,
 * `VeyraHeroSpotlightModel`, `ClearLogoService`); dit bestand bevat de regels die los van het scherm
 * te bepalen zijn: welke titels de wissel vormen, hoe de hero draait, welk clearlogo wint, de
 * genre-namen, de kop van "Verder kijken" en de regels van "Binnenkort".
 */
object HomeLogic {
    /** Apple: `VeyraHeroRotation.intervalSeconds` — elke titel op Home staat zes seconden (27 december 2026). */
    const val ROTATION_SECONDS = 6
    /** Apple: `VeyraHeroRotation.catalogSeconds` — Films, Series en de streamingcatalogi doen er acht seconden over. */
    const val CATALOG_ROTATION_SECONDS = 8
    /** Hoeveel titels de wissel hoogstens heeft. */
    const val SPOTLIGHT_LIMIT = 12
    /** Hoeveel aanbevolen titels per "Omdat je ... keek"-rij op Home. */
    const val RAIL_LIMIT = 12
    /** Hoeveel "Omdat je ... keek"-rijen op Home staan (de rest van de zaadjes staat op Veyra Now). */
    const val RAIL_SEEDS = 2
    /** Hoeveel zaadjes "Voor jou" mag gebruiken (Apple: `VeyraForYou.seedCount`, 26 december 2026). */
    const val RECOMMENDED_SEEDS = 8
    /** Hoeveel titels "Aanbevolen voor jou" op Home toont (Apple: `voorJouItems`, één rij). */
    const val RECOMMENDED_LIMIT = 20
    /** Hoeveel titels "Omdat je dit keek" op Home toont (Apple: `VeyraHomeTasteRail`, standaard 18). */
    const val TASTE_LIMIT = 18
    /** Hoeveel titels "Binnenkort" op Home toont. */
    const val UPCOMING_LIMIT = 20
    /** Hoeveel collecties de rij "Collecties" op Home toont. */
    const val COLLECTION_LIMIT = 12
    /** Hoeveel titels de rij "Kijklijst" op Home toont (Apple: `VeyraWatchlistSection.limit`). */
    const val WATCHLIST_LIMIT = 20

    private val nl = Locale.forLanguageTag("nl-NL")
    private val dateFormat = DateTimeFormatter.ofPattern("EEEE d MMMM", nl)
    private val dayMonthFormat = DateTimeFormatter.ofPattern("EEE d MMM", nl)

    private val movieGenres = mapOf(
        28 to "Actie",
        12 to "Avontuur",
        16 to "Animatie",
        35 to "Komedie",
        80 to "Misdaad",
        99 to "Documentaire",
        18 to "Drama",
        10751 to "Familie",
        14 to "Fantasy",
        36 to "Geschiedenis",
        27 to "Horror",
        10402 to "Muziek",
        9648 to "Mysterie",
        10749 to "Romantiek",
        878 to "Sciencefiction",
        10770 to "TV-film",
        53 to "Thriller",
        10752 to "Oorlog",
        37 to "Western",
    )

    private val seriesGenres = mapOf(
        10759 to "Actie & avontuur",
        16 to "Animatie",
        35 to "Komedie",
        80 to "Misdaad",
        99 to "Documentaire",
        18 to "Drama",
        10751 to "Familie",
        10762 to "Kinderen",
        9648 to "Mysterie",
        10764 to "Reality",
        10765 to "Sciencefiction",
        10766 to "Soap",
        10767 to "Talk",
        10768 to "Oorlog & politiek",
        37 to "Western",
    )

    /** De genres van een titel als namen in het Nederlands (twee hoogstens, voor de metaregel). */
    fun genreNames(kind: MediaKind, genreIds: List<Int>): List<String> {
        val table = if (kind == MediaKind.Movie) movieGenres else seriesGenres
        return genreIds.mapNotNull { table[it] }.distinct()
    }

    fun genreLabel(kind: MediaKind, genreIds: List<Int>): String =
        genreNames(kind, genreIds).take(2).joinToString(", ")

    /**
     * De genrefilter-opties zoals op Apple's Films/Series (`MediaFiltersRowIOS`): alle genres van
     * dat soort, op naam gesorteerd. Hetzelfde register als de metaregels hierboven.
     */
    fun genreOptions(kind: MediaKind): List<Pair<Int, String>> {
        val table = if (kind == MediaKind.Movie) movieGenres else seriesGenres
        return table.entries.map { it.key to it.value }.sortedBy { it.second.lowercase(Locale.ROOT) }
    }

    fun genreName(kind: MediaKind, genreId: Int): String? =
        (if (kind == MediaKind.Movie) movieGenres else seriesGenres)[genreId]

    /**
     * De titels voor de hero-wissel: alleen wat een achtergrondbeeld heeft (Apple:
     * `HeroSpotlightLoader` laat titels zonder backdrop weg), zonder dubbele titels en begrensd.
     */
    /**
     * De hero gevuld uit de eerste lijst en de smaaklijst (Apple: `HeroSpotlightSettings.usesTaste`):
     * elke derde titel komt uit de smaaklijst, dubbele titels vallen weg en het geheel houdt
     * [limit] titels. Zonder smaaklijst verandert er niets.
     */
    fun heroMix(primary: List<CatalogItem>, taste: List<CatalogItem>, limit: Int = SPOTLIGHT_LIMIT): List<CatalogItem> {
        if (taste.isEmpty()) return primary.take(limit)
        val result = ArrayList<CatalogItem>()
        val seen = HashSet<String>()
        var p = 0
        var t = 0
        while (result.size < limit && (p < primary.size || t < taste.size)) {
            val useTaste = result.size % 3 == 2 && t < taste.size
            if (useTaste) {
                val item = taste[t++]
                if (seen.add(item.key)) result.add(item)
            } else if (p < primary.size) {
                val item = primary[p++]
                if (seen.add(item.key)) result.add(item)
            } else {
                val item = taste[t++]
                if (seen.add(item.key)) result.add(item)
            }
        }
        return result
    }

    fun spotlight(trending: List<CatalogItem>, limit: Int = SPOTLIGHT_LIMIT): List<CatalogItem> =
        trending.filter { it.backdropUrl() != null }.distinctBy { it.key }.take(limit.coerceAtLeast(0))

    /**
     * Mag de hero vanzelf naar de volgende titel wisselen? (Apple: de carrousel staat stil zolang een
     * speler open is, naast hover en een vaste hero.) W1477.
     */
    fun shouldRotate(size: Int, hovered: Boolean, playerOpen: Boolean, rotates: Boolean): Boolean =
        size > 1 && !hovered && !playerOpen && rotates

    /** De volgende titel in de wissel, ronddraaiend binnen de lijst. */
    fun nextIndex(current: Int, size: Int): Int {
        if (size <= 0) return 0
        return (current.coerceAtLeast(0) + 1) % size
    }

    /**
     * Waar de wissel verdergaat na een eerdere ronde (Apple: `VeyraHeroRotationCursor.resumeIndex`):
     * één titel na de laatst getoonde, zodat de app niet elke keer met dezelfde titel begint.
     */
    fun resumeIndex(afterId: String?, ids: List<String>): Int {
        if (ids.isEmpty()) return 0
        val index = afterId?.let { ids.indexOf(it) } ?: -1
        if (index < 0 || ids.size == 1) return 0
        return (index + 1) % ids.size
    }

    /** Bestandsextensies die de beeldlader tekent; SVG's vallen af (Apple: `isRasterLogo`). */
    private fun isRasterLogo(path: String): Boolean {
        val extension = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return extension == "png" || extension == "jpg" || extension == "jpeg" || extension == "webp"
    }

    /**
     * Heeft de titel een ondertitel na een dubbele punt ("Monster: The Lizzie Borden Story")? Dan is
     * een breed lockup-logo de veilige keuze en telt het liggende deel van het logo mee (Apple:
     * `MetadataTitleMatch.distinctiveQuery`).
     */
    fun hasSubtitle(title: String): Boolean {
        val cleaned = title.trim()
        val colon = cleaned.indexOf(':')
        if (colon < 0) return false
        val tail = cleaned.substring(colon + 1).trim().lowercase(Locale.ROOT)
        return tail.split(' ').filter { it.isNotBlank() }.size >= 2
    }

    /**
     * Kiest het clearlogo uit TMDB's `/images` (Apple: `ClearLogoService.chooseLogo`): eerst de
     * hoofdtaal, dan de terugvaltaal, dan taal-loze logo's, dan de rest; binnen een groep het hoogst
     * gewaardeerde rasterlogo. Bij een titel met ondertitel eerst een liggend logo (3:1 tot 6:1), dan
     * een breder band, anders liever geen logo dan een smal vierkant merk.
     */
    fun chooseLogo(
        logos: List<LogoOption>,
        primaryLanguage: String,
        fallbackLanguage: String,
        title: String,
    ): LogoOption? {
        val usable = logos.filter { it.path.isNotBlank() && isRasterLogo(it.path) }
        if (usable.isEmpty()) return null
        fun group(language: String?): List<LogoOption> = usable.filter { it.language == language }
        val ordered = listOf(group(primaryLanguage), group(fallbackLanguage), group(null), usable)
        fun best(candidates: List<LogoOption>): LogoOption? =
            candidates.maxWithOrNull(compareBy<LogoOption> { it.voteAverage }.thenBy { it.path })
        if (hasSubtitle(title)) {
            ordered.firstNotNullOfOrNull { group ->
                best(group.filter { it.aspectRatio >= 3.0 && it.aspectRatio <= 6.0 })
            }?.let { return it }
            ordered.firstNotNullOfOrNull { group ->
                best(group.filter { it.aspectRatio > 1.6 && it.aspectRatio <= 8.0 })
            }?.let { return it }
            return null
        }
        for (group in ordered) {
            best(group)?.let { return it }
        }
        return null
    }

    /** De klok in de kop van Home, in de gekozen tijdnotatie (Apple: `VeyraTimeFormat`). */
    fun clockText(now: LocalDateTime): String = VeyraClock.formatter(nl).format(now)

    /**
     * De datum in de kop van Home: "zondag 27 december". Zonder hoofdletter, zoals Apple's
     * `.dateTime.weekday(.wide).day().month(.wide)` in de Nederlandse taal (de weekdag is daar
     * klein geschreven; Windows zette er eerder "Zondag" van, wat afweek van Apple).
     */
    fun dateText(now: LocalDateTime): String = dateFormat.format(now)

    /**
     * De tijd rechtsboven een kaart, zoals Apple's `VeyraNowScreen.timeText`: vandaag alleen het
     * uur ("20:30"), morgen "Morgen 20:30", verder vooruit de korte dag en maand ("di 5 jan",
     * zonder uur). Een uitzending die in de gids op middernacht staat (een datum zonder tijdstip)
     * is geen tijdstip: dan "Vandaag", "Morgen" of "di 5 jan".
     */
    fun airingTime(epochMs: Long, now: LocalDateTime): String {
        val at = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
        val today = now.toLocalDate()
        val dateOnly = at.hour == 0 && at.minute == 0 && at.second == 0
        return when {
            dateOnly && at.toLocalDate() == today -> "Vandaag"
            dateOnly && at.toLocalDate() == today.plusDays(1) -> "Morgen"
            at.toLocalDate() == today -> VeyraClock.formatter(nl).format(at)
            at.toLocalDate() == today.plusDays(1) -> "Morgen ${VeyraClock.formatter(nl).format(at)}"
            else -> dayMonthFormat.format(at)
        }
    }

    /** De dag boven een kaart in "Binnenkort", zoals Apple's `timeText` bij een datum zonder uur. */
    fun upcomingDateLabel(date: LocalDate?, today: LocalDate): String = when {
        date == null -> "Datum nog onbekend"
        date == today -> "Vandaag"
        date == today.plusDays(1) -> "Morgen"
        else -> dayMonthFormat.format(date)
    }

    /**
     * Voegt herinneringen samen: wat de gebruiker zelf bewaarde blijft staan, wat uit de kijklijst
     * of Kronix' agenda volgde (de eerstvolgende aflevering van een serie) komt erbij als er nog
     * geen herinnering is.
     *
     * Eén herinnering per titel (`titleKey`), want de rij "Binnenkort" toont per titel één kaart
     * en de opslag bewaart er ook maar één. Kronix' agenda kan meerdere afleveringen van dezelfde
     * serie bevatten; daar wint de eerstvolgende datum (en zonder datum achteraan), zodat er geen
     * dubbele kaarten en dubbele LazyColumn-sleutels ontstaan.
     */
    fun mergeReminders(stored: List<NowReminder>, derived: List<NowReminder>): List<NowReminder> {
        // Dezelfde titel onder een andere sleutel (TMDB-id "tmdb:tv:42" tegen de lokale
        // "tmdb-t-42" van een herinnering uit de kijklijst) is één kaart, geen twee.
        fun identity(reminder: NowReminder): String =
            reminder.tmdbId?.takeIf { it > 0 }?.let { "tmdb:${if (reminder.isMovie) "movie" else "tv"}:$it" } ?: reminder.titleKey
        val kept = LinkedHashMap<String, NowReminder>()
        for (reminder in stored) kept.putIfAbsent(identity(reminder), reminder)
        // De exacte uitzendtijd uit de kalender vult een bewaarde herinnering zonder uur aan,
        // zolang het om dezelfde dag gaat: de gebruiker hield de datum, de kalender weet het tijdstip.
        for (candidate in derived) {
            val exact = candidate.airAt ?: continue
            val key = identity(candidate)
            val existing = kept[key] ?: continue
            if (existing.airAt != null) continue
            if (existing.date == null || existing.date != candidate.date) continue
            kept[key] = existing.copy(airAt = exact)
        }
        val upcoming = derived
            .filterNot { identity(it) in kept }
            .sortedWith(
                compareBy<NowReminder>(
                    { it.date == null },
                    { it.date ?: LocalDate.MAX },
                    { it.createdAt },
                ),
            )
            .distinctBy { identity(it) }
        return kept.values.toList() + upcoming
    }

    /** Apple's `UpcomingBentoCard.startsSoon`: begint een aflevering binnen dertig minuten? */
    const val STARTS_SOON_WINDOW_MS = 30 * 60_000L

    fun startsSoon(airAt: Long?, nowMillis: Long): Boolean =
        airAt != null && airAt > nowMillis && airAt - nowMillis <= STARTS_SOON_WINDOW_MS

    /** De rijen van "Binnenkort": herinneringen vanaf vandaag op datum, met de dag (en het uur als de kalender dat kent) als label. */
    fun upcoming(reminders: List<NowReminder>, today: LocalDate, limit: Int = UPCOMING_LIMIT): List<HomeUpcoming> {
        val days = NowLogic.timeline(reminders, today)
        return days.flatMap { day ->
            day.entries.map { entry ->
                val reminder = entry.reminder
                // Apple's `UpcomingItem.subtitle` (VeyraBentoTrakt.swift): afleveringscode met de
                // naam, anders alleen de code, en zonder code geen ondertitel. Een film zegt daar
                // dus niet "Film" en een serie zonder code niet "Nieuwe aflevering".
                val detail = upcomingDetail(reminder.episodeCode, reminder.episodeName)
                HomeUpcoming(
                    reminder = reminder,
                    dateLabel = NowLogic.upcomingWhen(reminder.date, reminder.airAt, today),
                    detail = detail,
                )
            }
        }.take(limit.coerceAtLeast(0))
    }

    /**
     * De regel onder een titel in "Binnenkort" zoals Apple's `UpcomingItem.subtitle`: "S02E03 · naam"
     * als de aflevering een eigen naam heeft, anders alleen "S02E03"; zonder code niets. Een
     * placeholder-titel ("Episode 3" naast "S02E03") telt als geen naam (`isGenericEpisodeTitle`).
     */
    fun upcomingDetail(episodeCode: String?, episodeName: String?): String {
        val code = episodeCode?.trim()?.takeIf { it.isNotEmpty() } ?: return ""
        val name = episodeName?.trim()?.takeIf { it.isNotEmpty() && !isGenericEpisodeTitle(it, code) }
        return if (name != null) "$code · $name" else code
    }

    /** Apple's `isGenericEpisodeTitle`: "Episode 10" / "Aflevering 10" zegt naast "S11E10" niets extra's. */
    fun isGenericEpisodeTitle(title: String, code: String?): Boolean {
        val digits = code?.substringAfterLast('E', "")?.takeIf { it.isNotEmpty() && it.all { ch -> ch.isDigit() } }
        // Leidende nullen weg ("S02E03" -> 3), zodat "Episode 3" én "Episode 03" wegvallen.
        val number = digits?.trimStart('0')?.ifEmpty { "0" }
        val pattern = if (number != null) {
            "^(Episode|Aflevering)\\s*0*$number$"
        } else {
            "^(Episode|Aflevering)\\s*\\d+$"
        }
        return Regex(pattern, RegexOption.IGNORE_CASE).matches(title.trim())
    }

    /**
     * De regel onder een titel in "Verder kijken", zoals Apple's Home-groep `home-continue`
     * (`VeyraHomeGroups.swift`) + `ContinueItem.subtitle`:
     *  - een film: "Film" (ook als het kijkitem geen jaar of aflevering heeft);
     *  - een aflevering met code én een eigen naam: "S2E4 · naam"; een generieke naam
     *    ("Episode 4" naast "S2E4") telt als geen naam (`isGenericEpisodeTitle`);
     *  - een aflevering met alleen een code: de code;
     *  - zonder code: het jaartal van de serie, en niets als dat er niet is (Apple's `default:
     *    year`), niet Windows' oude "Aflevering".
     */
    fun continueSubtitle(entry: WatchProgressEntry): String {
        if (!entry.isEpisode) return "Film"
        val code = entry.episodeCode?.trim()?.takeIf { it.isNotEmpty() }
        val name = entry.subtitle?.trim()?.takeIf { it.isNotEmpty() && !isGenericEpisodeTitle(it, code) }
        return when {
            code != null && name != null -> "$code · $name"
            code != null -> code
            else -> entry.year?.toString().orEmpty()
        }
    }

    /** De regel onder een aanbevolen titel: jaar en genre, zoals Apple's `recommendationCard`. */
    fun recommendationDetail(item: CatalogItem): String =
        listOfNotNull(
            item.year,
            genreLabel(item.kind, item.genreIds).takeIf { it.isNotBlank() },
        ).joinToString(" · ")

    /**
     * Het aantal titels van een collectie als tekst, zoals Apple's Now-groep `home-collections`
     * het in de tekstbalk zet: "\(collection.items.count) titels" (in het Nederlands met "1 titel").
     */
    fun collectionCount(count: Int): String = if (count == 1) "1 titel" else "$count titels"

    /**
     * De reden onder "Omdat je ... keek" (Apple: `VeyraTasteRail.railReason`): de twee sterkste
     * genres uit je smaakprofiel, en een herkomstregio als die er is ("Misdaad en Drama · Scandinavië").
     */
    fun tasteRailReason(genres: List<String>, regionCountries: List<String> = emptyList()): String? {
        val parts = ArrayList<String>()
        if (genres.isNotEmpty()) {
            parts.add(genres.take(2).joinToString(" en ") { TasteChoices.label(it) })
        }
        regionName(regionCountries)?.let { parts.add(it) }
        return if (parts.isEmpty()) null else parts.joinToString(" · ")
    }

    /** De regio in woorden zoals Apple's `VeyraSearchIntent.regionName`: Scandinavië of de landcodes naast elkaar. */
    fun regionName(countries: List<String>): String? {
        val codes = countries.map { it.trim().uppercase(Locale.ROOT) }.filter { it.isNotEmpty() }
        if (codes.isEmpty()) return null
        val scandinavia = setOf("SE", "DK", "NO", "FI", "IS")
        if (codes.toSet().containsAll(scandinavia)) return "Scandinavië"
        return codes.joinToString(", ")
    }
}
