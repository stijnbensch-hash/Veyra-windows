package com.veyra.windows.data.musicvideo

import com.veyra.windows.data.servers.MediaServerAccount
import kotlinx.coroutines.CancellationException

/** Eén speelbare clip: de hele clip van je eigen server, of het voorbeeld van dertig seconden. */
data class MusicVideoPlayable(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /** `true` als dit het fragment van dertig seconden is en niet de clip zelf. */
    val isPreview: Boolean = false,
    /** Alleen bij een voorbeeld (of bij geen bron): waarom de clip zelf niet gevonden is. */
    val reason: String? = null,
    /** De mediabron die deze clip leverde; nodig om een bewaard antwoord opnieuw te keuren. */
    val accountId: String? = null,
    val container: String? = null,
    val sourceName: String? = null,
)

/**
 * Waar een clip vandaan komt als je hem echt wilt spelen (Apple: `VeyraMusicVideoSourceResolver`).
 *
 * De catalogus geeft een fragment van dertig seconden en niets meer. De hele clip ligt bij een indexeerder en op
 * Windows is dat je eigen mediaserver: de app zoekt dezelfde titel en uitvoerder in je eigen muziekvideobibliotheek
 * (Jellyfin, Emby of Trellis) en vraagt daar de bronnen op. Is hij er niet, dan zegt de speler eerlijk dat er geen bron
 * is en staat het voorbeeld van dertig seconden achter de knop.
 *
 * Een voorbeeld is geen bron. Het is een knop in de speler, en het rolt niet vanzelf door naar de volgende clip.
 */
object MusicVideoPlayback {
    const val NO_SERVER = "geen mediaserver ingeschakeld"
    const val NO_SOURCE = "geen bron op je server"
    const val UNREACHABLE = "je server antwoordde niet"
    const val UNPLAYABLE = "de gevonden bron opent niet in de speler"
    const val USER_ASKED = "je vroeg zelf om het voorbeeld"

    private const val FOUND_TTL = 5 * 60_000L
    private const val MISS_TTL = 60_000L

    private data class Entry(val at: Long, val playable: MusicVideoPlayable?)
    private val cache = HashMap<String, Entry>()

    private fun key(video: MusicVideo) = video.contentId.ifEmpty { video.id }

    /**
     * De bron voor deze clip. `null` betekent: er is niets om te spelen, en het voorbeeld staat achter de knop.
     */
    suspend fun resolve(
        video: MusicVideo,
        accounts: List<MediaServerAccount>,
        useCache: Boolean = true,
    ): MusicVideoPlayable? {
        val cacheKey = key(video)
        if (useCache) {
            val hit = cache[cacheKey]
            if (hit != null) {
                val lifetime = if (hit.playable != null) FOUND_TTL else MISS_TTL
                if (System.currentTimeMillis() - hit.at <= lifetime) return hit.playable
                cache.remove(cacheKey)
            }
        }
        val found = find(video, accounts)
        cache[cacheKey] = Entry(System.currentTimeMillis(), found)
        return found
    }

    /** "Opnieuw zoeken": het bewaarde antwoord gaat er eerst uit, zodat een bewaard "geen bron" geen antwoord blijft. */
    suspend fun research(video: MusicVideo, accounts: List<MediaServerAccount>): MusicVideoPlayable? {
        cache.remove(key(video))
        return resolve(video, accounts, useCache = false)
    }

    fun forget(video: MusicVideo) {
        cache.remove(key(video))
    }

    /** Het voorbeeld van dertig seconden, alleen voor de knop in de speler. Wordt nooit als bron bewaard. */
    suspend fun preview(
        video: MusicVideo,
        catalog: MusicVideoSource = MusicVideoCatalog.shared,
    ): MusicVideoPlayable? {
        var shown = video
        if (video.previewUrl == null && video.trackId > 0) {
            shown = try {
                catalog.video(video.trackId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } ?: video
        }
        val url = shown.previewUrl ?: return null
        return MusicVideoPlayable(
            url = url,
            isPreview = true,
            reason = USER_ASKED,
            sourceName = "Apple · ${shown.title}",
        )
    }

    private suspend fun find(video: MusicVideo, accounts: List<MediaServerAccount>): MusicVideoPlayable? {
        if (video.isLibrary) {
            val account = accounts.firstOrNull { it.id == video.libraryAccountId } ?: return null
            return libraryPlayable(video, account)
        }
        val own = MusicVideoLibrary.find(accounts, video) ?: return null
        val account = accounts.firstOrNull { it.id == own.libraryAccountId } ?: return null
        return libraryPlayable(own, account)
    }

    private suspend fun libraryPlayable(video: MusicVideo, account: MediaServerAccount): MusicVideoPlayable? {
        if (video.libraryItemId.isNullOrBlank()) return null
        val sources = MusicVideoLibrary.sources(account, video)
        val source = sources.firstOrNull { it.url.isNotBlank() } ?: return null
        return MusicVideoPlayable(
            url = source.url,
            headers = source.headers,
            isPreview = false,
            accountId = account.id,
            container = source.container,
            sourceName = source.name.ifBlank { account.name },
        )
    }
}

/** Waarom een clip niet te spelen is: de zin die de speler toont (Apple/Google TV: `reason`). */
fun musicVideoNoSourceReason(video: MusicVideo, accounts: List<MediaServerAccount>): String {
    val servers = accounts.filter { it.enabled && it.kind.usesJellyfinApi && it.secret.isNotBlank() }
    if (servers.isEmpty()) return MusicVideoPlayback.NO_SERVER
    return if (video.isLibrary) MusicVideoPlayback.UNREACHABLE else MusicVideoPlayback.NO_SOURCE
}
