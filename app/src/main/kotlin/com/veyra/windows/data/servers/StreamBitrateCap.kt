package com.veyra.windows.data.servers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * De grens voor streaming van mediaservers (Apple: `StreamBitrateCap`). Zit een Plex- of
 * Jellyfin-bron boven het gekozen plafond, dan vraagt Veyra de server om een kleinere
 * transcodestroom in plaats van het volledige bestand. Alleen Plex en Jellyfin kunnen dit;
 * een hub, IPTV- of WebDAV-bron blijft direct. Standaard uit (0).
 */
object StreamBitrateCap {
    /** De grens in kbps; 0 betekent geen grens. */
    var limitKbps by mutableStateOf(0)
        private set

    fun configure(kbps: Int) {
        limitKbps = kbps.coerceAtLeast(0)
    }

    fun exceeds(kbps: Long, limit: Int = limitKbps): Boolean = limit > 0 && kbps > limit

    /** Jellyfin geeft de bitrate in bits per seconde. */
    fun exceedsBps(bps: Long, limit: Int = limitKbps): Boolean = limit > 0 && bps > limit * 1_000L

    fun megabytesLabel(limit: Int = limitKbps): String = "${limit / 1_000} Mbps"

    /** De transcodestroom van een Plex-server voor één versie van een titel (HLS). */
    fun plexUrl(
        serverUrl: String,
        token: String,
        ratingKey: String,
        mediaIndex: Int,
        maxVideoBitrateKbps: Int,
        clientIdentifier: String,
    ): String? {
        if (maxVideoBitrateKbps <= 0) return null
        val base = serverUrl.trimEnd('/').toHttpUrlOrNull() ?: return null
        val session = "veyra-$clientIdentifier-$ratingKey-$mediaIndex"
        return base.newBuilder()
            .addPathSegments("video/:/transcode/universal/start.m3u8")
            .addQueryParameter("path", "/library/metadata/$ratingKey")
            .addQueryParameter("mediaIndex", mediaIndex.toString())
            .addQueryParameter("partIndex", "0")
            .addQueryParameter("protocol", "hls")
            .addQueryParameter("directPlay", "0")
            .addQueryParameter("directStream", "1")
            .addQueryParameter("fastSeek", "1")
            .addQueryParameter("maxVideoBitrate", maxVideoBitrateKbps.toString())
            .addQueryParameter("videoQuality", "100")
            .addQueryParameter("X-Plex-Client-Identifier", clientIdentifier)
            .addQueryParameter("X-Plex-Product", "Veyra")
            .addQueryParameter("X-Plex-Version", "1.0")
            .addQueryParameter("X-Plex-Device", "Windows")
            .addQueryParameter("X-Plex-Device-Name", "Veyra Windows")
            .addQueryParameter("X-Plex-Platform", "Windows")
            .addQueryParameter("session", session)
            .addQueryParameter("X-Plex-Session-Identifier", session)
            .apply { if (token.isNotBlank()) addQueryParameter("X-Plex-Token", token) }
            .build()
            .toString()
    }

    /** De HLS-master van Jellyfin voor dit item en deze mediabron, met een videobitrate-plafond. */
    fun jellyfinUrl(
        base: HttpUrl,
        token: String,
        itemId: String,
        mediaSourceId: String,
        maxBitrateKbps: Int,
        deviceId: String,
    ): String? {
        if (maxBitrateKbps <= 0) return null
        val bits = maxBitrateKbps * 1_000
        return base.newBuilder()
            .addPathSegments("Videos/${itemId}/master.m3u8")
            .addQueryParameter("DeviceId", deviceId)
            .addQueryParameter("PlaySessionId", "veyra-$deviceId-$mediaSourceId")
            .addQueryParameter("MediaSourceId", mediaSourceId)
            .addQueryParameter("VideoCodec", "h264")
            .addQueryParameter("AudioCodec", "aac,mp3")
            .addQueryParameter("VideoBitrate", bits.toString())
            .addQueryParameter("AudioBitrate", "192000")
            .addQueryParameter("MaxStreamingBitrate", bits.toString())
            .addQueryParameter("TranscodingProtocol", "hls")
            .addQueryParameter("TranscodingContainer", "ts")
            .addQueryParameter("SegmentContainer", "ts")
            .addQueryParameter("MinSegments", "1")
            .addQueryParameter("BreakOnNonKeyFrames", "true")
            .apply { if (token.isNotBlank()) addQueryParameter("api_key", token) }
            .build()
            .toString()
    }
}
