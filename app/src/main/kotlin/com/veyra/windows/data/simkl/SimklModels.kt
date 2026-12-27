package com.veyra.windows.data.simkl

import org.json.JSONArray
import org.json.JSONObject

/**
 * Simkl is een kijklijst- en volgservice, geen mediaserver (Apple: `Shared/Core/Simkl`,
 * Google TV: `com.veyra.tv.simkl`). Simkl levert titels, statussen en voortgang, nooit streams:
 * afspelen gaat altijd via een mediaserver die de gebruiker zelf heeft toegevoegd. Daarom staat
 * deze koppeling ook apart van [com.veyra.windows.data.servers.MediaServerAccount].
 *
 * De koppeling is vrijwillig en volledig te verwijderen; zonder koppeling werkt de app hetzelfde.
 */
data class SimklCredentials(val clientId: String) {
    val configured: Boolean get() = clientId.isNotBlank()
}

class SimklFailure(
    message: String,
    val status: Int = 0,
    val reason: String? = null,
    val retryAfter: Long? = null,
) : Exception(message)

/** `POST /oauth2/device` (RFC 8628). De gebruiker voert [userCode] in op simkl.com/pin; [activationUrl] vult hem al in. */
data class SimklDeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val verificationComplete: String?,
    val expiresIn: Long,
    val interval: Long,
) {
    val activationUrl: String get() = verificationComplete?.takeIf { it.isNotBlank() } ?: verificationUri
}

/** Het token zoals Simkl het geeft, plus het moment van ontvangst: daaruit volgt de vervaldatum. */
data class SimklToken(
    val accessToken: String,
    val refreshToken: String?,
    val scope: String?,
    val expiresIn: Long,
    val obtainedAt: Long,
) {
    val expiresAt: Long get() = obtainedAt + (expiresIn.takeIf { it > 0 } ?: 7 * 24 * 3600L) * 1000
    fun expiresSoon(now: Long): Boolean = expiresAt - now < 3600_000L

    /** Simkl verlaagt een onbekende scope stil naar alleen-lezen; zonder `media:write` moet delen uit staan. */
    val canWrite: Boolean get() = scope?.split(' ')?.contains("media:write") == true

    companion object {
        fun parse(o: JSONObject, now: Long = System.currentTimeMillis()) = SimklToken(
            o.getString("access_token"),
            o.optString("refresh_token").takeIf { it.isNotBlank() },
            o.optString("scope").takeIf { it.isNotBlank() },
            o.optLong("expires_in", 7 * 24 * 3600L),
            now,
        )

        fun fromStore(raw: JSONObject) = SimklToken(
            raw.getString("a"),
            raw.optString("r").takeIf { it.isNotEmpty() },
            raw.optString("s").takeIf { it.isNotEmpty() },
            raw.optLong("e", 7 * 24 * 3600L),
            raw.optLong("o", 0L),
        )

        fun toStore(token: SimklToken): JSONObject = JSONObject()
            .put("a", token.accessToken)
            .put("r", token.refreshToken ?: "")
            .put("s", token.scope ?: "")
            .put("e", token.expiresIn)
            .put("o", token.obtainedAt)
    }
}

data class SimklIds(
    val simkl: Long?,
    val slug: String?,
    val imdb: String?,
    val tmdb: Long?,
    val tvdb: Long?,
) {
    fun isEmpty(): Boolean = simkl == null && imdb == null && tmdb == null
}

data class SimklMedia(val title: String, val year: Int?, val poster: String?, val ids: SimklIds)

/** Eén regel uit `GET /sync/all-items`. `show` is ook het media-item van een anime-regel. */
data class SimklEntry(
    val status: String?,
    val userRating: Int?,
    val nextToWatch: String?,
    val movie: SimklMedia?,
    val show: SimklMedia?,
    val addedAt: String?,
) {
    val media: SimklMedia? get() = movie ?: show
    val isMovie: Boolean get() = movie != null
    val key: String
        get() = (if (isMovie) "movie" else "show") + ":" + (media?.ids?.simkl ?: media?.ids?.imdb ?: media?.title.orEmpty())
    val displayTitle: String get() = media?.title ?: "Onbekende titel"

    companion object {
        private fun media(o: JSONObject?): SimklMedia? {
            o ?: return null
            val title = o.optString("title").takeIf { it.isNotBlank() } ?: return null
            val ids = o.optJSONObject("ids")
            fun number(key: String): Long? = when (val value = ids?.opt(key)) {
                is Number -> value.toLong().takeIf { it > 0 }
                is String -> value.toLongOrNull()?.takeIf { it > 0 }
                else -> null
            }
            fun text(key: String): String? = ids?.optString(key)?.takeIf { it.isNotBlank() }
            return SimklMedia(
                title,
                o.optInt("year").takeIf { it > 0 },
                o.optString("poster").takeIf { it.isNotBlank() },
                SimklIds(number("simkl"), text("slug"), text("imdb"), number("tmdb"), number("tvdb")),
            )
        }

        fun parse(o: JSONObject): SimklEntry? {
            val movie = media(o.optJSONObject("movie"))
            val show = media(o.optJSONObject("show"))
            if (movie == null && show == null) return null
            return SimklEntry(
                o.optString("status").takeIf { it.isNotBlank() },
                o.optInt("user_rating").takeIf { it > 0 },
                o.optString("next_to_watch").takeIf { it.isNotBlank() },
                movie,
                show,
                o.optString("added_to_watchlist_at").takeIf { it.isNotBlank() },
            )
        }

        fun list(array: JSONArray?): List<SimklEntry> =
            (0 until (array?.length() ?: 0)).mapNotNull { index ->
                array?.optJSONObject(index)?.let { parse(it) }
            }
    }
}

data class SimklLibrary(val all: List<SimklEntry> = emptyList()) {
    /** Wat de gebruiker nog wil zien: de status die Simkl "Plan to watch" noemt. */
    val planToWatch: List<SimklEntry> get() = all.filter { it.status == "plantowatch" }
    val watching: List<SimklEntry> get() = all.filter { it.status == "watching" }

    companion object {
        val empty = SimklLibrary()

        fun parse(raw: String): SimklLibrary {
            if (raw.isBlank()) return empty
            val json = JSONObject(raw)
            return SimklLibrary(
                SimklEntry.list(json.optJSONArray("movies")) +
                    SimklEntry.list(json.optJSONArray("shows")) +
                    SimklEntry.list(json.optJSONArray("anime")),
            )
        }
    }
}
