package com.veyra.windows.data.servers

import kotlinx.coroutines.CancellationException
import java.util.Locale

/**
 * Eén ingang voor de bibliotheek van een mediaserver (Apple: `MediaServerLibraryService`):
 * Jellyfin, Emby en Trellis via hun eigen routes, Plex via `/library/sections`, WebDAV heeft geen
 * catalogus (dat schermt de bibliotheek zelf als bestandsbrowser).
 */
object LibraryService {
    /** Bibliotheeksoorten die reeks 2 niet toont: muziek, boeken, live tv en collecties volgen later. */
    private val hiddenCollectionTypes = setOf("music", "books", "livetv", "playlists", "boxsets")

    suspend fun libraries(account: MediaServerAccount): List<LibrarySection> = when {
        account.kind.usesJellyfinApi -> {
            JellyfinClient(account).libraries().filter { section ->
                section.collectionType?.lowercase(Locale.ROOT)?.let { it !in hiddenCollectionTypes } ?: true
            }
        }
        account.kind == ServerKind.Plex -> {
            PlexClient(account.url, account.secret)
                .sections()
                .mapNotNull { section ->
                    val collectionType = when (section.type?.lowercase(Locale.ROOT)) {
                        "movie" -> "movies"
                        "show" -> "tvshows"
                        else -> return@mapNotNull null
                    }
                    LibrarySection(section.key, section.title, collectionType)
                }
        }
        else -> emptyList()
    }

    fun browseItemTypes(section: LibrarySection): String = when (section.collectionType?.lowercase(Locale.ROOT)) {
        "tvshows" -> "Series"
        "movies" -> "Movie"
        "musicvideos" -> "MusicVideo"
        else -> "Movie,Series"
    }

    suspend fun items(
        account: MediaServerAccount,
        section: LibrarySection,
        start: Int = 0,
        limit: Int = 100,
    ): LibraryPage = when {
        account.kind.usesJellyfinApi -> JellyfinClient(account).items(
            parentId = section.id,
            includeItemTypes = browseItemTypes(section),
            startIndex = start,
            limit = limit,
            recursive = true,
        )
        account.kind == ServerKind.Plex -> {
            val client = PlexClient(account.url, account.secret)
            val type = if (section.collectionType?.lowercase(Locale.ROOT) == "tvshows") "Series" else "Movie"
            val plexType = if (type == "Series") 2 else 1
            val metadata = client.libraryItems(
                sectionKey = section.id,
                plexType = plexType,
                start = start,
                size = limit,
                sort = "titleSort:asc",
            )
            val items = metadata.mapNotNull { plexLibraryItem(account, client, it, type) }
            val next = if (metadata.size >= limit && items.isNotEmpty()) start + metadata.size else null
            LibraryPage(items, next)
        }
        else -> LibraryPage(emptyList(), null)
    }

    suspend fun episodes(account: MediaServerAccount, seriesId: String): List<LibraryItem> {
        if (seriesId.isBlank()) return emptyList()
        return when {
            account.kind.usesJellyfinApi -> JellyfinClient(account).episodes(seriesId)
            account.kind == ServerKind.Plex -> {
                val client = PlexClient(account.url, account.secret)
                client.episodes(seriesId)
                    .mapNotNull { plexLibraryItem(account, client, it, "Episode", showId = seriesId) }
                    .filter { it.isEpisode }
                    .distinctBy { it.id }
                    .sortedWith(
                        compareBy<LibraryItem> { it.season ?: Int.MAX_VALUE }
                            .thenBy { it.episode ?: Int.MAX_VALUE }
                            .thenBy { it.name },
                    )
            }
            else -> emptyList()
        }
    }

    suspend fun sources(account: MediaServerAccount, item: LibraryItem): List<PlayableSource> = when {
        account.kind.usesJellyfinApi -> JellyfinClient(account).sources(
            itemId = item.id,
            titleHint = item.seriesName ?: item.name,
            year = item.year,
            itemDisplayTitle = item.displayTitle,
            itemOverview = item.overview,
        ).map { it.copy(serverId = account.id, serverName = account.name) }
        account.kind == ServerKind.Plex -> {
            val client = PlexClient(account.url, account.secret)
            val metadata = client.metadata(item.id)
                ?: throw ServerFailure("Deze titel staat niet meer op deze Plex-server.")
            client.sources(metadata, account, item.displayTitle)
        }
        else -> emptyList()
    }
}

internal fun plexLibraryItem(
    account: MediaServerAccount,
    client: PlexClient,
    meta: PlexClient.Metadata,
    type: String,
    showId: String? = null,
): LibraryItem? {
    val key = meta.ratingKey?.takeIf { it.isNotBlank() } ?: return null
    return LibraryItem(
        id = key,
        serverId = account.id,
        type = type,
        name = meta.title?.takeIf { it.isNotBlank() } ?: "Onbekende titel",
        overview = meta.summary.orEmpty(),
        year = meta.year,
        season = if (type == "Episode") meta.parentIndex else null,
        episode = if (type == "Episode") meta.index else null,
        seriesId = if (type == "Episode") meta.grandparentRatingKey ?: showId else null,
        seriesName = if (type == "Episode") meta.grandparentTitle else null,
        rating = meta.rating,
        tmdbId = PlexGuid.tmdbIdFrom(meta.guids),
        imdbId = PlexGuid.imdbIdFrom(meta.guids),
        imageUrl = client.imageUrl(key, backdrop = false),
        backdropUrl = client.imageUrl(key, backdrop = true),
    )
}
