package com.veyra.windows.data.home

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/**
 * Eén rij op Home (Apple: `BentoTile` uit `VeyraHomeLayout.swift`): een blok dat je in
 * Instellingen > Home > Indeling aan of uit kunt zetten en in volgorde kunt verplaatsen.
 * De sleutels volgen Apple waar de rij hetzelfde is (`volgende`, `vandaag`, `streaming`,
 * `voorJou`, `nieuwOpZenders`, `collecties`, `gedeeld`, `vrienden`, `shelves`, `muziekvideos`);
 * `live`, `queue`, `meerzoals` en `nieuwAfgelopen` zijn de rijen die Apple's Now-pagina op de
 * Mac kent maar die in `BentoTile` geen eigen tegel hebben.
 */
enum class HomeRow(val key: String, val title: String, val detail: String) {
    Continue("volgende", "Verder kijken", "Titels die je nog aan het kijken bent"),
    Upcoming("vandaag", "Binnenkort", "Aankomende afleveringen en films"),
    Guide("live", "TV-gids", "Wat er nu op je favoriete zenders loopt"),
    Queue("queue", "Mijn rij", "Titels die je straks wilt kijken"),
    Recommended("voorJou", "Aanbevolen voor jou", "Suggesties uit je kijklijst en smaak"),
    MoreLike("meerzoals", "Meer zoals je laatst keek", "Titels die lijken op wat je het laatst bekeek"),
    Streaming("streaming", "Streamingdiensten", "Netflix, Disney+ en andere diensten"),
    NewOnChannels("nieuwOpZenders", "Nieuw op je zenders", "Nieuwe series en seizoenen op je favoriete live-zenders"),
    NewOnChannelsPast("nieuwAfgelopen", "Nieuw afgelopen 2 weken", "Wat de afgelopen twee weken nieuw op je zenders stond"),
    Collections("collecties", "Collecties", "Je eigen filmcollecties"),
    Shared("gedeeld", "Gedeeld door vrienden", "Aanbevelingen en lijsten van vrienden (Kronix)"),
    Friends("vrienden", "Wat vrienden kijken", "Per vriend wat ze keken en beoordeelden (Kronix)"),
    Shelves("shelves", "Eigen planken", "Lijsten van MDBList als plank op Home"),
    MusicVideos("muziekvideos", "Muziekvideo's", "Clips uit je eigen bibliotheek en wat populair is"),
}

/**
 * De indeling van Home (Apple: `VeyraHomeLayout` uit `Shared/Bento/VeyraHomeLayout.swift`):
 * de volgorde en zichtbaarheid van de rijen, plus de preset waarmee je begon. Bewaard als
 * `home-layout.json` naast de andere persoonlijke bestanden.
 */
@Serializable
data class HomeLayout(
    val order: List<String> = defaultOrder,
    val hidden: List<String> = emptyList(),
    val preset: String? = null,
) {
    companion object {
        /** De standaardvolgorde zoals Apple's Now-pagina op de Mac ze toont. */
        val defaultOrder: List<String> = HomeRow.entries.map { it.key }

        val standard: HomeLayout = HomeLayout(preset = "alles")

        /** Alle bekende sleutels, zonder onbekende en zonder dubbels, aangevuld met nieuwe rijen op hun standaardplek. */
        fun normalized(order: List<String>): List<String> {
            val known = HomeRow.entries.map { it.key }
            val result = LinkedHashSet<String>()
            for (key in order) if (key in known) result.add(key)
            // Een nieuwe rij komt op zijn standaardplek (na zijn voorganger in de standaardsleutels),
            // niet achteraan, net als Apple's `orderedEntries`.
            for (row in HomeRow.entries) {
                if (row.key in result) continue
                val defaultIndex = defaultOrder.indexOf(row.key)
                // Zonder een voorganger die er al staat, vooraan (Apple's `insertionIndex`).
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
            val known = HomeRow.entries.map { it.key }
            val head = order.filter { it in known }.distinct()
            val rest = defaultOrder.filter { it !in head }
            return HomeLayout(order = head + rest, hidden = emptyList(), preset = id)
        }
    }

    /** De volgorde zoals bewaard, met onbekende of ontbrekende rijen rechtgetrokken. */
    val orderedKeys: List<String> get() = normalized(order)

    val orderedRows: List<HomeRow>
        get() = orderedKeys.mapNotNull { key -> HomeRow.entries.firstOrNull { it.key == key } }

    fun isVisible(row: HomeRow): Boolean = row.key !in hidden

    fun setVisible(row: HomeRow, visible: Boolean): HomeLayout {
        val nextHidden = hidden.filterNot { it == row.key }.toMutableList()
        if (!visible) nextHidden.add(row.key)
        return copy(hidden = nextHidden.sortedBy { defaultOrder.indexOf(it) }, preset = null)
    }

    /** Eén plek omhoog (-1) of omlaag (+1) in de volgorde. */
    fun move(row: HomeRow, offset: Int): HomeLayout {
        val keys = orderedKeys.toMutableList()
        val index = keys.indexOf(row.key)
        if (index < 0) return this
        val target = index + offset
        if (target !in keys.indices) return this
        val moved = keys.removeAt(index)
        keys.add(target, moved)
        return copy(order = keys, preset = null)
    }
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
            detail = "Verder kijken, aanbevelingen en je streamingdiensten bovenaan. Alle blokken staan aan.",
            layout = HomeLayout.preset(
                "filmsSeries",
                listOf("volgende", "voorJou", "meerzoals", "streaming", "collecties", "vandaag"),
            ),
        ),
        HomePreset(
            id = "liveSport",
            title = "Live-tv en sport",
            detail = "Je tv-gids en wat er nieuw op je zenders staat bovenaan. Alle blokken staan aan.",
            layout = HomeLayout.preset(
                "liveSport",
                listOf("live", "nieuwOpZenders", "nieuwAfgelopen", "vandaag", "volgende"),
            ),
        ),
        HomePreset(
            id = "aanbevolen",
            title = "Aanbevolen",
            detail = "Aanbevolen voor jou en Meer zoals bovenaan. Alle blokken staan aan.",
            layout = HomeLayout.preset(
                "aanbevolen",
                listOf("voorJou", "meerzoals", "volgende", "streaming", "vandaag"),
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
