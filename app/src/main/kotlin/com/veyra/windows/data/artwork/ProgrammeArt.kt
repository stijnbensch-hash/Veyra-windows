package com.veyra.windows.data.artwork

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import java.text.Normalizer
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Zoekt bij een live-programma het clearlogo van de film of serie met exact dezelfde titel (Apple:
 * `VeyraProgrammeArt.logo(forTitle:)`). Alleen bij een exacte titel, zodat nooit een verkeerd logo
 * verschijnt; films gaan vóór series, net als op Apple. "Geen logo" wordt onthouden, zodat het
 * detailpaneel van een programma zonder logo niet bij elke hertekening opnieuw zoekt.
 */
object ProgrammeArt {
    private val matches = ConcurrentHashMap<String, CatalogItem>()
    private val missing = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    /** De film of serie met precies deze titel, films eerst. */
    suspend fun match(title: String, client: TmdbClient?): CatalogItem? {
        val key = normalize(title)
        if (client == null || key.length < 3) return null
        matches[key]?.let { return it }
        if (missing.contains(key)) return null
        val found = runCatching {
            val named = client.searchPage(title).items.filter {
                normalize(it.title) == key || normalize(it.originalTitle.orEmpty()) == key
            }
            named.firstOrNull { it.kind == MediaKind.Movie } ?: named.firstOrNull()
        }.getOrNull()
        if (found == null) {
            if (missing.size > 2048) missing.clear()
            missing.add(key)
        } else {
            matches[key] = found
        }
        return found
    }

    /** Het clearlogo voor een programmatitel, of null als TMDB geen exacte titel of logo heeft. */
    suspend fun logoUrl(title: String, client: TmdbClient?): String? {
        val item = match(title, client) ?: return null
        ClearLogoStore.load(item.kind, item.id, item.title)
        return ClearLogoStore.cached(item.kind, item.id)
    }

    /** Letters en cijfers alleen, zonder accenten: "Amélie" en "amelie" zijn dezelfde titel. */
    fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT)
            .filter { it.isLetterOrDigit() }
}
