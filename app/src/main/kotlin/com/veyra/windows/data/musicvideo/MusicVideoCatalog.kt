package com.veyra.windows.data.musicvideo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Waar een clip vandaan komt (Apple: `MusicVideoKronixSource` naast `MusicVideoCatalog`). De catalogus van Apple
 * geeft het model; een tweede bron kan hetzelfde model geven zodat een scherm niet weet welke bron antwoordde.
 */
interface MusicVideoSource {
    suspend fun search(term: String, limit: Int): List<MusicVideo>
    suspend fun top(limit: Int): List<MusicVideo>
    suspend fun video(trackId: Int): MusicVideo?
    suspend fun artist(id: Int, limit: Int): MusicVideoArtist?
}

class MusicVideoCatalogException(message: String, val rateLimited: Boolean = false) : Exception(message)

/**
 * De catalogus van Apple (Apple: `MusicVideoCatalog`, Google TV's `MusicVideoCatalog`).
 *
 * Apple is de vindplaats én de bron van de metadata: `entity=musicVideo` geeft titel, artiest, album, genre, jaar,
 * hoes en het voorbeeld van dertig seconden; de `topmusicvideos`-feed geeft dezelfde velden voor wat er nu populair is.
 * Er is geen sleutel nodig, maar Apple telt de verzoeken (ongeveer twintig per minuut), dus antwoorden worden kort
 * bewaard en twee verzoeken staan nooit dichter op elkaar dan [minGapMs].
 *
 * De identiteit is `musicvideo:itunes:<trackId>`, dezelfde sleutel die Apple's geschiedenis gebruikt.
 */
class MusicVideoCatalog(
    private val country: String = defaultCountry(),
    private val transport: OkHttpClient = defaultTransport(),
    private val base: String = "https://itunes.apple.com",
    private val minGapMs: Long = 3_000,
) : MusicVideoSource {
    private val lock = Mutex()
    private var lastCall = 0L
    private val cache = HashMap<String, Entry>()

    private data class Entry(val at: Long, val videos: List<MusicVideo>, val artist: MusicVideoArtist? = null)

    override suspend fun search(term: String, limit: Int): List<MusicVideo> {
        val query = term.trim()
        if (query.isEmpty()) return emptyList()
        val capped = limit.coerceIn(1, MAX_LIMIT)
        val key = "search|$country|$capped|${query.lowercase(Locale.ROOT)}"
        cached(key, SEARCH_TTL)?.takeIf { it.videos.isNotEmpty() }?.let { return it.videos }
        val url = "$base/search?term=${encode(query.take(100))}&media=music&entity=musicVideo&limit=$capped&country=$country"
        val rows = rows(url)
        val videos = rows.mapNotNull { video(it) }
        store(key, videos, null)
        return videos
    }

    override suspend fun top(limit: Int): List<MusicVideo> {
        val capped = limit.coerceIn(1, MAX_LIMIT)
        val key = "top|$country|$capped"
        cached(key, TOP_TTL)?.let { return it.videos }
        // De feed geeft geen track-id als veld, alleen een link waarvan het laatste stuk er een is.
        val data = get("$base/$country/rss/topmusicvideos/limit=$capped/json")
        val videos = runCatching { topVideos(JSONObject(data)) }.getOrDefault(emptyList())
        store(key, videos, null)
        return videos
    }

    override suspend fun video(trackId: Int): MusicVideo? {
        if (trackId <= 0) return null
        val key = "lookup|$country|$trackId"
        cached(key, LOOKUP_TTL)?.let { return it.videos.firstOrNull() }
        val url = "$base/lookup?id=$trackId&entity=musicVideo&country=$country"
        val videos = rows(url).mapNotNull { video(it) }.take(1)
        store(key, videos, null)
        return videos.firstOrNull()
    }

    override suspend fun artist(id: Int, limit: Int): MusicVideoArtist? {
        if (id <= 0) return null
        val capped = limit.coerceIn(1, MAX_LIMIT)
        val key = "artist|$country|$capped|$id"
        cached(key, LOOKUP_TTL)?.let { return it.artist }
        val url = "$base/lookup?id=$id&entity=musicVideo&limit=$capped&country=$country"
        val rows = rows(url)
        val videos = rows.mapNotNull { video(it) }
        // De artiestenrij komt eerst en heeft geen track-id; daar staan de naam en het genre in.
        val artistRow = rows.firstOrNull { it.optString("wrapperType") == "artist" }
        val name = text(artistRow?.optString("artistName")) ?: videos.firstOrNull()?.artist
        if (name.isNullOrBlank()) {
            store(key, videos, null)
            return null
        }
        val artist = MusicVideoArtist(
            contentId = MusicVideoIdentity.artist(id),
            artistId = id,
            name = name,
            genre = text(artistRow?.optString("primaryGenreName")) ?: videos.firstOrNull()?.genre,
            artworkUrl = videos.firstOrNull()?.artworkUrl,
            videos = videos,
            storeUrl = httpsUrl(artistRow?.optString("artistLinkUrl")),
        )
        store(key, videos, artist)
        return artist
    }

    // MARK: - Netwerk

    private suspend fun rows(url: String): List<JSONObject> {
        val data = get(url)
        val root = runCatching { JSONObject(data) }.getOrNull() ?: return emptyList()
        val array = root.optJSONArray("results") ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }

    private suspend fun get(url: String): String {
        awaitSlot()
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Veyra/Windows")
            .build()
        return withContext(Dispatchers.IO) {
            try {
                transport.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful -> response.body?.string().orEmpty()
                        response.code == 403 || response.code == 429 ->
                            throw MusicVideoCatalogException("Apple antwoordt even niet; probeer het zo weer.", rateLimited = true)
                        else -> throw MusicVideoCatalogException("De catalogus gaf een fout (${response.code}).")
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: MusicVideoCatalogException) {
                throw error
            } catch (error: Exception) {
                throw MusicVideoCatalogException(error.message ?: "De catalogus kon niet worden bereikt.")
            }
        }
    }

    /** Houdt twee verzoeken uit elkaar; wachten is beter dan falen. */
    private suspend fun awaitSlot() {
        val wait = lock.withLock {
            val slot = MusicVideoRequestPace.slot(System.currentTimeMillis(), lastCall, minGapMs)
            lastCall = slot.second
            slot.first
        }
        if (wait > 0) delay(wait)
    }

    // MARK: - Bewaren

    private fun cached(key: String, ttl: Long): Entry? {
        val entry = cache[key] ?: return null
        if (System.currentTimeMillis() - entry.at > ttl) {
            cache.remove(key)
            return null
        }
        return entry
    }

    private fun store(key: String, videos: List<MusicVideo>, artist: MusicVideoArtist?) {
        if (cache.size > 200) {
            val now = System.currentTimeMillis()
            cache.entries.removeAll { now - it.value.at > LOOKUP_TTL }
        }
        if (cache.size > 300) cache.clear()
        cache[key] = Entry(System.currentTimeMillis(), videos, artist)
    }

    // MARK: - Apple's vorm

    internal data class TopEntry(
        val name: String?,
        val artist: String?,
        val image: List<String>?,
        val id: String?,
        val releaseDate: String?,
        val category: String?,
    )

    companion object {
        const val MAX_LIMIT = 50
        private const val SEARCH_TTL = 10 * 60_000L
        private const val TOP_TTL = 30 * 60_000L
        private const val LOOKUP_TTL = 6 * 60 * 60_000L

        val shared: MusicVideoCatalog by lazy { MusicVideoCatalog() }

        fun defaultCountry(): String = runCatching { Locale.getDefault().country }.getOrNull()
            ?.takeIf { it.length == 2 }?.lowercase(Locale.ROOT) ?: "us"

        fun defaultTransport(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()

        /**
         * Eén rij omzetten. Dezelfde velden als Apple's rij; `artworkUrl100` wordt de grootste maat (5000x5000), want
         * Apple serveert elke maat uit hetzelfde bestand en geeft de eigen upload (tot 4000 px) voor die maat.
         */
        fun video(row: JSONObject): MusicVideo? {
            val kind = row.optString("kind")
            if (kind.isNotEmpty() && kind != "music-video") return null
            val trackId = row.optInt("trackId", 0)
            if (trackId <= 0) return null
            val title = text(row.optString("trackName")) ?: return null
            return MusicVideo(
                contentId = MusicVideoIdentity.video(trackId),
                trackId = trackId,
                title = title,
                artist = text(row.optString("artistName")) ?: "",
                artistId = row.optInt("artistId", 0).takeIf { it > 0 },
                album = text(row.optString("collectionName")),
                genre = text(row.optString("primaryGenreName")),
                year = releaseYear(row.optString("releaseDate")),
                durationSeconds = row.optLong("trackTimeMillis", 0L).takeIf { it > 0 }?.div(1000.0),
                artworkUrl = artworkUrl(row.optString("artworkUrl100")),
                previewUrl = httpsUrl(row.optString("previewUrl")),
                storeUrl = httpsUrl(row.optString("trackViewUrl")),
            )
        }

        /** Eén rij uit de `topmusicvideos`-feed. */
        internal fun video(entry: TopEntry): MusicVideo? {
            val link = entry.id ?: return null
            val trackId = trackIdFromLink(link)?.takeIf { it > 0 } ?: return null
            val title = text(entry.name) ?: return null
            return MusicVideo(
                contentId = MusicVideoIdentity.video(trackId),
                trackId = trackId,
                title = title,
                artist = text(entry.artist) ?: "",
                genre = text(entry.category),
                year = releaseYear(entry.releaseDate),
                artworkUrl = entry.image?.lastOrNull()?.let { artworkUrl(it) },
                // De feed geeft geen voorbeeld; de speler vraagt het bij `lookup` op als het nodig is. De link zelf is de
                // verwijzing naar het item in de winkel en die bewaren we.
                previewUrl = null,
                storeUrl = httpsUrl(link),
            )
        }

        fun topVideos(feed: JSONObject): List<MusicVideo> {
            val payload = feed.optJSONObject("feed") ?: return emptyList()
            // Eén rij komt als object, meer dan één als lijst.
            val entries = when (val raw = payload.opt("entry")) {
                is JSONArray -> (0 until raw.length()).mapNotNull { raw.optJSONObject(it) }
                is JSONObject -> listOf(raw)
                else -> emptyList()
            }
            return entries.mapNotNull { entry ->
                video(
                    TopEntry(
                        name = entry.optJSONObject("im:name")?.optString("label"),
                        artist = entry.optJSONObject("im:artist")?.optString("label"),
                        image = entry.optJSONArray("im:image")?.let { array ->
                            (0 until array.length()).mapNotNull { array.optJSONObject(it)?.optString("label") }
                        },
                        id = entry.optJSONObject("id")?.optString("label"),
                        releaseDate = entry.optJSONObject("im:releaseDate")?.optString("label"),
                        category = entry.optJSONObject("category")?.optJSONObject("attributes")?.optString("label"),
                    ),
                )
            }
        }

        /**
         * Het track-id achteraan de link van een feedrij.
         *
         * Sinds 2026 zet de feed een verwijzing achter het adres (`…/firework/719616133?uo=2`); het laatste stuk van de
         * hele regel is dan `719616133?uo=2` en dat is geen getal. Het pad alleen leest het nummer.
         */
        fun trackIdFromLink(link: String): Int? {
            val trimmed = link.trim()
            if (trimmed.isEmpty()) return null
            val path = trimmed.substringBefore('?').substringBefore('#')
            return path.split('/').lastOrNull()?.toIntOrNull()?.takeIf { it > 0 }
        }

        fun text(raw: String?): String? = raw?.trim()?.takeIf { it.isNotEmpty() }

        fun releaseYear(raw: String?): Int? {
            val value = raw?.trim().orEmpty()
            if (value.length < 4) return null
            val year = value.take(4).toIntOrNull() ?: return null
            return year.takeIf { it > 1900 }
        }

        /** Alleen https en alleen van Apple's eigen beeldhost: het adres gaat naar de kunstcache. */
        fun artworkUrl(raw: String?): String? {
            val url = httpsUrl(raw) ?: return null
            val host = runCatching { URI(url).host?.lowercase(Locale.ROOT) }.getOrNull() ?: return null
            if (host != "mzstatic.com" && !host.endsWith(".mzstatic.com")) return null
            return url.replace(Regex("/\\d+x\\d+"), "/5000x5000")
        }

        fun httpsUrl(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val url = runCatching { URI(trimmed) }.getOrNull() ?: return null
            return trimmed.takeIf { url.scheme?.lowercase(Locale.ROOT) == "https" }
        }

        private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}
