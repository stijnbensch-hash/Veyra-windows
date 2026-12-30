package com.veyra.windows.data.shelves

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * Waar een eigen plank (`UserShelf`) zijn titels vandaan haalt. Een map heeft geen titels
 * van zichzelf: die bevat andere planken en mappen (Apple: `ShelfSource`, Google TV:
 * `shelves/UserShelves.kt`).
 */
@Serializable
sealed interface ShelfSource {
    val label: String

    @Serializable
    @SerialName("mdb")
    data class Mdb(val listId: Int, val name: String) : ShelfSource {
        override val label: String get() = "MDBList · $name"
    }

    @Serializable
    @SerialName("trakt")
    data class Trakt(val listId: String, val name: String) : ShelfSource {
        override val label: String get() = "Trakt · $name"
    }

    /** Een openbare Trakt-lijst van iemand anders, op lijst-id, zonder eigen Trakt-koppeling. */
    @Serializable
    @SerialName("traktPublic")
    data class TraktPublic(val listId: String, val name: String) : ShelfSource {
        override val label: String get() = "Trakt · $name"
    }

    /** Een eigen Veyra-collectie (`collections.json`). */
    @Serializable
    @SerialName("collection")
    data class Collection(val collectionId: String, val name: String) : ShelfSource {
        override val label: String get() = "Collectie · $name"
    }

    /** Een van de vaste TMDB-lijsten (Apple: `ShelfSource.tmdb(list:kind:)`). */
    @Serializable
    @SerialName("tmdb")
    data class Tmdb(val preset: TmdbPreset) : ShelfSource {
        override val label: String get() = "TMDB · ${preset.title}"
    }

    /** Een officiële TMDB-filmreeks, oudste deel eerst. */
    @Serializable
    @SerialName("tmdbCollection")
    data class TmdbCollection(val tmdbId: Int, val name: String) : ShelfSource {
        override val label: String get() = "Filmreeks · $name"
    }

    /**
     * Eigen TMDB-ontdekking (`/3/discover`), dezelfde filters als Apple's `TMDBDiscoverQuery`
     * voor de Veyra-plankenbibliotheek (genre, decennium, streamingdienst, studio, regisseur,
     * thema, taal). Alleen de filters worden bewaard; de titels komen elke ronde uit TMDB.
     */
    @Serializable
    @SerialName("tmdbDiscover")
    data class TmdbDiscover(
        val query: TmdbDiscoverQuery = TmdbDiscoverQuery(),
        val kind: String = "Movie",
    ) : ShelfSource {
        override val label: String get() = "TMDB-ontdekking · ${if (kind == "Series") "Series" else "Films"}"
    }

    @Serializable
    @SerialName("folder")
    data object Folder : ShelfSource {
        override val label: String get() = "Map"
    }
}

@Serializable
enum class TmdbPreset(val id: String, val title: String) {
    Trending("trending", "Trending"),
    PopularMovies("popularMovies", "Populaire films"),
    PopularSeries("popularSeries", "Populaire series"),
    NowPlaying("nowPlaying", "Nu in de bioscoop"),
    OnAir("onAir", "Nu op televisie"),
    ;

    companion object {
        fun of(id: String): TmdbPreset? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Filters voor een samengestelde plank (Apple: `TMDBDiscoverQuery`). Alleen ingevulde velden
 * gaan mee naar `/3/discover`; `pages` is het aantal TMDB-pagina's van twintig titels
 * (standaard twee).
 */
@Serializable
data class TmdbDiscoverQuery(
    val sortBy: String = "popularity.desc",
    val voteCountGte: Int? = null,
    val voteAverageGte: Double? = null,
    val originalLanguage: String? = null,
    val genres: List<Int>? = null,
    val excludeGenres: List<Int>? = null,
    val companies: List<Int>? = null,
    /** Alleen voor films: TMDB-persoons-ID's van regisseurs (`with_crew`). */
    val crew: List<Int>? = null,
    val networks: List<Int>? = null,
    val keywords: List<Int>? = null,
    val watchProviderIDs: List<Int>? = null,
    val watchRegion: String? = null,
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val pages: Int? = null,
)

/**
 * Een eigen plank of map (Apple: `VeyraUserShelf`, Google TV: `UserShelf`). [expand] laat
 * een map op Home de inhoud tonen in plaats van een kaart (op Windows tonen mappen hun
 * inhoud altijd als rijen); [image] is een optioneel https-adres van een eigen afbeelding.
 */
@Serializable
data class UserShelf(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val enabled: Boolean = true,
    val source: ShelfSource,
    val children: List<UserShelf> = emptyList(),
    val expand: Boolean? = null,
    val image: String? = null,
) {
    val isFolder: Boolean get() = source is ShelfSource.Folder

    /** "2 mappen · 5 planken". */
    val folderDetail: String
        get() {
            if (!isFolder) return source.label
            val folders = children.count { it.isFolder }
            val shelves = children.size - folders
            val parts = buildList {
                if (folders > 0) add(if (folders == 1) "1 map" else "$folders mappen")
                if (shelves > 0) add(if (shelves == 1) "1 plank" else "$shelves planken")
            }
            return if (parts.isEmpty()) "Lege map" else parts.joinToString(" · ")
        }

    /** De planken die daadwerkelijk titels tonen, in de volgorde van de boom (mappen opengevouwen). */
    val leaves: List<UserShelf>
        get() = if (!enabled) emptyList() else if (isFolder) children.flatMap { it.leaves } else listOf(this)
}

/** Bewerkingsregels op één plek: elke bewerking geeft een nieuwe boom en weigert wat een grens breekt. */
object UserShelfLogic {
    const val MAX_TOTAL = 60
    const val MAX_DEPTH = 3
    const val MAX_TITLE = 60
    const val MAX_IMAGE = 500

    fun count(list: List<UserShelf>): Int = list.sumOf { 1 + count(it.children) }

    fun find(list: List<UserShelf>, id: String): UserShelf? {
        for (item in list) {
            if (item.id == id) return item
            find(item.children, id)?.let { return it }
        }
        return null
    }

    fun parentOf(list: List<UserShelf>, id: String): UserShelf? {
        for (item in list) {
            if (item.children.any { it.id == id }) return item
            parentOf(item.children, id)?.let { return it }
        }
        return null
    }

    private fun depthOf(list: List<UserShelf>, id: String, depth: Int = 1): Int? {
        for (item in list) {
            if (item.id == id) return depth
            depthOf(item.children, id, depth + 1)?.let { return it }
        }
        return null
    }

    private fun subtreeHeight(item: UserShelf): Int = 1 + (item.children.maxOfOrNull { subtreeHeight(it) } ?: 0)

    fun cleanTitle(raw: String): String {
        val title = raw.trim().take(MAX_TITLE)
        require(title.isNotEmpty()) { "Geef een naam." }
        return title
    }

    fun cleanImage(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        require(value.length <= MAX_IMAGE && value.startsWith("https://") && value.none { it.isWhitespace() || it.isISOControl() }) {
            "Gebruik een https-adres van een afbeelding."
        }
        return value
    }

    fun add(list: List<UserShelf>, item: UserShelf, parentId: String? = null): List<UserShelf> {
        require(count(list) + count(listOf(item)) <= MAX_TOTAL) { "Je kunt maximaal $MAX_TOTAL planken en mappen maken." }
        if (parentId == null) return list + item
        val parent = find(list, parentId) ?: throw IllegalArgumentException("Die map bestaat niet meer.")
        require(parent.isFolder) { "Dit is geen map." }
        require((depthOf(list, parentId) ?: 1) + subtreeHeight(item) <= MAX_DEPTH) { "Mappen kunnen maximaal $MAX_DEPTH niveaus diep." }
        return update(list, parentId) { it.copy(children = it.children + item) }
    }

    fun update(list: List<UserShelf>, id: String, change: (UserShelf) -> UserShelf): List<UserShelf> =
        list.map { if (it.id == id) change(it) else it.copy(children = update(it.children, id, change)) }

    fun remove(list: List<UserShelf>, id: String): List<UserShelf> =
        list.filter { it.id != id }.map { it.copy(children = remove(it.children, id)) }

    fun move(list: List<UserShelf>, id: String, delta: Int): List<UserShelf> {
        fun shift(items: List<UserShelf>): List<UserShelf> {
            val index = items.indexOfFirst { it.id == id }
            if (index < 0) return items.map { it.copy(children = shift(it.children)) }
            val target = (index + delta).coerceIn(0, items.lastIndex)
            if (target == index) return items
            return items.toMutableList().also { it.add(target, it.removeAt(index)) }
        }
        return shift(list)
    }

    fun moveInto(list: List<UserShelf>, id: String, folderId: String?): List<UserShelf> {
        val item = find(list, id) ?: return list
        if (folderId != null) require(find(listOf(item), folderId) == null) { "Een map kan niet in zichzelf." }
        return add(remove(list, id), item, folderId)
    }

    /** Elke map (met diepte) waarin [id] zou passen. */
    fun targets(list: List<UserShelf>, id: String): List<Pair<UserShelf, Int>> {
        val item = find(list, id)
        fun walk(items: List<UserShelf>, depth: Int): List<Pair<UserShelf, Int>> = items.flatMap { candidate ->
            if (!candidate.isFolder || candidate.id == id) emptyList()
            else listOf(candidate to depth) + walk(candidate.children, depth + 1)
        }
        return walk(list, 0).filter { (folder, _) ->
            item == null || (depthOf(list, folder.id) ?: 1) + subtreeHeight(item) <= MAX_DEPTH
        }
    }
}
