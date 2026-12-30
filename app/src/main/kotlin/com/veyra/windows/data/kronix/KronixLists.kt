package com.veyra.windows.data.kronix

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.musicvideo.MusicVideoIdentity
import org.json.JSONObject
import java.util.Locale

/** Eén regel in een eigen lijst bij Kronix (Apple: `VeyraKronixList.Entry`). */
data class KronixListEntry(
    /** De sleutel van de regel bij Kronix. */
    val key: String,
    val contentId: String,
    val title: String,
    val position: Double,
    /** Het posterpad dat Kronix bij de titel bewaart (bv. `/art/w342/…`), of `null`. */
    val poster: String? = null,
    val addedAt: Long? = null,
)

/** Een eigen lijst bij Kronix (Apple: `VeyraKronixList`), alleen in het geheugen van de app. */
data class KronixList(
    /** De sleutel van de lijst bij Kronix. */
    val id: String,
    val name: String,
    val order: Double,
    val entries: List<KronixListEntry> = emptyList(),
    /** `"titles"`, `"musicvideo"`, of `null` voor een lijst van vóór deze regel. */
    val kind: String? = null,
) {
    fun contains(contentId: String): Boolean = entries.any { it.contentId == contentId }
}

/** Regels rond lijsten bij Kronix (Apple: `VeyraKronixLists` + `VeyraMusicVideoListRule`). */
object KronixListRule {
    const val TITLE_KIND = "titles"
    private const val MUSIC_VIDEO_KIND = "musicvideo"
    private const val LIBRARY_KEY = "musicvideo:library"

    /** De content-id zoals Kronix hem kent: "tmdb:movie:603" of "tmdb:tv:1399"; `null` zonder TMDB-id. */
    fun contentIdFor(item: CatalogItem): String? {
        if (item.kind != MediaKind.Movie && item.kind != MediaKind.Series) return null
        if (item.id <= 0) return null
        return "tmdb:${if (item.kind == MediaKind.Movie) "movie" else "tv"}:${item.id}"
    }

    fun isLibrary(list: KronixList): Boolean = list.id == LIBRARY_KEY

    /**
     * Is dit een muziekvideolijst? Zoals Apple: `kind` "musicvideo" zegt ja, een andere gevulde soort zegt nee,
     * en zonder soort telt een lijst als muziekvideolijst zolang hij helemaal uit clips bestaat.
     */
    fun isMusicVideoList(list: KronixList): Boolean {
        if (list.kind == MUSIC_VIDEO_KIND) return true
        if (!list.kind.isNullOrEmpty()) return false
        return list.entries.isNotEmpty() && list.entries.all { MusicVideoIdentity.isMusicVideo(it.contentId) }
    }

    /** Alleen film- en serielijsten: een muziekvideolijst hoort bij Muziekvideo's. */
    fun titleLists(lists: List<KronixList>): List<KronixList> =
        lists.filter { !isLibrary(it) && !isMusicVideoList(it) }

    /**
     * De vaste sleutel van een regel in een lijst (Apple: `VeyraContentID.stableUUID`), zodat twee toestellen
     * die dezelfde titel aan dezelfde lijst toevoegen dezelfde sleutel gebruiken.
     */
    fun stableKey(listId: String, contentId: String): String = stableId("listEntry|$listId|$contentId")

    /**
     * Een vaste UUID uit tekst (Apple: `VeyraContentID.stableUUID`), zodat twee toestellen voor dezelfde
     * regel dezelfde sleutel maken: een lijstregel, een collectieregel of een collectie zonder UUID.
     */
    fun stableId(text: String): String {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val high = fnv(bytes, 0xcbf29ce484222325UL.toLong())
        val low = fnv(bytes + 0x5f.toByte(), 0x84222325cbf29ce4UL.toLong())
        val raw = ByteArray(16)
        for (index in 0 until 8) {
            raw[index] = ((high ushr (8 * index)) and 0xff).toByte()
            raw[8 + index] = ((low ushr (8 * index)) and 0xff).toByte()
        }
        raw[6] = ((raw[6].toInt() and 0x0f) or 0x50).toByte()
        raw[8] = ((raw[8].toInt() and 0x3f) or 0x80).toByte()
        val hex = StringBuilder(36)
        for (i in 0 until 16) {
            if (i == 4 || i == 6 || i == 8 || i == 10) hex.append('-')
            hex.append(String.format(Locale.ROOT, "%02x", raw[i].toInt() and 0xff))
        }
        return hex.toString()
    }

    private fun fnv(bytes: ByteArray, seed: Long): Long {
        var hash = seed
        for (byte in bytes) {
            hash = hash xor (byte.toLong() and 0xff)
            hash *= 0x100000001b3L
        }
        return hash
    }
}

/** Leest de `list`- en `listEntry`-rijen van Kronix om tot lijsten (Apple: `KronixListSync.cycle`). */
object KronixListParsers {
    fun lists(listRows: List<KronixLibraryRow>, entryRows: List<KronixLibraryRow>): List<KronixList> {
        val byList = HashMap<String, MutableList<KronixListEntry>>()
        for (row in entryRows) {
            val value = runCatching { JSONObject(row.valueJSON) }.getOrNull() ?: JSONObject()
            val listKey = value.optString("listKey", "")
            if (listKey.isEmpty()) continue
            val title = value.optString("title", "").ifEmpty { row.title }
            val addedAt = if (value.has("addedAt")) value.optLong("addedAt") else null
            byList.getOrPut(listKey) { ArrayList() } += KronixListEntry(
                key = row.key,
                contentId = row.contentID,
                title = title,
                position = value.optDouble("position", 0.0),
                poster = row.poster,
                addedAt = addedAt,
            )
        }
        return listRows.mapNotNull { row ->
            val value = runCatching { JSONObject(row.valueJSON) }.getOrNull() ?: JSONObject()
            val id = row.key.ifEmpty { row.contentID }
            if (id.isEmpty()) return@mapNotNull null
            val name = value.optString("name", "").ifEmpty { row.title.ifEmpty { id } }
            KronixList(
                id = id,
                name = name,
                order = value.optDouble("order", 0.0),
                entries = byList[id].orEmpty().sortedBy { it.position },
                kind = value.optString("kind", "").ifEmpty { null },
            )
        }.sortedWith(compareBy<KronixList>({ it.order }, { it.name }))
    }
}
