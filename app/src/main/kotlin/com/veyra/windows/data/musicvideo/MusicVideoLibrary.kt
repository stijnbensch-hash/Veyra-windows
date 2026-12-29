package com.veyra.windows.data.musicvideo

import com.veyra.windows.data.servers.JellyfinClient
import com.veyra.windows.data.servers.LibraryItem
import com.veyra.windows.data.servers.LibrarySection
import com.veyra.windows.data.servers.MediaServerAccount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * De clips uit je eigen mediabibliotheek (Apple: `VeyraMusicVideoLibraryLoader`).
 *
 * Een Jellyfin-, Emby- of Trellis-server met een bibliotheek van de soort `musicvideos` bevat de hele clips; die horen
 * op dezelfde plek te staan als de populaire lijst, niet verstopt achter Instellingen. Plex kent die soort niet en doet
 * hier daarom niet mee. Er wordt niets bewaard en niets als kijkbeurt weggeschreven: dit is een leesroute.
 */
object MusicVideoLibrary {
    const val CLIP_LIBRARY_LABEL = "Muziekvideo's"
    private const val CLIP_FIELDS = "Overview,ProductionYear,Genres,Artists,AlbumArtist,ProviderIds,UserData"

    /** De bibliotheken waar een clip in kan liggen. Alleen de servers die de Jellyfin-API spreken hebben die soort. */
    fun isClipLibrary(section: LibrarySection): Boolean {
        if (section.collectionType?.lowercase(Locale.ROOT) == "musicvideos") return true
        // Een server die het veld niet meegeeft: het label dat de app zelf al zet is dan het enige bewijs.
        return section.browseLabel == CLIP_LIBRARY_LABEL
    }

    fun supportsClips(account: MediaServerAccount): Boolean =
        account.enabled && account.kind.usesJellyfinApi && account.secret.isNotBlank()

    /**
     * De clips van alle meewerkende servers, nieuw toegevoegd eerst, met een grens per bibliotheek: dit is een rij, geen
     * index. Een server die niet antwoordt slaat zijn beurt over in plaats van de hele rij leeg te maken.
     */
    suspend fun clips(
        accounts: List<MediaServerAccount>,
        limitPerLibrary: Int = 12,
        timeoutMs: Long = 12_000,
    ): List<MusicVideo> {
        val wanted = accounts.filter(::supportsClips)
        if (wanted.isEmpty()) return emptyList()
        return withTimeoutOrNull(timeoutMs) {
            coroutineScope {
                wanted.map { account -> async { serverClips(account, limitPerLibrary) } }.awaitAll().flatten()
            }
        } ?: emptyList()
    }

    private suspend fun serverClips(account: MediaServerAccount, limit: Int): List<MusicVideo> {
        val client = runCatching { JellyfinClient(account) }.getOrNull() ?: return emptyList()
        val libraries = try {
            client.libraries()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return emptyList()
        }
        val found = ArrayList<MusicVideo>()
        for (library in libraries.filter(::isClipLibrary)) {
            val page = try {
                client.items(
                    parentId = library.id,
                    includeItemTypes = "MusicVideo",
                    startIndex = 0,
                    limit = limit,
                    recursive = true,
                    fields = CLIP_FIELDS,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                continue
            }
            for (item in page.items) found += clip(account, item, library.name)
        }
        return found
    }

    /**
     * Zoekt een catalogusclip in je eigen bibliotheken: dezelfde titel én uitvoerder. De catalogus zegt alleen welk
     * nummer je wilt horen; de hele clip ligt bij jou op de server als hij er is.
     */
    suspend fun find(accounts: List<MediaServerAccount>, video: MusicVideo): MusicVideo? {
        val wanted = accounts.filter(::supportsClips)
        if (wanted.isEmpty() || video.title.isBlank()) return null
        val key = MusicVideoSearchRule.sameTitle(video.title, video.artist)
        for (account in wanted) {
            val client = runCatching { JellyfinClient(account) }.getOrNull() ?: continue
            val page = try {
                client.items(
                    includeItemTypes = "MusicVideo",
                    searchTerm = video.title.take(120),
                    startIndex = 0,
                    limit = 20,
                    recursive = true,
                    fields = CLIP_FIELDS,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                continue
            }
            val match = page.items.firstOrNull { item ->
                val artist = item.artist.orEmpty()
                MusicVideoSearchRule.sameTitle(item.name, artist) == key ||
                    (video.artist.isBlank() && MusicVideoSearchRule.normalize(item.name) == MusicVideoSearchRule.normalize(video.title))
            } ?: continue
            return clip(account, match, null)
        }
        return null
    }

    fun clip(account: MediaServerAccount, item: LibraryItem, libraryName: String?): MusicVideo = MusicVideo(
        // Een clip uit een mediabibliotheek heeft geen catalogus-identiteit; [MusicVideo.id] maakt er een van het
        // account en het item, zodat twee servers met hetzelfde nummer elkaars kaart niet overschrijven.
        contentId = "",
        trackId = 0,
        title = item.name,
        artist = item.artist.orEmpty(),
        genre = item.genre,
        year = item.year,
        artworkUrl = item.imageUrl,
        artworkHeaders = item.imageHeaders,
        libraryAccountId = account.id,
        libraryItemId = item.id,
        libraryName = libraryName,
    )

    /** De bibliotheekregel die bij een bewaarde clip hoort, om er bronnen voor te vragen. */
    fun libraryItem(video: MusicVideo): LibraryItem = LibraryItem(
        id = video.libraryItemId.orEmpty(),
        serverId = video.libraryAccountId.orEmpty(),
        type = "MusicVideo",
        name = video.title,
        artist = video.artist.takeIf { it.isNotBlank() },
        genre = video.genre,
        year = video.year,
        imageUrl = video.artworkUrl,
        imageHeaders = video.artworkHeaders,
    )

    /** De bibliotheekregel van een clip uit het zoeken, zodat de gewone bronzoeker hem kan spelen. */
    suspend fun sources(account: MediaServerAccount, video: MusicVideo): List<com.veyra.windows.data.servers.PlayableSource> {
        val client = runCatching { JellyfinClient(account) }.getOrNull() ?: return emptyList()
        val item = libraryItem(video)
        return try {
            client.sources(
                itemId = item.id,
                titleHint = item.name,
                year = item.year,
                itemDisplayTitle = item.displayTitle,
                itemOverview = item.overview,
            )
                .map { it.copy(serverId = account.id, serverName = account.name) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** De afdruk van een bibliotheek voor diagnoses: alleen het soort, nooit een token. */
    fun kindLabel(section: LibrarySection): String =
        section.collectionType ?: if (isClipLibrary(section)) "musicvideos" else "mixed"
}
