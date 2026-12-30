package com.veyra.windows.data.home

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.time.ZonedDateTime

/**
 * Eén rij op Home (Apple: `BentoTile` uit `VeyraHomeLayout.swift`): een blok dat je in
 * Instellingen > Home > Indeling aan of uit kunt zetten en in volgorde kunt verplaatsen.
 * De sleutels volgen Apple waar de rij hetzelfde is (`volgende`, `vandaag`, `streaming`,
 * `voorJou`, `nieuwOpZenders`, `collecties`, `gedeeld`, `vrienden`, `shelves`, `muziekvideos`);
 * `live`, `queue`, `meerzoals` en `nieuwAfgelopen` zijn de rijen die Apple's Now-pagina op de
 * Mac kent maar die in `BentoTile` geen eigen tegel hebben. `sport` volgt Apple's
 * `BentoTile.sport` ("Live sport en competities").
 */
enum class HomeRow(val key: String, val title: String, val detail: String) {
    // De volgorde van de declaraties is de standaardvolgorde op Home. Op de Mac en Apple TV is
    // Home de Veyra Now-pagina (`VeyraNowScreen.homeBlocks` + `nowScreenHomeGroups` in
    // `VeyraHomeGroups.swift`): eerst Verder kijken en Binnenkort bovenaan, dan de tv-gids, mijn
    // rij, de aanbevelingen ("Voor jou", "Meer zoals"), en daarna de rest (streamingdiensten,
    // nieuw op je zenders, nieuw afgelopen, collecties, gedeeld, planken). De rijen van de oude
    // iPhone-Home (podcasts, muziekvideo's, kijklijst, trending, smaak, sport, IPTV, releases)
    // staan daar niet op en komen daarom achteraan; je kunt ze in de indeling zelf verplaatsen.
    Continue("volgende", "Verder kijken", "Titels die je nog aan het kijken bent"),
    Upcoming("vandaag", "Binnenkort", "Aankomende afleveringen en films"),
    Guide("live", "TV-gids", "Wat er nu op je favoriete zenders loopt"),
    Queue("queue", "Mijn rij", "Titels die je straks wilt kijken"),
    // De tijdvakgroepen van Apple's Now-pagina (`VeyraNowGrouping`: JOUW TEAMS, NU, LATER VANDAAG,
    // ZOJUIST), tussen "Mijn rij" en de aanbevelingen. Op Home vallen de dagrijen van "Binnenkort"
    // weg (Apple: `dropsDayRows`); wat een andere dag begint, staat in de rij "Binnenkort".
    Teams("jouwTeams", "Jouw teams", "Live en komende wedstrijden van je favoriete teams"),
    Now("nu", "Nu", "Wat er nu live is op tv en in de sport"),
    LaterToday("laterVandaag", "Later vandaag", "Wat er vandaag nog op je zenders en in de sport begint"),
    Recent("zojuist", "Zojuist", "Net afgelopen wedstrijden en gemiste uitzendingen van je favorieten"),
    Recommended("voorJou", "Voor jou", "Suggesties uit je kijklijst"),
    MoreLike("meerzoals", "Meer zoals je laatst keek", "Titels die lijken op wat je het laatst bekeek"),
    Streaming("streaming", "Streamingdiensten", "Netflix, Disney+ en andere diensten"),
    NewOnChannels("nieuwOpZenders", "Nieuw op je zenders", "Nieuwe series en seizoenen op je favoriete live-zenders"),
    NewOnChannelsPast("nieuwAfgelopen", "Nieuw afgelopen 2 weken", "Wat de afgelopen twee weken nieuw op je zenders stond"),
    Collections("collecties", "Jouw collecties", "Je eigen filmcollecties"),
    Shared("gedeeld", "Gedeeld met jou", "Aanbevelingen en lijsten van vrienden (Kronix)"),
    Shelves("shelves", "Eigen planken", "Zelf gemaakte planken uit Instellingen"),
    // Rijen van de oude iPhone-Home en Windows-eigen uitbreidingen (niet op Apple's Now-pagina).
    Podcasts("podcasts", "Podcasts: verder luisteren", "Afleveringen waar je middenin zit"),
    PodcastsNew("podcastsNieuw", "Podcasts: nieuwe afleveringen", "Wat de laatste twee weken bij je podcasts verscheen"),
    MusicVideos("muziekvideos", "Muziekvideo's", "Clips uit je eigen bibliotheek en wat Apple populair noemt"),
    Following("jeVolgt", "Je volgt", "Wat je volgt en nog niet kijkt, met de volgende uitzending"),
    Friends("vrienden", "Wat vrienden kijken", "Per vriend wat ze keken en beoordeelden (Kronix)"),
    Watchlist("kijklijst", "Kijklijst", "Wat je bewaart om later te kijken"),
    Trending("trending", "Trending", "Populaire titels van dit moment"),
    Taste("smaak", "Omdat je dit keek", "Goed beoordeelde titels uit jouw smaak en regio"),
    ContinueCollections("continueCollecties", "Verder met je collecties", "Collecties waarin je nog iets moet afkijken"),
    Sport("sport", "Sport", "Live sport en competities"),
    IptvFilms("iptvFilms", "IPTV films", "Nieuw toegevoegde films van je IPTV-providers"),
    IptvSeries("iptvSeries", "IPTV series", "Nieuw toegevoegde series van je IPTV-providers"),
    ReleasesFilms("releasesFilms", "Nieuwe films", "Nieuw uitgebrachte films (TMDB)"),
    ReleasesSeries("releasesSeries", "Nieuwe series", "Nieuw uitgebrachte series (TMDB)"),
}

/**
 * Wanneer een rij op Home te zien is (Apple: `VeyraRowSchedule`, W1474). Lege lijsten betekenen
 * "altijd"; een gevulde lijst is een eis. Zo kan de kijker een rij alleen 's avonds of in het
 * weekend laten verschijnen.
 */
@Serializable
data class RowSchedule(
    /** "nacht" (0–6), "ochtend" (6–12), "middag" (12–18), "avond" (18–24). */
    val dayparts: List<String> = emptyList(),
    /** Weekdagen zoals Apple's Calendar: 1 = zondag … 7 = zaterdag. */
    val weekdays: List<Int> = emptyList(),
) {
    val isActive: Boolean get() = dayparts.isNotEmpty() || weekdays.isNotEmpty()

    fun allows(date: ZonedDateTime): Boolean {
        if (dayparts.isNotEmpty()) {
            val hour = date.hour
            val part = when {
                hour < 6 -> "nacht"
                hour < 12 -> "ochtend"
                hour < 18 -> "middag"
                else -> "avond"
            }
            if (part !in dayparts) return false
        }
        if (weekdays.isNotEmpty()) {
            // java.time: maandag = 1 .. zondag = 7; Apple: zondag = 1 .. zaterdag = 7.
            val appleWeekday = date.dayOfWeek.value % 7 + 1
            if (appleWeekday !in weekdays) return false
        }
        return true
    }

    companion object {
        val dayparts: List<String> = listOf("nacht", "ochtend", "middag", "avond")
    }
}

/**
 * De indeling van Home (Apple: `VeyraHomeLayout` uit `Shared/Bento/VeyraHomeLayout.swift`):
 * de volgorde en zichtbaarheid van de rijen, de planning per rij en de preset waarmee je begon.
 * Bewaard als `home-layout.json` naast de andere persoonlijke bestanden.
 */
@Serializable
data class HomeLayout(
    val order: List<String> = defaultOrder,
    val hidden: List<String> = emptyList(),
    val preset: String? = null,
    /** Optioneel in de opslag, zodat een indeling van vóór de planning zonder fout blijft inladen. */
    val schedules: Map<String, RowSchedule> = emptyMap(),
) {
    companion object {
        /** De standaardvolgorde zoals Apple's Now-pagina op de Mac ze toont. */
        val defaultOrder: List<String> = HomeRow.entries.map { it.key }

        /**
         * De standaardvolgorde van vóór W1330: bewaarde indelingen met precies deze volgorde
         * (nooit zelf verzet) krijgen de nieuwe volgorde, zoals Apple's `legacyDefaultOrder` in
         * `VeyraHomeLayout.orderedEntries`.
         */
        val legacyDefaultOrder: List<String> = listOf(
            "volgende", "podcasts", "podcastsNieuw", "vandaag", "live", "queue", "voorJou", "meerzoals",
            "smaak", "sport", "iptvFilms", "iptvSeries", "streaming", "nieuwOpZenders", "nieuwAfgelopen",
            "jeVolgt", "collecties", "continueCollecties", "gedeeld", "vrienden", "kijklijst", "trending",
            "shelves", "muziekvideos", "releasesFilms", "releasesSeries",
        )

        /**
         * De standaardvolgorde van W1330 tot W1374: Apple's `BentoTile.configurable`, de indeling
         * van de oude iPhone-Home, met streamingdiensten bovenaan. Op de Mac en Apple TV is Home
         * de Now-pagina met een eigen volgorde; een bewaarde indeling die nog precies deze is,
         * schuift daar ook naartoe.
         */
        val bentoTileDefaultOrder: List<String> = listOf(
            "streaming", "volgende", "podcasts", "podcastsNieuw", "muziekvideos", "vandaag", "live",
            "nieuwOpZenders", "nieuwAfgelopen", "jeVolgt", "collecties", "gedeeld", "vrienden",
            "kijklijst", "queue", "trending", "voorJou", "meerzoals", "smaak", "continueCollecties",
            "sport", "iptvFilms", "iptvSeries", "shelves", "releasesFilms", "releasesSeries",
        )

        val standard: HomeLayout = HomeLayout(preset = "alles")

        /** De sleutel waaronder een eigen plank (MDBList-lijst) in de volgorde staat (Apple: `shelf:<uuid>`). */
        const val SHELF_PREFIX = "shelf:"

        /** Een eigen plank of map (`shelf:<id>`): op Windows een MDBList-nummer of een UUID. */
        fun shelfEntry(id: String): String = SHELF_PREFIX + id

        fun shelfEntry(id: Int): String = shelfEntry(id.toString())

        fun isShelfEntry(key: String): Boolean = key.startsWith(SHELF_PREFIX)

        fun shelfId(key: String): String? =
            key.removePrefix(SHELF_PREFIX).takeIf { isShelfEntry(key) && it.isNotEmpty() }

        /**
         * Alle bekende sleutels, zonder onbekende en zonder dubbels, aangevuld met nieuwe rijen op hun
         * standaardplek. Eigen planken (`shelf:<id>`) blijven op hun plek staan; alleen de blokken
         * worden aangevuld (Apple's `orderedEntries`).
         */
        fun normalized(order: List<String>): List<String> {
            // Een indeling die nog precies een oude standaardvolgorde is, is nooit door de gebruiker
            // verzet en krijgt de nieuwe standaardvolgorde.
            val source = if (order == legacyDefaultOrder || order == bentoTileDefaultOrder) defaultOrder else order
            val known = HomeRow.entries.map { it.key }.toSet()
            val result = LinkedHashSet<String>()
            for (key in source) if (key in known || isShelfEntry(key)) result.add(key)
            // Een nieuwe rij komt op zijn standaardplek (na zijn voorganger in de standaardsleutels),
            // niet achteraan, net als Apple's `orderedEntries`. Planken tellen niet mee als plek.
            for (row in HomeRow.entries) {
                if (row.key in result) continue
                val defaultIndex = defaultOrder.indexOf(row.key)
                var insertAt = 0
                for (predecessor in defaultOrder.subList(0, defaultIndex).reversed()) {
                    val index = result.indexOf(predecessor)
                    if (index >= 0) {
                        insertAt = index + 1
                        break
                    }
                }
                val list = result.toMutableList()
                list.add(insertAt.coerceIn(0, list.size), row.key)
                result.clear()
                result.addAll(list)
            }
            return result.toList()
        }

        /** Een preset verzet alleen de volgorde: alle rijen blijven aan (Apple: `VeyraHomePreset`). */
        fun preset(id: String, order: List<String>): HomeLayout {
            val known = HomeRow.entries.map { it.key }.toSet()
            val head = order.filter { it in known }.distinct()
            val rest = defaultOrder.filter { it !in head }
            return HomeLayout(order = head + rest, hidden = emptyList(), preset = id)
        }
    }

    /** De volgorde zoals bewaard, met onbekende of ontbrekende rijen rechtgetrokken. */
    val orderedKeys: List<String> get() = normalized(order)

    val orderedRows: List<HomeRow>
        get() = orderedKeys.mapNotNull { key -> HomeRow.entries.firstOrNull { it.key == key } }

    fun isVisible(row: HomeRow): Boolean = isVisibleKey(row.key)

    /** Hetzelfde voor een willekeurige rij, ook een eigen plank (`shelf:<id>`). */
    fun isVisibleKey(key: String): Boolean = key !in hidden

    /** De planning van een rij of plank; leeg betekent altijd. */
    fun scheduleFor(key: String): RowSchedule = schedules[key] ?: RowSchedule()

    /** Bewaart de planning van een rij; een lege planning valt weg uit de opslag. */
    fun setSchedule(key: String, schedule: RowSchedule): HomeLayout = copy(
        schedules = if (schedule.isActive) schedules + (key to schedule) else schedules - key,
    )

    /** Verborgen of buiten het gekozen tijdvak: de rij hoort niet op Home te staan. */
    fun isAvailable(row: HomeRow, at: ZonedDateTime = ZonedDateTime.now()): Boolean =
        isVisible(row) && scheduleFor(row.key).allows(at)

    /** Hetzelfde voor één eigen plank (`shelf:<id>`). */
    fun isShelfAvailable(key: String, at: ZonedDateTime = ZonedDateTime.now()): Boolean =
        isShelfVisible(key) && scheduleFor(key).allows(at)

    fun setVisible(row: HomeRow, visible: Boolean): HomeLayout = setVisibleKey(row.key, visible)

    /** Verbergt of toont een willekeurige rij, ook een eigen plank (`shelf:<id>`). */
    fun setVisibleKey(key: String, visible: Boolean): HomeLayout {
        val nextHidden = hidden.filterNot { it == key }.toMutableList()
        if (!visible) nextHidden.add(key)
        return copy(hidden = nextHidden.sortedBy { defaultOrder.indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } }, preset = null)
    }

    /**
     * Zet elke verborgen rij terug (Apple's `VeyraRowStore.showAll()`: `hidden = []`), voor de knop
     * "Verborgen rijen terugzetten" in "Rij bewerken…". De volgorde en de presets blijven staan.
     */
    fun showAll(): HomeLayout = if (hidden.isEmpty()) this else copy(hidden = emptyList())

    /** Is deze eigen plank op Home te zien? Het blok "Eigen planken" is de hoofdschakelaar. */
    fun isShelfVisible(key: String): Boolean = isVisible(HomeRow.Shelves) && key !in hidden

    /** Verbergt één eigen plank of zet hem terug; de plank houdt zijn plek in de volgorde. */
    fun setShelfVisible(key: String, visible: Boolean): HomeLayout = setVisibleKey(key, visible)

    /**
     * Geeft elke bestaande eigen plank die nog geen eigen plek heeft er één, direct onder "Eigen
     * planken" -- in de volgorde waarin hij nu op Home staat (Apple's `adoptRows`). De preset-keuze
     * blijft staan: dit is geen keuze van de gebruiker, alleen het vastleggen van de plek die de
     * plank toch al had.
     */
    fun adoptShelves(shelfKeys: List<String>): HomeLayout {
        val entries = orderedKeys.toMutableList()
        val anchor = entries.indexOf(HomeRow.Shelves.key)
        if (anchor < 0) return this
        val missing = shelfKeys.distinct().filter { it !in entries }
        if (missing.isEmpty()) return this
        entries.addAll(anchor + 1, missing)
        return copy(order = entries)
    }

    /** Ruimt sleutels op van planken die niet meer bestaan (Apple's `pruneShelves`). */
    fun pruneShelves(validKeys: Collection<String>): HomeLayout {
        val valid = validKeys.toSet()
        val nextOrder = order.filterNot { isShelfEntry(it) && it !in valid }
        val nextHidden = hidden.filterNot { isShelfEntry(it) && it !in valid }
        if (nextOrder == order && nextHidden == hidden) return this
        return copy(order = nextOrder, hidden = nextHidden)
    }

    /** Eén plek omhoog (-1) of omlaag (+1) in de volgorde voor een blok. */
    fun move(row: HomeRow, offset: Int): HomeLayout = moveEntry(row.key, offset)

    /**
     * Verplaatst één rij (een blok of één eigen plank) in de volgorde (Apple's `moveEntry`). Een
     * plank die nog geen eigen plek had, krijgt die eerst direct onder "Eigen planken", zodat
     * "omhoog" hem niet per ongeluk naar voren duwt.
     */
    fun moveEntry(entry: String, offset: Int, shelfKeys: List<String> = emptyList()): HomeLayout {
        val entries = orderedKeys.toMutableList()
        if (isShelfEntry(entry) && entry !in entries) {
            val anchor = entries.indexOf(HomeRow.Shelves.key)
            if (anchor >= 0) {
                val missing = shelfKeys.distinct().filter { it !in entries }
                entries.addAll(anchor + 1, missing)
            }
        }
        val index = entries.indexOf(entry)
        if (index < 0) return this
        val target = index + offset
        if (target !in entries.indices) return if (entries == orderedKeys) this else copy(order = entries)
        val moved = entries.removeAt(index)
        entries.add(target, moved)
        return copy(order = entries, preset = null)
    }

    /**
     * De volgorde zoals Home hem toont (Apple's `sections(rowKeys:)`): elk blok op zijn plek, en elke
     * eigen plank (`shelf:<id>`) als eigen rij tussen de blokken door. Een plank die nog geen eigen
     * sleutel in de volgorde heeft, staat direct onder het blok "Eigen planken". Het blok "Eigen
     * planken" zelf levert geen rij meer op; het is de plek en de hoofdschakelaar van de planken.
     */
    fun visibleSections(
        shelfKeys: List<String>,
        at: ZonedDateTime = ZonedDateTime.now(),
    ): List<HomeSectionEntry> {
        val entries = orderedKeys
        val knownShelves = shelfKeys.toSet()
        val result = ArrayList<HomeSectionEntry>()
        for (entry in entries) {
            if (isShelfEntry(entry)) {
                if (entry in knownShelves && isShelfAvailable(entry, at)) result.add(HomeSectionEntry.Shelf(entry))
                continue
            }
            val row = HomeRow.entries.firstOrNull { it.key == entry } ?: continue
            if (row == HomeRow.Shelves) {
                if (!isAvailable(row, at)) continue
                val implicit = shelfKeys.filter { it !in entries && isShelfAvailable(it, at) }
                for (key in implicit) result.add(HomeSectionEntry.Shelf(key))
                continue
            }
            if (isAvailable(row, at)) result.add(HomeSectionEntry.Row(row))
        }
        return result
    }
}

/** Eén rij in de Home-volgorde: een blok (`HomeRow`) of één eigen plank (`shelf:<id>`). */
sealed interface HomeSectionEntry {
    data class Row(val row: HomeRow) : HomeSectionEntry
    data class Shelf(val key: String) : HomeSectionEntry
}

/** Een startpunt voor de indeling, te kiezen bij de eerste start en later in Instellingen > Home > Indeling. */
data class HomePreset(
    val id: String,
    val title: String,
    val detail: String,
    val layout: HomeLayout,
)

object HomePresets {
    /** Apple's vier presets (`VeyraHomePreset.all`), met de rijen die Windows' Home kent. */
    val all: List<HomePreset> = listOf(
        HomePreset(
            id = "alles",
            title = "Alles",
            detail = "Alle blokken, zoals Veyra standaard is.",
            layout = HomeLayout.standard,
        ),
        HomePreset(
            id = "filmsSeries",
            title = "Films en series",
            detail = "Verder kijken, trending en je streamingdiensten bovenaan. Alle blokken staan aan.",
            layout = HomeLayout.preset(
                "filmsSeries",
                listOf("volgende", "trending", "voorJou", "streaming", "collecties", "vandaag"),
            ),
        ),
        HomePreset(
            id = "liveSport",
            title = "Live-tv en sport",
            detail = "Sport en je IPTV-planken bovenaan. Alle blokken staan aan.",
            layout = HomeLayout.preset(
                "liveSport",
                listOf("sport", "vandaag", "iptvFilms", "iptvSeries", "volgende"),
            ),
        ),
        HomePreset(
            id = "aanbevolen",
            title = "Aanbevolen",
            detail = "Omdat je dit keek, Voor jou en Trending bovenaan. Alle blokken staan aan.",
            layout = HomeLayout.preset(
                "aanbevolen",
                listOf("smaak", "voorJou", "trending", "volgende", "streaming", "vandaag"),
            ),
        ),
    )
}

/** Bewaart de Home-indeling in `home-layout.json` (Apple: `VeyraHomeLayoutStore`). */
class HomeLayoutStore(val file: Path) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun load(): HomeLayout = runCatching {
        if (!Files.exists(file)) return@runCatching HomeLayout.standard
        val saved = json.decodeFromString<HomeLayout>(Files.readString(file))
        saved.copy(order = HomeLayout.normalized(saved.order))
    }.getOrDefault(HomeLayout.standard)

    fun save(layout: HomeLayout) {
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(layout.copy(order = HomeLayout.normalized(layout.order))))
        }
    }
}
