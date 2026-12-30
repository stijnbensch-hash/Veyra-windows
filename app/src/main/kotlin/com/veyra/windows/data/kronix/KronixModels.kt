package com.veyra.windows.data.kronix

import com.veyra.windows.data.AppInfo
import com.veyra.windows.data.personal.WatchEvent
import kotlinx.serialization.Serializable
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Waar Kronix staat en hoe Veyra zich daar aanmeldt (Apple: `KronixConfiguration`, Google TV:
 * `KronixConfiguration`). De koppeling is vrijwillig: zonder client-id in de bouw (zie
 * `app/build.gradle.kts`, `veyraKronixClientId`) blijft de koppeling verborgen met een uitleg en werkt
 * de app zoals altijd. De client-id is openbaar: een device-flow zonder geheim.
 */
object KronixConfiguration {
    const val DEFAULT_BASE = "https://stijn-cloud.duckdns.org"

    /** Alleen https; een leeg of ongeldig adres valt terug op de standaardserver, net als op Apple. */
    val baseURL: String
        get() = KronixBuildConfig.BASE_URL.trim().takeIf { it.startsWith("https://") }?.trimEnd('/') ?: DEFAULT_BASE

    val clientID: String get() = KronixBuildConfig.CLIENT_ID.trim()
    val isConfigured: Boolean get() = clientID.isNotEmpty()

    /** De pagina "Gegevens en account" van de website: daar verwijder je je account. */
    val accountDeletionURL: String get() = "$baseURL/#/data"

    /** Alleen wat de koppeling nodig heeft: profiel, geschiedenis lezen/schrijven/wissen, voortgang en de bibliotheek. */
    const val scopes = "profile:read history:read history:write history:delete library:read library:write social"
}

/** Tokens van Kronix. Vernieuwen gebeurt nooit twee keer tegelijk (zie [KronixClient]). */
data class KronixTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val profileID: String?,
    val profileName: String?,
) {
    /** Een minuut marge: liever te vroeg verversen dan een verzoek met een verlopen token. */
    fun isFresh(now: Long = System.currentTimeMillis()): Boolean = expiresAt - now > 60_000L
}

/** De koppelcode die de gebruiker op zijn telefoon of computer goedkeurt (RFC 8628, Apple: `KronixDeviceCode`). */
data class KronixDeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresIn: Int,
    val interval: Int,
    val verificationUriComplete: String? = null,
) {
    /** Het adres dat op het scherm komt; een relatief pad wordt tegen de server opgelost. */
    fun address(): String = absolute(verificationUri)

    /** Het adres met de code er al in, als Kronix dat geeft; anders het gewone adres. */
    fun addressWithCode(): String = absolute(verificationUriComplete?.takeIf { it.isNotBlank() } ?: verificationUri)

    private fun absolute(value: String): String =
        if (value.startsWith("http://") || value.startsWith("https://")) value
        else runCatching { java.net.URI(KronixConfiguration.baseURL + "/").resolve(value).toString() }.getOrDefault(value)
}

/** Eén kijkbeurt uit de geschiedenis van Kronix. */
data class KronixHistoryItem(
    val id: String,
    val contentID: String,
    val title: String?,
    val kind: String,
    val startedAt: Long,
    val endedAt: Long,
    val completed: Boolean?,
    val weight: Int?,
)

/** Een voortgangsregel (`kind == "progress"`): waar iemand ergens is gestopt. */
data class KronixProgressRow(
    val contentID: String,
    val title: String,
    val percent: Double,
    val completed: Boolean,
    val updatedAt: Long,
    val audioLanguage: String? = null,
    val subtitleLanguage: String? = null,
    /** Poster en achtergrond die Kronix meestuurt (`/art/...` paden), zodat "Verder kijken" beeld heeft. */
    val poster: String? = null,
    val backdrop: String? = null,
    /** Een gewiste voortgangsregel: de tussenstand is op een ander toestel gereset. */
    val deleted: Boolean = false,
)

/** Een uitkomst van een kijkbeurten-verzending. */
data class KronixPushResult(val accepted: Int, val duplicates: Int)

/**
 * Een kaart van de startpagina van Kronix (Apple: `KronixHomeItem`): verder kijken of volgende
 * aflevering, met waar je gebleven bent, hoeveel afleveringen er nog open staan en het
 * seizoensmerkteken ("premiere"/"finale").
 */
data class KronixHomeItem(
    val contentID: String,
    val title: String,
    /** "movie" of "episode". */
    val kind: String,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null,
    val percent: Double? = null,
    val remainingSeconds: Double? = null,
    val episodesLeft: Int? = null,
    val backdrop: String? = null,
    val logo: String? = null,
    val updatedAt: Long = 0L,
    val seasonMark: String? = null,
)

/** De rails van de Kronix-startpagina: verder kijken en de volgende aflevering (Apple: `KronixHomeRails`). */
data class KronixHomeRails(
    val continueItems: List<KronixHomeItem> = emptyList(),
    val next: List<KronixHomeItem> = emptyList(),
) {
    /** Het seizoensmerkteken per titel ("tmdb:movie:123"/"tmdb:tv:123"), uit Kronix' eigen rails. */
    fun seasonMarks(): Map<String, String> {
        val marks = HashMap<String, String>()
        for (item in continueItems + next) {
            val mark = item.seasonMark?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val key = titleKey(item.contentID) ?: continue
            // Het eerste merkteken wint: "continue" gaat vóór "next" en Kronix zet de nieuwste eerst.
            marks.putIfAbsent(key, mark)
        }
        return marks
    }

    companion object {
        /** De titelsleutel ("tmdb:movie:123"/"tmdb:tv:123") uit een Kronix-content-id, of null. */
        fun titleKey(contentID: String): String? {
            val parts = contentID.split(":")
            if (parts.size < 3 || parts[0] != "tmdb") return null
            val id = parts[2].toLongOrNull() ?: return null
            return when (parts[1]) {
                "movie" -> "tmdb:movie:$id"
                "tv" -> "tmdb:tv:$id"
                else -> null
            }
        }
    }
}

/**
 * Eén titel in Kronix' agenda (Apple: `KronixCalendarRow`): een aankomende film of aflevering van
 * iets wat je volgt, met de datum en de seizoensmarkering. Bron voor "Binnenkort" op Home.
 */
data class KronixCalendarRow(
    val kind: String,
    val tmdbID: Int?,
    val title: String,
    val season: Int,
    val episode: Int,
    val name: String,
    /** "yyyy-MM-dd". */
    val date: String,
    val watched: Boolean,
    val backdrop: String? = null,
    val logo: String? = null,
    val seasonMark: String? = null,
)

/**
 * Wat Kronix zegt over "bekeken" per titel (Apple: `KronixWatchedKeys`): films en afgekeken series,
 * begonnen series, en hoeveel afleveringen er daarvan nog open staan. Kronix rekent dat uit met de
 * uitgezonden afleveringen erbij, wat de app zelf niet weet.
 */
data class KronixWatchedKeys(
    val titles: Set<String> = emptySet(),
    val started: Set<String> = emptySet(),
    val left: Map<String, Int> = emptyMap(),
)

/** Leest het antwoord van `/v1/dev/profiles/<id>/watched-keys` (Apple: `KronixClient.watchedKeys`). */
internal fun parseKronixWatchedKeys(raw: JSONObject): KronixWatchedKeys {
    fun contentId(value: String): String = KronixContentIds.toLocal(value.trim())
    val titles = HashSet<String>()
    val started = HashSet<String>()
    val left = HashMap<String, Int>()
    raw.optJSONArray("titles")?.let { array ->
        for (i in 0 until array.length()) {
            array.optString(i, "").trim().takeIf { it.isNotEmpty() }?.let { titles += contentId(it) }
        }
    }
    raw.optJSONArray("started")?.let { array ->
        for (i in 0 until array.length()) {
            array.optString(i, "").trim().takeIf { it.isNotEmpty() }?.let { started += contentId(it) }
        }
    }
    raw.optJSONObject("left")?.let { map ->
        for (key in map.keys()) {
            val id = contentId(key).takeIf { it.isNotEmpty() } ?: continue
            val count = map.optInt(key, -1)
            if (count >= 0) left[id] = count
        }
    }
    return KronixWatchedKeys(titles = titles, started = started, left = left)
}

/** Een wijziging in favorieten, kijklijst of cijfers, onderweg naar Kronix. De laatste per sleutel wint. */
@Serializable
data class KronixLibraryChange(
    val kind: String,
    val contentID: String,
    val title: String = "",
    val score: Int? = null,
    val updatedAt: Long,
    val deleted: Boolean,
    val itemKey: String? = null,
    val valueJSON: String? = null,
) {
    val queueKey: String get() = "$kind|${itemKey ?: contentID}"
}

/** Een rij uit de bibliotheek van Kronix (favoriet, cijfer, kijklijst, voortgang). */
data class KronixLibraryRow(
    val kind: String,
    val contentID: String,
    val title: String,
    val score: Int?,
    val updatedAt: Long,
    val poster: String?,
    val key: String,
    val valueJSON: String,
    /** Alleen bij [KronixApi.libraryRowsIncludingDeleted]: deze rij is gewist (tombstone). */
    val deleted: Boolean = false,
)

/** Een bibliotheekrij uit de live feed; alleen wat de app nodig heeft om te weten wat er veranderd is. */
data class KronixLibraryChangedRow(
    val kind: String,
    val key: String,
    val contentID: String,
    val deleted: Boolean,
    val percent: Double?,
    val completed: Boolean,
    val title: String,
    val updatedAt: Long,
)

/** Een kijkbeurt uit de live feed (al omgezet naar de lokale content-id-vorm). */
data class KronixFeedEvent(
    val id: String,
    val contentID: String,
    val title: String,
    val kind: String,
    val startedAt: Long,
    val endedAt: Long,
    val positionSeconds: Double,
    val durationSeconds: Double,
    val completed: Boolean,
)

/** Eén wijziging uit de live feed: een kijkbeurt (eventueel verborgen), een wissing of een bibliotheekrij. */
data class KronixChange(
    val seq: Long,
    val event: KronixFeedEvent? = null,
    val hidden: Boolean = false,
    val removalContentID: String? = null,
    val removalAt: Long = 0L,
    val library: KronixLibraryChangedRow? = null,
)

data class KronixChangePage(val changes: List<KronixChange>, val nextCursor: Long, val hasMore: Boolean)

/** Alle fouten die de gebruiker mag zien, in gewone taal (Apple: `KronixClientError`). */
class KronixException(
    message: String,
    val status: Int = 0,
    val denied: Boolean = false,
    val forbidden: Boolean = false,
    val invalidIndexes: List<Int> = emptyList(),
) : Exception(message)

/** De vaste regels: alleen wat Kronix als kijkbeurt kent, en nooit iets dat van Kronix of Trakt kwam. */
object KronixEventRules {
    private val movie = Regex("^tmdb:movie:\\d+$")
    private val episode = Regex("^tmdb:tv:\\d+:\\d+:\\d+$")
    private val uuid = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    /**
     * De id zoals Kronix hem accepteert: een UUID. De eigen geschiedenis gebruikt leesbare id's
     * (`tmdb:movie:603@1700000000000-3`), maar de server weigert alles wat geen UUID is (422). Daarom
     * wordt de lokale id hier omgezet naar een vaste UUID (UUID v3 van de lokale id): opnieuw sturen
     * levert exact dezelfde id op, zodat Kronix een dubbele poging als duplicaat ziet en niet dubbel telt.
     * Een id dat al een UUID is (van Kronix of Trakt) blijft ongewijzigd.
     */
    fun serverId(localId: String): String {
        val clean = localId.trim().lowercase(Locale.ROOT)
        if (uuid.matches(clean)) return clean
        return UUID.nameUUIDFromBytes("veyra-event:$clean".toByteArray(Charsets.UTF_8)).toString()
    }

    /** Een eigen kijkbeurt met een lokale TMDB-identiteit; wat van Kronix of Trakt kwam gaat niet terug. */
    fun shouldSend(event: WatchEvent): Boolean {
        if (event.source != null && event.source != WatchEvent.SOURCE_LOCAL) return false
        return when (event.kind) {
            "movie" -> movie.matches(event.contentId)
            "episode" -> episode.matches(event.contentId)
            else -> false
        }
    }

    /** Het TMDB-id uit een content-id (`tmdb:movie:N` of `tmdb:tv:N:S:E`), of `null`. */
    fun tmdbOf(contentID: String): Long? = when {
        movie.matches(contentID) -> contentID.substringAfterLast(':').toLongOrNull()
        episode.matches(contentID) -> contentID.split(':').getOrNull(2)?.toLongOrNull()
        else -> null
    }

    /** Seizoen en aflevering uit `tmdb:tv:N:S:E`; `null` bij een film of een hele serie. */
    fun seasonEpisode(contentID: String): Pair<Int, Int>? {
        val parts = contentID.split(':')
        if (parts.size != 5 || parts[0] != "tmdb" || parts[1] != "tv") return null
        val season = parts[3].toIntOrNull() ?: return null
        val episode = parts[4].toIntOrNull() ?: return null
        return season to episode
    }
}

/**
 * Kronix noemt een aflevering `tmdb:tv:1399:s2e5`, de Windows-app `tmdb:tv:1399:2:5`.
 * Elke tekst heen en terug omzetten houdt het contract op één plek (Google TV: `KronixContentIds`).
 */
object KronixContentIds {
    private val remote = Regex("tmdb:tv:(\\d+):s(\\d+)e(\\d+)")
    private val local = Regex("tmdb:tv:(\\d+):(\\d+):(\\d+)")

    fun toLocal(text: String): String =
        remote.replace(text) { m -> "tmdb:tv:${m.groupValues[1]}:${m.groupValues[2]}:${m.groupValues[3]}" }

    fun toKronix(text: String): String =
        local.replace(text) { m -> "tmdb:tv:${m.groupValues[1]}:s${m.groupValues[2]}e${m.groupValues[3]}" }
}

/** ISO-8601, zoals Kronix het schrijft en leest. */
object KronixDates {
    fun parse(text: String?): Long? {
        if (text.isNullOrBlank()) return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
    }

    fun format(millis: Long): String = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(millis))
}

/** Een zoekwaarde voor een cursor: alleen RFC 3986-tekens, want de cursor kan een `+` bevatten (tijdzone). */
internal fun kronixQueryValue(text: String): String =
    URLEncoder.encode(text, "UTF-8").replace("+", "%20").replace("%7E", "~")

/**
 * De naam en het nummer van dit toestel zoals Kronix ze ziet; blijft tussen starts gelijk
 * (Apple: `VeyraDeviceHeader`, Google TV: `KronixDevice`). Daarmee staat de pc op de apparatenpagina.
 */
class KronixDevice(private val file: Path) {
    private val lock = Any()

    fun id(): String = synchronized(lock) {
        val stored = runCatching {
            if (!Files.exists(file)) null else JSONObject(Files.readString(file)).optString("id").takeIf { it.isNotBlank() }
        }.getOrNull()
        if (stored != null) return stored
        val fresh = UUID.randomUUID().toString()
        runCatching {
            Files.createDirectories(file.parent)
            Files.writeString(file, JSONObject().put("id", fresh).toString())
        }
        fresh
    }

    fun name(): String =
        System.getenv("COMPUTERNAME")?.trim()?.takeIf { it.isNotEmpty() } ?: "Windows-pc"

    /** Wie dit toestel is, bij elk verzoek met een aanmelding. */
    fun headers(): Map<String, String> = mapOf(
        "X-Veyra-Device" to id(),
        "X-Veyra-Device-Name" to name(),
        "X-Veyra-Platform" to "windows",
        "X-Veyra-App" to AppInfo.VERSION,
    )
}

/** Het antwoord van Kronix in vaste vormen lezen, los van netwerk zodat de tests het puur kunnen voeden. */
object KronixParsers {
    fun historyItem(raw: JSONObject): KronixHistoryItem? {
        val id = raw.optString("id", "")
        val contentID = raw.optString("contentID", "")
        val started = KronixDates.parse(raw.optString("startedAt")) ?: return null
        if (id.isEmpty() || contentID.isEmpty()) return null
        return KronixHistoryItem(
            id = id,
            contentID = contentID,
            title = raw.optString("title", ""),
            kind = raw.optString("kind", "movie"),
            startedAt = started,
            endedAt = KronixDates.parse(raw.optString("endedAt")) ?: started,
            completed = if (raw.has("completed")) raw.optBoolean("completed") else null,
            weight = if (raw.has("weight")) raw.optInt("weight") else null,
        )
    }

    fun progressRow(item: JSONObject): KronixProgressRow? {
        val contentID = item.optString("contentID", "").ifEmpty { item.optString("key", "") }
        if (contentID.isEmpty()) return null
        val updatedAt = KronixDates.parse(item.optString("updatedAt")) ?: System.currentTimeMillis()
        if (item.optBoolean("deleted", false)) {
            return KronixProgressRow(
                contentID = contentID,
                title = "",
                percent = 0.0,
                completed = false,
                updatedAt = updatedAt,
                deleted = true,
            )
        }
        val value = item.optJSONObject("value") ?: return null
        if (!value.has("percent")) return null
        return KronixProgressRow(
            contentID = contentID,
            title = value.optString("title", ""),
            percent = value.optDouble("percent"),
            completed = value.optBoolean("completed", false),
            updatedAt = updatedAt,
            audioLanguage = value.optString("audioLanguage", "").ifEmpty { null },
            subtitleLanguage = value.optString("subtitleLanguage", "").ifEmpty { null },
            poster = item.optString("poster", "").ifEmpty { null },
            backdrop = item.optString("backdrop", "").ifEmpty { null },
        )
    }

    fun libraryRow(
        kind: String,
        item: JSONObject,
        now: Long = System.currentTimeMillis(),
        includingDeleted: Boolean = false,
    ): KronixLibraryRow? {
        val rawContent = item.optString("contentID", "")
        val key = item.optString("key", rawContent)
        val contentID = if (rawContent.isEmpty()) {
            if (kind == "collection" || kind == "list") "" else key
        } else {
            rawContent
        }
        val deleted = item.optBoolean("deleted", false)
        if (deleted && !includingDeleted) return null
        if (contentID.isEmpty() && !deleted && kind != "collection" && kind != "list") return null
        val value = item.optJSONObject("value") ?: JSONObject()
        return KronixLibraryRow(
            kind = kind,
            contentID = contentID,
            title = value.optString("title", ""),
            score = value.optInt("score", Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE },
            updatedAt = KronixDates.parse(item.optString("updatedAt")) ?: now,
            poster = item.optString("poster", "").ifEmpty { null },
            key = key.ifEmpty { contentID },
            valueJSON = value.toString(),
            deleted = deleted,
        )
    }

    /** Leest één kijkbeurt uit de live feed; de content-id is dan al omgezet naar de lokale vorm. */
    fun feedEvent(raw: JSONObject): KronixFeedEvent? {
        val id = raw.optString("id", "").takeIf { it.isNotEmpty() } ?: return null
        val contentID = raw.optString("contentID", "").takeIf { it.isNotEmpty() } ?: return null
        val started = KronixDates.parse(raw.optString("startedAt")) ?: return null
        val ended = KronixDates.parse(raw.optString("endedAt")) ?: started
        val kind = raw.optString("kind", "movie")
        return KronixFeedEvent(
            id = id,
            contentID = contentID,
            title = raw.optString("title", ""),
            kind = if (kind == "episode") "episode" else "movie",
            startedAt = started,
            endedAt = maxOf(ended, started),
            positionSeconds = raw.optDouble("positionSeconds", 0.0),
            durationSeconds = raw.optDouble("durationSeconds", 0.0),
            completed = raw.optBoolean("completed", true),
        )
    }

    fun homeItem(raw: JSONObject, now: Long = System.currentTimeMillis()): KronixHomeItem? {
        val contentID = raw.optString("contentID", "")
        val title = raw.optString("title", "")
        if (contentID.isEmpty() || title.isEmpty()) return null
        return KronixHomeItem(
            contentID = contentID,
            title = title,
            kind = raw.optString("kind", ""),
            season = if (raw.has("season")) raw.optInt("season") else null,
            episode = if (raw.has("episode")) raw.optInt("episode") else null,
            episodeTitle = raw.optString("episodeTitle", "").ifEmpty { null },
            percent = if (raw.has("percent")) raw.optDouble("percent") else null,
            remainingSeconds = if (raw.has("remainingSeconds")) raw.optDouble("remainingSeconds") else null,
            episodesLeft = if (raw.has("episodesLeft")) raw.optInt("episodesLeft") else null,
            backdrop = raw.optString("backdrop", "").ifEmpty { null },
            logo = raw.optString("logo", "").ifEmpty { null },
            updatedAt = KronixDates.parse(raw.optString("updatedAt")) ?: now,
            seasonMark = raw.optString("seasonMark", "").ifEmpty { null },
        )
    }

    /** Leest één regel uit `GET .../calendar` (Apple: `KronixClient.calendar`). */
    fun calendarRow(raw: JSONObject): KronixCalendarRow? {
        val title = raw.optString("title", "").trim()
        val date = raw.optString("date", "").trim()
        if (title.isEmpty() || date.length < 10) return null
        val tmdbRaw = if (raw.has("tmdbID")) raw.opt("tmdbID")?.toString().orEmpty() else ""
        val tmdbId = tmdbRaw.trim().toIntOrNull()?.takeIf { it > 0 }
        return KronixCalendarRow(
            kind = raw.optString("kind", "episode").ifEmpty { "episode" },
            tmdbID = tmdbId,
            title = title,
            season = if (raw.has("season")) raw.optInt("season") else 0,
            episode = if (raw.has("episode")) raw.optInt("episode") else 0,
            name = raw.optString("name", ""),
            date = date.take(10),
            watched = raw.optBoolean("watched", false),
            backdrop = raw.optString("backdrop", "").ifEmpty { null },
            logo = raw.optString("logo", "").ifEmpty { null },
            seasonMark = raw.optString("seasonMark", "").ifEmpty { null },
        )
    }

    /** Leest `GET .../calendar` (Apple: `KronixClient.calendar`). */
    fun calendar(body: JSONObject): List<KronixCalendarRow> {
        val items = body.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<KronixCalendarRow>(items.length())
        for (i in 0 until items.length()) {
            items.optJSONObject(i)?.let { calendarRow(it) }?.let { out += it }
        }
        return out
    }

    /** Leest `GET .../home` (Apple: `KronixClient.homeRails`). */
    fun homeRails(body: JSONObject, now: Long = System.currentTimeMillis()): KronixHomeRails {
        fun items(key: String): List<KronixHomeItem> {
            val array = body.optJSONArray(key) ?: return emptyList()
            val out = ArrayList<KronixHomeItem>(array.length())
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { raw -> homeItem(raw, now)?.let { out += it } }
            }
            return out
        }
        return KronixHomeRails(continueItems = items("continue"), next = items("next"))
    }

    /** Leest één wijziging uit de live feed (Apple: `KronixChange`). */
    fun change(raw: JSONObject, now: Long = System.currentTimeMillis()): KronixChange {
        var change = KronixChange(raw.optLong("seq", 0L))
        raw.optJSONObject("event")?.let { event ->
            change = change.copy(event = feedEvent(event), hidden = raw.optBoolean("hidden", false))
        }
        raw.optJSONObject("removal")?.let { removal ->
            val contentID = removal.optString("contentID", "")
            if (contentID.isNotEmpty()) {
                change = change.copy(
                    removalContentID = contentID,
                    removalAt = KronixDates.parse(removal.optString("removedAt")) ?: now,
                )
            }
        }
        raw.optJSONObject("library")?.let { library ->
            val kind = library.optString("kind", "")
            if (kind.isNotEmpty()) {
                val value = library.optJSONObject("value") ?: JSONObject()
                change = change.copy(
                    library = KronixLibraryChangedRow(
                        kind = kind,
                        key = library.optString("key", ""),
                        contentID = library.optString("contentID", ""),
                        deleted = library.optBoolean("deleted", false),
                        percent = if (value.has("percent")) value.optDouble("percent") else null,
                        completed = value.optBoolean("completed", false),
                        title = value.optString("title", ""),
                        updatedAt = KronixDates.parse(library.optString("updatedAt")) ?: now,
                    ),
                )
            }
        }
        return change
    }

    /** Leest de hele pagina uit `GET .../changes`; `after` is de cursor waarmee gevraagd is. */
    fun changePage(body: JSONObject, after: Long?, now: Long = System.currentTimeMillis()): KronixChangePage {
        val raw = body.optJSONArray("changes") ?: JSONArray()
        val changes = ArrayList<KronixChange>(raw.length())
        for (i in 0 until raw.length()) {
            raw.optJSONObject(i)?.let { changes += change(it, now) }
        }
        return KronixChangePage(
            changes = changes,
            nextCursor = body.optLong("nextCursor", after ?: 0L),
            hasMore = body.optBoolean("hasMore", false),
        )
    }
}
