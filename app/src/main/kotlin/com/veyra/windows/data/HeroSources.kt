package com.veyra.windows.data

/**
 * De bronnen die de Home-hero kan gebruiken (Apple: `HeroSpotlightSettings.primarySource` /
 * `secondarySource` met `ShelfSource.tmdb`): alleen TMDB-lijsten, films en series apart.
 * De keuze staat als `movie:trendingDay` in `AppSettings` zodat een onbekende waarde terugvalt op
 * de standaard in plaats van de app te breken.
 */
enum class HeroList(val label: String) {
    Popular("TMDB populair"),
    TopRated("TMDB best beoordeeld"),
    TrendingDay("TMDB trending (vandaag)"),
    TrendingWeek("TMDB trending (deze week)"),
    NowPlayingOrOnTheAir("TMDB nu in de bioscoop"),
    Upcoming("TMDB binnenkort"),
    ;

    fun label(kind: MediaKind): String = when {
        this == NowPlayingOrOnTheAir && kind == MediaKind.Series -> "TMDB nu op tv"
        else -> label
    }

    companion object {
        /** Apple: `TMDBShelfList.availableLists(for:)`; "binnenkort" kent TMDB alleen voor films. */
        fun available(kind: MediaKind): List<HeroList> = if (kind == MediaKind.Movie) {
            listOf(Popular, TopRated, TrendingDay, TrendingWeek, NowPlayingOrOnTheAir, Upcoming)
        } else {
            listOf(Popular, TopRated, TrendingDay, TrendingWeek, NowPlayingOrOnTheAir)
        }
    }
}

/** Eén gekozen hero-bron: soort en lijst. */
data class HeroSource(val kind: MediaKind, val list: HeroList) {
    val storageKey: String get() = "${kind.name.lowercase()}:${list.name}"

    /** "films · TMDB trending (vandaag)", zoals Apple's `ShelfSource.defaultTitle`. */
    val title: String
        get() = "${if (kind == MediaKind.Movie) "films" else "series"} · ${list.label(kind)}"

    companion object {
        val Default = HeroSource(MediaKind.Movie, HeroList.TrendingDay)

        fun parse(raw: String?): HeroSource? {
            val parts = raw?.trim()?.split(':') ?: return null
            if (parts.size != 2) return null
            val kind = when (parts[0].lowercase()) {
                "movie" -> MediaKind.Movie
                "series" -> MediaKind.Series
                else -> return null
            }
            val list = HeroList.entries.firstOrNull { it.name.equals(parts[1], ignoreCase = true) } ?: return null
            return HeroSource(kind, list)
        }
    }
}

/** De standaardkeuzes van Apple's `HeroSpotlightSettings.default`: trending films en trending series. */
object HeroSourceDefaults {
    val primary: HeroSource = HeroSource(MediaKind.Movie, HeroList.TrendingDay)
    val secondary: HeroSource = HeroSource(MediaKind.Series, HeroList.TrendingDay)
}

object HeroSourceMix {
    /**
     * Mengt twee bronnen om en om (Apple: "De hero wisselt de twee lijsten om en om af"), zonder
     * dubbele titels. Zonder tweede bron blijft de eerste lijst over; met dezelfde lijst ook.
     */
    fun alternate(primary: List<CatalogItem>, secondary: List<CatalogItem>): List<CatalogItem> {
        if (secondary.isEmpty()) return primary.distinctBy { it.key }
        val result = ArrayList<CatalogItem>(primary.size + secondary.size)
        val seen = HashSet<String>()
        val longest = maxOf(primary.size, secondary.size)
        for (index in 0 until longest) {
            primary.getOrNull(index)?.let { if (seen.add(it.key)) result += it }
            secondary.getOrNull(index)?.let { if (seen.add(it.key)) result += it }
        }
        return result
    }
}
