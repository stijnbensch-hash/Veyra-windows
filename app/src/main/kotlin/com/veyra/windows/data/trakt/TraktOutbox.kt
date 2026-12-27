package com.veyra.windows.data.trakt

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * Eén kijkgebeurtenis die Trakt niet kon ontvangen (Apple: `VeyraTraktOutboxItem`, Google TV:
 * de Trakt-wachtrij). Alleen gebeurtenissen die op dit apparaat zijn ontstaan komen hier terecht.
 */
@Serializable
data class TraktOutboxItem(
    val id: String = UUID.randomUUID().toString(),
    /** "movie" of "episode". */
    val kind: String,
    /**
     * TMDB-id: bij een film het film-id, bij een aflevering het id van de serie (met [season] en
     * [number] erbij; de Windows-app kent geen afleverings-TMDB-id).
     */
    val tmdbId: Long? = null,
    val title: String = "",
    val season: Int? = null,
    val number: Int? = null,
    /** Het kijkmoment (epoch ms), niet het moment van de mislukte verzending. */
    val watchedAt: Long,
    val createdAt: Long = watchedAt,
    val attempts: Int = 0,
    val nextAttemptAt: Long = createdAt,
    /** "add" (kijkbeurt toevoegen), "remove" (uit de Trakt-geschiedenis halen) of "progress" (hervatpunt). */
    val action: String = "add",
    /** 0...100, alleen bij "progress". */
    val progressPercent: Double? = null,
) {
    val resolvedAction: String get() = action.ifEmpty { "add" }

    fun sameTitle(other: TraktOutboxItem): Boolean =
        kind == other.kind && tmdbId != null && tmdbId == other.tmdbId &&
            season == other.season && number == other.number

    fun sameContent(other: TraktOutboxItem): Boolean =
        id == other.id && watchedAt == other.watchedAt && progressPercent == other.progressPercent
}

/**
 * Duurzame uitgaande wachtrij voor kijkgebeurtenissen die Trakt niet kon ontvangen (geen netwerk,
 * 429, verlopen token), bewaard in `trakt-outbox.json` (Apple: `VeyraTraktOutbox`). Een mislukte
 * scrobble gaat daardoor niet verloren: hij wordt later met het echte kijkmoment alsnog verstuurd.
 * Alle methoden zijn blokkerend en draadveilig; de aanroeper gebruikt ze vanaf een IO-draad of de
 * hoofdthread, het bestand is klein.
 */
class TraktOutbox(
    val path: Path = AppPaths.dataDir().resolve("trakt-outbox.json"),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private var loaded = false
    private val items = ArrayList<TraktOutboxItem>()

    /** Staat de wachtrij op schijf? `false` na een mislukte opslag of zolang het bestand niet te lezen is. */
    var isDurable: Boolean = true
        private set

    private fun loadIfNeeded() {
        if (loaded) return
        if (!Files.exists(path)) {
            loaded = true
            return
        }
        val text = runCatching { Files.readString(path) }.getOrNull()
        if (text == null) {
            isDurable = false
            return
        }
        val stored = runCatching { json.decodeFromString<List<TraktOutboxItem>>(text) }.getOrNull()
        if (stored == null) {
            // Beschadigd bestand: apart leggen in plaats van stil overschrijven.
            runCatching {
                Files.move(path, path.resolveSibling("${path.fileName}.beschadigd"), StandardCopyOption.REPLACE_EXISTING)
            }
            loaded = true
            return
        }
        items.addAll(stored)
        loaded = true
    }

    private fun save() {
        if (!loaded) {
            isDurable = false
            return
        }
        val text = runCatching { json.encodeToString(items.toList()) }.getOrNull()
        if (text == null) {
            isDurable = false
            return
        }
        val ok = runCatching {
            Files.createDirectories(path.parent)
            val temp = path.resolveSibling("${path.fileName}.tmp")
            Files.writeString(temp, text)
            runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }
                .getOrElse {
                    Files.deleteIfExists(temp)
                    Files.writeString(path, text)
                }
        }.isSuccess
        isDurable = ok
    }

    /** De hele wachtrij, oudste eerst zoals hij is opgeslagen. */
    fun all(): List<TraktOutboxItem> = synchronized(lock) {
        loadIfNeeded()
        items.toList()
    }

    fun pendingCount(): Int = synchronized(lock) {
        loadIfNeeded()
        items.size
    }

    /** Voegt een gebeurtenis toe; `false` als hij er al in staat of niet bewaard kon worden. */
    fun enqueue(item: TraktOutboxItem): Boolean = synchronized(lock) {
        loadIfNeeded()
        if (!loaded || items.any { it.id == item.id }) return@synchronized false
        items.add(item)
        if (items.size > MAX_ITEMS) items.subList(0, items.size - MAX_ITEMS).clear()
        save()
        isDurable
    }

    /**
     * Voegt toe of vervangt een item met dezelfde `id` (voor hervatposities: alleen de laatste telt).
     * De pogingen en de wachttijd van het vorige item blijven staan. `false` als het vervangen is of
     * niet bewaard kon worden; `true` als hij nieuw is toegevoegd.
     */
    fun upsert(item: TraktOutboxItem): Boolean = synchronized(lock) {
        loadIfNeeded()
        val index = items.indexOfFirst { it.id == item.id }
        if (index >= 0) {
            val previous = items[index]
            items[index] = item.copy(attempts = previous.attempts, nextAttemptAt = previous.nextAttemptAt)
            save()
            return@synchronized false
        }
        enqueue(item)
    }

    /**
     * Items die nu aan de beurt zijn, oudste kijkmoment eerst. Per titel gaat de volgorde voor:
     * zolang een oudere gebeurtenis op een nieuwe poging wacht, blijven latere wachten.
     */
    fun due(now: Long): List<TraktOutboxItem> = synchronized(lock) {
        loadIfNeeded()
        val waiting = items.filter { it.nextAttemptAt > now }
        items.filter { item ->
            item.nextAttemptAt <= now && waiting.none { it.watchedAt < item.watchedAt && it.sameTitle(item) }
        }.sortedBy { it.watchedAt }
    }

    /**
     * Trakt heeft rechtstreeks iets nieuwers over deze titel ontvangen: oudere wachtende gebeurtenissen
     * van de genoemde soorten zijn daardoor achterhaald.
     */
    fun supersede(newer: TraktOutboxItem, dropping: Set<String>) = synchronized(lock) {
        loadIfNeeded()
        val before = items.size
        items.removeAll {
            it.resolvedAction in dropping && it.watchedAt <= newer.watchedAt && it.sameTitle(newer)
        }
        if (items.size != before) save()
    }

    /** Het item is verstuurd (of bewust overgeslagen): uit de wachtrij. Een nieuwere stand blijft staan. */
    fun complete(sent: TraktOutboxItem) = synchronized(lock) {
        loadIfNeeded()
        val before = items.size
        items.removeAll { it.sameContent(sent) }
        if (items.size != before) save()
    }

    /**
     * Een poging mislukte. `retryAfterMs` (bijvoorbeeld uit een 429) gaat voor de eigen wachttijd.
     * Geeft `false` terug als het item is opgegeven omdat het te oud is geworden.
     */
    fun fail(id: String, now: Long, retryAfterMs: Long? = null): Boolean = synchronized(lock) {
        loadIfNeeded()
        val index = items.indexOfFirst { it.id == id }
        if (index < 0) return@synchronized true
        if (now - items[index].createdAt > MAX_AGE_MS) {
            items.removeAt(index)
            save()
            return@synchronized false
        }
        val attempts = items[index].attempts + 1
        val wait = maxOf(delayAfterAttempts(attempts), retryAfterMs?.coerceAtLeast(0L) ?: 0L)
        items[index] = items[index].copy(attempts = attempts, nextAttemptAt = now + wait)
        save()
        true
    }

    /** Bewust alles wissen (ontkoppelen). */
    fun removeAll() = synchronized(lock) {
        items.clear()
        loaded = true
        save()
    }

    companion object {
        /** Na zeven dagen geven we op. */
        const val MAX_AGE_MS = 7 * 86_400_000L
        /** Zoveel items bewaren we maximaal; de oudste vallen weg. */
        const val MAX_ITEMS = 500

        /** Wachttijd na een mislukte poging: 30 s, 2 min, 10 min, 1 u, 6 u, daarna dagelijks. */
        fun delayAfterAttempts(attempts: Int): Long {
            val schedule = longArrayOf(30_000L, 120_000L, 600_000L, 3_600_000L, 21_600_000L)
            if (attempts <= 0) return 0L
            return if (attempts <= schedule.size) schedule[attempts - 1] else 86_400_000L
        }
    }
}
