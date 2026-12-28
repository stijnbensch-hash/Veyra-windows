package com.veyra.windows.data.servers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.personal.TitleKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Eén gevonden bron: de server en het exacte item daar (Apple: `VeyraShelfSource`). */
data class ShelfSource(
    val serverId: String,
    val serverName: String,
    /** Het item-id op die server; daarmee opent de app precies dit bestand. */
    val itemId: String,
    val isSeries: Boolean,
    val title: String,
    val year: Int?,
) {
    val label: String
        get() = if (year != null) "$serverName · $title ($year)" else "$serverName · $title"
}

/**
 * "Heb ik deze titel al op mijn server?" (Apple: `VeyraShelfSourceIndex`): een index van de
 * bibliotheek van de gekoppelde mediaservers, zodat elke poster en kaart het streamsymbool
 * (`streamAvailable`) kan tonen. De bibliotheeklijst wordt hooguit één keer per paar uur in het
 * geheugen opgebouwd; daarna antwoordt de index zonder netwerk.
 */
object ShelfSourceIndex {
    private const val INDEX_LIFETIME_MS = 6 * 3600 * 1000L
    private const val PAGE_SIZE = 500
    private const val MAX_PAGES_PER_SECTION = 40

    private val sources = HashMap<String, ShelfSource>()
    private var builtAt = 0L
    private var working = false

    /** Teller voor Compose: een nieuwe index laat de kaarten die `hasSource` lazen opnieuw tekenen. */
    var version by mutableIntStateOf(0)
        private set

    /** Alle sleutels waaronder een titel te vinden is: TMDB eerst, dan IMDb, dan de genormaliseerde titel. */
    fun keys(tmdbId: Long?, imdbId: String?, isSeries: Boolean, title: String, year: Int?): List<String> {
        val kind = if (isSeries) "series" else "movie"
        val keys = ArrayList<String>(4)
        if (tmdbId != null && tmdbId > 0) keys += "tmdb:$kind:$tmdbId"
        imdbId?.trim()?.takeIf { it.isNotEmpty() }?.let { keys += "imdb:${it.lowercase(Locale.ROOT)}" }
        val normalized = TitleKey.normalized(title)
        if (normalized.isNotEmpty()) {
            keys += "title:$kind:$normalized"
            if (year != null) keys += "title:$kind:$normalized:$year"
        }
        return keys
    }

    private fun keysFor(item: CatalogItem): List<String> {
        val year = item.year?.trim()?.take(4)?.toIntOrNull()
        return keys(item.id.toLong().takeIf { it > 0 }, item.imdbId, item.kind == MediaKind.Series, item.title, year)
    }

    /** De gevonden bron voor deze titel, of `null` als hij (nog) niet op een gekoppelde server staat. */
    fun sourceFor(item: CatalogItem): ShelfSource? {
        // Leest de teller, zodat een gevulde index de aanroeper opnieuw laat tekenen.
        @Suppress("UNUSED_VARIABLE") val tick = version
        if (item.kind != MediaKind.Movie && item.kind != MediaKind.Series) return null
        val now = System.currentTimeMillis()
        if (builtAt == 0L || now - builtAt >= INDEX_LIFETIME_MS) return null
        synchronized(sources) {
            for (key in keysFor(item)) sources[key]?.let { return it }
        }
        return null
    }

    fun hasSource(item: CatalogItem): Boolean = sourceFor(item) != null

    /** Bouwt de index opnieuw op uit de bibliotheken van de ingeschakelde servers (niet blokkerend voor de UI). */
    suspend fun refresh(accounts: List<MediaServerAccount>, force: Boolean = false) {
        val enabled = accounts.filter { it.enabled && it.kind.supportsLibraries }
        if (enabled.isEmpty()) {
            synchronized(sources) {
                if (sources.isNotEmpty() || builtAt != 0L) {
                    sources.clear()
                    builtAt = 0L
                    version++
                }
            }
            return
        }
        val now = System.currentTimeMillis()
        if (!force && builtAt > 0L && now - builtAt < INDEX_LIFETIME_MS) return
        if (working) return
        working = true
        try {
            val fresh = HashMap<String, ShelfSource>()
            withContext(Dispatchers.IO) {
                for (account in enabled) {
                    val sections = try {
                        LibraryService.libraries(account)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        continue
                    }
                    for (section in sections) {
                        val collectionType = section.collectionType?.lowercase(Locale.ROOT) ?: continue
                        if (collectionType != "movies" && collectionType != "tvshows") continue
                        var start = 0
                        var pages = 0
                        while (pages < MAX_PAGES_PER_SECTION) {
                            val page = try {
                                LibraryService.items(account, section, start, PAGE_SIZE)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                break
                            }
                            for (library in page.items) {
                                val isMovie = library.isMovie
                                val isSeries = library.isSeries
                                if (!isMovie && !isSeries) continue
                                val source = ShelfSource(
                                    serverId = account.id,
                                    serverName = account.name,
                                    itemId = library.id,
                                    isSeries = isSeries,
                                    title = library.name,
                                    year = library.year,
                                )
                                for (key in keys(library.tmdbId, library.imdbId, isSeries, library.name, library.year)) {
                                    fresh.putIfAbsent(key, source)
                                }
                                // Een serie-aflevering telt niet als eigen titel; alleen films en series.
                            }
                            val next = page.nextStart ?: break
                            if (next <= start) break
                            start = next
                            pages++
                        }
                    }
                }
            }
            synchronized(sources) {
                sources.clear()
                sources.putAll(fresh)
                builtAt = System.currentTimeMillis()
                version++
            }
        } finally {
            working = false
        }
    }

    /** Vergeet de index (bijvoorbeeld na het verwijderen van een server of voor "Bronnen controleren"). */
    fun forget() {
        synchronized(sources) {
            sources.clear()
            builtAt = 0L
            version++
        }
    }
}
