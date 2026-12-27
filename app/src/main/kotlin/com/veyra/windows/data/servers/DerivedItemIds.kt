package com.veyra.windows.data.servers

/**
 * De item-id's die een Jellyfin-compatibele server zelf uit een extern id afleidt: AIOStreams
 * (Apple: `JellyfinDerivedItemID`, Google TV: `JellyfinDerivedItemId`) en Trellis (`TrellisItemID`).
 * Zo'n server heeft vaak geen doorzoekbare bibliotheek, maar kan een titel wel direct openen op dit id.
 * Een gewone Jellyfin-server kent ze niet en antwoordt met niets; de zoekfunctie probeert ze daarom pas
 * als de gewone route niets opleverde.
 */
object DerivedItemId {
    const val KIND_MOVIE = 1
    const val KIND_SERIES = 2
    const val KIND_EPISODE = 4

    /**
     * 32 hex-tekens: 0xA1, (soort << 4 | idsoort), mediacode, 6 bytes nummer, 2 bytes seizoen,
     * 2 bytes aflevering en 3 bytes nul. `provider` is "imdb" of "tmdb".
     */
    fun jellyfin(provider: String, value: String, kind: Int, mediaType: String, season: Int? = null, episode: Int? = null): String? {
        val key = provider.trim().lowercase()
        val idType = when (key) {
            "imdb" -> 1
            "tmdb" -> 2
            else -> return null
        }
        val number = number(value, key) ?: return null
        val mediaCode = when (mediaType.lowercase()) {
            "movie" -> 1
            "series" -> 2
            "anime" -> 3
            "tv" -> 4
            "other" -> 5
            else -> return null
        }
        val bytes = ByteArray(16)
        bytes[0] = 0xA1.toByte()
        bytes[1] = ((kind shl 4) or idType).toByte()
        bytes[2] = mediaCode.toByte()
        for (index in 0..5) {
            val shift = 8 * (5 - index)
            bytes[3 + index] = ((number ushr shift) and 0xFF).toByte()
        }
        val noNumber = 0xFFFF
        val seasonNumber = season?.coerceIn(0, 0xFFFF) ?: noNumber
        val episodeNumber = episode?.coerceIn(0, 0xFFFF) ?: noNumber
        bytes[9] = ((seasonNumber shr 8) and 0xFF).toByte()
        bytes[10] = (seasonNumber and 0xFF).toByte()
        bytes[11] = ((episodeNumber shr 8) and 0xFF).toByte()
        bytes[12] = (episodeNumber and 0xFF).toByte()
        return bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    private fun number(value: String, provider: String): Long? {
        var digits = value.trim().lowercase()
        if (provider == "imdb") {
            if (digits.startsWith("imdb:")) digits = digits.removePrefix("imdb:")
            if (digits.startsWith("imdb-")) digits = digits.removePrefix("imdb-")
            if (digits.startsWith("tt")) digits = digits.removePrefix("tt")
        }
        if (digits.isEmpty() || digits.any { !it.isDigit() }) return null
        val parsed = digits.toLongOrNull() ?: return null
        return if (parsed <= 0xFF_FFFF_FFFF_FFL) parsed else null
    }

    private fun hex(text: String): String =
        text.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    /** Trellis: de tekst `m|contentId|movie`, `s|…|series` of `ep|…|seizoen|aflevering|` in UTF-8, als hex. */
    object Trellis {
        /** `tt…` voor IMDb, `tmdb:…` voor TMDB. IMDb gaat voor, want dat kennen de addons het vaakst. */
        fun contentId(imdb: String?, tmdb: Long?): String? {
            val trimmed = imdb?.trim()?.lowercase()
            if (trimmed != null && trimmed.startsWith("tt") && trimmed.length > 2 && trimmed.drop(2).all { it.isDigit() }) return trimmed
            if (tmdb != null && tmdb > 0) return "tmdb:$tmdb"
            return null
        }

        fun movie(contentId: String): String = hex("m|$contentId|movie")

        fun series(contentId: String): String = hex("s|$contentId|series")

        fun episode(contentId: String, season: Int, episode: Int): String? {
            if (season < 0 || episode < 0) return null
            return hex("ep|$contentId|$season|$episode|")
        }
    }
}
