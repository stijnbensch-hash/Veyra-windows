package com.veyra.windows.data.shelves

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.HeroList
import com.veyra.windows.data.HeroSource
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.mdblist.MdbListController
import com.veyra.windows.data.personal.CollectionsStore
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.trakt.TraktTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Haalt de titels van één eigen plank op (Apple: `UserShelfViewModel.loadShelf`, Google TV:
 * `UserShelvesViewModel`). Elke bron levert minstens de titel, het soort en het TMDB-id; waar
 * de bron geen poster of omschrijving heeft (MDBList, Trakt, eigen collectie) vult TMDB ze
 * aan. Een plank die niet te laden is geeft een lege lijst, zodat de andere planken op Home
 * gewoon blijven staan.
 */
object ShelfFetcher {
    const val MAX_ITEMS = 20

    suspend fun items(
        shelf: UserShelf,
        tmdb: TmdbClient,
        trakt: TraktController? = null,
        mdbList: MdbListController? = null,
        collections: CollectionsStore? = null,
    ): List<CatalogItem> = try {
        when (val source = shelf.source) {
            is ShelfSource.Folder -> emptyList()
            is ShelfSource.Mdb -> {
                val controller = mdbList?.takeIf { it.hasKey } ?: return emptyList()
                val entries = controller.items(source.listId).take(MAX_ITEMS)
                val bases = entries.mapNotNull { it.toCatalogItem() }
                enrich(bases, tmdb)
            }
            is ShelfSource.Trakt -> {
                val titles = trakt?.listItems(source.listId)?.getOrNull().orEmpty()
                traktItems(titles, tmdb)
            }
            is ShelfSource.TraktPublic -> {
                val titles = trakt?.publicListTitlesNow(source.listId).orEmpty()
                traktItems(titles, tmdb)
            }
            is ShelfSource.Collection -> {
                val items = collections?.collection(source.collectionId)?.orderedItems.orEmpty()
                    .take(MAX_ITEMS)
                    .map { it.toCatalogItem() }
                enrich(items, tmdb)
            }
            is ShelfSource.Tmdb -> when (source.preset) {
                TmdbPreset.Trending -> tmdb.trending()
                TmdbPreset.PopularMovies -> tmdb.popularMovies()
                TmdbPreset.PopularSeries -> tmdb.popularSeries()
                TmdbPreset.NowPlaying -> tmdb.heroSource(HeroSource(MediaKind.Movie, HeroList.NowPlayingOrOnTheAir))
                TmdbPreset.OnAir -> tmdb.heroSource(HeroSource(MediaKind.Series, HeroList.NowPlayingOrOnTheAir))
            }.take(MAX_ITEMS)
            is ShelfSource.TmdbCollection -> tmdb.collection(source.tmdbId)?.items.orEmpty().take(MAX_ITEMS)
            is ShelfSource.TmdbDiscover -> tmdb.discoverShelf(source.kind, source.query).take(MAX_ITEMS)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList()
    }

    private suspend fun traktItems(titles: List<TraktTitle>, tmdb: TmdbClient): List<CatalogItem> {
        val bases = titles.mapNotNull { title ->
            val content = title.catalogContentId?.split(':') ?: return@mapNotNull null
            val id = content.lastOrNull()?.toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            CatalogItem(
                id = id,
                kind = if (title.isMovie) MediaKind.Movie else MediaKind.Series,
                title = title.title,
                overview = "",
                posterPath = null,
                backdropPath = null,
                year = title.year?.toString(),
                rating = null,
            )
        }.distinctBy { "${it.kind}:${it.id}" }.take(MAX_ITEMS)
        return enrich(bases, tmdb)
    }

    /** Vult poster, omschrijving en cijfer aan uit TMDB; bij een fout blijft de ruwe titel staan. */
    private suspend fun enrich(items: List<CatalogItem>, tmdb: TmdbClient): List<CatalogItem> =
        coroutineScope {
            items.map { base ->
                async {
                    if (base.id <= 0) base
                    else try {
                        tmdb.details(base.kind, base.id) ?: base
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        base
                    }
                }
            }.awaitAll()
        }
}
