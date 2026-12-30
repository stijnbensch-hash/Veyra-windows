package com.veyra.windows.data.musicvideo

import org.json.JSONArray
import org.json.JSONObject

/**
 * Eén clip in de gedeelde wachtrij tussen de toestellen van één kijker (Apple:
 * `VeyraMusicVideoQueueClip`, W749).
 *
 * Geen stroomadres en geen track-id: het adres hoort bij het toestel dat de clip afspeelt. Alleen
 * catalogusclips reizen mee; een clip uit je eigen mediabibliotheek blijft op dit toestel.
 */
data class MusicVideoQueueClip(
    val contentID: String,
    val title: String,
    val artist: String = "",
    val artwork: String = "",
    val year: Int = 0,
)

/** De stand van de wachtrij zoals de hub hem bewaart (Apple: `VeyraMusicVideoQueueRemote`). */
data class MusicVideoQueueRemote(
    val revision: Int = 0,
    val clips: List<MusicVideoQueueClip> = emptyList(),
    /** De clip die speelt; `-1` betekent "niets speelt". */
    val index: Int = -1,
    val positionSeconds: Double = 0.0,
    val playing: Boolean = false,
    val deviceID: String = "",
    val deviceName: String = "",
    val updatedAt: String = "",
) {
    val isEmpty: Boolean get() = clips.isEmpty() && revision == 0
    val current: MusicVideoQueueClip? get() = clips.getOrNull(index)
}

/** De regels van de gedeelde wachtrij, los van het netwerk en van het scherm (Apple: `VeyraMusicVideoQueueSyncRule`). */
object MusicVideoQueueRule {
    enum class Verdict { IGNORE, ADOPT }

    /** Gaat de rij na het einde van deze clip door? Een hele clip wel; een voorbeeld van dertig seconden niet. */
    fun continuesAfterEnd(isPreview: Boolean): Boolean = !isPreview

    /** De volgende positie in de volgorde, of null aan het einde. Geen lus. */
    fun next(after: Int, order: List<Int>): Int? = (after + 1).takeIf { it in order.indices }

    fun previous(before: Int, order: List<Int>): Int? = (before - 1).takeIf { it in order.indices }

    /** De clip die op deze positie speelt. */
    fun videoAt(position: Int, order: List<Int>, videos: List<MusicVideo>): MusicVideo? =
        order.getOrNull(position)?.let { videos.getOrNull(it) }

    /** De revisie beslist, niet de klok: oud nieuws mag de wachtrij niet opnieuw zetten. */
    fun verdict(seen: Int, remote: MusicVideoQueueRemote): Verdict =
        if (remote.revision > seen) Verdict.ADOPT else Verdict.IGNORE

    /** De plek in de lijst na overnemen: binnen de clips, en `-1` als er niets speelt. */
    fun adoptedIndex(remote: MusicVideoQueueRemote): Int {
        if (remote.clips.isEmpty()) return -1
        return remote.index.coerceIn(0, remote.clips.lastIndex)
    }

    /** Mag dit toestel de stand (positie en spelend/pauze) schrijven? */
    fun ownsPlayback(remote: MusicVideoQueueRemote, deviceID: String): Boolean =
        remote.deviceID.isEmpty() || remote.deviceID == deviceID

    /** Volgt de speler de clip die de hub aanwijst? Alleen als een ander toestel hem aanwees en daar iets speelt. */
    fun follows(remote: MusicVideoQueueRemote, currentID: String?, deviceID: String): Boolean {
        if (!remote.playing || remote.deviceID == deviceID) return false
        val clip = remote.current ?: return false
        return clip.contentID != currentID
    }

    /** De body van een schrijfactie: de revisie die dit toestel zag, de clips en de stand. */
    fun payload(remote: MusicVideoQueueRemote): JSONObject {
        val items = JSONArray()
        for (clip in remote.clips) {
            items.put(
                JSONObject()
                    .put("contentID", clip.contentID)
                    .put("title", clip.title)
                    .put("artist", clip.artist)
                    .put("artwork", clip.artwork)
                    .put("year", clip.year),
            )
        }
        return JSONObject()
            .put("revision", remote.revision)
            .put("items", items)
            .put("index", adoptedIndex(remote))
            .put("positionSeconds", remote.positionSeconds.coerceAtLeast(0.0))
            .put("playing", remote.playing)
            .put("deviceID", remote.deviceID)
            .put("deviceName", remote.deviceName)
    }

    /** Een antwoord van de hub, of `null` als het geen wachtrij is (zonder `revision`). */
    fun decode(raw: JSONObject?): MusicVideoQueueRemote? {
        raw ?: return null
        if (!raw.has("revision")) return null
        val items = raw.optJSONArray("items") ?: JSONArray()
        val clips = ArrayList<MusicVideoQueueClip>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val contentID = item.optString("contentID", "")
            if (contentID.isEmpty()) continue
            clips += MusicVideoQueueClip(
                contentID = contentID,
                title = item.optString("title", ""),
                artist = item.optString("artist", ""),
                artwork = item.optString("artwork", ""),
                year = item.optInt("year", 0),
            )
        }
        return MusicVideoQueueRemote(
            revision = raw.optInt("revision", 0),
            clips = clips,
            index = raw.optInt("index", -1),
            positionSeconds = raw.optDouble("positionSeconds", 0.0),
            playing = raw.optBoolean("playing", false),
            deviceID = raw.optString("deviceID", ""),
            deviceName = raw.optString("deviceName", ""),
            updatedAt = raw.optString("updatedAt", ""),
        )
    }
}
