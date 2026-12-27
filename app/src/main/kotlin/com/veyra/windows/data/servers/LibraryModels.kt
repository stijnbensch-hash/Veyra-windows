package com.veyra.windows.data.servers

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Eén bibliotheek van een mediaserver (Jellyfin "View", Plex "section"). */
data class LibrarySection(
    val id: String,
    val name: String,
    /** "movies", "tvshows", "mixed", ... Gelijk aan Apple's `JellyfinLibrary.collectionType`. */
    val collectionType: String?,
) {
    val browseLabel: String
        get() = when (collectionType?.lowercase()) {
            "movies" -> "Films"
            "tvshows" -> "Series"
            "mixed" -> "Films en series"
            "musicvideos" -> "Muziekvideo's"
            "boxsets" -> "Collecties"
            else -> collectionType?.replaceFirstChar { it.uppercase() } ?: name
        }
}

/** Eén film, serie of aflevering uit de bibliotheek van een eigen server. */
data class LibraryItem(
    val id: String,
    val serverId: String,
    /** "Movie", "Series" of "Episode". */
    val type: String,
    val name: String,
    /** Uitvoerder en genre: muziekvideo's dragen die in de bibliotheek en ze horen op de kaart. */
    val artist: String? = null,
    val genre: String? = null,
    val overview: String = "",
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val seriesId: String? = null,
    val seriesName: String? = null,
    val rating: Double? = null,
    val tmdbId: Long? = null,
    val imdbId: String? = null,
    val imageUrl: String? = null,
    val backdropUrl: String? = null,
    /** Koppen die bij het laden van [imageUrl]/[backdropUrl] horen (Jellyfin-token), nooit in de URL. */
    val imageHeaders: Map<String, String> = emptyMap(),
) {
    val isMovie: Boolean get() = type == "Movie"
    val isSeries: Boolean get() = type == "Series"
    val isEpisode: Boolean get() = type == "Episode"

    val displayTitle: String
        get() = if (isEpisode && season != null && episode != null) "S%02dE%02d · %s".format(season, episode, name) else name

    override fun toString(): String = "LibraryItem(id=$id, server=$serverId, type=$type, name=$name)"
}

data class LibraryPage(val items: List<LibraryItem>, val nextStart: Int? = null)

/**
 * Eén direct afspeelbare bron van een eigen server (Apple: `PlayableSource`). Tokens en koppen staan
 * hierin en mogen nooit gelogd of getoond worden; [toString] verbergt ze.
 */
data class PlayableSource(
    val id: String,
    val serverId: String,
    val serverName: String,
    val name: String,
    val description: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val releaseName: String? = null,
    /** De knop waaronder de bron in "Selecteer bron" valt: "Usenet", "Direct" of de servernaam. */
    val group: String? = null,
    /** "usenet" of "debrid" als de server een neutrale groep meegaf; anders null. */
    val filterGroup: String? = null,
    val sizeBytes: Long? = null,
    val container: String? = null,
    val audioLanguages: List<String> = emptyList(),
) {
    val originLabel: String get() = group?.takeIf { it.isNotBlank() } ?: serverName

    override fun toString(): String =
        "PlayableSource(id=$id, server=$serverName, name=$name, host=${ServerAddress.hostOf(url) ?: url}, headers=<redacted>)"
}

/** Neutrale groepsnamen uit de server (Apple: `SourceGroupNames`): geen merknaam in de bronkeuze. */
fun sourceGroupLabel(raw: String?): String? = when (raw?.trim()?.lowercase()) {
    "usenet" -> "Usenet"
    "debrid" -> "Direct"
    else -> null
}

fun formatSizeBytes(bytes: Long?): String? {
    if (bytes == null || bytes <= 0L) return null
    val gb = bytes / 1_073_741_824.0
    return if (gb >= 1.0) "%.1f GB".format(java.util.Locale.US, gb)
    else "%.0f MB".format(java.util.Locale.US, bytes / 1_048_576.0)
}

/** Of een bron-adres van deze server mag: https, of http alleen op het eigen netwerk. */
fun isAllowedSourceUrl(url: HttpUrl): Boolean =
    url.scheme.equals("https", ignoreCase = true) || ServerAddress.isLocalHost(url.host)

/** Resolveert een server-relatief pad (`/stream?…`) tegen het adres van de server (Apple: `serverRelativeURL`). */
fun resolveServerRelative(base: HttpUrl, rawPath: String): HttpUrl? {
    val path = rawPath.trim()
    if (path.isEmpty()) return null
    if (Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(path)) return null
    if (path.startsWith("//")) return "${base.scheme}:$path".toHttpUrlOrNull()
    val origin = base.newBuilder().encodedPath("/").query(null).fragment(null).build()
    val root = if (path.startsWith("/")) origin else base.newBuilder().apply {
        if (!base.encodedPath.endsWith("/")) addPathSegment("")
    }.query(null).fragment(null).build()
    return root.resolve(path)
}
